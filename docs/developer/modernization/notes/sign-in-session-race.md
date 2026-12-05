<!-- markdownlint-disable -->

# Sign-in session race and late type-ahead (MOD-I439, MOD-I448)

Branch `fix/sign-in-session-race` in uPortal and in uPortal-start, from the integration branch at
`f3c9d78` (uPortal) and `56c8c36` (uPortal-start).

## Report

Both parts are fixed at the cause, with tests that fail on the tip and pass with the fix.
CI runs are pending (see "Runs").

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
  sign-in replaced, each for 10 seconds, in the memory of the server.
* `PortalPreAuthenticatedProcessingFilter` adds the id to it right before it ends the session.
  Only a sign-in with a valid session does that, so an expired or made-up id is never added.
* `ReplacedSessionFilter` is mapped to `/*` right after `CharacterEncodingFilter`, before any
  filter that can start a session. For a request whose id is on the list and has no session
  any more, it answers 409 with `Cache-Control: no-store`, a short text and no cookie. It lets
  the sign-in itself through. For every other request with a session id it wraps the request:
  if the request was running when a sign-in ended its session, and then asks for a new session,
  the wrapper throws and the filter answers 409 the same way, or leaves the answer alone if it
  has begun.
* The late request never joins the new session. Letting it join was rejected, because that
  brings session fixation back.

The status is a choice for the owner. 409 says "this request conflicts with the session's
current state". A 503 with `Retry-After` or a 401 would also work for scripts. A redirect to
the same URL would retry with the browser's cookie but can loop until `/Login`'s answer arrives.
Navigations are seldom affected: a browser cancels a navigation when the next one starts.

### Sessions on a cluster

* uPortal-start's `etc/tomcat/conf/server.xml` has no `<Manager>` and its `<Cluster>` is
  commented out, so Tomcat keeps sessions in each server's memory and doesn't copy them. With
  that store a load balancer has to send every request of a browser to the same server, or the
  session is lost on the next request. The list in memory is then enough.
* uPortal can store sessions in Redis through Spring Session (`uPortal-session`, enabled with
  `ORG_APEREO_PORTAL_SESSION_STORETYPE=redis`). Its README gives the reason: clustering and
  failover without the container. Then the load balancer can send a late request to another server, which doesn't
  know the id and starts a guest session as before. That is no worse than today. To cover it,
  the list would have to be in Redis too. Each replaced id would be a key with a 10 second expiry
  (`SET uPortal:replaced-session:<id> 1 EX 10`), written at the sign-in and read by the filter,
  through the connection factory that `RedisSessionConfig` already sets up. This branch doesn't
  do that.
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
on JDK 21: 57 and 43 tests pass.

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
| this branch | 5 pass | 7 pass |

The whole `uportal-pw.config.ts` suite with this branch, without retries: 510 passed, 9
skipped, 1 failed in 11.2 minutes. The failure is `tests/layout/pages.spec.ts:121` "Layout at
320px, guest": a 13 px spill in the search portlet's form on the guest login page. It failed
again when run alone. This branch doesn't change markup or styles, and the local Chromium is
revision 1243 where CI uses 1248, so I left it to the CI run (see the runs below).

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
| MOD-I439 (update) | Tests | Fixed on `fix/sign-in-session-race` (MOD-I?). A sign-in records the id it replaces for 10 seconds, and `ReplacedSessionFilter` answers a request with that id with 409 and no cookie. uPortal-start's `sign-in-race.spec.ts` forces the race and fails on the tip (`notes/sign-in-session-race.md`). |
| MOD-I? | Security | A request with the session id that a sign-in had just replaced got a new guest session and a cookie, and the browser kept the cookie that arrived last. So a refused sign-in lost its message, and a correct one ended as a guest. A page request with the old id was sent to `/Login`, which ended the new session. Fixed in uPortal on `fix/sign-in-session-race`: the sign-in records the replaced id for 10 seconds in each server's memory, and a filter answers such requests with 409 and no cookie. Enough with Tomcat's own session store, which needs sticky sessions. With Spring Session in Redis the list would have to be in Redis too (not done). The same code is in upstream master. |
| MOD-I448 (update) | Web components | `search.spec.ts:146` failed because the type-ahead closed when its 200 ms pause ended before `/api/portletList` arrived (1.3 s in run 42826113950), and didn't match again. Fixed in `up-search-box.machine.ts` on `fix/sign-in-session-race`: the pause waits for the list. Unit, model and uPortal-start tests fail before and pass after. |
| MOD-I? | Security | The first request after a sign-in gets another new session id with the data kept. Only the redirect has the id from `/Login`, so no request is lost today. The code that changes the id wasn't looked for (`notes/sign-in-session-race.md`, "Not covered"). |

## Runs

Pending.
