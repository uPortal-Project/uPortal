# P5 web cleanups (P5-a, b, c, d, h)

Branch `refactor/p5-web-cleanups` in uPortal and uPortal-start, from `feat/uportal-6` at
`f3c9d7873` (uPortal) and `56c8c36` (uPortal-start). The work is the rows P5-a, b, c, d and h of
`.claude/modernization/research/jakarta-readiness.md`, section 3. Each item is its own commit, so
the review can drop any of them.

## Status

| Item | State |
| --- | --- |
| P5-b `HandlerInterceptorAdapter` | committed |
| P5-a multipart through Tomcat | committed. Running-portal upload check: see "Open" |
| P5-c json-lib view to Jackson | committed |
| P5-c springfox | waits for the coordinator (removal changes what sites see) |
| P5-h CAS Ehcache jar, Spring-WS, portlet-ws-util | committed, three commits |
| P5-d HttpClient 5 | in progress |

## Corrections to the survey

* P5-b: 4 uses of Spring's `HandlerInterceptorAdapter`, not 13. Two more portlet interceptors
  extend uPortal's own copy in `uPortal-spring-portlet`, which Spring 6 doesn't affect.
* P5-a: commons-fileupload doesn't come only from the resolver. Cernunnos 1.4.0 declares it, and
  only Cernunnos's `CernunnosServlet` and `CernunnosPortlet` use it. uPortal never loads those two.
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
10240 bytes stay in memory, the Commons default. Single files have no limit of their own. The three `NoMultipartDispatcherServlet`s get none, so
portlet requests keep their raw body.

Upload paths found: one, `POST /api/import` (`ImportExportController`, `@RequestParam("file")
MultipartFile`), used by the Import/Export portlet and by uPortal-start's `importXml` test helper.
Portlet uploads go through the rendering servlet, which doesn't parse multipart. No other
`MultipartFile` or `MultipartHttpServletRequest` user exists outside the copied Portlet MVC, and
no `portletMultipartResolver` bean is defined.

`MultipartConfigTest` checks the bean, the limits on each servlet, and that the resolver hands an
upload to the controller as the `file` part. Seeded fault: `max-request-size` 200000 on `MVCDispatcherServlet`
fails it. WAR diff: only `commons-fileupload-1.2.1.jar` leaves.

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

### P5-c, springfox (not done)

`/api/swagger-ui.html` and `/api/webjars/**` are static mappings in `mvcServletContext.xml`, served
whatever `SwaggerConfiguration.enabled` says. The 5.17 replay records `swagger-ui.html` as 200 and
`/api/swagger-resources` as 200 `[]` for every role, and `/api/v2/api-docs` as 404 with the flag
off. Removing springfox changes those responses. In that case my instructions are to propose and
ask. The proposal went to the coordinator, and I wait for the answer.

### P5-h

| Commit | Removed | WAR diff | Check |
| --- | --- | --- | --- |
| CAS Ehcache jar | `cas-client-support-distributed-ehcache` | that jar | the class name appears only as a cache region name, and `securityContext.xml` wires `ProxyGrantingTicketStorageImpl` |
| Spring-WS | bean `webServiceMessageSender`, `spring-ws-core` (also excluded from portlet-ws-util) | `spring-ws-core-3.1.8`, `spring-xml-3.1.8` | seeded fault: the bean back without the jar fails `SpringXmlContextsTest.rootContext` with `ClassNotFoundException` |
| portlet-ws-util | 7 beans in `servicesContext.xml`, `portlet-ws-util` | that jar | no reference to the beans in either repository. `SpringXmlContextsTest` and `checkWarSpringJars` pass |

## Open

* Springfox: coordinator's decision.
* P5-d.
* Running portal: an upload to `/api/import` and one above 100000 bytes, before and after.
* Replay against 5.17 on the paired uPortal-start branch.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I? | Spring | The readiness survey counted 13 `HandlerInterceptorAdapter` uses. There were 4 of Spring's class. The other 2 extend uPortal's copied Portlet MVC adapter. | **Fixed** (P5-b): the 4 declare `HandlerInterceptor`. An ArchUnit rule blocks new uses. |
| MOD-I? | Spring | `CommonsMultipartResolver` is gone in Spring 6. commons-fileupload also came in through Cernunnos. | **Fixed** (P5-a): `StandardServletMultipartResolver` with `<multipart-config>` keeping the 100000-byte limit. commons-fileupload excluded in every configuration. |
| MOD-I? | Spring | json-lib-ext-spring's `JsonView` (abandoned, `javax` only) rendered the layout API's JSON. | **Fixed** (P5-c): `MappingJackson2JsonView` with caching left on, checked against json-lib's recorded output. |
| MOD-I? | Build | portlet-ws-util was called unused, but `servicesContext.xml` built 7 beans from it. None had a user. Spring-WS and the CAS Ehcache ticket storage jar had none either. | **Fixed** (P5-h): the beans and the three dependencies removed. |
