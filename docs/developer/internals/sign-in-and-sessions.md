# Sign-in and sessions

What happens to the session, the security context and the CSRF token when a user signs in, signs out
or is removed. It is for maintainers who change `securityContext.xml`, a filter in `web.xml` or the
code of the sign-in.

| Class | Module | Task |
| --- | --- | --- |
| `PortalPreAuthenticatedProcessingFilter` | `uPortal-spring` | `/Login`, `/Logout`, and the user of every other request |
| `ReplacedSessionFilter`, `ReplacedSessionIds` | `uPortal-security-mvc` | Requests with the session id from before a sign-in |
| `RemovedUserSessionFilter` | `uPortal-security-mvc` | Sessions of users who were removed |
| `SignIns` | `uPortal-security-core` | Ties the ID tokens to the session they were issued in |
| `SharedCsrfTokenRequestHandler` | `uPortal-security-core` | One CSRF token for all threads of a request |
| `CsrfTokenIncorporationComponent` | `uPortal-rendering` | Puts the CSRF token into a cached page |

## Sign-in and the security context

* **A sign-in starts a new session.** `/Login` ends the session that the browser had. It also checks
  that the new session has another id than the request. Tomcat gives a new session the id from the
  cookie when another web application has a session with it and the cookie is for all applications
  (`sessionCookiePath="/"`).
* **The security context isn't saved at the end of a request.** Code that signs a user in saves it
  through the bean `securityContextRepository`. `/Logout` saves an empty one.
* **A bearer token stands for its user during one request.** It doesn't sign a session in. The
  filter wraps the request in a `TokenRequest`, whose session ends with the request. A user who is
  signed in to the session comes before the token.
* **The URL rules permit every address.** `AuthorizationFilter` refuses an address without a rule to
  a guest, so `securityContext.xml` has `permitAll` for `**`. The portal's own permissions decide
  who may do what. The filter chain has no dispatchers in `web.xml`, so it runs for requests and not
  for forwards.

[Spring Security uses the defaults of version
7](../../UPGRADING-6.0.md#spring-security-uses-the-defaults-of-version-7) has what a site must
change in its own files.

## The CSRF token

The token is read from the session, or made, only when something needs it. Portlets render in
threads of their own on one request. `SharedCsrfTokenRequestHandler` loads the token once for all of
them. Without it, the first page of a session could make one token for each portlet and keep only
one.

The text of the token is another one for each request, as a protection against BREACH. So the text
can't be in the theme's output, which is cached:

1. The theme writes a placeholder, which is random and changes with each start of the portal.
2. `csrfTokenIncorporationComponent`, right after `themeCachingComponent`, puts the token in its
   place.

Action and resource URLs of portlets have the token too. So these URLs differ from page to page, and
an answer of `/api` with such a URL has another `ETag` each time.

A test that builds its own `CsrfFilter` and sends the token as the session has it must set
`CsrfTokenRequestAttributeHandler`. The portal's handler refuses that text.

## Requests that a sign-in overtakes

A browser can send a request before the answer to `/Login` arrives. This request still has the old
session id. If it started a session, the browser could keep the cookie of that session in place of
the one from the sign-in. `ReplacedSessionFilter` answers such a request without a session. What a
client sees, and the setting, is in [Requests sent just before a
sign-in](../../UPGRADING-6.0.md#requests-sent-just-before-a-sign-in).

* **The request never joins the new session.** If it did, an id from before a sign-in would open the
  session of the user who signed in. The new id at each sign-in is there to prevent this.
* **Only the id of a valid session is recorded**, right before the sign-in ends it. An id that the
  portal didn't replace gets a new session as usual.
* **The place in `web.xml` matters.** The filter comes after the CORS filter, so that a refused
  cross-origin request keeps its headers. It comes after `ExceptionLoggingFilter`, so that a refusal
  in the middle of a request isn't logged as an error. It comes before every filter that can start a
  session. `ReplacedSessionFilterMappingTest` checks the order. Put a new filter that calls
  `getSession()` after it.
* **A page load is sent once to the same address**, with a marker cookie, so that the browser repeats
  it with its new session cookie.
* **A navigation that comes back too early gets a page that loads itself again** after a second,
  twice at most. The redirect can be back before the answer of the sign-in: after a sign-out, two
  tabs that both went through `/Login` got there within 4 ms. The marker counts the tries. The
  filter doesn't wait itself, because anybody who knows a replaced id could then hold request
  threads. The page doesn't contain its address, so nothing of the request is in it. Its refresh has
  `&#1;` as the address, because Chromium doesn't load a page again whose address has a `#` when the
  refresh has none. A script that loads a part of a page (`Sec-Fetch-Mode`, `X-Requested-With`)
  doesn't get this page.
* **The status is 409** for a page load after its last try and for every other request,
  because no script of the portal takes that for "signed out". Most of the
  portal's components ignore such a failure, and the new page replaces them anyway.
* **`/Logout` doesn't record its id.** The sessions before and after a late request are both a
  guest's.

## Users who are removed

`DELETE /api/entity/user/{name}`, `dataDelete` and `deleteUser` all call
`IUserIdentityStore.removePortalUID`, which changes the tables with SQL. [The REST API deletes
users](../../UPGRADING-6.0.md#the-rest-api-deletes-users) lists what goes and the answers.

After the commit, `RDBMUserIdentityStore` publishes a `UserRemovedEvent`:

* The caches of groups, and the caches that are tagged with the user's name, drop their entries.
  Without the event, a running portal would keep the old groups for up to 300 seconds. A new cache
  with data of a user needs the tag or a listener of its own.
* `RemovedUserSessionFilter` puts the user id into the cache region
  `org.apereo.portal.url.RemovedUserSessionFilter.removedUserIds`. It ends each session of this user
  at the next request, which goes on as a guest's. The filter reads only the cache, so it adds no
  query. The region copies its entries to the other servers and keeps them for a day. A person who
  comes back gets a new id.
* The session of someone who acts as another user ends when either of the two is removed.

`UserImporterExporter` refuses to delete the guests, `system` and the owner of a fragment. It
compares user ids, because some databases find a user under a name in another case.

A refused delete rolls back, which detaches the entities of the request. So
`JpaTenantDao.removeTenant` attaches the tenant again before it removes it.

The attributes of a person are in a region with `cluster=local`. Another server can show them for up to
15 minutes.

## Tests

| Test | What it covers |
| --- | --- |
| `SecurityFilterChainTest` | The chain of `securityContext.xml`, in part in an embedded Tomcat with a second application that has a session with the same id |
| `CsrfTokenInCachedPageTest` | A cached page with another token for each request |
| `ReplacedSessionFilterTest`, `ReplacedSessionIdsTest`, `PortalSignInSessionTest` | Late requests and session ids |
| `RemovalOfAUserTest`, `RemovedUserSessionFilterTest`, `GroupsCacheAuthenticationListenerTest` | The removal of a user |
| `tests/ux/smoke/sign-in-race.spec.ts` in uPortal-start | The late request against a real portal |
| `tests/api/delete-user.spec.ts`, `tests/ux/admin/delete-user.spec.ts` in uPortal-start | The removal of a user against a real portal |

`sign-in-race.spec.ts` sends the late request through the request client of the browser context. A
request that Playwright routes from the page can't have the old id, because Chromium replaces its
`Cookie` header with the cookies it has by then.
