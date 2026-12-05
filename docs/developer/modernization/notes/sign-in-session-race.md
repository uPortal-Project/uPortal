<!-- markdownlint-disable -->

# Sign-in session race and late type-ahead (MOD-I439, MOD-I448)

Branch `fix/sign-in-session-race` in uPortal and in uPortal-start, from the integration branch at
`f3c9d78` (uPortal) and `56c8c36` (uPortal-start).

## Report

Both parts are fixed at the cause, with tests that fail on the tip and pass with the fix.
In CI on uPortal `43242e4` and uPortal-start `5316b25`, the Integration run passes all 521
Playwright tests on HSQLDB, among them the race and late type-ahead tests. The uPortal CI run
stops at the four Havana time zone tests in uPortal-events (fixed on the integration branch
since), so it doesn't reach this topic's modules. They pass locally (see "Runs").

## A. A request with the session id that a sign-in replaced (MOD-I439)

### Cause

The earlier note (`notes/reset-password-flake.md` on branch
`ccr-43ba0785-hzlrj5-reset-password-flake`) has the trace and the mechanism. In short, every
`/Login` ends the browser's session and starts a new one
(`PortalPreAuthenticatedProcessingFilter.doPortalAuthentication`). A request the browser sent
before the answer to `/Login` arrived still has the old id in its cookie. The portal gives it a new guest
session and a `Set-Cookie` of its own. The browser keeps the cookie that arrives last. If that is
the late request's cookie, a refused sign-in loses its message and a correct sign-in ends as a
guest. A page request with the old id is sent to `/Login?refUrl=…` by `RequireValidSessionFilter`,
and `/Login` then ends the session that the browser has by then, the signed-in one.

### Fix

This is the design the coordinator recommended. A request with a session id that a sign-in
replaced in the last few seconds is answered without starting a session.

* `ReplacedSessionIds` (uPortal-security-mvc, `org.apereo.portal.url`) keeps the ids that a
  sign-in replaced, in the memory of the server. Each id stays for the window,
  `org.apereo.portal.url.ReplacedSessionIds.windowSeconds` (10 by default, documented in
  `portal.properties`). The list holds at most 10,000 ids and drops the oldest first, so a burst
  of sign-ins can't grow it without bound. Expired ids are dropped at every sign-in.
* `PortalPreAuthenticatedProcessingFilter` adds the id to it right before it ends the session.
  Only a sign-in with a valid session does that, so an expired or made-up id is never added.
* `ReplacedSessionFilter` is mapped to `/*` right after `ExceptionLoggingFilter`, before any
  filter that can start a session. The filters before it (`CharacterEncodingFilter`,
  `corsFilter`, `webSecurityFilter`, and the CAS filter on `/Login` only) don't start one. Being
  after CORS, a refused cross-origin request keeps its CORS headers. Being after
  `ExceptionLoggingFilter`, a request refused while it runs isn't logged as an error. It lets the sign-in itself through. A request whose id is on
  the list and has no session any more gets one of two answers, both without a session cookie:
  * A page load (a `GET` whose `Accept` has `text/html`) is sent once with 302 to the same URL.
    The answer sets the cookie `org.apereo.portal.SESSION_REPLACED_RETRY` (path the context,
    max age the window, `HttpOnly`). The browser loads the page again with the cookie it has by
    then, the one from the sign-in. If the marker is already there, the page load gets 409, so
    the redirect can't loop. One gap is left. If the browser gets the redirect before the answer
    to `/Login`, the second load still has the old id and gets 409. For that, two answers would
    have to pass each other within milliseconds.
  * Any other request gets 409 with `Cache-Control: no-store` and a short text.
* For every other request with a session id the filter wraps the request. If a sign-in ended
  its session while it ran and it then asks for a new session, the wrapper throws and the
  filter gives the same answers, or leaves the answer alone if it has begun.
* The late request never joins the new session. Letting it join was rejected, because that
  brings session fixation back.

The status is the owner's choice (on the owner's board, with 409 as the recommendation). A 503 with
`Retry-After` or a 401 would also work for scripts.

