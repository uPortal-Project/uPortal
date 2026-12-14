# P5 web cleanups (P5-a, b, c, d, h)

Branch `refactor/p5-web-cleanups` in uPortal and uPortal-start, from `feat/uportal-6` at
`f3c9d7873` (uPortal) and `56c8c36` (uPortal-start). The work is the rows P5-a, b, c, d and h of
`.claude/modernization/research/jakarta-readiness.md`, section 3. Each item is its own commit, so
the review can drop any of them.

## Replay onto landing 18 (`refactor/p5-web-cleanups-r2`)

The first branch conflicted with `refactor/cache-api` (landing 18). The 20 reviewed commits are
replayed in order onto `feat/uportal-6` at `268d79787` (uPortal) and `86a35f0` (uPortal-start) as
`refactor/p5-web-cleanups-r2`. The old branches stay. The two `[skip ci]` subjects lost the marker.
Resolution, by commit:

* `refactor: move uPortal's own httpcore 4 uses to httpcore 5`: `gradle.properties` keeps the
  tip's `jacksonVersion=2.22.3`, adds `httpcore5Version` and drops `httpcomponentsVersion`, as before.
* `refactor(soffit): fetch soffit markup with httpclient 5`:
  * `SoffitConnectorController.extractResponseAndCacheIfAppropriate` keeps the tip's
    package-private visibility (its cache test calls it) and takes HttpCore 5's
    `ClassicHttpResponse`.
  * The soffit `build.gradle` is the tip's, with `httpclient5` in place of `httpclient`. The tip
    had already added the two test dependencies, so my copies are dropped.
  * The tip's `SoffitConnectorControllerCacheTest` builds its mock response with HttpCore 5 types.
  * My `SoffitConnectorControllerTest` uses the tip's cache API (`setCacheManager` with a
    `ConcurrentMapCacheManager`, and a `CacheEntryExpiry` that records the time to live) instead
    of an Ehcache mock.
  * The ArchUnit store is the tip's. The cache work removed the connector's Ehcache uses, so the
    five signature lines my commit changed no longer exist.
* `fix(soffit): keep httpclient 4's idle check and keep-alive`: the test's imports are the
  union, without Ehcache.

The other commits applied without conflicts. Checks on JDK 21: spotless, SpotBugs, and the tests
of `uPortal-url`, `-i18n`, `-web`, `-portlets`, `-api-rest`, `-rendering`, `-events`,
`-soffit-connector`, `-security-core` and all of `uPortal-webapp`, plus `checkWarSpringJars`. On
JDK 25: the soffit tests and the freeze, JSON view and multipart tests. Against a WAR of the tip,
the branch removes the same jars as the first branch did, and HttpClient 4 stays at 4.5.14.
uPortal-start's commit applied without conflicts, and its replay self-test and `npm run lint` pass.

## Report (2026-12-05)

Heads: uPortal `d54747959` (plus this note), uPortal-start `a618830`, both on
`refactor/p5-web-cleanups`. Commits, each droppable at review:

