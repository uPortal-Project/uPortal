# Library upgrades

What a maintainer meets when raising the versions in `gradle.properties` from those of uPortal 6.0,
and why some libraries are held or were replaced. The comments in `gradle.properties` have the
reasons for smaller ones, such as HttpClient 4 and the Hibernate 5 of the old dialects.

The plans of other projects on this page come from their release notes and migration guides, read in
October 2026 and in part again in December 2026. Plans change, so check the current release notes
before you act on one.

`renovate.json` keeps Spring Framework below 7.2, until uPortal uses Jackson 3, and Hibernate ORM below
7.5, because Spring 7.1 supports 7.1 to 7.4. Of Spring Security, Session, Data, LDAP and Web Flow, it
offers patch versions only, because their next minor version can need Spring Framework 7.2. Raise these
limits when you do the upgrade. Renovate offers the projects of Spring as one update, and a new major
version of any other library only after an approval in its dashboard.

## Spring

[Spring in the portal](spring.md) has the rules for the current versions and the tests to run first.
Open-source support for Spring Framework 7.1 and Spring Security 7.2 is planned to end on
2027-12-31.

| Used now | Plan of Spring | What to do in uPortal |
| --- | --- | --- |
| Jackson 2 | Support is deprecated and is to be removed in 7.2 | Move to Jackson 3 before that. See below |
| `RestTemplate` | Deprecated in 7.1, removal in 8.0 | `DefaultTinCanAPIProvider` uses it, with `BasicAuthInterceptor` and `ZeroLeggedOAuthInterceptor`. Sites configure it in `tincanAPIContext.xml`, so the change to `RestClient` needs an upgrade note |
| JUnit 4 runners of `spring-test` | Deprecated in 7.0 | All tests use Jupiter, and `SpringExtension` where they need it |
| `<mvc:annotation-driven>` | Deprecated, with no date for the removal | It is in `GoogleAnalytics-portlet.xml`, `analyticsEventsServletContext.xml`, `healthCheckServletContext.xml` and `mvcServletContext.xml`. `<bean>` isn't deprecated |

A new major version of Spring Security can't read the sessions that the old one stored in Redis.
Plan for users to sign in again.

### Jackson 3

This is the largest item. More than 50 classes use `com.fasterxml.jackson.databind`. The points
where Spring meets it are the views in `mvcViews.xml` and `JsonLibCompatibleJsonView`.

Jackson 3 has other defaults. It sorts properties by name and writes dates as ISO-8601 text. That
changes the answers of the REST API and the JSON of the portal events in the database. So set the
defaults of Jackson 2 on the `JsonMapper`, and compare the output before and after. The annotations
stay in `com.fasterxml.jackson.annotation`.

Move all of it in one step. When both versions are on the class path, Spring takes Jackson 3.

## Hibernate

Spring 7.1 supports Hibernate 7.1 to 7.4. Hibernate 8.0 is for Jakarta Persistence 4.0, so it needs
a Spring version that supports that. It was a beta when its guide was read. The guide has these
changes that uPortal would meet:

* **Times.** `hibernate.type.java_time_use_direct_jdbc` becomes `true`. The portal stores times in
  UTC with `hibernate.jdbc.time_zone=UTC`, and the converters in `org.apereo.portal.dao.usertype`
  build their values for that. Set the property to `false` first, then let
  `JavaTimeColumnStorageTest` decide.
* **Statements.** `@NamedQuery` can't hold an update or a delete any more. `PortletCookieImpl` has
  one, which becomes a `@NamedStatement`.

[Hibernate in uPortal](hibernate.md#raise-the-version) has the steps and tests for each upgrade. Two
points belong to every one of them:

* **Keep `hibernate.criteria.copy_tree=false`.** The DAOs keep their Criteria queries in fields.
  Hibernate copies each query by default and then misses its plan cache. On 7.4.18, a query with two
  fetches took 81 microseconds with the copy and 41 without.
* **Don't run `hbm2ddl update`** on an existing database. It matches keys by name and can add a
  second one.

## Libraries that are held

### Guava stays on a `-jre` version

On JDK 24 and later the JVM warns when a class uses the memory methods of `sun.misc.Unsafe`, and a
later JDK removes them (JEP 471, JEP 498). The `-android` variant of Guava uses them. This was
measured on JDK 25 with futures, a cache with statistics, `UnsignedBytes.lexicographicalComparator`
and `Hashing.farmHashFingerprint64`:

| Version | Uses the methods in |
| --- | --- |
| 32.0.0-android to 33.4.0-android | all four |
| 33.6.0-android, 33.8.0-android | the cache, the comparator and the hash |
| 33.4.5-jre, 33.4.8-jre, 33.8.0-jre | none |

To find other users of these methods, start the JVM with `--sun-misc-unsafe-memory-access=debug`,
which reports each use, or with `=deny`. With `deny`, the portal starts on JDK 25 and users can sign
in.

## Libraries that were replaced

* **resource-server.** Its classes are now part of uPortal ([upgrade
  guide](../../UPGRADING-6.0.md#the-resource-server-classes-are-part-of-uportal-and-the-page-cache-is-gone)),
  and [`.gz` files](theme-and-skins.md#why-there-are-gz-files) took the place of its page cache. The
  build still uses `resource-server-core` to aggregate the skin files, and that is why it needs JAXB
  2.
* **Commons Lang 2.** uPortal uses Commons Lang 3, and `checkWarRemovedLibraries` fails when a library
  brings version 2 back. For a check of an argument, use Spring's `Assert`, which throws an
  `IllegalArgumentException` for null. `Validate` of Commons Lang 3 throws a `NullPointerException`.
* **Cernunnos.** It ran the import and export scripts, and read the SmartLDAP groups. Java classes do
  both now. It brought several old libraries, and `checkWarRemovedLibraries` has the list. jaxen stays,
  because dom4j needs it for XPath. Version 2.1.0 finds the same nodes as 1.1.1 for the XPath
  expressions of uPortal. It only returns the attributes of an element in another order.
* **portlet-jdbc-util.** `org.apereo.portal.jdbc.TomcatDataSourceFactory` took its place. It extends the
  pool's own `PoolProperties`, so it has the new settings of Tomcat JDBC too. `tomcatJdbcVersion` has
  the version of the pool. Before you raise it, compare the defaults: from 7 to 11, `validationInterval`
  went from 30 to 3 seconds and `SlowQueryReport` stopped logging failed queries. `datasourceContext.xml`
  sets both.
* **person-directory.** [ADR 0019](../adr/0019-read-user-attributes-with-uportals-own-interface.md) says why.
  `uPortal-persondir` has thin classes with its names, for the XML files of sites. The build excludes the library, so
  that no other one brings it back and the names exist once.
* **Commons Math 3.** The classes in `org.apereo.portal.events.aggr.stat` compute the statistics. Rows in
  the database go on from their columns, so the formulas can't change. `JpaStatisticalSummaryTest`
  compares them with values recorded from Commons Math 3.6.1.
* **net.oauth.core:oauth.** `ZeroLeggedOAuthInterceptor` signs with the `Mac` of the JDK. Its test has the
  example of RFC 5849 and signatures recorded from the old library.
* **Commons Collections 3 and Commons BeanUtils.** BeanUtils brings Collections 3, so both went together.
  `FillingMap` took the place of `LazyMap` in the forms of the portlets. It creates a missing value on
  `get` only, so a form page that asks for a new name gets an empty attribute.
* **jasypt.** See [Passwords and encryption](passwords-and-encryption.md).
