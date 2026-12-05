# Upgrading to uPortal 6.0

uPortal 6.0 moves the persistence, Spring and servlet stacks forward in steps. This page lists
what adopters have to check or change when they upgrade an existing portal. Sections are added
as the steps land.

## Database servers

uPortal 6.0 runs on, and is tuned for, current database servers:

| Database | Minimum version |
| --- | --- |
| PostgreSQL | 18 |
| MySQL | 9.7 LTS |
| MariaDB | 12.3 LTS |
| SQL Server | 2025 |
| Oracle | 23.26 |
| HSQLDB | 2.7.4, for development only |

These are hard minimums. uPortal 6.0 is not tested on older servers and has no workarounds for
them. It does not check the server version, so it may start on an older server, but it fails
wherever it uses a feature that server lacks.

If your 5.17 database runs on an older server, use it as a migration source. The copy tool
(`uPortal-db-migrate`, run with `./gradlew dbMigrate` in uPortal-start) copies 5.17 data from it
into a new server of any supported vendor and checks every table after the copy.

Before it writes a row, the copy tool also checks that the target can store your text. On SQL
Server's default collation, `varchar` columns keep only windows-1252, so emoji or CJK text in
group names, portlet titles, layout names or user attributes doesn't fit. The tool then stops
and reports each such column, the number of rows and the key of one of them.

A text value can also hold half of a character, an unpaired UTF-16 surrogate. HSQLDB and SQL
Server's `nvarchar` columns can store one, and PostgreSQL, MySQL, MariaDB and Oracle can't. The
copy tool warns about these values before it copies, with the column, the number of rows and the
key of one of them, and then copies the rest. The target stores a replacement character in their
place or refuses the row. Neither the warning nor the check after the copy changes what the tool
writes. The check after the copy reports those rows, so they can't pass as copied. Fix the values
in the source database, then copy again with `--clear-target`. To find them, the tool reads every
text column of an HSQLDB source, and every `nchar`, `nvarchar` and `ntext` column of a SQL Server
source, when the target stores UTF-8 or a character set the tool doesn't know. It reads each table
once, before the copy starts. On HSQLDB,
200,000 events (40 million characters) took under 3 seconds.

Dates before 15 October 1582 in an HSQLDB source don't copy exactly. HSQLDB's driver moves them by
the difference between the Julian and Gregorian calendars, and the check after the copy reports
those rows.

A 6.0 portal on SQL Server still creates those `varchar` columns. Until they become `nvarchar`
(MOD-D44), SQL Server changes text that people enter outside windows-1252. A portlet list named
"Λίστα" is stored as "??sta", and each character that has no windows-1252 form becomes `?`.

On MariaDB 11.6 and later, InnoDB's REPEATABLE READ refuses to update a row that another
transaction changed after this one read it ("Record has changed since last read", error 1020).
uPortal runs its layout saves, its counter blocks (`UP_SEQUENCE`) and its cluster locks under READ
COMMITTED on every database. Layout saves of the same user that overlap no longer fail on
MariaDB, and neither do servers that fetch a block of the same counter at the same moment. The
later save replaces the earlier one, as on the other databases. Your database settings don't need
to change.