### Changes a site can notice

For the owner's review before landing. UPGRADING-6.0 has the same points ("Requests sent just
before a sign-in").

* For 10 seconds after a sign-in, a background request with the session id from before it gets
  `409 Conflict`, a short text body, `Cache-Control: no-store` and no session cookie. In 5.17 it
  got 200 with guest data and a new guest session.
* A page load (a `GET` that accepts HTML) with that id gets a 302 to the same URL and the new
  cookie `org.apereo.portal.SESSION_REPLACED_RETRY` (path the context, `Max-Age` the window,
  `HttpOnly`, `Secure` when the request is). If it comes back with that cookie, it gets 409. In
  5.17 it went to `/Login`, which ended the signed-in session.
* The new property `org.apereo.portal.url.ReplacedSessionIds.windowSeconds`, 10 by default. 0
  turns the check off and gives 5.17's behaviour. A negative value stops the portal at startup.
* Each server keeps the ids in memory, up to 10,000. Without sticky sessions, or with sessions
  in Redis, a late request that goes to another server gets a guest session as in 5.17.
* The filter `replacedSessionFilter` is new in `web.xml`, right after `ExceptionLoggingFilter`.
  An overlay with its own `web.xml` needs it too.
* The replay against 5.17 didn't find any difference (local run on the first push). Its requests don't
  carry a replaced id.

### What users and scripts see

| Late request | Before the fix | With the fix |
| --- | --- | --- |
| Page load with the old id (second tab, slow link, double click) | 302 to `/Login?refUrl=…`, which the browser follows with the new cookie. `/Login` ends the signed-in session and the user gets the page as a guest | 302 to the same URL, then the page as the signed-in user |
| Background request with the old id | 200 with guest data and a guest `Set-Cookie`. If that cookie arrives last, the user is signed out, or a refused sign-in loses its message | 409, no cookie |

The portal's own callers of the background requests seen in flight at a sign-in, and what a 409
does to each (survey of the code on this branch):

| Request | Caller | On 409 |
| --- | --- | --- |
| `/api/v6-0/session` | `up-session-timeout` (`session-api.ts`) | Quiet. It uses the default timeout. It writes that logout time to the store the tabs share, and the new page writes its own right after |
| `/api/v6-0/messages` | `lib/i18n.ts` `loadMessages` | Quiet. The component keeps its English texts |
| `/api/v6-0/background-preference/…` | `up-background-preference` | Shows its danger alert with a reload button, on the page that the sign-in is replacing |
| `/api/portletList` | `up-search-box` | Quiet. The box works without type-ahead |
| `/api/portletList` | `modern-portlet-browser.js` (Customize gallery) | `console.error`, empty list. Only opened by a signed-in user |
| `/api/analytics` (POST) | `scripts/portal-analytics.js` | Quiet. It doesn't read the status |
| `/api/v4-3/dlm/layout.json` | in uPortal only the Sitemap (`sitemap.jsp`) | An alert paragraph, on the Sitemap page only |
| `/api/v5-1/userinfo`, `/api/cookiecheck`, `portletRegistry.json?category=` | not in uPortal; from portlets or other web applications | Not checked |

No uPortal code treats a 409 as "signed out" or redirects on it, and there is no global
`ajaxError` handler. The late requests belong to a page that the sign-in replaces, so a failure
shows at most until the next page arrives. The browser spec checks the outcome that matters:
the refusal message and the signed-in user are still there after a reload.

### Sign-out

`/Logout` also ends the session, and it doesn't record the id. A late request with the old id
after a sign-out gets a new guest session and a cookie, as before. That cookie may replace the
one from the sign-out. Both belong to guest sessions, and the user is still signed out. The spec
"leaves a signed-out user signed out" checks it. The owner's upstream fix for the logout race
(PR 3051, `UserInstanceManagerImpl`) is about the user instance, not the cookie, and is not
changed here.

### Sessions on a cluster

