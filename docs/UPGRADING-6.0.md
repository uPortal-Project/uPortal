# Upgrading to uPortal 6.0

uPortal 6.0 moves to current versions of Hibernate, Spring and the servlet API. This page lists what
adopters have to check or change when they upgrade an existing portal.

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

A container of SQL Server 2025 can stop within seconds of its start. This is a fault of SQL Server, not of
uPortal, and SQL Server 2022 didn't show it in our tests. Remove the container and start a new one, because
the same container mostly stops again.

uPortal 6.0 always starts with a new database. The copy tool (`uPortal-db-migrate`, run with
`./gradlew dbMigrate` in uPortal-start) fills it with the data of your 5.17 database, which can be on
an older server and of another vendor, and checks every table after the copy. It only reads the
5.17 database, so you can go back to it. Don't start a 6.0 portal on the 5.17 database: 6.0 doesn't
support that.

**Do you already run an earlier build of 6.0?** Its database needs two new tables before the first
server or command-line tool starts on the new build. See [Add the two tables to a 6.0
database](#add-the-two-tables-to-a-60-database).

The tool needs only an account that may read the source database. Create it when the 5.17 portal has
stopped, because some of these rights cover only what exists at that moment:

* **PostgreSQL:** `SELECT` on all tables and all sequences of the schema, and on each large object
  (`GRANT SELECT ON LARGE OBJECT <oid>` for each `oid` in `pg_largeobject_metadata`).
* **MySQL and MariaDB:** `SELECT` on the database (`GRANT SELECT ON <database>.*`).
* **SQL Server:** a database user with `SELECT` on the database (`GRANT SELECT TO <user>`).
* **Oracle:** `CREATE SESSION`, and `SELECT` on each table and each sequence of the portal's schema.
  Pass that schema as `--source-schema`.
* **HSQLDB:** `SELECT` on each table and `USAGE` on each sequence.

uPortal 6.0 also expects `READ_COMMITTED_SNAPSHOT` to be on in a SQL Server target
([details](#sql-server-switch-read_committed_snapshot-on)). The copy works without it, but the tool warns
you, because you have to switch it on before you start uPortal.

uPortal 6.0 creates `nvarchar` columns on SQL Server, so they can store all characters. The bundled
portlets, such as News Reader, still create `varchar` columns for their own tables there. Before it writes a
row, the copy tool checks that the target can store your text. If a target has other columns or another
character set, the tool stops and reports each column that can't, the number of rows, and the key and the
first such character of one of them. You can then do one of these:

* Replace those characters in the 5.17 database, and copy again. The portal shows the new text.
* Copy to a database with a Unicode character set (`utf8mb4` on MySQL and MariaDB, `AL32UTF8` on Oracle).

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

On MariaDB 11.6 and later, InnoDB's REPEATABLE READ refuses to update a row that another transaction
changed after this one read it ("Record has changed since last read", error 1020). uPortal runs its
layout saves, its counter blocks (`UP_SEQUENCE`) and its cluster locks under READ COMMITTED on every
database. So layout saves of the same user can overlap on MariaDB too, and servers can fetch a block of
the same counter at the same moment. As on the other databases, the later save replaces the earlier
one. You don't have to change your database settings.

A user's sessions show a layout reset at their next page load ([Reset My Layout is a web
component](#reset-my-layout-is-a-web-component)). They show a layout change made in another session
at their next page load after any sign-in of that user. A change made in a session that still shows
the older layout still replaces the saved one.

### Plan the copy of a large database

The portal is off while its database is copied. A copy with every event of a large campus takes
hours, and nearly all of that is the raw portal events (`UP_RAW_EVENTS`). The 6.0 portal can start
without the older ones, so copy them afterwards.

How many raw events you have depends on `PortalEventPurgerImpl.purgeDelay`. With the default,
`PT1H`, the portal deletes an event about an hour after it has counted it, and one copy of
everything is enough. Check with `SELECT COUNT(*) FROM UP_RAW_EVENTS`.

Expect about these times. They were measured with four threads on a machine with four cores that ran
both databases and the tool, so yours will differ. "Everything else" is 16.9 million rows, for
100,000 people and two years of statistics.

| Copy from PostgreSQL 16 | Into PostgreSQL 18 | Into MariaDB 12.3 |
| --- | --- | --- |
| Everything else: copy and check | 3 minutes (6 without the `GRANT` below) | 4 minutes |
| 4 million raw events: copy and check | 4 to 5 minutes | 2 to 3 minutes |
| 155 million raw events (30 days, calculated) | 3 hours or more | 1.5 hours or more |

`dataInit` took about two minutes and the first start of the portal under one. Most of the
"everything else" time goes to the statistics tables, `UP_PORTLET_EXEC_AGGR` and
`UP_SEARCH_REQ_AGGR`, and grows with the years you keep.

**A few weeks before**

1. Create the target database, deploy 6.0 for it, run `dataInit`, and start and stop the portal
   once. The portlets create their tables on the first start. None of this touches the 5.17 portal.
2. On a PostgreSQL target, let the tool check the foreign keys once after the copy instead of for
   each row. A superuser may do that. For another user, a superuser gives the right on PostgreSQL 15
   or later, and can take it back after the copy:

   ```sql
   GRANT SET ON PARAMETER session_replication_role TO uportal;
   ```

   The tool uses it only while it inserts rows, and says at the start of the copy which way it goes.
   It still checks each row if the portal's tables have triggers, rules or deferrable unique keys of
   your own, because those would be left out too.

   A managed service has no superuser for you. Amazon documents this setting for RDS, for a member of
   `rds_superuser` or after the `GRANT` above
   ([Turn off foreign keys on RDS](https://repost.aws/knowledge-center/rds-postgresql-foreign-keys)).
   Its own migration service uses the setting to load Aurora as well.
   There are reports that it works for the administrator on Azure Database for PostgreSQL, and that
   Google Cloud SQL refuses it. We haven't tested the tool on these services. It tries the setting by
   itself, and checks each row where the service refuses it.
3. On a PostgreSQL source with many raw events, let the tool sign in as the owner of the 5.17
   database. A read-only account needs a `GRANT` on each large object, one per raw event, which
   takes about 45 seconds for a million.
4. Practice on a restored backup of the 5.17 database, on the servers you will use. Run both
   copies below, sign in to the copied portal, and note how long each step took. Raise `--threads`
   up to the number of cores of the busier database server, as long as the copy gets faster. The
   first copy refuses a target whose portal ran after the backup was made, and one that a copy has
   finished in. In a practice run, add `--discard-target-changes` to its `-PdbMigrateArgs`. After
   the last one, make the target new: repeat step 1 in an empty database.
5. Keep the options that worked. `./gradlew dbMigrate -PdbMigrateDryRun` checks the plan and
   counts the rows without writing anything.

**On the day**

1. Stop the 5.17 portal on every server, and leave it off. The copy reads the source several
   times, and the second copy relies on nothing having changed.
2. Copy everything except the older raw events, and check it:

   ```sh
   ./gradlew dbMigrate -PsourceDbVendor=postgres-16 -PtargetDbVendor=postgres-18 \
       -PdbMigrateClearTarget -PdbMigrateSourceZone=America/New_York \
       -PdbMigrateArgs='--raw-events recent --threads 8'
   ```

   The recent events are the ones that the 5.17 portal had not yet counted for its statistics. The
   6.0 portal counts them after it starts. The run reports their start date and keeps it in the
   target for the second copy. If the 5.17 portal has never counted its events, the run copies all
   of them and says so, and you can leave out step 4.
3. When it reports `SUCCESS`, start 6.0 on the target. The portal is available again.
4. Copy the older raw events while 6.0 runs:

   ```sh
   ./gradlew dbMigrate -PsourceDbVendor=postgres-16 -PtargetDbVendor=postgres-18 \
       -PdbMigrateSourceZone=America/New_York \
       -PdbMigrateArgs='--raw-events older'
   ```

   The portal doesn't read these events. Only your own reports on `UP_RAW_EVENTS` miss them until
   this copy is done. It leaves out the events that 6.0 will delete within a day, and counts
   with the `purgeDelay` of your 5.17 portal. Keep that delay in 6.0 until the copy has finished.
   With a shorter one, 6.0 deletes events during the copy and the check reports them as missing.
   `--resume` then finishes it. Skip this step if you don't need the events.

**The tool's own table**

The tool adds a small table to the target, `UP_DB_MIGRATE`, with a row for each copy. Once the first
copy has finished, the tool refuses to copy over that target, because people may have used it. Leave
the table there. If you delete it, that protection is gone, and the second copy needs the start date
of the recent events from the first copy's report, as in `--raw-events-before 2026-12-19T06:00:12`.
The tool also doesn't know about people who use a 6.0 database that it never filled. In both cases it
compares only events and dates, and `-PdbMigrateClearTarget` can then delete what people changed.

The portal doesn't use the table, and a later copy from this database leaves it out.

Run only one copy at a time. When a second one starts, the first stops before its next table.

**If the first copy stops (6.0 not started yet)**

**Warning:** start 6.0 for your users only after a first copy that reported `SUCCESS`. A check with
`-PdbMigrateVerifyOnly` doesn't finish a copy that stopped, and reports `FAILED` for it. Until then,
`--resume` and `-PdbMigrateClearTarget` delete every row that differs from the 5.17 database. The
tool also looks for the events of a portal that ran on the target, but it can miss one.

If the tool refuses and you're sure that nobody has used the target, make a new one: an empty
database, `dataInit`, and one start and stop of 6.0, which creates the tables of the portlets. In
the old database, `dataInit` would leave `UP_DB_MIGRATE`. Then run step 2 on the new target. Don't
add `--discard-target-changes` on the day.

A copy that lost a database, or whose process was killed, never reports `SUCCESS`. Make sure first
that its process has ended, and not only its terminal. Then go on with it:

```sh
./gradlew dbMigrate -PsourceDbVendor=postgres-16 -PtargetDbVendor=postgres-18 \
    -PdbMigrateSourceZone=America/New_York \
    -PdbMigrateArgs='--raw-events recent --threads 8 --resume'
```

Give it the same `--include`, `--exclude`, `--skip-raw-events` and `--rules` as before. It keeps the
complete tables and the finished parts of large ones, and copies the rest. Then it checks every row. If the check reports a mismatch in a large table, `--resume` can't repair it. Start
over with the command of step 2, or with a new, empty target. On PostgreSQL a new target is faster,
because `-PdbMigrateClearTarget` takes about two minutes for each million raw events in it.

**If the second copy stops (6.0 is running)**

**Warning:** never run the first copy again now. It would delete what people have changed in 6.0. Each
command here has `--raw-events older`. Such a copy deletes only events that came from 5.17.

```sh
./gradlew dbMigrate -PsourceDbVendor=postgres-16 -PtargetDbVendor=postgres-18 \
    -PdbMigrateSourceZone=America/New_York \
    -PdbMigrateArgs='--raw-events older --resume'
```

If that reports a mismatch, use `--clear-target` in the place of `--resume` in the same command. It
starts the second copy over and leaves everything else in 6.0 alone.

**Going back**

The copy only reads the 5.17 database. To go back, stop 6.0 and start the 5.17 portal on its old
database again. What people changed in 6.0 is only in the new database. To try again after that,
make a new target as in the first step above and run step 2 on it. The tool refuses the old one.
Keep the 5.17 database until the second copy has finished
and you're sure you won't go back.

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

`org.springframework.util.xml.FixedXMLEventStreamReader` is gone. It was a copy of a Spring class
with a fix that Spring has had for years. In code that uses it, write
`StaxUtils.createEventStreamReader(eventReader)` instead of
`new FixedXMLEventStreamReader(eventReader)`. `StaxUtils` is Spring's, in the same package, and it
returns an `XMLStreamReader`.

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
`MVCDispatcherServlet`. The servlets on `/health-check` and `/api/analytics` have the same limit.
`/Login` takes no uploads, so Tomcat doesn't parse a multipart body sent there. If your overlay changed `maxUploadSize`, set `<max-request-size>` in `web.xml`
instead. Tomcat's `maxPartCount` on the connector in `server.xml` still limits the number of
parts.

Spring now hands a multipart `PUT`, `PATCH` or `DELETE` to these servlets to Tomcat to parse.
Commons parsed `POST` only.
`MultipartFile.getOriginalFilename()` now returns the name as the browser sent it, path included.
Commons cut the path.

Filters now see the form fields of a multipart request to `/api/*`, `/health-check` and
`/api/analytics`, because Tomcat parses the body when a filter calls `getParameter`. So the CSRF
check accepts the token as a `_csrf` form field in a multipart `POST` to `/api/import`, as well as
in the `X-CSRF-TOKEN` header. A request without a valid token gets 403 (see
[Unsafe requests to `/api` need the CSRF token](#unsafe-requests-to-api-need-the-csrf-token)).

## The `jsonView` bean uses Jackson

The `jsonView` bean in `mvcViews.xml` is now `org.apereo.portal.web.view.JsonLibCompatibleJsonView`,
a `MappingJackson2JsonView` that writes null bean properties as json-lib did (`""`, `0`, `false`
or `[]`, by type). The `json-lib-ext-spring` jar is gone. The layout API (`/api/layout`) gives the
same JSON as before. The `getData` resource URL of the Google Analytics configuration portlet
answers with the stored configuration. The portlet's page doesn't call that URL.

If your overlay has a view or a controller that uses `net.sf.json.spring.web.servlet.view.JsonView`,
use `MappingJackson2JsonView` instead.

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
that holds the session. The portal no longer contains Ehcache 2, which the jar needs.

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
generated description. 6.0 has no replacement for it. [API.md](developer/other/API.md) describes the
APIs.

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

## A soffit starts with `@SoffitApplication` alone

`@SoffitApplication` and `SoffitRendererConfiguration` now bring `JwtEncryptor` and
`JwtSignatureAlgorithmFactory`. If your soffit declares these as `@Bean` methods of its own, remove
them, or it stops with "expected single matching bean but found 2". A soffit that finds them with
`@ComponentScan` or `@Import` can stay as it is.

A soffit no longer needs `spring.main.allow-circular-references=true` on Spring Boot 2.6 or later.
`ModelAttributeService` now looks for `@SoffitModelAttribute` when all beans exist.

## Spring Framework 7.1

uPortal now runs on these versions:

| Library | uPortal 5.17 | uPortal 6.0 |
| --- | --- | --- |
| Spring Framework | 4.3.30 | 7.1.1 |
| Spring Security | 4.2.20 | 7.2.1 |
| Spring Web Flow | 2.4.8 | 4.0.3 |
| Spring Session | 1.3.5 | 4.2.0 |
| Spring LDAP | 2.3.4 | 4.2.1 |
| Spring-WS | 2.1.2 | removed |

Nothing in the portal used Spring-WS, so it is no longer in the web application. A portlet that
needs it brings it in its own WAR.

The defaults of Spring Security 7 are on. See
[Spring Security uses the defaults of version 7](#spring-security-uses-the-defaults-of-version-7).

If your overlay or a portlet deployed inside the portal web application has its own Java code or
Spring XML, check it against the migration notes of Spring Framework 5 to 7 and of Spring Security 5
to 7. See also [The portal uses Jakarta EE](#the-portal-uses-jakarta-ee). Spring 5 removed,
among others, Spring Portlet MVC (uPortal's own copy is described above), the
`orm.hibernate3` package, `DefaultAnnotationHandlerMapping` and `AnnotationMethodHandlerAdapter`.

### What Spring 7 adds to the list

* An address of Spring Security's schema with an older version in it, such as
  `spring-security-6.5.xsd`, stops the portal. Use the address without a version, as uPortal's own
  contexts do.
* `request-matcher="ant"` and `request-matcher="mvc"` in Spring Security's XML are gone, and so are the
  classes `AntPathRequestMatcher` and `MvcRequestMatcher`. Leave the attribute out, or use
  `PathPatternRequestMatcher` in code.
* `HttpHeaders` is no longer a `Map`, and `ListenableFuture` is gone.
* A form that Spring MVC binds may nest its fields 5 levels deep. A deeper field answers 400.
* A controller that returns a JAXB class answers in XML only if you register the JAXB converter.
* The entity manager factories can no longer be injected as Hibernate's `SessionFactory`. Inject
  `EntityManagerFactory`, and call `unwrap(SessionFactory.class)` on it.
* When a request needs a sign-in, Spring Security redirects to its `/login` with a relative address
  (`/uPortal/login`) in `Location`. It used to send the whole address, with scheme and host.
* Web Flow 4 binds a form's fields through plain bean properties and maps only. If a flow of your own
  binds through another `PropertyAccessor`, allow it with `setDataBindingPropertyAccessorPredicate`
  of `WebFlowSpringELExpressionParser`.
* `UserLayoutHelperImpl` no longer extends `JdbcDaoSupport`. A subclass has no `getJdbcTemplate()`
  any more, and a missing data source shows when a layout is reset, not at startup.
* Jackson 2 still makes and reads the portal's JSON. Leave Jackson 3 (`tools.jackson`) out of the web
  application for now, or Spring uses it in place of Jackson 2.

### Names of method parameters

Spring 6.1 and later need the compiler option `-parameters` to know the name of a method parameter.
Without it, code such as `@PathVariable String id` or `@RequestParam String name` compiles and
fails at the first request. uPortal's own build sets the option. If your overlay has such code, add
the option to the overlay's build, or put the name in the annotation, as in `@PathVariable("id")`.

```groovy
tasks.withType(JavaCompile).configureEach {
    options.compilerArgs.add('-parameters')
}
```

### Transaction interceptor and aggregation DAOs

* `org.apereo.portal.spring.tx.TransactionManagerCachingTransactionInterceptor` is removed,
  because Spring caches the transaction managers itself. If your code or Spring XML uses it, use
  Spring's `TransactionInterceptor`.
* `org.apereo.portal.spring.tx.DialectAwareTransactionInterceptor` and its annotation
  `DialectAwareTransactional` are removed. `persistenceContext.xml` has `<tx:annotation-driven/>` in
  place of the interceptor. On PostgreSQL the portlet definitions and entities are now read without
  a transaction, as on the other databases.
* `BaseStatisticsReportController.getBaseAggregationDao()` returns
  `BaseAggregationDao<? extends T, K>`. A subclass that returns `BaseAggregationDao<T, K>` still
  compiles.
* If your code injects an aggregation DAO, such as `LoginAggregationDao<LoginAggregation>`, change it
  to `LoginAggregationDao<? extends LoginAggregation>`. Spring 6.2 finds a bean only for the second.

### URL suffixes under `/api`

Spring no longer adds a file extension to the paths it maps. A request for `/api/groups.json`
or `/api/groups.xml` used to reach the controller mapped to `/api/groups`, and now answers 404 Not
Found. Use the paths the controllers declare:

| 5.17 also answered | Use |
| --- | --- |
| `/api/groups.json`, `/api/groups.xml` | `/api/groups` |
| `/api/v5-0/people/me.json` | `/api/v5-0/people/me` |
| `/api/v5-0/people/{username}.json` | `/api/v5-0/people/{username}` |

Paths that uPortal declares with their extension, such as `/api/people.json`, `/api/portlets.json`
and `/api/v4-3/dlm/layout.json`, are unchanged.

A dot in the last part of the path is now part of the value. `/api/v5-0/people/john.smith` looks up the
user `john.smith`.

### Views of your own controllers under `/api`

`mvcServletContext.xml` no longer has a `ContentNegotiatingViewResolver`. uPortal's own answers don't
need it. A controller of your own under `/api` that returns a view finds it through the resolvers in
`mvcContext.xml`:

* The view names `json` and `jsonView` work as before. They always answer in JSON. A path that ends in
  `.xml` used to get an attempt at XML.
* A method that returns an object, without a view name and without `@ResponseBody`, used to answer in
  JSON, such as `{"account": {...}}` for an `Account`. Now the portal looks for a JSP with the name of
  the path and answers 404. Return a `ResponseEntity`, or add `@ResponseBody`. Then the answer is the
  object without the name around it.
* A view name that uPortal doesn't have, such as `return "accounts"`, also got JSON by default. Use
  `json`.

If your overlay replaces `mvcServletContext.xml`, take over the bean `permissionEvaluator`.
`EntitiesRESTController` asks it for each entity.

### Sessions stored in Redis

* Sessions that Spring Session stored in Redis are lost at the upgrade, so everyone is signed out
  once. They hold serialized Spring Security 4 objects, which Spring Security 7 can't read. Delete
  the `spring:session:*` keys when you upgrade. Sessions Tomcat saved to disk hold the same
  objects and are dropped too.
* uPortal connects to Redis with Lettuce instead of Jedis. The `org.apereo.portal.session.redis.*`
  settings are unchanged, with one difference: `org.apereo.portal.session.redis.timeout` (in
  milliseconds) is now the time a Redis command may take. When it is not set, Lettuce allows 60
  seconds, where Jedis allowed 2 seconds. Set it to `2000` to keep the old limit.
  `org.apereo.portal.session.redis.database` applies to standalone and sentinel servers. A Redis
  cluster has only database 0.
* As in 5.17, the portal sends the command `CONFIG` to Redis at the start, and doesn't start if Redis
  refuses it. Many hosted services do. The error now says what to do: set the Redis parameter
  `notify-keyspace-events` to `Egx` in the settings of the service, and
  `org.apereo.portal.session.redis.skipconfigcommand=true` in `uPortal.properties`. The README of
  `uPortal-session` has a table of services.
  The portal checks the parameter every 30 seconds and sets it again, because Redis forgets it
  when it restarts. With `skipconfigcommand` it doesn't.
* With a Redis cluster, each portal server opens one more connection to each master, to hear when a
  session ends.
* The connection can use TLS, also with a certificate of the portal's own. The portal can sign in to
  Redis with a user name. Set `org.apereo.portal.session.redis.tls.enabled=true`. The README
  of `uPortal-session` has the other settings. Without TLS, the portal logs a warning at the start when
  Redis is on another computer.
* If your overlay defines its own `RedisConnectionFactory` with `JedisConnectionFactory`, add Jedis 3
  to the web application or move it to `LettuceConnectionFactory`.
* The mode, window state and render parameters of a portlet last from one page to the next, and
  attributes from CAS or from request headers last after the sign-in.
* As in 5.17, only the portal's own session is in Redis. What a portlet from another web application
  keeps in its session, such as Calendar, stays in the memory of that Tomcat. It is gone after a
  restart and on another node, while the user is still signed in. So send a user's requests to the
  same node.
* As in 5.17, a servlet that a portlet's web application has of its own doesn't see the portlet's
  session. The browser sends the cookie `SESSION` only to `/uPortal`, so Tomcat starts another session
  for the servlet. The upload of attachments in Simple Content is such a servlet, and answers 500.
* A guest's choice of language lasts for the session.
* The portal's session cookie is `SESSION`. Code that looks for `JSESSIONID` doesn't find it.
* When one browser sends another layout change within about 50 ms, such as a second tab, only one of
  them is kept, although both are answered as saved. With sessions in Tomcat, they wait for each other
  and both are kept.

### Logging

Spring 7 logs through `commons-logging`. uPortal leaves that jar out and keeps `jcl-over-slf4j`, so
Spring and other libraries that use commons-logging still log to SLF4J and Logback as before. If your
overlay adds Spring jars, exclude `commons-logging:commons-logging` there too, because both jars
define the `org.apache.commons.logging` classes.

### `@Required` is gone

Spring 6 removes `@Required`. uPortal no longer uses it, and `applicationContext.xml` no longer
declares `RequiredAnnotationBeanPostProcessor`.

* Remove the `RequiredAnnotationBeanPostProcessor` bean from your own copy of
  `applicationContext.xml`, because Spring 6 doesn't have that class.
* If your own classes use `@Required`, nothing checks it any more. Take the property in the
  constructor, or check it in the `afterPropertiesSet` method of `InitializingBean`.
* The uPortal beans that you may declare in your overlay still stop the portal at startup when a
  property is missing. These are the rendering pipeline's branch points, predicates and redirects,
  the TinCan providers, converters and interceptors, the server name and sticky profile mappers,
  the CAS login URL encoder, the server name customizer and the exporters. The error gives the bean
  and says `The property 'id' is required`. A bean from an `@Bean` method is now checked too.
* If your own class extends one of these and has an `afterPropertiesSet` method, that method must
  call `super.afterPropertiesSet()`, and it can't declare `throws Exception`.
* `PortalRootPersonAttributeDao` takes its delegate in the constructor.
  `setDelegatePersonAttributeDao` is gone.

## The background task scheduler uses Spring's own pool

`DelegatingThreadPoolTaskScheduler`, a public class in `org.apereo.portal.utils.threading`, is
removed, along with `ThreadNamingRunnable` in the same package, which only that scheduler used. The
`uPortalTaskScheduler` and `uPortalEventFlushScheduler` beans in `schedulerContext.xml`
are now `org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler`.

A scheduled task now runs on the scheduler's own pool. It is no longer handed to
`uPortalTaskExecutor`, which now serves `@Async` methods alone. Set
`org.apereo.portal.task.sched.threadPool.poolSize` to at least the number of scheduled tasks,
including any your deployment adds, or a slow task blocks the others. The default is now 12. A site
that set this to a smaller number in its own properties keeps that number after the upgrade, so
remove your setting or raise it to at least the number of scheduled tasks. The pool sizes of
`uPortalTaskExecutor` stay as they were and are larger than `@Async` alone needs.

The start delay is set on each task now, not once on the scheduler. The built-in tasks keep a 120
second delay, set with `initial-delay` on each one. Before, the delay was 120 seconds plus one
period. A built-in task now starts one period earlier than it did. If your overlay adds a
`task:scheduled` task, set its `initial-delay`. The TinCan example in `tincanAPIContext.xml` shows
it.

A fixed-delay task counts its delay from when the task finishes, so a task does not start again while
its previous run is still going. Before, the scheduler handed the task to another pool and counted
the delay from that moment. The clustered tasks take a cluster lock, so this changes only how often
they try the lock, not whether they run.

The event queue flush still uses a separate scheduler, `uPortalEventFlushScheduler` in
`schedulerContext.xml`, and starts at once. A `ScheduledEventFlusher` bean there runs it on that
scheduler in place of the former `task:scheduled` entry. Its setting
`org.apereo.portal.events.handlers.db.PortalEventDaoQueuingEventHandler.flushInitialDelay` (default
`PT0S`) is unchanged.

## The portal uses Jakarta EE

uPortal's own classes, and the libraries in its web application, use the `jakarta` packages in place
of `javax`. The portal needs Tomcat 11 and Java 21, and doesn't start on Tomcat 9. The Portlet API stays in
`javax.portlet`.

Your own portlets don't have to change. uPortal-start converts their WARs, as
[Portlet WARs are transformed from javax to jakarta](#portlet-wars-are-transformed-from-javax-to-jakarta)
describes. It doesn't convert the uPortal overlay, so code that runs inside the portal's web
application has to move.

### Change your overlay's code

| Before | Now |
| --- | --- |
| `javax.servlet`, `javax.el` | `jakarta.servlet`, `jakarta.el` |
| `javax.persistence`, `javax.transaction` (without `javax.transaction.xa`) | `jakarta.persistence`, `jakarta.transaction` |
| `javax.xml.bind` | `jakarta.xml.bind` |
| `javax.mail`, `javax.activation` | `jakarta.mail`, `jakarta.activation` |
| `@Resource`, `@PostConstruct` and `@PreDestroy` from `javax.annotation` | the same names in `jakarta.annotation` |
| `org.jasig.cas.client` | `org.apereo.cas.client` |
| `org.jvnet.jaxb2_commons` | `org.jvnet.jaxb` |
| `org.thymeleaf.spring5` | `org.thymeleaf.spring6` |

These names stay: `javax.portlet`, `javax.ccpp`, `javax.sql`, `javax.naming`, `javax.cache` and the
other packages of the JDK. Look for the old names in Java, in JSPs and tag files, in
Spring XML and `persistence.xml`, and in properties that hold a class name. The script
`uPortal-tools/jakarta-rename/rename.sh` in the uPortal repository makes these changes in any Git
checkout, such as your overlay's. Commit first, run it with the path of the checkout, and read the diff.

Some old names fail without a message. Spring ignores `@PostConstruct` and `@Resource` from
`javax.annotation` when that API isn't on the class path, and Hibernate ignores a class with
the `javax.persistence` annotations.

uPortal-start's `tomcatDeploy` lists the classes, jars and JSPs of your uPortal overlay that still have
`javax.servlet`, `javax.el` or `javax.websocket` in them. `./gradlew :overlays:uPortal:javaxNames` does
the same without a deployment. Neither looks for the other old names in the table.

### Your own `web.xml`, `securityContext.xml` and `persistence.xml`

* Take over the new root elements of `web.xml`, `persistence.xml` and `orm.xml`, or run `rename.sh`.
* A `web.xml` of your own needs the filter `apiTrailingSlashFilter`. Its mapping comes after the one
  of `springSecurityFilterChain`. Without the filter, API addresses that end in a slash, such as
  `/api/groups/`, answer 404.
* A `persistence.xml` of your own loses the line with `META-INF/orm.xml`. uPortal no longer has that file.
* If you replace `securityContext.xml`, use the new class names of the CAS client.

### Libraries

* Hibernate goes from 4.3 to 7.4. The group of its artifacts is now `org.hibernate.orm`. See
  [Hibernate 7.4](#hibernate-74). A dependency of your overlay that asks for
  `org.hibernate:hibernate-core` puts another Hibernate in the web application, so exclude it.
* `org.eclipse.angus:angus-mail` replaces `javax.mail:mail`. With
  `org.apereo.portal.email.protocol=smtps`, 6.0 requires that the certificate of the mail server is
  for the name in `org.apereo.portal.email.host`. If the two differ, the mail for Forgot Password
  isn't sent. The user sees the same page as always, and the portal writes the error to its log. Set
  the host to a name in the certificate. The default protocol, `smtp`, isn't affected. See also
  [Encrypted mail](#encrypted-mail).
* The Jakarta Tags replace JSTL 1.1. JSPs keep their `http://java.sun.com/jsp/jstl/...` addresses.
* The Servlet, JSP and EL APIs come from Tomcat. Don't put them in the web application.

### Encrypted mail

Encrypt the connection to the mail server with one of these settings:

| Your mail server offers | Settings in `uPortal.properties` |
| --- | --- |
| STARTTLS, often on port 587 | `org.apereo.portal.email.starttls=true` and the port |
| TLS from the start, often on port 465 | `org.apereo.portal.email.protocol=smtps` and the port |

With `starttls=true` a mail isn't sent when the server doesn't offer STARTTLS. Both ways check the
certificate: the JVM has to trust it, and it has to be for the name in `org.apereo.portal.email.host`.
New are also `org.apereo.portal.email.username` and `org.apereo.portal.email.password`, for a server
that asks for them. The portal logs a warning at the start if it would send these without encryption
to another computer.

If your overlay has its own `userContext.xml`, the settings `starttls`, `username` and `password` work
only when its bean `passwordResetMailSender` is that of the new file.

### What else changes

* The request and response wrappers of uPortal and Pluto no longer have the methods that Servlet 6
  removed: `encodeUrl`, `encodeRedirectUrl`, `setStatus` with a message, `getRealPath` on the
  request and `isRequestedSessionIdFromUrl`. A portlet that calls one fails with
  `NoSuchMethodError`. Use `encodeURL`, `encodeRedirectURL`, `setStatus(int)` or `sendError`,
  `getServletContext().getRealPath` and `isRequestedSessionIdFromURL`.
* **CC/PP is gone.** The API (`javax.ccpp`) has no Jakarta release. If you added a CC/PP library, remove
  it. The request attribute `PortletRequest.CCPP_PROFILE` is always null, as it was without a library.
  `CCPPProfileService` is gone from Pluto's container API, and `cCPPProfileService` from the
  portal's beans.
* An address with a doubled slash or a `;` in its path answers 400, and not 500.
* Spring 6 reads the error codes of the database only if `sql-error-codes.xml` is at the root of the
  class path. uPortal has such a file, without entries, in one of its jars. If you have your own in
  `WEB-INF/classes`, it is used in its place, as before.
* The message of a nested Spring exception no longer has the message of its cause. Code of yours that
  logs `getMessage()` alone should log the exception itself.

## The portal needs Java 21

uPortal 6.0 is compiled for Java 21. On an older Java, Tomcat can't start the portal and logs
`UnsupportedClassVersionError`.

* Point `JAVA_HOME` at a JDK 21 for Tomcat, HSQLDB and the data import and export tools.
  uPortal-start stops with a message when `JAVA_HOME` is older. Its portal image has a JRE 25, and its
  CLI and demo images have a JDK 21.
* If `JRE_HOME` is set, Tomcat uses it and ignores `JAVA_HOME`. Unset it, or point it at the same
  JDK 21. uPortal-start's `tomcatStart` checks the Java that Tomcat's own script picks.
* Your own overlay code is now compiled for Java 21 as well. A project that compiles against
  uPortal's jars, such as a Soffit application that uses `uPortal-soffit-renderer`, needs Java 21.
* Tomcat's `catalina.sh` and `catalina.bat` open the JDK packages that some portlets need. Another
  way to start the JVM, such as a Windows service or your own script, has to pass
  `--add-opens=java.base/java.lang=ALL-UNNAMED`. uPortal-start's `setenv.sh` passes it for
  `daemon.sh`.
* A server error that prints the message of a `NullPointerException` now names the null field,
  where Java 11 gave an empty message.

If you have portlets or other Java code of your own, check these changes between Java 11 and 21:

* The default charset is UTF-8 on every platform (since Java 18). Java 11 took it from the operating
  system, such as windows-1252 on Windows or US-ASCII in the `C` locale. Code that reads or writes
  text without naming a charset, such as `new FileReader(file)` or `text.getBytes()`, can misread
  files that were written in the old charset. Pass the charset in the code.
  `-Dfile.encoding=COMPAT` brings the old default back for the whole JVM.
* Times in the US English style have a narrow no-break space (U+202F) before AM and PM (since Java
  20), where Java 11 had an ordinary space. This affects `DateFormat.getTimeInstance` and
  `DateTimeFormatter.ofLocalizedTime`, and JSPs that use `timeStyle`. A comparison with `3:00 PM`
  fails, and so does parsing it with those formats. A pattern of your own, such as `h:mm a`, still
  writes and reads an ordinary space. uPortal itself doesn't use the
  localized formats.

### TLS with Java 21 and 25

On Java 25.0.5 or later, a connection with TLS 1.3 negotiates the key exchange X25519MLKEM768 if the other side
has it. Java 21.0.13 negotiates X25519. TLS 1.2 and 1.3 are on in both, and TLS 1.0 and 1.1 are off. [Encrypted connections (TLS)](sysadmin/tls.md) has the details, and the settings for Tomcat,
CAS, LDAP and the databases. If you set `jdk.tls.namedGroups` for 5.17, remove it, or it turns the new key exchange
off.

## uPortal-start runs Tomcat 11

uPortal-start installs Tomcat 11 for uPortal 6 instead of 8.5. For your site:

* Copy `gradle.properties.example` to `gradle.properties` again and put your own values back. A copy
  with a `tomcatVersion` older than 11 stops the build with a message. Tomcat 10.1 is too old, because
  it has Servlet 6.0 and uPortal 6 needs 6.1.
* Then run `./gradlew tomcatInstall tomcatDeploy`. `tomcatInstall` replaces the Tomcat directory, with
  its logs and webapps, and the `portal` directory (`portal.home`). `tomcatDeploy`, `tomcatConfig` and `deployPortletApp` stop while the installed
  Tomcat still has `javax.servlet`, or is a Tomcat 10.1.
* `tomcatDeploy` fails when Tomcat's scan skips a jar that has a tag library, a web fragment or an
  annotated servlet. This includes the jars that Tomcat's own list always skipped. Add the jar to
  `jarsToScan` in `etc/tomcat/conf/catalina.properties` and run `./gradlew tomcatConfig`.
* When Tomcat gets SIGTERM, it closes its port and gives running requests up to 20 s to finish. So allow
  at least 30 s before the process is killed, with `docker stop -t 30`, `terminationGracePeriodSeconds`
  or `stopTimeout`. If you have your own `server.xml`, take `gracefulStopAwaitMillis` and
  `bindOnInit="false"` over. uPortal-start's `docs/faster-setup.md` has the details.
* `setenv` no longer sets `-Xmx512m`. Without `-Xmx` in `CATALINA_OPTS`, the JVM takes up to a quarter of
  the machine's memory for the heap. Set `-Xmx` yourself if other programs run on the machine.
* The portal image runs as user 1000 and no longer as root, so files that you mount into it must be
  readable for that user. Its heap gets half of the container's memory. uPortal-start's
  `docs/docker-images.md` has the details.
* If you have your own `conf/server.xml` or a `META-INF/context.xml`, take out `disableURLRewriting`,
  which Tomcat 11 doesn't know. To keep session ids out of URLs, set
  `<tracking-mode>COOKIE</tracking-mode>` in the web application's `web.xml`.
* A JSP or servlet that doesn't set a charset now answers in UTF-8. Before, it was ISO-8859-1.
  Tomcat's own `conf/web.xml` sets this for requests and responses. If you replace that file, keep
  `request-character-encoding` and `response-character-encoding`.
* JSON error responses from the `/api` controllers (401, 403 and 404) say
  `Content-Type: application/json;charset=UTF-8`, where Tomcat 8.5 sent `charset=ISO-8859-1`.

### What Tomcat 11 does differently

If you have your own `server.xml`, `web.xml` or code in the portal, look for these:

* **An HTTPS connector needs `<SSLHostConfig>`.** Tomcat 8.5 also took the certificate from attributes of
  the `<Connector>`, such as `keystoreFile` and `keystorePass`. Tomcat 11 only warns about them, and the port
  doesn't open. The other ports work, so check HTTPS after the update. Move them into the connector:

  ```xml
  <SSLHostConfig>
    <Certificate certificateKeystoreFile="conf/portal.p12" certificateKeystorePassword="…" />
  </SSLHostConfig>
  ```

  The protocols `Http11AprProtocol` and `AjpAprProtocol` are gone. Use `HTTP/1.1` and `AJP/1.3`.
* **`JDBCRealm` is gone**, and Tomcat doesn't start with it. Use `DataSourceRealm`.
* **Bad parameters are refused.** A request with a parameter that can't be decoded as UTF-8 gets 400.
  Tomcat 8.5 dropped the parameter and went on. The user sees a white page that says "HTTP Status 400"
  and "Bad Request", without the look of the portal and without a stack trace. The portal's log has no
  error. Tomcat has no setting to bring the old way back, so correct the links on your other pages:
  `?q=caf%E9` is the old Latin-1 code of "café", and has to be `?q=caf%C3%A9`. This includes `/Login`, when
  CAS sends the user back with a bad extra parameter. The user then opens the portal again without it.
* **A form with too many fields is refused** with the same page, where Tomcat 8.5 cut it off. A form of
  more than 2 MB, such as a long page in an editor, gets 413, where Tomcat 8.5 dropped all its fields.
  `maxPostSize` on the connector sets this limit. An upload over the limit in `web.xml` gets 413, too.
* **Add `requestParametersFilter`** if your overlay replaces uPortal's `web.xml`. Its place is after
  `CharacterEncodingFilter` and before `CAS Authentication Filter`. Without it, a bad parameter writes a
  stack trace to the log, and `layout.json` answers 500.
* **Set `maxParameterCount`** on your connector, because the default is now 1000 and not 10000.
  uPortal-start's `server.xml` sets 10000. The largest form is that of a portlet in Portlet
  Administration, with up to four fields for each group or person that may use the portlet and about 20
  more. The permission editor sends one for each. So 10000 is enough for about 2400 groups on one
  portlet, and 1000 for about 240. If you have more, raise the number.
* **Remove `FailedRequestFilter`** from your `web.xml` files. Tomcat 11 doesn't have it, and a web
  application that names it doesn't start. The same happens with Tomcat's `HttpHeaderSecurityFilter` if it
  has the parameter `xssProtectionEnabled`. Take the parameter out.
* **Quotes are part of a cookie's value.** `name="a"` has the value `"a"`, with its quotes. The portal's
  own cookies have none, and that includes those that a browser still has from uPortal 5: it keeps
  `org.apereo.portal.PORTLET_COOKIE`, and an old session cookie counts as no session. If a proxy or another
  application on the same host sends your code a cookie in quotes, take the quotes off yourself. A
  cookie that is deleted gets a date in the past, without `Max-Age=0`.
* **An error page is asked for with GET**, also after a failed POST. If you have a servlet as an
  `<error-page>`, `doGet` has to answer.
* **`setHeader` with `null`** removes the header.
* **`RemoteIpValve` and `RemoteIpFilter`** take the addresses of your proxies as networks, such as
  `10.0.0.0/8`. Regular expressions still work, but Tomcat 12 drops them.
* **There is no SecurityManager.** `catalina.policy` and `catalina.sh start -security` are gone.
* **`sendRedirect`** has new forms with a status. Use only `sendRedirect(String)` in code that runs in
  the portal: the filters of Spring Session and Spring Security don't know the others, so the session
  may not be saved and security headers may be missing.

Tomcat's [migration guide](https://tomcat.apache.org/migration-11.0.html) has the full list.

Stop all servers of uPortal 5 before you update them, also with sessions in Redis.

### Which Tomcat for which uPortal

`uPortalVersion` decides which Tomcat you get. For uPortal 6 and later, uPortal-start installs
Tomcat 11 and transforms the portlet WARs. For uPortal 5, it installs Tomcat 9 and leaves the WARs as
they are, also for your own build with a version such as `5.17.10-uni1`.

If you keep your own `gradle.properties`, copy three lines from `gradle.properties.example`:

* `org.gradle.jvmargs` gives the build 1 GB of memory. Without it, the build can stop with
  `Java heap space`.
* `tomcatSha512.<version>` holds the checksum of the Tomcat download. `tomcatInstall` stops if the
  download doesn't match, and only warns if the line is missing. If you choose another Tomcat, add a
  line with its version and the SHA-512 that Apache publishes.
* `gradleDockerPluginVersion` has to be the new one. With 3.2.4, the build stops with
  `Could not get unknown property 'images'`.

A site that fills Tomcat's `shared/lib` itself (in its own container image, say) needs these jars in it:

* `uPortal-pluto-portlet-api`, `uPortal-pluto-container-api`, `uPortal-pluto-container-driver-api` and
  `uPortal-pluto-taglib`, with uPortal's version
* `javax.annotation:javax.annotation-api` 1.3.2

Take out Apache's `portlet-api_2.1.0_spec` and `pluto-*` jars, which use `javax.servlet`, and `ccpp`.

## Pluto's shared jars come from uPortal

uPortal now builds Apache Pluto 2.1.0-M3 from its own copy of the sources (`uPortal-pluto`) and
changes it there. uPortal-start's `tomcatConfig` (which `tomcatInstall` runs) puts uPortal's build of
three Pluto jars in Tomcat's `shared/lib`: `uPortal-pluto-container-api`,
`uPortal-pluto-container-driver-api` and `uPortal-pluto-taglib`, with uPortal's version. They
replace Apache's `pluto-container-api`, `pluto-container-driver-api` and `pluto-taglib` 2.1.0-M3.
The portlet API comes from uPortal too (`uPortal-pluto-portlet-api`), because Apache's jar uses
`javax.servlet`.

One change is in the driver API's `PortletServlet`. Each portlet registers with the
portal from a timer once the portal has started. A request for a portlet that hasn't registered
yet has the portlet registered at once and waits up to 10 seconds for that, after which Tomcat
refuses the portlet for one second only.

A site that fills `shared/lib` itself, such as in its own container image, replaces the three
Apache jars with uPortal's (`org.jasig.portal:uPortal-pluto-*` in Maven Central, the same version
as uPortal) to get this. Keep only one of each pair, because Apache's and uPortal's jars hold the
same classes. `tomcatConfig` removes the Pluto jars an earlier run put in `shared/lib` before it
copies the new ones. uPortal-start still uses Apache's jars for uPortal 5, which doesn't
publish uPortal's. uPortal 6 needs uPortal's jars, so don't set `-PsharedPluto=apache` with it.

## Portlet WARs are transformed from javax to jakarta

uPortal 6 runs on Tomcat 11, where the Servlet, JSP, EL and WebSocket APIs are in
`jakarta` packages. Portlets keep compiling against `javax.portlet` and `javax.servlet`: a portlet
built for uPortal 5 is built the same way for uPortal 6. uPortal-start transforms each portlet WAR
to the `jakarta` names when it builds it (ADR 0011), and the portal provides a `javax.portlet` API
in Tomcat's `shared/lib` that is compiled against `jakarta.servlet`.

`tomcatDeploy` transforms the WARs of all overlays but uPortal's own and deploys the result. A portlet of
yours in `overlays/` is one of them, and you don't have to do anything for it.
`./gradlew deployPortletApp -Dwarpath=/path/to/MyPortlet.war` transforms the WAR too. For a portlet WAR
that you deploy in another way, run the same step and deploy its output in place of the original:

```sh
./gradlew jakartaTransformWar -PjakartaWar=/path/to/MyPortlet.war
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
  `PreDestroy`). Tomcat 11 gives only `jakarta.annotation`. uPortal-start's
  `tomcatConfig` puts `javax.annotation-api` 1.3.2 in Tomcat's `shared/lib` for
  that reason. A site that fills `shared/lib` itself adds that jar there or to its WAR. Without
  it, Spring ignores `@Resource` and
  `@PostConstruct` without an error. The report says when a WAR uses them without the API.
* It drops the signature of each jar it changes.
* It doesn't see class names that your code builds from strings at run time, such as
  `"javax." + "servlet"`. Search your source for them.

Your WAR must not package the Servlet, JSP, EL or Portlet API jars. The report lists any it finds, and
the build warns about each of them but the Portlet API.
The transform doesn't bring back what newer Servlet and JSP versions removed. A portlet that uses such a
method or class, such as `HttpSession.getValue`, fails at run time. The most common one is in JSTL 1.1:
its `<c:set>` needs `javax.servlet.jsp.el`. Package Apache's Standard Taglib 1.2.5 instead. uPortal-start's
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
  `org.apereo.portal.utils.cache.ConfigurablePageCachingFilter.PAGE_CACHE`, is gone.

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
Respondr skins (`media/skins/respondr/*.css`, such as the 613 KB `defaultSkin.css`). Tomcat sends the copy to a
client that accepts gzip, and the plain file to one that doesn't.

* Tomcat sends `<file>.gz` whenever it exists. It doesn't compare it with `<file>`, and it takes
  the `ETag` and `Last-Modified` from `<file>`. So when you replace or edit a script or stylesheet
  in the deployed portal, or your build puts a file over one of uPortal's, write its `.gz` again (`gzip -kf <file>`) or delete it. Otherwise browsers
  that accept gzip get the old content.
* uPortal-start's build rewrites the `.gz` of each skin file it copies, and deletes a
  `.gz` whose file is gone. A skin from another place has none. Over 48 KB it is sent uncompressed, unless you write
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

An error for one of these addresses doesn't get the long lifetime. The 404 for a missing
aggregated file says `no-store`, so a proxy or CDN can't keep it.

## Fixes made after uPortal 5.17.9

* The portal's analytics script (`scripts/portal-analytics.js`) no longer has a click handler of its
  own for drop-down menus. Bootstrap opens those of portlets, and uPortal's theme its own (uPortal f301239691).

## Definitions of portlets that web components replaced

Web components replaced eight of the portal's own portlets, and those portlets are gone:

| Framework portlet in 5.17 | Web component |
| --- | --- |
| `Favorites` | `up-favorites` |
| `PopularPortlets` | `up-popular-portlets` |
| `SelfEditAccount` | `up-self-edit-account` |
| `ResetMyLayout` | `up-reset-my-layout` |
| `backgroundPreference` | `up-background-preference` |
| `UserLocale` | `up-user-locale` |
| `SessionTimeout` | `up-session-timeout` |
| `Search` | `up-search`, or `up-search-launcher` when the `searchLaunchFname` preference is set |

A channel whose definition still belongs to one of these portlets disappears from the page, and its
link (`/p/<fname>`) opens the user's first page. The page doesn't show an error. The portal's log says "No
portlet descriptor could be found for the portlet definition". Definitions are converted in these
ways, whatever their fname:

* **The copy tool** (`./gradlew dbMigrate`) converts them while it copies a 5.17 database into a
  6.0 one.
* **`./gradlew dataConvertPortlets`** in uPortal-start converts them in the database that 6.0
  already uses. Run it once if the database wasn't copied. Deploy 6.0 first, and stop Tomcat on
  every node. It changes the definitions and their parameters, and leaves permissions, categories
  and layouts alone. Running it again does nothing.
* **An import** (`./gradlew dataImport`) converts each definition file it reads, such as the files
  in your own `data` directory. Import uPortal-start's
  `data/base/portlet-type/Web_Component.portlet-type.xml` first. Without that type the import of
  such a definition fails, and its message says so.

The first two add the Web Component portlet type if the database lacks it.

The conversion changes the type to `Web Component` and the descriptor to the framework portlet
`WebComponent`, and adds the component's `webComponent.*` parameters. The ID, fname, title,
permissions, groups, categories, lifecycle, preferences and other parameters stay. So do layouts,
favorites and the choices users saved.

The parameters `editable`, `hasHelp`, `hasAbout` and `configurable` are removed when they are `true`,
because a web component has no portlet modes. Some other settings have no effect any more, such as
a logout page on another site for Session Timeout. The copy tool lists each such setting as a
warning, also with `--dry-run`. The other two log it. Look for "can't honor this setting", with the
portlet's fname. The sections below say what each component reads.

The conversion can't see changes your site made to the old portlets themselves. Overlays of their
JSPs, flows or Spring contexts have no effect and can be deleted. Preference defaults that your
site set for them in `WEB-INF/portlet.xml` are lost, because those entries are gone. Set such a
value as a preference of the portlet definition, before or after the conversion. The conversion also leaves out a
definition with `<webAppName>/uPortal</webAppName>` in place of `<isFramework>true</isFramework>`.
Change it to the framework form first.

Web components aren't counted as portlet executions. After the upgrade the report of portlet executions
gets nothing new for them, and the total falls. In uPortal-start's data these are the fnames `favorites`,
`popular-portlets`, `passwordmgr`, `reset-my-layout`, `background-preference`, `user-locales-selector`,
`session-timeout`, `search` and `search-launcher`. The portal counts sign-ins and page views as before.
If your portal uses Google Analytics, it no longer gets the page view `/portlet/<fname>` for these
portlets. If it sends xAPI statements about portlets, they leave them out too.

## Favorites is a web component

The Favorites channel (`favorites`) was the Favorites portlet. It is now a **Web Component**
channel that renders `<up-favorites>`, with its data from the new REST API
`/api/v6-0/favorites`. Users see the same list; reordering and removing happen in place instead
of in the portlet's EDIT mode. Guests see the favorites of the guest layout, or "You have no
favorites", as before. They can't change them. The API refuses a guest's change with 401.

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The Favorites portlet is gone, with `jsp/Favorites/*.jsp`, `Favorites-portlet.xml` and the messages
`favorites.edit`, `favorites.have.none.to.edit` and `favorites.invitation.to.marketplace`. The
`.favorites` rules for its markup are gone from the Respondr skin.

Unsafe requests to the new `/api/v6-0/` REST APIs need Spring Security's CSRF token (or an OIDC
bearer token), like every unsafe request under `/api` (see
[Unsafe requests to `/api` need the CSRF token](#unsafe-requests-to-api-need-the-csrf-token)).

## Popular Portlets is a web component

The Popular Portlets channel (`popular-portlets`, titled "Most Popular Apps") was the
PopularPortlets portlet, a DataTables table. It is now a **Web Component** channel that renders
`<up-popular-portlets>`, with its data from the new REST API `/api/v6-0/popular-portlets`. Users
see the same table: the choice of previous days, a link and count for each portlet, sorting,
the Title and # Times filters, and paging. The differences:

* A filter keeps the rows it names, also when the table is sorted.
* A portlet without a description has no tooltip. The portlet showed
  `[no description available]`.
* Choosing other days keeps the sort, the filters and the rows per page, and shows the first
  page.

The texts the portlet's script had in English are new `popular.portlets.*` keys in
`Messages.properties`. Translations that lack them show the English text.

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The PopularPortlets portlet is gone, with `jsp/PopularPortlets/listPortlets.jsp` and
`PopularPortlets-portlet.xml`.

## Password Management is a web component

The Password Management channel (`passwordmgr`) was the `SelfEditAccount` portlet, the
`self-edit-account` Web Flow. It is now a **Web Component** channel that renders
`<up-self-edit-account>`, with its data from the new REST API `/api/v6-0/account`. Users see the
same account details. Users allowed to edit their own local account (`UP_USERS` `EDIT_USER` on
`SELF`, and `EDIT_USER_ATTRIBUTE` on each attribute) get the same Edit button, form, labels and
"Account Updated" message. Saved details still show from the next login. In 6.0:

* A new password needs the current password. Without the right one, the API answers 400.
* A confirmation that differs from the new password is refused with "Passwords must match" (400).
* The form's "Add Preference" link is gone.
* The form shows the user name, read-only, above the password fields. The user name has the
  `autocomplete` hint `username`, the current password `current-password` and the new one and
  its confirmation `new-password`. These four inputs are in a form in the page's own DOM, not
  the component's shadow root, so browser password managers can fill them and offer to save the
  new password.
* The form offers one text field per attribute. A custom `accountEditAttributes` list in
  `userContext.xml` that uses choice or multi-value inputs is shown as text fields that edit the
  first value only.

The API acts on the signed-in user only and never takes a user name from the request. Guests get
401, and a change needs the CSRF token of the user's own session (or a bearer token). No answer
contains a password.

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The `SelfEditAccount` portlet is gone, with its `self-edit-account` flow and JSPs and
`SelfEditAccount-portlet.xml`. `UserAccountHelper` stays, because the API, User
Administration, the forgot-password and reset-password flows and the tenant manager use it.

## Reset My Layout is a web component

The Reset My Layout channel (`reset-my-layout`) was the ResetMyLayout portlet, a Spring Web Flow.
It is now a **Web Component** channel that renders `<up-reset-my-layout>`. The element reads the
signed-in user's name from `GET /api/v6-0/layout/reset` and resets that user's layout with
`POST /api/v6-0/layout/reset`. The request contains no user name or ID. The API resets only the layout of
the session's user, and guests get 401. It resets all profiles of the user, because they share one
layout. Users see the same steps and text. The first step explains the reset and offers Reset Now.
The confirmation shows the user's name, with Reset Layout and Cancel. After the reset, the channel
says Success and offers Continue. Every session of the user shows the default layout at its next
page load, the page that reset included. The note under the description now says that the default
layout shows the next time a page loads.

Some things look different:

* The confirmation has one "Reset User Layout" heading. The portlet's second heading, a link with
  the user's name that cancelled, is gone.
* Failures show a message in the channel: the user's name could not be loaded (with Try again),
  the reset failed, or the session has expired.

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The ResetMyLayout portlet is gone, with its `reset-my-layout` flow and `ResetMyLayout-portlet.xml`.

Administrators still reset other users' layouts in User Administration. The user's sessions then
also show the default layout at their next page load.

## Background Preference is a web component

The Background Preference channel (`background-preference`) was the backgroundPreference portlet.
It is now a **Web Component** channel that renders `<up-background-preference>`. The element
reads the offered images and the user's choice from
`GET /api/v6-0/background-preference/{fname}` and saves a choice with a `PUT` to the same path.
The API saves only one of the offered images (or none), and answers anything else with 400. As in
5.17, a definition's own default shows even if it isn't one of the offered images, and so does an
earlier choice that is no longer offered. Guests who may use the channel see its background too, and
their choice lasts the session. Other guests get 401.

Users see the same control: "Change Background Image" opens a list of None and the images with
their thumbnails, and the chosen image shows behind the page at once and on every page after.
Some things are different:

* The background is set through one stylesheet that the element adopts into the page
  (`document.adoptedStyleSheets`), not through `<style>` elements, so a Content-Security-Policy
  that forbids inline styles doesn't block it.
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

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The backgroundPreference portlet is gone, with `ViewBackgroundPreferenceController`,
`jsp/BackgroundPreference/viewBackgroundPreference.jsp` and `BackgroundPreference-portlet.xml`. The
REST API answers 404 for a definition that still names it.

## The user locale selector is a web component

The User Locales Selector channel (`user-locales-selector`) was the `UserLocale` portlet, a Web
Flow. It is now a **Web Component** channel that renders `<up-user-locale>`, with its data from the
new REST API `/api/v6-0/locale`. Users see the same list of the portal's languages, and Update still
reloads the page in the chosen language. A signed-in user's choice is stored, and a guest's lasts
the session. The API accepts only the locales in
`org.apereo.portal.i18n.LocaleManager.portal_locales`, and answers 400 to any other code. What
changed:

* Each language is named in its own language, then in the user's current language when that reads
  differently: "Français (French)" for an English user, "English (anglais)" for a French one. A
  user who can't read the current language can still find their own. The browser supplies each
  own name, so a language added to `portal_locales` doesn't need a new message.

* A user who hasn't chosen a language sees the one the page is in checked.
* The flag icons next to the languages are gone. A flag stands for a country, and several
  countries share a language.

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
The `UserLocale` portlet is gone, with its `locale-selector` flow and `UserLocale-portlet.xml`.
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

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
They get the parameter `webComponent.preferenceAttributes`, which passes three preferences on.

The `enabled`, `dialogDisplaySeconds` and `logoutURLFragment` preferences keep their meaning and
defaults (`true`, 60 and `/Logout`). As with the portlet's script, a portal that can't report the
session timeout (a server error, a network failure or an unreadable body) gets a 30-minute default
and the warning still shows. A guest's 401 turns it off. `logoutURLFragment` must be a path in the
portal: a value that starts with `//` or names another host falls back to `/Logout`. A portal that
pointed it at another site, such as a CAS or single sign-on logout page, should leave it at
`/Logout` and set `logout.redirect` in `security.properties` to that page instead. `/Logout` ends
the portal session and then sends the browser there.
`resetSessionURLFragment` is no longer read, because the keep-alive is the REST API. A portal that
pointed it at its own URL should check that `POST /api/v6-0/session/keep-alive` reaches uPortal.

The SessionTimeout portlet is gone, with `SessionTimeoutViewController`, `jsp/SessionTimeout/*.jsp`,
`SessionTimeout-portlet.xml` and `scripts/session-timeout.js`. That script now answers 404. Only the
portlet's page linked it.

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
pause, and opens the chosen portlet maximized. `/api/v5-0/portal/search` stays, and the portlet
search finds the same as before with [Lucene 10](#lucene-10).

Existing definitions are converted, see
[Definitions of portlets that web components replaced](#definitions-of-portlets-that-web-components-replaced).
A definition with the `searchLaunchFname` preference becomes the launcher, and any other the search
page.

What becomes of the Search portlet's preferences:

* `searchLaunchFname` becomes the launcher's `search-fname` attribute. A converted definition passes
  the preference on with `webComponent.preferenceAttributes`. A new one can set the attribute with
  `webComponent.attributes` (`search-fname=search`).
* `RESTSearch.type` becomes `<up-search>`'s `result-types` attribute the same way
  (`result-types=RESTSearch.type`).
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
the CSS custom property `--up-rem-scale`, which Respondr's `common.css` sets to 1.4 on `:root`
beside the 10px root. A skin built on `defaultSkin.css` inherits the rule. A skin with its
own root font size sets the variable itself, to the size one rem should have divided by the root
font size. Respondr's 1.4 is 14px / 10px, and `:root { --up-rem-scale: 1.6; }` gives Bootstrap's
16px on a 10px root. The variable
inherits, so it can also sit on any element that contains the components. Write a plain number:
a value with a unit, such as `1.4px`, makes every size in the components invalid. A skin that
leaves the root at the browser's 16px doesn't need to set it, because the components' default is
1.

## The Respondr skin is plain CSS

Respondr's SCSS is gone. The skin is now CSS that a browser reads as it is, on top of Bootstrap's
compiled CSS. Neither uPortal nor uPortal-start compiles a skin with Sass
for uPortal 6.

**A site with a SCSS skin** has to change it. `@import "common/scss/common"` doesn't work, because
the file is gone. In uPortal-start:

1. Move your old skin out of `overlays/uPortal/src/main/webapp/media/skins/respondr`, both the
   `.scss` file and the folder of the same name. The build stops when it finds a `.scss` file there
   without a `.css` file of the same name.
2. Run `./gradlew skinGenerate -DskinName=<skinName>`. The name can be the old one,
   but not `defaultSkin`, which the new skin loads. It has 3 to 20 letters and digits.
3. Move your colors, rules and images into the new files. Rules for uPortal's pages need the
   [new class names](#the-respondr-skin-is-on-bootstrap-6).
4. If your old skin has a `skin.xml` of its own, compare it with uPortal's `defaultSkin/skin.xml`.
   Remove the stylesheets `normalize` and `bootstrap-accessibility`. They win over Bootstrap 6, and
   change headings and buttons.

These points are different in the new skin:

* `<skinName>.css` and `<skinName>-rtl.css` load uPortal's `defaultSkin.css` or `defaultSkin-rtl.css`
  and then your file `<skinName>/css/skin.css`.
* A variable such as `$color1` is now the CSS variable `--up-color1`. Set it on `:root` in your
  `skin.css`. The names are in uPortal's `media/skins/respondr/common/css/variables.css`. The shades,
  such as `--up-color1-dark`, follow the color without a value of their own. With a color other than
  the default one they can differ a little from those of Sass.
* Variables that the skin never read, such as `$grayscale1`, `$color3-light` and `$search-button-*`,
  are gone. `$portal-global-background-gradient` and `$navbar-item-active-hover-text-color` have no
  CSS variable either, so write a rule. Bootstrap's own, such as `$primary`, are gone too. Its CSS
  variables start with `--bs-`. `$detached-header-backbround-color` is now spelled
  `--up-detached-header-background-color`.
* The address of an image in a rule is relative to your `skin.css`, such as
  `url("../images/mine.png")`. In SCSS it was relative to `media/skins/respondr`. Don't set an image
  with a CSS variable. The browser looks for it from uPortal's file, not from yours.
* Nesting with `&` works in CSS. `&-name` doesn't, so write that class out.
* Mixins, `@extend`, `@if` and functions such as `darken()` don't exist in CSS. Write the rules out,
  or use `color-mix()`.
* A variable doesn't work in the condition of `@media`. Write the number.

You can't keep the CSS that uPortal 5.17 compiled from your skin. The pages of uPortal 6 have other class
names, and with that file the menus are always open, the columns are below each other and only the active
page tab can be read.

**A site with a LESS skin** converts it with a task of uPortal-start. The build doesn't compile LESS for uPortal 6,
and `common/common.less` is gone. Since 5.17.3 it only had Bootstrap in it, and none of uPortal's own styles.

1. Put `<skinName>.less` and the folder `<skinName>` into
   `overlays/uPortal/src/main/webapp/media/skins/respondr` and run
   `./gradlew skinConvertLess -DskinName=<skinName>`. It writes the files that `skinGenerate` writes, and your
   LESS files stay as they are. A skin with the name `defaultSkin` needs another name first, because the new skin
   loads uPortal's `defaultSkin.css`.
2. Read the notes at the top of `<skinName>/css/skin.css`. They list the variables that have no effect any more.
   Below are the variables that you changed, as CSS variables, and your own rules with their nesting and mixins
   written out. Colors in your rules are fixed values. Write `var(--up-color1)` and so on where a rule should follow
   a color of the skin.
3. If the task stops because a mixin such as `.btn-skin` is undefined, your skin uses a rule of uPortal or Bootstrap
   as a mixin. Write its declarations out, and run the task again. Write those of `:extend(.btn)` out as well, which
   the task leaves out with a note.
4. Look at the pages. A rule for markup that uPortal 6 has no more does nothing, and rules that repaired something in
   uPortal 5 may not be needed.

The links of the old template had less contrast. If you didn't change `@color3`, your links get the darker blue of
uPortal 6.

More changes:

* A button with the class `portlet-form-button` keeps its color under the pointer. It became
  transparent before. With the keyboard focus it shows the outline of the browser.

## Respondr's menus and dialogs don't use Bootstrap's scripts

The Options menu of a portlet, the window with its settings and the other dialogs of the theme work with
the browser's own `<dialog>` and two small scripts of uPortal. A dialog now appears without the fade that Bootstrap gave it.
The page still loads Bootstrap's scripts, and portlets that use them don't change.

This matters for a site that changed the theme's XSL files, or has a script for these parts:

* `data-bs-toggle="dropdown"` is `data-up-menu` in the theme, and `data-bs-toggle="modal"` with
  `data-bs-target="#id"` is `data-up-dialog="id"`.
* `#config-lightbox`, `#direct-url-modal` and `#ratePortletModal...` are `<dialog>` elements. They have
  no events such as `show.bs.modal`. They send `up:open` and `close`.
* `bootstrap.Modal` and `bootstrap.Dropdown` don't work with them. Use `up.dialog.open(dialog)` and
  `up.dialog.close(dialog)`, or click the toggle of a menu.

## The Respondr skin is on Bootstrap 6

The skin of uPortal 6.0 has the CSS of Bootstrap 6.0.0-alpha.2, a prerelease. Later versions of
uPortal follow Bootstrap to its final release. The header, the page tabs and the frames of portlets
look as before. Buttons, form fields, tables, alerts and page numbers have the look of Bootstrap 6.
On a computer in dark mode the pages have light colors, as before.

**What looks different.** To get the look of 5.17 back, set the variable on `:root` in your `skin.css`:

| Difference | Look of 5.17 |
| --- | --- |
| Paragraphs in portlets have 14px below them instead of 10px | `--bs-paragraph-margin-bottom: 10px;` |
| Corners of buttons and form fields are rounder, 7px instead of 4px. This includes the Customize button | `--bs-radius-5: 4px;` |
| Bootstrap's list of fonts no longer starts with `system-ui`. Text on Linux can be in another font, such as Liberation Sans | `--bs-body-font-family: system-ui, sans-serif;` |

Lists also have 14px below them instead of 10px. They have no variable of their own, so write a rule such as
`@layer reboot { ul, ol, dl { margin-bottom: 10px; } }`. Tables and quotes have 14px below them too,
and `h5`, `h6` and `legend` are larger.

Large buttons, alerts and cards take their corners from `--bs-radius-7`. Web components and the admin pages don't
read these variables from `:root`. Set them on their elements, with a name without `bs-`, such as
`.up-admin-page, up-favorites { --radius-5: 4px; }`.

**Portlets.** Bootstrap 6 renamed most of its classes. The skin has a compatibility stylesheet, so
that portlets with the class names of Bootstrap 3 and 5 still work. It has these names:

| Part | Old names that still work | Name in Bootstrap 6 |
| --- | --- | --- |
| Grid | `col-xs-6`, `col-md-6`, `offset-md-3`, `col-md-offset-3` | `col-6`, `md:col-6`, `md:offset-3` |
| Buttons | `btn-primary`, `btn-outline-primary`, `btn-default`, `btn-block` | `btn-solid theme-primary`, `btn-outline theme-primary` |
| Alerts | `alert-danger`, `alert-dismissible` | `alert theme-danger` |
| Labels | `label label-danger`, `badge badge-danger`, `text-bg-danger` | `badge theme-danger` |
| Boxes | `panel`, `well`, `thumbnail` | `card` |
| Tables | `table-condensed`, `table-danger`, `<tr class="danger">` | `table-sm`, `theme-danger` |
| Forms | `form-select`, `form-check`, `form-inline`, `control-label`, `input-group-addon`, `checkbox` | `form-control`, `form-field`, `form-label`, `input-group-text`, `check` |
| Menus and dialogs | `dropdown-menu`, `dropdown-item`, `modal`, `modal-dialog` | `menu`, `menu-item`, `dialog` |
| Show and hide | `hidden`, `hide`, `hidden-xs`, `visible-xs`, `d-md-none` | `d-none`, `md:d-none` |
| Text | `pull-right`, `text-right`, `text-muted`, `text-danger`, `lead`, `sr-only` | `float-end`, `text-end`, `fg-3`, `fg-danger`, `visually-hidden` |

The page still loads the scripts of Bootstrap 5.3.9 for these portlets, so `data-bs-toggle` works in
them. uPortal has none of the scripts of Bootstrap 6.

Look at your own portlets for these points:

* **A class without an entry above.** It has no effect any more. Use the name of Bootstrap 6
  ([migration guide](https://getbootstrap.com/docs/6.0/guides/migration/)).
* **Spacing.** The numbers of `m-`, `p-` and `gap-` mean other lengths. On Respondr's pages `mb-3` was
  10px and is now 7px, `mb-4` 15px and now 10.5px, and `mb-5` 30px and now 14px. `mb-2` is still 5px.
* **Columns of a row have no padding.** A `.row` keeps its columns apart with a gap. A column with a
  background or a border of its own is narrower than before.
* **Layers.** Bootstrap 6 is in cascade layers. Each rule of a portlet or a site that is in no layer
  wins over Bootstrap, also a rule as short as `a { color: red; }`, which now changes the text of
  link buttons as well. Write a selector for fewer links, or put the rule into a layer:
  `@layer reboot { a { color: red; } }`.
* **Bootstrap's variables.** Many have other names:

  | Bootstrap 5 | Bootstrap 6 |
  | --- | --- |
  | `--bs-body-bg`, `--bs-body-color` | `--bs-bg-body`, `--bs-fg-body` |
  | `--bs-primary`, `--bs-danger` and so on | `--bs-primary-bg` for areas, `--bs-primary-fg` for text |
  | `--bs-danger-text-emphasis` | `--bs-danger-fg-emphasis` |
  | `--bs-danger-border-subtle` | `--bs-danger-border` |
  | `--bs-secondary-bg`, `--bs-tertiary-bg` | `--bs-bg-3`, `--bs-bg-1` |
  | `--bs-border-radius` | `--bs-radius-5` |

**Themes and site skins.** The list of page tabs has no class `menu` any more, because Bootstrap 6
hides an element with that name. Use `fl-tabs`. In the Customize panel the class is `gallery-menu`.
Rules of uPortal's skin that gave Bootstrap 5 the look of Bootstrap 3 are gone, such as those for the
height of `.form-control` and the gray of `.btn`.

**Your own rules and scripts for uPortal's pages.** uPortal's pages have only the new names, so a rule
or a script that finds a part of them by an old name has no effect any more:

| Part of the page | Before | Now |
| --- | --- | --- |
| The Options menu of a portlet | `.portlet-options-menu .dropdown-menu` | `.portlet-options-menu .menu` |
| The toggle of a menu | `.dropdown-toggle` | `[data-up-menu]` |
| A dialog, its title and its content | `.modal`, `.modal-title`, `.modal-body` | `.dialog`, `.dialog-title`, `.dialog-body` |
| The columns of a page | `.portal-page-column.col-md-6` | `.portal-page-column.md\:col-6` |
| A part that is hidden until a script shows it | `.hidden` | `.d-none` |
| The arrow beside a page tab | `.caret` | `.up-caret` |

If you have your own version of a JSP or an XSL file of the theme, compare it with the new one.

**Marketplace.** The screenshots of a portlet are in a row that scrolls sideways. They don't change by
themselves any more.

## The colors of the Dynamic Respondr Skin portlet

This is for you if someone turned on "Dynamic Skins" in the settings of the skin (Manage This Skin), or if
your overlay changes how the portlet stores its stylesheets.

These colors work with uPortal's skin again. The portlet no longer compiles a LESS file for them and instead
writes CSS variables such as `--up-color1` into the page. The skin makes all its shades from these.
If "Dynamic Skins" was on in 5.17, the page has the stored colors after the upgrade. Turn it off in the
settings if you don't want them.

* **Text on a color** is white or black, whichever is easier to read there. The footer's text color stays if it
  can be read. For a link color with too little contrast on white, the form shows a warning.
* **The form** shows the colors only while "Dynamic Skins" is selected.
* **A skin from `skinGenerate`** gets the colors in the same way, also in your own rules that use
  `var(--up-color1)`. The values of the portlet override those of the skin. Your own text colors for the header,
  tabs and buttons of the skin give way to white or black. The buttons `btn-skin` and `btn-skin-alt` have one color
  and no gradient, because a gradient can need both text colors.
* **A LESS skin** had the colors compiled into it while "Dynamic Skins" was on. After you
  [convert it](#the-respondr-skin-is-plain-css), uPortal's parts of the page get them. Your own rules have
  fixed colors until you write `var(--up-color1)` and so on in them. A variable of the skin that you had set from
  another one, such as `@navbar-item-active-background-color: @color2`, is a fixed color too.
* **Tenants with their own skin portlet:** if both portlets have the colors on, the tenant's count. If only the
  portal's has, the tenant's pages have the portal's colors.
* **A preference that isn't a color** in the form `#4065b0`, such as `red`, is ignored with a warning in the
  log. Other preferences with the prefix `PREF` were LESS variables, and have no effect on the skin now.
* **The stored stylesheets** (`skin-*.css` or a file in S3) aren't used any more, and you can delete them.
  Remove the `dynamic-skin.*` properties, the preference `dynamicSkinCssFileName` and your own version of
  `DynamicRespondrSkin-portlet.xml`. The classes in `org.apereo.portal.portlets.dynamicskin.storage` are gone.
* **The grid icon of `waffle-menu`** in the header is white. On a light header, add
  `button-color="var(--up-header-text-color, #fff)"` to the `<waffle-menu>` element in your portlet definition.
* **A Content-Security-Policy** that you have set has to allow inline styles (`style-src 'unsafe-inline'`), or
  the browser ignores the colors. uPortal doesn't send a policy by default.

## The skin needs a browser with style queries

The oldest browsers that show uPortal's pages well are Chrome and Edge 138, Firefox 151 and Safari
26. Bootstrap 6 asks for Chrome and Edge 138, Firefox 147 and Safari 26. The page tabs need style
queries, which Firefox has from version 151 on (May 2026). In an older browser the tabs have no style
and are hard to read. uPortal supports the latest version of each browser and the one before
([Supported Browsers](SUPPORTED_BROWSERS.md)).

## Web components need a browser with `light-dark()`

The web components follow the color scheme of the portal page, also on a computer in dark mode. They
use the CSS function `light-dark()` for that. The first versions with it are Chrome and Edge 123,
Firefox 120 and Safari 17.5, all from May 2024 or earlier. An older browser leaves out some colors of
the components, such as the background of an input. uPortal supports the latest version of each
browser and the one before ([Supported Browsers](SUPPORTED_BROWSERS.md)).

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
zone, and hours, minutes and seconds count elapsed time, as they did with Joda-Time. The default of
`purgeDelay` is `PT1H`. `P1H`, without the `T`, isn't valid.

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

The values stay the same, on every database and in every JVM time zone. [The schema of
6.0](#the-database-schema-of-60) changes the types of some of these columns:

* Timestamps (raw and analytics events, event sessions, aggregation status, academic terms,
  portal and portlet cookies) are `Instant` fields and hold UTC clock time to the millisecond, as
  Jadira stored them. Hibernate writes an `Instant` as UTC clock time because uPortal's
  `hibernate.properties` sets `hibernate.jdbc.time_zone=UTC`. Don't remove that setting. Without
  it, every `Instant` column holds the JVM's local clock time.
* `UP_DATE_DIMENSION.DD_DATE` holds the date and `UP_TIME_DIMENSION.TD_TIME` the JVM's local time
  of day, through `LocalDateColumnConverter` and `LocalTimeColumnConverter` in
  `org.apereo.portal.dao.usertype`. The time converter relies on the same setting. Hibernate
  binds a `DATE` without it, and the date converter is written for that.
* The quarter columns hold `--MM-dd` text, through `MonthDayColumnConverter`.

### Hibernate types

The `dateTime`, `dateTimeTZ`, `localDate`, `localTime` and `monthDay` types are no longer
defined, and `org.apereo.portal.dao.usertype.JvmZoneLocalTimeType` is gone. If an entity
in your overlay maps a Joda-Time field with one of them, change the field:

| Type | Field now |
| --- | --- |
| `dateTime` | `java.time.Instant` |
| `localDate` | `LocalDate`, with `@Convert(converter = LocalDateColumnConverter.class)` |
| `localTime` | `LocalTime`, with `@Convert(converter = LocalTimeColumnConverter.class)` |
| `monthDay` | `MonthDay`, with `@Convert(converter = MonthDayColumnConverter.class)` |
| `dateTimeTZ` | Two fields. Jadira's `PersistentDateTimeWithZone` mapped two columns, the UTC timestamp and the zone id. Map the first as an `Instant` and the second as a `String`, and build the `ZonedDateTime` from both |

The other named types and Jadira itself are gone too. See
[Jadira Usertype and uPortal's Hibernate type names are gone](#jadira-usertype-and-uportals-hibernate-type-names-are-gone).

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
  moved. No test covers an import of it into a running portal.

## Jadira Usertype and uPortal's Hibernate type names are gone

uPortal no longer contains Jadira Usertype, and `properties/db/global.hbm.xml` is gone. uPortal's
own entities use JPA attribute converters in place of the types that file named. Every column keeps
its type and its stored values. Change your overlay in these cases:

* **It has its own copy of `hibernate.cfg.xml`, `hibernate-aggr-events.cfg.xml` or
  `hibernate-raw-events.cfg.xml`.** Remove the mapping of
  `properties/db/global.hbm.xml` from it, because the portal can't start when that file is
  missing.
* **It has an entity that uses one of the names in `@Type(type = "...")`.** Change the field:

| Type | Field now |
| --- | --- |
| `fname` | `@Convert(converter = FunctionalNameColumnConverter.class)` |
| `nullSafeString` | `@Convert(converter = NullSafeStringColumnConverter.class)`. On a map, add it once with `attributeName = "value"`, and once more with `attributeName = "key"` if the stored keys start with `_` |
| `qname`, `json`, `stats_json`, `windowState` | No replacement, because uPortal didn't use them. Write a converter, or turn the class from uPortal 5.17 into an `AttributeConverter` |

* **Its Java code uses a class of `org.apereo.portal.dao.usertype`.** Both converters are in this
  package. The column mappers and the types are gone, except `FunctionalNameType`, which keeps its
  static methods. `NullSafeStringColumnMapper.NOT_NULL_PREFIX` is now
  `NullSafeStringColumnConverter.NOT_NULL_PREFIX`.
* **It catches the exception for an invalid fname.** A query or a save with an fname that has other
  characters than `A-Z`, `a-z`, `0-9`, `_` and `-` now fails with another exception. The message is
  the same. `getPortletDefinitionByFname` and `getPermissionOwner` return `null` instead.

  | Where it fails | uPortal 5.17 | uPortal 6.0 |
  | --- | --- | --- |
  | In a call to Hibernate, such as a query | `java.lang.IllegalArgumentException` | `jakarta.persistence.PersistenceException` |
  | Where Spring translates the exception, such as at the commit of a transaction | `org.springframework.dao.InvalidDataAccessApiUsageException` | `org.springframework.orm.jpa.JpaSystemException` |

## User attributes come from uPortal's own classes

The library Person Directory isn't part of uPortal any more. [Move your user attribute sources to
6.0](MOVE-ATTRIBUTE-SOURCES.md) says what to do for each kind of source:

* LDAP and database sources in your XML files work unchanged. For each old class, the log says which one to use now.
* Your own Java sources work with the interface `IPersonAttributeDao` or the base class
  `AbstractDefaultAttributePersonAttributeDao`. Code that asks for attributes uses `PersonAttributeSource`.
* The other sources are gone, such as REST, scripts, Grouper attributes, cascading and Microsoft Graph.
* A search for people in an LDAP directory reads at most 1000 of them. If more match, the Directory portlet and
  the user lookup of the administrators say so when they show somebody. [Large
  directories](MOVE-ATTRIBUTE-SOURCES.md#large-directories) also says how many people are checked for a page.
* An attribute without a value, such as a column that is `NULL`, isn't in the answers of `/api/people.json`,
  `/api/people/{username}.json` and `/api/v5-0/people` any more. Before, such a column was `[null]`.
* `CachingPersonAttributeDaoImpl` is gone, and so are spring-modules-cache, HttpClient 4, ldaptive, Retrofit, Moshi
  and OkHttp. If your overlay's code needs one of these libraries, add it to your overlay.
* The beans `currentUserProvider` and `userAttributeCacheKeyGenerator` are no extension points any more. The cache
  still has the name `org.apereo.services.persondir.USER_INFO.merged`.

**The attribute `impersonating` is read for each session.** It says whether an administrator is
signed in as the user, and isn't part of the cached attributes. The bean
`impersonationStatusPersonAttributeDao` moved from `innerMergedPersonAttributeDaoList` to
`requestAttributeMergingDao`. If your overlay defines one of these two beans, you have to change it
in the same way before you start 6.0: take the source out of the first, and add it as the last source of the second. PAGS groups that
test the attribute still keep their answer for each user until the next sign-in or until it expires.

## The request attribute classes moved into uPortal

uPortal's request attribute filter and the beans behind it now use classes of uPortal. The bean ids and what the beans do are unchanged.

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
* `setDescriptors` no longer has `@Required`. A Spring XML bean of the new class
  without a `descriptors` property starts, and fails when it is first asked for a person.
  uPortal's Java configuration always sets it.
* The filter reads request attributes as UTF-8, which Shibboleth sends, such as the name "Zoë" from
  `mod_shib` over AJP. You can remove code of your own that converts "ZoÃ«" to "Zoë". An
  attribute whose text is already right almost always stays as it is. The exception is ISO-8859-1
  text that is valid UTF-8 too: a value that really is "Ã«" becomes "ë".
* The filter's log lines show a CR or LF in a request header, cookie or parameter value as `_`.
  The attributes it stores keep the value as sent.

## Ehcache 2 is gone

uPortal's caches and Hibernate's second-level cache no longer use Ehcache 2. They are held in
memory by Caffeine, and the servers of a cluster send each other their removals [through the
database](#the-cache-removals-go-through-the-database) with uPortal's own code. JGroups is an option.
`ehcache.xml` and `ehcache-no-jgroups.xml` are gone. The caches keep the sizes and lifetimes of
`ehcache.xml`. Compare these with uPortal 5.17:

* The caches of the portlet definitions and their lifecycle are larger: 5,000 portlets fit, up from
  1,000. The caches take less than 1 MB of heap for 400 portlets, and less than 23 MB when full. If
  you set a `size` for one of them, compare it with the new one.
* `default-update-timestamps-region` and `AggrEvents.default-update-timestamps-region` copy every
  value to the other servers, so that each server knows when a cached query result is older than a
  change that another server made to the table. A server that receives such a message uses its own
  clock for the time of the change, so a difference between the clocks doesn't matter here. Keep
  them in step anyway, for the logs and the stored dates. If a server stops after a commit and
  before it sends the message, the others can use an old result until the table changes again or the
  result expires. When a later message shows that one was lost, or a split of the cluster heals, a
  server empties its query caches with the rest.
* The query regions, whose names end with `.Query`, no longer send removals to the other servers.
  With the copied times each server finds out by itself that a result is old.
* `org.jasig.cas.client.proxy.EhcacheBackedProxyGrantingTicketStorageImpl.cache` is gone with the
  class that used it.

A portal that never changed its cache configuration doesn't have to do anything.

### Change a cache

`cache-regions.properties` in `uPortal-webapp` lists every cache with its settings. Don't copy or
change that file. Change a cache in `uPortal.properties` (or in an overlay's `portal.properties`)
with a property whose name ends with the cache's name:

```properties
org.apereo.portal.cache.region.org.apereo.portal.groups.IEntityGroup=size=5000, ttl=3600
```

A setting that you give replaces the one in the list, and the others stay. A name that isn't in
the list adds a cache, which needs at least a `size`. The portal logs each changed or added cache at INFO
when it starts, and it doesn't start when a setting is wrong. Only property files are read for this, not the JVM's
system properties.

If you had your own `ehcache.xml`, compare it with the one of the uPortal version you come from,
and write a property for each cache that differs:

| In `ehcache.xml` | Setting |
| --- | --- |
| `maxElementsInMemory="500"` | `size=500` |
| `maxElementsInMemory="0"` | `size=unlimited` |
| `timeToLiveSeconds="300"` | `ttl=300` |
| `timeToIdleSeconds="600"` | `tti=600` |
| `0` for either of the two, or `eternal="true"` | `ttl=none`, `tti=none` |
| No JGroups replicator | `cluster=local` |
| A replicator with `replicateRemovals=true` alone | `cluster=removals` |
| A replicator with `replicateRemovals=true`, `replicateUpdates=true` and `replicateUpdatesViaCopy=false` | `cluster=invalidate` |
| A replicator that copies puts and updates | `cluster=copy` |
| `tagTrackingCacheEventListener`, or `searchable` | `tagged`, or `tagged=username` on a cache whose `cluster` isn't `local`. List each type of tag in the cache, separated by spaces. See below |
| `insufficientSizeCacheEventListener` | `report-when-full` |
| `overflowToDisk`, `diskPersistent`, `memoryStoreEvictionPolicy` | None. Caches are in memory only, and Caffeine chooses what to evict |
| `defaultCache` | None. See below |

The portal doesn't start when a cache with `tagged` isn't local and has no tag types. It can't tell
whether a type is right. A purge by a tag whose type isn't listed is applied on this server only,
without a warning, and the other servers keep their entries until they expire. The type of a user's
entries is `username`.

Remove your `ehcache.xml` after that. The portal logs a warning at startup when it still finds
one, and doesn't read it. There is no tool that converts the file.

Hibernate's four default regions have new names since Hibernate 5.3. A property for one of the old
names adds a cache that nothing uses:

| Name in uPortal 5.17 | Name in uPortal 6.0 |
| --- | --- |
| `org.hibernate.cache.internal.StandardQueryCache` | `default-query-results-region` |
| `org.hibernate.cache.spi.UpdateTimestampsCache` | `default-update-timestamps-region` |
| `AggrEvents.org.hibernate.cache.internal.StandardQueryCache` | `AggrEvents.default-query-results-region` |
| `AggrEvents.org.hibernate.cache.spi.UpdateTimestampsCache` | `AggrEvents.default-update-timestamps-region` |

Don't change the `cluster` setting of the two timestamps regions, and don't give them a `ttl` or a
`tti`. Keep each `.Query` region at `cluster=local`, whatever replicator your `ehcache.xml` had for
it, and give a query region of your own `cluster=local` too. The key of a cached query can hold a
type that can't be serialized, and a removal of such a key empties the region on the other servers.
Keep `cluster` as it is on `org.apereo.portal.security.provider.DecisionCacheMarker` and
`org.apereo.portal.security.IPermissionSet` as well. The other servers learn of a permission change
through the removal of the marker. `IPermissionSet` sends its removals only. If you had the setting
`replicateUpdates=true` on it, don't write `cluster=invalidate` for it, or the servers remove each
other's permission sets.

### Turn clustering off

`org.apereo.portal.ehcache.filename=ehcache-no-jgroups.xml` turned JGroups off for a portal of one
server. Use this property in its place:

```properties
org.apereo.portal.cache.cluster.enabled=false
```

The portal doesn't start while `org.apereo.portal.ehcache.filename` is still set, because it would
then join a cluster without your knowledge. With clustering on, a server that can't join the
cluster doesn't start either.

### Stop all servers for an update

Stop every server of a cluster before you start the first one on 6.0. Servers of 5.17 and 6.0 don't understand each
other's cache messages.

Do the same for each later update of 6.0: stop all servers before you start one on the new build.
Servers with different builds must not run together.

### The cache removals go through the database

The servers of a cluster now send each other their cache removals through two tables of the portal's
database, `UP_CACHE_SERVER` and `UP_CACHE_BATCH`. They don't connect to each other, so you can close the
ports that were open between them for JGroups.

**Both tables have to exist before a server starts.** Without them the portal stops at startup with
an error that names them. That also holds for a portal of one server, and for the command-line tools,
such as `dataExport` and `dataImport`.

* **A new database, also for a copy from uPortal 5.17:** `dataInit` creates them. The copy tool
  fills a database that `dataInit` has set up, so there is nothing more to do.
* **The database of an earlier build of 6.0:** stop all servers, and then [add the two
  tables](#add-the-two-tables-to-a-60-database).
* **A portal of one server** can do without them. Set
  `org.apereo.portal.cache.cluster.enabled=false`.

How it behaves:

* Each server reads the tables every 500 ms. The others apply a change up to half a second later.
  `org.apereo.portal.cache.cluster.database.pollInterval` changes that time, from 1 to 6000 ms.
* An idle server runs about 130 short statements a minute for this, and about 250 on SQL Server.
* When a server crashes, the others empty their caches about a minute later, because it may have
  changed data without telling them.
* Give the JDBC URL of the portal's database a socket timeout. Without one, a server whose
  connection was dropped silently can wait for minutes.
* The `dataInit` of uPortal-start turns the cluster off for its own run. A script of your own that
  creates the tables needs `-Dorg.apereo.portal.cache.cluster.enabled=false` as well.

### Add the two tables to a 6.0 database

Run the statements for your database in the schema of the portal, as the user that the portal
connects with. If that user may not create tables, let another one create them in that schema, and
grant the portal's user `SELECT`, `INSERT`, `UPDATE` and `DELETE` on both. The tables start empty.
Don't run `dataInit` for this, because it deletes the portal's data.

PostgreSQL:

```sql
create table UP_CACHE_SERVER (
    SERVER_ID varchar(36) not null,
    LAST_BATCH int4 not null,
    HEARTBEAT int4 not null,
    primary key (SERVER_ID)
);

create table UP_CACHE_BATCH (
    SERVER_ID varchar(36) not null,
    BATCH int4 not null,
    PART int4 not null,
    DATA bytea not null,
    primary key (SERVER_ID, BATCH, PART)
);
```

MySQL and MariaDB:

```sql
create table UP_CACHE_SERVER (
    SERVER_ID varchar(36) not null,
    LAST_BATCH integer not null,
    HEARTBEAT integer not null,
    primary key (SERVER_ID)
) engine=InnoDB;

create table UP_CACHE_BATCH (
    SERVER_ID varchar(36) not null,
    BATCH integer not null,
    PART integer not null,
    DATA blob not null,
    primary key (SERVER_ID, BATCH, PART)
) engine=InnoDB;
```

SQL Server:

```sql
create table UP_CACHE_SERVER (
    SERVER_ID nvarchar(36) not null,
    LAST_BATCH int not null,
    HEARTBEAT int not null,
    primary key (SERVER_ID)
);

create table UP_CACHE_BATCH (
    SERVER_ID nvarchar(36) not null,
    BATCH int not null,
    PART int not null,
    DATA varbinary(MAX) not null,
    primary key (SERVER_ID, BATCH, PART)
);
```

Oracle:

```sql
create table UP_CACHE_SERVER (
    SERVER_ID varchar2(36 char) not null,
    LAST_BATCH number(10,0) not null,
    HEARTBEAT number(10,0) not null,
    primary key (SERVER_ID)
);

create table UP_CACHE_BATCH (
    SERVER_ID varchar2(36 char) not null,
    BATCH number(10,0) not null,
    PART number(10,0) not null,
    DATA long raw not null,
    primary key (SERVER_ID, BATCH, PART)
);
```

HSQLDB:

```sql
create table UP_CACHE_SERVER (
    SERVER_ID varchar(36) not null,
    LAST_BATCH integer not null,
    HEARTBEAT integer not null,
    primary key (SERVER_ID)
);

create table UP_CACHE_BATCH (
    SERVER_ID varchar(36) not null,
    BATCH integer not null,
    PART integer not null,
    DATA varbinary(30000) not null,
    primary key (SERVER_ID, BATCH, PART)
);
```

### Use JGroups in place of the database

The servers can still send each other their cache removals over JGroups. uPortal 6.0 uses JGroups 5.
The servers connect to each other with TLS, and each one needs the same key.

1. Make the key once for each cluster, with the `keytool` of your JDK. It asks for a password:

   ```bash
   keytool -genkeypair -alias uportal -keyalg EC -dname "CN=uPortal cluster" \
       -validity 3650 -storetype PKCS12 -keystore uportal-cluster.p12
   ```

2. Copy the file to each server, such as into `portal.home`. Let only the accounts that run Tomcat
   and the command-line tools read it. `dataImport` and `dataExport` need it too, with the settings
   of step 5.
3. Open the TCP ports 7800 and 7801 between the servers, in both directions, and to nothing else. Tomcat
   uses the first. A command-line tool that runs next to it takes the second.
4. If the database is that of an earlier build of 6.0, [add the table of the JGroups
   servers](#add-the-table-of-the-jgroups-servers-to-a-60-database). `dataInit` creates it in a new one.
5. Stop all servers, and set this on each of them:

   ```properties
   org.apereo.portal.cache.cluster.transport=jgroups
   uPortal.cacheManager.jgroups.tls.keystore_path=/opt/uportal/home/uportal-cluster.p12
   uPortal.cacheManager.jgroups.tls.keystore_password=<the password>
   ```

6. Start the servers and look at their logs. Each one logs `Cache invalidation cluster view` with
   the servers that it is connected to. Check that the last of these lines has all of them. A server
   with another key, or behind a closed port, runs alone and doesn't get the removals of the others.

The portal stops at startup with an error when it can't read the keystore or the table.
[Passwords and keys of the portal](sysadmin/secrets.md) says how to keep the password out of the
properties file. When you replace the key, stop all servers first.

More settings are in `portal.properties`. `uPortal.cacheManager.jgroups.tcp.bind_port` changes the port, and
`uPortal.cacheManager.jgroups.bind_addr` chooses the address that the other servers connect to, for a
server that has more than one.

These settings have no effect any more. Remove them from your properties:

* `org.apereo.portal.jgroups.auth.token`
* `uPortal.cacheManager.jgroups.fd_sock.start_port`

### A jgroups.xml of your own

JGroups 5 doesn't start with a file for JGroups 3. If your overlay has no `jgroups.xml`, there is nothing
to do. Otherwise:

1. Write down what your file changes in the one of uPortal 5, and delete it from your overlay.
2. See whether a property now does the same. The address and the port have one, as above.
3. If something is left, copy the `jgroups.xml` of uPortal 6.0 into your overlay, and make only these
   changes there. Don't carry over whole lines of the old file, because the protocols and their
   attributes have changed:

   | In a file for JGroups 3 | In the file of 6.0 |
   | --- | --- |
   | `JDBC_PING` | `org.apereo.portal.cache.invalidation.AnnouncingJdbcPing`, with the table `UP_JGROUPS_SERVER` |
   | `FD_SOCK` | `enable_suspect_events` of `TCP`, without a port of its own |
   | `FD` | `FD_ALL3` |
   | `VERIFY_SUSPECT` | `org.apereo.portal.cache.invalidation.RepeatingVerifySuspect` |
   | `ASYM_ENCRYPT`, `AUTH` | the `tls` attributes of `TCP` |
   | `BARRIER`, `STATE_TRANSFER` | nothing. uPortal doesn't use them |
   | `org.apereo.portal.utils.cache.MergeViewNotifier` | nothing. The class is gone |
   | Times in milliseconds | also with a unit, such as `40s` |

4. Put the same file on each server, and stop all of them before you start the first one with it.

The [manual of JGroups 5](http://www.jgroups.org/manual5/index.html) describes each protocol.

### Add the table of the JGroups servers to a 6.0 database

Only the transport `jgroups` needs it. Run the statement for your database in the same way as [those for
the other two tables](#add-the-two-tables-to-a-60-database).

PostgreSQL and HSQLDB:

```sql
create table UP_JGROUPS_SERVER (
    ADDRESS varchar(200) not null,
    NAME varchar(200),
    CLUSTER_NAME varchar(200) not null,
    IP varchar(200) not null,
    COORD boolean,
    primary key (ADDRESS)
);
```

MySQL and MariaDB:

```sql
create table UP_JGROUPS_SERVER (
    ADDRESS varchar(200) not null,
    NAME varchar(200),
    CLUSTER_NAME varchar(200) not null,
    IP varchar(200) not null,
    COORD bit,
    primary key (ADDRESS)
) engine=InnoDB;
```

SQL Server:

```sql
create table UP_JGROUPS_SERVER (
    ADDRESS nvarchar(200) not null,
    NAME nvarchar(200),
    CLUSTER_NAME nvarchar(200) not null,
    IP nvarchar(200) not null,
    COORD bit,
    primary key (ADDRESS)
);
```

Oracle:

```sql
create table UP_JGROUPS_SERVER (
    ADDRESS varchar2(200 char) not null,
    NAME varchar2(200 char),
    CLUSTER_NAME varchar2(200 char) not null,
    IP varchar2(200 char) not null,
    COORD boolean,
    primary key (ADDRESS)
);
```

The table `JGROUPSPING` isn't used any more, and the copy tool leaves it out of a copy from 5.17. In the
database of an earlier build of 6.0, you can drop it.

### A cache that isn't configured

Ehcache built a missing cache from `defaultCache`. Now:

* A missing cache that a class looks up by name stops the portal at startup, or fails the groups
  service (see [the next section](#uportals-caches-are-looked-up-through-springs-cache-manager)).
* A missing region of an entity, a collection or a natural id stops the portal at startup, and a
  cached query whose region is missing fails. This matters for an overlay with entities of its
  own: add a property for each region. Hibernate names a region after the class,
  `<class>.<property>` for a collection and `<class>-NaturalId` for a natural id. A query of
  `BaseJpaDao.createCachedQuery` uses `<class>.Query`. The error message gives the missing name.
* A name asked for through `CacheFactory.getCache(name)` gets a cache of 1000 entries that live
  600 seconds on this server alone, as `defaultCache` was, and a warning in the log.

### Changes for an overlay's code

* The bean `ehCacheManager` is gone. `cacheManager` is now the Spring `CacheManager` itself, an
  `InvalidatingCacheManager`, where it was Ehcache's own. The caches are no longer beans, so
  `ref="<cache name>"` and `@Resource(name = "<cache name>")` don't resolve. Use
  `CacheLookup.requireCache(cacheManager, name)`.
* A `Cache` holds entries in memory as objects, as before. Keys sent to other servers are
  serialized, and a server reads only the key classes it knows: classes of `java.lang`,
  `java.util`, `java.time` and `java.math`, Spring's `SimpleKey`, and the keys of Hibernate's and
  uPortal's own caches, such as `CacheKey` and `EntityIdentifier`. A key can hold a `Class`, such
  as an entity type, when that is an interface or isn't serializable. A cache of your own with
  another key class and a `cluster` setting other than `local` is emptied on the other servers in
  place of removing the one entry, with a warning in the log. A `String` key always works.
* These classes are gone: `SpringBeanEhCacheRegionFactory`, `EhcacheManagerBeanConfigurer`,
  `SpringCacheEventListenerFactory`, `TagTrackingCacheEventListener`,
  `InsufficientSizeCacheEventListener`, `ExpiredElementEvictor`, `MergeViewCacheClearer` and
  `MergeViewNotifier`.
* Ehcache's MBeans are gone from JMX. The Cache Manager portlet still shows each cache's hits,
  misses and size.
* A Soffit response with `Cache-Control: max-age=0` isn't cached.
* The jars `ehcache-core`, `hibernate-ehcache` and `ehcache-jgroups3replication` are gone from the
  web application. Portlets with an Ehcache of their own aren't affected.

## uPortal's caches are looked up through Spring's cache manager

uPortal's own classes no longer inject an Ehcache bean named after the cache. They look the cache
up by name in Spring's cache manager, the `cacheManager` bean in `cacheContext.xml`. If neither
`cache-regions.properties` nor a property of yours has a cache of that name, the portal fails to
start. This applies to these classes and caches:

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
| `RDBMEntityGroupStore` | `...RDBMEntityGroupStore.search`, `...parentGroupEntity`, `...parentGroupEntityGroup` |

The groups classes in this table (`GroupMemberImpl`, `EntityGroupImpl`,
`EntityPersonAttributesGroupStore`, `RDBMEntityGroupStore` and `AdHocGroupTester`) look their caches up when the groups
service first builds them, not when the portal starts. A missing cache there doesn't stop the
portal from starting. Instead every call to the groups service fails with a `GroupsException`.
Its message gives the missing cache's name, and the log gets an `ERROR` line for each call.

If your overlay replaced one of these caches by defining a bean with the cache's name, that bean
is no longer used: change the cache with a [property](#change-a-cache) instead. In Java code, the `setXCache` setters of these classes now
take an `org.springframework.cache.Cache`.

An overlay's Spring XML that passes an Ehcache bean (by the cache's name) to one of the changed
setters, such as `<property name="cache" ref="org.apereo.portal.rendering.STRUCTURE_TRANSFORM"/>`,
now fails when the context starts, because the setter takes a Spring `Cache`. Look the cache up
with `CacheLookup.requireCache` as a factory method, as `jsonRenderingPipelineContext.xml` does.

`SqlQueryPortletController` finds the cache named by its `cacheName` preference in the same
`cacheManager` bean, in place of Ehcache's static `CacheManager.getInstance()`. An unknown name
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
  own time to live is set through a `CacheEntryExpiry` bean.

`CacheHealthReporterService.reportCacheSizeNotLargeEnough` now takes the cache name instead of
the Ehcache `Cache` and `Element`. This matters only if you wrote your own cache event listener
that reports to it.

## Statistics reports use uPortal's own table model

The statistics reports used to build their data with google-visualization-java, a library that
was only published on jitpack.io. uPortal now has a small table model of its own in
`org.apereo.portal.web.report`, and the library is no longer in the uPortal web application.

The report pages, their charts and the CSV and HTML downloads look and work as before. The JSON
the charts read is unchanged, except that a missing value is now always `{"v":null}`.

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

## The database schema of 6.0

uPortal 6.0 has a schema of its own. A new database gets it from `dataInit`, and the copy tool fills it
with your 5.17 data. Check your own reports and scripts on uPortal's tables against this list:

| Change | Databases |
| --- | --- |
| Ids come from sequences in place of one-row tables ([details](#mariadb-and-sql-server-ids-come-from-sequences)) | MariaDB, SQL Server |
| The data of events is text ([details](#postgresql-events-are-text)) | PostgreSQL |
| Timestamps have microseconds ([details](#timestamps-have-microseconds)) | MySQL, MariaDB, SQL Server |
| Text is `nvarchar` ([details](#sql-server-text-is-nvarchar)) | SQL Server |
| `DD_DATE` is a `date` and `TD_TIME` is a `time(6)` | SQL Server |
| Booleans are `boolean` in place of `number(1,0)`. A comparison with 1 or 0 has to become one with `true` or `false` | Oracle |
| Booleans are `bit(1)` in place of `tinyint(1)` in 11 columns ([details](#mysql-and-mariadb-booleans-are-bit1)) | MySQL, MariaDB |
| Doubles are `binary_double` in place of `double precision`. The driver still refuses values above 1E126 | Oracle |
| Foreign and unique keys have names such as `FK_UP_PORTLET_DEF__PORTLET_TYPE_ID`. Names over 63 characters end with a short hash | all |
| 32 duplicate indexes are gone. 5.17.9 had an index for each foreign key, also where another index started with the column. On `GROUP_ID` of `UP_EVENT_AGGR_CONF_GROUPS_INC` and `_EXC`, the index of the foreign key stays and the unique key is gone. A script or an index hint with the name of a missing index fails | MySQL, MariaDB |
| `ENTITY_VERSION` is never NULL | all |
| `UP_EVENT_AGGR_CONF_INTRVL_INC` and `_EXC` have a primary key on both columns | all |
| A group can be in the settings of more than one aggregator. The unique keys on `GROUP_ID` of `UP_EVENT_AGGR_CONF_GROUPS_INC` and `_EXC` are gone | all |
| New unique keys, see below | all |

### Duplicates that stop the copy

The mappings of 5.17 declared some keys that its databases didn't have. The copy tool refuses a source
that breaks one of them, before it writes anything, and names the table. A trial run with `--dry-run`
shows it early. These queries find the rows in the 5.17 database, and each should return nothing:

```sql
SELECT PORTLET_PREFS_ID, COUNT(*) FROM UP_PORTLET_DEF GROUP BY PORTLET_PREFS_ID HAVING COUNT(*) > 1;
SELECT PORTLET_PREFS_ID, COUNT(*) FROM UP_PORTLET_ENT GROUP BY PORTLET_PREFS_ID HAVING COUNT(*) > 1;
SELECT UNIQUE_STRINGS_ID, COUNT(*) FROM UP_LOGIN_EVENT_AGGR
  WHERE UNIQUE_STRINGS_ID IS NOT NULL GROUP BY UNIQUE_STRINGS_ID HAVING COUNT(*) > 1;
SELECT UNIQUE_STRINGS_ID, COUNT(*) FROM UP_CONCURRENT_USER_AGGR
  WHERE UNIQUE_STRINGS_ID IS NOT NULL GROUP BY UNIQUE_STRINGS_ID HAVING COUNT(*) > 1;
SELECT ATTR_ID, ELEMENT_NAME, COUNT(*) FROM UP_SS_DESC_LAY_ATTR_ELMS
  WHERE ELEMENT_NAME IS NOT NULL GROUP BY ATTR_ID, ELEMENT_NAME HAVING COUNT(*) > 1;
SELECT UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL, COUNT(*) FROM UP_EVENT_AGGR_CONF_INTRVL_INC
  GROUP BY UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL HAVING COUNT(*) > 1 OR AGGR_INTERVAL IS NULL;
SELECT UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL, COUNT(*) FROM UP_EVENT_AGGR_CONF_INTRVL_EXC
  GROUP BY UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL HAVING COUNT(*) > 1 OR AGGR_INTERVAL IS NULL;
```

uPortal itself doesn't write such rows. They can come from a script or a manual change. Stop the 5.17
portal and remove the extra rows. If the tool reports a NULL in `ENTITY_VERSION`, set it to 0:

```sql
UPDATE <table> SET ENTITY_VERSION = 0 WHERE ENTITY_VERSION IS NULL;
```

## Hibernate 7.4

uPortal now runs on Hibernate ORM 7.4 instead of 4.2.21, the version in 5.17.9, and on version 3.2 of
the JPA API. For the second-level cache, see [Ehcache 2 is gone](#ehcache-2-is-gone).

The schema of uPortal depends on these settings in `hibernate.properties`. Do not override them in your
own `hibernate.properties` or `hibernate*.cfg.xml`:

| Setting | Why it is there |
| --- | --- |
| `hibernate.dialect_resolvers=org.apereo.portal.utils.PortalDialectResolver` | Gives each database a dialect of uPortal's own, which declares the column types and keys of the 6.0 schema. See [Dialects](#dialects). |
| `hibernate.implicit_naming_strategy=org.apereo.portal.hibernate.PortalImplicitNamingStrategy` | Join columns keep the names they have in 5.17. Foreign and unique keys get readable names such as `UK_UP_MESSAGE__CODE_LOCALE` in place of `UK_` and a hash |
| `hibernate.physical_naming_strategy=…PhysicalNamingStrategyStandardImpl` | Names are used as they are mapped |
| `hibernate.id.optimizer.pooled.preferred=pooled` | Identifiers are allocated as before from the `UP_*_SEQ` sequences or one-row tables |
| `hibernate.id.sequence.increment_size_mismatch_strategy=EXCEPTION` | Startup stops if a sequence's increment no longer matches its mapping. See [Sequence increments are checked at startup](#sequence-increments-are-checked-at-startup) |
| `hibernate.type.preferred_instant_jdbc_type=TIMESTAMP` | `Instant` columns stay timestamps without a time zone. |
| `hibernate.dialect.oracle.value_lob_enabled=false` | Hibernate would declare `clob` columns of Oracle 23 with `query as value`, which fails in a tablespace without automatic segment space management. |

If you customized any of the following, adapt it before you upgrade:

* **Code that uses Hibernate APIs directly**, in overlays or custom portlets deployed inside the
  portal web application. `org.hibernate.Query` is now `org.hibernate.query.Query`. The old
  Criteria API (`org.hibernate.Criteria` and `Restrictions`) is gone, so use the Criteria API of
  JPA. Use `setHibernateFlushMode` in place of `Session.setFlushMode(FlushMode)`. An `Integrator`
  receives a `org.hibernate.boot.Metadata` instead of a `Configuration`.
  `HibernateConfigurationAware` beans get the dialect and a `SchemaTool` from
  `HibernateConfiguration`, and `getConfiguration()` is gone. `BaseJpaDao.NaturalIdQuery` no longer
  has `with(LockOptions)` and `getReference()`. `Session.save`, `update`, `saveOrUpdate`, `delete` and
  `load` are gone: use `persist`, `merge`, `remove` and `getReference`. Hibernate's
  [migration guides](https://hibernate.org/orm/documentation/7.4/) list the rest.
* **Mappings of your own.** Hibernate removed its annotations `@Index`, `@ForeignKey`, `@Where`,
  `@OrderBy`, `@Proxy` and `@LazyCollection`. JPA has the first two, and `@SQLRestriction` replaces
  `@Where`. An annotation in a place where Hibernate used to ignore it stops the portal at startup.
* **A field of type `Locale` in an entity of your own.** Hibernate can't read a stored locale whose
  variant has fewer than five characters, such as `no_NO_NY`. Add
  `@Convert(converter = LocaleColumnConverter.class)`, as uPortal's messages do.
* **A native query of your own that reads a date or time.** Without a result type it now returns
  `java.time` values in place of `java.sql.Date`, `Time` and `Timestamp`.
* **A dialect of your own that changes column types.** It no longer changes the tables in
  `tables.xml`. `TableColumnTypes` has their types for each database, the same as before. The tables
  of the JPA entities still follow the dialect.
* **`UserType`s of your own.** The interface has a type parameter, and its methods have other
  signatures. A JPA `AttributeConverter` is often enough. uPortal no longer has Joda-Time types: see
  [Joda-Time removed from the database mappings and the event aggregation
  API](#joda-time-removed-from-the-database-mappings-and-the-event-aggregation-api).
* **`@Type`.** It takes a `UserType` class, no longer a name. On a `Map` it applies to the values
  only, where Hibernate 4.2 applied it to the keys as well. For the keys, add `@MapKeyType` or a
  converter with `attributeName = "key"`.
* **An entity of your own with a `@GeneratedValue` without a generator.** Hibernate 6 looks for a
  sequence or table named after the entity. Name the existing one with `@SequenceGenerator` or
  `@TableGenerator`.
* **A DAO of your own that calls `merge`.** If another request deleted the row of a detached entity,
  `merge` throws an `OptimisticLockException`. Hibernate 4.2 inserted the row again.
* **dom4j.** The portal contains `org.dom4j:dom4j` 2.2.0 in place of `dom4j:dom4j` 1.6.1. The
  packages are the same. If a library in your overlay brings the old artifact, exclude
  `dom4j:dom4j`, or `WEB-INF/lib` gets two copies of the same classes. dom4j 2 throws an
  exception when code creates an element or attribute whose name is invalid in XML. Hibernate
  doesn't use dom4j any more.
* **XML files with an external DTD that dom4j reads.** `new SAXReader()` in dom4j 2 doesn't load
  an external DTD. An entity from that DTD becomes empty text, an attribute doesn't get its default
  value, and dom4j doesn't report an error. uPortal reads the tenant template files this way. Its own don't use a
  DTD.
  In your files, declare the entities inside the document (`<!DOCTYPE a [<!ENTITY ...>]>`), which
  still works. Your own code can turn the DTD on again, for files that you trust:
  `reader.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", true)`.
* **A custom dialect that overrides an exporter**: the `Exporter` methods take a third argument, a `SqlStringGenerationContext`. The
  two-argument methods still compile and throw `IllegalStateException` when called.
* **A custom region factory.** Hibernate 5.3 replaced the cache SPI
  (`org.hibernate.cache.spi.support`). uPortal's is now
  `org.apereo.portal.cache.hibernate.InvalidatingRegionFactory`, which `persistenceContext.xml` and
  `eventPersistenceContext.xml` pass to Hibernate as an object with the portal's cache manager.
* **A data source of your own with a pool older than JDBC 4**, such as commons-dbcp 1.2 or 1.3.
  Hibernate calls `Statement.isClosed()` on batched statements, and those pools fail with
  `IllegalAccessError`. uPortal's own data sources use the Tomcat JDBC pool and are not
  affected. If your overlay declares `org.apache.commons.dbcp.BasicDataSource`, as the page
  [Configure Using JNDI](configure-using-jndi.md) did before, use
  `org.apache.tomcat.jdbc.pool.DataSource` in its place. It has the same properties as in that example.
  The commons-dbcp jar is no longer in the web application.
* **Javassist.** Hibernate builds its proxies with Byte Buddy now, and the portal no longer adds
  `org.javassist:javassist`. An overlay that uses Javassist itself needs to declare it.
* **The JPA API.** The web application contains `jakarta.persistence:jakarta.persistence-api` 3.2
  in place of `hibernate-jpa-2.1-api`.
* **JAXB.** The web application keeps one JAXB runtime, `com.sun.xml.bind:jaxb-impl` 4.0.
  The build excludes the `org.glassfish.jaxb:jaxb-runtime` that Hibernate declares, because
  its classes are the same ones.
* **`hibernate.ejb.cfgfile`.** uPortal's `persistence.xml` uses the newer name,
  `hibernate.cfg_xml_file`. Hibernate 6 ignores the old one, so rename it in a `persistence.xml` of
  your own.

### Dialects

`PortalDialectResolver` picks the dialect, so most sites have nothing to do. The dialects are in
`org.apereo.portal.utils.hibernate7.dialects`: `PortalPostgreSQLDialect`, `PortalMySQLDialect`,
`PortalMariaDBDialect`, `PortalSQLServerDialect`, `PortalOracleDialect` and `PortalHsqlDialect`. They extend
Hibernate's own and are meant for the minimum versions in the table at the start of this page.

If your own configuration sets `hibernate.dialect` for the portal's persistence units, remove the
setting. With the name of a class that is gone, the portal doesn't start, and the log has a
`ClassNotFoundException` with that name. Many of the old classes are gone, among them those in
`org.apereo.portal.utils.hibernate3.dialects` and `org.apereo.portal.utils.hibernate4.dialects`,
`org.hibernate.dialect.MySQL5InnoDBDialect` and `org.hibernate.dialect.PostgreSQL81Dialect`. Hibernate's
own dialects declare some columns with other types than uPortal has.

A portlet with a Hibernate of its own keeps its setting.

### Loggers of Hibernate

Hibernate has new names for some loggers. Change them if you have a logback file of your own:

| Old name | New name |
| --- | --- |
| `org.hibernate.engine.jdbc.spi.SqlExceptionHelper` | `org.hibernate.orm.jdbc.error` and `org.hibernate.orm.jdbc.warn` |
| `org.hibernate.engine.internal.StatisticalLoggingSessionEventListener` | `org.hibernate.session.metrics` |

### Sequence increments are checked at startup

On databases with sequences (PostgreSQL, Oracle and HSQLDB), Hibernate now reads each sequence's
increment when the portal starts and compares it with the `allocationSize` of the mapping. On a
difference the portal doesn't start, and the log says:

```text
The increment size of the [UP_PORTLET_PREF_SEQ] sequence is set to [10] in the entity mapping
while the associated database sequence increment size is [1].
```

`dataInit` creates every sequence with the right increment, and the copy tool keeps it. A sequence
that was created again manually can differ. Set its increment to the first number in the message, which is the mapping's:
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
  `UnexpectedRollbackException`. In uPortal 5.17 it was a
  `TransactionSystemException`. The transaction is rolled back in both cases.
* An entity class below a cached root entity is cached only if it has neither `@Cache` nor
  `@Cacheable`, and then it inherits the root's setting. With `@Cache` on a subclass the portal
  doesn't start, and the log has an `AnnotationException` with the name of the class. Remove the
  annotation from the subclasses in your overlay. uPortal's own subclasses (the DLM evaluators) no
  longer have it.
* A query that also fetches a collection returns each entity once. Hibernate 4.2 returned it again
  for each row of the collection.
* A second-level cache region that isn't configured fails, at startup for most of them. See
  [A cache that isn't configured](#a-cache-that-isnt-configured).
* `PortletLifecycleEntryImpl` is marked `@Immutable`. It was already cached read-only and has no
  setter.
* `SearchRequestAggregationImpl` is a final class, as the other aggregation entities are.
  Hibernate can't build a lazy-loading proxy for a class with a final getter.
* On HSQLDB, `dataInit` drops tables with `drop table if exists … CASCADE`. The schema it creates
  is the same.

Oracle stores an empty string as NULL, and Hibernate does not load a NULL value of an element
collection. On Oracle, uPortal deletes such rows together with their owner. The owner can be a
portlet entity with an empty window state, a layout attribute with an empty target element name, or
a portlet definition with an empty localization.

### Regions that had no entry in uPortal 5.17

These twelve regions were built from `defaultCache` in uPortal 5.17, with 1000 entries and 600
seconds to live. They are in `cache-regions.properties` now with that lifetime. The first two hold
20000 and 5000 entries, the others 1000. A change to one of the first eight, apart from
`PortletList.Query`, now removes the old entry on the other servers too.

* `org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl`
* `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.lifecycleEntries`
* `org.apereo.portal.layout.profile.dao.jpa.ProfileSelection`
* `org.apereo.portal.layout.profile.dao.jpa.ProfileSelection-NaturalId`
* `org.apereo.portal.dao.portletlist.jpa.PortletList`
* `org.apereo.portal.dao.portletlist.jpa.PortletList.items`
* `org.apereo.portal.dao.portletlist.jpa.PortletList.Query`
* `org.apereo.portal.dao.portletlist.jpa.PortletListItem`
* `AggrEvents.org.apereo.portal.events.aggr.action.SearchRequestAggregationImpl`
* `AggrEvents.org.apereo.portal.events.aggr.action.SearchRequestAggregationImpl-NaturalId`
* `AggrEvents.org.apereo.portal.events.aggr.portletlayout.PortletLayoutAggregationImpl`
* `AggrEvents.org.apereo.portal.events.aggr.portletlayout.PortletLayoutAggregationImpl-NaturalId`

These regions of uPortal 5.17 are gone, because Hibernate builds none of them. A property for one
of them has no effect:

* `org.apereo.portal.layout.dlm.providers.AllUsersEvaluatorFactory`, `AttributeEvaluator`,
  `GroupMembershipEvaluator`, `GuestUserEvaluatorFactory` and `ProfileEvaluator` in the same
  package. The evaluators use the region `org.apereo.portal.layout.dlm.Evaluator`.
* `org.apereo.portal.layout.dlm.FragmentDefinition.evaluators` and
  `org.apereo.portal.layout.dlm.providers.Paren.evaluators`. The collection's region is
  `org.apereo.portal.layout.dlm.providers.EvaluatorGroup.evaluators`.
* `org.apereo.portal.portlet.dao.jpa.MarketplaceRatingImpl`. `MarketplaceRatingImpl.Query` stays.
* `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl.Query`.
* In the aggregation unit, the `.Query` regions of `LoginAggregationImpl`,
  `ConcurrentUserAggregationImpl`, `TabRenderAggregationImpl`, `PortletExecutionAggregationImpl`
  and `EventSessionImpl`.

### SQL Server: text is `nvarchar`

5.17 stored text in `varchar` columns, which keep only windows-1252 on the default collation. The
columns are now `nvarchar`, and keep all characters. This works with the default settings of the
JDBC driver. If your URL has `sendStringParametersAsUnicode=false`, remove it, because the driver
then sends text in the database's code page and other characters are lost. The copy tool can't bring
back characters that a 5.17 database didn't store. The primary keys of six tables, among them
`UP_GROUP_MEMBERSHIP`, aren't clustered any more, because a clustered index has room for 900 bytes
only.

### SQL Server: switch READ_COMMITTED_SNAPSHOT on

uPortal 6.0 expects the database setting `READ_COMMITTED_SNAPSHOT` to be on. Readers then see the last
committed rows and don't block writers, as on the other databases. Without it, requests can fail under
load. The setting is off by default in SQL Server and in Azure SQL Managed Instance, and on by default in
Azure SQL Database. To see whether it is on, run this in the portal's database:

```sql
SELECT is_read_committed_snapshot_on FROM sys.databases WHERE name = DB_NAME();
```

It returns 1 when the setting is on. To switch it on:

1. Stop uPortal on all servers, and everything else that uses the database.
2. Run this statement, with the name of your database. It waits until no other connection to the
   database is open.

   ```sql
   ALTER DATABASE uportal SET READ_COMMITTED_SNAPSHOT ON;
   ```

3. Start uPortal again.

For a new database, do it before the first start. If you keep the events in a database of their own
(`RawEventsJdbcUrl` or `AggrEventsJdbcUrl`), do the same there. uPortal doesn't check that one. uPortal
logs a warning at startup when the setting is off, and so does the copy tool when the target has it off.
Both go on without it.

### SQL Server: some unique keys are indexes with a filter

A unique key of SQL Server accepts one NULL. For the keys with a column that is NULL in many rows, uPortal
creates a unique index that leaves the NULLs out: on `UNIQUE_STRINGS_ID` in `UP_LOGIN_EVENT_AGGR` and
`UP_CONCURRENT_USER_AGGR`, and on `ATTR_ID` and `ELEMENT_NAME` in `UP_SS_DESC_LAY_ATTR_ELMS`. SQL Server then refuses to change these
tables from a session with `QUOTED_IDENTIFIER OFF`, with error 1934. That is the default of `sqlcmd`.
Start it with `-I` for scripts that write to them.

### MariaDB and SQL Server: ids come from sequences

uPortal 5.17 keeps each id generator (`UP_…_SEQ`) in a one-row table on MySQL, MariaDB and SQL Server.
In 6.0 only MySQL does, because it has no sequences. On MariaDB and SQL Server the generators are
sequences with the same names. The copy tool sets each one above the ids it copied.

If a script of yours reads or changes `next_val` in these tables, change it to use the sequence. An
account of your own that inserts rows on SQL Server needs `UPDATE` on the sequences.

### Timestamps have microseconds

Timestamp columns have six digits after the second on every database. In 5.17, MySQL and MariaDB stored
whole seconds, and SQL Server rounded to about 3 milliseconds. The columns are now `datetime(6)` on MySQL
and MariaDB, and `datetime2(6)` in place of `datetime` on SQL Server. The copy tool can't bring back the
fractions that a 5.17 database didn't store.

### MySQL and MariaDB: booleans are `bit(1)`

These columns are `tinyint(1)` in a database that 5.17.9 created, and `bit(1)` in 6.0. The copy tool
converts them:

| Table | Columns |
| --- | --- |
| `UP_MUTEX` | `LOCKED` |
| `UP_PORTLET_COOKIES` | `SECURE` |
| `UP_PORTLET_DEF` | `PORTLET_FRAMEWORK` |
| `UP_PORTLET_PREF` | `NULL_VALUES`, `READ_ONLY` |
| `UP_RAW_EVENTS` | `AGGREGATED`, `ERROR_AGGR` |
| `UP_PORTLET_EXEC_AGGR`, `UP_PORTLET_LAYOUT_AGGR`, `UP_SEARCH_REQ_AGGR`, `UP_TAB_RENDER_AGGR` | `STATS_COMPLETE` |

Check your own SQL for two things. This is what MySQL 9.7 and MariaDB 12.3 do:

* **A string is not a value for the column.** `INSERT` with `'0'` or `'1'` fails with error 1406, "Data
  too long". Without strict mode it stores true for both, also for `'0'`, and gives only a warning. Write
  `0`, `1`, `b'0'` or `b'1'`.
* **A `SELECT` returns a byte** with the value 0 or 1 in place of the digit, and so does `CONCAT`. What a
  report shows depends on its client. The command line and a CSV file have an unprintable character. MySQL
  Connector/J reports both types as `BIT`, so a program that reads a boolean through it gets the same
  value as before. `READ_ONLY + 0` gives the digit.

`WHERE READ_ONLY = 1` and `SUM(READ_ONLY)` work as before.

### SQL Server: average ratings keep their decimals

On SQL Server, the average rating of a portlet has decimals: ratings of 5, 4 and 2 give 3.67. 5.17
stored whole numbers there. The stored averages (`AVG_RATING` in `UP_PORTLET_DEF`) change when the
portal next computes them. It does that when it starts and then about every six hours. You don't
need to do anything.

## Libraries that uPortal didn't use are gone

These jars are no longer in the web application. If code in your overlay uses one, declare the
library in your own build.

| Jar | What it was |
| --- | --- |
| `spring-ldap-core-tiger` 2.4.4 | `SimpleLdapTemplate` and the rest of `org.springframework.ldap.core.simple`. Use `LdapTemplate` of `spring-ldap-core`, which stays |
| `webjars-locator-core` 0.59 | `org.webjars.WebJarAssetLocator`. Spring's resource handlers use it to find a WebJar without its version |
| `classgraph` 4.8.173 | Came with `webjars-locator-core` |
| `xml-apis` 1.0.b2 | Came with dom4j 1.6.1. The JDK has these classes |
| `xstream` 1.4.21, `mxparser` 1.2.2 and `xmlpull` 1.1.3.1 | Wrote the XML answers of `/api`. See [Views of your own controllers under `/api`](#views-of-your-own-controllers-under-api) |
| `jsr305` 3.0.2 | `@Nullable` and other annotations in `javax.annotation`. Came with Guava |
| `checker-qual` 3.33.0 | The annotations of the Checker Framework. Came with Guava |
| `commons-lang` 2.6 | `org.apache.commons.lang`. Use `commons-lang3`, which stays, or declare `commons-lang:commons-lang:2.6` |
| `cernunnos` 1.4.0 | Ran the `.crn` scripts. See [Your own `.crn` scripts](#your-own-crn-scripts) |
| `lesscss` 1.7.0.1.1, `rhino` 1.7.15.1 and the AWS SDK for S3 (`s3`, `sdk-core`, `auth` and others) | Made and stored the stylesheets of the Dynamic Respondr Skin portlet. See [The colors of the Dynamic Respondr Skin portlet](#the-colors-of-the-dynamic-respondr-skin-portlet) |
| `commons-dbcp` 1.2.2, `commons-jexl` 1.1, `commons-pool` 1.3, `ezmorph` 1.0.6, `jdom` 1.0, `json-lib` 2.2.3, `junit` 3.8.1 and `nekohtml` 1.9.6.2 | Came with `cernunnos`. The `ldapContext.xml` of 5.17 [needs `commons-pool`](#a-directory-that-doesnt-answer-is-given-up) |
| `commons-math3` 3.6.1 | `org.apache.commons.math3`. uPortal computes its statistics itself |
| `oauth` 20100527 | `net.oauth`. `ZeroLeggedOAuthInterceptor` signs its requests itself |
| `commons-collections` 3.2.2 | `org.apache.commons.collections`. uPortal uses the collections of the JDK and Guava |
| `commons-beanutils` 1.11.0 | `org.apache.commons.beanutils`. Spring has a `BeanUtils` and a `BeanWrapper` |

Guava goes from 32.0.0-android to 33.8.0-jre.

`AttributeFactory`, `BooleanAttributeFactory` and `StringListAttributeFactory` in
`org.apereo.portal.portlets` are now a `java.util.function.Supplier`, not the `Factory` of Commons
Collections. Call `get()` where you called `create()`.

These static methods of uPortal are gone too. Use `DocumentFactory.getThreadDocumentBuilder().parse(...)`:

* `DocumentFactory.getDocumentFromStream(InputStream, String)` and
  `DocumentFactory.getDocumentFromStream(InputStream, EntityResolver, String)`
* `ResourceLoader.getResourceAsDocument(Class, String, boolean)`

Bouncy Castle goes from the `jdk15on` artifacts 1.70 to `bcprov-jdk18on`, `bcpkix-jdk18on` and
`bcutil-jdk18on` 1.87. The packages have the same names. If your overlay declares a `jdk15on`
artifact, declare the `jdk18on` one, or the web application has the classes twice.
`uPortal-soffit-core` and `uPortal-security-core` no longer bring Bouncy Castle. A soffit whose own code
uses it declares it in its own build.

`uPortal-soffit-core` and `uPortal-soffit-renderer` bring Jackson 2.22.3 at runtime. They brought the
2.12.7 that `jjwt-jackson` asks for. A soffit that sets its own Jackson 2 version, or gets one from
Spring Boot's Maven parent or dependency management plugin, keeps that version. A Gradle build
without them takes the higher version, so set yours with `strictly` if you need an older one.

## Tika 4

`dataImport -Darchive` uses Tika 4.3 in place of 3.3 to see what kind of archive a file is. It takes
the same archives as before, and also those of GNU tar, the `tar` of Linux. The web application has
four more jars, `commons-secure-xml` and three of `commonmark`.

If code in your overlay uses Tika, read its [migration guides](https://tika.apache.org/docs).
`Detector.detect`, which uPortal calls, has a third argument now.

## Underscore 1.13.8

The Respondr skin loads Underscore 1.13.8 from uPortal (`/webjars/underscore/underscore-umd-min.js`)
instead of 1.8.3 from the resource server. Pages use it as `up._`, as before. The `variable` setting
of `_.template` now has to be a plain name, or Underscore throws an error. A skin or portlet of your
own that names `/resource-server/rs/underscore/1.8.3/underscore.min.js` still gets 1.8.3.

## Lucene 10

The portlet search uses Lucene 10.6 in place of 8.11. Lucene 10 can't read the files of the old
version. At its first start the portal deletes them and writes the index again from the database.
You have nothing to do if Tomcat's user can write to `WEB-INF/index`, or to the directory in
`org.apereo.portal.index.relativePath`. If you go back to uPortal 5.17 in the same web application,
delete that directory first, because Lucene 8 can't read the new files.

Searches find the same portlets in the same order. The exception is a regular expression between
two slashes. `\d`, `\w` and `\s` now stand for digits, letters and spaces, and `~` is no longer an
operator.

The web application has one more jar, `lucene-facet`, which `lucene-sandbox` uses.

Lucene writes one warning to Tomcat's log at each start, `Java vector incubator module is not
readable`. The portlet search doesn't need that module. Java also warns about a restricted method if
you start Tomcat without its own scripts, which pass `--enable-native-access=ALL-UNNAMED`. Add that
option to your start command.

If code in your overlay uses Lucene, compile it against 10.6. `IndexSearcher.doc` is gone, for
example, and `storedFields().document` takes its place. Lucene's [migration
guide](https://lucene.apache.org/core/10_6_1/MIGRATE.html) has the list.

## Pages no longer load a font from Google

Every page linked the font Oxygen from `fonts.googleapis.com`, and no style rule used it. `defaultSkin`
no longer has the link. A page now finishes loading when Google doesn't answer, and a visitor's browser
doesn't tell Google about the visit.

If your skin uses Oxygen, or you copied `skin.xml` from uPortal-start's `etc/skin/skinName`, check your
own copy:

* Without a rule for the font, delete `<css>https://fonts.googleapis.com/css?family=Oxygen</css>`.
* With one, keep the line, or put the font's files in your skin.

The quickstart's `feedback-navigation` portlet loaded its icon from Google too. It uses Font Awesome
now, which the skin already loads. After an upgrade the old definition is still in the database, so import the new one or
change the portlet's content.

## The skin no longer loads DataTables SearchPanes and Select

The Respondr skin loaded the DataTables extensions SearchPanes and Select on every page, for the
filters of the permission tables. Those tables are gone, and no other page of uPortal uses the
extensions. DataTables itself and its Bootstrap 5 style stay.

A portlet or skin of your own needs them if its script has a `searchPanes` or `select` option for a
DataTables table, or calls `row().select()` on one. Then add the files to your skin's `skin.xml`,
below the import of `common_skin.xml`. The resource server still has them:

```xml
<js>/resource-server/webjars/datatables.net-select/js/dataTables.select.min.js</js>
<js>/resource-server/webjars/datatables.net-select-bs5/js/select.bootstrap5.min.js</js>
<js>/resource-server/webjars/datatables.net-searchpanes/js/dataTables.searchPanes.min.js</js>
<js>/resource-server/webjars/datatables.net-searchpanes-bs5/js/searchPanes.bootstrap5.min.js</js>
<css>/resource-server/webjars/datatables.net-select-bs5/css/select.bootstrap5.min.css</css>
<css>/resource-server/webjars/datatables.net-searchpanes-bs5/css/searchPanes.bootstrap5.min.css</css>
```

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

Local account passwords may contain any Unicode text. uPortal hashes a password as its UTF-8 bytes,
as 5.x did, so a stored hash doesn't depend on the server's default charset. You don't need to reset any password.

The sign-in path changed. 6.0 turns the typed password into bytes as UTF-8 on every step, for local
accounts, LDAP and JAAS. 5.x used the JVM's default charset there. That makes a difference for letters
outside ASCII on a server whose default charset isn't UTF-8 (Java 11 to 17 on Windows, or a Linux container
in the POSIX locale).

`CliPasswordUpdateTool` reads the new password from standard input as UTF-8. Run it in a terminal
that uses UTF-8 when the password has letters outside ASCII.

## New password hashes, and no jasypt

**Local accounts.** uPortal 5 stored a password as an MD5 or SHA-256 hash made with jasypt. 6.0
makes new hashes with Spring Security's PBKDF2 encoder. They start with
`{pbkdf2-sha256-600000}` and are 118 characters long. The number is the count of iterations. The column `UP_PERSON_DIR.ENCRPTD_PSWD`
has room for 256, so the schema doesn't change.

You don't have to do anything for the accounts you have. An `(MD5)` or `(SHA256)` hash still works,
also in imported user files. When the account's owner signs in, the portal replaces the hash. The
date of the last password change doesn't change. An account whose owner never signs in keeps its
old hash.

The new hash is slow to compute on purpose, so a sign-in with a user name and password costs the
server a fraction of a second of CPU time. 600,000 iterations are what OWASP advises. To use more, set
`org.apereo.portal.security.passwordHash.iterations`, up to 10,000,000. The time grows with the
number. A sign-in then also replaces a hash that has fewer. A lower setting is refused at the start,
and if you go back to a lower one, the hashes with more stay as they are.

A site that signs users in through LDAP pays this too if
the local context (`SimpleSecurityContextFactory`) also runs, because the portal computes a hash
even when there is no local account with that name. Turn the local context off in
`security.properties` if you don't need it.

**CAS and other programs that read the hashes.** The CAS server of uPortal-start 5 (`overlays/cas`,
class `PersonDirAuthenticationHandler`) reads `UP_PERSON_DIR.ENCRPTD_PSWD` and accepts only `(MD5)`
and `(SHA256)`. It refuses a user whose hash is new, with the same message as for a wrong password.
A script or an identity system of your own that reads this column has the same problem. If you have
such a program, put this in `portal.properties` or `uPortal.properties` before you start 6.0:

```properties
org.apereo.portal.security.passwordHash=sha256
```

Then a sign-in replaces no hash, and new and changed passwords get an `(SHA256)` hash as in uPortal
5, which that CAS server reads. The portal logs a warning at the start. The portal still checks the new
hashes that are stored. A check of a new hash takes about 0.2 s.
Move CAS to a user store of its own, or change the other program to read the new format. Remove the
setting after that. The new format is the prefix and then, in hexadecimal, a salt of 16 bytes and the 32 bytes
of PBKDF2 with HMAC-SHA-256. The password is in Unicode normal form C and UTF-8.

If you started 6.0 without the setting, the users who signed in or changed their password since then
have a new hash. The setting doesn't turn it back. They need a new password after you set it. This
query finds them:

```sql
SELECT USER_NAME FROM UP_PERSON_DIR WHERE ENCRPTD_PSWD LIKE '{pbkdf2%'
```

To go back to 5.17 with new hashes, you need a 5.17 release that can read the newer password hashes, and
the same support in the CAS server of its uPortal-start. Without it, the import of 5.17 takes a user file that
6.0 exported, but the user can't sign in with that hash. Keep the database backup from before the upgrade
if you may go back, or reset the passwords there.

**Encrypted property values.** Values in `ENC(...)` that you encrypted with jasypt and the key in
`UP_JASYPT_KEY` work as before. A value made with a random IV (`ivGeneratorClassName`), hexadecimal
output (`stringOutputType=hexadecimal`) or another algorithm can't be decrypted. uPortal 5 couldn't
read those either. The error now has the property's name.

The format of new values is a JWE with AES-256-GCM. The portal logs a warning with the names of the
properties that have the earlier format of jasypt. To replace such a value, do one of these:

* Take the secret out of the file. [Passwords and keys of the portal](sysadmin/secrets.md) says how to
  use an environment variable or a file for each secret, as Kubernetes, Docker and Amazon ECS give
  them. A directory for such files is new in 6.0.
* Encrypt the value again with AES-256-GCM. The same page has the command. Do this in `uPortal.properties`
  only. uPortal 5 can't read the new values, and neither can the bundled portlets, which read
  `global.properties` too.

**Soffits.** `uPortal-soffit-core` no longer brings jasypt. Add `org.jasypt:jasypt` to your build if
your own code uses it. The encryption of the tokens is new, see
[Tokens for soffits are encrypted with AES-256-GCM](#tokens-for-soffits-are-encrypted-with-aes-256-gcm).

**Your own `securityContext.xml`.** The bean `stringEncryptionService` has a new class name. In uPortal's
own file it now has only the property `password`, and encrypts with AES-256-GCM. Copy it from there. If
your code stores texts that it encrypted with this service, keep the inner bean and give it the new
class name. The properties `password`, `algorithm`, `provider` and `keyObtentionIterations` are the same, and the
format too:

| Before | 6.0 |
| --- | --- |
| `org.apereo.portal.security.JasyptPBEStringEncryptionServiceImpl` | `org.apereo.portal.security.PasswordBasedStringEncryptionService` |
| `org.jasypt.encryption.pbe.StandardPBEStringEncryptor` | `org.apereo.portal.soffit.service.PasswordBasedTextEncryptor` |

Other settings of jasypt, such as `ivGenerator`, `saltGenerator` and `stringOutputType`, have no
replacement. If your bean has one, the portal doesn't start, and the error has the setting's name.
Remove it. The service encrypts only passwords that the portal keeps in memory during a session, so
no stored value is lost, unless your own code stores texts that it encrypted with this service.
With only the property `password`, the service also reads the default format of uPortal 5. A cached password that
can't be decrypted isn't passed to portlets until the user signs in again.
Texts with a random IV or in hexadecimal can't be decrypted by 6.0. Decrypt them with uPortal 5
first.

**Your own code.** An `ILocalAccountDao` of your own needs `upgradePasswordHash` for the upgrade at
sign-in. Without it, old hashes remain.

**Empty passwords.** An account whose stored hash is the hash of an empty password can't sign in.
uPortal's own forms never stored one, but a script or an imported user file could. Set a
password for such an account, or remove its hash.

## Tokens for soffits are encrypted with AES-256-GCM

The portal sends a soffit signed tokens with the user, the preferences and the request, and encrypts
them. 6.0 does this with AES-256-GCM. The setting
`org.apereo.portal.soffit.jwt.encryptionPassword` stays, and so does the signature.

The bundled portlets don't read these tokens. The API of the notification portlet takes the ID token, which
is only signed and doesn't change.

**Before you upgrade the portal, check your soffits.** A soffit reads the tokens with the version of
`uPortal-soffit-renderer` that it was built with, and versions before 6.0 can't read the new ones.
Do one of these:

* Build your soffits with `uPortal-soffit-renderer` 6.0 first. They then read the tokens of 5.17 and
  of 6.0.
* Or put this in `uPortal.properties`, and remove it when all soffits have the new version:

  ```properties
  org.apereo.portal.soffit.jwt.encryptionFormat=uportal5
  ```

  The portal logs a warning at each start while it is set.

The portal and the soffits of 6.0 read both formats, whatever the setting is. When one that writes the new
format gets a token in the earlier one, it logs a warning, once after each start. A later major
release will read and write only the new format. If you set
`org.apereo.portal.soffit.jwt.encrypt=false`, nothing changes for you.

A token is a JWE (RFC 7516) with the algorithms `A256KW` and `A256GCM`, and has the signed token
in it. A soffit in another language can read it with a JOSE library. The key is 32 bytes of PBKDF2 with
HMAC-SHA-512, 220,000 iterations, the password in Unicode normal form C and UTF-8, and the salt
`org.apereo.portal/soffit-jwt`. The portal and each soffit make the key once, at the start. That takes
a fraction of a second. A token is up to about 200 bytes longer than before.

## PostgreSQL: events are text

uPortal 5.17 stores the data of an event (`UP_RAW_EVENTS.EVENT_DATA` and
`UP_ANALYTICS_EVENTS.EVENT_DATA`) as a large object on PostgreSQL, and keeps only its number (OID) in the
`text` column. 6.0 stores the text in the column. The copy tool reads the large objects of the 5.17
database and writes their text. A query of yours that reads these columns no longer needs `lo_get`.

Don't run `vacuumlo` against a 5.17 database, and stop scheduled maintenance that does. It doesn't count
references from `text` columns, so it deletes the data of all stored events: on a 5.17 test portal,
`vacuumlo -n` reported that it would remove all 720 large objects of one portal session.

On a 6.0 database you can run it. uPortal's own tables have no large objects there. The bundled
Notification and Simple Content portlets have some, but in columns of type `oid`, which `vacuumlo` counts.
If a portlet of your own has its tables in this database, check with `vacuumlo -n -v` first. It lists the
columns that it counts.

## A directory that doesn't answer is given up

The connections of `ldapContext.xml` have time limits, for an LDAP server that accepts a connection and
never answers. The connection pool tests its connections side by side. In a test with such a server and 20
users who signed in at once, the last one waited 13 seconds.

| Property | Before | Now |
| --- | --- | --- |
| `ldap.defaultLdapContext.connectTimeout` | no limit | 3000 ms |
| `ldap.defaultLdapContext.readTimeout`, for each answer | no limit | 5000 ms |
| `ldap.defaultLdapContext.pool.maxIdle` | 32 | 4 |

The first sign-in after the directory stops answering can wait twice, because the pool tests an idle
connection before it opens a new one. With the values above, that takes 8 to 10 seconds. When the time is
up, the user signs in without the attributes from the directory.

After such a failure the portal doesn't ask the directory for attributes for 10 seconds, and other users
don't wait for it. Then one request tries again. To change the time, set
`org.apereo.portal.persondir.pauseAfterFailureSeconds`. With `0`, every request asks.

A site whose directory takes longer than 5 seconds for an answer needs a higher `readTimeout` in
`uPortal.properties`, where `0` turns a limit off. SmartLDAP needs this too, if it uses
`defaultLdapContext` and lists many groups. Don't set `connectTimeout` to `0`, because Java also uses it
for the answer to the portal's own login (bind). Without it, a silent directory isn't given up. An `LdapContextSource`
of your own needs both timeouts in its `baseEnvironmentProperties`.

`defaultLdapContext` is now a `PooledContextSource` from `org.springframework.ldap.pool2`. The other
`ldap.defaultLdapContext.pool` properties keep their names and defaults.

**If your overlay has its own copy of the `ldapContext.xml` of 5.17, change it before you upgrade.** Its pool,
`org.springframework.ldap.pool`, needs `commons-pool` 1, which the web application no longer has. Copy these beans
of 6.0, the pool as well as the limits. With the limits alone, the last of the 20 users in the test would wait 147
seconds. If you have to keep the old pool, declare `commons-pool:commons-pool:1.6` in your overlay. Otherwise the
portal can't create the bean `defaultLdapContext`, and the log has this error:

```text
Failed to instantiate [org.springframework.ldap.pool.factory.PoolingContextSource]: No default constructor found
Caused by: java.lang.NoClassDefFoundError: org/apache/commons/pool/KeyedPoolableObjectFactory
```

## Your own attribute sources have a fixed order

If two of your attribute sources have the same attribute, the first one decides its value. They are asked in
the order in which your configuration defines them, or by their property `order`, lowest first. In 5.17 the
order could change at each start of the portal. Check that the source whose value should count comes first.

## The cookie check of `/Login` keeps the address

A browser without a session cookie goes from `/Login` to `/api/cookiecheck` and back. The query string of
`/Login` travels in the address of the check, and not in the session, which all tabs of a browser share.

The session attribute `COOKIE_CHECK_REFERER` and the constant
`RemoteCookieCheckFilter.REFERER_ATTRIBUTE` are gone. The check always returns to `/Login`, the only
address that `web.xml` maps the filter to. If your own `web.xml` maps it to other addresses, remove those
mappings.

## A CAS server that doesn't answer is given up

uPortal waits at most 5 seconds for a connection to the CAS server and 10 seconds for its answer, at a
sign-in and when it gets a proxy ticket for a portlet. After that the user gets the same error page as when CAS
refuses the connection, and can sign in again. A site whose CAS needs longer changes these in
`security.properties` or `uPortal.properties`, where `0` turns a limit off:

| Property | Default, in milliseconds |
| --- | --- |
| `cas.ticketValidationFilter.ticketValidator.connectTimeout` | 5000 |
| `cas.ticketValidationFilter.ticketValidator.readTimeout` | 10000 |

An overlay with its own `securityContext.xml` has no limits until it copies the bean
`casConnectionFactory` and the properties `URLConnectionFactory` and `proxyRetriever` of the ticket
validator. The older ClearPass support (`PasswordCachingCasAssertionSecurityContext`) has no limits.

## Portlets get less extra time after a restart

After a restart, a portlet gets a multiple of its timeout for its first executions, because it can be slow to
start. The multiple is now 5 and was 20 in 5.x. With a timeout of 5 seconds, that makes 25 seconds in place
of 100. The first execution
that times out also ends the extra time of its portlet until the next restart, and later requests wait for the
normal timeout. Requests that already wait for the portlet at that moment keep the extra time.

`org.apereo.portal.portlet.extendedTimeoutExecutions` is the exact number of these executions: `5` is 5
executions, where 5.x counted 6, and `0` switches the extra time off.

If a portlet shows an error after a restart because it calls a slow system when it starts, give it a
longer timeout in its definition. For the old extra time for all portlets, set
`org.apereo.portal.portlet.extendedTimeoutMultiplier=20` in `uPortal.properties`.

## uPortal-start signs users in locally; CAS is opt-in

uPortal-start no longer deploys a CAS 3.6 server (`overlays/cas`) into the portal's Tomcat.
CAS 3.6 is end of life, runs on Spring 3.2 and the javax Servlet API, and cannot follow the
portal to Tomcat 11. A portal built from uPortal-start now signs users in with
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

**Permission changes take effect at once on the node that makes them, and on the other nodes as
soon as the removal arrives.** Each node caches its permission decisions in
`AuthorizationImpl.PRINCIPAL_HAS_PERMISSION` (180 s) and
`AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT` (300 s). uPortal 6.0 clears both caches
whenever a permission is added, removed or updated, and the other nodes clear theirs too. Each
permission change now costs a round of fresh permission checks, on every node.

An answer from before a permission change isn't used after it. This applies at once on the node that
made the change. The removal is sent to the other nodes asynchronously, and it applies there as soon
as it arrives.

The new cache `org.apereo.portal.security.provider.DecisionCacheMarker` has one entry, a random
marker. A check reads the marker first, and caches its result together with it. The result is used
while that marker is in the cache. When a permission changes, the node removes its marker and sends
the removal to the others. A node that removed the marker reads the permissions from the database
again. It doesn't use a result that a check started before the change and caches later.

The cached answers are also refreshed after an import of permissions and after a user is removed. If
you have your own copy of `importExportContext.xml`, take over the class `PermissionImporter` and its
`authorizationService` property for the beans `permissionSet31Importer`, `permissionSet50Importer`
and `permission26Importer`. Code of your own that writes to `UP_PERMISSION` without
`IAuthorizationService` has to call its new method `forgetPermissionDecisions()`. An importer of your
own can take the bean `authorizationService` as a property for that. The method's default does
nothing. An `IAuthorizationService` of your own that caches permissions needs its own
version of it, and one that wraps uPortal's has to pass the call on.

**Changes of group members take effect at once too.** When members are added to a local group or
removed from it, or a local group is deleted, the cached permission answers are refreshed in the same
way, on every node. Each change of a group now costs a
round of fresh permission checks. PAGS, LDAP and Grouper groups aren't covered: their changes apply
when the caches expire, as before. Code of your own can listen for `GroupMembersChangedEvent`, which
comes once for each change.

One case remains in a cluster. A node can read the groups of a person just
before another node changes them, and cache them just after the removal came. The caches are filled
from each other, and their times add up: 300 s and 300 s for the groups, 300 s and 180 s for the
answers. The old answer can stay for up to 1080 s (18 minutes) on that node, and up to 300 s longer
for each group between the person and the group with the permission.

**A group file changes only the group with exactly its name.** MariaDB, MySQL and SQL Server ignore case
by default. There, the import refuses a file for `students` when the database has only `Students`, with
both names in the message. If the database has both groups, a file
changes its own one, and the export writes a file for each. A member group (`<group>`) needs its exact
name too, so correct files that name it in other case. Where the database tells the names apart, nothing
changes.

**An export writes the key of a group that an import can't find by its name.** For a group from Grouper the
name is the display name, which Grouper doesn't look groups up by, so
the file has the key, such as `grouper.test:lab`. The files of portlets, permissions and group
memberships can all have such a key in place of a name. Local groups always have their name in the file, because
their key is a number of one database. Old files work as before.

**A search for a group shows a change at once.** The cached results of searches are removed whenever a
group is saved, imported or deleted. A script of your own that writes to `UP_GROUP` has to call
`RDBMEntityGroupStore.forgetSearches()` after its commit. The cache
`org.apereo.portal.groups.RDBMEntityGroupStore.search` sends its removals to the other nodes.

An import from the command line runs in its own JVM. With
`org.apereo.portal.cache.cluster.enabled=false` a running portal isn't told about it, so restart the
portal after you import permissions. With clustering on, the import sends its removals to the running
nodes, if it uses the same database. With the transport `jgroups` it also has to reach their JGroups
ports.

The marker's cache has no time to live. When the marker goes, every permission decision and
permission set is computed again. In your own properties, don't give it one, and keep
`cluster=removals`. Without the removals the other nodes keep their old permissions until the entries
expire.

After a permission change, each node reads the permission set of each principal again when it is
next needed. uPortal 5 read only those of the principals in the change.

**Portal events are written from the start.** A node queues its portal events in memory and flushes
the queue from its start, on its own scheduler. Its other scheduled tasks start after 120 s. The events
of a node's first minutes are then in the database when another node's aggregator comes to their time.
The new setting
`org.apereo.portal.events.handlers.db.PortalEventDaoQueuingEventHandler.flushInitialDelay`
(default `PT0S`) sets when the first flush runs. Keep it well under
`org.apereo.portal.events.aggr.PortalRawEventsAggregatorImpl.aggregationDelay` (default `PT30S`).

The next three points are about the transport `jgroups`. [Use JGroups in place of the
database](#use-jgroups-in-place-of-the-database) says how to set it up.

**A starting node keeps trying to join the cluster.** It waits 1 s for each answer, and gives up after
about 8 s (`join_timeout` and `max_join_attempts` of `pbcast.GMS` in `jgroups.xml`). A node without an answer
forms a cluster of its own until JGroups merges the two. Until then the two don't get each other's cache
removals. A portal with one server that restarts after a crash also waits these 8 s, because its old row
is still in the table. A clean shutdown removes the row, and the restarted server then starts at once.

**Servers that start together form one cluster.** Each writes its row in the table `UP_JGROUPS_SERVER`
and waits half a second for those of the others. Then one of them starts the cluster.

**Caches are emptied when a split heals.** Servers split by the network, or by a server that failed
to join, drop each other's cache invalidations, and JGroups doesn't resend them when the two sides merge
again. In 6.0 each server empties its caches when the two sides merge, and logs an INFO line. It leaves
alone the caches with `keep-on-clear-all` in `cache-regions.properties`, such as the lock objects, Hibernate's
update timestamps and the ids of ended sign-ins. A server also empties its caches when it finds that
another server's removals were lost, as when it missed some while it joined. The servers read the
entries again from the database, which costs a short burst of load right after the heal. A
server that joins, or that ends in order, clears nothing. When a server goes without an orderly end, the
others empty their caches, because its last removals may be lost.

The setting `org.apereo.portal.cache.clearCachesOnMerge` (default `true`) switches this off for a
merge only.

## Load balancers can ask whether a server is ready

`/health-check` answers 200 as soon as its servlet runs, also without a database. It works as before,
and there are two more addresses. Neither starts a session.

| Address | Answer | Use it for |
| --- | --- | --- |
| `/health-check/ready` | 200 when the server can serve a signed-in user, else 503 and what it waits for: `database`, `cluster`, `warm-up` or `stop` | the load balancer's check, and the readiness probe of Kubernetes |
| `/health-check/live` | 200 while the portal answers at all | the liveness probe. A failure means that a restart helps, so it leaves the database out |

The first request for `/health-check/ready` starts a warm-up. The server loads its own guest page ten
times before it is ready. A server that nobody asks doesn't do it. You can also give it an account
to sign in with:

```properties
org.apereo.portal.warmup.userName=warmup
org.apereo.portal.warmup.password=...
```

Use an account without rights of its own that can sign in with `/Login` and a password.

In the portal's statistics, each start with a warm-up counts as the visit of one guest who opens
ten pages, and as three sign-ins of the account. Its sessions end with it. What a new server's first users wait for, with all bundled
portlets, on PostgreSQL 18:

| Processors | First guest page, without and with the warm-up | First sign-in, without and with it | Time until ready, without and with it |
| --- | --- | --- | --- |
| 4 | 2.4 s, 0.1 s | 1.7 s, 0.6 s | 25 s, 32 s |
| 2 | 3.7 s, 0.1 s | 3.2 s, 0.7 s | 43 s, 54 s |
| 1 | 7.4 s, 0.2 s | 7.3 s, 1.0 s | 85 s, 103 s |

`org.apereo.portal.warmup.enabled=false` switches it off. The server gets ready without a complete
warm-up in these cases, and logs a warning:

* A page or the sign-in fails.
* The warm-up takes longer than `org.apereo.portal.warmup.maxDuration`, two minutes by default.
* The first question came in on an HTTPS or AJP port. The server requests its pages over plain HTTP, from
  the port where it was asked. Let the load balancer ask on an HTTP port.

Before you stop a server, create the file `uportal-is-stopping` in Tomcat's `temp` directory
(`org.apereo.portal.readiness.stopFile` sets another one) and wait until the load balancer has asked
again. `/health-check/ready` then answers 503, and users go to another server while this one still
answers. uPortal-start's `docs/several-instances.md` has settings for Kubernetes, which were tested, and
for Amazon ECS, which weren't.

## A portlet's new category shows at once

The portal caches the groups that a portlet or another member belongs to. uPortal 6.0 removes those
entries with each change of the groups, on every node. A published portlet shows its new category at
once.

On a cluster, both caches of the group store now send their removals. Keep `cluster=removals` on them:

* `org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntity`
* `org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntityGroup`

## Users without person attributes can sign in

A user whom LDAP or another security provider accepts, but whom no attribute source knows, is signed
in, with no attributes beyond the ones that the security provider gives. In 5.x such a user stayed a
guest. If your site relied on that to keep someone out, refuse the user in the security provider.

## Deep links and failed logins with local login

The new setting `login.refUrlEncoder` (in `security.properties`) says how uPortal sends a guest
who opens a page that needs a login, such as `/uPortal/p/user-administration`, to the Sign In URL
(`org.apereo.portal.channels.CLogin.CasLoginUrl`):

* `cas`, the default, works as in 5.x: the page is encoded into the CAS `service` URL.
* `local`: the Sign In URL is the portal's own login form, such as `${portal.context}/p/login`.
  The page goes in a `refUrl` parameter and the form posts it to `/Login`, which opens the page
  after signing in. A wrong user name or password returns to the form, which shows "Invalid
  username or password" at once.

A portal that signs users in with uPortal's login form sets `login.refUrlEncoder=local`. If its
Sign In URL ends in a query parameter such as `?refUrl=`, for the CAS encoding of 5.x, remove that
suffix. An unknown value of the setting stops the portal at startup.

`LocalLoginRefUrlEncoder` now appends the page to its `loginUrl` (the Sign In URL) instead of
always sending guests to `/Login`. If you wired it in your own Spring files, set `loginUrl`, or
use `login.refUrlEncoder=local` instead.

## Users can sign in with their name in another case

MariaDB, MySQL and SQL Server find the local account `student` for `Student`. In 6.0 a user can sign in
with that spelling, and the session has the name of the account. On PostgreSQL, Oracle and
HSQLDB the case has to match.

Depending on its collation, such a database also finds the account for a name with other accents or
with spaces at the end. The session has the name of the account then too.

In 6.0, groups and permissions that name a user in another case than the account don't apply to that
user. Check yours before the upgrade, and write them with the name of the account.

A sign-in with `REMOTE_USER` in another case than the local account still fails on these databases.
Have the web server or the identity provider send the name as the account has it.

## Requests sent just before a sign-in

A sign-in ends the browser's session and starts a new one. Requests that the page sent before
the answer to the sign-in arrived still have the old session id. If such a request got a session of
its own, its cookie would race with the one from the sign-in.

The sign-in records the id it replaced for 10 seconds. A request with that id gets one of
these answers, without a new session:

* A page load (a `GET` that accepts HTML), such as one from a second tab, is sent once to the
  same URL. The browser loads the page again with the cookie from the sign-in. If it comes back before
  that cookie has arrived, it gets a small page with status 200 that loads the same address again after a
  second, up to two times, without the part after a `#`. After that the page load gets 409, so it can't
  repeat for ever. The cookie `org.apereo.portal.SESSION_REPLACED_RETRY` counts these tries for the same
  10 seconds.
* A script's `GET` that accepts HTML is sent once to the same URL too, and gets 409 the second time.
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

## A sign-out while a page is being served leads to the portal home

A sign-out in one tab ends the session its other tabs share. A page request already running
on that session goes to the portal home, where a request
made just after the sign-out goes. A GET and a POST are both redirected; after a POST the
browser then loads the home page with a GET.

The redirect is the filter `signOutDuringRenderFilter` in uPortal's `web.xml`, mapped on
`RenderingDispatcherServlet` directly before `urlCanonicalizingFilter`, so it wraps both the
canonicalization and the render. If your overlay replaces `web.xml`, add the filter there too.

If the browser already has the first part of the page when the session ends, a redirect is no longer
possible. The page then ends without the portlets that had not finished.

With sessions in Redis (`uPortal-session`), each request loads the session separately, so a
sign-out that arrives on another request or server isn't seen while this one runs, and the
page there can answer 500.

## Spring Security uses the defaults of version 7

uPortal runs Spring Security 7 with its defaults. Check these
points if you changed `securityContext.xml`, or if your overlay has filters or controllers of its
own:

* **Your own `securityContext.xml`.** Take over the attributes of `<security:http>`, the elements
  in it, and the beans `securityContextRepository`, `requestCache` and `csrfTokenRequestHandler`.
  `portalPreAuthenticationFilter` needs the `securityContextRepository` property, because
  sign-in and sign-out change the saved context through it.
* **A filter or controller that signs a user in** must save the security context itself, with
  `saveContext` of the `securityContextRepository` bean. Before, Spring Security saved a changed
  context at the end of each request. A filter that adds a user to a running session must also
  change the session's id, because `SessionManagementFilter` is gone.
* **URL rules.** An `<security:intercept-url>` needs an `access` attribute. A URL without a rule
  is refused to users who aren't signed in, so keep the rule for `**` with `permitAll` last. The
  rules also apply to forwards, includes and error pages when the filter chain runs for them.
  Patterns match as they do in Spring MVC.
* **Method annotations.** `<security:method-security>` replaces
  `<security:global-method-security>`. The portal's `hasPermission` works as before.
* **The CSRF token's text** is 96 characters long and is another one on each page. Code that
  compares two texts of the token, or that expects a UUID, has to change. Read the token from the
  page or from the `_csrf` request attribute, not from the session: the text in the session is
  refused.
* **Portlet resource URLs** hold the CSRF token, so they are now different on each page. A browser
  can't reuse the answer it got for a resource URL of an earlier page.
* **Requests without a session.** Spring Security makes a CSRF token, and a session to store it, only
  when the token is read. The answer to a guest's
  `/health-check` has no `JSESSIONID` cookie any more. A check that expects the
  cookie has to change.
* **Your own rendering pipeline.** The theme gets a placeholder in its `CSRF_TOKEN` parameter.
  `csrfTokenIncorporationComponent`, right after `themeCachingComponent`, replaces it with the
  token. A theme that writes the parameter into the page doesn't have to change.

## Unsafe requests to `/api` need the CSRF token

In 6.0 every POST, PUT, PATCH and DELETE needs Spring Security's CSRF token, including these
addresses of the API: `/api/v6-0/`, `/api/layout`, `/api/marketplace/{fname}/rating/{rating}`,
`/api/portlet-list`, `/api/v4-3/pags/{group}.json`, `/api/import`, `/api/entity/{type}/{id}`,
`/api/deletePermission`, `/api/updatePermission`, `/api/v5-4/caches` and `/api/analytics`. Without a
valid token they answer HTTP 403.

A client sends the token in the `X-CSRF-TOKEN` header, or as a `_csrf` request parameter. Every
Respondr page has the session's token in `<meta name="_csrf">` and the header name in
`<meta name="_csrf_header">`. Scripts on the page get both with `up.csrfHeaders()` from
`modern-util.js`. A client outside the page reads the meta tags of a portal page that it loaded
with the same session. The token changes when the session does, at login and logout. Its text is
another one on each page, and each text of a session's token works until that session ends.

These requests don't need the CSRF token:

* requests with an `Authorization: Bearer` header, such as the ID token from
  `/api/v5-1/userinfo`;
* `/api/v5-5/oauth/token` and `/api/v5-1/userinfo`;
* `/Login` and `/Logout`.

`/api/updatePermission` takes POST. A GET of it gets HTTP 404.

Customizations that call these endpoints with the session cookie must send the header. The
archived projects uPortal-home and uportal-app-framework don't send a CSRF token, so their layout
calls (uPortal-home's `addPortlet`, `removeByFName` and `movePortletAjax` with `useOldLayout`
on), Marketplace rating (`saveRating`), skin (`chooseSkin`) and add-to-home calls fail against
6.0. Adopters still running them must change their own copies to send the token or a Bearer
token, or stop using those calls.

## Messages and validators of the account forms

The account forms have these messages: "Passwords must match" for a confirmation that differs,
"Username is already in use" for a user name that is taken, and "Please enter a username" for a blank
one. The form refuses the input in each case.

The Self Edit Account form is gone
([Password Management is a web component](#password-management-is-a-web-component)), so a site's
overlay of `self-edit-account/editLocalAccount.jsp` has no effect. User Administration is
[an admin page](#user-administration-is-an-admin-page) with checks of its own, so the class
`PersonFormValidator` is gone, with its beans `personValidator` and `accountFormValidator`.

## Self Edit Account asks for the current password

The Self Edit Account form has a "Current Password" field, and the portal saves a new
password only when that field holds the user's password. If it is empty, the form shows "Please
enter your current password". If it is wrong, it shows "Provided password does not match the current
account password". Saving changed attributes without a new password doesn't need it. User
Administration, where an administrator sets other users' passwords, does not ask for one.

The form is the `<up-self-edit-account>` web component, and `PUT /api/v6-0/account` makes the check.
A site with its own message bundles can translate the new key `please.enter.current.password`.

## The lifetime of password reset links

The link in a Forgot Password email works until it is used, a new one replaces it or its time is
over. Forgot Password stores when it issued the token, in the local
account's `loginTokenIssued` attribute, and the link works for
`org.apereo.portal.portlets.account.resetTokenLifetime` after that. The setting is an ISO-8601
duration in `portal.properties` and defaults to `PT1H` (one hour). A value that is zero, negative
or not a duration stops the portal at startup.

An older link shows "Invalid password reset URL" with "This password reset URL has expired. Send a
new email to get a new one." and the link to send one. For a link that was sent before the upgrade, ask
for a new one.

`UserAccountHelper.issueLoginToken(account)` sets both attributes; the `forgot-password` flow
calls it through `requestPasswordReset`. A site with its own flow that sets `loginToken` directly should call it instead, or its
links expire at once. A site with its own message bundles can translate the new key
`password.reset.url.expired`.

## Forgot Password has a new page and new messages

After the form, Forgot Password shows the page "Check your email": "If that user name has a local
account with an email address, reset instructions were sent. Contact the help desk if nothing
arrives."

The portal doesn't send an email for an unknown user name or an account without an email
address. A send that fails is logged at ERROR by `UserAccountHelper`, with the
account name and without the link. Administrators who watch the log for those lines can help
users who report that nothing arrived. An account without an email address is logged at WARN.

`EmailPasswordResetNotificationImpl` now throws a `MailSendException` when it can't send, and Tenant
Manager's report then says "Unable to send tenant admin email". That
failure is logged at ERROR by `ResetPasswordTenantOperationsListener`, with the fname of the tenant. If your
code calls it or `UserAccountHelper.sendLoginToken`, catch the exception. An `IPasswordResetNotification`
of your own should throw one too.

The flow now calls `UserAccountHelper.requestPasswordReset(request, userName)`. A site that
overrides `forgot-password.xml` or `sendTokenSuccess.jsp` should take the new versions. The keys
`reset.email.sent` and `password.reset.instructions.have.been.sent.to.your.email.address` are
gone from every bundle. Their replacements are
`password.reset.requested` and `password.reset.requested.instructions`, in English only for now.

## Respondr fixes for the accessibility checks

Respondr and the portlets in uPortal have these changes for the accessibility check (axe-core, WCAG
2.1 A and AA) of the portal's key pages:

* Cards and title bars of the uPortal portlets and of Respondr's portlet chrome don't have the
  attributes `role="section"` and `role="sectionhead"` any more, which are abstract ARIA roles. A skin
  or script that selects on `[role="section"]` or
  `[role="sectionhead"]` must select on the classes instead, such as `.portlet` and
  `.portlet-titlebar`.
* `#portalNavigation` and each region portlet's `section` don't have `aria-selected="false"` any more.
* Links in paragraphs and in the footer regions are underlined. In 5.x they were underlined only on
  hover. To keep the old look, a skin overrides
  `p a` and `footer a` in Respondr's `tags.css` (the colour must then give a contrast of at
  least 3:1 with the text around it).
* The Permissions search inputs and the Portlet Manager's State and Category filters have
  accessible names.
* `header.css` hides the text of the header's search button only visually (`.visually-hidden` in place
  of `display: none`), so the button's name is the `search.submit` message. The button looks
  the same.

## Tomcat's error pages show only the status

uPortal-start's `etc/tomcat/conf/server.xml` now puts an `ErrorReportValve` on the Host with
`showReport="false"` and `showServerInfo="false"`. Tomcat writes its own error page when no
webapp's `error-page` answers: a 404 in uPortal (whose `web.xml` maps only 500) or outside every
webapp, a request the connector rejects (such as an invalid percent-encoding), and an exception in
a webapp without an `error-page`. The title and heading of these pages give only the status code and its
reason phrase.
Tomcat's logs still record the cause. The connector sends no `Server` header unless its `server`
attribute is set, and uPortal-start doesn't set it.

A portal that keeps its own `server.xml` adds the same valve inside its `<Host>`. Monitoring that
read the message text of these pages has to read the status code instead. uPortal-start
`tests/api/error-pages.spec.ts` checks one page of each kind.

## Tomcat's documentation, examples and ROOT page are gone

uPortal-start's `tomcatConfig` (which `tomcatInstall` runs) now deletes Tomcat's `docs`,
`examples` and `ROOT` webapps, and installs `etc/tomcat/webapps/ROOT`, which only redirects `/`
to `/uPortal/`. `/docs/` and `/examples/` now
answer 404. A portal whose context path is not `/uPortal` changes the target in
`etc/tomcat/webapps/ROOT/index.jsp`.

The `manager` and `host-manager` webapps stay. They have no users by default, so they answer 401.
A site that uses them must add a user with the `manager-gui` or `admin-gui` role to
`conf/tomcat-users.xml`. A site that doesn't can delete `webapps/manager` and
`webapps/host-manager` from its Tomcat. uPortal-start `tests/api/tomcat-webapps.spec.ts` checks
the redirect and that the documentation and examples are gone.

## Respondr's tab bar, header and phone menu fit their boxes

Bootstrap's `.row > *` and `.container-fluid` set `width: 100%`. Respondr's skin sets the widths of the
header, phone menu and tab bar itself. The layout checks at standard screen sizes (uPortal-start
`tests/layout`) cover them:

* Below 576 pixels, the menu button is a small button on the left, with the user links on
  the same row.
* Below 576 pixels, the tabs of the open menu stack in a 270-pixel sidebar, the width that the
  page moves over.
* From 576 pixels, the tab bar starts with the first tab, so all tabs sit 4 pixels further
  right than before.

A portlet in the pre-content region that floats its content, such as the quickstart's feedback
link, has the height of that content. Skins that copy Respondr's
`navigation.css`, `header.css` or `regions.css` need the same changes.

## Entity keys (typeAndIdHash) spell out every character

`typeAndIdHash`, the key that `/api/entities.json`, `/api/entities/{type}/{id}.json` and
`/api/permissions/principals.json` return for each group and person, keeps the letters A to Z and
a to z and the digits as they are. It now writes every other character, `_` included, as `_`, the
character's code point in hexadecimal, and `_`. Compare:

| Group or person | 5.x | 6.0 |
| --- | --- | --- |
| group `pags.Authenticated Users` | `group_pags__Authenticated__Users` | `group_pags_2e_Authenticated_20_Users` |
| person `admin-lo` | `person_admin__lo` | `person_admin_2d_lo` |

Portlet Administration has this key in the `name` of the permission checkboxes. A script or test that
finds a checkbox by its name needs the new form.

The key isn't stored. A script or skin that builds a key itself from a group or person id, or
that compares keys it saved from 5.x, must use the new form. Code that only passes on the key the
API returned keeps working.

## The connection pool is Tomcat JDBC 11

The pools `PortalDb`, `RawEventsDb` and `AggrEventsDb` use Tomcat JDBC 11.0.30 in place of 7.0.37. All
`tomcat.jdbc.pool.*` settings and the names in JMX stay. What is different:

* A returned connection has its transaction rolled back, because uPortal sets `rollbackOnReturn` to true.
  The next user gets it with the auto-commit, isolation, read-only and catalog that it had when it was new.
  Before, they got what the user before them left, with any uncommitted changes. Code that takes a
  connection from the pool itself has to commit before it closes it.
* The interceptor `ConnectionState` restores the settings. Keep it if you set
  `tomcat.jdbc.pool.basePooledDataSource.jdbcInterceptors` yourself.
* `StatementFinalizer(trace=true)` now works. It records a stack trace for each statement and logs the
  ones that weren't closed. uPortal's default no longer has `trace=true`. If you set the interceptors
  yourself, take it out unless you look for such statements, and write `SlowQueryReport(logFailed=true)` to
  keep the log lines of failed queries.
* A connection older than `maxAge`, one hour in uPortal's settings, is replaced by a new one when it is
  returned, while it is idle, and before somebody gets it. Version 7 only closed it when it was returned.
  So a call that takes or closes a connection can sometimes take as long as a login to the database.
* A `ResultSet` from the pool is a proxy, as a `Statement` was before. Code that needs the class of the
  JDBC driver calls `unwrap` in place of a cast.

The library's own default of `validationInterval` went from 30 seconds to 3. uPortal sets 30 seconds, and
the settings above, in `datasourceContext.xml`. If you have a copy of that file, or pools of your own that
test their connections, set `validationInterval` to `30000` and `rollbackOnReturn` to `true` there, and
use the `jdbcInterceptors` of uPortal's file.

If your own Spring XML has the class `org.jasig.portlet.utils.jdbc.TomcatDataSourceFactory`, use
`org.apereo.portal.jdbc.TomcatDataSourceFactory`. The old name still works and logs a
warning, but not with the property `delayedValidationQueryResolver`. Java code that asks for a bean of the
old class doesn't get uPortal's own pools, which have the new one. Use `javax.sql.DataSource` there.

JMX has more beans than before: two for each open connection, besides the one of each pool.

## Size the database's connection limit

uPortal's three pools (`PortalDb`, `RawEventsDb`, `AggrEventsDb`) can each open 100 connections,
and the bundled portlets open their own pools on top. Together they can need more than PostgreSQL's
default `max_connections` of 100. The web application that asks last then fails with "too many
clients". With 16 people using a portal at once they opened 48.

A page no longer keeps a connection of `PortalDb` open while its portlets render. Hibernate gives it back
after each transaction, and after each read outside of one. That lowers the peak (see the measurements).
Code of your own notices it in one case: a `PortalDb` transaction manager with Spring's own
`HibernateJpaDialect` refuses a transaction that sets an isolation level. Use the portal's
`transactionManager`, or `org.apereo.portal.jpa.ReleasingHibernateJpaDialect`.

Hibernate logs the warning HHH008193 at each start, that overriding `hibernate.transaction.coordinator_class` is
dangerous. That is expected. The setting keeps a connection while a query still reads its rows.

A DAO of your own that finds an entity by `KeyType.NATURAL` through Hibernate's `Session`, outside a transaction,
keeps the connection until the next query of the request. Use `createNaturalIdQuery` or `loadAndRelease` of
`BasePortalJpaDao`.

Set PostgreSQL's `max_connections` to at least 150, or size it from your own peak. uPortal-start
`docs/connection-budget.md` lists every pool, the measurements, and how to read your peak from the
pools' JMX beans (`uPortal:section=DataSource,name=PortalDb`) or from `pg_stat_activity`.

## A bearer token is for one request

The portal handles a request with a bearer token and no signed-in session as a request of the
token's user, for that request only. The session of a guest stays as it is, and the answer to an API
request doesn't set a session cookie. If the session has a signed-in user, that user sent the
request.

An ID token that the portal issues in a session ends with it, by a sign-out or a timeout. It has the
claim `sid` with the id of the sign-in, which is a random value of its own. When the session ends,
the portal refuses tokens with this id, and sends the id to the other servers of the cluster.

* **A client that calls the API with a token** sends the token with each request.
* **A client that gets a new ID token with its token** gets one of the same session.
* The ids of ended sign-ins are in the cache region
  `org.apereo.portal.security.oauth.SignIns.ended` for a day. If you change its `ttl`
  ([Change a cache](#change-a-cache)), keep it longer than the lifetime of an ID token
  (`org.apereo.portal.security.oauth.IdTokenFactory.timeoutSeconds`, five minutes by default). Empty
  All Caches in the Cache Manager and `DELETE /api/v5-4/caches` keep this region and the others with
  `keep-on-clear-all`.
* **If you have a `cache-regions.properties` of your own**, add the region to it. The portal doesn't
  start without it.
* You don't have to change a `web.xml` or `securityContext.xml` of your own.

## A short Soffit signing key stops the portal at startup

uPortal 6.0 uses jjwt 0.13. The portal now builds the signing key from
`org.apereo.portal.soffit.jwt.signatureKey` when it starts. A key that decodes from Base64 to
fewer than 32 bytes stops the startup, with a message that gives the property. The default key and uPortal-start's
settings are long enough. If you set your own key, check its length before the upgrade.

## Respondr reads right to left in Arabic, Hebrew, Persian and Urdu

When the user's locale is written right to left, Respondr now mirrors the page: the header, the
tab bar, the columns, the portlet title bars and the phone menu start on the right, and text is
aligned to the right. 5.x laid these pages out left to right. Web components on the page already
follow the locale.

* The `<html>` element has `dir="rtl"` next to `lang`. Themes get the direction as the
  `USER_DIR` stylesheet parameter (`rtl` or `ltr`), from the same locale as `USER_LANG`. A
  locale is right to left when its language is Arabic, Hebrew, Persian, Urdu, Pashto, Sindhi,
  Uyghur, Yiddish, Dhivehi or Central Kurdish, or when its script subtag is a right-to-left
  script such as `Arab` or `Hebr` (`pa-Arab`).
* Bootstrap's CSS and uPortal's own have logical properties. `defaultSkin-rtl.css` is a copy of
  `defaultSkin.css`. For a right-to-left locale the Dynamic Respondr Skin portlet links that
  file instead of `defaultSkin.css`. Left-to-right pages are unchanged.
* In a right-to-left page, icons that point along the line (arrows, chevrons, angles, carets,
  sign in and sign out) are mirrored.

A skin made with uPortal-start's `skinGenerate` or `skinConvertLess` has a file `<skinName>-rtl.css`
too, which loads the same `skin.css`. In your own rules, write properties such as `margin-inline-start`
in place of `margin-left`, and they fit both directions.

To offer a right-to-left language, add its locale to `portal_locales` and a message bundle for
it, as for any language.

## A deleted portlet takes only its own place out of a layout

When a portlet is deleted from the portal, the next save of a user's layout drops the layout node
that placed it, and only that node. The other portlets in that column stay, and so do the
user's position directives there. Nodes that are already missing from a stored layout don't come back
with the upgrade.

## All profiles of a user have the user's layout

A user has one layout, also with several profiles, such as one for desktops and one for phones. uPortal 5
stored it only for the profile in which the user changed something first.

Every profile shows the user's layout, and that includes profiles that uPortal 5 left without it. You don't
have to do anything. A user who only saw the default layout on the phone sees their own tabs there after the
upgrade. The upgrade doesn't bring back layouts that were replaced before it.

* **A layout that was reset in uPortal 5 can come back.** Reset My Layout in 5.17 took the layout only from
  the "default" profile. If the user had another profile with the layout and didn't change anything after the
  reset, the "default" profile has the old layout again. In the database, a profile that never got the
  layout looks the same, so uPortal can't tell them apart. This query finds the users with either:

  ```sql
  SELECT U.USER_NAME FROM UP_USER U, UP_USER_PROFILE P, UP_USER_PROFILE O
  WHERE P.USER_ID = U.USER_ID AND P.PROFILE_FNAME = 'default' AND COALESCE(P.LAYOUT_ID, 0) = 0
  AND O.USER_ID = U.USER_ID AND O.LAYOUT_ID <> 0;
  ```

  Check the owners of fragments before the first start, because everybody in the audience sees their layout.
  To keep a reset, set `LAYOUT_ID` to 0 in all profiles of that user. Reset My Layout in 6.0 does that.
* **Sessions that are open side by side still replace each other's changes**, also with different
  profiles. The layout of the later save stays.

`IUserLayoutHelper.resetUserLayout`, which your own code or flow may call, resets the layout for every
profile now, because they share it. It still deletes the theme and structure preferences of the "default" profile
alone.

## Portlets moved out of a removed column

A user can move a fragment's portlet to another column and later remove the column that it came from.
The portlet stays where the user put it, and so does a portlet or a column that was moved to
another tab, when its original tab is removed. A portlet that the fragment's owner later removes, or
locks in its original column, still goes for the user too. If such a portlet is already missing from a
user's layout before the upgrade, it usually doesn't come back, because the record of the move is
missing too.

## Layout exports keep the preferences of a user's own portlets

A user's exported layout (`*.layout.xml`) has a `preferences` element with the portlet
preferences of the portlets on the layout. It lists the portlets that came from a fragment and those on
the user's own tabs, and the import restores both. Files exported from 5.17 have only the preferences of
the portlets from fragments. An import of such a file can delete the stored preferences of the user's own
portlets.

A portlet that isn't on the layout, such as one the user opened by its address, can have preferences
too. An export leaves them out with a warning, and an import keeps the stored ones.

## The import of a user replaces all attributes

The import of a `*.user.xml` file now removes the attributes of the user's local account that the file
doesn't have. The export writes all of them, so the import of an export restores the account. This also
counts for groups and audiences of fragments that depend on such an attribute. The import compares names
with their case, so `telephonenumber` in the file replaces a stored `telephoneNumber`.

This includes attributes that users set in Password Management, such as a phone number. If you import the
files of existing users again, such as those in your `data` directory, export these users first and copy what
you want to keep into your files. A file with a password and no attributes removes all of them. As before, a
file with neither removes the account, also when it is the export of an account that has neither.

The date of the last password change goes too, if the file has none. A link for a new password that a user
hasn't used yet stops working, unless the file has the `loginToken` and `loginTokenIssued` of the account.

Users who are signed in keep their old attributes in their session until they sign in again. Elsewhere, such
as in the membership of a PAGS group, the old attributes can count for about 20 more minutes.

Tenant Manager imports the contact's account from `tenant-admin.user.xml` when you add a tenant and when you
update one. If the contact already has an account, attributes that this file doesn't have go too.

## Older and unknown elements in data files

A `<permission>` file of uPortal 2.6 needs the principal type of uPortal 5 in
5.17. In 6.0 it also works with the older name that 2.6 wrote, such as `org.jasig.portal.groups.IEntityGroup`.

The members in a group or membership file are `literal`, `channel` and `group` elements. The import now
stops at any other element and names it.

## Your own `.crn` scripts

uPortal no longer runs Cernunnos scripts (`.crn`). Java classes import and export the same data, and read
SmartLDAP groups. You don't have to change your data files. The path of a script in their `script`
attribute is only the name of the format now, and all formats that 5.17 could import still work. You can
skip this section if your overlay has no `.crn` files and no bean of the class `CernunnosDataImporter` or
`CernunnosDataExporter`.

In every case, check whether your overlay has its own copy of the `ldapContext.xml` of 5.17. Its LDAP pool needs
`commons-pool` 1, which left together with Cernunnos. Take [the pool of
6.0](#a-directory-that-doesnt-answer-is-given-up) or declare `commons-pool:commons-pool:1.6`. Without either, the
portal can't create the pool: `NoClassDefFoundError: org/apache/commons/pool/KeyedPoolableObjectFactory`.

* **A changed copy of one of uPortal's scripts** has no effect any more, and nothing warns about it.
  Remove it, and declare the bean of `importExportContext.xml` with a class of your own instead.
* **A changed copy of `org/apereo/portal/groups/smartldap/init.crn`** has no effect either. Remove it, and
  use the properties of the bean `smartLdapGroupStore`: `childGroupKeyRegex` and `groupTreeSeparator` for
  the tree of the groups, and `attributesMapper` or `contextMapper` for what is read from an entry. A
  bean of the type `IChildKeyModifier` changes the keys of child groups. For anything else, write a
  group store of your own.
* **A bean of the class `org.danann.cernunnos.runtime.PojoTask`**, and a `PermissionImporter` bean with the
  property `task`, stop the portal at startup. Remove them. `PermissionImporter` now takes `dataSource`,
  `transactionManager` and `authorizationService`, and imports the `<permission>` files of 2.6 only.
  `PermissionSetImporter` is for permission sets.
* **An importer or exporter of your own data** keeps its data type and its data keys. Extend
  `AbstractDom4jImporter` or `AbstractDom4jExporter` of `org.apereo.portal.io.xml.crn` in place of the
  script. Both work with the dom4j `Element` that was `${Attributes.NODE}` in the script.
  `EntityTypeImporter` and `EntityTypeExporter` are short examples.
* **A script for another task**, which you start yourself, needs Cernunnos in your own project. Don't add
  it to the web application, because it brings `commons-lang` 2.6 and other old libraries back.

The names of loggers changed with the scripts. If your `logback.xml` names one, such as
`org.apereo.portal.io.export-permissions` or `org.apereo.portal.groups.smartldap.init`, use the package or
class instead: `org.apereo.portal.io.xml` or `org.apereo.portal.groups.smartldap.SmartLdapGroupStore`.

The phrases and tasks of `org.apereo.portal.io`, such as `GetMemberKeyPhrase`, are gone too. Portlets with
a Cernunnos of their own, such as Calendar and News Reader, are not affected.

## Groovy 5

The web application has Groovy 5.1 in place of 3.0. uPortal itself uses it only in `PortalShell`, which
runs the scripts of uPortal-start's data tools. You can skip this section if you have no Groovy script
that runs in `PortalShell` or in the web application, such as a `<lang:groovy>` bean.

Most scripts run as before. Check yours for these differences:

* A `File` in a condition is true only if the file exists. Before, every `File` that wasn't null was true.
  So `file ? a : b` can choose the other branch. Write `file != null` for the old meaning.
* A `main` method can't use the portal's beans or `logger`. Groovy can also refuse a script that has one,
  leave out the statements outside of it, or run a `main()` that it ignored before. Write the statements
  straight into the script, without a `main` method.
* One simple name can stand for only one class in a script, whether it is imported or declared there. The
  same is true for the name of a static import. Give one of them another name with `as`.
* `object.x` no longer calls a method `isX()` that returns `Boolean`. Call the method. A method that
  returns `boolean` still works.

If your overlay declares Groovy modules, or has classes that were compiled with Groovy:

* The group is `org.apache.groovy` in place of `org.codehaus.groovy`. Use the version of uPortal for
  every module.
* Most packages in your imports stay the same. `XmlSlurper` and `XmlParser` are only in `groovy.xml` now
  and need an import.
* Compile the classes again with Groovy 5.1.

Groovy's [release notes](https://groovy-lang.org/releases.html) for 4.0, 5.0 and 5.1 have the full list.

## The data tools don't run the portal's scheduled tasks

`dataImport`, `dataExport` and the other tools start most of the portal, but not its scheduled tasks:
counting and deleting events, deleting cookies and updating the state of portlets. The tools leave these
tasks to the portal.

## A group or profile without a description

`dataExport` writes an empty `<description/>` for a group or a profile without a description. Files of older
exports have the word `null` there. The import takes that word as no description.

## Archives for the data import hold files and directories

`dataImport -Darchive` unpacks the entries of an archive only inside its temporary directory. It
refuses an archive with an absolute path, a path that leads outside the directory, or a symbolic
link in a tar or cpio archive. A hard link in a tar archive is refused too. Nothing of a refused
archive is imported, and the error has the name of the entry.

Make the archive in the directory of the data, with relative paths. If some files have a second name
on the disk, GNU tar writes a link for them unless you add `--hard-dereference`.

## A data export goes on after a failure

When `dataExport` can't export an item, it logs the failure and goes on with the other items and types. At
the end it still fails, with the number of failures for each type.

## Layouts with a deleted portlet can be imported

When a portlet was deleted from the portal, the layouts that uPortal 5 exported can still have a channel
with the fname `DLMStaticMissingChannel` in its place. The import accepts such a file.

* An export leaves the deleted portlet out, with its position. A warning in the log has the user and
  the node.
* An import leaves out a channel with this fname and logs a warning. The rest of the layout is
  imported, except in the case below.

The exception is a fragment with a deleted portlet right after another one. In the files that uPortal 5
exported for the fragment's users, the second one still counts, and the paths of the portlets after it
are one too high. The import compares the fname that most changes have. If the path means a portlet with
another fname, the import takes the portlet with the right fname from the same column. If the column has
none, it drops the user's change with a warning such as "fname 'salon' on layout node not match
specified fname 'xkcd' for pathref".

The import also drops a user's change if the file can mean another portlet, with the warning below. That
is so if the column has the portlet more than once, and for a user's change to a portlet parameter,
because it has no fname in the file. Make such a change again for the user.

```text
The import of the layout of user 'jdoe' drops a change to the portlet
staff-lo:/layout/folder/folder[3]/folder/channel[4], because the file can mean another portlet: height
```

The import knows about the deleted portlets only from the fragment's file, and only until the portal or
the import process ends. Import the files of the fragments and of the users in one run, as an import of
the whole directory does. If you import them one by one, compare these two kinds of changes with the
fragment yourself.

An export also leaves out a user's change to a fragment's node that no longer exists. Files from 5.17 can
have the change with an internal id such as `u10l1n12`. A warning in the log has the owners of these
fragments. An import drops a position or a deletion with such an id and logs a warning, because the id can be
another node in the portal that imports the file.

The export also leaves out a portlet that isn't approved yet. Approve such portlets before the export
if you want them to stay on the layouts.

The import still refuses a layout with any other portlet that the portal doesn't have, unless
`org.apereo.portal.io.layout.errorOnMissingPortlet` is `false`. With that setting, the import now also
drops the portlet's preferences and position. The preferences of the portlets after it go to the right
portlet.

## A data export doesn't add default profiles

In 5.17, an export of the layouts stored a `default` profile for every user without one, as a copy of
the system user's. It added a row to `UP_USER_PROFILE` for each, and a later export of the profiles
wrote a file for each. In 6.0 an export doesn't do that, with one exception. If an exported layout
refers to a fragment that was removed, the export can still store a `default` profile for the owner of
another fragment.

Those stored profiles have the layout id 0. If a user with such a profile first saved a layout under
another profile, such as `respondr`, an export writes the user's own layout. Files that 5.17 exported
for such users can have the system's layout in its place. Export them again with 6.0 before you import
them. The profiles that earlier exports stored can stay in the database.

If your site has its own `IUserLayoutStore`, an export stores these profiles until the store
overrides `readUserProfileByFname`.

## A portlet parameter without a value counts as empty

A portlet definition may have a `<parameter>` without a `<value>`. Such a parameter works like one with
an empty value, when a layout with the portlet is saved and in `/api/portletList` and
`/api/v4-3/dlm/portletRegistry.json`. You don't need to change your definitions.

## Users with an imported profile and no layout get the default layout

A user who has no saved layout, but whose `*.profile.xml` file was imported, signs in with the default
layout, and their first change is saved. This includes users whose profiles were imported before the
upgrade. A complete export of 5.17 has such a file for every user whose `default` profile it stored.

Import the owners of fragments completely: their `*.fragment-layout.xml` as well as their profile. The
next section says what users see while an owner's layout is missing.

Import the layouts of the owners before those of other users. An import of a complete directory does
that. If an owner's layout is missing, the import or export of a user with changes to that fragment
fails, and the error now gives the owner's name. A full export then skips the types after `layout`.

## Users can sign in while a fragment's layout is missing

The portal leaves out a fragment that it can't read, and keeps the users' changes to it. Everyone in the
fragment's audience can sign in. After a reset of the owner's layout, the fragment shows the system's
layout, as before, until the owner saves a new one.

Until the fragment is back, users with changes to it can't change their own layout. The layout API
(`/api/layout`) and the favorites API answer 409 to them. The page then shows the saved layout again and
says why. Resetting their own layout still works. Other users of the fragment aren't affected.

Users with changes are all those who renamed, moved or removed something of the fragment, or moved a
portlet out of it. Someone who only added or moved a tab can be one too. The portal then stores the order
of all tabs, and that includes the tabs of the fragment.

To end this, do one of these:

* Import the owner's `*.fragment-layout.xml`. Users get their changes back. After an import from the
  command line, restart the portal or wait until its cache of fragments expires.
* Let the owner sign in and save a layout. Users then lose the changes that don't fit the new layout.
* Take the users out of the fragment's audience: import its `*.fragment-definition.xml` with another
  audience. The portal can't delete a definition.

Make a full backup while all fragments are there. While the owner has no layout of their own, the
exported `*.layout.xml` of a user with changes to the fragment is damaged: its import fails, or loses
those changes. The export logs a warning, "The exported layout of user", with the names of the user and
the owner. Bring the owner's layout back, then export again.

To find the fragment and its owner, look in the log for "Anomaly occurred while loading layout" or "has
no layout".

## Users keep their changes while a source of groups or attributes is down

While LDAP or Grouper doesn't answer, a user may not be in the group for a fragment. The user then signs
in without the fragment, and the stored layout keeps the user's changes to it. Users can change the
rest of their layout meanwhile. When the source is back, a new sign-in shows everything again. If the
source couldn't be contacted, that can take 10 seconds more. An open page shows it after about a minute, in
rare cases after a few.

The log has the warning "The source 'uPortalLdapAttributeSource' didn't answer". For user attributes that
is the id of your bean. If a source of attributes can't be contacted, the warning comes once, and "The
source 'uPortalLdapAttributeSource' answers again" when it is back. For other errors and for groups it
comes at most once a minute for each source. It replaces the stack trace "Recovering From Exception" that
Person Directory logged for each person. A source can also fail for one person only, such as when that
person's entry is faulty. Then repair the entry. A person who isn't in the source at all is no failure.

Check your own configuration:

* The portal sees a failure of each source of yours, also inside a `MergingPersonAttributeDaoImpl` or
  `MergingAttributeSource`.
* An incomplete answer is kept for 60 seconds, and then the source is asked again. If your source needs a
  long time to fail, set a timeout on it. To ask less often, set
  `org.apereo.portal.cache.region.org.apereo.services.persondir.USER_INFO.merged.incomplete=size=1000,
  ttl=300` and the same for the other three caches whose names end in `.incomplete`.

## A fragment whose audience has a deleted group

The audience of a fragment can still have a group that was deleted. A person gets such a fragment only if the
answer doesn't depend on the deleted group. The members of the other groups still get it. An audience
with NOT shows it to nobody who could have been in the deleted group.

While the group isn't found, the portal keeps the changes that users made to the fragment. They are back
when the group is.

The log has one warning for each fragment and group, "The audience of the fragment". If the group was
deleted, import the fragment's `*.fragment-definition.xml` with another audience. Those who are in the
new audience have their changes back. A new group with the same name has a new key, so import the
definition again after you create one.

## Users have their changes back when they get a fragment again

The portal keeps a user's changes to a fragment while the user doesn't get it. When users get the
fragment again, they see it as they left it. Portlets of their own that they put into it are back too.
That is so after a gap in the directory, for someone who leaves a group and joins it again a year later,
and for a portlet that a user may not see for a while. Meanwhile, users can change the rest of their
layout.

There is no time limit. The changes to a tab, column or portlet go when the fragment's owner removes it.
Users can clear all of their changes with Reset My Layout, also those to fragments that they don't see
now.

Changes that were already gone before the upgrade don't come back.

## A DENY without a GRANT limits the session too

A `MAX_INACTIVE` permission sets how many seconds a session may be idle. If a group has only a `DENY` of
it, the value of the `DENY` is the limit of its members, also when it's higher than the portal's default
timeout. A `DENY` next to a `GRANT` works as before: the lower value counts.

The portal now ignores a `GRANT` or `DENY` of `0`, with a warning in its log. If no other `MAX_INACTIVE`
permission applies to the users, they get the default timeout.

A negative `GRANT` means that the session never times out. If a user has several grants, it now wins
over the others in any order. A `DENY` with a limit still counts.

## Layout actions on a node the layout no longer has answer 400

A user who is signed in twice can change the layout from both sessions. Each session saves its
own copy of the user's layout. The later save replaces a change made in the earlier session, as
in 5.17. The earlier session's page can still show the lost node, such as a tab it added.

When the layout API (`/api/layout`) is asked to change such a node, it now answers 400 with the JSON
body `{"error": "Unable to locate node with id: <id>"}` and leaves the layout as it is. A client that
looks for the status 500 of 5.x needs a change. The log has the warning "A layout action asked for a
node the user's layout doesn't have", without the id. The actions are `renameTab`, `removeElement`,
`moveElement`, `movePortlet`, `movePortletAjax`, `moveTab`, `changeColumns`, `addPortlet`, `addFolder`
and `updateAttributes`. `updatePermissions` already answered 400 with
`{"error": "Invalid node id <id>"}`.

The page still shows the change until it is loaded again, and now says that the change wasn't
saved (see the next section).

## A layout change that fails is reported and taken back

When the page can't save a change to the layout, it now shows "Your change to the page wasn't saved.
Reload the page to see your saved layout." until the user closes the message. The text is the key
`error.persisting.layout.change`, in English, Spanish and French. A site that has its own text for that
key should check that it still fits.

After a failed action, the portal also reads the user's saved layout again, which takes the failed change
out of the session. `changeColumns` now answers 500 when its save fails, and not 200. `addTab` and
`changeColumns` answer 400 for a column width that isn't a number of up to four digits, with or without
a fraction. With fewer widths than columns and no `deleted[]`, `changeColumns` deletes the last columns
and moves their portlets to the last one that stays. It answers 403 if the user may not delete or move
enough of them. A request with `deleted[]` can get a 403 now too, when the user may not delete one of
those columns or move a portlet out of it. `addTab` saves the tab together with its columns.

When columns go, a fragment's portlets are now moved like the user's own. In 5.x the user got copies
of them. A moved portlet keeps the user's preferences and window state, and later changes in the
fragment still reach it. When the fragment's owner removes the portlet, or locks it in its original
column, it goes for the user too.

## Two APIs answer with JSON where they had single quotes

The errors of `/api/v4-3/pags/` are `{"error":"Not found"}` now, in place of `{ 'error': 'Not found' }`.
`/api/ajax-success` answers `{"success":"true"}` as `application/json`, in place of
`{ 'success': 'true' }` as plain text. A client that looks for the old text needs a change. So does a client of
`/api/ajax-success` that accepts only `text/plain`: it gets a 406 now.

## The first version of layout.json has the fields of uPortal 4

`/uPortal/api/v1/dlm/layout.json` and `/uPortal/layout.json`, which redirects to it, answer with JSON.
They use the stylesheet descriptor `DLMTabsColumnsJS`, as `/api/v4-3/dlm/layout.json` does. The fields of the
JSON are the same as in uPortal 4.

* If your database still has your own descriptor `DLMMobileColumns`, these addresses no longer use it.
* Hidden tabs are left out. uPortal 4 listed them.
* `header` and `footer` have the portlets of the folders with exactly that type. The default layouts of
  uPortal use other regions, such as `header-left`, and both lists are empty for them.
* While an administrator impersonates the user, portlets with `blockImpersonation=true` are left out.

In the current version, `layout.globals.userImpersonation` is `"true"` during impersonation, and the
portlets with `blockImpersonation=true` are in the list.

The first version is deprecated. Write new clients for `/uPortal/api/v4-3/dlm/layout.json`, which has the
regions, the columns and the parameters of each portlet.

## Portlet resources send Cache-Control

A portlet resource response with an expiration time now has a `Cache-Control` header, with the scope
(`private` or `public`) and `max-age` that the portlet or its `expiration-cache` in `portlet.xml`
asks for.

Browsers and proxies now follow the portlet's settings. A shared proxy keeps a `private` response out of
its shared cache, and stores a `public` one for its `max-age`. Before you upgrade, make sure that no portlet
of yours with per-user data in its resources sets `cache-scope` to `public`. A portlet with an `expiration-cache` of 0
doesn't send caching headers, as before.

## Toggle Resources Aggregation is an admin page

The Toggle Resources Aggregation portlet is now a server-rendered page at
`/uPortal/admin/toggle-resources-aggregation`. The last part of the URL is the fname of the portlet
definition. It is the first of uPortal's admin portlets to become a page. They all follow the same rules, which the
[admin pages guide](developer/admin-pages/README.md) explains.

You don't have to change anything for the page to work:

* The portlet definition, its permissions and its place in layouts stay as they are. Don't delete
  the definition, because it says who may use the page.
* `/p/toggle-resources-aggregation`, favorites, search results and the Portal Administration links
  lead to the page.
* A user without permission gets 403 at the page's own URL. At `/p/toggle-resources-aggregation` they
  get their home page, as before.

Check these points:

* A proxy or a rule in front of the portal that lists its paths has to let `/uPortal/admin/` through.
  The portal had nothing under that path before.
* The flow `WEB-INF/flows/toggle-resources-aggregation/` and the context
  `ToggleResourcesAggregation-portlet.xml` are gone. A site that changed the JSP moves its change to
  a copy of the page's template. In uPortal-start the copy is
  `overlays/uPortal/src/main/resources/admin-pages/toggle-resources-aggregation/show.html`.
* A tab that has the portlet in its layout showed the form before. It now shows a link to the page.
* The page needs Chrome or Edge 111, Firefox 123, or Safari 16.4. An older browser shows the portal
  page with nothing in it. uPortal supports the latest version of each browser and the one before
  ([Supported Browsers](SUPPORTED_BROWSERS.md)).

## The REST API lists the permissions of groups

The calls `/api/assignments/principal/{principal}.json`, `/api/assignments/{entityType}/{id}.json` and
`/api/assignments/target/{target}.json` return more than before:

* The permissions that a group has.
* The permissions that were given directly on a person or group, next to the inherited ones.

They need the same permission as before. A permission that belongs to a deleted person or group is left
out.

## Rights on all groups don't cover portlet categories

A permission such as `VIEW_GROUP` on `ALL_GROUPS` covers groups, and one on `ALL_CATEGORIES` covers
portlet categories. If administrators who have a permission on `ALL_GROUPS` work with categories too,
grant it on `ALL_CATEGORIES` as well.

## Groups Administration is an admin page

The Groups Administration portlet (`groupsmanager`) is now a server-rendered page at
`/uPortal/admin/groupsmanager`. As for the page of Toggle Resources Aggregation above, the portlet
definition, its permissions and its links stay as they are. The page works without JavaScript.

These things work differently:

* "View Permissions" is shown only to users with the `VIEW_PERMISSIONS` permission.
* The permission editor has a Save button. The portlet stored each choice at once.
* A custom group is created in steps of its own, in place of the dialog. The user gives its name, and
  then chooses the groups to include and the groups to exclude. It needs at least one group. The
  description that the portal writes for it is in the language of the user who creates it.
* The names of member groups are links to those groups.
* "Edit", "Delete" and "Create Member Group" are shown only for a group that its store can change. A
  group from PAGS or LDAP doesn't have them.
* Saving the members changes only what the user added or removed. What someone else changed in the
  meantime stays.
* A group can't get a member that contains it. The page says which one it is, and the group stays as it was.

The flows `WEB-INF/flows/groups-manager/` and `WEB-INF/flows/edit-group/`, the context
`GroupsAdministration-portlet.xml` and the class `GroupFormValidator` are gone.
`GroupAdministrationHelper.updateGroupMembers` takes the members to add and to remove, and not a form. The templates are in
`admin-pages/` in the folders `groups-manager`, `entity-selector`, `custom-group` and `permission-editor`. The
flows `entity-selector` and `edit-permission` stay for the portlets that still use them.

## Cache Manager is an admin page

Cache Manager is now a server-rendered page at `/uPortal/admin/cache-manager`. The points of
[Toggle Resources Aggregation](#toggle-resources-aggregation-is-an-admin-page) apply to it as well.
Your portlet definition and its permissions stay as they are, and `/p/cache-manager` leads to the page. The REST endpoint that empties all caches
hasn't changed.

* After a cache is emptied, the page says so above the list.
* A site that changed the JSPs in `WEB-INF/flows/cache-manager/` moves its changes to copies of the
  templates in `admin-pages/cache-manager/`: `list.html`, `statistics.html`, `empty.html` and
  `empty-all.html`.
* The page's messages have new keys, which start with `admin.cache-manager.`. A site that changed
  one of the old keys, such as `available.caches`, `flush.cache` or `cache.hits`, changes the new one.

## Portal Administration is an admin page

Portal Administration is now a server-rendered page at `/uPortal/admin/portal-administration`, with
links to the same tools. The points of [Toggle Resources Aggregation](#toggle-resources-aggregation-is-an-admin-page)
apply to it as well.

* The page has only the links that its user may open.
* "Manage This Skin" works as before. The link follows the skin's portlet on the page, also a tenant's own.
  A site that has its own copy of `WEB-INF/jsp/DynamicRespondrSkin/skinBody.jsp` takes over the new
  lines, which show the link.
* A site that added links in `WEB-INF/flows/portal-administration/administrativeLinks.jsp` adds them to
  a copy of the template `admin-pages/portal-administration/show.html`. The links' texts are messages,
  whose keys start with `admin.portal-administration.`.

## Permissions Administration is an admin page

The Permissions Administration portlet (`permissionsmanager`) is now a server-rendered page at
`/uPortal/admin/permissionsmanager`. As for the pages above, the portlet definition, its permissions
and its links stay as they are. The page works without JavaScript.

These things work differently:

* The list of assignments and the question who has a permission need `VIEW_PERMISSIONS` on `ALL`. A change
  needs `EDIT_PERMISSIONS` on `ALL` as well. A site may have to grant them to the people who use the page.
* The target of a new assignment is found with a search in place of a field that suggests names. The
  same goes for the question whether someone has a permission.
* The answer to that question lists the targets of the permission that was asked for. The portlet listed
  every permission of the person or group. A link leads to all of them.
* The permission editor has a Save button. The portlet stored each choice at once.
* In the permission editor a group is still below each group that it is in, but only the first place on the
  page has its members. The other ones say "Members are listed above". `/api/permissionAssignmentMap` and
  `/api/updatePermission` answer the same way, with `"membersAbove": true` at the other places.
* The list of assignments has one field that filters by principal and target, and 50 rows on a page.

The flow `WEB-INF/flows/permissions-administration/` and the context
`PermissionsAdministration-portlet.xml` are gone. A site that changed the JSPs moves its changes to the
templates in `admin-pages/permissions-administration/`. The REST calls under `/api` that the portlet used
stay.

## User Administration is an admin page

The User Administration portlet (`user-administration`) is now a server-rendered page at
`/uPortal/admin/user-administration`. As for Toggle Resources Aggregation above, the portlet
definition, its permissions and its links stay as they are. The page works without JavaScript.

Each action needs a permission of the owner `UP_USERS` and the permission for the portlet. Portal
administrators have all of them. If you let other people use the tool, check that they have what
they need:

| Action | Permission | Target |
| --- | --- | --- |
| Find a user and see the details | `VIEW_USER` | the user |
| See an attribute | `VIEW_USER_ATTRIBUTE` | the attribute |
| Create a local account | `EDIT_USER` | the new user name |
| Change a local account and its password | `EDIT_USER` | the user, or `SELF` for the own account |
| Change an attribute of a local account | `EDIT_USER_ATTRIBUTE` | the attribute |
| Delete a local account | `DELETE_USER` | the user, who can't be the administrator |
| Reset a user's layout | `EDIT_USER` | the user, or `SELF` for the own layout |
| Sign in as a user | `IMPERSONATE` | the user |

The list of a user's permissions needs `VIEW_PERMISSIONS` of the owner `UP_PERMISSIONS`, and a change
in it `EDIT_PERMISSIONS`. The page shows only the groups for which the administrator has `VIEW_GROUP`.
Users of an LDAP server or CAS have no local account, so they can't be changed or deleted here.

The page has these rules for local accounts:

* A new account needs a name that is new to the portal. The page refuses a name that the person
  directory knows, such as one from LDAP, and the name of anybody who has signed in before, also after
  their local account was deleted. When an attribute source of your site answers for every name, only
  the portal's own users count. A name that still has permissions or group memberships counts as taken.
* The page also refuses the names in `org.apereo.portal.security.PersonFactory.guest_user_names`,
  the name `system`, an invisible character such as a zero-width space, a
  space at the start or the end of a name, and a name that differs from another account's only in
  upper and lower case.
* Deleting an account removes the account with its password and attributes. The user's permissions,
  group memberships and layout stay in the portal. The page says so before the deletion, and links to
  the places where an administrator can remove them. A session that the user has open goes on until it
  ends.

These things work differently:

* The form doesn't have the section "Custom Attributes" any more. To let administrators edit another
  attribute, add it to `accountEditAttributes` in `userContext.xml`.
* An attribute with several values keeps them when the field of its first value isn't changed.
* The permissions that a user has are above the ones that others have on the user, and both tables
  show every entry. The permission editor has a Save button.
* The profile for signing in as a user is chosen from a list next to the button.
* Somebody who is signed in as another user has to return to their own account before they sign in as
  a third one.

The flows `WEB-INF/flows/user-manager/` and `WEB-INF/flows/edit-account/`, the context
`UserAdministration-portlet.xml` and the class `MultiOutcomeParamaterizableFlowHandler` are gone. A
flow of your own can use `ParamaterizableFlowHandler`, which redirects to one address at the end of a
flow. Gone are also the messages `add.attribute`, `custom.attributes` and `remove.user.confirmation`.
A site that changed one of the JSPs moves its change to a copy of the template in
`admin-pages/user-manager/`.
The flow `reset-user-layout` is still in the web application for a flow of your own. uPortal's own pages
don't use it any more.

`UserAccountHelper.updateAccount` changes only an account that exists. Code of your own that creates
one calls `UserAccountHelper.createAccount`, which has the same rules for the name. If you
have your own `ILocalAccountDao`, add the new method `existsIgnoringCase` to it.

## Attribute Swapper is an admin page

The Attribute Swapper portlet is now a server-rendered page at `/uPortal/admin/AttributeSwapper`. The
points under "Toggle Resources Aggregation is an admin page" apply to it as well. The portlet
definition stays, with its permissions and its preferences `attribute-swapper.*` and
`person-lookup.personLookup.*`.

* The flow `WEB-INF/flows/attribute-swapper/`, the context `attributeSwapperContext.xml` and the
  classes in `org.apereo.portal.portlets.swapper` that belonged to the flow are gone. The bean
  `attributeSwapperHelper` went with them. A site that changed the JSP moves its change to a copy of
  `admin-pages/attribute-swapper/show.html`, and for the search for a person to a copy of
  `admin-pages/person-lookup/lookup.html`. Other admin pages use this file too.
* The preferences `person-lookup.personSearchResults.*` and `person-lookup.personDetails.*` no longer
  have an effect. A definition of yours that sets them can drop them.
* The search for a person shows every result in one table. The portlet had pages of ten results and
  filters. `org.apereo.portal.portlets.lookup.PersonLookup.maxResults` still limits the number of
  results, to 25 by default.
* The address of the page can have the user name of the person whose values you copy. For a user name
  that doesn't exist or that the user may not see, the page answers 404.
* A search in an attribute that the portlet definition doesn't offer gets 400.

## Fragment Administration and its exit are admin pages

The portlets Fragment Administration and Exit Fragment Administration are now server-rendered pages at
`/uPortal/admin/fragment-admin` and `/uPortal/admin/fragment-admin-exit`. The points under "Toggle
Resources Aggregation is an admin page" apply to them as well. Keep `fragment-admin-exit` in the
layouts of your fragment owners. It still puts the bar with the Exit button on each of their pages.

For users:

* After "Go" without a choice, the page says to choose a fragment. If your portal has
  a user called `NONE` that you didn't create, you can delete it.
* The page accepts only the owners of the fragments in its list.
* Somebody who acts as another user already has to return to their own account before they choose a
  fragment.
* Exit works only for somebody who came from Fragment Administration or acts as another user. A
  fragment owner who signed in with the owner's own account sees the bar without the button. They
  sign out as usual.

For developers and sites with their own JSPs:

* The flows `fragment-administration` and `exit-fragment-administration` are gone, with
  `WEB-INF/jsp/FragmentAdministration/` and the contexts of the two portlets. A site that changed a JSP
  moves its change to a copy of `admin-pages/fragment-administration/show.html` or
  `admin-pages/exit-fragment-administration/show.html`. The bar comes from the class
  `ExitFragmentAdministrationChannel`, and the skin can still style it as `#portalFragAdminExit`.
* `FragmentAdministrationHelper.swapToFragmentOwner` is gone. Code of your own can call the new
  `IdentitySwapperManager.impersonateUser(HttpSession, String, String)`, and your own class
  behind this interface, if you have one, needs the method too.

## Fragment Audit is an admin page

The portlet Audit DLM Fragments is now a server-rendered page at `/uPortal/admin/fragment-audit`. The
points under "Toggle Resources Aggregation is an admin page" apply to it as well.

* The flow `WEB-INF/flows/fragment-audit/` and the context `FragmentAudit-portlet.xml` are gone. A site
  that changed the JSP moves its change to a copy of `admin-pages/fragment-audit/show.html`.
* A user who may open the page and isn't a portal administrator sees a sentence that says why there is
  no list. The portlet showed an empty one.
* `/api/fragmentList` stays, with the same JSON. The page doesn't call it.

## Portlet Administration is an admin page

The Portlet Administration portlet (`portlet-admin`) is now a server-rendered page at
`/uPortal/admin/portlet-admin`. As for the page of Toggle Resources Aggregation above, the portlet
definition, its permissions and its links stay as they are. The page works without JavaScript.

These things work differently:

* "Save and Configure" leads to the portlet's own configuration mode at `/p/<fname>`. The old portlet
  showed it inside itself and came back to the list afterwards. The user needs the permission to
  configure the portlet (`PORTLET_MODE_CONFIG`) and now also the permission to use it (`SUBSCRIBE`).
  Without both, the form of a portlet has no "Save and Configure" and says why.
* A portlet that is planned to be published or to expire needs the permission for that later state,
  such as `MANAGE_EXPIRED`, before someone can save or remove it.
* The dates and times of the form are in the time zone of the portal's server, which the form shows.
  The old form took the browser's time zone for maintenance.
* Every type of portlet shows all of its preferences, and a save keeps their values.
* An empty field removes the parameter. The old form kept the last value.
* A list without a stored value shows "Not set (default)", and a save doesn't add one. The old form
  stored the first choice, such as `disableDynamicTitle=true`, at the next save.
* An approved portlet can have a date for its expiration beside the one for its publication.
* A portlet that has no lifecycle state yet is listed as "Unknown". `/api/portlets.json` lists it with
  `null` as its `lifecycleState`.
* The functional name and the name have to be unique when a portlet is changed too.
* The user types the name and the functional name of a new portlet. A script filled them in before.

The flows `WEB-INF/flows/portlet-manager/` and `WEB-INF/flows/edit-portlet/`, the context
`PortletAdministration-portlet.xml` and the class `PortletDefinitionFormValidator` are gone. So are the
messages that only they used, and the methods of `PortletAdministrationHelper` that took a portlet
request. The templates are in `admin-pages/` in the folders `portlet-administration`, `entity-selector`
and `custom-group`. The flow `entity-selector` stays for the portlets that still use it.

## Tenant Manager is an admin page

The Tenant Manager portlet is now a server-rendered page at `/uPortal/admin/tenant-manager`. The points
under "Toggle Resources Aggregation is an admin page" apply to it as well. `TenantService`, the
tenants and the settings in `servicesContext.xml` stay as they are.

* The JSPs in `WEB-INF/jsp/TenantManager/` and the context `TenantManager-portlet.xml` are gone. A site
  that changed a JSP moves its change to a copy of the template in `admin-pages/tenant-manager/`.
* Updating or removing a tenant, and an action such as sending the contact's email again, now has a
  page of its own with the question. The portlet asked with a script. The question before an update
  says that the portal imports the contact's account and the tenant's groups again.
* A new tenant can't have the name or the fname of another one, also when the names differ only in
  upper and lower case or in the spaces around them.
* When a step aborts, what the steps before it did stays. After an aborted "Add a Tenant" the list doesn't
  have the tenant, and you repair it by adding the tenant again with the same name and fname. After an
  aborted removal the tenant is still in the list, without its logo, its skin and the owner account of its
  layout. Remove it again.
* The report of an aborted import says which file failed. Correct the cause, and then add the tenant again.
  The account of the contact is now imported after the other files, or right before the first file that
  belongs to that user, such as a layout in your own template.
* The tenant files that uPortal brings now need only the `data/base` files of uPortal-start, and no
  longer the group "Respondr Theme Users" and the portlets `weather` and `calendar`. The second fragment
  is now for all members of the tenant, and the first tab has the portlet `favorites`. Your own files,
  in the place that `org.apereo.portal.tenants.TemplateDataTenantOperationsListener.templateLocation`
  names, stay as they are.
* When a step aborts an update, the tenant keeps its attributes. `TenantService.updateTenant` gives
  the `ITenantOperationsListener` classes a copy of the tenant and returns that copy.
* The report shows the messages of your own `ITenantOperationsListener` classes as text. It keeps the
  entries of an HTML list and leaves out other markup. The message of an
  `ITenantManagementAction` is shown as text too, so take icons out of it.

## Translator is an admin page

The Translator portlet is now a server-rendered page at `/uPortal/admin/translator`. The points under
"Toggle Resources Aggregation is an admin page" apply to it as well. These users can translate:

* Portal Administrators and Portal Developers can open the page, as before. The permissions of the
  portlet definition say so.
* The texts of a portlet can be translated by the users who may manage that portlet, with the
  `MANAGE` activities of `UP_PORTLET_PUBLISH`. The page lists only these portlets. In the data that
  comes with uPortal, Portal Developers have no such grant, so their list is empty and the page says
  why. To let them translate, grant them the activity `MANAGE` of `UP_PORTLET_PUBLISH`, either for
  all portlets (the target `ALL_PORTLETS`) or for single portlets or categories. The grant also counts
  in Portlet Administration, for users who may open it. A portlet that isn't published yet needs the
  activity of its state, such as `MANAGE_APPROVED`.
* The messages in the database can be translated by the users with the activity `ALL_PERMISSIONS` of
  `UP_SYSTEM`. In the data that comes with uPortal these are the Portal Administrators.

Check these points:

* A field that is empty or has the original text isn't stored, and users see the original.
* The page stores only the fields that the user changed. What someone else changed in the meantime stays.
* `WEB-INF/jsp/Translator/`, the context `Translator-portlet.xml` and the script `modern-translator.js`
  are gone. A site that changed the JSP moves its change to a copy of the template in
  `admin-pages/translator/`.

## The REST API answers 4xx to a request it can't use

In 5.x some of these requests got the status 500 and the portal's error page. A client that took 500 as
a sign for "not found" or "not allowed" needs a change.

| Request | Answer in 6.0 |
| --- | --- |
| `/api/fragmentList`, or a PAGS group, without the right to see it | 403 |
| `/api/entities/{type}/{id}.json` and `/api/assignments/{type}/{id}.json` with an unknown type, `/api/entities.json` with an unknown `entityType[]` | 400 |
| `/api/entities/{type}/{id}.json` for an entity that doesn't exist | 403, as for one that the user may not see |
| `/api/assignments/...` and `/api/v5-5/permissions/assignments/users/{username}` for an unknown entity | 404 |
| `/api/people.json` and `/api/v5-0/people` without an attribute that the user may search | 400 |
| `/api/v4-3/pags/{name}.json` with JSON that can't be read (`POST`, `PUT`), or with another name in it (`PUT`) | 400 |
| `/api/fragmentList` with a `sort` other than `PRECEDENCE` or `NAME`, `/api/portlets.json` with an unknown `requiredPermissionType` | 400 |
| `/api/v4-3/dlm/portletRegistry.json` with a `category` or `categoryId` that doesn't exist | 404 |
| `/api/permissionAssignments` with a `principal` that isn't a type number, a dot and a key, such as `3.admin` | 404 |
| `/api/marketplace/{fname}/rating/{rating}`, `/api/marketplace/{fname}/getRating` and `/api/v5-0/marketplace/{fname}/ratings` for a portlet that doesn't exist or that the user may not see | 404 |
| `/api/marketplace/{fname}/rating/{rating}` with a rating that isn't a number | 400 |
| `/api/marketplace/{fname}/rating/{rating}` for a guest | 401. See [Rating a portlet needs a sign-in](#rating-a-portlet-needs-a-sign-in) |
| `/api/import` without a file | 400 |
| `addFavorite` in `/api/layout` for an unknown portlet | 400 |
| `addFavorite` and `addTab` in `/api/layout` for a guest | 401 |
| `DELETE /api/entity/{type}/{id}` for a user, portlet, portlet type or stylesheet that doesn't exist | 404, and not 204. See [The REST API deletes users](#the-rest-api-deletes-users) |
| `DELETE /api/entity/permission-owner/{name}` | 400. The portal can't delete a permission owner |
| `POST` and the other writing methods to `/api/ajax-success`, `/api/marketplace/entry/{fname}.json`, `/api/assignments/...`, `/api/v5-5/permissions/assignments/users/{username}` and `/s/{service}` | 405. A client that sends them uses `GET` instead. `OPTIONS` answers 200 with `Allow`. A request with a session and without a CSRF token gets 403 first |
| `/s/{service}` for a portlet that doesn't exist or that the user may not see | 404 |
| Any address that Spring Security's firewall refuses, such as one with `%3B` | 400 |
| An address with an encoded letter in its first part, such as `/%61pi/groups` | 400 |

`/api/assignments/target/{target}.json` now answers 404 for a well-formed target that
doesn't exist, and not 200 with an empty list.

An `fname` or a permission owner with a character that no `fname` can have, such as an apostrophe, counts as
an unknown one. Each address answers as it does for any other unknown `fname`. The code of a site that calls
`getPortletDefinitionByFname` or `getPermissionOwner` with such a name gets `null`.

## The REST API deletes users

`DELETE /api/entity/user/{name}`, and `dataDelete` with the type `user`, remove the user from the portal.
In 4.x and 5.x these calls kept the user. In 6.0 these go:

* the local account
* the layout, the profiles, the language, and the preferences in portlets and themes
* the permissions of the user and on the user, and the memberships in the portal's own groups
* the ratings, lists of portlets and choice of profile

Check scripts that call it, because the call now removes the user.

The caller needs the permission `DELETE_ENTITY` of the owner `UP_SYSTEM` on the target `user`, as before. One
such permission is for all users, administrators included. Review who has it, because it takes effect in 6.0.

| Request | Answer |
| --- | --- |
| A user who exists | 204 |
| An unknown name | 404 |
| The caller's own name. For a caller who acts as someone else, both names | 403 |
| A guest user name, or `system` | 400. The portal needs these users |
| The owner of a layout fragment | 400. The text of the answer has the name of the fragment |

Whether a name in another case is the same user depends on the database. MariaDB, MySQL and SQL Server find
`student` for `STUDENT`.

If the user is signed in, their session ends with its next request, on each server of the cluster that runs
at the time of the removal. This is also so after `dataDelete`, or `deleteUser` in the portal shell, because these
tools join the cluster. The pages of an open session answer 500 until it ends in two cases:

* The server started after the removal and took over the session from a file or another server.
* A tool removed the user, and the portal has `org.apereo.portal.cache.cluster.enabled=false`. Use the REST API
  there.

`dataDelete` refuses the same users as the REST API. `deleteUser` refuses only the guests.

The Delete page of the Import/Export portlet asks before it deletes, and shows the answer.

The next sign-in of a person from LDAP or CAS creates a new and empty portal user. User Administration still deletes only the local account and says what stays.

Removing a tenant keeps its fragments, as before, and so their owners. The report lists the fragment `{fname}`
and its owner `{fname}-lo` under the entities that it couldn't delete. It doesn't mention the second fragment and
its owner `{fname}-respondr-lo`. If your site has its own `servicesContext.xml`, remove the
entry for `adminContactUsername` from `entitiesToRemoveOnDelete`.

## Rating a portlet needs a sign-in

In the Marketplace portlet, a guest sees a request to sign in, in place of the form. If you have your own copy of
`jsp/Marketplace/portlet/entry.jsp`, take over the test of `canRate`. In the REST API,
`POST /api/marketplace/{fname}/rating/{rating}` answers 401 for a guest, and
`GET /api/marketplace/{fname}/getRating` answers `{"rating":null}`. A guest still sees the average.

5.17 stored the ratings of all guests under the name of the guest user, as one rating for each portlet.
These ratings stay in the database and count in the average. To remove them, stop the portal, because it
caches the portlets, and run these statements. Put the names from
`org.apereo.portal.security.PersonFactory.guest_user_names` in place of `guest`.

```sql
-- the ratings of guests
SELECT D.PORTLET_FNAME, R.USER_NAME, R.RATING, R.REVIEW
  FROM UP_PORTLET_RATING R
  JOIN UP_PORTLET_DEF D ON D.PORTLET_DEF_ID = R.PORTLET_ID
 WHERE R.USER_NAME IN ('guest');

DELETE FROM UP_PORTLET_RATING WHERE USER_NAME IN ('guest');

-- the average of a portlet that only guests had rated
UPDATE UP_PORTLET_DEF
   SET AVG_RATING = NULL, AVG_RATING_USER_COUNT = NULL
 WHERE AVG_RATING IS NOT NULL
   AND PORTLET_DEF_ID NOT IN (SELECT PORTLET_ID FROM UP_PORTLET_RATING);
```

The portal works out the other averages again on its own. It does that every 6 hours by default
(`org.apereo.portal.aggr.PortletRatingAggregatorImpl.AggregatePortletRatingsPeriod`).

## The /api/preferences endpoints are gone

`/api/preferences/{fname}`, `/api/preferences/entity/{fname}` and `/api/preferences/definition/{fname}`
(GET and PUT) are removed, with `PortletPreferencesRESTController`. No part of uPortal called them. A
site that called them has no replacement.

## Event statistics of hours and minutes are closed

The event aggregation closes a row within about a minute after its hour, five minutes or minute is over.
It then deletes the row's working data, which for logins and concurrent users is the list of
the user names or session keys it counted. The numbers in the row stay, and the statistics reports show
them as before.

On every site, the database can have rows from before the upgrade that aren't closed and still have their
working data. Their numbers are right, and the rows stay as they are. To have them closed too, stop every
portal server, set the date from which the cleanup starts, and start the portal again:

```sql
UPDATE UP_EVENT_AGGR_STATUS SET LAST_EVENT_DATE = TIMESTAMP '2020-01-01 00:00:00'
WHERE PROCESSING_TYPE = 'CLEAN_UNCLOSED';
```

Use the date of your oldest statistics. SQL Server takes the date without the word `TIMESTAMP`. The
cleanup then goes forward about a day at a time, and continues where it was after a restart. Until it
has caught up, new events are stored, but the statistics don't show them yet. On a test portal with
HSQLDB, a year with 127,000 open rows took an hour. Try it on a copy of your database first, and do it
at a quiet time.

## SmartLDAP: groups from an LDAP directory

This section is for you if the `compositeGroupServices.xml` in your overlay has the service `smartldap` outside
a comment.

### Check the size limit of your directory first

A directory can limit how many entries it gives to a user. In 6.0, SmartLDAP asks for the groups in
pages, as is usual with Active Directory. If the directory still stops at a limit, SmartLDAP has no
groups at all until you raise it, because a missing group can also mean a missing denial. The log then
has an error with "The directory stopped at its size limit after".

Before you upgrade, run this with the settings of your portal:

```sh
ldapsearch -x -LLL -E pr=500/noprompt -H "$URL" -D "$USER" -W -b "$BASE_GROUP_DN" "$FILTER" dn
```

If it ends with `Size limit exceeded`, raise the limit for the portal's user. In OpenLDAP, a line like this
does it: `limits dn.exact="cn=portal,dc=example,dc=edu" size=unlimited size.prtotal=unlimited`.
Without `size.prtotal`, OpenLDAP counts all pages together, and the limit stays.

If your overlay has its own `ldapContext.xml` with a pool from `org.springframework.ldap.pool`, SmartLDAP asks for
all groups at once. With Active Directory and more than 1000 groups, it then has no groups. [Copy the pool of
6.0](#a-directory-that-doesnt-answer-is-given-up).

Your portal can have more groups and members than before. In Active Directory, this is so if there are
more than 1000 groups, or a group with more than 1500 members. SmartLDAP now reads all of them.

Check these after the first load. A person who is in a group for the first time can also lose access:

* if the group, or a group that contains it, has a `DENY`
* if a PAGS group has a `not-group-member` test for it

These queries show whether you have any:

```sql
SELECT * FROM UP_PERMISSION WHERE PERMISSION_TYPE = 'DENY';
SELECT * FROM UP_PAGS_TEST WHERE ATTRIBUTE_NAME = 'not-group-member';
```

If so, sign in as a person in each of these groups, and check that they can still do what they should.

### Names of groups in searches and files

As in 5.17, the name of a SmartLDAP group in the portal is its distinguished name (DN), such as
`cn=staff,ou=groups,dc=example,dc=edu`. Permissions and memberships that you exported from 5.17 have this name,
and 6.0 imports them. An import and a search also find the group by its `cn`, here `staff`, or by the attribute
that you set in `ldap.smartLdap.groupNameAttributeName`. If several groups have the same `cn`, an import of
permissions or memberships stops and lists them. Write the DN in the file then.

### Settings in uPortal.properties

You can set SmartLDAP up in `uPortal.properties` now. `portal.properties` describes the settings. If your
overlay has its own `groupsContext.xml`, it keeps working, and these properties have no effect. To move to
them, delete that file and copy your values:

| Property of the bean in `groupsContext.xml` | Setting in `uPortal.properties` |
| --- | --- |
| `baseGroupDn` | `ldap.smartLdap.baseGroupDn` |
| `filter` | `ldap.smartLdap.filter` |
| `memberOfAttributeName` | `ldap.smartLdap.memberOfAttributeName` |
| `childGroupKeyRegex` | `ldap.smartLdap.childGroupKeyRegex` |
| `groupTreeSeparator` | `ldap.smartLdap.groupTreeSeparator` |
| `displayPersonMembers` | `ldap.smartLdap.displayPersonMembers` |
| `resolveMemberGroups` | `ldap.smartLdap.resolveMemberGroups` |
| `resolveDn` | `ldap.smartLdap.resolveDn` |
| `groupsTreeRefreshIntervalSeconds` | `ldap.smartLdap.groupsTreeRefreshIntervalSeconds` |
| `keyAttributeName` of the `attributesMapper` | `ldap.smartLdap.keyAttributeName` |
| `groupNameAttributeName` of the `attributesMapper` | `ldap.smartLdap.groupNameAttributeName` |
| `membershipAttributeName` of the `attributesMapper` | `ldap.smartLdap.membershipAttributeName` |

`childGroupKeyRegex` is empty by default. The file in 5.17 had an example there, which you may not need. Keep
your own `groupsContext.xml` if it has another connection in `ldapContext`, a list in `resolveDnList` or a mapper of
your own.

### Directories without memberOf

SmartLDAP can also find a person's groups by the members that each group lists. Set
`ldap.smartLdap.personGroupsFrom=members`, and then:

* If the groups name people by DN, set `ldap.smartLdap.personFilter`, such as `(uid={0})`.

  When the directory can't be reached, the portal doesn't repeat this search for 10 seconds for people whose DN it
  has found in the last 24 hours. They keep their groups. This helps when people sign in one after another. We
  tested four sign-ins with a hanging directory. They took 251 seconds together before, and 16 seconds now. Those who
  sign in at the moment when the directory stops still wait. So do guests and people who sign in for the first time, and
  they don't get groups from the directory. Known people also keep their groups when only their own search has no
  answer, such as when all connections are in use.

  Somebody who is removed from the directory during the outage keeps the groups until it is back, or until 24 hours
  after the last search that found them. Take care when you give a login to somebody else. A new owner who first signs
  in during an outage within those 24 hours gets the groups of the previous one. Each
  portal server remembers 10,000 people, and forgets those first who haven't been looked up for the longest time.

  Somebody who was removed from a group shortly before the outage can keep that group too, if the portal hasn't read
  the groups since. It reads them every 900 seconds (`ldap.smartLdap.groupsTreeRefreshIntervalSeconds`). They then
  keep it until the directory is back, or until 24 hours after the last search that found them. When the directory is back, they lose it after the portal has read the
  groups again and its caches have expired.

  To change the 10 seconds, set `ldap.smartLdap.personFailurePauseSeconds`. With `0`, every search waits, and nobody
  keeps groups this way.
* With `posixGroup`, the members are user names. Set `ldap.smartLdap.membershipAttributeName=memberUid`.

## The older LDAP group store is removed

uPortal had two ways to take groups from an LDAP directory. The older one, `LDAPGroupStore`, is gone. It was
switched off by default. SmartLDAP stays.

You used it if the `compositeGroupServices.xml` in your overlay has a service with this class outside a
comment:

```xml
<group_store_factory>org.apereo.portal.groups.ldap.LDAPGroupStoreFactory</group_store_factory>
```

Then follow [Move your groups off the older LDAP group store](MOVE-LDAP-GROUPS.md) before you start 6.0. Part of
the move is safest while you still run 5.17.

If you forget it, every page of 6.0 says "An Error Has Occurred", with the status 500. Look in `portal.log` for this
text, which each page writes again:

```text
java.lang.ClassNotFoundException: org.apereo.portal.groups.ldap.LDAPGroupStoreFactory
```

The store also found people in the directory by name. Without it, the people search uses the portal's
person attribute sources.

## Desktop Device Access has the desktop browsers

In 6.0, the PAGS group "Desktop Device Access" of uPortal-start has the desktop browsers in it, and not
the phones. In 5.17 it was the other way around. A request without a `User-Agent` header still counts as
a desktop. "Mobile Device Access" stays as it was. Of the tablets, iPads count as desktops, and Android
tablets as mobile devices.

The change is in `PropertyInvertedRegexTester`. A PAGS group of your own with this tester turns around
too. A person with a value that matches the pattern is now out, and a person whose values don't match is
in.

uPortal-start uses the group for nothing, but your data may. Export it before you upgrade, and search the files:

```shell
./gradlew dataExport -Ddir=/tmp/portal-data
grep -rlE 'Desktop Device Access|PropertyInvertedRegexTester' /tmp/portal-data
```

Check that the export succeeded before you search. In 5.17 it stops after a type that fails, and the rest is missing.

* A fragment, a permission or a portlet that names "Desktop Device Access" now reaches the desktop browsers. If you
  set it up to work with the old behavior, use "Mobile Device Access" there.
* For another PAGS group with this tester, `PropertyRegexTester` is the closest to the old behavior. It gives another
  answer for people who have several values of the attribute, or none. It adds people who have a value that matches
  the pattern and one that doesn't, and it leaves out people who have no value.
* The group's own file and the one of "PAGS Root", which contains it, can stay as they are.

Then search your portlets for `isUserInRole("Desktop Device Access")` and for the group's name in `portlet.xml`.

A browser can send any `User-Agent`. Use these groups to choose what people see, not to protect something.

## Grouper

When the Grouper server doesn't answer, the portal now leaves it out for 30 seconds after the first call that
fails. Pages then load without the groups from Grouper, and people keep their saved layouts.

To change the pause, set `uportal.grouper.failurePauseSeconds` in `grouper.client.properties`. With `0` there
is no pause.

Also set `grouperClient.webService.httpSocketTimeoutMillis` and
`grouperClient.webService.httpConnectionManagerTimeoutMillis` to `10000` in that file. The default of both is 90
seconds, and the first page during an outage waits that long: about 93 seconds in our test, and about 14 seconds
with `10000`. The first setting is for a server that takes the connection and doesn't answer. The second one is
for a host that doesn't take the connection, and for the wait while too many other calls are running.

The portal now has Grouper's client 6.7.0 in place of 2.6.19. It gave the same answers as the old one with
Grouper 2.5.69, 2.6.19, 4.28.0, 5.22.5, 6.7.0 and 7.11.0, so you don't have to upgrade Grouper for uPortal. You
can keep your `grouper.client.properties`, with two lines added to it. Without them each portal server runs
only 30 calls to Grouper in parallel, and the others wait or fail:

```properties
grouperClientHttpClientDefaultMaxPerRoute = 1000
grouperClientHttpClientMaxTotalPoolSize = 1000
```

Check these points before the upgrade, because the portal doesn't get groups from Grouper if one of the first six
is wrong:

- With `https`, the certificate of the Grouper server must be for the host name in
  `grouperClient.webService.url`.
- The client doesn't send a client certificate from `javax.net.ssl.keyStore`.
- A proxy or load balancer in front of Grouper must leave the names of the response headers `X-Grouper-success`
  and `X-Grouper-resultCode` as they are. Some change all names to lower case.
- The client uses the proxy settings of the JVM, such as `https.proxyHost`. If Grouper has to be
  called without the proxy, add its host to `http.nonProxyHosts`. The timeouts above don't cover a proxy that
  takes an `https` connection and doesn't answer.
- The client knows only one server. The settings that start with `grouperClient.discovery` or
  `grouperClient.urlOfDiscovery` have no effect. Set `grouperClient.webService.url`, to a load
  balancer if you have several servers.
- A class of your own in `grouperClient.https.customSocketFactory` has no effect.
- The client keeps cookies. If a load balancer chooses the server by a cookie, all calls of one portal server go
  to the same Grouper server.
- The client logs through the portal's `logback.xml`, with loggers below `edu.internet2.middleware.grouperClient`.
  `grouperClient.logging.logLevel` and `grouperClient.logging.logFile` have no effect. Leave the loggers below
  `edu.internet2.middleware.grouperClientExt` at `INFO` or higher, because at `DEBUG` they write whole requests
  with all headers.
- The packages for failover, discovery, JDBC and messaging are gone from the client's jar. Code of your own that
  uses them needs another library.

In the files of fragments and portlets, write the full name of a Grouper group with its folders, such as
`test:lab`, not its display name. The portal looks people up by their subject identifier, so the login name must
be one.

These places now read the groups of the person from Grouper:

- the audiences of fragments
- the roles of portlets
- the skins for groups
- the groups in the Google Analytics settings
- the role of the background preference for mobile devices

They don't look through the members of the group, where Grouper gives the name of each subject
instead of the login name. The portal still looks through the members of a group to tell who is a portal
administrator, and in the group functions of the XSLT files. In the places of the list, some answers change:

- A person now belongs to a local group that contains one of their Grouper groups, also if
  the subject's name isn't the login name. These people may now see tabs meant for the local group. Before you
  upgrade, look at your local groups that contain a Grouper group, and at the fragments with such a group as
  their audience.
- To belong to a Grouper group, a person now needs a login name that is an identifier of a subject in it. If
  your login names are subject names but not subject identifiers, add them as identifiers in the subject source
  before the upgrade, or these people are no longer in their groups.
- With `uportal.stem`, groups outside that folder don't count, even if a local group contains them.
- After you rename a group in Grouper, replace the old name in the local groups that contain it.
- A person is missing from a Grouper group for as long as Grouper is away. The portal keeps the saved
  layouts of these people during the outage. The portal chooses a skin for groups once for each session.
  After a sign-in during the outage, the default skin stays until the next sign-in.

The same places change for groups in files. There, a person listed only in a file that the portal skips, such as
`staff.txt` or `staff~`, doesn't belong to the group of its folder.

They change for groups in the database too, if the database ignores case. MariaDB, MySQL and SQL Server usually
do. A person who is listed in a local group with another spelling, such as `JDoe` for `jdoe`, belongs to
that group and now also to the groups above it.