A user's sessions show a layout reset at their next page load
([Reset My Layout is a web component](#reset-my-layout-is-a-web-component)). They show a layout
change made in another session at their next page load after any sign-in of that user, and no
longer only at their own next sign-in. Before, such a session could save its older copy of the
layout back, which undid a reset or removed the other session's change. A change made in a
session that still shows the older layout still replaces the saved one.

## uPortal classes moved out of Spring's packages

A few uPortal classes used to live in Spring Framework's own packages. They now live under
`org.apereo.portal.spring`, with the rest of the name unchanged. If a Spring context or Java
code in your overlay names one of them, use the new name:

| Old name | New name |
| --- | --- |
| `org.springframework.context.support.PortalPropertySourcesPlaceholderConfigurer` | `org.apereo.portal.spring.context.support.PortalPropertySourcesPlaceholderConfigurer` |
| `org.springframework.web.client.interceptors.BasicAuthInterceptor` | `org.apereo.portal.spring.web.client.interceptors.BasicAuthInterceptor` |
| `org.springframework.web.client.interceptors.ZeroLeggedOAuthInterceptor` | `org.apereo.portal.spring.web.client.interceptors.ZeroLeggedOAuthInterceptor` |
| `org.springframework.web.client.interceptors.Headers` | `org.apereo.portal.spring.web.client.interceptors.Headers` |

Bean ids, such as `primaryPropertyPlaceholderConfigurer`, are unchanged. The classes log under
their new names.

## Spring Portlet MVC is now part of uPortal

Spring Framework 5 dropped Spring Portlet MVC, and Spring Web Flow 2.5 dropped its portlet
support. uPortal's own portlets use both, so uPortal now keeps the parts it uses in a module of
its own, `uPortal-spring-portlet`. The code is copied from `spring-webmvc-portlet`
4.3.30.RELEASE and from the portlet packages of `spring-webflow` 2.4.8.RELEASE, with only the
package names changed. The `spring-webmvc-portlet` jar is no longer in the uPortal web
application.

This affects what runs inside the uPortal web application: `WEB-INF/portlet.xml`, the portlet
Spring contexts in `properties/contexts/portlet`, and Java code in your uPortal overlay. Replace
the package prefixes as follows:

| Old package prefix | New package prefix |
| --- | --- |
| `org.springframework.web.portlet` | `org.apereo.portal.spring.web.portlet` |
| `org.springframework.webflow.mvc.portlet` | `org.apereo.portal.spring.webflow.mvc.portlet` |
| `org.springframework.webflow.context.portlet` | `org.apereo.portal.spring.webflow.context.portlet` |

With these prefixes, `org.springframework.web.portlet.DispatcherPortlet` becomes
`org.apereo.portal.spring.web.portlet.DispatcherPortlet`, and
`org.springframework.webflow.mvc.portlet.FlowHandlerAdapter` becomes
`org.apereo.portal.spring.webflow.mvc.portlet.FlowHandlerAdapter`. uPortal's two
`DispatcherPortlet` subclasses moved into the same package:

| Old name | New name |
| --- | --- |
| `org.springframework.web.portlet.ForwardingDispatcherPortlet` | `org.apereo.portal.spring.web.portlet.ForwardingDispatcherPortlet` |
| `org.springframework.web.portlet.HeaderHandlingDispatcherPortlet` | `org.apereo.portal.spring.web.portlet.HeaderHandlingDispatcherPortlet` |

Only the classes uPortal uses were copied. These classes of `spring-webmvc-portlet` have no
counterpart: `PortletRequestUtils`, `StaticPortletApplicationContext`,
`ParameterHandlerMapping`, `ParameterMappingInterceptor`,
`PortletModeParameterHandlerMapping`, `PortletModeParameterLookupKey`,
`SimpleMappingExceptionResolver`, `SimplePortletHandlerAdapter`, `SimplePortletPostProcessor`,
`UserRoleAuthorizationInterceptor`, `CommonsPortletMultipartResolver`,
`DefaultMultipartActionRequest`, `ParameterizableViewController`,
`PortletModeNameViewController` and `PortletWrappingController`. Web Flow's
`PortletMvcViewFactory` has no counterpart either.

The copied classes log under their new package names. If your logging configuration sets
levels for the old packages, change it to the new ones. This includes the "page not found"
category, now `org.apereo.portal.spring.web.portlet.PageNotFound`.

Portlet applications deployed as separate web applications (Announcements, Calendar and the
other portlet WARs) are not affected: they bring their own Spring jars.

## Spring XML files use the unversioned schemas

uPortal's Spring XML contexts and Web Flow definitions now refer to the unversioned schemas, such
as `http://www.springframework.org/schema/beans/spring-beans.xsd` instead of
`spring-beans-3.1.xsd`, and `spring-security.xsd` instead of `spring-security-4.2.xsd`. Spring
resolves an unversioned schema to the one that matches the jar on the classpath. The files keep
working as the Spring version moves.

If your overlay adds or replaces Spring contexts, make the same change there. It is required for
files that use the `security` namespace, because Spring Security 5 refuses to load a file that
refers to `spring-security-4.2.xsd` or an older version. For the other namespaces it is
recommended. Spring still maps the old versioned names to the current schema.

## The view-rendering servlet moved into uPortal

`WEB-INF/web.xml` declares the servlet that renders the views of uPortal's own portlets. Spring
Framework 5 removed its class, so uPortal now has its own copy:

| Old name | New name |
| --- | --- |
| `org.springframework.web.servlet.ViewRendererServlet` | `org.apereo.portal.spring.web.servlet.ViewRendererServlet` |

If your overlay replaces `web.xml`, change the `servlet-class` of the `ViewRendererServlet`
servlet. Keep the servlet name and its mapping (`/WEB-INF/servlet/view`): uPortal's portlets
forward to that path.

## Servlet controllers are mapped by RequestMappingHandlerMapping

The servlet contexts for login and logout (`authenticationServletContext.xml`), page rendering
(`renderingServletContext.xml`, `jsonRenderingServletContext.xml`) and the `/s/*` redirection
service (`redirectionServletContext.xml`) now map their controllers with Spring MVC's
`RequestMappingHandlerMapping` and `RequestMappingHandlerAdapter`. Spring Framework 5 removed the
`DefaultAnnotationHandlerMapping` and `AnnotationMethodHandlerAdapter` they used before. URLs are
unchanged.

One answer changes. A GET for a path under `/api/` that no controller maps now answers 404 Not
Found. uPortal 5.17 answered 405 Method Not Allowed with `Allow: POST`, because the `/api`
dispatcher also loaded the page-rendering mapping, whose catch-all accepted POST. A client that
took a 405 as a sign that an API exists should expect a 404 for paths that never existed.

If your overlay replaces one of these files, make the same change. The old mapping's
`useDefaultSuffixPattern` property is called `useSuffixPatternMatch` on the new one. If you added
your own `@Controller` to one of these servlets and it reads
`HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE`, note that the new mapping sets it to the
whole path within the servlet, not just the part the pattern's wildcards matched.

## The `/resources/*` servlet is gone

`web.xml` no longer declares Spring Web Flow's `org.springframework.js.resource.ResourceServlet`
on `/resources/*`. It served static files packaged in jars such as `spring-js`, nothing in uPortal
requested them, and Web Flow 2.5 removed the class. If your overlay links to files under
`/uPortal/resources/`, serve them from the web application instead.

## Tomcat reads file uploads

The `multipartResolver` bean in `mvcContext.xml` is now Spring's
`StandardServletMultipartResolver`, which lets the servlet container parse multipart requests.
Spring 6 removed the `CommonsMultipartResolver` that uPortal used before, and the
`commons-fileupload` jar is no longer in the web application.

The upload limit moved from the bean's `maxUploadSize` property to `web.xml`. A request to
`/api/import` may still hold 100000 bytes. The limit is in the `<multipart-config>` of
`MVCDispatcherServlet`. The servlets on `/Login`, `/health-check` and `/api/analytics` have
the same limit. If your overlay changed `maxUploadSize`, set `<max-request-size>` in `web.xml`
instead. Tomcat's `maxPartCount` on the connector in `server.xml` still limits the number of
parts.

Spring now hands a multipart `PUT`, `PATCH` or `DELETE` to these servlets to Tomcat to parse.
Commons parsed `POST` only.
`MultipartFile.getOriginalFilename()` now returns the name as the browser sent it, path included.
Commons cut the path.

Filters now see the form fields of a multipart request to these servlets, because Tomcat parses
the body when a filter calls `getParameter`. So the CSRF check accepts the token as a `_csrf` form
field in a multipart `POST` to `/api/import`, as well as in the `X-CSRF-TOKEN` header. Before 6.0
only the header worked there. A request without a valid token is still refused with 403. In the
same way, `/Login` accepts the user name and password as multipart form fields, and the filter that
refuses a repeated `ticket` parameter now checks multipart bodies too.

## The `jsonView` bean uses Jackson

The `jsonView` bean in `mvcViews.xml` is now `org.apereo.portal.web.view.JsonLibCompatibleJsonView`,
a `MappingJackson2JsonView` that writes null bean properties as json-lib did (`""`, `0`, `false`
or `[]`, by type). The `json-lib-ext-spring` jar is gone. The layout API (`/api/layout`) and Popular Portlets give the
same JSON as before. The `getData` resource URL of the Google Analytics configuration portlet now
answers with the stored configuration. json-lib wrote the getters of Jackson's node class there
instead. The portlet's page doesn't call that URL.

If your overlay has a view or a controller that uses `net.sf.json.spring.web.servlet.view.JsonView`,
use `MappingJackson2JsonView` instead. Cernunnos still brings the `json-lib` jar itself.

If your overlay puts its own objects in a `jsonView` model, check types that none of uPortal's
models use. Jackson writes a `Date` as milliseconds, where json-lib wrote an object of its fields.
It also writes a `Float` or a `BigDecimal` with its own digits and scale.

## The HTTP client beans are gone

`servicesContext.xml` no longer defines the beans `httpClient`, `httpConnectionManager`,
`httpParams`, `httpConnectionParamBean`, `clientParamBean`, `clientHttpRequestFactory`,
`restTemplate` and `webServiceMessageSender` (Spring-WS). Nothing in uPortal or uPortal-start used
them, and the TinCan providers in `tincanAPIContext.xml` build their own `RestTemplate`. The
`portlet-ws-util` jar, which held the client and the connection manager classes, is gone too.

If your overlay refers to one of these beans, define it in your own Spring XML.
`DefaultTinCanAPIProvider.setRestTemplate` is `@Autowired`: an overlay that defines a TinCan
provider without a `restTemplate` property used to get the `restTemplate` bean, and now fails at
startup. Give it a `restTemplate` property, as `tincanAPIContext.xml` does.

The CAS client jar `cas-client-support-distributed-ehcache` is gone, and with it
`org.jasig.cas.client.proxy.EhcacheBackedProxyGrantingTicketStorageImpl`. uPortal's
`securityContext.xml` uses `ProxyGrantingTicketStorageImpl`, which keeps proxy-granting tickets in
memory. If your overlay wired the Ehcache storage to share the tickets in a cluster, it no longer
starts. Use `ProxyGrantingTicketStorageImpl` and route a user's CAS proxy callbacks to the node
that holds the session, or bring the jar back in your overlay until the cache work replaces
Ehcache.

## The Swagger UI is gone

uPortal 6.0 no longer contains springfox, so it doesn't serve the Swagger UI or a generated
description of its REST APIs. springfox is no longer maintained and has no release for Spring 6.

| Path | uPortal 5.17, flag off (the default) | uPortal 5.17, flag on | uPortal 6.0 |
| --- | --- | --- | --- |
| `/uPortal/api/swagger-ui.html` | the Swagger UI page, with no APIs listed | the Swagger UI page | 404 |
| `/uPortal/api/swagger-resources` | `[]` | the list of API descriptions | 404 |
| `/uPortal/api/v2/api-docs` | 404 | the OpenAPI 2 description | 404 |
| `/uPortal/api/webjars/**` | the Swagger UI's scripts and styles | the same | 404 |

The flag is `org.apereo.portal.rest.swagger.SwaggerConfiguration.enabled`. It no longer does
anything, so remove it from `uPortal.properties`. Nothing in uPortal or uPortal-start reads the
generated description. A replacement, such as springdoc, needs Spring 6 or later, so it can come
only after the Jakarta step. `docs/developer/other/API.md` describes the APIs meanwhile.

## The Soffit connector uses HttpClient 5

`SoffitConnectorController` fetches a soffit's markup with Apache HttpClient 5 instead of
HttpClient 4. `IHeaderProvider.createHeader` now returns `org.apache.hc.core5.http.Header`. If
your overlay has its own header provider, change its imports from `org.apache.http.Header` and
`org.apache.http.message.BasicHeader` to `org.apache.hc.core5.http.Header` and
`org.apache.hc.core5.http.message.BasicHeader`.

The connector still allows 10 seconds to connect and to read, and keeps the connection limits
(`maxConnectionsPerRoute` and `maxConnectionsTotal` in `portal.properties`). It checks a pooled
connection that has been idle for 2 seconds before using it, and keeps idle connections open until
the soffit closes them, as before. One limit is new: a render that waits for a free pooled connection gives up
after 3 minutes, HttpClient 5's default. HttpClient 4 waited without a limit. The requests to the
soffit carry HttpClient 5's `User-Agent` and `Accept-Encoding` headers.

## Spring Framework 5.3

uPortal now runs on these versions:

| Library | uPortal 5.17 | uPortal 6.0 |
| --- | --- | --- |
| Spring Framework | 4.3.30 | 5.3.39 |
| Spring Security | 4.2.20 | 5.8.16 |
| Spring Web Flow | 2.4.8 | 2.5.1 |
| Spring Session | 1.3.5 | 2.7.4 |
| Spring LDAP | 2.3.4 | 2.4.4 |
| Spring-WS | 2.1.2 | removed |

Nothing in the portal used Spring-WS, so it is no longer in the web application. A portlet that
needs it brings it in its own WAR.

Spring Security keeps its 5.x defaults. Its settings that prepare for Spring Security 6 come in
later releases.

If your overlay or a portlet deployed inside the portal web application has its own Java code or
Spring XML, check it against the Spring Framework 5 and Spring Security 5 migration notes. Spring 5
removed, among others, Spring Portlet MVC (uPortal's own copy is described above), the
`orm.hibernate3` package, `DefaultAnnotationHandlerMapping` and `AnnotationMethodHandlerAdapter`.

### URL suffixes under `/api`

Spring 5.3 no longer adds a file extension to the paths it maps. A request for `/api/groups.json`
or `/api/groups.xml` used to reach the controller mapped to `/api/groups`, and now answers 404 Not
Found. Use the paths the controllers declare:

| 5.17 also answered | Use |
| --- | --- |
| `/api/groups.json`, `/api/groups.xml` | `/api/groups` |
| `/api/v5-0/people/me.json` | `/api/v5-0/people/me` |
| `/api/v5-0/people/{username}.json` | `/api/v5-0/people/{username}` |

Paths that uPortal declares with their extension, such as `/api/people.json`, `/api/portlets.json`
and `/api/v4-3/dlm/layout.json`, are unchanged.

A dot in the last part of the path is now part of the value. `/api/v5-0/people/john.smith`
looks up the user `john.smith`. uPortal 5.17 cut the name at the dot and looked up `john`.

### Sessions stored in Redis

* Sessions that Spring Session stored in Redis are lost at the upgrade, so everyone is signed out
  once. They hold serialized Spring Security 4 objects, which Spring Security 5 can't read. Delete
  the `spring:session:*` keys when you upgrade. Sessions Tomcat saved to disk hold the same
  objects and are dropped too.
* uPortal connects to Redis with Lettuce instead of Jedis. The `org.apereo.portal.session.redis.*`
  settings are unchanged, with one difference: `org.apereo.portal.session.redis.timeout` (in
  milliseconds) is now the time a Redis command may take. When it is not set, Lettuce allows 60
  seconds, where Jedis allowed 2 seconds. Set it to `2000` to keep the old limit.
  `org.apereo.portal.session.redis.database` applies to standalone and sentinel servers. A Redis
  cluster has only database 0.
* If your overlay defines its own `RedisConnectionFactory` with `JedisConnectionFactory`, add Jedis 3
  to the web application or move it to `LettuceConnectionFactory`.

### Logging

Spring 5 includes its own commons-logging jar, `spring-jcl`. uPortal leaves it out and keeps
`jcl-over-slf4j`, so libraries that log through commons-logging still go to SLF4J and Logback as
before. If your overlay adds Spring jars, exclude `org.springframework:spring-jcl` there too:
both jars define the `org.apache.commons.logging` classes.

## uPortal-start runs Tomcat 9

uPortal-start installs Tomcat 9.0 instead of 8.5, and these answers look different:

* Tomcat's own error pages, such as the 404 page for a missing file, show the Tomcat version,
  now 9.0. They showed 8.5 before. To hide the version, set
  `showServerInfo="false"` on the `ErrorReportValve` in `server.xml`.
* JSON error responses from the `/api` controllers (401, 403 and 404) say
  `Content-Type: application/json;charset=UTF-8`. On Tomcat 8.5 the same responses said
  `charset=ISO-8859-1`, although their bodies were UTF-8. A client that decodes by the declared
  charset now reads non-ASCII characters correctly.

## Pluto's shared jars come from uPortal

uPortal now builds Apache Pluto 2.1.0-M3 from its own copy of the sources (`uPortal-pluto`) and
fixes it there. uPortal-start's `tomcatConfig` (which `tomcatInstall` runs) puts uPortal's build of
three Pluto jars in Tomcat's `shared/lib`: `uPortal-pluto-container-api`,
`uPortal-pluto-container-driver-api` and `uPortal-pluto-taglib`, with uPortal's version. They
replace Apache's `pluto-container-api`, `pluto-container-driver-api` and `pluto-taglib` 2.1.0-M3.
The portlet API jar is unchanged.

The first fix is in the driver API's `PortletServlet` (MOD-I350). Each portlet registers with the
portal from a timer once the portal has started. A request for a portlet that hadn't registered
yet took that portlet out of service until Tomcat restarted, so a page rendered just after a
restart could break Simple Content or another portlet until the next restart. Now such a request
has the portlet registered at once and waits up to 10 seconds for that, after which Tomcat refuses
the portlet for one second only.

A site that fills `shared/lib` itself, such as in its own container image, replaces the three
Apache jars with uPortal's (`org.jasig.portal:uPortal-pluto-*` in Maven Central, the same version
as uPortal) to get the fix. Keep only one of each pair, because Apache's and uPortal's jars hold the
same classes. `tomcatConfig` removes the Pluto jars an earlier run put in `shared/lib` before it
copies the new ones. `-PsharedPluto=apache` keeps Apache's jars, and uPortal-start uses them by
default with a released uPortal 5.17, which doesn't publish uPortal's.

## Portlet WARs are transformed from javax to jakarta

uPortal 6 is moving to Tomcat 10.1 and later, where the Servlet, JSP, EL and WebSocket APIs are in
`jakarta` packages. Portlets keep compiling against `javax.portlet` and `javax.servlet`: a portlet
built for uPortal 5 is built the same way for uPortal 6. uPortal-start transforms each portlet WAR
to the `jakarta` names when it builds it (ADR 0011), and the portal provides a `javax.portlet` API
in Tomcat's `shared/lib` that is compiled against `jakarta.servlet`.

For now the step is opt-in, because uPortal itself is still on `javax`: `./gradlew
-PjakartaTransform assemble` writes each bundled portlet's transformed WAR to
`overlays/<name>/build/jakarta`. For a portlet WAR you build or deploy yourself, run the same step:

```sh
./gradlew -PjakartaTransform jakartaTransformWar -PjakartaWar=/path/to/MyPortlet.war
```

It writes `build/jakarta/MyPortlet.war` and a report, `build/reports/jakarta-transform-MyPortlet.txt`.
Read the report's "Needs a look" list. The step fails when a class, JSP, descriptor or service file
in the output still names `javax.servlet`, `javax.el` or `javax.websocket`. If nothing loads that
file in your deployment, accept it with a reason in uPortal-start's
`overlays/jakarta-transform-excludes.txt`. Otherwise fix the WAR. uPortal-start's
`docs/jakarta-war-transform.md` describes the report and the excludes.

The step renames and keeps these packages:

* It renames `javax.servlet` (with JSP and JSTL), `javax.el`, `javax.websocket` and
  `javax.security.auth.message`, in classes, string constants, descriptors, TLDs, JSPs,
  properties and service files.
* It leaves `javax.portlet`, `javax.persistence`, `javax.mail`, `javax.annotation`,
  `javax.transaction` and `javax.xml.bind` as they are. A WAR that uses them keeps packaging those
  APIs, with one exception, `javax.annotation`.
* Tomcat 9 gave every webapp the JSR-250 API (`javax.annotation.Resource`, `PostConstruct`,
  `PreDestroy`). Tomcat 10.1 and 11 give only `jakarta.annotation`. With `-PjakartaTransform`,
  uPortal-start's `tomcatConfig` puts `javax.annotation-api` 1.3.2 in Tomcat's `shared/lib` for
  that reason. A site that fills `shared/lib` itself adds that jar there or to its WAR. Without
  it, Spring ignores `@Resource` and
  `@PostConstruct` without an error. The report says when a WAR uses them without the API.
* It drops the signature of each jar it changes.
* It doesn't see class names that your code builds from strings at run time, such as
  `"javax." + "servlet"`. Search your source for them.

Your WAR must not package the Servlet, JSP, EL or Portlet API jars. The report lists any it finds.
The Servlet 6 and Pages 4.0 removals still apply to a transformed WAR: a method that Tomcat 10.1
or 11 removed, such as `HttpSession.getValue`, fails at run time. uPortal-start's
`removedApiScan` lists such uses in the bundled WARs.

## The resource-server classes are part of uPortal, and the page cache is gone

The uPortal WAR no longer contains the `resource-server-api` and `resource-server-utils` jars,
which have no Jakarta release. uPortal has its own copy of the classes it used:

| resource-server 1.5.3 | uPortal 6.0 |
| --- | --- |
| `org.jasig.resourceserver.aggr.ResourcesDao`, `ResourcesDaoImpl`, `AggregationException` | `org.apereo.portal.utils.web.resource` |
| `org.jasig.resourceserver.aggr.om.*` (the `skin.xml` model) | `org.apereo.portal.utils.web.resource.om` |
| `org.jasig.resourceserver.utils.aggr.ResourcesElementsProvider`, `ResourcesElementsProviderImpl`, `ResourcesElementsProviderUtils` | `org.apereo.portal.utils.web.resource` |
| `org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter` | `org.apereo.portal.utils.web.resource` |

Change the imports and the class names in Spring XML of your own code that uses them. The classes
behave as before. The `skin.xml` format and its namespace don't change. The system property that
turns aggregation off keeps its name, `org.jasig.resourceserver.utils.aggr.aggregated_theme`. The
servlet context attribute that holds the provider is now named after the new class,
`org.apereo.portal.utils.web.resource.ResourcesElementsProvider`.

The other resource-server classes are gone from the portal:

* The `rs` JSP taglib (`http://www.jasig.org/resource-server`). uPortal's `include.jsp` no longer
  declares it, and no uPortal JSP used it. A JSP of yours that declares it or uses an `rs:` tag
  doesn't compile any more. Remove the declaration and the tags.
* The page cache filter (`ConfigurablePageCachingFilter`). It kept every script and stylesheet
  response in memory when aggregation was on. Its cache,
  `org.apereo.portal.utils.cache.ConfigurablePageCachingFilter.PAGE_CACHE`, is gone from
  `ehcache.xml`. If you keep your own `ehcache.xml`, delete that entry.

### Your own `web.xml`

* Remove the `pageCachingFilter` filter and its mapping. With them the portal doesn't start,
  because the Spring bean they point to is gone.
* Add the declaration of the servlet named `default` from uPortal's `web.xml`. It turns on
  `precompressed` (below). It replaces the declaration in Tomcat's `conf/web.xml`, so if you
  changed the default servlet there (such as `sendfileSize` or `fileEncoding`), repeat those
  settings in it. It names Tomcat's servlet class. The WAR runs on Tomcat only.

### Compression

The page cache compressed scripts and stylesheets itself. Tomcat compresses responses only up to
the size where it switches to sendfile (48 KB by default), so without the page cache the large
files would be sent uncompressed. Instead the build writes a `.gz` copy beside the aggregated
files (`*.aggr.min.js`, `*.aggr.min.css`), the files the aggregated skin loads from uPortal itself
(`resource="true"` in `skin.xml`, such as the 142 KB `/webjars/jstree/dist/jstree.min.js`), and the
compiled Respondr skins (`media/skins/respondr/*.css`, such as the 512 KB `defaultSkin.css`). Tomcat sends the copy to a
client that accepts gzip, and the plain file to one that doesn't.

* Tomcat sends `<file>.gz` whenever it exists. It doesn't compare it with `<file>`, and it takes
  the `ETag` and `Last-Modified` from `<file>`. So when you replace or edit a script or stylesheet
  in the deployed portal, or your build compiles a skin over one of uPortal's (such as your own
  `defaultSkin.scss`), write its `.gz` again (`gzip -kf <file>`) or delete it. Otherwise browsers
  that accept gzip get the old content.
* uPortal-start's build rewrites the `.gz` of each skin file it compiles or copies, and deletes a
  `.gz` whose file is gone. A skin compiled somewhere else, such as by the Dynamic Respondr Skin
  portlet at run time, has none. Over 48 KB it is sent uncompressed, unless you write
  `<file>.gz` beside it, let a proxy compress it, or set `useSendfile="false"` on the connector.
  Tomcat then compresses large files on each request, which costs CPU.
* A proxy or CDN in front of the portal must keep one copy per `Accept-Encoding`. The responses
  now say `Vary: accept-encoding`. A `304 Not Modified` answer doesn't repeat it.
* With aggregation turned off, the page cache did nothing. Now a file that has a `.gz`, such as
  `defaultSkin.css`, also goes out compressed with `Vary: accept-encoding` then.

### Headers

The page cache also replaced the headers of the aggregated files. For `*.aggr.min.js` and
`*.aggr.min.css`, uPortal now sends:

* `Cache-Control: public, max-age=31536000` and an `Expires` a year ahead, where it sent
  `max-age=0` and an `Expires` of the request time. Browsers and proxies keep these files for a
  year. Their names change with their content, so a new release doesn't reuse a cached copy.
* Tomcat's weak `ETag` (`W/"<length>-<date>"`) and the file's `Last-Modified`, where the page cache
  sent its own strong `ETag` and the time it cached the response.
* `Vary: accept-encoding`.

The name of each aggregated file is a hash of its content. A changed skin gets new URLs. Web
component modules under `/webcomponents/assets/` also have hashed names and get the same year.
Every other script and stylesheet, such as `defaultSkin.css`, a skin you build yourself and the
libraries under `/webjars/` and `/rs/`, keeps its name when it changes. These still say
`max-age=0`, now as `public, max-age=0`, so browsers check them on each use as before. With
aggregation turned off, uPortal sends no `Cache-Control` for any of them, as before.

## Fixes made after uPortal 5.17.9

* The portal's analytics script (`scripts/portal-analytics.js`) no longer stops Bootstrap drop-down
  menus from opening (uPortal f301239691).

## Favorites is a web component

The Favorites channel (`favorites`) was the Favorites portlet. It is now a **Web Component**
channel that renders `<up-favorites>`, with its data from the new REST API
`/api/v6-0/favorites`. Users see the same list; reordering and removing happen in place instead
of in the portlet's EDIT mode.

Existing portals keep their Favorites portlet definition until it is converted. Convert it by
importing uPortal-start's `data/base/portlet-type/Web_Component.portlet-type.xml`, then its
`data/base/portlet-definition/favorites.portlet-definition.xml` (or your copy of it), which
updates the channel in place; see
[Converting existing Favorites channels](developer/web-components/README.md#converting-existing-favorites-channels)
for definitions with another fname or customized preferences. The Favorites portlet itself will
be removed in a later release.

Unsafe requests to the new `/api/v6-0/` REST APIs need Spring Security's CSRF token (or an OIDC
bearer token), like every unsafe request under `/api` (see
[Unsafe requests to `/api` need the CSRF token](#unsafe-requests-to-api-need-the-csrf-token)).

## Popular Portlets is a web component

The Popular Portlets channel (`popular-portlets`, titled "Most Popular Apps") was the
PopularPortlets portlet, a DataTables table. It is now a **Web Component** channel that renders
`<up-popular-portlets>`, with its data from the new REST API `/api/v6-0/popular-portlets`. Users
see the same table: the choice of previous days, a link and count for each portlet, sorting,
the Title and # Times filters, and paging. The differences:

* A filter keeps the rows it names. The portlet's filters kept the right number of rows but
  showed other portlets once the table was sorted.
* A portlet without a description has no tooltip. The portlet showed
  `[no description available]`.
* Choosing other days keeps the sort, the filters and the rows per page, and shows the first
  page.

The texts the portlet's script had in English are new `popular.portlets.*` keys in
`Messages.properties`. Translations that lack them show the English text.

Existing portals keep their PopularPortlets definition until it is converted. Convert it by
importing uPortal-start's `data/base/portlet-type/Web_Component.portlet-type.xml`, then its
`data/base/portlet-definition/popular-portlets.portlet-definition.xml` (or your copy of it). A
definition with another fname needs the type `Web Component`, the framework descriptor
`WebComponent` and the parameters `webComponent.tagName` and `webComponent.moduleUrl`, both
`up-popular-portlets`. See
[Converting existing Popular Portlets channels](developer/web-components/README.md#converting-existing-popular-portlets-channels).
The PopularPortlets portlet itself will be removed in a later release.

## Password Management is a web component

The Password Management channel (`passwordmgr`) was the `SelfEditAccount` portlet, the
`self-edit-account` Web Flow. It is now a **Web Component** channel that renders
`<up-self-edit-account>`, with its data from the new REST API `/api/v6-0/account`. Users see the
same account details. Users allowed to edit their own local account (`UP_USERS` `EDIT_USER` on
`SELF`, and `EDIT_USER_ATTRIBUTE` on each attribute) get the same Edit button, form, labels and
"Account Updated" message. Saved details still show from the next login. What changed:

* A new password needs the current password. The portlet changed the password without asking
  for it.
* A confirmation that differs from the new password is refused with "Passwords must match". The
  portlet saved the password field whatever the confirmation said, because its check never ran.
* The form's "Add Preference" link is gone. Saving always ignored what it added.
* The form shows the user name, read-only, above the password fields. The user name has the
  `autocomplete` hint `username`, the current password `current-password` and the new one and
  its confirmation `new-password`. These four inputs are in a form in the page's own DOM, not
  the component's shadow root, so browser password managers can fill them and offer to save the
  new password.
* The form offers one text field per attribute. A custom `accountEditAttributes` list in
  `userContext.xml` that uses choice or multi-value inputs is shown as text fields that edit the
  first value only.

The project owner approved the first two (MOD-D45). The portlet's flow, kept until the
channel is converted, has the same checks (see the sections on the account forms below).

The API acts on the signed-in user only and never takes a user name from the request. Guests get
401, and a change needs the CSRF token of the user's own session (or a bearer token). No answer
contains a password.

Existing portals keep their Password Management definition until it is converted. Convert it by
importing uPortal-start's `data/base/portlet-type/Web_Component.portlet-type.xml`, then its
`data/base/portlet-definition/passwordmgr.portlet-definition.xml`, which updates the channel in
place. For a definition with another fname, make these changes and keep everything else:

* the type to `Web Component`, and the descriptor to the framework portlet `WebComponent`;
* add the parameters `webComponent.tagName=up-self-edit-account` and
  `webComponent.moduleUrl=up-self-edit-account`.

The `SelfEditAccount` portlet, its `self-edit-account` flow and `SelfEditAccount-portlet.xml` will
be removed in a later release. `UserAccountHelper` stays, because the API, the User
Administration, forgot-password and reset-password flows and the tenant manager use it.

## Reset My Layout is a web component

The Reset My Layout channel (`reset-my-layout`) was the ResetMyLayout portlet, a Spring Web Flow.
It is now a **Web Component** channel that renders `<up-reset-my-layout>`. The element reads the
signed-in user's name from `GET /api/v6-0/layout/reset` and resets that user's layout with
`POST /api/v6-0/layout/reset`. The request contains no user name or ID. The API resets only the
layout of the session's user, and guests get 401. Users see the same steps and text. The first
step explains the reset and offers Reset Now. The confirmation shows the user's name, with Reset
Layout and Cancel. After the reset, the channel says Success and offers Continue. Every session
of the user shows the default layout at its next page load, the page that reset included. The
portlet showed it only from the user's next sign-in. The note under the description now says that
the default layout shows the next time a page loads.

Some things look different:

* The confirmation has one "Reset User Layout" heading. The portlet's second heading, a link with
  the user's name that cancelled, is gone.
* Failures show a message in the channel: the user's name could not be loaded (with Try again),
  the reset failed, or the session has expired.

A channel whose definition names the `ResetMyLayout` framework portlet keeps rendering the
portlet until it is converted. Convert it by importing uPortal-start's
`data/base/portlet-type/Web_Component.portlet-type.xml` (if the Favorites conversion has not
imported it already), then its `data/base/portlet-definition/reset-my-layout.portlet-definition.xml`.
The import updates the channel by fname and keeps its ID, permissions and layout placements. A
definition with another fname is converted by the same changes: the type becomes `Web Component`
with the `WebComponent` framework portlet, and two parameters are added, `webComponent.tagName`
and `webComponent.moduleUrl`, both `up-reset-my-layout`. The ResetMyLayout portlet, its context
and its flow will be removed in a later release.

Administrators still reset other users' layouts in User Administration. That flow,
`reset-user-layout`, is unchanged, except that the user's sessions also show the default layout
at their next page load.

## Background Preference is a web component

The Background Preference channel (`background-preference`) was the backgroundPreference portlet.
It is now a **Web Component** channel that renders `<up-background-preference>`. The element
reads the offered images and the user's choice from
`GET /api/v6-0/background-preference/{fname}` and saves a choice with a `PUT` to the same path.
The API accepts only one of the offered images (or none), and answers anything else with 400.
Guests get 401.

Users see the same control: "Change Background Image" opens a list of None and the images with
their thumbnails, and the chosen image shows behind the page at once and on every page after.
Some things are different:

* The background is set through one stylesheet that the element adopts into the page
  (`document.adoptedStyleSheets`), not through `<style>` elements, so a Content-Security-Policy
  that forbids inline styles no longer blocks it.
* The element applies the background after it has loaded the choice, so it appears a moment
  after the page.
* None removes the chosen image, and the skin's own background shows, as after a reload with the
  portlet. The portlet also set the page's background color to transparent when an image was
  chosen, until the next page.
* "Change Background Image" and "None" are messages now (`background.preference.change`,
  `background.preference.none`), translated into French and Spanish.

The preferences keep their names and meaning: `defaultBackgroundImages`,
`defaultBackgroundThumbnailImages`, `backgroundImageCaptions`,
`defaultBackgroundContainerSelector`, and the `mobile*` versions for users in the "Mobile Device
Access" group. Paths may still contain `${portalContext}`. The user's choice is still the
`defaultSelectedBackgroundImage` (or `mobileSelectedBackgroundImage`) preference of their portlet
entity, so choices made with the portlet stay. The container selector defaults to
`body.portal #portalPageBody::before` (`body.portal #portalPageBody` for mobile), as the
portlet's `portlet.xml` did, and must be one CSS style rule's selector. `applyOpacityTo` and
`opacityCssValue` were never used by the portlet's view and are ignored.

To convert an existing portal, import uPortal-start's Web Component portlet type (if another
conversion has not imported it already), then its
`data/quickstart/portlet-definition/background-preference.portlet-definition.xml`. The import
updates the channel by fname and keeps its ID, layout placements and users' choices. A
definition with another fname is converted by the same changes: the type becomes `Web Component`
with the `WebComponent` framework portlet, and two parameters are added,
`webComponent.tagName` and `webComponent.moduleUrl`, both `up-background-preference`. The
backgroundPreference portlet, `ViewBackgroundPreferenceController` and its JSP stay in this
release for definitions that are not converted yet, and will be removed later.

## The user locale selector is a web component

The User Locales Selector channel (`user-locales-selector`) was the `UserLocale` portlet, a Web
Flow. It is now a **Web Component** channel that renders `<up-user-locale>`, with its data from
the new REST API `/api/v6-0/locale`. Users see the same list of the portal's languages, and
Update still reloads the page in the chosen language. A signed-in user's choice is stored, and a
guest's lasts the session, as before. What changed:

* Each language is named in its own language, then in the user's current language when that reads
  differently: "Français (French)" for an English user, "English (anglais)" for a French one. A
  user who can't read the current language can still find their own. The browser supplies each
  own name, so a language added to `portal_locales` doesn't need a new message.

* A user who hasn't chosen a language sees the one the page is in checked. The portlet checked
  none until the user saved a choice.
* The flag icons next to the languages are gone. A flag stands for a country, and several
  countries share a language.
* The API accepts only the locales in `org.apereo.portal.i18n.LocaleManager.portal_locales`, and
  answers 400 to any other code. The portlet stored whatever code the form sent.

Existing portals keep their User Locales Selector definition until it is converted. Convert it by
importing uPortal-start's `data/base/portlet-type/Web_Component.portlet-type.xml`, then its
`data/base/portlet-definition/user-locales-selector.portlet-definition.xml`, which updates the
channel in place. For a definition with another fname, make these changes and keep everything
else:

* the type to `Web Component`, and the descriptor to the framework portlet `WebComponent`;
* add the parameters `webComponent.tagName=up-user-locale` and
  `webComponent.moduleUrl=up-user-locale`.

The `UserLocale` portlet and its `locale-selector` flow will be removed in a later release.
`UserLocaleHelper` stays, because the REST API and the Translator portlet use it.

## Session Timeout is a web component

The Session Timeout channel (`session-timeout`) was the SessionTimeout portlet. It is now a **Web
Component** channel that renders `<up-session-timeout>`. The element reads the session's timeout
from `GET /api/v6-0/session` and keeps the session with `POST /api/v6-0/session/keep-alive`. Users
see the same warning with the same text and buttons, 30 seconds plus `dialogDisplaySeconds`
before the session expires. One thing looks different:
when the keep-alive fails, "Error resetting your session!" appears inside the warning instead of
in a browser alert. Tabs that still run the portlet and tabs that run the component share the
logout time, so they postpone each other's warning while a portal is being upgraded.

To convert an existing portal, import uPortal-start's Web Component portlet type (if the
Favorites conversion has not imported it already), then its
`data/base/portlet-definition/session-timeout.portlet-definition.xml`. The import updates the
channel by fname and keeps its ID and layout placements. A definition with another fname is
converted by the same changes: the type becomes `Web Component` with the `WebComponent`
framework portlet, and three parameters are added:

* `webComponent.tagName` and `webComponent.moduleUrl`, both `up-session-timeout`;
* `webComponent.preferenceAttributes`, one mapping per line: `enabled=enabled`,
  `dialog-display-seconds=dialogDisplaySeconds` and `logout-url=logoutURLFragment`.

The `enabled`, `dialogDisplaySeconds` and `logoutURLFragment` preferences keep their meaning and
defaults (`true`, 60 and `/Logout`). As with the portlet's script, a portal that can't report the
session timeout (a server error, a network failure or an unreadable body) gets a 30-minute default
and the warning still shows. A guest's 401 turns it off. `logoutURLFragment` must be a path in the
portal: a value that starts with `//` or names another host falls back to `/Logout`. A portal that
pointed it at another site, such as a CAS or single sign-on logout page, should leave it at
`/Logout` and set `logout.redirect` in `security.properties` to that page instead. `/Logout` ends
the portal session and then sends the browser there.
`resetSessionURLFragment` is no longer read, because the keep-alive is the REST API. A portal that
pointed it at its own URL should check that `POST /api/v6-0/session/keep-alive` reaches uPortal. The
SessionTimeout portlet, `SessionTimeoutViewController` and `scripts/session-timeout.js` stay in this
release for definitions that are not converted yet, and will be removed later.

## Search is a web component, and the Search portlet is gone

uPortal-start's `search` channel was the Search portlet in its REST mode (`RESTSearch=true`), and
its `search-launcher` channel was the same portlet showing the search box in the page header.
Both are now **Web Component** channels from one module, `up-search`:

* `search-launcher` renders `<up-search-launcher>`. A search opens the search channel maximized,
  `/p/search/max?query=...`, with a plain link instead of a portlet action.
* `search` renders `<up-search>`, which reads the query from that URL, shows the results of the
  new REST API `/api/v6-0/search` with one tab per result type, and has a search box of its own
  that searches again in place.

Users see the same box, results, details and "No Results Found" message. Both boxes keep the
type-ahead over the portlet list (`/api/portletList`). It suggests after one character and a 200 ms
pause, and opens the chosen portlet maximized. `/api/v5-0/portal/search` stays, and the Lucene
index is unchanged.

Convert existing channels by importing uPortal-start's
`data/base/portlet-type/Web_Component.portlet-type.xml` (once), then its
`data/base/portlet-definition/search.portlet-definition.xml` and
`data/base/portlet-definition/searchlauncher.portlet-definition.xml` (or your copies of them).
The import updates each channel in place by fname, so layouts that place them keep working. A
definition whose descriptor is still the `Search` framework portlet fails to render, because that
portlet no longer exists.

The channels no longer read the Search portlet's preferences:

* `searchLaunchFname` becomes the launcher's `search-fname` attribute, set with the
  `webComponent.attributes` parameter (`search-fname=search`).
* `RESTSearch.type`, if you set it, becomes `<up-search>`'s `result-types` attribute: add the
  parameter `webComponent.preferenceAttributes` with the value `result-types=RESTSearch.type`.
* `RESTSearch`, `prepopulateAutoSuggestUrl`, `prepopulateUrlPattern`, `autoSuggestResultsProcessor`
  and `autocompleteMaxTextSize` have no effect. Type-ahead always uses the portlet list.

### What is removed

Portlets can no longer contribute search results through portlet events. A portlet WAR that
answers `SearchRequest` events keeps working, but nothing sends it the event any more.

| Removed | Replaced by |
| --- | --- |
| The `Search` framework portlet: `SearchPortletController`, `jsp/Search/*.jsp` (`search.jsp`, `searchLauncher.jsp`, `searchRest.jsp`, `mobileSearch.jsp`), `properties/contexts/portlet/Search-portlet.xml` and its `portlet.xml` entry | `<up-search>` and `<up-search-launcher>` in Web Component channels |
| The portlet's event mode (`RESTSearch=false`) and the `searchTabs` bean | Remote JSON search providers, one tab each (below) |
| The `uPortal-api-search` artifact: `SearchRequest`, `SearchResults`, `SearchResult`, `PortletUrl`, `PortletUrlParameter`, `PortletUrlType`, `SearchConstants`, and its schema `portal-search-4.0.xsd` | Nothing. Results come from `ISearchStrategy` beans through `/api/v6-0/search` |
| The `SearchRequest` and `SearchResults` event definitions in `portlet.xml`, the `org.apereo.portal.globalEvent` option that broadcast `SearchRequest`, and the Directory portlet's `SearchRequest` handler | Nothing. The people search already covers the directory |
| `IPortalSearchService` and `PortalSearchResults` (uPortal-api-internal) | `ISearchStrategy` (uPortal-api-rest) |
| `GsaSearchService` and its `gsa` result types (Google ended the Search Appliance in 2019) | A remote JSON search provider for the service that replaced it |
| `GoogleCustomSearchService` | A remote JSON search provider for Google's Programmable Search JSON API |
| `PortletRegistrySearchService` and `MarketplaceSearchService` | The portlet search (`PortletsSearchStrategy`), already in `/api/v6-0/search` |
| The `searchServices`, `searchAutocompletePriorityMap` and `searchAutocompleteIgnoreResultTypes` beans in `servicesContext.xml` | Remote providers in `portal.properties`; type-ahead doesn't need settings |
| The properties `org.apereo.portal.portlets.searchSearchPortletController.*` and `org.apereo.portal.portlets.*.search.result.type` | Nothing |
| `scripts/search/autosuggestHandler.js` (`up.initSearchAuto`) and `css/search/autosuggest.css` | The type-ahead built into `<up-search-box>` |
| `portletUrl.tld` (`pURL:getStringFromPortletUrl`), which an overlay's JSP could use, and `PortletUtils.getStringFromPortletUrl`; `PortletUtils` is no longer a Spring bean | Nothing. Build portlet URLs with `IPortalUrlProvider` |

### The type-ahead script and stylesheet are gone

`/uPortal/scripts/search/autosuggestHandler.js` and `/uPortal/css/search/autosuggest.css` now
answer 404. In 5.x only the Search portlet's JSPs linked them, so every page that showed the
search box loaded both. Find other links in your skin, overlay JSPs, XSL and static content
(`autosuggestHandler.js`, `autosuggest.css`, `up.initSearchAuto`), and do one of these:

* **For a search box with type-ahead**, place the `search-launcher` channel, or another Web
  Component channel with `webComponent.tagName=up-search-launcher` and
  `webComponent.moduleUrl=up-search`. The portal loads the module by its current name. Don't link
  the file under `/webcomponents/assets/` yourself: its name changes with each build.
* **For a page that only loaded the files**, remove the `<script>` and `<link>` elements.
* **To keep your own `up.initSearchAuto` box**, copy both files from uPortal 5.17 into your
  overlay under the same paths. They need jQuery UI's autocomplete. Only the mode that prefills
  the suggestions from `prepopulateAutoSuggestUrl` (`/api/portletList`, which stays) still
  works. The other mode asked the Search portlet as the user typed.

### Remote search providers instead

`/api/v6-0/search` gets all results from server-side search strategies (`ISearchStrategy` beans).
Besides the portlet index and the people search, these can be **remote JSON search providers**,
configured in `portal.properties` (or `uPortal.properties`). Each provider gets its own results
tab. The portal calls the provider's URL itself, with only the configured headers. The user's
cookies and session stay in the portal. Redirects are refused, and the portal waits at most the
timeout. A provider that fails shows an error in its own tab, and the other tabs keep their
results.

| Property under `org.apereo.portal.search.remote.` | Meaning |
| --- | --- |
| `providers` | The providers' names, comma-separated |
| `<name>.url` | The search URL, with `{query}` where the URL-encoded query goes (required) |
| `<name>.headers` | Request headers, `Name: value` pairs separated by `;` |
| `<name>.label` | The name of the results tab (default: the provider's name) |
| `<name>.results` | JSON Pointer to the array of results (default `/items`) |
| `<name>.title`, `<name>.link`, `<name>.description` | JSON Pointers into each result (default `/title`, `/link`, `/snippet`) |
| `<name>.timeout` | Milliseconds to wait for an answer (default 5000) |

The portal checks the settings at startup and stops with an error that cites the property when
one is unusable, such as a `url` without `{query}` or a pointer without its leading `/`.

**From Google Custom Search or the Google Search Appliance.** Google's Programmable Search JSON
API answers in the format the defaults expect. Move the search engine ID (`customSearchId`) and
API key (`key`) of the old `GoogleCustomSearchService` bean into the URL:

```properties
org.apereo.portal.search.remote.providers=web
org.apereo.portal.search.remote.web.label=Campus web
org.apereo.portal.search.remote.web.url=https://www.googleapis.com/customsearch/v1?key=YOUR_KEY&cx=YOUR_ENGINE_ID&q={query}
```

A Search Appliance site has no direct successor. Point the provider at the search service that
replaced it, if that service answers JSON, and map its fields.

**From a portlet that answered `SearchRequest` events.** Search its data through the service
behind the portlet instead. If that service has a JSON search API (a campus directory, a CMS, a
calendar), add a provider for it:

```properties
org.apereo.portal.search.remote.providers=web,directory
org.apereo.portal.search.remote.directory.label=Directory
org.apereo.portal.search.remote.directory.url=https://directory.example.edu/api/people?q={query}
org.apereo.portal.search.remote.directory.headers=X-Api-Key: YOUR_KEY
org.apereo.portal.search.remote.directory.results=/data/people
org.apereo.portal.search.remote.directory.title=/displayName
org.apereo.portal.search.remote.directory.link=/profileUrl
org.apereo.portal.search.remote.directory.description=/department
org.apereo.portal.search.remote.directory.timeout=3000
```

A search that needs more than a URL and a field mapping, such as results that depend on the
user, becomes an `ISearchStrategy` bean of its own, like the people and portlet searches.

### Search statistics

The search statistics (the Activity portlet's popular searches and the search report) counted the
Search portlet's actions. `/api/v6-0/search` now publishes a `SearchRequestEvent` with the search
terms for each search the user submits in `<up-search>` or `<up-search-launcher>`. The components
mark those searches with `submitted=true`, and other API calls are not counted. The aggregation counts both, so
statistics from events stored before the upgrade still aggregate, and the aggregation tables don't
change. An `ignoredEvents` filter in `eventHandlerContext.xml` that drops
`PortletActionExecutionEvent` no longer affects search terms.

## Web components scale their sizes by `--up-rem-scale`

The web components size their controls in rem, and a rem inside a component resolves against the
page's root font size. Respondr sets that to 10px. The components multiply their rem lengths by
the CSS custom property `--up-rem-scale`, which Respondr's `common.scss` sets to 1.4 on `:root`
beside the 10px root. A skin built on Respondr's `common.scss` inherits the rule. A skin with its
own root font size sets the variable itself, to the size one rem should have divided by the root
font size. Respondr's 1.4 is 14px / 10px, and `:root { --up-rem-scale: 1.6; }` gives Bootstrap's
16px on a 10px root. The variable
inherits, so it can also sit on any element that contains the components. Write a plain number:
a value with a unit, such as `1.4px`, makes every size in the components invalid. A skin that
leaves the root at the browser's 16px doesn't need to set it, because the components' default is
1.

## Joda-Time replaced by `java.time` (outside the database mappings)

Spring 6 dropped its Joda-Time support, so uPortal moves to `java.time`. This section covers the
code that does not map database columns. The JPA entities and the event aggregation API are in
[Joda-Time removed from the database mappings and the event aggregation
API](#joda-time-removed-from-the-database-mappings-and-the-event-aggregation-api).

### Settings in `portal.properties`

Every duration and period setting accepts the same values as before. The duration settings
(`ClusterLockDao.abandonedLockAge`, `maximumLockDuration`, `updateLockRate` and
`dbLockAcquireTimeout`) take ISO-8601 durations such as `PT30S`, and now also accept forms
such as `PT1M`. The event settings (`PortalRawEventsAggregatorImpl.aggregationDelay`,
`PortalEventDimensionPopulatorImpl.dimensionBuffer`, `PortalEventPurgerImpl.purgeDelay` and
`PortalEventSessionPurgerImpl.eventSessionDuration`) take ISO-8601 periods such as `P1D`,
`PT30S` or `P1DT12H`: days, weeks, months and years count calendar days in the portal's time
zone, and hours, minutes and seconds count elapsed time, as they did with Joda-Time. The old
comment's `purgeDelay=P1H` example was never valid. The default is `PT1H`.

### Spring property editors

`org.apereo.portal.spring.properties.ReadableDurationEditor` and `ReadablePeriodEditor` are
removed, with their entries in `portalPropertyEditorRegistrar` (`applicationContext.xml`). The
registrar now converts text to `java.time.Duration` (`DurationEditor`) and to
`java.time.temporal.TemporalAmount` (`TemporalAmountEditor`). If your overlay has beans with
`org.joda.time.ReadableDuration` or `ReadablePeriod` properties set from text, change those
properties to `java.time.Duration` or `TemporalAmount`.

### Java API changes

| Class | Change |
| --- | --- |
| `ClusterLockServiceImpl` | `setUpdateLockRate`, `setMaximumLockDuration`, `setDbLockTimeout` take `java.time.Duration` |
| `JpaClusterLockDao` | `setAbandonedLockAge` takes `java.time.Duration` |
| `DelegatingThreadPoolTaskScheduler` | `setInitialDelay` takes `java.time.Duration` |
| `PortalRawEventsAggregatorImpl` | `setAggregationDelay` takes `java.time.temporal.TemporalAmount` |
| `PortalEventDimensionPopulatorImpl` | `setDimensionBuffer` takes `TemporalAmount` |
| `PortalEventPurgerImpl` | `setPurgeDelay` takes `TemporalAmount` |
| `PortalEventSessionPurgerImpl` | `setEventSessionDuration` takes `TemporalAmount` |
| `IAnalyticsPortalEventService` | `getAnalytics` takes `java.time.ZonedDateTime` start and end dates |
| `PortletReleaseNotes` (Marketplace) | `releaseDate` and `initialReleaseDate` are `java.time.LocalDateTime` |

The Marketplace JSON (`/api/marketplace/entries.json` and `entry/{fname}.json`) still writes
`releaseDate` and `initialReleaseDate` as epoch milliseconds in the portal's time zone.

### JSP tags

The Joda-Time JSP tag library (`joda-time-jsptags`) is no longer in the web application, and
`WEB-INF/jsp/include.jsp` no longer declares the `joda` prefix. If a JSP in your overlay uses
`<joda:format>` or another `joda:` tag, format the value another way, such as with
`fn:substring` on a `java.time` value's ISO text, or by formatting it in the controller.

## Joda-Time removed from the database mappings and the event aggregation API

uPortal 6.0 no longer contains Joda-Time, Jadira's Joda-Time types or `jackson-datatype-joda`.
The event, event aggregation and cookie entities map `java.time` types, and the event
aggregation API uses `java.time` throughout.

### Stored values

The columns and their values stay the same, on every database and in every JVM time zone:

* Timestamps (raw and analytics events, event sessions, aggregation status, academic terms,
  portal and portlet cookies) are `Instant` fields and hold UTC clock time to the millisecond, as
  Jadira stored them. Hibernate writes an `Instant` as UTC clock time because uPortal's
  `hibernate.properties` sets `hibernate.jdbc.time_zone=UTC`. Don't remove that setting. Without
  it, every `Instant` column holds the JVM's local clock time.
* `UP_DATE_DIMENSION.DD_DATE` holds the date and `UP_TIME_DIMENSION.TD_TIME` the JVM's local time
  of day, through `LocalDateColumnConverter` and `LocalTimeColumnConverter` in
  `org.apereo.portal.dao.usertype`. The time converter relies on the same setting. Hibernate 5.6
  binds a `DATE` without it, and the date converter is written for that. Both converters need
  `JdbcDateTimeTypeContributor`, which uPortal-core registers through `META-INF/services`:
  without it Hibernate 5.6 maps their columns as `TIMESTAMP`.
* The quarter columns hold `--MM-dd` text, through `MonthDayColumnConverter`.

### Hibernate types

`global.hbm.xml` no longer defines the `dateTime`, `dateTimeTZ`, `localDate`, `localTime` and
`monthDay` types, and `org.apereo.portal.dao.usertype.JvmZoneLocalTimeType` is gone. If an entity
in your overlay maps a Joda-Time field with one of them, change the field:

| Type | Field now |
| --- | --- |
| `dateTime` | `java.time.Instant` |
| `localDate` | `LocalDate`, with `@Convert(converter = LocalDateColumnConverter.class)` |
| `localTime` | `LocalTime`, with `@Convert(converter = LocalTimeColumnConverter.class)` |
| `monthDay` | `MonthDay`, with `@Convert(converter = MonthDayColumnConverter.class)` |
| `dateTimeTZ` | Two fields. Jadira's `PersistentDateTimeWithZone` mapped two columns, the UTC timestamp and the zone id. Map the first as an `Instant` and the second as a `String`, and build the `ZonedDateTime` from both |

Jadira's `usertype.spi` stays in uPortal-core for the `fname`, `nullSafeString`, `qname`, `json`,
`stats_json` and `windowState` types, which don't use Joda-Time.

`portlet-ws-util` is no longer in the web application (see
[The HTTP client beans are gone](#the-http-client-beans-are-gone)). An overlay that adds it back
and uses its `org.jasig.xml.bind.JodaTypeConverter` needs to add `joda-time:joda-time` too.

### Java API changes

A Joda-Time `DateTime` that marks a point in time is now an `Instant`. One that has calendar
meaning, such as an aggregation interval's start, is now a `ZonedDateTime` in the JVM's default
zone. For a region id such as America/New_York, that is the zone Joda-Time read the columns in.
For a few other ids it isn't (see "The JVM's time zone" below). A `DateMidnight` is now a `LocalDate`, and Joda-Time's
`LocalTime` and `MonthDay` are now `java.time`'s.

| Class | Change |
| --- | --- |
| `IPortalEventDao` | Takes and returns `Instant` |
| `IEventAggregatorStatus` | `getLastStart`, `getLastEnd`, `getLastEventDate` and their setters use `Instant` |
| `EventSession`, `EventSessionDao` | `recordAccess` and `purgeEventSessionsBefore` take `Instant` |
| `EventProcessingResult` | `getStart` and `getEnd` return `Instant` |
| `PortalEvent` | `getTimestampAsDate` returns a `ZonedDateTime` in the JVM's zone |
| `AggregationInterval` | `determineStart`, `determineEnd` and `determineIntervalsBetween` use `ZonedDateTime`. `getUnit()` returns a `ChronoUnit` and replaces `getDateTimeFieldType()` |
| `AggregationIntervalHelper`, `AggregationIntervalInfo` | Take and return `ZonedDateTime` |
| `BaseAggregation`, `BaseAggregationDao`, `BaseAggregationPrivateDao` | `getDateTime` returns `ZonedDateTime`, and the range queries take it |
| `IntervalAwarePortalEventAggregator` | `cleanUnclosedAggregations` takes `ZonedDateTime` |
| `SearchRequestAggregationDao`, `PortletLayoutAggregationDao` | The range queries take `ZonedDateTime` |
| `DateDimension`, `DateDimensionDao` | `getDate` returns `LocalDate`, and the lookups take it |
| `TimeDimension`, `TimeDimensionDao` | Use `java.time.LocalTime` |
| `QuarterDetail` | `getStart` and `getEnd` return `java.time.MonthDay`. `getStartDate(ZonedDateTime)` and `getEndDate(ZonedDateTime)` replace `getStartDateMidnight` and `getEndDateMidnight` |
| `AcademicTermDetail` | `getStart`, `getEnd` and their setters use `LocalDate`. The new `getStartDateTime` and `getEndDateTime` give the start of the first day and of the day after the term, with the stored midnight's offset |
| `AcademicTermDetailImpl` | The constructors take two `LocalDate`s, or two `ZonedDateTime`s for the starts of the days |
| `QuarterDetailImpl` | The constructor takes two `java.time.MonthDay`s |
| `DateRange` | `compareTo` takes a `ZonedDateTime` |
| `EventDateTimeUtils` | `compareTo` takes `Instant`s, and `findDateRange` and `findDateRangeSorted` take a `ZonedDateTime` |
| `EventProcessingResult` (protected constructor) | Takes `Instant`s |
| `AggregationIntervalHelperImpl` | The protected `getAcademicTermsAfter` and `verifyIntervalCount` take `ZonedDateTime` |
| `PortalEventDimensionPopulatorImpl` | The protected `createDateDimension` takes a `LocalDate` |
| `JpaBaseAggregationDao` | The protected query parameters `startDate`, `endDate` and `endPlusOneDate` are `ParameterExpression<java.time.LocalDate>`, and `startTime` and `endTime` are `ParameterExpression<java.time.LocalTime>`. A subclass that sets them with Joda-Time values doesn't compile |
| JPA metamodel classes (`PortalCookieImpl_`, `AcademicTermDetailImpl_` and the others of these entities) | The date attributes are `SingularAttribute`s of the `java.time` types, such as `SingularAttribute<PortalCookieImpl, Instant> expires` |
| `IPortalCookie`, `IPortletCookie` | Created and expiry dates are `Instant` |
| `BaseReportForm` (statistics portlet) | `start` and `end` are `LocalDate` |
| `StatisticsPortletController` | `getIntervalCount` takes `LocalDate`s |
| `CustomDateMidnightEditor` | Replaced by `CustomLocalDateEditor`. Its `REPORT_DATE_FORMAT` parses the reports' `M/d/yyyy` dates as before. The 3-argument constructor, with an exact date length, has no replacement |
| `JodaTimeConversions` | Removed |

### Event aggregation files

The import and export of `event-aggregation` data files work as before. A term's `start` and
`end` are read in the zone the file gives, and written as the JVM zone's midnight. Where that
midnight repeats, the import keeps the file's offset and the export writes the stored one, as
5.17 did.

A quarter's `start` and `end` are read in these forms, and uPortal exports the first:

* `--MM-dd`, such as `--04-01`;
* `--M-d`, with one-digit fields, such as `--4-1`;
* a full ISO date, `yyyy-MM-dd`, of which the month and day are used, such as `2026-04-01`.

Joda-Time read more forms, and 6.0 refuses them: a date with one-digit fields such as `2026-4-1`,
a year and month (`2026-04`), a year (`2026`), a week date (`2026-W14-3`), an ordinal date
(`2026-091`) and a year with a sign (`+2026-04-01`). Write such a quarter as `--MM-dd` before
the import.

### The JVM's time zone

The event aggregation reads the stored timestamps, and builds its days, hours, quarters and terms,
in the JVM's default zone, as 5.17 did. What changed about that zone:

* Joda-Time mapped some ids to other zones, and `java.time` doesn't. `EST`, `MST` and `HST` were
  America/New_York, America/Denver and Pacific/Honolulu in 5.17, and now have no daylight
  saving time. Up to Java 23 they are fixed offsets. From Java 24 they are America/Panama,
  America/Phoenix and Pacific/Honolulu, so `HST` reads as it did in 5.17. Every `SystemV/` id, such as `SystemV/EST5EDT`, was UTC in 5.17.
  With one of these ids, the aggregation's hours and days and the term dates move by an hour or
  more against the rows 5.17 wrote, in the months where the two zones differ. The portal logs a
  warning at startup when the JVM runs with one of them. Set a region id, such as
  `-Duser.timezone=America/New_York`, to keep 5.17's reading.
* The zone rules now come from the JDK's time zone data, not from Joda-Time's copy. Joda-Time
  2.14.3 had tzdata 2026c. Update the JDK, or its time zone data with Oracle's `tzupdater`, when
  a zone's rules change. The portal uses the new rules only after that.
* A term's start and end are stored as instants: the JVM zone's midnight under the rules the
  portal had when the term was imported. 5.17 did the same. When the rules for such a date
  change later, the stored instant is an hour away from that day's midnight. If it is an hour
  after midnight, the term keeps its dates, and the events of that hour count as outside the term
  at its start and inside it at its end. If it is an hour before midnight, the term's date reads
  as the day before. Compared with 5.17's Joda-Time 2.14.3, a JDK with tzdata 2026f has new rules
  from November 2026 for Cuba, Manitoba and Canada's Northwest Territories. Check the terms in
  the event aggregation configuration after such a change, and import the file again if a date
  moved. Importing it again wasn't tried against a running portal.

## spring-modules-cache is gone; the user attribute cache uses Spring's cache API

The uPortal web application no longer includes spring-modules-cache 0.8. Person Directory's
`CachingPersonAttributeDaoImpl` needs that library, so uPortal's `cachingPersonAttributeDao`
bean is now an `org.apereo.portal.utils.cache.CachingPersonAttributeDao`. It caches the same
results under the same keys in the same cache, `org.apereo.services.persondir.USER_INFO.merged`,
and still caches "not found" results. Logging out still purges the user's entries.

If your overlay defines its own caching person attribute DAO:

* Replace `org.apereo.services.persondir.support.CachingPersonAttributeDaoImpl` with
  `org.apereo.portal.utils.cache.CachingPersonAttributeDao`.
* Its `userInfoCache` property now takes a Spring `org.springframework.cache.Cache`, not a `Map`.
  Look it up from the `ehCacheManager` bean, as in
  `<property name="userInfoCache" value="#{ehCacheManager.getCache('your.cache.name')}" />`,
  and make sure the cache is defined in `ehcache.xml`.
* The `userAttributeCacheKeyGenerator` bean is now a Spring
  `org.springframework.cache.interceptor.KeyGenerator`. It is no longer a spring-modules
  `CacheKeyGenerator`.
* The `cacheKeyAttributes`, `nullResultsObject`, `getQueries()` and `getMisses()` members are not
  carried over. Cache hit and miss counts are in the Cache Manager portlet.

## The request attribute classes moved into uPortal

uPortal's request attribute filter and the beans behind it now use uPortal's own copies of five
Person Directory classes. Person Directory 3 dropped them, and the 1.8.16 filter uses
`javax.servlet`. The bean ids and what the beans do are unchanged.

| Old name | New name |
| --- | --- |
| `org.apereo.services.persondir.support.web.RequestAttributeSourceFilter` | `org.apereo.portal.persondir.support.RequestAttributeSourceFilter` |
| `org.apereo.services.persondir.support.AdditionalDescriptors` | `org.apereo.portal.persondir.support.AdditionalDescriptors` |
| `org.apereo.services.persondir.support.IAdditionalDescriptors` | `org.apereo.portal.persondir.support.IAdditionalDescriptors` |
| `org.apereo.services.persondir.support.MediatingAdditionalDescriptors` | `org.apereo.portal.persondir.support.MediatingAdditionalDescriptors` |
| `org.apereo.services.persondir.support.AdditionalDescriptorsPersonAttributeDao` | `org.apereo.portal.persondir.support.AdditionalDescriptorsPersonAttributeDao` |

* If your overlay redefines `sessionScopeAdditionalDescriptors`, `requestAdditionalDescriptors`,
  `requestAttributesDao` or `requestAttributeSourceFilter`, use the new names.
  `CasAssertionSecurityContext` casts the session bean to the new interface, so a bean of an old
  class fails at login with `ClassCastException`.
* The classes log under the new names. If your `logback.xml` sets a level for
  `org.apereo.services.persondir.support` or `org.apereo.services.persondir.support.web`, set it
  for `org.apereo.portal.persondir.support` too. uPortal's own logging files name neither.
* The DAO's `setDescriptors` no longer has `@Required`. A Spring XML bean of the new DAO class
  without a `descriptors` property starts, and fails when it is first asked for a person.
  uPortal's Java configuration always sets it.
* The filter's log lines show a CR or LF in a request header, cookie or parameter value as `_`,
  so a value can't start a new log line. The attributes it stores keep the value as sent.

## uPortal's caches are looked up through Spring's cache manager

uPortal is moving its own caching onto Spring's cache abstraction, so that a later release can
switch the cache provider without changing code. The provider is still Ehcache 2, and
`ehcache.xml` (or the file named by `org.apereo.portal.ehcache.filename`) still defines every
cache. Cache names, sizes, expiry and JGroups replication are unchanged.

What is different is how some classes find their caches. They no longer inject an Ehcache bean
named after the cache. Instead they look the cache up by name in the `ehCacheManager` bean (the
`EhCacheCacheManager` in `cacheContext.xml`). If `ehcache.xml` has no cache of that name, the
portal fails to start. This applies to these classes and caches:

| Class | Cache |
| --- | --- |
| `PortalSpELServiceImpl` | `SpELExpressionCache` |
| `PortletSpELServiceImpl` | `portletSpELExpressionCache` |
| `LayoutCachingService` | `org.apereo.portal.layout.dlm.LAYOUT_CACHE` |
| `AuthorizationImpl` | `...AuthorizationImpl.AUTH_PRINCIPAL_CACHE`, `...ENTITY_PARENTS_CACHE`, `...PRINCIPAL_HAS_PERMISSION` |
| `AnyUnblockedGrantPermissionPolicy` | `...AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT` |
| `LrsActorService` | `org.apereo.portal.events.tincan.LrsActorCache` |
| `RDBMUserIdentityStore` | `org.apereo.portal.RDBMUserIdentityStore.userLockCache` |
| `PortletEntityRegistryImpl` | `org.apereo.portal.portlet.dao.jpa.PortletEntityImpl.idParseCache` |
| `PortletEventCoordinationHelper`, `PortletEventCoordinatationService` | `org.apereo.portal.portlet.rendering.SupportedEventCache` |
| `JpaAggregatedTabLookupDao` | `org.apereo.portal.events.aggr.tabrender.TabRenderAggregator.layoutNodeIdNameResolver` |
| `FileSystemDynamicSkinService`, `AwsS3DynamicSkinService` | `org.apereo.portal.skinManager.failureCache` |
| `GroupMemberImpl`, `LocalGroupsCacheAuthenticationListener` | `org.apereo.portal.groups.GroupMemberImpl.parentGroups` |
| `EntityGroupImpl`, `LocalGroupsCacheAuthenticationListener` | `org.apereo.portal.groups.EntityGroupImpl.children` |
| `EntityPersonAttributesGroupStore` | `...EntityPersonAttributesGroupStore.entityGroup`, `...pagsGroup`, `...membership` |
| `AdHocGroupTester` | `org.apereo.portal.groups.pags.testers.AdHocGroupTester` |
| `RDBMDistributedLayoutStore` | `org.apereo.portal.layout.dlm.RDBMDistributedLayoutStore.fragmentNodeInfoCache` |
| `FragmentActivator` | `org.apereo.portal.layout.dlm.FragmentActivator.userViews`, `...userViewErrors` |
| `RenderingPipelineConfiguration`, `jsonRenderingPipelineContext.xml` | `org.apereo.portal.rendering.STRUCTURE_TRANSFORM`, `...THEME_TRANSFORM` |
| `EntityManagerCacheImpl` | `org.apereo.portal.jpa.cache.EntityManagerCache` |
| `MarketplaceService`, `PortletMarketplaceController` | `...MarketplaceService.marketplacePortletDefinitionCache`, `...marketplaceUserPortletDefinitionCache`, `...marketplaceCategoryCache` |
| `CachingResourceLoaderImpl` | `org.apereo.portal.utils.cache.resource.CachingResourceLoader` |
| `PortletCacheControlServiceImpl` | the six `...PortletCacheControlServiceImpl.*OutputCache` caches |
| `SoffitConnectorController` | `org.apereo.portlet.soffit.connector.SoffitConnectorController.RESPONSE_CACHE` |

The groups classes in this table (`GroupMemberImpl`, `EntityGroupImpl`,
`EntityPersonAttributesGroupStore` and `AdHocGroupTester`) look their caches up when the groups
service first builds them, not when the portal starts. A missing cache there doesn't stop the
portal from starting. Instead every call to the groups service fails with a `GroupsException`.
Its message gives the missing cache's name, and the log gets an `ERROR` line for each call.

`RDBMEntityGroupStore` still creates its three search caches from `defaultCache` when
`ehcache.xml` has no entry for them, as in uPortal 5. It now logs a warning with the cache's name
when it does.

If your overlay has its own `ehcache.xml`, keep these cache names in it. If it replaced one of
these caches by defining a bean with the cache's name, that bean is no longer used: configure
the cache in `ehcache.xml` instead. In Java code, the `setXCache` setters of these classes now
take an `org.springframework.cache.Cache`. The skin services'
constructors take the Spring `CacheManager` instead of the failure cache.

An overlay's Spring XML that passes an Ehcache bean (by the cache's name) to one of the changed
setters, such as `<property name="cache" ref="org.apereo.portal.rendering.STRUCTURE_TRANSFORM"/>`,
now fails when the context starts, because the setter takes a Spring `Cache`. Look the cache up
with `CacheLookup.requireCache` as a factory method, as `jsonRenderingPipelineContext.xml` does.

`SqlQueryPortletController` finds the cache named by its `cacheName` preference in the same
`ehCacheManager` bean, in place of Ehcache's static `CacheManager.getInstance()`. An unknown name
still fails the request, and an empty name still turns caching off.

Java changes for code that extends or calls these classes:

* `CachingPipelineComponent.setCache`, `CachingResourceLoaderImpl.setResourceCache` and the six
  cache setters of `PortletCacheControlServiceImpl` take an `org.springframework.cache.Cache`.
* `FragmentActivator.setUserViews` and `setUserViewErrors` are replaced by `setCacheManager`.
  The user views are loaded through `Cache.get(key, loader)`. A failed load throws Spring's
  `Cache.ValueRetrievalException` in place of Ehcache's `CacheException`.
* `ThreadLocalCacheEntryFactory` is removed. It had no other use than `CachingResourceLoaderImpl`.
* `CacheManagementHelper.getCacheStatistics` returns a `CacheDetails` with the same property names
  as Ehcache's `Statistics`. Its counts come from a `CacheStatisticsProvider` bean, and an entry's
  own time to live is set through a `CacheEntryExpiry` bean. `EhcacheStatisticsProvider` and
  `EhcacheEntryExpiry` are the Ehcache 2 versions of the two.

`CacheHealthReporterService.reportCacheSizeNotLargeEnough` now takes the cache name instead of
the Ehcache `Cache` and `Element`. This matters only if you wrote your own cache event listener
that reports to it.

## Statistics reports use uPortal's own table model

The statistics reports used to build their data with google-visualization-java, a library that
was only published on jitpack.io. uPortal now has a small table model of its own in
`org.apereo.portal.web.report`, and the library is no longer in the uPortal web application.

The report pages, their charts and the CSV and HTML downloads look and work as before. The JSON
the charts read is unchanged, except that a missing value is now always `{"v":null}`; the
library wrote invalid JSON for a missing value that wasn't in a row's last column.

If your overlay has Java code that extends the statistics controllers, or a Spring context that
names the table views, change it as follows:

| Old | New |
| --- | --- |
| `com.google.visualization.datasource.datatable.DataTable` (and uPortal's `JsonDataTable`) | `org.apereo.portal.web.report.ReportTable` |
| `com.google.visualization.datasource.datatable.ColumnDescription` | `org.apereo.portal.web.report.ReportColumn` |
| `com.google.visualization.datasource.datatable.value.ValueType` | `org.apereo.portal.web.report.ReportValueType` (`TEXT`, `NUMBER`, `DATE`, `DATETIME`, `TIMEOFDAY`) |
| `new NumberValue(n)`, `new DateValue(...)`, `new DateTimeValue(...)`, `new TimeOfDayValue(...)`, `new TextValue(s)` | `ReportValue.number(n)`, `ReportValue.date(LocalDate)`, `ReportValue.dateTime(LocalDateTime)`, `ReportValue.timeOfDay(LocalTime)`, `ReportValue.text(s)` (months count from 1, as in `java.time`) |
| `Value.getNullValueFromValueType(type)` | `ReportValue.nullValue(type)` |
| `List<Value> createRowValues(...)`, `List<ColumnDescription> getColumnDescriptions(...)` | `List<ReportValue> createRowValues(...)`, `List<ReportColumn> getColumnDescriptions(...)` |
| `org.apereo.portal.web.view.GoogleCsvDataTableView` | `org.apereo.portal.web.view.ReportTableCsvView` |
| `org.apereo.portal.web.view.GoogleHtmlDataTableView` | `org.apereo.portal.web.view.ReportTableHtmlView` |
| `org.apereo.portal.web.view.AbstractGoogleDataTableView` | `org.apereo.portal.web.view.AbstractReportTableView` |

The controllers no longer declare `throws TypeMismatchException`; adding a row with a value of
the wrong type throws `IllegalArgumentException` instead. The view bean names,
`dataTableCsvView` and `dataTableHtmlView`, are unchanged.

The CSV and HTML downloads format numbers and dates as before. In locales whose default calendar
isn't Gregorian or Buddhist, such as `ar-SA` and `fa-IR`, dates are now Gregorian.

## Hibernate 5.6

uPortal now runs on Hibernate ORM 5.6.15 instead of 4.3.11. An existing database upgrades in
place: no SQL needs to be run, and new rows keep the identifiers the old ones were given. The
second-level cache still uses Ehcache 2.6 with `ehcache.xml` and JGroups replication.

uPortal keeps every database on the schema and identifier generation it had under Hibernate
4.3. The settings that do this are in `hibernate.properties` (a "freeze block"), together with
the dialect choice in `PortalDialectResolver`. Do not override them in your own
`hibernate.properties` or `hibernate*.cfg.xml`:

| Setting | Why it is there |
| --- | --- |
| `hibernate.dialect_resolvers=org.apereo.portal.utils.PortalDialectResolver` | Keeps each database on the dialect Hibernate 4.3 chose. MySQL 8, and MariaDB reporting MySQL metadata, get `MySQL55Dialect`, where Hibernate 5.2 would pick `MySQL57Dialect` with `datetime(6)` columns, or a MariaDB dialect with sequences. PostgreSQL 10 and later get `PostgreSQL81Dialect` (as `PostgreSQL81TextClobDialect`, see below). SQL Server gets `SQLServer2005NoHoldLockDialect`: `SQLServer2005Dialect`, which doesn't use sequences, with the lock hint that Hibernate 4.3 used for the id tables (see [SQL Server: parallel inserts](#sql-server-parallel-inserts)). |
| `hibernate.implicit_naming_strategy=org.apereo.portal.hibernate.PortalImplicitNamingStrategy` | Join column names and the `FK_…`/`UK_…` constraint names of Hibernate 4.3 |
| `hibernate.physical_naming_strategy=…PhysicalNamingStrategyStandardImpl` | Names are used as they are mapped |
| `hibernate.id.optimizer.pooled.preferred=pooled` | Identifiers are allocated as before from the `UP_*_SEQ` sequences or one-row tables |
| `hibernate.id.sequence.increment_size_mismatch_strategy=EXCEPTION` | Startup stops if a sequence's increment no longer matches its mapping. See [Sequence increments are checked at startup](#sequence-increments-are-checked-at-startup) |

If you customized any of the following, adapt it before you upgrade:

* **Code that uses Hibernate APIs directly**, in overlays or custom portlets deployed inside the
  portal web application: `org.hibernate.Query` is deprecated in favour of
  `org.hibernate.query.Query`, `Session.setFlushMode(FlushMode)` in favour of
  `setHibernateFlushMode`, and `Integrator` implementations receive a
  `org.hibernate.boot.Metadata` instead of a `Configuration`. `HibernateConfigurationAware`
  beans get the dialect and a `SchemaTool` from `HibernateConfiguration`; `getConfiguration()` is
  gone.
* **Custom dialects or `UserType`s.** User types now receive a
  `SharedSessionContractImplementor`. uPortal no longer has Joda-Time types: see
  [Joda-Time removed from the database mappings and the event aggregation
  API](#joda-time-removed-from-the-database-mappings-and-the-event-aggregation-api).
* **`@Type` on a `Map` element collection.** Hibernate 4.3 applied it to the map keys as well as
  the values. Hibernate 5 applies it to the values only. uPortal's own maps declare `@MapKeyType`
  so that existing rows are read and written as before. An entity of your own that relies on
  the old behaviour needs `@MapKeyType(@Type(type = "…"))` too.
* **`hibernate.dialect.storage_engine`.** Hibernate 5's `MySQL5Dialect` creates MyISAM tables
  unless this is set. uPortal does not use that dialect, but a dialect you configured yourself
  might.
* **dom4j.** The portal keeps `dom4j:dom4j` 1.6.1, which the uPortal code is written against.
  Hibernate 5.6 doesn't use dom4j.
* **A custom dialect that overrides an exporter**, as uPortal's `MySQL5InnoDBCompressedDialect`
  does: the `Exporter` methods take a third argument, a `SqlStringGenerationContext`. The
  two-argument methods still compile and throw `IllegalStateException` when called.
* **A custom region factory.** Hibernate 5.3 replaced the cache SPI
  (`org.hibernate.cache.spi.support`). `SpringBeanEhCacheRegionFactory` keeps its name and its
  `org.apereo.portal.cache.CacheManagerName` setting. `persistenceContext.xml` and
  `eventPersistenceContext.xml` stay as they are.
* **A data source of your own with a pool older than JDBC 4**, such as commons-dbcp 1.2 or 1.3.
  Hibernate 5.6 calls `Statement.isClosed()` on batched statements, and those pools fail with
  `IllegalAccessError`. uPortal's own data sources use the Tomcat JDBC pool and are not
  affected. The commons-dbcp 1.2.2 jar is still in the web application, because cernunnos
  declares it.
* **Javassist.** Hibernate builds its proxies with Byte Buddy now, and the portal no longer adds
  `org.javassist:javassist`. An overlay that uses Javassist itself needs to declare it.
* **The JPA API.** The web application contains `javax.persistence:javax.persistence-api` 2.2
  in place of `hibernate-jpa-2.1-api`.
* **JAXB.** The web application keeps one JAXB runtime, `com.sun.xml.bind:jaxb-impl` 2.3.3.
  The build excludes the `org.glassfish.jaxb:jaxb-runtime` that Hibernate 5.6 asks for, because
  its classes are the same ones.
* **`hibernate.ejb.cfgfile`.** uPortal's `persistence.xml` uses the newer name,
  `hibernate.cfg_xml_file`. Hibernate 5.6 still reads the old one and logs a deprecation warning.

### Sequence increments are checked at startup

On databases with sequences (PostgreSQL, Oracle and HSQLDB), Hibernate now reads each sequence's
increment when the portal starts and compares it with the `allocationSize` of the mapping. On a
difference the portal doesn't start, and the log says:

```text
The increment size of the [UP_PORTLET_PREF_SEQ] sequence is set to [10] in the entity mapping
while the associated database sequence increment size is [1].
```

Every sequence that uPortal 5 created has the right increment. An unchanged database starts.
A sequence that was created again manually, or by a copy tool that doesn't keep the increment,
can differ. Set its increment to the first number in the message, which is the mapping's:
`ALTER SEQUENCE … INCREMENT BY 10` for the message above. Its next value must also be above the
largest identifier in the table. Don't relax the
setting: with a smaller increment in the database, Hibernate would hand out identifiers that
exist already.

On Oracle, Hibernate reads `all_sequences` and compares by sequence name only. When the portal's
database user has access to a sequence with the same name in another schema, such as a second
uPortal installation, the check may read that one. The portal then stops with the message above
for a sequence whose own increment is right. To find the cause, list every sequence with that
name that the portal's user has access to:

```sql
select sequence_owner, increment_by from all_sequences where sequence_name = 'UP_PORTLET_PREF_SEQ';
```

More than one row means the user has access to another schema's sequence. Give the portal a user
that has access to its own sequences only.

### Other changes in behaviour

* A commit of a transaction that was marked rollback-only now ends in Spring's
  `UnexpectedRollbackException`. In uPortal 5.17 (Hibernate 4.3) it was a
  `TransactionSystemException`. The transaction is rolled back in both cases.
* An entity class below a cached root entity is cached only if it has neither `@Cache` nor
  `@Cacheable`, and then it inherits the root's setting. Hibernate 5.6 ignores `@Cache` on a
  subclass with warning HHH000482 and doesn't cache that subclass at all, where Hibernate 4.3
  cached the whole hierarchy. uPortal's own subclasses (the DLM evaluators) no longer carry the
  annotations. Check the entity hierarchies of your overlay for that warning.
* A second-level cache region without an entry in `ehcache.xml` is still created from
  `defaultCache`. The warning is now HHH90001006 (it was HHH020003).
  `hibernate.properties` sets `hibernate.cache.ehcache.missing_cache_strategy=create-warn`.
  uPortal's own `ehcache.xml` now has an entry for every region. See "Your own `ehcache.xml`"
  below.
* `PortletLifecycleEntryImpl` is marked `@Immutable`. It was already cached read-only and has no
  setter. Hibernate 5.6 warned about it at every start (HHH90001003).
* The portal logs HHH020100 at startup, because Hibernate deprecated its Ehcache 2 module.
  uPortal replaces the cache provider in a later step.
* `SearchRequestAggregationImpl` is a final class, as the other aggregation entities are.
  Hibernate 5.6 refuses to build a lazy-loading proxy for a class with a final getter, and logged
  HHH000305 with a stack trace at every start.
* On HSQLDB, `dataInit` drops tables with `drop table if exists … CASCADE`. The schema it creates
  is the same.

On Oracle, some deletes that failed in 5.17 now work. Oracle stores an empty string as NULL, and
Hibernate does not load a NULL value of an element collection, so it did not delete that row with
its owner, and the owner's delete failed with ORA-02292. This hit a portlet entity with an empty
window state, a layout attribute with an empty target element name, and a portlet definition with
an empty localization. uPortal now deletes those rows with their owner.

### Your own `ehcache.xml`

This applies to a portal that replaces `ehcache.xml` or `ehcache-no-jgroups.xml`, or names its
own file in `org.apereo.portal.ehcache.filename`. A portal that uses uPortal's files needs no
change.

**Rename the four default regions.** Hibernate 5.3 renamed the regions that every cached query
uses. Keep each entry's settings and change only its name:

| Name in uPortal 5.17 | Name in uPortal 6.0 |
| --- | --- |
| `org.hibernate.cache.internal.StandardQueryCache` | `default-query-results-region` |
| `org.hibernate.cache.spi.UpdateTimestampsCache` | `default-update-timestamps-region` |
| `AggrEvents.org.hibernate.cache.internal.StandardQueryCache` | `AggrEvents.default-query-results-region` |
| `AggrEvents.org.hibernate.cache.spi.UpdateTimestampsCache` | `AggrEvents.default-update-timestamps-region` |

Hibernate 5.6 still finds the old names and logs HHH90001007 for each. On a cluster the old
names have a cost. When a split heals, each node empties its caches and leaves the two timestamps
regions alone (`mergeViewCacheClearer` in `cacheContext.xml`), and that list now has the new
names. With the old names in your file, a merge empties the timestamps too. A query result that
is cached at that moment can then stay in use after its table has changed.

**Add the regions that had no entry.** These twelve regions were built from `defaultCache` in
uPortal 5.17, with 1000 entries and 600 seconds to live, and they weren't replicated. Copy their
entries from uPortal's `ehcache.xml`. They keep that size and lifetime. The first eight now
replicate their removals, as the regions beside them do. Another node then drops its copy when
one of them changes.

* `org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl`
* `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.lifecycleEntries`
* `org.apereo.portal.layout.profile.dao.jpa.ProfileSelection`
* `org.apereo.portal.layout.profile.dao.jpa.ProfileSelection-NaturalId` (in 5.17 Hibernate
  called this region `ProfileSelection##NaturalId`)
* `org.apereo.portal.dao.portletlist.jpa.PortletList`
* `org.apereo.portal.dao.portletlist.jpa.PortletList.items`
* `org.apereo.portal.dao.portletlist.jpa.PortletList.Query`
* `org.apereo.portal.dao.portletlist.jpa.PortletListItem`
* `AggrEvents.org.apereo.portal.events.aggr.action.SearchRequestAggregationImpl`
* `AggrEvents.org.apereo.portal.events.aggr.action.SearchRequestAggregationImpl-NaturalId`
* `AggrEvents.org.apereo.portal.events.aggr.portletlayout.PortletLayoutAggregationImpl`
* `AggrEvents.org.apereo.portal.events.aggr.portletlayout.PortletLayoutAggregationImpl-NaturalId`

Without them the portal starts and runs as before. It logs HHH90001006 for each missing region
and builds it from `defaultCache`.

**Replicate every aggregation timestamp update.** On a cluster, set `replicateUpdates=true` in
the replicator of `AggrEvents.default-update-timestamps-region`, as uPortal's `ehcache.xml` now
does. With `false`, another node learns of the first change to a table and of none after it. It
then keeps serving cached aggregation queries, and the queries for quarters, terms and the group
and interval settings never expire. After an import of those settings on one node, the other
nodes used the old ones until they restarted. Keep `replicateUpdatesViaCopy=true`: replicating
by removal doesn't work for this region.

**Entries you can delete.** No persistence unit builds these regions, and uPortal's files no
longer have them. The portal ignores them if you leave them in.

* `org.apereo.portal.layout.dlm.providers.AllUsersEvaluatorFactory`, `AttributeEvaluator`,
  `GroupMembershipEvaluator`, `GuestUserEvaluatorFactory` and `ProfileEvaluator` in the same
  package. The evaluators use the region `org.apereo.portal.layout.dlm.Evaluator`.
* `org.apereo.portal.layout.dlm.FragmentDefinition.evaluators` and
  `org.apereo.portal.layout.dlm.providers.Paren.evaluators`. The collection's region is
  `org.apereo.portal.layout.dlm.providers.EvaluatorGroup.evaluators`.
* `org.apereo.portal.portlet.dao.jpa.MarketplaceRatingImpl`. Keep `MarketplaceRatingImpl.Query`.
* `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl.Query`.
* In the aggregation unit, the `.Query` regions of `LoginAggregationImpl`,
  `ConcurrentUserAggregationImpl`, `TabRenderAggregationImpl`, `PortletExecutionAggregationImpl`
  and `EventSessionImpl`.

**Check your file.** Start the portal and search `portal.log` for HHH90001006 and HHH90001007.
Hibernate builds the entity, collection and natural-id regions at startup. It builds a query
region when the first query uses it, so sign in and open the pages your users open before you
read the log. On a test system you can also start the JVM with
`-Dhibernate.cache.ehcache.missing_cache_strategy=fail`. The portal then stops at startup on a
missing region, and a cached query whose region is missing fails. uPortal's own tests run with
that setting. Production keeps `create-warn` in 6.0, and the step that replaces Ehcache 2 is
planned to change it to `fail`.

### SQL Server: parallel inserts

On SQL Server, uPortal keeps each id generator in a one-row table (`UP_…_SEQ`), as 5.17 did.
Hibernate 5 reads that row with `with (updlock, holdlock, rowlock)`, where Hibernate 4.3 used
`with (updlock, rowlock)`. With `holdlock`, inserts of the same entity that run at the same
moment deadlock, and SQL Server ends one of them with error 1205. uPortal's
`SQLServer2005NoHoldLockDialect` goes back to the 4.3 hint. Ids stay unique, because the second
reader waits for the first to commit.

`PortalDialectResolver` picks the dialect, so most sites have nothing to do. If your own
configuration sets `hibernate.dialect` for the portal's persistence units to
`org.hibernate.dialect.SQLServer2005Dialect` or a later SQL Server dialect, remove the setting or
use `org.apereo.portal.utils.hibernate4.dialects.SQLServer2005NoHoldLockDialect`.

## Timestamps are stored in UTC

uPortal 5.17 stored some timestamp columns as the clock time of the portal server's JVM. The value
in the database depended on the server's time zone, and in the hour that repeats when daylight
time ends, two different instants were stored as the same clock time. uPortal 6.0 stores these
columns as UTC clock time (`hibernate.jdbc.time_zone=UTC` in `hibernate.properties`):

| Table | Columns |
| --- | --- |
| `UP_PORTLET_LIFECYCLE` | `ENTRY_DATE` (portlet publish and expiry dates) |
| `UP_MUTEX` | `LOCK_START`, `LOCK_UPDATE`, `LOCK_END` (cluster locks) |
| `UP_PERSON_DIR` | `LST_PSWD_CGH_DT` (last password change of local accounts) |
| `UP_PORTLET_LIST` | `CREATED_ON`, `UPDATED_ON` |

`UP_MUTEX.LOCK_END` was not on the first list of affected columns. The persistence tests found
that it is stored the same way, so it is converted too.

The other timestamps (raw events, aggregation, event sessions, cookies) were already stored in
UTC, and the analytics date and time dimensions keep their local dates and times.

**Upgrade with the copy tool and the source server's zone.** Copy the 5.17 database into a 6.0
database with `--target-profile 6.0` (the default) and `--source-zone` set to the time zone of the
5.17 portal's JVM (its `user.timezone`, or the operating system's zone if that isn't set):

```sh
db-migrate --source-properties 517.properties --target-properties 60.properties \
    --target-profile 6.0 --source-zone America/New_York
```

The copy converts the columns above from that zone's clock time to UTC. If any of them holds a
value and `--source-zone` is missing, the copy stops before writing anything and names the
columns. A copy between two 5.17 databases (`--target-profile 5.17`) leaves the values as they
are.

**The repeated hour.** A clock time in the hour that repeats when daylight time ends (01:00 to
01:59 on the first Sunday of November in New York) can be either of two instants, and 5.17 didn't
record which. The copy takes the earlier one, the daylight-time offset: 01:30 on 2026-11-01 in New
York becomes 05:30 UTC. A value that was written in the second 01:00 to 01:59 hour ends up one hour
early. A clock time in the hour that is skipped when daylight time starts can't come from 5.17;
if one is there, the copy moves it forward by an hour, as `java.time` does.

Code that reads these columns with SQL of its own gets UTC clock times from 6.0 on. The Java API
(`IPortletLifecycleEntry.getDate()`, `ILocalAccountPerson.getLastPasswordChange()`, the portlet
list REST API) returns the same instants as before.

## Passwords with letters outside ASCII

Local account passwords may contain any Unicode text. uPortal hashes a password as its UTF-8 bytes
(Jasypt's digester), as 5.x did, so stored hashes are the same whatever the server's default
charset was. You don't need to reset any password.

The sign-in path changed. 5.x turned the typed password into bytes with the
JVM's default charset before checking it. On a server whose default charset wasn't UTF-8 (Java 11
to 17 on Windows, or a Linux container in the POSIX locale), a password with letters outside that
charset didn't sign in, although its hash was right. 6.0 uses UTF-8 on every step, for local
accounts, LDAP and JAAS.

`CliPasswordUpdateTool` reads the new password from standard input as UTF-8. Run it in a terminal
that uses UTF-8 when the password has letters outside ASCII.

## PostgreSQL: do not run `vacuumlo`

On PostgreSQL, uPortal stores the raw event data (`UP_RAW_EVENTS.EVENT_DATA` and
`UP_ANALYTICS_EVENTS.EVENT_DATA`) as large objects and keeps each large object's OID in a `text`
column. uPortal 5.17 does this, and 6.0 keeps it: `PortalDialectResolver` picks
`PostgreSQL81TextClobDialect` for PostgreSQL 10 and later, which still declares these columns
`text` where Hibernate 5.6.2 and later would declare them `oid`.

`vacuumlo` only counts references from `oid` and `lo` columns, so it treats the data of
every stored raw event as orphaned and deletes it: on a 5.17 test portal, `vacuumlo -n` reported
that it would remove all 720 large objects written during one portal session. Do not run
`vacuumlo` (or any other clean-up of "orphaned" large objects) against a uPortal database, and
exclude it from scheduled maintenance.

A later release will migrate these columns to a large-object type. After that, `vacuumlo` is safe
to use again.

## uPortal-start signs users in locally; CAS is opt-in

uPortal-start no longer deploys a CAS 3.6 server (`overlays/cas`) into the portal's Tomcat.
CAS 3.6 is end of life, runs on Spring 3.2 and the javax Servlet API, and cannot follow the
portal to Tomcat 10.1 and 11. A portal built from uPortal-start now signs users in with
uPortal's own login form (`SimpleSecurityContextFactory`) against the accounts in the portal
database:

* `org.apereo.portal.security.provider.cas.CasAssertionSecurityContextFactory.enabled=false`
* `org.apereo.portal.channels.CLogin.CasLoginUrl=${portal.context}/p/login`
* `login.refUrlEncoder=local` (see the next section)
* `logout.redirect=` (empty: back to the guest page)

To keep signing in through CAS, build with `authMode=cas` and `casServerUrl` pointing at your CAS
server (uPortal-start `docs/authentication.md`). Register the portal's `/Login` URL as a CAS
service, and allow proxying to `/CasProxyServlet` if portlets use proxy tickets. CAS 5 and later
take `logout?service=` (not `logout?url=`) and follow it only with
`cas.logout.follow-service-redirects=true`. Drop `cas.ticketValidationFilter.encodeServiceUrl=false`
if you set it for CAS 3.6.

uPortal's defaults in `security.properties` are unchanged: they still point the login and logout
URLs at `${cas.protocol.server.context}`, so a portal not built from uPortal-start keeps its CAS
settings.

## Clusters: permission changes and portal events

**Permission changes take effect at once, on every node.** uPortal 5 cached each permission
decision on the node that made it, in `AuthorizationImpl.PRINCIPAL_HAS_PERMISSION` (180 s) and
`AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT` (300 s), and kept it after a grant or a
revocation. A revoked permission was still granted for up to 5 minutes to sessions that had
already used it. uPortal 6.0 clears both caches whenever a permission is added, removed or
updated. `ehcache.xml` now replicates their removals over JGroups, and the other nodes clear
theirs too. A portal with its own `ehcache.xml` needs the JGroups replicator on both caches,
with `replicatePuts=false, replicateUpdates=false, replicateRemovals=true` (see uPortal's
copy). Each permission change now costs a round of fresh permission checks, on every
node.

A permission check that runs while a permission changes doesn't cache its result, on any node.
`HAS_UNBLOCKED_GRANT` stores one marker entry that `AuthorizationImpl` removes before each step of
a change, and a check stores its result only if the marker it read when it started is still there.
While a node empties one of the caches, an old answer can still be cached in these cases: a
member's answer computed from a parent group's old answer in `HAS_UNBLOCKED_GRANT`, and the
administrator decision that `AuthorizationImpl` reads from `PRINCIPAL_HAS_PERMISSION` for an
activity the database doesn't define. Such an entry keeps the old answer until it expires, after
300 s or 180 s.

In your own `ehcache.xml`:

* Keep `replicateRemovals=true`, `replicateAsynchronously=true` and one
  `asynchronousReplicationIntervalMillis` on `org.apereo.portal.security.IPermissionSet`,
  `HAS_UNBLOCKED_GRANT` and `PRINCIPAL_HAS_PERMISSION`, as uPortal's copy does, or make all three
  synchronous. The other nodes must apply the removals of the three caches in the order they were
  made. ehcache-jgroups sends asynchronous events through one queue for each interval, and a
  synchronous event at once, ahead of the queue. With a synchronous replicator on
  `IPermissionSet` alone, another node can cache an old permission set for 6 hours.
* Don't shrink `HAS_UNBLOCKED_GRANT` to a few entries or disable it. `PRINCIPAL_HAS_PERMISSION`
  and `IPermissionSet` store an entry only while the marker is in it.

**Portal events are written from the start.** A node used to queue its portal events in memory
for the first 120 s after it started, with its other scheduled tasks. Another node's aggregator
had passed their time by then, so they were never aggregated, and every restart in a running
cluster lost the statistics of its first minutes. The queue is now flushed from the start, on
its own scheduler. The new setting
`org.apereo.portal.events.handlers.db.PortalEventDaoQueuingEventHandler.flushInitialDelay`
(default `PT0S`) sets when the first flush runs. Keep it well under
`org.apereo.portal.events.aggr.PortalRawEventsAggregatorImpl.aggregationDelay` (default `PT30S`).

**A starting node keeps trying to join the cluster.** In uPortal 5 a node that started next to a
running one sent its JGroups JOIN 4 times and waited 1 s for each answer. The running node can
answer only once it has the new node's address, which took a little over 4 s in a two-node test.
In 6 of 20 starts the new node gave up and formed a cluster of its own. Until JGroups merged the
two, 48 s or more later, it dropped the other node's cache invalidations, and what it cached in
that time kept its old value until it expired (6 hours for portlet definitions). `jgroups.xml`
now tries 8 times (`<pbcast.GMS join_timeout="1000" max_join_attempts="8">`), and the new node
joined in all of 20 starts. A portal with its own `jgroups.xml` should make the same change.

The cost falls on a portal with one server that restarts after a crash. Its old row in
`JGROUPSPING` still names it the coordinator, so it sends JOINs to that dead address before it
starts on its own: about 8.6 s with the new setting, 4.3 s before. A clean shutdown removes the
row, and the restarted server then starts at once.

**Caches are emptied when a split heals.** Servers split by the network, or by a server that
failed to join, drop each other's cache invalidations. JGroups doesn't resend them when the two
sides merge again, and in uPortal 5 an entry read during the split kept its old value until it
expired. In 6.0 the JGroups stack in `jgroups.xml` ends with a protocol that reports each
MergeView, and `MergeViewCacheClearer` then empties the caches and logs one INFO line with the
view and the number of caches. It leaves alone the caches that store the only copy of something,
such as lock objects and CAS tickets (`excludedCacheNames` in `cacheContext.xml`). The servers read the entries again from
the database, which costs a short burst of load right after the heal. A plain view change, such as
a server joining or leaving, clears nothing.

A portal with its own `jgroups.xml` must add this line as the last protocol, after
`pbcast.STATE_TRANSFER`:

```xml
<org.apereo.portal.utils.cache.MergeViewNotifier />
```

Without it, the servers don't empty their caches after a heal, and an entry read during a split
keeps its old value until it expires (6 hours for portlet definitions), as in uPortal 5. At start
uPortal logs at INFO when no JGroups stack has the protocol. The setting
`org.apereo.portal.cache.clearCachesOnMerge` (default `true`) switches the clear off.

## Deep links and failed logins with local login

The new setting `login.refUrlEncoder` (in `security.properties`) says how uPortal sends a guest
who opens a page that needs a login, such as `/uPortal/p/user-administration`, to the Sign In URL
(`org.apereo.portal.channels.CLogin.CasLoginUrl`):

* `cas`, the default, works as in 5.x: the page is encoded into the CAS `service` URL.
* `local`: the Sign In URL is the portal's own login form, such as `${portal.context}/p/login`.
  The page goes in a `refUrl` parameter and the form posts it to `/Login`, which opens the page
  after signing in. A wrong user name or password returns to the form, which shows "Invalid
  username or password" at once. In 5.x it went to the guest page without a message.

A portal that signs users in with uPortal's login form sets `login.refUrlEncoder=local`. In 5.x
such a portal sent guests' deep links to the form in the CAS encoding, which failed with HTTP 400
unless the Sign In URL ended in a query parameter such as `?refUrl=`. Remove that suffix. An
unknown value stops the portal at startup.

`LocalLoginRefUrlEncoder` now appends the page to its `loginUrl` (the Sign In URL) instead of
always sending guests to `/Login`. If you wired it in your own Spring files, set `loginUrl`, or
use `login.refUrlEncoder=local` instead.

## Requests sent just before a sign-in

A sign-in ends the browser's session and starts a new one. Requests that the page sent before
the answer to the sign-in arrived still have the old session id. In 5.x the portal started a
guest session for each of them, with a cookie of its own. When such a cookie arrived last, the
browser kept it: a refused sign-in lost its "Invalid username or password" message, or a user
was a guest right after signing in.

Now the sign-in records the id it replaced for 10 seconds. A request with that id gets one of
these answers, without a new session:

* A page load (a `GET` that accepts HTML), such as one from a second tab, is sent once to the
  same URL. The browser loads the page again with the cookie from the sign-in. The redirect
  sets the cookie `org.apereo.portal.SESSION_REPLACED_RETRY` for the same 10 seconds. A page
  load that comes back with it gets 409, so the redirect can't repeat. In 5.x such a page load
  went to `/Login`, which ended the new session.
* Any other request, such as a script's background request, gets `409 Conflict` with a short
  text body and no cookie. uPortal's own scripts and web components treat it as a failed
  request. A script of your own that treats every error status as "signed out" should leave 409
  alone, or send the request again.

`org.apereo.portal.url.ReplacedSessionIds.windowSeconds` in `portal.properties` sets the 10
seconds. Each server keeps the ids in its memory, at most 10,000 of them. With Tomcat's own
session store a load balancer sends all requests of a browser to one server, so that server
knows the id.

With sessions in Redis (`uPortal-session`), or any setup where a browser's requests can go to
different servers, a late request can go to a server that doesn't know the id. That server
starts a guest session as in 5.x, so the race can still happen there. Setting
`windowSeconds` to 0 turns the change off. A negative value stops the portal at startup.

The check is the filter `replacedSessionFilter` in uPortal's `web.xml`, right after
`ExceptionLoggingFilter`. If your overlay replaces `web.xml`, add the filter there too.

## Unsafe requests to `/api` need the CSRF token

Every POST, PUT, PATCH and DELETE under `/api` now needs Spring Security's CSRF token, as
`/api/v6-0/` already did. 5.x exempted all of `/api`, although browsers call these endpoints with
the session cookie, so another web site could make a signed-in user's browser change their
layout, permissions or portal data. The endpoints concerned are `/api/layout`,
`/api/marketplace/{fname}/rating/{rating}`, `/api/preferences/{fname}`,
`/api/preferences/definition/{fname}`, `/api/portlet-list`, `/api/v4-3/pags/{group}.json`,
`/api/import`, `/api/entity/{type}/{id}`, `/api/deletePermission`, `/api/updatePermission`,
`/api/v5-4/caches` and `/api/analytics`. Without a valid token they answer HTTP 403.

A client sends the token in the `X-CSRF-TOKEN` header, or as a `_csrf` request parameter. Every
Respondr page has the session's token in `<meta name="_csrf">` and the header name in
`<meta name="_csrf_header">`. Scripts on the page get both with `up.csrfHeaders()` from
`modern-util.js`. A client outside the page reads the meta tags of a portal page that it loaded
with the same session; the token changes when the session does, at login and logout.

These requests don't need the CSRF token:

* requests with an `Authorization: Bearer` header, such as the ID token from
  `/api/v5-1/userinfo`;
* `/api/v5-5/oauth/token` and `/api/v5-1/userinfo`;
* `/Login` and `/Logout`.

`/api/updatePermission` changed permissions on a GET, which no CSRF check covers. It now accepts
POST only.

Customizations that call these endpoints with the session cookie must send the header. The
archived projects uPortal-home and uportal-app-framework don't send a CSRF token, so their layout
calls (uPortal-home's `addPortlet`, `removeByFName` and `movePortletAjax` with `useOldLayout`
on), Marketplace rating (`saveRating`), skin (`chooseSkin`) and add-to-home calls fail against
6.0. Adopters still running them must change their own copies to send the token or a Bearer
token, or stop using those calls.

## The account forms check what they are given

In 5.x the Self Edit Account and User Administration forms saved a password whose confirmation
differed, and "Create a User" with a user name that was already taken saved over that account
(MOD-I195). Web Flow looks for a validator bean named after the form's model, `accountFormValidator`,
but the bean was `personValidator`, so `PersonFormValidator` never ran. `flowsContext.xml` now
gives the bean the alias `accountFormValidator`. Both forms now refuse a differing confirmation
("Passwords must match") and a new account with a taken user name ("Username is already in use").

A site that overrides `self-edit-account/editLocalAccount.jsp` should start again from the new
page. The old page's script compared the inputs' `textLength`, which is undefined on an input. Its
error block showed the errors of a model called `person`, not `accountForm`.

## Self Edit Account asks for the current password

In 5.x anyone at a signed-in user's screen could change that user's password in Self Edit Account
without knowing it. The form now has a "Current Password" field, and the portal saves a new
password only when that field holds the user's password. If it is empty, the form shows "Please
enter your current password"; if it is wrong, "Provided password does not match the current
account password". Saving changed attributes without a new password doesn't need it. User
Administration, where an administrator sets other users' passwords, does not ask for one.

The check is `PersonFormValidator.validateEditOwnAccount`. Web Flow calls it because the form's
view-state in `self-edit-account.xml` is now `editOwnAccount` (the view is still
`editLocalAccount`). A site that overrides `self-edit-account.xml` or
`self-edit-account/editLocalAccount.jsp` should take the new state id and the `currentPassword`
input from this version. A site with its own message bundles can translate the new key
`please.enter.current.password`.

## Password reset links expire

In 5.x the link in a Forgot Password email worked until it was used or a new one replaced it,
however old it was. Forgot Password now also stores when it issued the token, in the local
account's `loginTokenIssued` attribute, and the link works for
`org.apereo.portal.portlets.account.resetTokenLifetime` after that. The setting is an ISO-8601
duration in `portal.properties` and defaults to `PT1H` (one hour). A value that is zero, negative
or not a duration stops the portal at startup.

An older link shows "Invalid password reset URL" with "This password reset URL has expired. Send a
new email to get a new one." and the link to send one. A link sent by 5.x has no
`loginTokenIssued`, so it has expired once the portal runs 6.0. Users who still need one ask for a
new email.

`UserAccountHelper.issueLoginToken(account)` sets both attributes; the `forgot-password` flow
calls it through `requestPasswordReset`. A site with its own flow that sets `loginToken` directly should call it instead, or its
links expire at once. A site with its own message bundles can translate the new key
`password.reset.url.expired`.

## Forgot Password gives every user name the same answer

In 5.x Forgot Password told anyone which local accounts exist: a known user name got "Reset email
sent" and an unknown one the channel error. It also said the email was sent when sending failed.
Known and unknown user names now get the same page, "Check your email": "If that user name has
a local account with an email address, reset instructions were sent. Contact the help desk if
nothing arrives."

The portal doesn't send an email for an unknown user name or an account without an email
address. A send that fails is logged at ERROR by `EmailPasswordResetNotificationImpl`, with the
account name and without the link. Administrators who watch the log for those lines can help
users who report that nothing arrived. An account without an email address is logged at WARN.

The flow now calls `UserAccountHelper.requestPasswordReset(request, userName)`. A site that
overrides `forgot-password.xml` or `sendTokenSuccess.jsp` should take the new versions. The keys
`reset.email.sent` and `password.reset.instructions.have.been.sent.to.your.email.address` are
gone from every bundle, so no language still says the email was sent. Their replacements are
`password.reset.requested` and `password.reset.requested.instructions`, in English only for now.

## Respondr fixes for the accessibility checks

The accessibility check (axe-core, WCAG 2.1 A and AA) found these problems on the portal's key
pages. Respondr and the portlets in uPortal now avoid them:

* Cards and title bars of the uPortal portlets and of Respondr's portlet chrome had
  `role="section"` or `role="sectionhead"`. Both are abstract ARIA roles, which a page must not
  use. The attributes are gone. A skin or script that selects on `[role="section"]` or
  `[role="sectionhead"]` must select on the classes instead, such as `.portlet` and
  `.portlet-titlebar`.
* `#portalNavigation` and each region portlet's `section` had `aria-selected="false"`, which
  their roles don't allow. The attribute is gone.
* Links in paragraphs and in the footer regions are underlined. Before, only their colour marked
  them, and they were underlined only on hover. To keep the old look, a skin overrides
  `p a` and `footer a` in Respondr's `tags.scss` (the colour must then give a contrast of at
  least 3:1 with the text around it).
* The Permissions search inputs and the Portlet Manager's State and Category filters have
  accessible names.
* The header's search button showed only its icon, because `header.scss` hid its text with
  `display: none`, which also hides it from screen readers. The text is now hidden only visually
  (`.visually-hidden`), so the button's name is the `search.submit` message. The button looks
  the same.

## Tomcat's error pages no longer show the Tomcat version

uPortal-start's `etc/tomcat/conf/server.xml` now puts an `ErrorReportValve` on the Host with
`showReport="false"` and `showServerInfo="false"`. Tomcat writes its own error page when no
webapp's `error-page` answers: a 404 in uPortal (whose `web.xml` maps only 500) or outside every
webapp, a request the connector rejects (such as an invalid percent-encoding), and an exception in
a webapp without an `error-page`. These pages used to end in "Apache Tomcat/9.0.x" and show the
exception message. Now their title and heading give only the status code and its reason phrase.
Tomcat's logs still record the cause. The connector sends no `Server` header unless its `server`
attribute is set, and uPortal-start doesn't set it.

A portal that keeps its own `server.xml` adds the same valve inside its `<Host>`. Monitoring that
read the message text of these pages has to read the status code instead. uPortal-start
`tests/api/error-pages.spec.ts` checks one page of each kind.

## Tomcat's documentation, examples and ROOT page are gone

uPortal-start's `tomcatConfig` (which `tomcatInstall` runs) now deletes Tomcat's `docs`,
`examples` and `ROOT` webapps, and installs `etc/tomcat/webapps/ROOT`, which only redirects `/`
to `/uPortal/`. Tomcat's ROOT page named the Tomcat version, and anyone could open the
documentation and the examples, some of which echo request data. `/docs/` and `/examples/` now
answer 404. A portal whose context path is not `/uPortal` changes the target in
`etc/tomcat/webapps/ROOT/index.jsp`.

The `manager` and `host-manager` webapps stay. They have no users by default, so they answer 401.
A site that uses them must add a user with the `manager-gui` or `admin-gui` role to
`conf/tomcat-users.xml`. A site that doesn't can delete `webapps/manager` and
`webapps/host-manager` from its Tomcat. uPortal-start `tests/api/tomcat-webapps.spec.ts` checks
the redirect and that the documentation and examples are gone.

## Respondr's tab bar, header and phone menu fit their boxes again

Respondr's header, phone menu and tab bar broke in the move to Bootstrap 5, whose `.row > *` and `.container-fluid`
now set `width: 100%`. The layout checks at standard screen sizes (uPortal-start
`tests/layout`) found them, and the skin now fixes them:

* Below 576 pixels, the menu button was as wide as the screen, plus a 12-pixel margin that put
  its right end past the edge. The user links went on a second row, and the fixed header covered
  the top of the logo. The menu button is now a small button on the left, with the user links on
  the same row.
* Below 576 pixels, the open menu showed the tabs side by side in a sidebar wider than the 270
  pixels that the page moves over. The first tab was cut off and the last ones could not be
  reached. The tabs now stack in a 270-pixel sidebar.
* From 576 pixels, the first tab started 4 pixels left of the tab bar, because every tab has a
  -4px left margin. The tab bar now starts with the first tab, so all tabs sit 4 pixels further
  right.

A portlet in the pre-content region that floats its content, such as the quickstart's feedback
link, now has the height of that content instead of 0. Skins that copy Respondr's
`navigation.scss`, `header.scss` or `regions.scss` need the same changes.

## Entity keys (typeAndIdHash) spell out every character

`typeAndIdHash`, the key that `/api/entities.json`, `/api/entities/{type}/{id}.json` and
`/api/permissions/principals.json` return for each group and person, keeps the letters A to Z and
a to z and the digits as they are. It now writes every other character, `_` included, as `_`, the
character's code point in hexadecimal, and `_`. 5.x wrote each of them as `__`:

| Group or person | 5.x | 6.0 |
| --- | --- | --- |
| group `pags.Authenticated Users` | `group_pags__Authenticated__Users` | `group_pags_2e_Authenticated_20_Users` |
| person `admin-lo` | `person_admin__lo` | `person_admin_2d_lo` |

In 5.x different ids could get the same key: `pags.Café` and `pags.Cafè` both became
`group_pags__Caf__`, and `a.b` and `a_b` collided too. The Portlet Manager puts this key in the
`name` of each principal's permission checkboxes, so choosing BROWSE for one of those groups also
chose it for the other (MOD-I274).

The key isn't stored. A script or skin that builds a key itself from a group or person id, or
that compares keys it saved from 5.x, must use the new form. Code that only passes on the key the
API returned keeps working.

## Size the database's connection limit

uPortal's three pools (`PortalDb`, `RawEventsDb`, `AggrEventsDb`) can each open 100 connections,
and the bundled portlets open their own pools on top. Under load they need more than PostgreSQL's
default `max_connections` of 100: with 16 people using a portal at once they opened 127. The web
application that asks last then fails with "too many clients". Each page keeps a connection open
while its portlets render, and each portlet render takes another.

Set PostgreSQL's `max_connections` to at least 150, or size it from your own peak. uPortal-start
`docs/connection-budget.md` lists every pool, the measurements, and how to read your peak from the
pools' JMX beans (`uPortal:section=DataSource,name=PortalDb`) or from `pg_stat_activity`.

## A short Soffit signing key stops the portal at startup

uPortal 6.0 uses jjwt 0.13. The portal now builds the signing key from
`org.apereo.portal.soffit.jwt.signatureKey` when it starts. A key that decodes from Base64 to
fewer than 32 bytes stops the startup, with a message that gives the property. In 5.17 such a
key failed, or was accepted, when the first token was signed. The default key and uPortal-start's
settings are long enough. If you set your own key, check its length before the upgrade.

## Respondr reads right to left in Arabic, Hebrew, Persian and Urdu

When the user's locale is written right to left, Respondr now mirrors the page: the header, the
tab bar, the columns, the portlet title bars and the phone menu start on the right, and text is
aligned to the right. 5.x laid these pages out left to right. Web components on the page already
follow the locale (MOD-D51).

* The `<html>` element has `dir="rtl"` next to `lang`. Themes get the direction as the
  `USER_DIR` stylesheet parameter (`rtl` or `ltr`), from the same locale as `USER_LANG`. A
  locale is right to left when its language is Arabic, Hebrew, Persian, Urdu, Pashto, Sindhi,
  Uyghur, Yiddish, Dhivehi or Central Kurdish, or when its script subtag is a right-to-left
  script such as `Arab` or `Hebr` (`pa-Arab`).
* The build makes `defaultSkin-rtl.css` from `defaultSkin.css` with RTLCSS, as Bootstrap makes
  `bootstrap.rtl.css`. For a right-to-left locale the Dynamic Respondr Skin portlet links that
  file instead of `defaultSkin.css`. Left-to-right pages are unchanged.
* In a right-to-left page, icons that point along the line (arrows, chevrons, angles, carets,
  sign in and sign out) are mirrored.

A skin of your own, such as one made with uPortal-start's `skinGenerate`, has no mirrored copy,
and neither has a skin that the portlet compiles from its preferences (`dynamic` set to true). For a right-to-left locale the portlet then links the skin itself, and the
page has `dir="rtl"` over a layout that doesn't mirror. To mirror it, put a copy made with
RTLCSS next to the skin as `<skinName>-rtl.css`:

```sh
npx rtlcss mySkin.css mySkin-rtl.css
```

To offer a right-to-left language, add its locale to `portal_locales` and a message bundle for
it, as for any language.

## A deleted portlet no longer takes the rest of its column with it

When a portlet is deleted from the portal, the next save of a user's layout drops the layout node
that placed it. In 5.17 the save also dropped every node after it in the same folder: the other
portlets in that column, and the user's position directives there. Now only the deleted portlet's
node is dropped. Layouts that already lost nodes this way don't get them back.

## Layout exports keep the preferences of a user's own portlets

A user's exported layout (`*.layout.xml`) has a `preferences` element with the portlet
preferences of the portlets on the layout. In 5.17 it listed only the portlets that came from a
fragment: the export removed the layout's node ids before it matched each portlet to its node,
and the portlets on the user's own tabs had no match. Importing such a file then deleted their
preferences. Exports now list both, and their import restores both. Files exported from 5.17
still lack the preferences of the user's own portlets.

## Layout actions on a node the layout no longer has answer 400

A user who is signed in twice can change the layout from both sessions. Each session saves its
own copy of the user's layout. The later save replaces a change made in the earlier session, as
in 5.17. The earlier session's page can still show the lost node, such as a tab it added.

When the layout API (`/api/layout`) is asked to change such a node, it now answers 400 with the
JSON body `{"error": "Unable to locate node with id: <id>"}` and leaves the layout as it is. It
used to answer 500 with the portal's error page, and the log had the stack trace of a
`NullPointerException` or of a `PortalException` "Element with ID=... doesn't exist". The log now
has the warning "A layout action asked for a node the user's layout doesn't have", without the id.
The actions are `renameTab`, `removeElement`, `moveElement`, `movePortlet`, `movePortletAjax`,
`moveTab`, `changeColumns`, `addPortlet`, `addFolder` and `updateAttributes`. `updatePermissions`
already answered 400 with `{"error": "Invalid node id <id>"}`.

The page doesn't tell the user that the change failed, and it shows the change until the page is
loaded again.

## Portlet resources send Cache-Control

A portlet resource response with an expiration time now has a `Cache-Control` header, with the scope
(`private` or `public`) and `max-age` that the portlet or its `expiration-cache` in `portlet.xml`
asks for. uPortal 5 wrote these under the header name `CacheControl`, which browsers and proxies
don't read, so those responses had a future `Expires` and no `Cache-Control`.

Browsers and proxies now follow the portlet's settings. Under uPortal 5 a shared proxy could
already store these responses until their `Expires`. Now it keeps a `private` one out of its
shared cache, and stores a `public` one for its `max-age`. Make sure that no portlet of yours with
per-user data in its resources sets `cache-scope` to `public`. A portlet with an `expiration-cache` of 0 doesn't send caching headers, as before.