| Commit | Item |
| --- | --- |
| `26b6b71ae` | P5-b, `HandlerInterceptor` instead of the adapter, with an ArchUnit rule |
| `f808eaa58` | P5-a, Tomcat parses multipart with the 100000-byte limit in `web.xml`. commons-fileupload is excluded |
| `b6857a8ad` | P5-c, `jsonView` on Jackson. json-lib-ext-spring is removed |
| `0637f8d25` | P5-h, CAS Ehcache ticket storage jar removed |
| `a8cfbd9c4` | P5-h, Spring-WS removed |
| `d885831d0` | P5-h, 7 unused HTTP client beans and portlet-ws-util removed |
| `8c6d5be9a` | P5-d, uPortal's HttpCore 4 uses moved to HttpCore 5 |
| `c417ad9e0` | P5-d, the Soffit connector on HttpClient 5 (`IHeaderProvider` changes). It adds an ArchUnit rule and keeps HttpClient 4.5.14 for person-directory |
| `b096e56e1` | P5-c fix, json-lib's null defaults for bean properties (found by the replay) |
| `a2cadfe58` | P5-c, springfox and the Swagger UI removed (owner's decision), the last code commit |
| `54bece141` | P5-d review fix, HttpClient 4's idle check and keep-alive in the Soffit pool |
| `d54747959` | review, more UPGRADING entries (see Review) |
| uPortal-start `a618830` | replay entries for the Swagger removal, Swagger flag comment removed |

Each item has a test that fails on a seeded fault, and the WAR's jar list was compared before and
after each commit. Uploads were checked on a running portal against the tip and the branch. The
P5-d tests pass on the old and the new code. Local replays against 5.17 found 0 unexplained
differences.
The first CI replay (run 47535570695) caught the json-lib null defaults, fixed since. uPortal CI
is red only on the four known Havana tests in `uPortal-events`. The runs on the final heads were
queued when this was written.

Added beyond the brief: the ArchUnit rules `noHandlerInterceptorAdapter` and `noHttpClient4`, the
HttpClient 4.5.14 constraint, `JsonLibCompatibleJsonView`, and the removal of the unused beans that
held portlet-ws-util in the WAR.

Open: if the Cernunnos spike finds a run-time use of commons-fileupload, drop the exclusion in the
root `build.gradle`. The CSRF matcher's `/api/swagger-ui.html` exemption is left (see P5-c,
springfox). Branches to delete after landing: `refactor/p5-web-cleanups` in both repositories.
My portal, HSQLDB and worktrees are stopped or removed.

### Review (2026-12-05)

The reviewer (session `session_01R6xxMp4cBN71bQeQbH4SyD`) listed 3 should-fix items and
nothing that must be fixed. The changes for each:

1. The Soffit pool lost HttpClient 4's settings. `54bece141` brings back the 2-second idle check and
   the keep-alive without a limit, with a test. The wait for a pooled connection keeps HttpClient
   5's 3 minutes: a local test with a pool of one showed that httpclient5 5.6.4 fails the waiting
   request at once with `Timeout.DISABLED`, and when the other request finishes with
   `Timeout.INFINITE`. UPGRADING-6.0.md says so.
2. and 3. `d54747959` adds the UPGRADING entries for `EhcacheBackedProxyGrantingTicketStorageImpl`,
   `webServiceMessageSender` and the `@Autowired` `restTemplate` of TinCan providers, and fixes
   the comment in `securityContext.xml`.

Optional points: the multipart `PUT`/`DELETE` parsing, the path in file names and the Jackson
types are in UPGRADING-6.0.md now. The reviewer asked whether filters see multipart form fields.
They do: on a local portal a multipart `POST /api/import` with the token only as a `_csrf` form
field answered 403 on the tip (`f3c9d7873`) and 200 on the branch. Without a token, or with a wrong
one, both answered 403. Spring Security reads the form field once the container parses the body,
and the token is still required, so I documented it and left the code as it is.

The coordinator asked for `/Login` too. Same portal, multipart `POST /Login`:

| Request | Tip (`f3c9d7873`) | Branch |
| --- | --- | --- |
| `userName=admin`, `password=admin` as multipart fields | 302 to the login page, still guest | 302 to the admin's layout, signed in |
| the same, urlencoded (control) | signed in | signed in |
| `ticket` twice as multipart fields | 302, the parameter filter doesn't see them | 500, refused by `RequestParameterPolicyEnforcementFilter` |
| `ticket` twice, urlencoded (control) | 500 | 500 |

No check got weaker. A sign-in still needs the password, and a CSRF-protected request still needs
a valid token. The parameter filter got stricter, since it now reads multipart bodies too.