* uPortal-start's `etc/tomcat/conf/server.xml` has no `<Manager>` and its `<Cluster>` is
  commented out, so Tomcat keeps sessions in each server's memory and doesn't copy them. With
  that store a load balancer has to send every request of a browser to the same server, or the
  session is lost on the next request. The list in memory is then enough.
* uPortal can store sessions in Redis through Spring Session (`uPortal-session`, enabled with
  `ORG_APEREO_PORTAL_SESSION_STORETYPE=redis`). Its README gives the reason: clustering and
  failover without the container. Then the load balancer can send a late request to another server, which doesn't
  know the id. That server starts a guest session as in 5.17, so the race can still happen
  there, as often as today. To cover it, the list would have to be in Redis too. Each
  replaced id would be a key that expires with the window: `SET uPortal:replaced-session:<id> 1
  EX 10` at the sign-in and `EXISTS` in the filter, through the connection factory that
  `RedisSessionConfig` already sets up. The retry marker is a cookie and needs nothing on the
  server. UPGRADING-6.0 says only that the race can still happen there. This design is for the
  follow-up the owner chose (2026-12-05).
* uPortal-start's cluster job (`tests/cluster/cluster.sh`) sends each request to a named node
  with its own cookie jar. It has no load balancer and doesn't test either case.

### Session fixation

The fix only refuses requests. It never hands an id from a request to a session.

* `ReplacedSessionFilterTest.startsASessionForAnUnknownId`: an id the portal never replaced
  (expired, or made up) gets a new session as before.
* `ReplacedSessionFilterTest` (refusals): a request with a replaced id doesn't get a session.
* `PortalPreAuthenticatedProcessingFilterTest.testLoginRecordsTheSessionItReplaces`: the sign-in
  records the old id, ends the old session, and only then starts the new one.
* uPortal-start `sign-in-race.spec.ts`, "A session id planted before a sign-in": an attacker's
  guest session id planted in the victim's browser, and a made-up id, are both replaced at the
  sign-in, and the attacker's requests with the old id never see the victim's layout, right
  after the sign-in (409) and after the 10 seconds (a guest session). These pass on the tip and
  with the fix.

### Tests

uPortal unit tests, `./gradlew :uPortal-security:uPortal-security-mvc:test :uPortal-spring:test`
on JDK 21: 64 and 43 tests pass. `spotlessCheck` and `spotbugsMain` pass for both modules.

uPortal-start `tests/ux/smoke/sign-in-race.spec.ts` forces the order of the race. The late
request takes the id the browser had before the sign-in, and the portal gets it after `/Login`
has answered. It goes through the browser context's request client, which keeps its cookies in
the browser's cookie jar, so a `Set-Cookie` in its answer replaces the browser's session cookie
as in the failed run. Then the page is reloaded. A request routed from the page can't do this, because
Chromium sends the cookies in the jar when the route lets the request go, whatever `Cookie`
header the route sets (checked with a bogus id, which the portal never saw). A request sent from
the login form's page is also cancelled when the form is submitted, and Playwright doesn't route
the redirect after `/Login`.

Local runs on a portal from uPortal-start `6c66bf6` (Tomcat on JDK 11, HSQLDB), Chromium
revision 1243 headless shell, 13.8 GB of memory available:

| uPortal build | `sign-in-race.spec.ts` | `search.spec.ts` |
| --- | --- | --- |
| tip `f3c9d78` | 3 race tests fail: no "Invalid username or password" after the reload, and twice "element(s) not found" for "You are signed in as Steven Student". The 2 fixation tests pass | the new test fails, the suggestion is not found. The 6 others pass |
| this branch, first commits | 5 pass | 7 pass |
| this branch with the page-load redirect, uPortal-start with the sign-out test | 7 pass | 7 pass |

The final specs (uPortal-start `fix/sign-in-session-race` after review) ran again on both builds:

| uPortal build | `sign-in-race.spec.ts` (7 tests) | `search.spec.ts` (7 tests) |
| --- | --- | --- |
| tip `f3c9d78` | 5 fail: the refusal message is gone after the reload, "You are signed in as" is not found in the two signed-in tests and the page-load test, and the planted guest id gets 200 instead of 409 right after the sign-in. The sign-out and made-up id tests pass | the late type-ahead test fails, the suggestion is not found. The 6 others pass |
| this branch | 7 pass | 7 pass |

The whole `uportal-pw.config.ts` suite with this branch, without retries: 510 passed, 9
skipped, 1 failed in 11.2 minutes. The failure is `tests/layout/pages.spec.ts:121` "Layout at
320px, guest": a 13 px spill in the search portlet's form on the guest login page. It failed
again when run alone, and it fails the same way on a portal built from the tip `f3c9d78`
(content 13 px past its box, same selectors). So it doesn't come from this branch. The local
Chromium is revision 1243, where CI uses 1248. The CI runs below show whether CI sees it.

With the final uPortal commit (`66a665f`) and uPortal-start `3fa350c`, the race, search,
reset password and sign-in specs (`sign-in-race`, `search`, `reset-password`, `tests/ux/auth`)
pass locally on the first try: 26 tests.

### Not covered

* The first request after a sign-in (the redirect to `/p/login` or the home page) gets yet
  another session id, with the session's data kept. Seen with curl on the tip:
  `GET /p/login` with the cookie from `/Login` answers with a new `JSESSIONID` and still shows
  the message. A request with the id from `/Login` that came after that would start a guest session.
  Only the redirect itself has that id, so the race doesn't show there. I
  didn't look for the code that changes the id.
* Portlet web applications share the `JSESSIONID` cookie (`sessionCookiePath="/"`). Their
  sessions aren't ended by the sign-in, so they don't start new ones. Not checked further.

## B. Type-ahead in the header (MOD-I448)

### Cause

Integration run 42826113950, job 129888198852, artifact `integration-playwright-hsqldb`, trace of
the failed attempt of `search.spec.ts:146`. Times from the trace, UTC on 2026-11-10:

| Time | What happened |
| --- | --- |
| 14:50:24.313 | The page sends `GET /api/portletList` |
| 14:50:25.054 | The test starts typing "cartoo", 50 ms a key |
| 14:50:25.459 | The test has finished typing |
| 14:50:25.637 | `/api/portletList` answers 200, after 1324 ms |
| 14:50:30.170 | The wait for "Daily Business Cartoon" ends after 5 seconds |

The type-ahead machine of `<up-search-box>` (`up-search-box.machine.ts`) matches 200 ms after
the last key. By the trace's clock that pause ended within about 30 ms of the list's arrival,
and the suggestion never showed, so the machine matched before it had the list. It matched
against the empty list, closed the popup, and didn't match again when the list arrived. The
product was wrong. The spec's 5 seconds were plenty: the list was there 0.2 seconds after the
last key.

### Fix

A pause that ends while the list is loading now goes to a new popup state `listPending`. It shows
the matches once the list is there, or closes if there are none or the list failed.

### Tests

* `up-search-box.machine.unit.test.ts`: three new tests. They fail on the old machine and pass
  with the fix.
* `up-search-box.model.browser.test.ts` walks the machine with `@xstate/graph` and replays each
  path in the real element. It now reaches `listPending` and the path from it to `open` when the
  list arrives, and checks what the element shows. 27 tests pass.
* `up-search-box.model.browser.test.ts`, "a portlet list that arrives after the pause": in
  Chromium, the user types, the pause ends, and only then the list arrives. The test expects
  the matches, the polite status that counts the 2 results for screen readers, the focus still in the field, and Arrow Down setting `aria-activedescendant`. The
  popup doesn't take the focus. On the machine from before the fix it fails: no match shows.
* The whole web component suite (`vp test run --coverage`) passes with 1538 tests in 50 files.
  `vp check` passes too.
* uPortal-start `search.spec.ts` has a new test that holds `/api/portletList` until a second
  after typing, then lets it go and expects the suggestion. It fails on the tip and passes with
  the fix (table above).

