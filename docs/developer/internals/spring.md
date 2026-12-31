# Spring in the portal

How uPortal 6 uses Spring, the rules that its code keeps, and the tests that check the
configuration. It is for maintainers who change a Spring context, a DAO or a filter. [Library
upgrades](library-upgrades.md) has what later Spring versions ask for.

## Which versions go together

Spring Framework, Security, Session, Data Redis, LDAP, Web Flow, Lettuce and Micrometer move as one
set in `gradle.properties`. The versions are the ones that Spring Boot 4.2 tests together. Web Flow
is the exception, because Boot doesn't manage it. uPortal itself has no Spring Boot. The command-line
tool `uPortal-db-migrate` has it, and its Spring versions come from the Boot version in the root
`build.gradle` (4.1.1), so raising Spring in `gradle.properties` doesn't change the tool.

Some third-party POMs still name old Spring versions. The task `checkWarSpringJars`, a part of
`check`, fails when `WEB-INF/lib` has a Spring jar of another version than `gradle.properties`.

`uPortal-spring-portlet` has the Portlet MVC of Spring and the portlet support of Web Flow, because
both projects dropped them ([ADR
0011](../adr/0011-keep-portlet-mvc-and-pluto-in-uportal-and-transform-portlet-wars.md)). When you
move one of these classes to another package, search the other copied sources for the old name.
`PortletMvcView`, `DispatcherPortlet` and `ForwardingDispatcherPortlet` use the attribute names of
`ViewRendererServlet`, and a wrong name breaks every flow's view.

## Rules

* **Schemas have no version** in their address, as in `spring-security.xsd`. Spring Security stops
  the portal at startup for the schema of an older version.
* **`commons-logging` stays out.** Spring asks for it, but `jcl-over-slf4j` has the same classes and
  sends the messages to SLF4J. The root `build.gradle` excludes it everywhere.
* **Jackson 3 (`tools.jackson`) stays out of the web application.** Spring would use it in place of
  Jackson 2, and the JSON would change.
* **Redirect with `sendRedirect(String)` only.** Servlet 6.1 has more forms, with a status or a
  buffer flag. The response wrappers of Spring Session 4.2.0 and Spring Security 7.2.1 don't
  override those, so the session may not be saved and headers may be missing. Check this again at
  each upgrade.
* **Inject a generic DAO as `Dao<? extends Thing>`.** Spring compares the type arguments, and the
  bean is a `Dao<ThingImpl>`. `GenericInjectionPointsTest` checks every injection point.
* **An address under `/api` may end in a slash**, although Spring MVC doesn't match one by itself.
  `TrailingSlashConfiguration` has the `UrlHandlerFilter` for this, and `web.xml` maps it to
  `/api/*`.
* **The key of `@Cacheable` doesn't read a property of a `Class` argument**, such as `#type.name`.
  Overlapping calls could fail on it (MOD-I392). `EntityTypes` shows another way.
* **Required properties of XML beans** are checked in `afterPropertiesSet`. `RequiredPropertiesTest`
  covers the beans that a site may declare.

## The tests of the configuration

They are in `uPortal-webapp`, package `org.apereo.portal.spring.context`. Run them first with a new
Spring version, because they find removed settings before a portal starts:

```bash
./gradlew :uPortal-webapp:test --tests "org.apereo.portal.spring.context.*"
```

`SpringXmlContextsTest` loads every Spring XML file in the groups that the web application has: the
root context (`properties/contexts/*.xml`), a child for each `DispatcherServlet` in `web.xml` and
for each portlet in `portlet.xml`, the view definitions, the test contexts and the Web Flow
definitions. It fails for a file under `properties/contexts` that no group loads, and for a servlet,
filter or listener class in `web.xml` that is missing.

`SpringXmlContextValidator` only reads the definitions, so it runs as a plain unit test.
It validates each file against its schema and runs the namespace handlers, the `@Configuration`
classes and the placeholders. For each bean, inner ones too, it checks these:

* The class loads, and a constructor or factory method fits the arguments.
* Each property has a setter, and each bean that it refers to exists.
* The init, destroy and lookup methods exist.

`SpringXmlContextValidatorTest` has a deliberate fault for each kind. Add one when you add a check.

The validator can't see what a bean does when it is created, or what `@Autowired` finds. For that
you need a running portal with the browser tests and the HTTP replay of uPortal-start.

## A portal without events

To find out whether the portal's events cause a problem, start the portal with the Spring profile
`stub-events`. A site turns it on with `SPRING_PROFILES_ACTIVE=stub-events` in the environment of
Tomcat, or with `-Dspring.profiles.active=stub-events` in `CATALINA_OPTS`. The portal then
doesn't record events for the statistics, so don't use the profile in production.

The profile also changes what a browser gets:

* `up.analytics.portletData` in the page is empty, because that data comes from the events. Google
  Analytics doesn't get the views of portlets, and it gets the window ID instead of the fname for a
  click on an external link in a portlet.
* `POST /api/analytics` answers 201 even for a type or an address that it otherwise refuses with 400.

## Threads that render portlets

Each portlet of a page renders in a worker of its own, on the bean `portletThreadPool` in
`portletContainerContext.xml`. The pool has 100 core threads, at most 1,200, and no queue. The
settings start with `org.apereo.portal.portlet.worker.threadPool`.

Virtual threads would save operating system threads, and they don't make a page faster. This was
measured on 4 cores with Java 21. The page had 10 soffits that each wait for 1 second, with 40 users
at once:

| Workers | Pages per second | 95th percentile | OS threads | Memory of the process |
| --- | ---: | ---: | ---: | ---: |
| Pool of platform threads | 33.0 | 1,326 ms | 558 | 2,460 MB |
| Virtual threads | 34.1 | 1,301 ms | 151 | 2,358 MB |

With 150 users both stop near 23 pages per second, because the CPU is busy. With up to 8,000
threads, the database pool `PortalDb` (100 connections) ran out. At that time a page kept a connection
while its portlets rendered. It [no longer does](hibernate.md#database-connections), and the test wasn't
repeated.

A change to virtual threads needs these first:

* **Another design of `HungWorkerAnalyzer`.** It casts the pool to `ThreadPoolExecutor` and compares
  the hung workers with the pool's maximum. An executor with one virtual thread per task has no
  maximum. `jmxContext.xml` exports the pool's numbers as `PortletThreadPool`.
* **A limit on concurrent pages** that fits the database pool.
* **Java 24 or later**, where a `synchronized` block no longer holds the carrier thread (JEP 491).

A `ThreadPoolExecutor` with a factory for virtual threads keeps its maximum size, so it gains
little.

## Spring features that uPortal doesn't use

These were read against the code and rejected. The reasons may save you the attempt.

| Feature | Reason |
| --- | --- |
| A bulk move of the XML contexts to `@Configuration` | Sites override beans in XML, and the code doesn't get shorter. Convert a file when you change it anyway |
| Constructor injection everywhere | There are several hundred injection points, a cycle in `RDBMUserIdentityStore`, and beans that XML or a subclass defines. Use it in new classes |
| `ProblemDetail` for REST errors | Page scripts read the bodies that the API has now, such as `response` in `modern-favorite.js` |
| Spring's API versioning | The number in an address such as `/api/v5-0` is the release that added it |
| `@Retryable`, `@ConcurrencyLimit` | Each retry loop is inside other logic that an annotation can't wrap |
| `spring-security-cas` | It replaces three filter declarations. The attributes, the proxy tickets and ClearPass stay uPortal's own |
| `SwitchUserFilter` for impersonation | It keeps the session and decides by role. uPortal needs a new session and a permission for each target user |
| JPA for the layout stores | `RDBMDistributedLayoutStore` has tuned SQL and locks, and the stored layouts would be at risk |