The coordinator then asked to take `<multipart-config>` off `AuthenticationDispatcherServlet`,
since nothing reads an upload on `/Login`. With that change on the same portal, a urlencoded
sign-in still works. A multipart sign-in stays guest, as on the tip (302 to `/f/welcome` instead of
the tip's `/p/login`: the tip's Commons resolver gave the controller the user name without the
filters having signed in, and now neither sees it). A repeated `ticket` in a multipart body gets
past the parameter filter again (302), as on the tip. The log doesn't show a multipart exception.
`MultipartConfigTest` now expects the configuration on the other three servlets only. Seeded
fault: the previous `web.xml` fails it with "AuthenticationDispatcherServlet expected null, but was:
<100000/-1/10240>".

The springfox commit is no longer the last code commit. If it's dropped, the review commits
after it touch `UPGRADING-6.0.md` next to its section, and replaying them may need a manual
merge of that file.

## Status

| Item | State |
| --- | --- |
| P5-b `HandlerInterceptorAdapter` | done |
| P5-a multipart through Tomcat | done, checked on a running portal before and after |
| P5-c json-lib view to Jackson | done, two commits (the second keeps json-lib's null defaults, found by the replay) |
| P5-c springfox | done, as the last code commit, so it can be dropped. The owner chose removal (2026-12-05) |
| P5-h CAS Ehcache jar, Spring-WS, portlet-ws-util | done, three commits |
| P5-d HttpClient 5 | done, two commits (internal uses, then the Soffit connector) |

## Corrections to the survey

* P5-b: 4 uses of Spring's `HandlerInterceptorAdapter`, not 13. Two more portlet interceptors
  extend uPortal's own copy in `uPortal-spring-portlet`, which Spring 6 doesn't affect.
* P5-a: commons-fileupload doesn't come only from the resolver. Cernunnos 1.4.0 declares it. A
  scan of the jar's classes finds references only in `CernunnosServlet` and `CernunnosPortlet`,
  which uPortal never loads. The build excludes the jar. If the Cernunnos spike finds a run-time
  use, drop the exclusion from the root `build.gradle` and keep the rest of the commit.
* P5-c: json-lib (not the Spring extension) also comes from Cernunnos, so `json-lib` 2.2.3 stays
  in the WAR. Its `json` phrases are in Cernunnos's grammar.
* P5-h: `portlet-ws-util` is not unused. `servicesContext.xml` names two of its classes
  (`ResponseHeaderHandlingHttpClient`, `CleanShutdownPoolingClientConnectionManager`). The
  beans built from them (`httpClient` to `restTemplate`) have no users, so they went with it.

## Changes and evidence

All local runs on JDK 21 (`/usr/lib/jvm/java-21-openjdk-amd64`), Gradle with the Maven Central
mirror init script from guide section 8.

### P5-b

`PortletExecutionManager`, `RequestParameterProcessorInterceptor`,
`GuestSessionExpirationInterceptor` and `LocaleManagementInterceptor` now declare
`HandlerInterceptor`. None overrides
`afterConcurrentHandlingStarted`, the one method the adapter added. New ArchUnit rule
`noHandlerInterceptorAdapter` in `MigrationFreezeRulesTest` (not frozen: no uses remain).
Seeded fault: `LocaleManagementInterceptor` back on the adapter fails the rule with
"Class <...LocaleManagementInterceptor> extends class <...HandlerInterceptorAdapter>". Tests of
`uPortal-url`, `uPortal-i18n`, `uPortal-web` pass.

### P5-a

`multipartResolver` is `StandardServletMultipartResolver`. The four `DispatcherServlet`s that
used the Commons resolver (`MVCDispatcherServlet` for `/api/*`, `AuthenticationDispatcherServlet`,
`HealthCheckServlet`, `AnalyticsEventsServlet`) get `<multipart-config>`. A request may hold
100000 bytes, the old `maxUploadSize`, which Commons applies to the whole request. Parts up to
10240 bytes stay in memory, the Commons default. Single files have no limit of their own. The
three `NoMultipartDispatcherServlet`s get none, so portlet requests keep their raw body.

Upload paths found: one, `POST /api/import` (`ImportExportController`, `@RequestParam("file")
MultipartFile`), used by the Import/Export portlet and by uPortal-start's `importXml` test helper.
Portlet uploads go through the rendering servlet, which doesn't parse multipart. No other
`MultipartFile` or `MultipartHttpServletRequest` user exists outside the copied Portlet MVC, and
no `portletMultipartResolver` bean is defined.

`MultipartConfigTest` checks the bean, the limits on each servlet, and that the resolver hands an
upload to the controller as the `file` part. Seeded fault: `max-request-size` 200000 on
`MVCDispatcherServlet` fails it. WAR diff: only `commons-fileupload-1.2.1.jar` leaves.

Running portal (uPortal-start on JDK 11, Tomcat 9, HSQLDB), the same script against the tip
(`f3c9d7873`) and against this branch (`c417ad9e0`). It logs in as admin and posts user files
to `/api/import` with the CSRF token:

| Request | Tip | Branch |
| --- | --- | --- |
| 478 bytes | 200, "Imported : p5small.user.xml" | 200, imported |
| 99465 bytes | 200, imported | 200, imported |
| 101465 bytes | 500, `MaxUploadSizeExceededException` (Commons `SizeLimitExceededException`, 101465 > 100000) | 500, `MaxUploadSizeExceededException` (Tomcat `SizeLimitExceededException`, 101465 > 100000) |
| malformed body (the replay's probe) | 400 | 400 |

### P5-c, json-lib

`jsonView` is `MappingJackson2JsonView` with `disableCaching=false`. The 5.17 replay recording
shows json-lib's responses as `application/json;charset=UTF-8` with only the security filters'
`Cache-Control`. Jackson's default (`disableCaching=true`) would add `Cache-Control: no-store`.

A throwaway test rendered the controllers' models (from `UpdatePreferencesServlet`,
`PopularPortletsController`, `GoogleAnalyticsConfigController`) through both views. Equal JSON
values, content type and headers for all of them, except:

* Key order inside `PortletUsage` objects (same value).
* json-lib writes `</` as `<\/` (same string).
* Google Analytics `getData`: json-lib wrote the getters of Jackson's `ObjectNode` (`"nodeType":
  "OBJECT"`, `"array": false` and so on). Jackson writes the stored configuration. `config.jsp`
  defines the URL and never calls it. The replay doesn't request it.

`JsonViewTest` keeps json-lib's recorded output and checks the bean against it. Seeded fault:
`disableCaching=true` fails three tests with `AssertionError: [no-store]`. WAR diff: only
`json-lib-ext-spring-1.0.2.jar` leaves.

The HTTP replay on uPortal-start (run 47535570695, job 145727657591, built uPortal `e3dc3955d`)
then found 25 exchanges of `/api/portletList` and `/api/v4-3/dlm/portletRegistry.json` with
changed bodies. json-lib writes a null bean property as `""` (text), `0` (number), `false`
(Boolean) or `[]` (collection or array), and keeps null for other types and for map values and
list elements. My throwaway models had nulls only in maps. The fix commit adds
`JsonLibCompatibleJsonView` (uPortal-web), a `MappingJackson2JsonView` whose `ObjectMapper` gives
bean properties those defaults, and a `JsonViewTest` case with json-lib 2.2.3's recorded output
for a bean with each kind of null property. Seeded fault: plain `MappingJackson2JsonView` fails
that case. A local replay of the fixed build against 5.17 compared 2387 exchanges with 0
unexplained differences (Tomcat 9, JDK 11, HSQLDB, fresh `portalInit`).

### P5-c, springfox

For the owner, with the flag `org.apereo.portal.rest.swagger.SwaggerConfiguration.enabled`:

* Today, flag off (the default): `/api/swagger-ui.html` serves the Swagger UI page with no APIs,
  `/api/swagger-resources` answers `[]`, and `/api/v2/api-docs` answers 404. Flag on: the page
  lists the APIs and `/api/v2/api-docs` gives the OpenAPI 2 description.
* After the removal: all three paths and `/api/webjars/**` answer 404, whatever the flag says.
* A replacement (springdoc) needs Spring 6 or later, so it can come after the Jakarta step. Nothing
  in uPortal or uPortal-start reads `api-docs` or `swagger-resources`: the only mentions are
  `docs/developer/other/API.md` (and its French copy), the property comment in uPortal-start's
  `uPortal.properties` and the replay's routes. A site loses the browsable page only.

The commit removes the dependencies, `SwaggerConfiguration`, the two static mappings and the nine
`@ApiParam` annotations. The request body format they described for the two preference PUT
endpoints moves to the Javadoc. The WAR loses the 7 springfox jars, `swagger-annotations`,
`swagger-models`, the 2 `spring-plugin` jars and `mapstruct`. The CSRF matcher still exempts
`/api/swagger-ui.html` from the token check. That only matters for unsafe methods on a path that
now answers 404, and removing it would change a cell of the replay's CSRF table, so I left it.

uPortal-start (same branch name): two intended differences, `springfox-removed` and
`springfox-removed-api-docs`, point to the UPGRADING-6.0 section. `spring53-cors-vary` matched only
`swagger-ui.html`'s CORS headers, so it is gone. The property comment in `uPortal.properties` is
gone. A local replay without the entries reported the 15 crawl exchanges and 10 matrix cells, and
with them it reports none (see "Runs").

### P5-h

| Commit | Removed | WAR diff | Check |
| --- | --- | --- | --- |
| CAS Ehcache jar | `cas-client-support-distributed-ehcache` | that jar | the class name appears only as a cache region name, and `securityContext.xml` wires `ProxyGrantingTicketStorageImpl` |
| Spring-WS | bean `webServiceMessageSender`, `spring-ws-core` (also excluded from portlet-ws-util) | `spring-ws-core-3.1.8`, `spring-xml-3.1.8` | seeded fault: the bean back without the jar fails `SpringXmlContextsTest.rootContext` with `ClassNotFoundException` |
| portlet-ws-util | 7 beans in `servicesContext.xml`, `portlet-ws-util` | that jar | no reference to the beans in either repository. `SpringXmlContextsTest` and `checkWarSpringJars` pass |

### P5-d

Direct HttpComponents 4 users in uPortal: the two REST controllers (only the `Content-Type`
header name), `PortletResourceResponseContextImpl` (parses the Content-Type and Content-Language
headers a portlet sets), `DefaultTinCanAPIProvider` (form-encodes GET parameters) and the Soffit
connector with its header providers. The XML beans in `servicesContext.xml` went with P5-h.

* Commit 1: the controllers use Spring's `HttpHeaders`. The other two use HttpCore 5's
  `ContentType`, `BasicHeaderValueParser` and `WWWFormCodec`. A scratch program compared HttpCore
  4.4.16 and 5.4.3 on Content-Type values (case, quoted and unknown charsets, extra parameters,
  lists) and Content-Language values: same results, except that an empty Content-Type throws
  `NullPointerException` instead of `ParseException` (both unchecked, both propagate). For a plain
  tag such as `en-US` both give a null element value, and the portal sets a null locale. That is
  how 5.x behaves, and the change keeps it. Form encoding differs only for `~` (`%7E` before) and
  `*` (`%2A` now), which decode the same. `PortletResourceResponseContextImplTest` passes on the
  old code (run in a worktree) and on the new one. `DefaultTinCanAPIProviderTest` pins the old
  encoding.
* Commit 2: the Soffit connector and its four header providers use HttpClient 5.
  `IHeaderProvider.createHeader` now returns HttpCore 5's `Header` (UPGRADING-6.0.md). The
  timeouts move from `RequestConfig` to the pool's `ConnectionConfig`. `SoffitConnectorControllerTest`
  runs the connector against a JDK `HttpServer`: markup, the providers' headers, a second render,
  a 500, and the Cache-Control rules. It passes on the HttpClient 4 code (worktree) and on the new
  one. A scratch request to a local server shows the only header changes: `User-Agent`
  (`Apache-HttpClient/5.6.4`) and `Accept-Encoding` (`gzip, deflate, x-gzip` for `gzip,deflate`).
  New ArchUnit rule `noHttpClient4`. Seeded check: pointed at `org.apache.hc..`, it reports the
  four moved classes. The Ehcache freeze store gets the connector's new signature (five lines,
  no growth).

person-directory 1.8.16 still brings HttpClient 4.5.10 and HttpCore 4.4.12. Without uPortal's own
declarations the WAR would drop to those, below the CVE-2020-13956 fix, so `uPortal-webapp` keeps
4.5.14 and 4.4.16 through constraints. The WAR's jar list is the same as before P5-d.

I told the coordinator that the connector shuts its pool down on every render, and then withdrew
it: the connector calls `setConnectionManagerShared(true)`, which my scratch program had left out.
The builder is a final field of the controller, a singleton bean, with one pool created in
`init()`. `SoffitConnectorControllerTest.writesTheSoffitsMarkupAndSendsTheProvidersHeaders`
renders twice through the real controller, and both renders pass on the HttpClient 4 code of the
tip and on this branch. So the bug doesn't exist, and nothing goes upstream.

### Runs

| Run | What | Result |
| --- | --- | --- |
| uPortal CI 47535562816 (`e3dc3955d`) | build and tests | red only on the four known Havana tests in `uPortal-events` (JDK 25 job). The JDK 21 job was cancelled by fail-fast |
| uPortal DB copy tool 47535562821 | | failed on a Maven Central 429 while resolving build plugins, before any test |
| uPortal-start HTTP replay 47535570695 (built `e3dc3955d`) | replay against 5.17 | red: the json-lib null defaults, fixed since |
| uPortal-start CI 47535570719 | | green |
| local replay, branch with the springfox commit | without the uPortal-start entries | 15 exchanges and 10 matrix cells reported as lost access, as expected |
| local replay, same build | with the entries | 2387 exchanges, 0 unexplained differences |

Local, JDK 21 and JDK 25: spotless, SpotBugs, and the tests of every changed module. On JDK 21
the same four Havana tests fail in `uPortal-events`. On JDK 25 they passed locally.

## Open

* Springfox: coordinator's decision.
* A replay run on CI with the fixed build: uPortal-start doesn't change, so it needs a manual
  `HTTP replay` run on `refactor/p5-web-cleanups`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I536 | Spring | The readiness survey counted 13 `HandlerInterceptorAdapter` uses. There were 4 of Spring's class. The other 2 extend uPortal's copied Portlet MVC adapter. | **Fixed** (P5-b): the 4 declare `HandlerInterceptor`. An ArchUnit rule blocks new uses. |
| MOD-I537 | Spring | `CommonsMultipartResolver` is gone in Spring 6. commons-fileupload also came in through Cernunnos. | **Fixed** (P5-a): `StandardServletMultipartResolver` with `<multipart-config>` keeping the 100000-byte limit. commons-fileupload excluded in every configuration. |
| MOD-I538 | Spring | json-lib-ext-spring's `JsonView` (abandoned, `javax` only) rendered the layout API's JSON. json-lib writes null bean properties as `""`, `0`, `false` or `[]`. A plain Jackson view changed 25 replay exchanges of the portlet registry. | **Fixed** (P5-c): `JsonLibCompatibleJsonView` keeps json-lib's null defaults and caching headers, checked against json-lib's recorded output and by the replay. |
| MOD-I539 | Build | uPortal called HttpClient 4 directly in 9 classes, and the Soffit `IHeaderProvider` API returned its `Header`. | **Fixed** (P5-d): HttpClient 5 and HttpCore 5. HttpClient 4 stays in the WAR for person-directory, held at 4.5.14 by a constraint. |
| MOD-I540 | Build | portlet-ws-util was called unused, but `servicesContext.xml` built 7 beans from it. None had a user. Spring-WS and the CAS Ehcache ticket storage jar had none either. | **Fixed** (P5-h): the beans and the three dependencies removed. |