## Upstream

The owner sends such fixes upstream himself. For the sign-in race an upstream pull request would
hold:

* `ReplacedSessionIds` and `ReplacedSessionFilter` with their tests, the change to
  `PortalPreAuthenticatedProcessingFilter` and its test, the bean definitions in `mvcContext.xml`,
  the filter in `web.xml`, and `spring-web` for the tests of uPortal-security-mvc. The code uses
  `javax.servlet`, Java 8 APIs and Lombok, which upstream master has. Upstream master has the same
  code at the cause (`PortalPreAuthenticatedProcessingFilter` lines 286 to 314 and 406, and
  `RequireValidSessionFilter`).
* A line in the release notes about the 409.
* The Playwright spec would need adapting to upstream uPortal-start's helpers.

The type-ahead fix is for the web components, which only this fork has.

## Proposed LOG rows

| ID | Area | Finding |
| --- | --- | --- |
| MOD-I439 (update) | Tests | Fixed on `fix/sign-in-session-race` (MOD-I517). A sign-in records the id it replaces for 10 seconds, and `ReplacedSessionFilter` answers a request with that id with 409 and no cookie. uPortal-start's `sign-in-race.spec.ts` forces the race and fails on the tip (`notes/sign-in-session-race.md`). |
| MOD-I517 | Security | A request with the session id that a sign-in had just replaced got a new guest session and a cookie, and the browser kept the cookie that arrived last. So a refused sign-in lost its message, and a correct one ended as a guest. A page request with the old id was sent to `/Login`, which ended the new session. Fixed in uPortal on `fix/sign-in-session-race`: the sign-in records the replaced id for 10 seconds in each server's memory, and a filter answers such requests with 409 and no cookie. Enough with Tomcat's own session store, which needs sticky sessions. With Spring Session in Redis the list would have to be in Redis too (not done). The same code is in upstream master. |
| MOD-I448 (update) | Web components | `search.spec.ts:146` failed because the type-ahead closed when its 200 ms pause ended before `/api/portletList` arrived (1.3 s in run 42826113950), and didn't match again. Fixed in `up-search-box.machine.ts` on `fix/sign-in-session-race`: the pause waits for the list. Unit, model and uPortal-start tests fail before and pass after. |
| MOD-I518 | Security | The first request after a sign-in gets another new session id with the data kept. Only the redirect has the id from `/Login`, so no request is lost today. The code that changes the id wasn't looked for (`notes/sign-in-session-race.md`, "Not covered"). |

## Runs

uPortal `43242e4`:

| Run | Result |
| --- | --- |
| CI 47543467334 | Vale, commit messages and staging check pass. JDK 25 fails on the four Havana tests in `uPortal-events:test`, the task where the build stops, so the modules of this topic are not tested there. JDK 21 was cancelled |
| DB integration 47543467340 | pass |
| DB copy tool 47543467330 | pass |

uPortal-start `5316b25`:

| Run | Result |
| --- | --- |
| Integration 47543470025, with uPortal `43242e4` | Playwright on HSQLDB passes all 521 tests with none flaky. Among them are the 6 race tests, the late type-ahead test and "Layout at 320px, guest". So the local 13 px spill comes from the local Chromium. Playwright on HSQLDB with CAS: passes, with its 5 expected failures under `ux/auth/`. DB harness, migration, cluster and query budgets pass. Playwright on PostgreSQL 18 failed before any test ran, because Maven Central answered 429 Too Many Requests while resolving the dependencies of `buildSrc`. Not run again |
| CI 47543470012 | Lint, Vale and the JDK 11 build pass. Commit messages fails on "by hand" in the second race commit, to be reworded at landing |
| G-index 47543470029, HTTP replay 47543470000, Migration equivalence 47543470004 | pass |

Local checks on uPortal `43242e4`: the security-mvc and spring tests, `spotlessCheck` and
`spotbugsMain` pass. `./gradlew :uPortal-webapp:test` runs 495 tests with no failure, and 76
of them are skipped.
