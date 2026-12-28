# Change register of uPortal 6.0

Code, tests and docs of uPortal and uPortal-start cite numbers such as `MOD-I101`. This page says what
each number stands for. `MOD-D` is a decision, `MOD-I` a change, a corrected fault or a known limit,
and `MOD-Q` a question with its answer. To find where a number is used, run `git grep MOD-I101`.

The [upgrade guide](../UPGRADING-6.0.md) says what a site has to do, the [decision records](adr/README.md)
give the reasons of the large decisions, and the [pages on how parts of uPortal work](internals/README.md)
describe them in detail. Paths without a repository name are in uPortal, except where the text says
uPortal-start. Numbers that are missing were never used.

## Decisions

| Number | Area | What it is |
| --- | --- | --- |
| MOD-D1 | Platform | uPortal 6.0 moves fully to Jakarta EE, on Spring 7, Hibernate 7 and Tomcat 11. The last `javax` versions were turned down because Spring 5.3 no longer has open-source support. |
| MOD-D2 | Release | The Jakarta move is a new major version, uPortal 6.0, made of small changes that each pass the checks. It is no 5.x release because the Java baseline and the servlet namespace both change. |
| MOD-D3 | Build | The build moved to Gradle 9 while uPortal still compiled for Java 11, so the build tools and the Java baseline changed in separate steps. The code now compiles for Java 21. |
| MOD-D4 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-D5 | Platform | Spring and Hibernate move together through versions that support each other, from Spring 4.3 with Hibernate 5.2 up to Spring 7.1 with Hibernate 7.4. A failure can then be traced to one step. |
| MOD-D6 | Platform | The upgrade to 6.0 goes in ordered steps, and each has to pass the unit, portal, database and admin tests. uPortal 6.0 is released on Tomcat 11 only, and it needs Java 21 or later. |
| MOD-D7 | Tests | The unit and Playwright results of the unchanged portal were recorded as the starting point for comparing later changes. |
| MOD-D8 | uPortal-start | uPortal-start takes its Tomcat and HSQLDB ports from build properties, so several portals can run side by side. Playwright specs cover the admin tools and import and export. |
| MOD-D9 | Portlets | The bundled `javax` portlet WARs run on a Jakarta Tomcat after Tomcat's migration tool converts them at build time. Problems with Tomcat 11 and Java 25 are fixed separately, because they don't come from the rename. |
| MOD-D10 | Database tests | uPortal-start has a database harness, `tests/db/harness.sh`, that compares a portal's schema and row counts with recorded snapshots on each supported database. CI fails when they differ. |
| MOD-D11 | Database | uPortal 6.0 has an improved schema, and a copy tool fills it from a 5.17 database on any supported vendor. The tool only reads the old database, so a site can go back to it. |
| MOD-D12 | Database | The index set of 6.0 is checked with a generated large-campus workload in uPortal-start (G-index). The check fails on full scans of large tables, foreign keys without an index and redundant indexes that its allowlist doesn't name. |
| MOD-D13 | Portlets | uPortal-start fixes the bundled portlets' problems with Tomcat 11, such as old JSTL jars, while it builds the overlays. Fixes in the portlets' own repositories can follow during 6.x. |
| MOD-D14 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-D15 | CI | Merged changes have to pass CI, and zizmor and actionlint check the workflow files. |
| MOD-D16 | CI | CI runs uPortal's database tests, the uPortal-start harness and the copy tool on real database servers as well as on HSQLDB. Differences between vendors then show up before a release. |
| MOD-D17 | Build | Both repositories build with Gradle 9.8, and Spotless formats uPortal's Java code. The unused JMeter plugin is gone from uPortal-start, and `verGJF` and `goJF` still work as aliases in uPortal. |
| MOD-D18 | Portlets | REST APIs with web components replace uPortal's built-in portlets one by one, through a `WebComponent` channel type. Portlets that aren't converted yet, such as Statistics and Login, still run on the copied Spring Portlet MVC classes. |
| MOD-D19 | Portlets | Each built-in portlet is replaced by the kind of page that suits it. Widgets inside portal pages become web components with a REST API, and full-page admin tools become Spring MVC pages with Thymeleaf under `/uPortal/admin/`. |
| MOD-D20 | Web components | The web components in `uPortal-webcomponents` are built with Vite+ and tested with Vitest in a real browser. Every file needs 90% test coverage, and axe checks the accessibility of their states. |
| MOD-D21 | User interface | Bootstrap stays the base of the theme, with Bootstrap 6 as the target. The web components and the admin pages already use a pinned Bootstrap 6 alpha, while the Respondr skin around them uses Bootstrap 5.3. |
| MOD-D22 | Platform | Where a Spring project offers a good replacement for an old library, uPortal uses it, as with Spring's cache API and password encoder. Sessions in Redis use Spring Session with the Lettuce client. Pluto and the XSLT rendering stay because no Spring option replaces them. |
| MOD-D23 | CI | CI runs the database tests, the uPortal-start harness and Playwright on several database vendors, and any schema difference fails the run. MOD-D25 sets the versions. |
| MOD-D24 | Database tests | This planned to test the oldest supported and the newest version of each database. MOD-D25 replaced it: 6.0 supports current servers only. |
| MOD-D25 | Database | uPortal 6.0 needs at least PostgreSQL 18, MySQL 9.7, MariaDB 12.3, SQL Server 2025 or Oracle 23.26, with HSQLDB 2.7.4 for development. Older servers serve only as sources for the copy tool, so 6.0 has no workarounds for them. |
| MOD-D26 | Portlets | The Spring Portlet MVC and Web Flow portlet classes that uPortal uses are now in its own module, `uPortal-spring-portlet`, because Spring dropped them. Their packages start with `org.apereo.portal.spring`. |
| MOD-D27 | Static analysis | CI fails on any SpotBugs or FindSecBugs finding that a module's baseline in `config/spotbugs/baseline/` doesn't list. NullAway fails the compile on null errors in packages marked `@NullMarked`. |
| MOD-D28 | Database | The copy tool is a separate Spring Boot command-line program, `uPortal-db-migrate`, that uPortal-start runs as `./gradlew dbMigrate`. It copies between database vendors and then checks the rows of each table and the id generators. |
| MOD-D29 | Tests | The tests for 6.0 use what 5.17 does as the reference for stored data, queries, event statistics, exports and HTTP answers, and a difference fails unless it is recorded as intended. The decision also added the property and mutation tests of the copy tool, the rules against retired APIs, the tests with a pair of servers, and those for browsers, accessibility, SQL counts and load. A test that passes only on a retry fails the run. |
| MOD-D30 | CI | A slow workflow that somebody starts by hand on a topic branch runs a smaller set of jobs than on the integration branch, with PostgreSQL 18 as the only database server. This leaves runners free for other branches. MOD-D64 says what a push runs. |
| MOD-D31 | Web components | Web components keep their state in XState machines, connected to Lit by a small controller of uPortal's own. Tests can then drive a component through each of its possible states. |
| MOD-D32 | CI | CI checks that the subject of each new commit follows Conventional Commits and has at most 72 characters. It skips merge commits and what a merge of another project's history brings in. A change of our own that comes in through a merge commit fails the check. |
| MOD-D33 | Persistence | The move from Hibernate 4.3 to 5.2 kept the 5.17 schema and stored values unchanged, so any difference counted as a bug. uPortal now runs on Hibernate 7.4 with the schema of 6.0. |
| MOD-D34 | Statistics | Apache ECharts is chosen to replace Google Charts, which a site can't host itself. uPortal already builds the chart data with its own `ReportTable` in place of `google-visualization-java`, and the report pages still draw with Google Charts. |
| MOD-D35 | CI | CI checks commit messages and the 6.0 docs with Vale, the `ai-tells` rules and uPortal's own style, through `.github/scripts/vale.sh`. Any finding fails the check. |
| MOD-D36 | Docs | Architecture decisions are recorded one per file in `docs/developer/adr`, in the MADR format, in place of one large RFC. Each decision can then be reviewed and accepted on its own. |
| MOD-D37 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-D38 | Spring | A test, `SpringXmlContextsTest`, loads every Spring XML context. The servlet contexts use `RequestMappingHandlerMapping`, because Spring 5 removed the older mapping class. |
| MOD-D39 | Tests | The property tests of the copy tool, `uPortal-db-migrate`, keep using the jqwik library, whose EPL-2.0 license allows this use. |
| MOD-D40 | Sign-in | uPortal-start signs users in with uPortal's own login form by default and no longer deploys CAS 3.6. `authMode=cas` turns on CAS, with a site's own server or a CAS 8 container for development. |
| MOD-D41 | Database tests | uPortal-start's CI runs the index check of MOD-D12 on PostgreSQL 18, and its nightly set adds MariaDB 12.3. `docs/g-index.md` in uPortal-start lists the indexes it recommends, and only some of them are in the 6.0 schema. |
| MOD-D42 | Search | Search is a web component over `/api/v6-0/search`, and all results come from providers on the server, including a configurable remote JSON provider. Unlike in 5.17, portlets can't add results through portlet events. |
| MOD-D43 | Tests | Uses of retired APIs may not increase: `check-freeze-store.py` fails CI when a change adds an entry to the list of recorded uses in `archunit_store`. |
| MOD-D44 | Database | Text columns on SQL Server are `nvarchar`, so they keep text in any script. In 5.17 they are `varchar`, which keeps only windows-1252 on the default collation. |
| MOD-D45 | Users | The password forms check the confirmation, ask for the current password and give every user name the same answer. Password reset links expire after one hour by default. |
| MOD-D46 | Users | Self Edit Account and Reset My Layout are web components on top of REST APIs. The user name and password fields sit in the page's own DOM with `autocomplete` hints, so password managers can fill them. |
| MOD-D47 | Tomcat | Tomcat's own error pages in uPortal-start don't show the server version. Known accessibility violations are listed in `tests/a11y/baseline.ts`, and entries may only be removed. |
| MOD-D48 | Database | The connection pools keep their default limit of 100 each until the way uPortal holds connections has changed. Reading a cached portlet definition no longer takes a connection (MOD-I243), but a page seems to use one until its portlets are rendered (MOD-I244). |
| MOD-D49 | Validation | A field where people type text accepts any Unicode text. Only identifiers that the portal puts in URLs or keys, such as fnames, limit their characters, and the error message lists the allowed ones. |
| MOD-D50 | Web components | Each message of a web component has English, Spanish and French text, and a test fails when one is missing. The other bundles show English for new messages until someone translates them. |
| MOD-D51 | Web components | A site can run the web components in another language by adding a message bundle and its locale, without code changes. The components follow the locale for plurals, numbers, dates and reading direction. |
| MOD-D52 | Theme | Pages and web components have to fit screen widths from 320 to 1920 pixels without sideways scrolling, cut-off text or overlaps. Browser tests in uPortal-start (`tests/layout`) measure this. |
| MOD-D53 | CI | A CI run should take less time and have a readable log. Besides `master`, only the branches in `branches.sh` save a Gradle cache, from one job for each operating system. The logs of compiling and of the data import are short. MOD-D57 and MOD-D64 say which jobs a branch runs. |
| MOD-D54 | Cluster | When a network split heals, each server empties its caches, except those with `keep-on-clear-all`. An entry that missed a removal during the split doesn't stay. A server that joins or leaves normally clears nothing, and `org.apereo.portal.cache.clearCachesOnMerge=false` turns this off. |
| MOD-D55 | CI | CI runs the Zulu and Corretto builds only in the nightly set, and the lint and web component checks run once per build. Jobs then wait less for a free runner. |
| MOD-D56 | Caching | The portal caches in Caffeine and sends removals to other servers over its own JGroups channel, because Hibernate 6 and Spring 6 no longer support Ehcache 2. |
| MOD-D57 | CI | A change is merged only after the full set of jobs passed for the same files on a staging branch in both repositories. Topic branches run too few jobs to show every fault. |
| MOD-D58 | CI | `.github/scripts/branches.sh` defines the branch names that the workflows treat differently: the integration branch, staging branches and topic branches. |
| MOD-D59 | Jakarta | The switch from `javax` to `jakarta` was made on Hibernate 5.6 for Jakarta with Spring 6.2, before the move to newer Hibernate versions. That kept two large changes apart, and 6.0 now runs on Hibernate 7.4. |
| MOD-D60 | CI | The job that counts SQL statements runs in every run of the Integration workflow of uPortal-start, because a new version of a library alone can raise the counts. A staging result that has expired isn't accepted for a merge. |
| MOD-D61 | Several areas | uPortal has no Swagger UI, and person-directory stays at 1.8.16. A request with the session id from before sign-in is refused, and a layout action on a node that no longer exists answers 400. |
| MOD-D62 | Portlets | It is undecided whether 6.0 stops bundling esup-filemanager, cas-proxy-test-portlet and ResourceServingWebapp. uPortal-start still bundles all three, and the WAR transform works for each. |
| MOD-D63 | Layout | Web components multiply their sizes by the CSS property `--up-rem-scale`. Respondr sets it to 1.4 for its 10 px root font, and a skin with another root font size sets its own. A deleted portlet no longer removes the nodes after it, and layout exports keep the preferences of a user's own portlets. |
| MOD-D64 | CI | A push to a topic branch runs only the `CI` and `Workflow lint` workflows, and a newer push cancels the older run. The staging branch runs the slow jobs, so running them twice only added waiting time. |
| MOD-D65 | CI | The macOS build runs only in the nightly set, because GitHub often has no Mac runner free. Merges don't wait for it. |
| MOD-D66 | Layout | Users can sign in while the layout of a fragment is missing, and they keep their changes to it. Those with such changes get a 409 when they change their layout, until the fragment is back or its audience leaves them out. |
| MOD-D67 | Portlets | uPortal 6.0 has no CC/PP support, because that API has no Jakarta release. A portlet that reads the CC/PP profile gets null, as it did in 5.17 without a CC/PP library. |
| MOD-D68 | uPortal-start | `uPortalVersion` chooses the platform in uPortal-start. A released uPortal 5, or a site's own build of one up to 5.17.9, gets Tomcat 9 and unchanged WARs, and any other version gets Tomcat 11 and WARs transformed to `jakarta`. `jakartaTransform` overrides the choice, which a site's own build of a later 5.17 needs. |
| MOD-D69 | Marketplace | Rating a portlet needs a sign-in. For a guest, `POST` to the rating API answers 401 and `getRating` has no rating, while ratings that guests stored earlier stay until a site removes them. |
| MOD-D70 | Groups | The older LDAP group store, `LDAPGroupStore`, is gone. SmartLDAP and PAGS cover the same needs, and `docs/MOVE-LDAP-GROUPS.md` describes the move. |
| MOD-D71 | Portlets | After a start, a portlet gets 5 times its timeout for its first executions, where 5.17 gives 20 times. A portlet that hangs then holds up a page for a shorter time, and `org.apereo.portal.portlet.extendedTimeoutMultiplier` changes the factor. |
| MOD-D72 | Tomcat | uPortal 6 runs on Tomcat 11, and uPortal-start refuses Tomcat 10.1 for it. The move came before Spring 7, so that the cause of a failure was clear. |
| MOD-D73 | Database | The tables `UP_GROUP_MEMBERSHIP`, `UP_PERSON_ATTR` and `UP_LAYOUT_STRUCT` have an index for lookups by member, account and user. On a large campus these lookups read whole tables without one. |
| MOD-D74 | Upgrade | Every site moves to 6.0 with a new database that the copy tool fills from the 5.17 database. An upgrade in place is not supported, so the schema can change without scripts for each database. |
| MOD-D75 | Database | The 6.0 schema has the changes that `docs/developer/internals/database-schema.md` lists, such as readable key names, timestamps with microseconds, and `nvarchar` on SQL Server. Any other change needs its own decision. |

## Changes, faults and limits

| Number | Area | What it is |
| --- | --- | --- |
| MOD-I1 | Schema | The tools that create the schema for `dataInit` used Hibernate 4 APIs that later versions removed. `DataSourceSchemaExport` and `HibernateDbLoader` now work with Hibernate 7.4. |
| MOD-I2 | Portlets | The built-in portlets use Spring Portlet MVC, which Spring 5 removed. uPortal now has its own copy in `uPortal-spring-portlet`, and many of these portlets became web components or admin pages. |
| MOD-I3 | Portlets | Spring Web Flow 2.5 removed its portlet support, which the built-in flows need. uPortal has its own copy in `uPortal-spring-portlet`, and most admin flows were replaced by admin pages. |
| MOD-I4 | Caching | The portal used Ehcache 2 directly in many classes, and Spring 6 and Hibernate 6 no longer support it. The caches now use Spring's cache API with Caffeine, and removals go to other servers over JGroups. |
| MOD-I5 | Dates | Dates used Joda-Time, stored through Jadira types that do not work with Hibernate 6. uPortal now uses `java.time`, and both libraries are gone. |
| MOD-I6 | Portlets | Apache Pluto and the portlet API exist only for `javax.servlet`. uPortal builds its own copy of both in `uPortal-pluto`, which keeps `javax.portlet` and runs on `jakarta.servlet`. |
| MOD-I7 | Build | Gradle 6.9.4 and the old versions of google-java-format and Error Prone did not run on current JDKs. The build now uses Gradle 9.8 with current versions of both and needs JDK 21 or later. |
| MOD-I8 | uPortal-start | uPortal-start accepted only Java 8 and 11, and its Docker images used Java 8. It now accepts Java 21 and 25 for the portal, and the images use Java 21. |
| MOD-I9 | uPortal-start | uPortal-start bundled Tomcat 8.5 and a CAS 3.6 server. It now installs Tomcat 11 and signs users in with the portal's own login form, and CAS 8 is an option. |
| MOD-I10 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I11 | Docs | `AGENTS.md` gave another Hibernate version than the one the build used. It now gives the version in the build. |
| MOD-I12 | Spring | uPortal defined classes of its own inside `org.springframework` packages. They moved to uPortal's packages or are gone. |
| MOD-I13 | Build | No module of uPortal uses `uPortal-hibernate3-dialects`, but the Announcements, Bookmarks, Calendar and NewsReader portlets still do. uPortal keeps publishing it for them. |
| MOD-I14 | Persistence | Many entities declared a sequence generator and a table generator under one name, which newer Hibernate versions read differently. The unused table generators are gone, and the sequences keep their names and increments. |
| MOD-I15 | Spring | Nearly all Spring XML files named a fixed version of the Spring schemas, which newer Spring versions can refuse. They now use the schemas without a version. |
| MOD-I16 | Portlets | Apache Pluto is retired and has no Jakarta release. uPortal builds a copy of Pluto 2.1 in `uPortal-pluto`, with `javax.portlet` on `jakarta.servlet`. |
| MOD-I17 | Portlets | PortletMVC4Spring needs a Portlet 3 container and has no release for Spring 7. uPortal uses its own copy of Spring's Portlet MVC in `uPortal-spring-portlet`. |
| MOD-I18 | Portlets | The tools that convert WARs to Jakarta leave `javax.portlet` as it is. uPortal provides a portlet API with `javax.portlet` names built against `jakarta.servlet`, so converted portlet WARs link to it. |
| MOD-I19 | Soffit | The Soffit connector, `SoffitConnectorController`, is itself a portlet. Soffits still need the portlet container in uPortal. |
| MOD-I20 | Roadmap | 6.0 goes further than the published roadmap, with Jakarta, Tomcat 11 and Spring 7 in one version. The ADRs give the reasons so that the community can discuss them. |
| MOD-I21 | Build | Open upstream pull requests already covered a newer Gradle and the move to Spotless. The 6.0 build follows their choices and goes on to Gradle 9.8. |
| MOD-I22 | Architecture | `docs/architecture/subsystem-analysis.md` recommends first steps for splitting up uPortal. Pluto now has modules of its own, while the Soffit connector is still a portlet and no schema migration tool is in use. |
| MOD-I23 | Persistence | In 5.17, SQL Server, MySQL and MariaDB keep each id generator in a one-row table. In 6.0 SQL Server and MariaDB use real sequences with the same names, and only MySQL keeps the tables. |
| MOD-I24 | Database | On PostgreSQL, 5.17 stores event data as large objects and keeps only their numbers in text columns, so `vacuumlo` deletes data in use. In 6.0 the columns contain the text itself. |
| MOD-I25 | Persistence | Newer Hibernate versions would have turned the column for portlet preference values into a large object. `PortletPreferenceImpl` now maps it as long text, so it keeps its type. |
| MOD-I26 | Persistence | Newer Hibernate versions change the defaults for times, booleans, sequence names and increments. uPortal's own dialects, mappings and `hibernate.properties` set these types and names, and `docs/developer/internals/database-schema.md` lists each change of the 6.0 schema. |
| MOD-I27 | uPortal-start | The HSQLDB in uPortal-start was too old for current Hibernate versions. uPortal-start now uses 2.7.4, the same version as uPortal. |
| MOD-I28 | Tools | The build doesn't use the OpenRewrite recipes for Spring and Hibernate, because they have a source-available license and cover only simple renames. |
| MOD-I29 | Spring | Newer Spring Security versions refuse XML files that name an old version of its schema. The security files now use the schema without a version. |
| MOD-I30 | Build | Spring 6.1 and later need the names of method parameters in the class files. The build compiles with `-parameters`, and overlays with their own code need the same. |
| MOD-I31 | JSON | Spring 7 prefers Jackson 3 and will drop Jackson 2 in version 7.2. uPortal still uses Jackson 2, and a move has to keep the JSON that is stored in the database unchanged. |
| MOD-I32 | Sessions | Sessions that 5.17 stored in Redis cannot be read by 6.0. Everyone is signed out once at the upgrade. |
| MOD-I33 | CI | A newer `actions/setup-java` dropped the Java distribution that CI used. CI now uses Temurin. Zulu and Corretto run only when somebody starts `CI` by hand with `nightly` ticked, because that workflow has no schedule. |
| MOD-I34 | Logging | The build names SLF4J 1.7.36, while Logback needs SLF4J 2. The dependency resolution picks SLF4J 2, so logging works. |
| MOD-I35 | Tomcat | Support for Tomcat 9.0 ends in 2027. uPortal 6 runs on Tomcat 11, and uPortal-start keeps Tomcat 9 for uPortal 5 only. |
| MOD-I36 | Sign-in | Current CAS servers cannot share a Tomcat with a `javax` portal, and CAS 3.6 is past its end of life. uPortal-start signs users in with the portal's own form and offers CAS as an option on a server of its own. |
| MOD-I37 | Search | Lucene 10 needs the search index to be built again. uPortal stays on Lucene 8.11 for now. |
| MOD-I38 | Libraries | Some libraries have few or no releases. jasypt and commons-fileupload are gone from uPortal. person-directory stays as a library at 1.8.16, and uPortal has its own copies of five of its classes in `org.apereo.portal.persondir.support`. |
| MOD-I39 | Caching | Ehcache 3 has no JGroups replication, and Infinispan was the first candidate for clusters. uPortal uses Caffeine with its own channel for removals over JGroups. |
| MOD-I40 | Portlets | Spring Web Flow has had no portlet support since version 2.5. uPortal has a copy of that code for Web Flow 4.0, and most admin flows were replaced by admin pages. |
| MOD-I41 | Tests | Several browser tests in uPortal-start failed against 5.17 too. They were corrected first, so that a failure on 6.0 points to a change. |
| MOD-I42 | JSON | Jackson 3 orders properties and writes dates in another way than Jackson 2. uPortal still uses Jackson 2, and a later move has to keep the old output for stored JSON and the REST API. |
| MOD-I43 | Database | Hibernate 7.4 needs at least PostgreSQL 14, MariaDB 10.6 and SQL Server 2014. uPortal 6.0 asks for newer servers than that, and `docs/UPGRADING-6.0.md` lists them. |
| MOD-I44 | Sign-in | Version 4.1 of the CAS client needs Java 21 and Servlet 6.1. uPortal 6 has both on Tomcat 11 and uses 4.1. |
| MOD-I45 | Logging | Spring 7 logs through commons-logging, which uPortal does not allow. The build leaves that jar out, and `jcl-over-slf4j` sends the messages to SLF4J. |
| MOD-I46 | Tomcat | Newer Tomcat versions accept only 1000 parameters in a request by default, which large admin forms can exceed. uPortal-start sets `maxParameterCount` to 10000 and `maxPartCount` to 50 in `server.xml`. |
| MOD-I47 | Spring | `XStreamMarshaller` and `PropertyPlaceholderConfigurer` still exist in Spring 7. uPortal no longer uses XStream. |
| MOD-I48 | Portlets | uPortal first copied version 4.3 of Spring Portlet MVC and then moved the copy to newer Spring versions. The copy is in `uPortal-spring-portlet`. |
| MOD-I49 | Jakarta | uPortal, Tomcat's `shared/lib` and every portlet WAR have to switch from `javax` to `jakarta` together, because they share classes. uPortal-start transforms the portlet WARs for uPortal 6. |
| MOD-I50 | Startup | With Hibernate 4.3, each start downloaded a DTD from hibernate.org, and a portal without that access did not start. The Hibernate configuration files no longer name a DTD, so nothing is downloaded for them at the start. |
| MOD-I51 | Build | A chart library came only from jitpack.io. uPortal now has its own table model for the statistics reports in `org.apereo.portal.web.report`, and the build no longer uses that repository. |
| MOD-I52 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I53 | Shutdown | After a people search, worker threads of `PersonLookupHelperImpl` kept running and Tomcat did not stop. The threads now end when the portal stops. |
| MOD-I54 | Tests | The browser test of the Web Proxy portlet passed without the proxied page, because it matched the portlet's own title. It now looks for text that only the proxied page has. |
| MOD-I55 | Tests | Some browser tests failed on a machine without internet access. The tests of the resource server now ignore CKEditor's version check, and the Web Proxy tests still need `example.com`. |
| MOD-I56 | Layout | A late request from an earlier page could make a portlet opened by its address disappear from the next page. The choice of that portlet now belongs to each request. |
| MOD-I57 | User Administration | After "Create a User" the next page failed, because the empty lookup of the new name was cached. The admin page now shows a message, but it can take up to 15 minutes until the new account can be opened. |
| MOD-I58 | Admin pages | Links in the permission editor answered 405, and broken markup kept the Delete form of Import/Export from being clicked. Permissions Administration is now an admin page, and the markup of the Delete form is correct. |
| MOD-I59 | REST API | `/api/entity` could not delete users. It now deletes them, with their layouts, permissions and memberships. |
| MOD-I60 | Portlets | Most bundled portlet WARs had JSTL 1.1.2, whose tags fail on Tomcat 11. uPortal-start puts Apache Taglibs 1.2.5 in each of them. |
| MOD-I61 | Portlets | Portlets built on Spring 3 fail on Tomcat 11, because a Spring class uses a JSP API that is gone. uPortal-start patches that class in their WARs. |
| MOD-I62 | Portlets | NotificationPortlet did not deploy on Tomcat 11, because Spring Boot looked for a Tomcat class that is gone. uPortal-start turns off Boot's setup of an embedded server for it. |
| MOD-I63 | Rendering | Recent JDKs turn off extension functions in XSLT, which the theme needs, so no page could render. `TemplatesBuilder` turns them on for the portal's own stylesheets only. |
| MOD-I64 | Portlets | The Calendar and NewsReader WARs contain an `icu4j` jar with a damaged class, and the Jakarta migration tool stops on it. uPortal-start copies that jar unchanged and lists it in `overlays/jakarta-transform-excludes.txt`. |
| MOD-I65 | Portlets | The standard profile of the Jakarta migration tool also renames packages such as `javax.persistence`. uPortal-start uses its own `NarrowProfile`, which renames only servlet, JSP, EL, WebSocket and authentication message packages. |
| MOD-I66 | Portlets | A search for method names does not find portlets that break on removed servlet APIs, because the failures come from removed classes. uPortal-start has a scanner, `RemovedApiScanner`, that reads the class references in each WAR. |
| MOD-I67 | Sign-in | CAS 3.6 runs on a Jakarta Tomcat once it is transformed. uPortal-start still dropped it, because it is past its end of life. |
| MOD-I68 | Tomcat | Newer Tomcat versions ignore some old settings without a message. uPortal-start uses the current name `compressibleMimeType`, and `disableURLRewriting` is gone from the bundled portlets. |
| MOD-I69 | Health check | `DatabaseHealthChecker` runs each check in a thread pool of its own. |
| MOD-I70 | Tests | Several tests create their own XSLT factory and failed on recent JDKs, which turn off extension functions. The build turns these functions on for the tests. |
| MOD-I71 | Search | About the request data in the worker threads of the people search. |
| MOD-I72 | Persistence | The version of uPortal after 5.17.9 hands out ids from the `UP_SEQUENCE` counters in another way than 5.17.9. The copy tool allows for both and sets each generator above the highest id in use. |
| MOD-I73 | Database | uPortal needs `lower_case_table_names=1` on MySQL and MariaDB, because some scripts write table names in lower case. `PortalDialectResolver` now recognizes MariaDB with either driver. |
| MOD-I74 | CI | CI ran only for `master`. The workflows also run for the branches that `branches.sh` names. |
| MOD-I75 | CI | The workflows in both repositories pin each action to a commit, remove the credentials after checkout and have read-only rights by default. `Workflow lint` checks this with zizmor and actionlint. |
| MOD-I76 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I77 | uPortal-start | uPortal-start's `server.xml` sets `maxParameterCount` to 10000, because Tomcat 11's default of 1000 is too low for large portal forms. It also sets `maxPartCount` to 50, which limits the parts of an upload request. |
| MOD-I78 | uPortal-start | The `dataExport` of NewsReader failed because its export script was missing from the portlet's WAR. The NewsReader overlay in uPortal-start now adds the script. |
| MOD-I79 | uPortal-start | The LOB file of the development HSQLDB database grows with each `dataInit`, because `dataInit` doesn't delete the old database files. |
| MOD-I80 | Rendering | JDK 24 and later turn off XSLT extension functions. `TemplatesBuilder` turns them on for the portal, and the build sets a system property for tests that create their own `TransformerFactory`. |
| MOD-I81 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I82 | Cluster | On MySQL and MariaDB, the first use of a cluster lock could fail with "Failed to find or create ClusterMutex". `JpaClusterLockDao` now finds or creates the row in its own transaction. |
| MOD-I83 | Database tests | HSQLDB 2.7 names the indexes behind constraints after the constraint. The recorded HSQLDB schema in uPortal-start has the new names, and its structure is the same. |
| MOD-I84 | Database tests | Current values of Oracle's cached sequences differ between runs. For Oracle, the database harness only checks that a sequence is above the highest id and has the right increment. |
| MOD-I85 | uPortal-start | The CAS overlay always used HSQLDB as its user database, so CAS login failed on other databases. uPortal-start no longer has a CAS data source. |
| MOD-I86 | Tests | `JpaVersionDaoTest` used `ALTER TABLE` forms that SQL Server and Oracle reject. It now uses portable statements and runs on every database. |
| MOD-I87 | Portlets | A session workaround in `ScopingPortletSessionImpl` recognized only Spring's own `DispatcherPortlet`. It now recognizes uPortal's copy of that class too, so it works for built-in and external portlets. |
| MOD-I88 | Portlets | Web Flow 2.4 recognized a portlet context only by Spring's own class. Web Flow has had no portlet support since version 2.5. This has no effect in uPortal, because the flow executor is in the root context of the web application. |
| MOD-I89 | Spring | uPortal carried its own `FixedXMLEventStreamReader` to correct a Spring class. Spring's reader now does the same, so the copy is gone. |
| MOD-I90 | Portlets | A new login during a page render could cause a `NullPointerException` in `PortletPreferencesFactoryImpl`. A missing person or security context now counts as a guest. |
| MOD-I91 | uPortal-start | `dataImport` always failed because `playwright.gradle` looked up a task that didn't exist in that run. The lookup now accepts a missing task, and `dataImport` works. |
| MOD-I92 | Copy tool | Some bundled portlets create their tables when the portal first starts. A target database needs `dataInit` and one portal start before the copy tool can fill it. |
| MOD-I93 | Copy tool | Several bundled portlets take their ids from one shared sequence, `hibernate_sequence`, on PostgreSQL, HSQLDB and Oracle. On MySQL and MariaDB they use auto-increment columns or a table of that name with one row. Rules for the copy tool in uPortal-start handle both. |
| MOD-I94 | Copy tool | The Notification and SimpleContent portlets also keep data in PostgreSQL large objects. `vacuumlo` keeps that data because the columns have the type `oid`, and the copy tool handles them. |
| MOD-I95 | Schema | On MySQL and MariaDB, 5.17 stores timestamps in whole seconds. The 6.0 schema stores six digits of a second there. |
| MOD-I96 | Copy tool | JDBC drivers are not part of the copy tool's jar. The tool loads the driver that the site supplies directly, which avoids conflicts between two copies of a driver. |
| MOD-I97 | Persistence | On Oracle, `SQLNextExceptionLoggerAspect` hid the real database error behind an `IllegalStateException`, so duplicate names answered 500 in place of 400. The original exception now goes on where the driver doesn't allow a new cause, and the log has the next exceptions. |
| MOD-I98 | CI | Maven Central can refuse downloads of CI jobs. The Gradle jobs of both repositories now get its files through Google's mirror, which `central-mirror.sh` sets up. The repository variable `CENTRAL_MIRROR=off` turns the mirror off. |
| MOD-I99 | Cluster | On MariaDB 11.6 and later, a server that lost the race for a cluster lock got a database error. `JpaClusterLockDao` now runs its transactions under READ COMMITTED, and the server simply doesn't get the lock. |
| MOD-I100 | REST API | `EntityService` threw a `NullPointerException` for an unknown entity type. It now returns null when the type is unknown or the id is blank. |
| MOD-I101 | Import and export | An import kept a placeholder date from 1999 in portlet lifecycle entries that should get the current time. They now get the time of the import. |
| MOD-I102 | Persistence | `EntityManagerCacheImpl` logged that its map was missing and then failed with a `NullPointerException`. It now returns after logging. |
| MOD-I103 | Configuration | Concurrent first reads of a portal property could fail with a false `MissingPropertyException`. `PropertiesManager` now publishes the properties only after they are loaded. |
| MOD-I104 | Users | `BasePersonManager` read its map of guest user ids without the lock that writers hold. The map is now a `ConcurrentHashMap`. |
| MOD-I105 | Utilities | `ComparableExtractingComparator` failed when only the first value was null. Null now sorts first, and an error message of `PortletWindowRegistryImpl` names the missing portlet entity's id. |
| MOD-I106 | Build | The build of `uPortal-webapp` rewrote `package-lock.json`. Its npm packages are now installed by `npm ci` of the root project, which leaves the file alone. |
| MOD-I107 | uPortal-start | `dataInit` ran the data tasks of the overlays in parallel, which could deadlock on SQL Server. The tasks now run one at a time. |
| MOD-I108 | uPortal-start | On SQL Server the Feedback portlet doesn't start with the shared dialect setting, which its old Hibernate lacks. It needs `SQLServerDialect` in `feedback.properties`, as the README of uPortal-start explains. |
| MOD-I109 | Copy tool | Copies from SQL Server to MySQL or MariaDB failed verification on tables with timestamps. The check now applies SQL Server's rounding first and the target's precision second. |
| MOD-I110 | CI | GitHub shortens long annotations. The database harness splits a schema snapshot into notices of 4000 characters, and `fetch-ci-snapshot.sh` in uPortal-start joins them again. |
| MOD-I120 | Persistence | A newer Hibernate read the keys of stored maps in another format, so upgraded portals lost data such as the external ids of tabs. The mappings now keep the stored format of 5.17. |
| MOD-I121 | Tests | An assertion in Hibernate 5.2 failed at random in tests, so tests ran without it. Later Hibernate versions no longer have the assertion, and the exception is gone. |
| MOD-I122 | Cluster | Hibernate 5.2 reports a commit after a failed insert differently. `JpaClusterLockDao` rolls back explicitly in that case. |
| MOD-I123 | Persistence | Newer Hibernate defaults for names, dialects and id generation would change the schema. `hibernate.properties` sets uPortal's own choices, and tests compare the generated schema with recorded files. |
| MOD-I124 | Build | Smaller problems of the move to Hibernate 5.2 were corrected, among them an index annotation that Hibernate rejects and libraries that were on the classpath twice. |
| MOD-I125 | Caching | Newer Hibernate versions logged warnings about cache regions and proxies. The regions now have explicit names and settings, and the warnings are gone. |
| MOD-I126 | Database tests | The database harness compares row counts and leaves out the values. `tests/db/equivalence.sh` in uPortal-start compares the exported values of 5.17 and 6.0. |
| MOD-I127 | Portlets | Requests for `layout.json` without a user could cause a `NullPointerException` in `TransientPortletEntityDao`. The DAO now returns null when the layout node or its portlet doesn't exist. |
| MOD-I130 | Security | Every POST, PUT, PATCH and DELETE request to the REST APIs under `/api` needs the CSRF token or a Bearer token. The OIDC addresses for tokens and for user information don't need it. Respondr pages have the token in meta tags for scripts. |
| MOD-I131 | Favorites | "Remove from my favorites" compared functional names by object identity and could miss duplicates. `FavoritesUtils` now compares them by value. |
| MOD-I132 | Web components | Bootstrap 6 alpha's default colors for links, buttons and alerts have too little contrast for WCAG AA. The shared stylesheet of the web components overrides them, and a test checks the contrast. |
| MOD-I133 | Import and export | The importer and the copy tool convert definitions of portlets that 6.0 replaces with web components. Both use the same rules, and the data version stays the same. |
| MOD-I134 | Database tests | Intended changes to the quickstart data are listed in `intended-changes.txt` in uPortal-start. The database harness accepts exactly those differences from 5.17 and fails on any other. |
| MOD-I135 | CI | uPortal-start's data and tests for 6.0 can't pass on released uPortal 5.17. CI skips the browser tests against the released version on the 6.0 branches, and the Integration workflow runs them against uPortal built from source. |
| MOD-I136 | Tests | The lint of uPortal-start failed on `matrix.mjs` because Node's globals weren't declared. The file declares them now. |
| MOD-I137 | Database tests | The portal's scheduled aggregation jobs also run during `dataInit`. On a slow machine they can add rows before the database harness takes its snapshot, and the harness then reports a difference. |
| MOD-I140 | Statistics | If the portal runs in a time zone with daylight saving time, statistics for intervals below a day miss events of the hour that repeats in autumn. Statistics for the whole day are complete. |
| MOD-I141 | Persistence | Several date columns held the local time of the server, so their meaning depended on its time zone. They now hold UTC, and the copy tool converts 5.17's values with `--source-zone`. |
| MOD-I142 | Search | The partial search for portlets could miss names because of upper and lower case, and it ignored "starts with" and "ends with". It now ignores case on every database, respects both options and treats `%` and `_` as plain characters. |
| MOD-I143 | Persistence | `JpaLocalAccountDaoImpl.getAllAccounts()` returned an account once for each attribute value. With the newer Hibernate it returns each account once. |
| MOD-I144 | Persistence | On Oracle, an entity whose collection held an empty string couldn't be deleted. `ElementCollectionDeleteIntegrator` now deletes those rows with their owner. |
| MOD-I150 | Portlets | `PortletContext.getServerInfo()` returned the placeholder `${pluto.version}` in place of Pluto's version. The build now fills in the version. |
| MOD-I151 | Portlets | A portlet request attribute that was removed still appeared in `getAttributeNames()`. Setting an attribute to null now removes it. |
| MOD-I152 | Portlets | `PortletPreferences.getValues(name, def)` returned an empty array for a preference without a value in `portlet.xml`. It now returns the default, as the portlet specification asks. |
| MOD-I153 | Portlets | uPortal doesn't call a portlet's `PreferencesValidator` when the portlet stores its preferences, although the portlet specification requires it. 5.17 has the same limit. |
| MOD-I154 | Import and export | An export of layouts no longer stores a default profile for each user without one. It can still store one for a fragment's owner when the layout refers to a removed fragment. |
| MOD-I155 | Import and export | The import of a portlet definition reads its subscribing groups and ignores its `<user>` subscribers, although the export writes them. 5.17 does the same. |
| MOD-I156 | Portlets | uPortal doesn't share public render parameters between portlets, so a portlet doesn't see a parameter that another one set. 5.17 has the same limit. |
| MOD-I157 | Portlets | On Java 11 and later, a portlet couldn't send an event with a payload unless its WAR contained JAXB. uPortal now uses its own JAXB when the portlet has none. |
| MOD-I158 | Portlets | `cas-proxy-test-portlet` declares an edit mode that it doesn't have, so that mode shows the error portlet. The cause is in the portlet, and the test in uPortal-start expects it. |
| MOD-I159 | Portlets | Some bundled portlets and some sample content lead to errors in the browser console, such as when a portlet appears twice on a page. The portlet modes test in uPortal-start lists the known ones. |
| MOD-I160 | Copy tool | The copy tool refused tables that refer to each other through several nullable foreign keys. It now works out a load order for them. |
| MOD-I161 | Copy tool | The copy tool misread how many digits of a second some MySQL, MariaDB and HSQLDB columns hold. It now reads the precision from the database's own catalog on MySQL and MariaDB. |
| MOD-I162 | Copy tool | A `lob-oid` rule given with `--rules` had no effect. It now applies to the source column and the target column. |
| MOD-I163 | Copy tool | The console summary of the copy tool now lists every conversion that can change a value, such as fewer digits of a second or an empty string that Oracle stores as NULL. |
| MOD-I164 | Copy tool | Source rows that break a constraint of the target stopped a copy halfway. The plan now counts rows that break a NOT NULL, length, unique or foreign key rule, and refuses the copy before it writes anything. Lengths counted in bytes, keys that collide only under the target's collation, and CHECK constraints still fail during the copy. |
| MOD-I165 | Tests | A test that interrupts a copy could start too late, after the copy had finished. It now holds the copy at a known row before it interrupts it. |
| MOD-I166 | Copy tool | Long text with an emoji or another supplementary character could arrive damaged in an Oracle CLOB, and verification then failed the copy. The tool now writes such text with `setClob`, which keeps every character. |
| MOD-I167 | Copy tool | Oracle stores an empty binary value as NULL. The copy tool now reports this conversion and accepts it in the verification. |
| MOD-I168 | Tests | HSQLDB shifts timestamps with a time zone before October 1582. The generated test values start in 1583, and uPortal has no such columns. |
| MOD-I169 | Copy tool | Microsoft's JDBC driver rounds times of day by default, which changed values in copies to SQL Server. The copy tool now writes times into SQL Server as text. |
| MOD-I170 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I171 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I172 | Spring | Several servlet contexts used handler classes that Spring 5 removed, and `PortletRedirectionController` failed with two or more path parameters. They now use `RequestMappingHandlerMapping`, and the parameters work. |
| MOD-I173 | Spring | Web Flow's `ResourceServlet` no longer exists, and uPortal's mapping of it to `/resources/*` is removed. It served nothing that uPortal uses. |
| MOD-I174 | Spring | The JMX exporter used a property that Spring 5 removed. It now sets `registrationPolicy`. |
| MOD-I175 | Portlets | `PortletEntityRegistryImpl` waited for an exception that JPA never throws, so it didn't recover from concurrent changes. It now also catches `ObjectOptimisticLockingFailureException`. |
| MOD-I176 | Spring | An old Spring-WS came in through `portlet-ws-util`. Nothing in uPortal used either library, and both are removed. |
| MOD-I177 | Spring | uPortal's copy of Web Flow's `PortletMvcView` used attribute names of another package than the copied view servlet. The names match now, and a test checks them. |
| MOD-I178 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I179 | Tests | jqwik, the library for property tests, prints a notice that doesn't belong in build output. `JqwikAgentNoticeFilter` leaves it out of the test output of `uPortal-db-migrate`. |
| MOD-I180 | Sign-in | With a local login form, a guest who opened a link to a page got an error 400. The setting `login.refUrlEncoder=local` now sends the guest to the form and then to the requested page. |
| MOD-I181 | Sign-in | A failed local login went to the guest page without a message. With `login.refUrlEncoder=local`, the user returns to the login form and sees the error there. |
| MOD-I182 | uPortal-start | `cas-proxy-test-portlet` never received a CAS proxy ticket, because uPortal-start didn't configure one. uPortal-start now defines `casTicketUserInfoService` and sets the proxy addresses for CAS. |
| MOD-I183 | Tests | The lint of uPortal-start failed on `matrix.mjs`, and CI didn't run it. The file is corrected, and CI runs `npm run lint`. |
| MOD-I184 | Schema | A login with a local account read the whole table `UP_PERSON_ATTR`. With the index on `USER_DIR_ID` in the 6.0 schema, it reads only that user's rows. |
| MOD-I185 | Statistics | The Statistics and Portal Activity portlets find the groups in use with a query over whole aggregation tables (`JpaBaseAggregationDao.getAggregatedGroupMappings`). The query takes longer as the statistics grow. |
| MOD-I186 | Schema | The lookup of a member's groups had no index. The 6.0 schema has an index on `UP_GROUP_MEMBERSHIP` that starts with `MEMBER_KEY`. |
| MOD-I187 | Schema | `UP_RAW_EVENTS` has indexes that uPortal's queries don't use, one of them on the `AGGREGATED` flag. They make writes of events slower at large sites. |
| MOD-I188 | Schema | Some foreign keys to rows that uPortal purges or deletes have no index of their own, such as those to portal cookies and unique strings. MySQL and MariaDB create such indexes themselves. |
| MOD-I189 | Schema | The MariaDB schema of 5.17 has 43 foreign key indexes that repeat or are covered by other indexes. The 6.0 build doesn't create them. |
| MOD-I190 | Database | The portal and its portlets together can need more than PostgreSQL's default of 100 connections. `docs/connection-budget.md` in uPortal-start explains how to set the limit. |
| MOD-I191 | Persistence | Rows with the same sort key could come back in any order. Sorted queries now end with a unique key, so the order is the same each time and on every database. |
| MOD-I192 | Portlets | Now and then a bundled portlet was missing after a start on PostgreSQL. Early requests to a portlet and a reset of a shared id sequence caused this, and both are corrected (MOD-I350, MOD-I351). |
| MOD-I193 | Popular portlets | In 5.17 the column filters of Popular Portlets show wrong rows after the table is sorted. The web component that replaces the portlet keeps the right rows. |
| MOD-I194 | Popular portlets | The Popular Portlets portlet failed when the `days` parameter was missing. `/api/v6-0/popular-portlets` uses 30 days then, and answers 400 unless the value is from 1 to 365. |
| MOD-I195 | User Administration | "Create a User" refuses a user name that is already taken. The form for a user and Self-Edit Account check that the password and its confirmation match. |
| MOD-I196 | Database | On SQL Server, 5.17 stores only characters of the windows-1252 code page and replaces others with `?`. The comparison of 5.17 and 6.0 in uPortal-start converts its test data to match. |
| MOD-I197 | Tests | A cluster lock test failed at random on MySQL, which rounded the stored lock time to whole seconds. The 6.0 schema stores fractions of a second there. |
| MOD-I198 | Build | Leaving out dom4j 2 for Hibernate 5.2 stopped SpotBugs from starting. SpotBugs now gets the library it needs. |
| MOD-I199 | Build | SQL files could get Windows line endings in a checkout, which broke comparisons with the recorded schema. `.gitattributes` now gives `*.sql` files LF endings. |
| MOD-I200 | Import and export | On Oracle, `dataExport` failed for every layout profile, because Oracle returns ids in another number type. The export script now converts the ids. |
| MOD-I201 | Schema | uPortal's text columns on SQL Server are `nvarchar`, so they hold text in any script. The bundled portlets still create `varchar` columns for their own tables. |
| MOD-I202 | Copy tool | The copy tool checks before a copy whether the target's character set can hold the source's text. If it can't, the tool reports the column and row and doesn't write anything. |
| MOD-I203 | Search | Every portlet search in the entity selector failed with an error 500, because `PortletDefinitionSearcher` didn't know the search methods that ignore case. It now supports them. |
| MOD-I204 | Caching | After a portlet definition was imported again, the portal could show its old state for hours and refuse the next save. The cache regions of portlet definitions now use `READ_WRITE`, which rejects outdated entries. |
| MOD-I210 | Cluster | A starting server could give up on joining the JGroups cluster too early and form its own. `jgroups.xml` now allows eight attempts, so the server joins and receives the other servers' cache changes. |
| MOD-I211 | Statistics | On a cluster, events from a server's first two minutes were missing from the statistics. The event queue now has its own scheduler and is written from the start. |
| MOD-I212 | Security | A change of permissions clears the cached permission decisions on every server, so it applies at once, also in sessions that are already open. |
| MOD-I213 | Tests | When two browsers opened their first page on a freshly started portal at the same moment, one page sometimes never finished loading. The cause isn't known, and the visual tests run with one worker. |
| MOD-I214 | Cluster | The setting `uPortal.cacheManager.jgroups.tcp.bind_port` has no effect, because `jgroups.xml` reads `jgroups.tcp.bind_port`. The port can be set with a JVM system property of that name. |
| MOD-I215 | Statistics | Aggregated statistics are cached on each server without a version. If the aggregation moves to another server and back within minutes, counts might be lost, which has not been tested. |
| MOD-I216 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I217 | Accessibility | The bell button of the Notification portlet has no name for screen readers when a user has no notifications. The cause is in the portlet's `notification-icon` webjar. |
| MOD-I220 | Persistence | `UP_MUTEX.LOCK_END` held the local time of the server. It now holds UTC like the other date columns, and the copy tool converts it. |
| MOD-I221 | Persistence | Storing dates in UTC would also have shifted the time of day in `UP_TIME_DIMENSION`. The converter for that column keeps the local time as before. |
| MOD-I222 | Portlets | `TransientPortletEntityDao.getPortletEntity` threw a `NullPointerException` for a node that isn't in the layout or whose portlet is gone. It now returns null. |
| MOD-I223 | Search | On SQL Server, `[` in a portlet search was read as a pattern. The search now escapes it there, so it means the same on every database. |
| MOD-I224 | Layout | A sort key added to the query for user layouts named a table that one form of the query doesn't read, and `dataInit` failed on PostgreSQL. Each form now sorts only by columns that it reads. |
| MOD-I225 | Spring | Spring's nullness annotations showed 41 places where a value could be null, and four of them threw a `NullPointerException`. The code now handles null there or states which value is missing. |
| MOD-I230 | Caching | When a user saved portlet preferences in two sessions at once, an outdated cache entry could make the next sign-in fail until a restart. The cache of the preference list now uses `READ_WRITE`, which prevents this. |
| MOD-I231 | Translations | Favorites and Popular Portlets had some texts only in English. Every message of the web components now has Spanish and French text, and a test checks this. |
| MOD-I232 | Translations | uPortal read its message files as ISO-8859-1, so one French message showed wrong characters. The files are now read as UTF-8, and `\u` escapes still work. |
| MOD-I233 | Tenants | Tenant names could have only ASCII letters, digits, `_` and spaces. They now accept letters and digits of any script, and the tenant's functional name stays in `a-z`, `0-9` and `_`. |
| MOD-I234 | Theme | Respondr had no layout for languages that are written from right to left. It now sets the page direction from the user's locale and uses a mirrored stylesheet. |
| MOD-I235 | Translations | The web components ignored the locale when they showed numbers and had no plural forms. They now format numbers and dates for the locale and choose the right plural. |
| MOD-I240 | Database tests | The index audit in uPortal-start named a statement by its exact text, so new column aliases from Hibernate looked like new findings. It now ignores aliases, case and spacing. |
| MOD-I241 | Tests | Several checks that must fail on a planted fault accepted any failure, even a crash. Each one now requires the expected reason. |
| MOD-I242 | Tests | A check that must fail has to state the expected reason, such as a message or an exit status. It reports a crash as an error. |
| MOD-I243 | Persistence | On PostgreSQL, each portlet render took a database connection even when the portlet's definition was cached. The portlet tables are now read without a transaction, and a cached definition is used without a connection. |
| MOD-I244 | Persistence | A page seems to keep its database connection while it waits for its portlets to render. This would mean that a busy portal needs more connections than its queries alone. |
| MOD-I250 | uPortal-start | Tomcat's error pages in uPortal-start show neither the Tomcat version nor details of an exception. An `ErrorReportValve` in `server.xml` turns both off. |
| MOD-I251 | uPortal-start | uPortal-start removes Tomcat's documentation, examples and default start page. The address `/` now leads to `/uPortal/`, and the two manager applications stay. |
| MOD-I252 | Accessibility | Respondr and several portlet pages had invalid ARIA roles, controls without a name and links that only color set apart. The roles are gone, the controls have names, and links in text are underlined. |
| MOD-I253 | Theme | Respondr supports languages that are written from right to left. The page gets its `dir` attribute from the user's locale, and `defaultSkin-rtl.css` mirrors the layout. |
| MOD-I260 | Translations | The messages API didn't understand a locale written as `zh_TW`, the form that Java and `portal_locales` use. It now reads `_` as `-`. |
| MOD-I261 | Web components | In right-to-left languages, the arrow of a Bootstrap 6 alpha select covered its value. The shared stylesheet of the web components now draws the arrow on the left there. |
| MOD-I263 | Popular portlets | The English page information of Popular Portlets said "of 1 items" for one item, as in 5.17. It now says "of 1 item". |
| MOD-I270 | Portlets | A user whose name contains `.` or `@` couldn't own a portlet list. The owner now follows the normal rule for user names, 1 to 100 characters without spaces or control characters. |
| MOD-I271 | Portlets | The rule for a portlet's functional name differed between the import, the editor and the URL parser. All three now accept letters `A-Z` and `a-z`, digits, `_` and `-`. |
| MOD-I272 | Validation | uPortal checks that text fits its database column before it saves it, and counts characters. `UP_PROFILE_SELECTION.USERNAME` still holds 70 characters, fewer than the 100 of a user name. |
| MOD-I273 | Tenants | The contact address of a tenant administrator couldn't contain letters outside ASCII. An address of the form `local@domain.tld` is now accepted in any script, up to 254 characters. |
| MOD-I274 | Permissions | Each principal in the portlet editor and the entities API has its own key. A character outside ASCII letters and digits becomes `_<hex code point>_` in it. |
| MOD-I275 | Text encoding | Some readers and writers, such as the password reset email and the import reports, used the server's default charset. They now use UTF-8. |
| MOD-I276 | Marketplace | A review with spaces around it could be too long to save, and the limit could cut a character in half. Reviews are now trimmed first and cut at 160 whole characters. |
| MOD-I277 | Search | The portlet browser failed on search terms such as `C++`, and searches could miss words under a Turkish locale. Terms are now taken literally, and changes of case don't depend on the locale. |
| MOD-I278 | Tenants | uPortal accepts a contact address with letters outside ASCII, but doesn't set `mail.mime.allowutf8` or convert such domains. Mail to that address may not be sent. |
| MOD-I280 | Tests | uPortal-start has tests that measure whether pages fit the standard screen sizes. Planted faults show that the checks work. |
| MOD-I281 | Tests | The layout tests in uPortal-start have a list of known problems in `tests/layout/baseline.ts`. A new problem fails the test, and each correction removes its entries. |
| MOD-I282 | Tests | Tests check the web components in containers from 280 to 1200 pixels wide, because a portlet column can be much narrower than the screen. |
| MOD-I283 | Theme | Respondr hides content that is wider than the screen, because both `html` and `body` have `overflow-x: hidden`. Nobody can scroll to it, and the layout tests report it. |
| MOD-I284 | Build | After an edit to Respondr's SCSS, the build could use the old files until a clean build. The task `prepareSkinResources` now watches those files. |
| MOD-I285 | Theme | On phones, Respondr's menu toggle went past the edge of the screen and the tabs were cut off. The toggle and the tabs now fit, and the tabs stand in a column. |
| MOD-I286 | Tests | The layout tests measured only the first screen of a page and missed problems further down. They now measure the whole page. |
| MOD-I290 | Portlets | The Pluto driver's `PortalStartupListener` needs `spring-context`, which newer Spring versions no longer bring along. The build now names it as a direct dependency. |
| MOD-I291 | Sessions | uPortal connects to Redis with Lettuce, which waits up to 60 seconds for a command by default, while 5.17 waited 2 seconds. `org.apereo.portal.session.redis.timeout=2000` keeps the old limit. |
| MOD-I292 | Import and export | After the move to Spring 5, command line tools such as `dataInit` did their work and then never ended. `PortalShell` now closes its application context, so they end. |
| MOD-I293 | uPortal-start | uPortal-start scans for APIs that newer servers removed and has a list of accepted findings. The list has an entry for Spring Session 1.3, which released 5.17 uses. |
| MOD-I294 | Spring | `/health-check` answered 404 with Spring 5.3, because its controller had no path. The controller now maps the path. |
| MOD-I295 | REST API | With Spring 5.3, `/api/v4-3/portlet/{fname}.html` answered as plain text. The controller now sets the type to `text/html`. |
| MOD-I296 | REST API | REST addresses with an added suffix, such as `/api/groups.json` or `/api/v5-0/people/*.json`, answer 404 in 6.0, because Spring no longer ignores suffixes. A user name with a dot now works in the v5-0 address. |
| MOD-I300 | CI | The workflows of uPortal-start cache the npm packages and the Playwright browsers, so a job no longer downloads them each time. |
| MOD-I301 | CI | The web component tests and the JavaScript lint run in one cell of uPortal's CI matrix. Their result is the same on every Java version and system. |
| MOD-I302 | CI | SpotBugs runs in the build job of uPortal's CI on classes that are already compiled. It has no separate job. |
| MOD-I303 | CI | The database workflows of uPortal-start plan their work in the first steps of the build job, which saves a separate job. |
| MOD-I304 | CI | The database scripts of uPortal-start show the time of each step in the job log and in a summary. |
| MOD-I305 | CI | CI builds with the Zulu and Corretto JDKs only in a manual run with the `nightly` option. Other runs use Temurin. |
| MOD-I306 | CI | The index audit in uPortal-start takes about an hour, so it doesn't run on every push to a topic branch. |
| MOD-I307 | CI | uPortal-start's workflows could test an outdated branch of uPortal. They now build the branch of the same name, then the 6.0 branch, then `master`, and show which commit they used. |
| MOD-I310 | Caching | A change to a local account, such as a new password or a deletion, replaces the cached copy on that server. The account's cache regions use `READ_WRITE`. |
| MOD-I311 | Caching | A change to the members or tests of a PAGS group replaces the cached copy. Both cache regions use `READ_WRITE`. |
| MOD-I312 | Caching | A layout change could be undone by an outdated cache entry, and the next save then failed. The cached stylesheet preferences of a user now use `READ_WRITE`, which prevents this. |
| MOD-I320 | Theme | Shortly after a page loaded, `portal-analytics.js` reset every dropdown menu, so screen readers heard "closed" for an open one. The script now keeps the state of the menu. |
| MOD-I321 | Translations | `/api/v6-0/locale` accepts only the languages in `portal_locales` and answers 400 to any other. The web component that replaces the `UserLocale` portlet uses it. |
| MOD-I322 | Translations | The language selector marked no language for a user who had never chosen one. It now marks the language in which the page is shown. |
| MOD-I323 | Web components | Something in the portal page cancels the Escape key, so a modal dialog inside a web component can't rely on it to close. The listener hasn't been identified. |
| MOD-I324 | Web components | Browsers can keep web component modules for a year, because the file names change with each build. The page cache that could serve old copies is gone. |
| MOD-I325 | Housekeeping | The Spanish and French texts of Session Timeout exist. Nothing had to change. |
| MOD-I326 | REST API | The addresses under `/api/preferences` are removed. They always answered 500 in 5.17, and nothing in uPortal called them. |
| MOD-I327 | Browser tests | The background image test clicked the options panel while it was still sliding open, so the click could miss. It now waits until the panel has stopped moving. |
| MOD-I330 | Layout | When two sessions of one user remove the same favorite at once, the second removal can answer HTTP 500. The sessions share one layout document, so the node can disappear after the request has looked it up and before it removes it. |
| MOD-I340 | REST API | On every page that a signed-in user opens, the search box in the header loads the whole `/api/portletList`, which is slow on a busy server. Loading it at the first focus of the search field would avoid that. |
| MOD-I341 | Browser tests | The tests of the portlet modes ran one after another on one worker and took most of the suite's time. They now run on all workers. |
| MOD-I342 | CI | Several uPortal-start workflows built the same uPortal commit on each push. A build is now uploaded under its commit, and later jobs and runs reuse it (`find-uportal-build.sh`). |
| MOD-I343 | Build | `portalInit` built the uPortal overlay, the slowest one, last. It now starts first, and the other overlays follow, which shortens the task. |
| MOD-I344 | Build | `tomcatStart` waited three minutes when uPortal wasn't deployed and then reported it as live. It now waits for any answer from Tomcat and logs the status of `/uPortal`. |
| MOD-I345 | Browser tests | The Announcements and resource server tests slept for a fixed two or three seconds. They now wait for the editor and for the portal's requests to finish. |
| MOD-I346 | CI | CI ran SpotBugs in a second Gradle call after the build. One call with `--continue` now runs both, which saves several minutes. |
| MOD-I347 | CI | CI built uPortal with `--no-parallel`. The build now uses Gradle's parallel mode, so the tests of several modules run side by side. |
| MOD-I348 | CI | The jobs in uPortal-start that build uPortal run without a Gradle cache, because most runs reuse an earlier build. This leaves room in the cache limit for more branches. |
| MOD-I350 | Portlets | A request that came before Pluto's `PortletServlet` had registered its portlet took the portlet out of service until Tomcat restarted. The request now triggers the registration, and the servlet is unavailable for one second at most. |
| MOD-I351 | Portlets | On PostgreSQL and Oracle several bundled portlets share `hibernate_sequence`, and the data setup of one could reset it below ids in use. `dataInitHibernateSequence` in uPortal-start now moves it past the highest id after every setup. |
| MOD-I352 | Portlets | Announcements, Calendar and NewsReader still share one `hibernate_sequence` on PostgreSQL and Oracle. A sequence for each would need a change in those separate Apereo projects. |
| MOD-I353 | CI | The G-index script reported a failed deploy as successful and stopped minutes later with a misleading message. It now keeps Gradle's exit status. |
| MOD-I354 | Portlets | On PostgreSQL 18 the action `invokeNotificationService` of the Emergency Alert portlet sometimes answered 500 on the first try. The cause isn't known. |
| MOD-I355 | Build | The scan for removed APIs in uPortal-start still accepts one use in Spring Session 1.3, because some CI jobs deploy released uPortal 5.17. The entry can go when no job deploys 5.17. |
| MOD-I360 | Persistence | On MariaDB 11.6 and later, two overlapping saves of one user's layout failed with error 1020, and a change was lost. Layout saves now run under READ COMMITTED on every database. |
| MOD-I361 | Persistence | New layout nodes could get the same structure id when requests of one user overlapped, on every database. `RDBMUserLayoutStore` now increments the counter first and then reads it. |
| MOD-I362 | Persistence | On MariaDB 11.6 and later, two servers that fetched a block of the same counter at once failed with error 1020, so creating users or groups could fail. `HibernateStyleCounterStore` now runs under READ COMMITTED. |
| MOD-I363 | Layout | A session could save its old copy of the layout after another sign-in of the same user, which deleted a new tab or undid a reset. When the cached copy is gone, the session now reads the layout from the database. |
| MOD-I364 | Layout | Each session saves a whole copy of the layout, so an edit in one session still replaces a change that another session of the same user saved earlier. Refusing or merging an old copy would need a version number for each user's layout. |
| MOD-I365 | Build | On Java 21 the data setup of the Calendar, NewsReader and Announcements portlets failed, because their old libraries reach into Java's internals. uPortal-start opens `java.lang`, `java.util` and `java.io` to the data tools it starts. |
| MOD-I366 | Build | The data setup of released uPortal 5.17.9 failed on Java 21 without access to `java.lang`. uPortal-start passes the needed `--add-opens` options, so it can compare 5.17.9 and 6.0 on Java 21. |
| MOD-I367 | CI | In the HTTP replay, the 5.17 reference runs on JDK 11, because its Gradle 6.9.4 can't run on JDK 21. The portal under test runs on 21. |
| MOD-I368 | Tomcat | Tomcat's `daemon.sh` doesn't add the module options that some bundled portlets need on Java 21, so they didn't start. uPortal-start's `setenv.sh` now adds the `java.lang` option. |
| MOD-I369 | uPortal-start | A `portalInit` of uPortal-start needs free ports and HSQLDB files that no old Tomcat still uses. |
| MOD-I370 | Browser tests | The right-to-left test measured an element that the new search component had replaced. It now measures `<up-search-launcher>`. |
| MOD-I371 | CI | Three uPortal-start jobs downloaded the uPortal build under an old name and failed. They now use the name that the build job gives, and `check-uportal-downloads.py` checks this. |
| MOD-I372 | Persistence | The 5.17 schema on SQL Server stores names of portlet lists as `varchar`, which turns characters outside its code page into question marks. The 6.0 schema uses `nvarchar` for all text. |
| MOD-I373 | Browser tests | One version of headless Chromium can crash in the page layout tests on a machine that is short of memory. CI never showed it, and the product isn't affected. |
| MOD-I374 | Browser tests | The pages that `layout-checks.spec.ts` in uPortal-start builds have no doctype. The browser renders them in quirks mode, unlike the portal's pages, and a fault that depends on the size of `<html>` can look different there. |
| MOD-I375 | Portlets | The request-level cache in `PortletEntityRegistryImpl.getPortletEntityMap` stores under one name and reads under another, so it never finds an entry. Results are correct but take longer, as in 5.17. |
| MOD-I376 | Tests | `tests/query-budget/run.sh` in uPortal-start uses `-PtomcatHttpPort` for its own check and doesn't pass it on to `query-budget.mjs`. A run on another port than 8080 also needs `PORTAL_BASE_URL`. |
| MOD-I377 | Build | The scan for removed APIs in uPortal-start could run out of Java heap, because it kept every member name of a WAR. It now keeps only the names that its rules use. |
| MOD-I378 | Browser tests | The student page with the Calendar portlet failed at times, because another test had set the shared student to French, which breaks the labels of that portlet. The language tests now use accounts of their own. |
| MOD-I379 | Browser tests | The tests of the user's language and of favorites failed at times, because they changed the same student at once. They now sign in as accounts of their own. |
| MOD-I380 | Browser tests | The tests of favorites and of the portlet options changed the layout of the same student in parallel and failed at random. Each now has accounts of its own (`own-users.ts` in uPortal-start). |
| MOD-I381 | Translations | The German, Japanese, Latvian, Macedonian and Swedish texts of Reset My Layout still ask the user to sign in again, which isn't needed any more. The build's check of translations doesn't read those files. |
| MOD-I382 | Persistence | On MariaDB 11.6 and later, other code that reads a row and then updates it may fail with error 1020 when requests overlap. This concerns stylesheet preferences, portlet preferences and portlet cookies. |
| MOD-I383 | Browser tests | A few browser tests fail now and then without a known cause. One of them, a sign-in that failed at random, came from the cache key of entity types (MOD-I392). |
| MOD-I384 | Tests | `lock-overlap.mjs` in the cluster tests of uPortal-start reads the local time of the portal log as UTC. When a test kills a node, the check for overlapping locks is right only on a machine that is set to UTC. |
| MOD-I385 | Browser tests | CI fails when a test passes only on a retry, and the set of such tests changed from run to run under load. Much of it came from tests that shared one user, and those now have accounts of their own. |
| MOD-I386 | Browser tests | The layout check reported an overlap when a link wrapped over two lines beside another link. It now compares each line of a control in place of one box around all lines. |
| MOD-I387 | Browser tests | After a copy from PostgreSQL to MariaDB, some portlet and layout tests passed only on a retry. Tests that shared one user are the likely cause for part of it, and those have accounts of their own now. |
| MOD-I388 | CI | The script that reports the state of CI counts a uPortal-start run without checking which uPortal commit it built. After a change to uPortal alone, a passing run can be about the older commit. |
| MOD-I389 | Permissions | The activities of a permission owner have no fixed order (`PermissionOwnerImpl` keeps them in a `HashSet`), so a list of them can differ between databases and after a copy. The names and permissions are the same. |
| MOD-I390 | Browser tests | The search tests saved Spanish and French for the shared student, so other tests got pages in the wrong language. The language tests now use other accounts. |
| MOD-I391 | Translations | `PUT /api/v6-0/locale` answered 500 when two sessions of one user saved the language at the same moment. A save now locks the user's row first and lets the next one wait. |
| MOD-I392 | Caching | The cache of entity type ids used a key that failed on Spring 5.3 at the first call and now and then later, so a sign-in or a page could fail. The key is now the class itself. |
| MOD-I393 | Browser tests | When test workers created an account in the same millisecond, both accounts could get the same name, and the second import failed. The name now contains the worker's number. |
| MOD-I394 | Persistence | Parallel imports of new users could end in a deadlock on MariaDB. `UserImporterExporter` now imports under READ COMMITTED. |
| MOD-I395 | HTTP replay | The replay didn't recognize the date in the health check when the day of the month has one digit. It now accepts such dates. |
| MOD-I396 | HTTP replay | The id of an entity type depends on the order in which the data files are imported, and the replay reported it as a difference. It now ignores the type in every `principalString`. |
| MOD-I397 | CI | Jobs without a Gradle cache download Gradle itself, and a short outage of the download server failed them. The wrapper now waits 30 seconds for each read and retries six times, so only a longer outage fails the job. |
| MOD-I398 | CI | A failed job could save an almost empty Gradle cache, which later runs with the same build files then kept using. A failed or canceled job now saves nothing. |
| MOD-I399 | Layout | When a user signed in twice at once, overlapping saves of the layout could fail with a duplicate key. A save now locks the user's `UP_USER_PROFILE` rows first and lets the next one wait. |
| MOD-I400 | Portlets | CalendarPortlet 2.7.4 writes its French labels as invalid JSON because of an apostrophe, so French users see English labels in the narrow view. The fix belongs in the portlet or in an overlay. |
| MOD-I401 | Browser tests | Several browser tests changed the language or layout of a user that other tests used in parallel. Those tests now sign in as accounts of their own, made for each test file and worker. |
| MOD-I402 | Browser tests | The language test opened the next page while the browser was still reloading after Update, and the load was canceled. `chooseLanguage()` now waits for the reloaded page. |
| MOD-I403 | Permissions | Each cached permission decision has a marker that a permission change removes on every server (`DecisionCacheMarker`). A check uses an answer only while its marker is current. |
| MOD-I404 | Caching | Ehcache 2 refused `putIfAbsent` on caches that were replicated between servers, so uPortal didn't call it there. This no longer applies, because Caffeine replaced Ehcache. |
| MOD-I405 | Permissions | A cached permission answer keeps the marker that was read before its inputs, and a check uses it only under that same marker. The order in which the servers empty their caches doesn't matter. |
| MOD-I406 | Layout | `StylesheetUserPreferencesServiceImpl.setLayoutAttribute` can reload the layout inside its own transaction and keep row locks. A save in another request of the same session could then wait for it forever, which nobody has seen so far. |
| MOD-I407 | Tests | The cluster test missed that a second server had taken over a lock when that server held it for less than a second. It now reads which server held the lock last. |
| MOD-I408 | Rendering | Requests shared one cached DOM fragment of the skin's head elements, and under load a page could fail with a `NullPointerException`. Each render now gets its own copy from `ResourcesElementsXsltcHelper`. |
| MOD-I409 | Build | CodeNarc ran without the compiled classes, so several of its rules never checked anything. Each CodeNarc task now gets the classes and the compile classpath. |
| MOD-I410 | CI | When a web application failed to start, the job log of uPortal-start showed only Tomcat's general error. `tomcat-log-summary.sh` now also prints the exception and its causes. |
| MOD-I411 | Import and export | uPortal couldn't import the permission sets that it had exported, because no importer took the 5.0 format, a fault since 5.0. An importer for that format is now registered. |
| MOD-I412 | Import and export | `StylesheetDescriptorPortalDataType` still lists the theme and structure files of uPortal 2.6, but no importer reads them. Stylesheet files of 2.6 can't be imported, as in 5.17. |
| MOD-I413 | Persistence | Hibernate's setting for the database time zone could shift a stored date by a day, depending on how a Hibernate version binds `DATE` columns. `JavaTimeColumnStorageTest` checks the stored dates in several time zones. |
| MOD-I414 | Persistence | Six of uPortal's Hibernate types depended on Jadira, which doesn't support Hibernate 6 and later. They no longer use it, and Jadira is gone from the build. |
| MOD-I415 | Import and export | The import of the event aggregation settings reads a quarter date as `--04-01`, `--4-1` or a full ISO date. It refuses some rarer forms that 5.17 accepted, and the upgrade guide lists them. |
| MOD-I416 | Build | A library brought an old Joda-Time back after uPortal had stopped using it, so it was excluded. That library, `portlet-ws-util`, has since left the web application (MOD-I540). |
| MOD-I417 | Time zones | The Java zone ids `EST`, `MST` and `SystemV/*` mean other zones in 6.0 than in 5.17, because Joda-Time read them in its own way. `HST` differs only before Java 24. The portal logs a warning at startup for an id that differs, and a region id avoids the difference. |
| MOD-I418 | Statistics | In a few zones with unusual clock changes, `java.time` started statistics intervals at other times than 5.17, and one report ran out of memory. `AggregationInterval` now gives the same starts as 5.17 there. |
| MOD-I419 | Statistics | In the zone Australia/Lord_Howe, hourly statistics don't get past the day when clocks go back, because the half-hour change repeats the interval. 5.17 has the same limit. |
| MOD-I420 | Time zones | The rules of the time zones come from the JDK in 6.0, where 5.17 used the copy in Joda-Time. Update the JDK or run `tzupdater` when a zone changes its rules. |
| MOD-I421 | Browser tests | The portlet mode tests rendered NewsReader portlets as one user on two workers at once, which NewsReader can't do. Each worker now has a user of its own for them. |
| MOD-I422 | Portlets | NewsReaderPortlet 5.1.5 shares one cached news set between all sessions of a user, so two sessions that render it at the same moment can get an error in place of the news. The fix is merged in NewsReaderPortlet (pull request 450). Take the first release after 5.1.5 that has it. |
| MOD-I423 | Persistence | A move to Hibernate 5.6 broke parts of compiling, the schema scripts and caching. Those points were resolved, and the portal now runs on Hibernate 7.4. |
| MOD-I424 | Caching | Some Hibernate cache regions had no settings of their own and other entries were used by nothing. Every region in use now has an entry in `cache-regions.properties`. |
| MOD-I425 | Caching | Infinispan was considered as the cache provider. Its standard interface cleared a cache on one server only, so uPortal uses Caffeine with its own messages between servers. |
| MOD-I426 | Caching | A server could keep using a cached query result after another server had changed the table, for up to six hours. The change times of the tables now go to every server. |
| MOD-I427 | Sessions | When a session has changed because a sign-out overlaps a request, `UserInstanceManagerImpl` reads the person again. The new session then belongs to the person that it has. |
| MOD-I428 | Browser tests | The session timeout tests loaded the next page before the sign-out had finished, which canceled it. They now wait for the answer to `/Logout`. |
| MOD-I429 | Time zones | From Java 24 on, `EST`, `MST` and `HST` mean regions in place of fixed offsets, so `JvmTimeZoneCheck` missed them. It now warns when the zone differs from the one that 5.17 used, which isn't the case for `HST` on Java 24 and later. |
| MOD-I430 | Persistence | On SQL Server, inserts at the same moment deadlocked on the one-row id tables after a Hibernate update changed a lock hint. The 6.0 schema uses sequences there, and `ParallelIdAllocationTest` checks parallel inserts. |
| MOD-I431 | Schema | On SQL Server, ids now come from real sequences in place of one-row tables. The change is part of the 6.0 schema, and the copy tool sets each sequence above the copied ids. |
| MOD-I432 | Caching | An update of Hibernate's Ehcache support made the locks on cached entries expire at once, so the timeout was set explicitly. This no longer applies, because Caffeine replaced Ehcache. |
| MOD-I433 | Build | The web application held two JPA jars and a Byte Buddy version other than the one the tests used. It now has one JPA jar and one declared Byte Buddy version, and uPortal no longer declares Javassist. |
| MOD-I434 | Persistence | On Oracle, Hibernate checks the increment of a sequence by name only, in all schemas that the user can read. The upgrade guide has the query that finds a sequence of the same name in another schema. |
| MOD-I435 | Build | Hibernate brings a second JAXB runtime, `jaxb-runtime`, beside the one that uPortal has. uPortal excludes it, so the web application has one. |
| MOD-I436 | Tests | The connection pools of the database tests opened more connections than some database servers allow. The shared test pool now opens a connection only when a test needs it and keeps at most 10 idle. |
| MOD-I437 | Caching | After a Hibernate update, the subclasses of `Evaluator` were no longer cached, and each sign-in read the fragment definitions from the database. They now inherit the cache setting of their base class, and `CachedEntityHierarchyTest` checks this. |
| MOD-I438 | CI | A change to the caches could be merged without the job that counts SQL statements. That job now runs before such a change is merged. |
| MOD-I439 | Sessions | After a refused sign-in, the message about the wrong password could be missing, because an overlapping request had started another session. A request with a just replaced session id no longer starts one (MOD-I517). |
| MOD-I440 | CI | The full set of CI jobs runs on a staging branch before a merge. Faults show up there before they get into the integration branch. |
| MOD-I441 | CI | CI skips the slow jobs when the same files already passed on a staging branch. A hash of the files identifies them (`staged.sh`). |
| MOD-I442 | CI | On the first push of a new branch, the check of commit messages read the whole history and failed on old commits. It now starts where the branch left the integration branch. |
| MOD-I443 | CI | The nightly and manual-only test sets don't run on staging branches. GitHub starts scheduled workflows only on the default branch, so elsewhere someone has to start them. |
| MOD-I444 | CI | The installation of the test browsers sometimes hung until the job's time limit, for an unknown reason. `install-browsers.sh` in uPortal-start now stops a hung try and starts again. |
| MOD-I445 | CI | The workflow lint runs only for pushes that change `.github`, so a new branch without new commits doesn't start it. The same commit was already checked on its first branch. |
| MOD-I446 | CI | The branch names were spread over the workflows and scripts. `branches.sh` now decides which kind a branch is, and its table test checks the push triggers. |
| MOD-I447 | CI | `branches.sh base` gives the commit from which the messages of a new branch are checked, so a new branch name doesn't make CI check old commits again. |
| MOD-I448 | Search | Type-ahead in the header search showed nothing when the user stopped typing before the portlet list had arrived. The suggestions now appear once the list is there. |
| MOD-I449 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I450 | Tests | Tests compared with recorded values for future dates, and failed when a JDK update changed the time zone rules. They now use dates from 2020, and new tests should do the same with dates years in the past. |
| MOD-I451 | Time zones | The start and end of an academic term are stored as instants, as in 5.17. When a zone's rules change later, they can be an hour off midnight, and the upgrade guide says when to import the terms again. |
| MOD-I452 | Statistics | When a quarter starts on a day whose midnight occurs twice, 6.0 counts from the second midnight. Only a time in the first pass of that repeated hour gets the first one. 5.17 also used the first midnight for some times in later months. The difference is accepted, because no site is known to have such a quarter. |
| MOD-I453 | Soffit | The portal builds the signing key for soffits when it starts. A key that decodes from Base64 to fewer than 32 bytes stops the startup with a message that gives the property `org.apereo.portal.soffit.jwt.signatureKey`. |
| MOD-I454 | CI | The checks of commit messages failed on commits that came in with a merge of upstream. They now read only the first-parent commits of a range. |
| MOD-I455 | Tokens | An update of the JWT library wrote the audience of the ID token as a list with one element. `IdTokenFactory` writes it as a string again, as 5.17 did. |
| MOD-I456 | Housekeeping | The 6.0 code includes the upstream commits made to `master`. Where both had the same fix, upstream's code was kept with the extra tests of 6.0. |
| MOD-I457 | Libraries | uPortal stays on person-directory 1.8.16, which works with Spring 7. Version 3 changes `IPersonAttributeDao` and drops the LDAP source that the documentation recommends. |
| MOD-I458 | Libraries | `uPortal-persondir` has copies of five classes that person-directory 3 no longer has. One of them is `RequestAttributeSourceFilter`, which reads request attributes and uses the Jakarta names in uPortal's copy. |
| MOD-I459 | Libraries | uPortal still uses Cernunnos 1.4.0, which runs the import and export scripts, after the move to Jakarta. Its servlet and portlet classes have the old names, and uPortal's scripts don't use them. |
| MOD-I460 | Resource server | The page cache for aggregated scripts and styles mainly compressed them and told browsers to check them on each use. Files compressed by the build are as fast, so the page cache was removed (MOD-I543). |
| MOD-I461 | Resource server | The resource-server libraries need the old JAXB, and uPortal used only some of their classes and never their tag library. uPortal now has its own copy of the classes it uses (MOD-I541). |
| MOD-I462 | Import and export | On Oracle the export of PAGS groups failed on empty values, which Oracle returns as null, as it does in 5.17.9. The export now writes an empty element for them. |
| MOD-I463 | Copy tool | The check of text lengths failed on an Oracle source with a `LONG` column, because Oracle doesn't allow functions on that type. The tool now measures such values row by row. |
| MOD-I464 | Web components | In right-to-left languages, Popular Portlets showed the arrows of its lists on the wrong side in Firefox and Safari. The styles now follow the `dir` attribute of the component. |
| MOD-I465 | Tests | Tests were added for the parts where faults had been found without a test: cache messages between servers, the Hibernate mapping and the session at sign-in. |
| MOD-I466 | Tests | Of the tests ignored since the move to Gradle, those of the portlet output cache and the cluster lock run again. `AuthorizationTester`, `ImportTest` and a few others are still ignored. |
| MOD-I467 | Tests | The tests of the REST controller for portlet preferences had four empty methods. The endpoints under `/api/preferences` never worked, so 6.0 removed the controller and its tests. |
| MOD-I468 | CI | GitHub runs scheduled workflows only on the default branch, so the nightly sets have to be started by hand elsewhere. |
| MOD-I469 | Caching | For the statistics tables, only the first change on one server was sent to the cached queries of the others. The change times of these tables are now copied to all servers each time. |
| MOD-I470 | Tests | `ClusterCacheInvalidationTest` checks for every cache what a change does on the other servers. `EffectiveMappingGoldenTest` records Hibernate's mapping, and `PortalSignInSessionTest` checks the session after a sign-in. |
| MOD-I471 | CI | The nightly sets run on a schedule only from the default branch of a repository. On other branches they have to be started by hand. |
| MOD-I472 | Tests | The test that copies an Oracle database ran an export of 5.17 that can't work on Oracle, because it didn't recognize the server's name. It now skips that export. |
| MOD-I473 | Browser tests | The check for password managers read a property that Firefox leaves empty. It now reads the `autocomplete` attribute. |
| MOD-I474 | Portlets | uPortal-start changes the portlet WARs from `javax` to `jakarta` when it builds them. It renames only the APIs that Tomcat provides (`NarrowProfile`), since the portlets bring their own JPA and mail libraries under the old names. |
| MOD-I475 | Portlets | uPortal-start converts the portlet WARs with Tomcat's migration tool. Eclipse Transformer left old names behind in some jars of every bundled WAR, and its default rules rename too much. |
| MOD-I476 | Portlets | The conversion to Jakarta doesn't cover the REST management agent inside Ehcache 2.8 and 2.10. The agent is off in every bundled portlet, and a site that turns it on would lose it. |
| MOD-I477 | Portlets | The jar `icu4j` 2.6.1 in Calendar and NewsReader has a class file that the conversion tool can't read. The jar is copied unchanged, because it doesn't use Java EE APIs. |
| MOD-I478 | Portlets | The `web.xml` files of WebProxyPortlet 2.4.1 and esup-filemanager 4.0.0 declare the wrong XML namespace. They fail only when Tomcat's `xmlValidation` is on, which it isn't by default. |
| MOD-I479 | Portlets | The WAR of cas-proxy-test-portlet 1.0.2 contains an old Servlet API jar by mistake. Tomcat never loads it. |
| MOD-I480 | Build | uPortal-start can convert all bundled portlet WARs to Jakarta names. It does so for every build of uPortal 6, and `-PjakartaTransform` overrides the choice. |
| MOD-I481 | Portlets | Newer Tomcat versions no longer provide `javax.annotation`, and some portlets then ignored `@Resource` without an error. uPortal-start now puts `javax.annotation-api` in `shared/lib` for uPortal 6. |
| MOD-I482 | Portlets | FeedbackPortlet sets `disableURLRewriting` in its `context.xml`, which Tomcat 10 removed. The overlay's `web.xml` in uPortal-start sets the tracking mode to cookies in its place. |
| MOD-I483 | Housekeeping | Housekeeping with no effect on the product. |
| MOD-I484 | Portlets | Portlet resource responses with an expiration time send their scope and lifetime in the `Cache-Control` header. |
| MOD-I485 | CI | Maven Central refused many requests from the CI runners. The Gradle jobs now read from a mirror, and the variable `CENTRAL_MIRROR=off` turns it off. |
| MOD-I486 | CI | CI reuses an earlier pass when a push changes only files that no job reads. |
| MOD-I487 | CI | One failed cell of the CI matrix canceled all others and hid their results. `fail-fast` is now off. |
| MOD-I488 | CI | Tests against coming database releases ran on every manual database run. On a topic branch they now run only with the `canaries` input. |
| MOD-I489 | CI | Most Gradle jobs started without a cache. They now start from a read-only copy that a passed run saved (`gradle-seed.sh`). |
| MOD-I490 | CI | SpotBugs runs beside the tests in the main CI job and slows them. A job of its own would need more runner time in total, so it stays there. |
| MOD-I491 | CI | The long workflows of uPortal-start reuse an earlier pass for the same files in both repositories. |
| MOD-I492 | CI | A hung installation of the test browsers blocked a runner until the time limit. `install-browsers.sh` in uPortal-start now stops each of its two install commands after five minutes and makes at most three tries. |
| MOD-I493 | CI | The nightly run started 36 database copy pairs at once and kept other runs waiting. At most six now run at a time. |
| MOD-I494 | Static analysis | SpotBugs 4.10.5 reported 25 new findings about lazily built SQL strings and unsynchronized fields. The strings are now constants and the fields are `volatile`. |
| MOD-I495 | Build | SpotBugs was updated from 4.10.4 to 4.10.5. |
| MOD-I496 | CI | The check of commit messages now reads the commits of a pull request up to its own head. It doesn't read commits that a merge brings in. It fails when such a commit has the same committer as the newest commit and isn't on the integration branch yet. |
| MOD-I497 | CI | In uPortal-start, the jobs that build uPortal looked for the mirror script after the checkout had removed it, and failed. They now copy it first, and a test checks the order. |
| MOD-I498 | CI | The mirror for Maven Central missed build scripts that have their own `buildscript` block. It now covers them on Gradle 9 and later. |
| MOD-I499 | CI | The changes MOD-I500 to MOD-I507 made the CI runs of topic branches cheaper. |
| MOD-I500 | CI | At first a newer push let a running staging run finish. Since MOD-I562 it cancels the run. |
| MOD-I501 | CI | Playwright's browsers are installed by `install-browsers.sh` in uPortal-start, because an install sometimes hung. Each of its two commands has a limit of 300 seconds, and the script makes at most three tries. The browsers are cached by Playwright version. |
| MOD-I502 | CI | The copy tool check runs at most six database pairs at once. Other jobs can then find a free runner while the nightly set runs. |
| MOD-I503 | CI | A failed deployment in the index check fails its own step, so the cause is visible. |
| MOD-I504 | CI | In uPortal-start, topic and staging branches read the Gradle home of the integration branch from the artifact `gradle-home-seed` and don't save a Gradle cache of their own. uPortal works in another way. Its artifact is `gradle-seed-Linux`, staging branches write it too, and new branches still save a cache. |
| MOD-I505 | CI | The index check, the migration check, the HTTP replay and the Docker image build reuse the uPortal build of the Integration workflow for the same push. They wait about six minutes for it at most, and only while that build is running. Otherwise they build uPortal themselves. |
| MOD-I506 | CI | The index check has a light form of about 15 minutes, without the browser suite and the seeded faults. `gindex-changes.sh` picks it for a push to a topic branch that changes persistence but no schema, index or part of the check. Such a push doesn't start the workflow now, and every other run is full. |
| MOD-I507 | CI | A topic branch skips slow jobs that already passed for the same files on the integration branch, on a staging branch or in an earlier push of its own. It doesn't accept a pass from another topic branch. |
| MOD-I508 | Caching | uPortal's code called Ehcache 2 directly in many places. It now uses Spring's cache interfaces, and Caffeine holds the data in place of Ehcache. |
| MOD-I509 | Build | The check against new uses of old APIs missed a new use when others were removed in the same change, and now fails for any added entry. It reads only uPortal's Java classes, so Spring XML and JSPs aren't checked. |
| MOD-I510 | Search | The header search had become smaller than in 5.17 and had moved when it became a web component. It again has the size, position and icon button of 5.17, and a skin can override them. |
| MOD-I511 | Web components | Respondr sets a small root font size, which made every web component appear at 62.5 percent of its intended size. The components now multiply their sizes by `--up-rem-scale` (MOD-I552). |
| MOD-I512 | Caching | Several Hibernate cache regions had old names or no settings, so changes to them didn't reach other servers. All regions have entries now, and `HibernateCacheRegionsTest` fails when one is missing. |
| MOD-I513 | Caching | Hibernate creates a named query region only at the first query that uses it, so a missing setting doesn't show at startup. `HibernateCacheRegionsTest` asks for the region of each cached query to find such gaps. |
| MOD-I514 | Caching | After a change to the statistics settings on one server, other servers could use the old quarters and terms until a restart. The change times of these tables are now copied to every server. |
| MOD-I515 | Caching | For up to six hours, a server could miss a change that another server had made to cached query results, such as a newly published portlet. The change times of the tables are now copied to every server. |
| MOD-I516 | Performance | Once statistics have been collected, each view of the guest page runs about ten SQL queries for the Portal Activity portlet, which doesn't cache them. The check of SQL statements measures a new portal, so it doesn't see this. |
| MOD-I517 | Sessions | A request with the session id that a sign-in has just replaced doesn't start a guest session. Each server remembers a replaced id for 10 seconds by default (`org.apereo.portal.url.ReplacedSessionIds.windowSeconds`). It answers such a request with 409, or sends a page load once to the same address, without a new session cookie. |
| MOD-I518 | Sessions | The first request after a sign-in keeps the session id that the sign-in gave. Earlier it got another new id. `SecurityFilterChainTest` checks this. |
| MOD-I519 | Caching | The servers of a cluster tell each other about changed cache entries over JGroups with uPortal's own module, `uPortal-utils-cache`. It holds the cached data in memory with Caffeine and also serves Hibernate. |
| MOD-I520 | Caching | The caches with the change times of tables must copy every value to the other servers. A removal alone would make an outdated query result look current, so don't change their `cluster=copy` setting. |
| MOD-I521 | Copy tool | The code page check failed on an Oracle source when a text column was also the primary key, because the query listed the column twice. It now orders by the position of the key columns. |
| MOD-I522 | Copy tool | An id close to the largest possible number made the calculation of the next id wrap around, and the tool reported success. It now fails for that generator and reports the id. |
| MOD-I523 | Copy tool | The check after the copy accepted a question mark in place of a broken Unicode character. It now reports the difference, and the plan warns about such rows before the copy. |
| MOD-I524 | Copy tool | Mutation tests showed gaps in the tests of `ValueCodec` and `GeneratorPositioner`. New tests cover them, and about 80 percent of the seeded faults in the copy tool's core are caught. |
| MOD-I525 | Copy tool | `GeneratorPositioner` reads the increment of an unknown sequence as a 32-bit number. An increment above 2,147,483,647 would be read wrongly. |
| MOD-I526 | CI | `check-placeholders.sh` now also finds upper-case placeholders in the documentation, such as names that end in `_RESULT` or `_TODO`. |
| MOD-I527 | Copy tool | `TimeDigitsIT` checks that the copy tool writes times with every digit after the second that the column keeps. It covers PostgreSQL, MariaDB, MySQL, SQL Server and HSQLDB. It leaves out Oracle, which has no time type. |
| MOD-I528 | Tests | `RDBMDistributedLayoutStoreCharacterizationTest` records what the layout store reads, saves, imports and exports on each database. The class had no tests before. |
| MOD-I529 | Layout | When a portlet is deleted in 5.17, the next save of a user's layout also drops every portlet after it in the same column. In 6.0 only the deleted portlet goes. |
| MOD-I530 | Import and export | In 5.17 the layout export leaves out the preferences of a user's own portlets, and the import of that file then deletes them. The export of 6.0 contains them. |
| MOD-I531 | Layout | When a fragment no longer applied to a user, the user's changes to it were deleted. They now stay until the fragment loses the node or the user resets the layout, and a user who joins the group again gets them back. |
| MOD-I532 | Layout | Each session saves its own copy of the user's layout. A later save replaces an edit from another session, as in 5.17, and this is kept on purpose. |
| MOD-I533 | Layout | A layout action on a tab or portlet that another session had removed answered 500. The layout API now answers 400 and leaves the layout as it is. |
| MOD-I534 | Layout | When a layout change couldn't be saved, the page showed the change and no message. It now tells the user that the change wasn't saved. |
| MOD-I535 | Layout | A layout action that failed halfway left its first edits in the session, and the next save stored them. The layout now goes back to its state before the action. |
| MOD-I536 | Spring | Four of uPortal's classes extended Spring's `HandlerInterceptorAdapter`, which newer Spring versions don't have. They now use the interface `HandlerInterceptor` directly, and a test blocks new uses. |
| MOD-I537 | File uploads | Spring 6 removed the upload handling that uPortal used, so Tomcat now reads uploads. The limit of 100000 bytes is now in `web.xml`, and commons-fileupload is gone. |
| MOD-I538 | REST API | The library that wrote the JSON of the layout API was abandoned. `JsonLibCompatibleJsonView` replaces it and still writes empty values the way the old library did, so clients see the same answers. |
| MOD-I539 | Libraries | uPortal's own code and the Soffit API `IHeaderProvider` use HttpClient 5 in place of version 4. Version 4 stays in the web application for person-directory. |
| MOD-I540 | Build | `servicesContext.xml` defined seven beans from `portlet-ws-util` that nothing used. The beans, that library, Spring-WS and the CAS ticket storage for Ehcache are gone. |
| MOD-I541 | Resource server | The 14 classes of resource-server 1.5.3 that uPortal used are now part of uPortal, and the library isn't in the web application any more. They behave as before, except that `PathBasedCacheExpirationFilter` leaves its cache headers off an error (MOD-I564). |
| MOD-I542 | Build | A resource-server library had brought the JAXB runtime into the web application. `uPortal-utils-core` now declares it, so no older version takes its place. |
| MOD-I543 | Resource server | The build writes a compressed copy of the main scripts and styles, and Tomcat sends it in place of the old page cache. Browsers may now keep the aggregated files for a year, where they asked again on each use in 5.17. |
| MOD-I544 | Resource server | The tag library and core of resource-server, `ehcache-web` and an unused esbuild bundle are no longer in the web application. uPortal now declares commons-compress itself. |
| MOD-I545 | Resource server | Tomcat sends the `.gz` file beside a script or style without checking that both match. Anyone who changes such a file must write its `.gz` again or delete it, as the builds of uPortal and uPortal-start do. |
| MOD-I546 | Tests | The tests of the portlet output cache were ignored for years and run again. They check who gets cached output and how long it lasts, also after a purge. |
| MOD-I547 | Tests | The ignored tests of the cluster lock run again. They set the last update back in the database in place of waiting for a lock to expire. |
| MOD-I548 | Tests | The empty tests of the preference permissions were filled in, and later removed with the code they tested. The endpoints `/api/preferences` for the preferences of portlet definitions and entities are gone, because they never worked. |
| MOD-I549 | Cluster | When two servers found the same abandoned lock one after the other, the second one failed and skipped its run. It now checks first that the lock is still held. |
| MOD-I550 | Tests | The tests of the cluster lock treated a lock as abandoned after 100 ms, which is shorter than the whole seconds that MySQL and MariaDB store. They now use 60 seconds, as in production. |
| MOD-I551 | Caching | The lifetime that a portlet sets for its output isn't used as the expiry of the cache entry, because the output caches have no `ttl` to compare it with. Entries leave the cache when they are idle, as in 5.17. |
| MOD-I552 | Web components | On Respondr the web components were too small, because the skin's root font size is 10px. They now multiply their sizes by `--up-rem-scale`, which Respondr sets to 1.4 and a skin with another root size sets itself. |
| MOD-I553 | Sign-in | A page request that overlaps a sign-out of the same session answered 500. `SignOutDuringRenderFilter` now sends the browser to the portal home if nothing of the page has been sent yet. |
| MOD-I554 | Layout | A layout edit made in one session is replaced when another session of the same user saves its own copy later. `two-session-layout-lost-edits.red.spec.ts` in uPortal-start shows it. |
| MOD-I555 | Layout | Renaming a tab that another session of the user had removed answered 500. It now answers 400 (MOD-I533), and `two-session-tab-rename.spec.ts` in uPortal-start checks it. |
| MOD-I556 | Sign-in | A refused sign-in starts two sessions, one at `POST /Login` and one at the redirect to `/p/login`. No test covers it. |
| MOD-I557 | Sign-in | When the first page of a new browser opens in two tabs at once, both run the first-visit cookie check, and one tab can end up without the Sign In button. No test covers it. |
| MOD-I558 | CI | A push to a topic branch doesn't start the database tests or the tests of the copy tool. Pushes to `master`, the integration branch and staging branches, pull requests, schedules and manual starts run them. |
| MOD-I559 | CI | A push canceled a run that someone had started by hand on the same branch. Most workflows now group their runs by workflow, branch and event. A newer push cancels the older push run of a topic or staging branch, or the older run of a pull request. |
| MOD-I560 | CI | `check-workflows.sh` runs actionlint and the tests of the scripts on your own machine. Run it before you push or merge a change to `.github/`. The `Workflow lint` workflow also runs on each push that changes `.github/`. |
| MOD-I561 | CI | In uPortal-start, a push to a topic branch starts only the `CI` workflow, and `Workflow lint` if the push changes `.github/`. |
| MOD-I562 | CI | A newer push cancels the older push run of a topic or staging branch in every workflow. |
| MOD-I563 | CI | A manual run of the Integration workflow on a topic branch uses PostgreSQL 18 as the only database server in the jobs that test several. The input `full` gives it the set of the integration branch. |
| MOD-I564 | Caching | A 404 for a missing file on a path with a one-year cache lifetime had that lifetime too. `PathBasedCacheExpirationFilter` now sets its cache headers only on answers with a status below 400. |
| MOD-I565 | User interface | Links in paragraphs and in the footer are underlined on every screen size. In 5.17 they were underlined only on hover or focus. The rule is in Respondr's `tags.scss`. |
| MOD-I566 | Layout | When sessions of one user changed the layout at once, they could damage the shared layout document, and `addTab` answered 500. `DistributedLayoutManager` now locks that document while it adds, moves or deletes a node. |
| MOD-I567 | Caching | A new import of an unchanged portlet replaced its lifecycle rows, and another server with the old ids could then fail to load the portlet. The import now leaves the rows alone when the lifecycle is the same. |
| MOD-I568 | Caching | A server that missed a change of a portlet's lifecycle rows during a network split couldn't load that portlet. It now drops the stale collection from its cache, logs a warning and reads the rows again. |
| MOD-I569 | Layout | A page could see another session's unfinished change to the user's shared layout document. Rendering now reads the document under the lock and works from that copy. |
| MOD-I570 | Layout | `updateNode` and several reads used the shared layout document without its lock, so they could collide with another session's change. They now wait for the lock. |
| MOD-I571 | CI | uPortal-start had no script to check its workflows before a push. Its `check-workflows.sh` now runs actionlint and every script test, and the Workflow lint job uses it. |
| MOD-I572 | Web | `RemoteCookieCheckFilter` threw a `NullPointerException` for a request without a User-Agent header. The fix from uPortal 5 is included, and such requests now work. |
| MOD-I573 | Layout | `LayoutRESTController` and `PortletMarketplaceController` read the user's layout, and may save it, without the lock of the layout manager. A change at the same moment in the same session can collide with that. |
| MOD-I574 | Layout | Layout actions of one session run one after the other, and each works on the same layout until it ends. `addNode`, `moveNode` and `deleteNode` still don't take the layout manager's lock, so other code that changes a layout should call `keepLayout()` around its changes. |
| MOD-I575 | Spring | Spring 6 removed `@Required`, which stopped the portal when a bean lacked a property. The classes that need it now check their properties at startup, and an ArchUnit rule blocks new uses. |
| MOD-I576 | Spring | Spring 6 removed the `Assert` methods without a message. Every call in uPortal now has a message, and an ArchUnit rule blocks new calls without one. |
| MOD-I577 | Portlets | Pluto's output streams lacked `isReady` and `setWriteListener`, so a call to either failed with an `AbstractMethodError`. The streams now have both methods. |
| MOD-I578 | Portlets | A servlet that a portlet included could set the length of the whole page through `setContentLengthLong`. `HttpServletPortletResponseWrapper` now guards that method in the same way as `setContentLength`. |
| MOD-I579 | Build | The `xjc` task ran inside Gradle's JVM and changed a system property there. It now runs in a JVM of its own, declares its class path as an input and generates the same classes. |
| MOD-I580 | Web components | With the computer in dark mode, web components had dark inputs on Respondr's light pages. They now follow the color scheme of the page, and need a browser that supports `light-dark()`. |
| MOD-I581 | Statistics | The statistics reports and their chart data work with the current Spring version and with `java.time` dates. The form no longer uses the `commandName` attribute. |
| MOD-I582 | Translator | The Translator couldn't save a translation and gave no message about it, since 5.17.3. Saving works now. |
| MOD-I583 | Marketplace | The Marketplace couldn't save a rating, searched categories only and couldn't rate a portlet with an apostrophe in its title. All three work now. |
| MOD-I584 | User Administration | Sending the empty form for a new user stored an account with a blank name. The form now refuses it. |
| MOD-I585 | Fragment Administration | The Fragment Administration page needs a choice before "Go" does anything. |
| MOD-I586 | Theme | The Dynamic Respondr Skin portlet compiles LESS, but uPortal's skins are SCSS since 5.17.3, so it can't build a skin from them. The options are SCSS, CSS custom properties or removal. |
| MOD-I587 | Theme | Some pages still use classes and attributes that Bootstrap 5 dropped, such as `hidden`, `glyphicon` and `data-slide`. Icons can be missing there, and the arrows of the Marketplace screenshots may not work. |
| MOD-I588 | Tests | `InvalidationClusterTest` sometimes failed because it looked for a second removed entry too early. It now waits for a later removal. |
| MOD-I589 | Platform | The portal needs Java 21 or later, and uPortal is compiled with `--release 21`. In 5.17 it ran on Java 11. |
| MOD-I590 | uPortal-start | The imports of CalendarPortlet and NewsReaderPortlet failed on JDK 25 because `js-engine-1.1-jdk14.jar` registers a script engine that isn't there. Their overlays now leave that jar out. |
| MOD-I591 | Spring | `TransactionManagerCachingTransactionInterceptor`, uPortal's own cache of transaction managers, is gone. Spring caches them itself and does it faster. |
| MOD-I592 | Spring | Spring 6.2 matches the type arguments of injection points, and the DAOs of the statistics didn't match. Their types are corrected, and `GenericInjectionPointsTest` fails on a new mismatch. |
| MOD-I593 | Logging | Since Spring 6 the message of a Spring exception leaves out its cause, so some log lines lost it. They now have the root cause or the stack trace. The answer of the PAGS API to an unexpected error (500) is a fixed text. |
| MOD-I594 | Build | Cernunnos brought in the old JavaMail 1.4.1. The build now excludes it. |
| MOD-I595 | Portlets | A web flow failed when it was opened after an attribute swap, because the user in the session couldn't be serialized. It can be now. |
| MOD-I596 | Groups | After a change of a group's members, the caches drop the member's old groups at once, so the new category of a portlet shows without a wait. |
| MOD-I597 | Groups | The group store's caches of parent groups send their removals to the other servers. |
| MOD-I598 | REST API | The paths of `/api` answer in JSON only, also when a name in the address ends in `.xml`. In 5.17 some of these gave XML through XStream, which is gone. |
| MOD-I599 | Build | `spring-ldap-core-tiger`, `webjars-locator-core` and the `javax.mail` of uPortal-tenants were declared and unused. They are gone. |
| MOD-I600 | Build | uPortal uses dom4j 2.2.0 in place of 1.6.1, and the build excludes the old artifact. |
| MOD-I601 | Portlets | Web components replaced the portlets Favorites, Popular Portlets, Reset My Layout, Self-Edit Account, Session Timeout, User Locale and Background Preference. These portlets are gone, with three of their flows. |
| MOD-I602 | Portlets | The `update-password` flow has no caller, and it creates a class that doesn't exist. It can be deleted together with the package `portlets.account.selfedit`. |
| MOD-I603 | REST API | `FavoritesService` and `UserLocaleHelper` change the layout without the lock that the layout actions of `UpdatePreferencesServlet` share. A layout action that fails at the same moment can drop their unsaved change. |
| MOD-I604 | REST API | The layout action `updateAttributes` writes its structure attributes before it saves the layout. If that save fails, the changed attributes aren't restored. |
| MOD-I605 | Accessibility | `window.up.notify` shows a short message without a `role`, so a screen reader doesn't read it. |
| MOD-I606 | Permissions | The permission editor left out a person when the group had another one with the same name. It now lists both. |
| MOD-I607 | Permissions | "View Permissions" of a group was always empty, and the permission lists left out the direct permissions of a person or group. The pages and the REST API now show them. |
| MOD-I608 | Permissions | The list of the permissions on a target answered 500 when a deleted group still had one on it. It now opens. |
| MOD-I609 | Permissions | Depending on how the portal had started, the permission lists could show the key of a target, such as `local.35`. They now show its name. |
| MOD-I610 | Permissions | A portlet category had the type of a group in the permission pages. It now has its own type. |
| MOD-I611 | Permissions | The breadcrumbs of the old `edit-permission` flow are action addresses in plain links, which answer 404. No portlet of uPortal starts this flow any more, because the admin pages have their own permission editor. |
| MOD-I612 | Portlets | A portlet that became an admin page keeps its name in `portlet.xml`, and its stored definition works without a data upgrade. Only the portlets that web components replaced need one. |
| MOD-I613 | Portlets | SQL Query is still a portlet. It shows data to users in tabs, so a web component would fit it better than an admin page, with an admin page for its settings only. |
| MOD-I614 | Portlets | Snooper is still one of uPortal's portlets. It is open whether 6.0 drops it. |
| MOD-I615 | Sign-in | The login form could be wider than its box on a screen of 320 pixels. It now fits. |
| MOD-I616 | Build | Gradle treated `:uPortal-webapp:test` as up to date after a change to a JSP, `web.xml` or another module's sources that its tests read. These files are now declared as inputs. |
| MOD-I617 | Build | After a change to the SCSS, the `.gz` copy of the skin's CSS could be from an earlier build. The copies are now made from the CSS of the same build. |
| MOD-I618 | uPortal-start | `perf.gradle` no longer uses jasypt to make the passwords of its test accounts. |
| MOD-I619 | Theme | With "Dynamic Skins" turned on, the page has no skin, because the portlet compiles LESS and the default skin is SCSS. It is open whether 6.0 keeps the feature. |
| MOD-I620 | Tenants | The files for a new tenant referred to a group and portlets that not every portal has, and adding the tenant stopped. They now need only the `data/base` files of uPortal-start, but removing a tenant still leaves its fragments and groups behind. |
| MOD-I621 | Permissions | The Permissions Administration page answers "Show me" with the targets of the chosen permission, where the old portlet listed every permission of the person or group. A directory search for `*` finds nobody. |
| MOD-I622 | Admin pages | The entity picker of the admin pages takes one group where one is asked for, works without a choice and lets a stored choice be removed. The older `entity-selector` flow, for the portlets that still use it, does none of these. |
| MOD-I623 | REST API | Deleting a portlet that had a rating through the API answered 500. The delete now removes the portlet's ratings, categories and permissions too. |
| MOD-I624 | Accessibility | The "Configure" link of a portlet in a region couldn't be reached with a keyboard. Now it can. |
| MOD-I625 | Accessibility | The close button of windows and messages couldn't be seen, and on a phone the window with a portlet's settings was wider than the screen. Both are corrected. |
| MOD-I626 | Layout | A portlet parameter without a value made the save of a layout and the portlet lists fail. Such a parameter is now accepted. |
| MOD-I627 | Layout | The portal stores a value for a parameter of a user's own portlet but never reads it. No page of uPortal sets one, so this stays as it is. |
| MOD-I628 | Fragment Administration | The Fragment Administration page accepts only the fragment owners in its list. |
| MOD-I629 | Attribute Swapper | The Attribute Swapper page sets only the values of the latest change on the signed-in person. |
| MOD-I630 | Admin pages | An admin page in a portlet that isn't maximized normally shows only a link. `AdminPageChannel` lets a page show more there, such as the Exit button of Fragment Administration. |
| MOD-I631 | Portlets | A portlet parameter that an administrator cleared in Portlet Administration kept its value. It is now removed. |
| MOD-I632 | Portlets | A portlet planned for 00:30 was published at 12:30, and one for 12:30 a day later. Publishing dates now keep noon and midnight. |
| MOD-I633 | Portlets | An approved portlet with a planned publication and expiration lost both dates at the next save. It now keeps them. |
| MOD-I634 | Portlets | A new portlet with a planned maintenance had no lifecycle state, and saving a published one failed once its maintenance was due. Both now work. |
| MOD-I635 | Portlets | Maintenance couldn't be planned in a browser east of UTC, because the stored offset had no place for a minus sign. The page now stores the time in UTC. |
| MOD-I636 | REST API | One portlet without a lifecycle state made `/api/portlets.json` and the admin list answer 500 and held up the planned maintenance of others. Such a portlet is now listed and can be saved and removed. |
| MOD-I637 | Portlets | Saving a portlet without a change stored the first choice of each empty list, added default parameters and dropped empty preference values. A save now changes only what the form changed. |
| MOD-I638 | Portlets | Portlet types such as App Launcher hid preferences that an administrator had added and dropped them at the next save, and a text area of a type was never saved. The Portlet Administration page keeps and saves them. |
| MOD-I639 | User Administration | Changes in the section "Custom Attributes" of the user form were never stored, so the section is gone. The page offers the attributes in `accountEditAttributes`. |
| MOD-I640 | User Administration | After "Create a User" the next page failed, because the portal had cached that the user didn't exist. The page now goes back to its start with a message, and the account can be opened once that cached answer expires. |
| MOD-I641 | Admin pages | The person lookup showed a link without text for an account without a first and a last name. The link now has a text. |
| MOD-I642 | Groups | Reading the portlet registry could remove the category of a portlet that was being imported at the same moment. It no longer does. |
| MOD-I643 | REST API | Deleting a portlet through `/api/entity` left its category and permissions behind, and failed for a portlet with a rating. The delete now removes all of these. |
| MOD-I644 | Accessibility | The window with a portlet's settings lost the keyboard focus, and Cancel in the settings of the skin did nothing. Both now work. |
| MOD-I645 | Portlets | The settings of the Google Analytics portlet can't work in the settings window, because their script doesn't run there. |
| MOD-I646 | uPortal-start | A skin file that a site deleted stayed in `uPortal.war` until a clean build. The build now empties its work folder first. |
| MOD-I647 | Permissions | When the members of a group that the portal stores change, or such a group is deleted, every server of the cluster refreshes its cached permission answers. Changes of PAGS, LDAP and Grouper groups apply when the caches expire. |
| MOD-I648 | Groups | A changed PAGS definition applies when the caches of groups and of permission answers expire. |
| MOD-I649 | Groups | After a group was deleted and imported again under the same name, a group search in the REST API could answer 500 for up to 300 seconds. The cache of searches is now cleared on every server when a group changes. |
| MOD-I650 | REST API | `DELETE /api/entity/user/{name}` removes the user and ends the user's open sessions. An unknown name gets 404, and the delete of a permission owner gets 400. |
| MOD-I651 | Portlets | Reading all portlets failed when one of them was deleted meanwhile, and Portlet Administration answered 500. The read now leaves the deleted portlet out. |
| MOD-I652 | Layout | After the layout of a fragment's owner was reset, subscribers lost their changes to that fragment at the next sign-in. They now keep them until the owner's first save. |
| MOD-I653 | Import and export | After the import of a profile file, a user without a layout got error 500 at the sign-in. A layout id without a layout now counts as none. |
| MOD-I654 | Import and export | An exported layout has the style preferences of the profile `default` only. Those of other profiles are left out, because the file format has no place for a profile's name. |
| MOD-I655 | Caching | A server empties a whole cache when it gets a removal whose key can't be serialized or isn't allowed by the key filter. The filter `InvalidationChannel.DEFAULT_KEY_FILTER` now allows the keys that uPortal sends, and `HibernateCacheRegionsTest` checks this. |
| MOD-I656 | Caching | After a change on one server, the others didn't use their cached queries of that table for 60 seconds. They now use them again right away. |
| MOD-I657 | Caching | When a late removal took away a lock on a cache entry, another server could keep the old row until it expired. That no longer happens. |
| MOD-I658 | Persistence | Some entity fields gave their Hibernate type as a string in `@Type`, which Hibernate 6 no longer supports. The mappings no longer do that. |
| MOD-I659 | Caching | A cached query with a converter in its key broke the messages between servers for other caches. Such queries no longer do that. |
| MOD-I660 | Build | `uPortal-rdbm` passes `commons-math3` on to every module that depends on it. Only the modules that use the library should declare it. |
| MOD-I661 | CI | uPortal-start's workflows recorded a pass for a commit when a job had been canceled. Both repositories now record a pass only when every job passed. |
| MOD-I662 | Layout | Since 5.17.3 the Customize panel couldn't reduce the number of columns of a tab. It can again. |
| MOD-I663 | Layout | A fragment's portlet that a user had moved to another column was gone after the user removed the column it came from. The portlet now stays. |
| MOD-I664 | Layout | When a user moves a fragment's portlet to a column of their own and then removes that column, the portlet returns to its original column. |
| MOD-I665 | Layout | If a user moved a fragment's portlet and then removed its old column, the portlet was lost at a sign-in without the permission to see it. The portal now keeps its new place, and it comes back with the permission. |
| MOD-I666 | Portlets | The time zone in the Calendar's settings can't be saved, because `editCalendars.jsp` of CalendarPortlet 2.7.4 escapes the form's address twice. 5.17 has this too. |
| MOD-I667 | Import and export | The export of a portlet definition leaves out its translations, so an import into another portal loses them. The file format has no place for them. |
| MOD-I668 | Translator | The Translator page can change a message in the database but can't delete one. |
| MOD-I669 | Tenants | When two administrators add the same tenant at the same moment, the tenant can have the contact of one of them and the administrators group the contact of the other. An update of the tenant repairs it. |
| MOD-I670 | Admin pages | On MariaDB, the address of a person's page answers 500 when the user name in it has another case than the stored one. An answer of 404 would fit. |
| MOD-I671 | Statistics | The "now" box of Portal Activity could mix counts from different five-minute intervals. It now takes one interval for all groups, and the number still drops when an interval begins. |
| MOD-I672 | REST API | `/api/v1/dlm/layout.json` and `/layout.json` had answered 500 with the default data since 5.0, because their stylesheet descriptor was gone. They now use the descriptor of the v4-3 version. |
| MOD-I673 | Layout | When a fragment's owner had no readable layout, nobody in its audience could sign in. The portal now leaves that fragment out. |
| MOD-I674 | Import and export | When a user has changes to a missing fragment, the export of the layout has ids in place of paths. The import of that file fails or loses those changes, and the export logs a warning. |
| MOD-I675 | REST API | The portal can't delete the definition of a fragment, and `DELETE /api/entity/fragment-definition/` with a name answers 500. Giving the fragment another audience has the same effect. |
| MOD-I676 | Layout | After a user resets their layout, a second open session of the same user can bring the old layout back with its next change, if another session filled the cache first. This does not happen with sessions in Redis. |
| MOD-I677 | Layout | After the layout of a fragment's owner is reset, a new node can get the id of an old one. A user's change to the old node then applies to the new one. |
| MOD-I678 | Import and export | The exporter kept each layout in a cache that never expired, so a later export gave the old layout. An export now has the current one. |
| MOD-I679 | Import and export | A full export left out all later types when one object of a type failed. It now exports every type and reports the failure at the end. |
| MOD-I680 | REST API | The errors of `/api/v4-3/pags` and the answer of `/api/ajax-success` used single quotes and weren't valid JSON. They are now. |
| MOD-I681 | REST API | The v4-3 `layout.json` didn't escape the names of portlet parameters, so a quote in one made the document unreadable. It now escapes them. |
| MOD-I682 | Import and export | The export of a profile failed when its theme had a stylesheet parameter, such as a chosen skin. It now works. |
| MOD-I683 | REST API | Requests with unknown or unreadable input, or without the right, answered 500. They now answer 400, 401, 403 or 404. |
| MOD-I684 | Layout | A deleted group in the audience of a fragment kept people from signing in. They can sign in now, and their changes to the fragment stay while the group is missing. |
| MOD-I685 | Groups | When Grouper or a source of attributes doesn't answer, the portal doesn't cache an answer or save a smaller layout. People can still change their layout then. |
| MOD-I686 | REST API | `GET /api/portletList?type=manage` answers 500 for every role, as in 5.17. That list moved to `/api/portlets.json`. |
| MOD-I687 | CI | The index check of uPortal-start reported a missing index on `UP_PORTLET_PREF` that was there. It now asks the database again without hash and merge joins before it reports one. |
| MOD-I688 | uPortal-start | The scan of WAR files for removed APIs knew `javax` names only, so it would have passed a `jakarta` WAR without checking it. It now applies the same rules to `jakarta` names. |
| MOD-I689 | uPortal-start | The build could run out of memory with Gradle's default heap of 512 MB. `gradle.properties.example` sets 1 GB. |
| MOD-I690 | uPortal-start | Every task failed in the Docker image for the import and export tools, because it lacked `gradle.properties.example`. The image now has the file. |
| MOD-I691 | Database | On Spring 6 the portal wouldn't start on an empty SQL Server database, because Spring no longer read that database's error codes. The portal now has `sql-error-codes.xml` on its class path. |
| MOD-I692 | uPortal-start | The scan for removed APIs kept the name of every member of a WAR in memory, more than 120 MB for uPortal's. It now keeps only the names that its rules need. |
| MOD-I693 | Sessions | With sessions in Redis, Forgot Password, the local login, the password update and Snooper failed when their form was sent, because the flow kept the request in the session. The flows now use the request scope. |
| MOD-I694 | Theme | A user who may not use the Portlet Marketplace got error 500 on every page. The theme now leaves out the rating dialog for such a user, and other links to portlets that the user may not use become `#`. |
| MOD-I695 | CI | The check of commit messages leaves out commits that came in with a merge of the integration branch, because they were checked before. |
| MOD-I696 | Caching | Hibernate's second-level cache works with Caffeine in a running portal. |
| MOD-I697 | Build | FindSecBugs missed several kinds of findings in code that uses `jakarta` names. `config/spotbugs/jakarta` has copies of its rule files with those names, and it finds them again. |
| MOD-I698 | Import and export | A new import of an existing stylesheet descriptor replaced the description of each property with its default value. The import no longer changes the descriptions. |
| MOD-I699 | Sessions | With sessions in Redis, the portal gets an event when a session ends and then clears the cached private output of its portlets. |
| MOD-I700 | uPortal-start | Tomcat now uses UTF-8 as the default charset. On Tomcat 9, a JSP or servlet without a charset of its own said ISO-8859-1. |
| MOD-I701 | Web | The answer to a HEAD request has the headers of the GET, as Servlet 6 requires. In 5.17, a HEAD of `/api/session.json` said gzip although the GET didn't. |
| MOD-I702 | Tests | Some browser tests of uPortal-start failed when another host didn't deliver a picture. The tests now replace these pictures, but a few still need a page or script of another host. |
| MOD-I703 | Import and export | An export wrote a placeholder for a deleted portlet, and the import then refused the user's whole layout or gave a change to the wrong portlet. Such layouts can now be imported, and `UPGRADING-6.0.md` says which changes are dropped. |
| MOD-I704 | Import and export | `dataExport` stopped at a user with preferences for a portlet outside their layout, and an import in the browser deleted them or gave them to another portlet. An export now leaves these preferences out with a warning, and an import keeps the ones that the portal has. |
| MOD-I705 | Import and export | When one item failed, a full export left out the types after it. It now exports all types and throws the error at the end. |
| MOD-I706 | Sessions | With sessions in Redis, an attribute that a portlet set while the session was being saved could be lost. It is now kept. |
| MOD-I707 | Sessions | With sessions in Redis, a user whose session never times out was signed out after five minutes without a request. Such a session is now stored for a year from its last request. |
| MOD-I708 | Sign-in | A user without person attributes couldn't sign in, because the event of the sign-in failed. Such users can sign in now. |
| MOD-I709 | REST API | The REST API and the Marketplace check that the user may see a portlet before they show or store its ratings. The REST API answers 404 for a portlet that the user may not see, and 400 for a rating that isn't a number. |
| MOD-I710 | Groups | The number of SQL statements of a sign-in changed with each start of the portal, because `EntityIdentifier.hashCode` used the hash of a class. It now uses the name of the type. |
| MOD-I711 | REST API | `/api/v6-0/popular-portlets` listed portlets that nobody had added in the period, with the count 0. It now leaves them out. |
| MOD-I712 | Sign-in | With a wide system font, the text fields of the login form were wider than their column on a small screen. They now fit. |
| MOD-I713 | Build | The portal uses Guava 33.8.0-jre. The older Android build used `sun.misc.Unsafe`, which JDK 24 and later warn about. |
| MOD-I714 | uPortal-start | On JDK 24 and later, Tomcat's start prints a warning about `Unsafe`, because resource-server 1.5.3 contains classgraph 4.8.173. It needs a resource-server release with a newer classgraph. |
| MOD-I715 | Build | The rules of FindSecBugs know HttpClient 3 and 4 only. A copy of the rule file with the names of HttpClient 5, as in `config/spotbugs/jakarta`, could add them. Nobody has tried it. |
| MOD-I716 | Permissions | If two groups contain each other, `AnyUnblockedGrantPermissionPolicy` can refuse a permission that the user has until its cache is emptied. It never allows too much, and the portal refuses to save such a ring. |
| MOD-I717 | uPortal-start | `./gradlew dockerBuildImages` failed since Gradle 9, because its tasks used each other's output without an order. It works now, and a workflow builds and starts the three images. |
| MOD-I718 | Import and export | An export of a user gave the layout of the first export again for as long as the portal ran. It now has the current layout. |
| MOD-I719 | Sign-in | A browser that opened several tabs of the portal at once could end on an empty page at `/api/cookiecheck` or on the page of another tab. The address of each tab is now in the query string. |
| MOD-I720 | Sign-in | With `decryptCredentialToPassword`, the first user who signed in through CAS after a start had no `password` attribute. That user now has it too. |
| MOD-I721 | Sign-in | The portal waits 3 seconds to connect to LDAP and 5 seconds for each answer. For CAS it waits 5 and 10 seconds, and properties change these limits. |
| MOD-I722 | Person attributes | The portal leaves a source of person attributes out for 10 seconds after a failure, so that requests don't wait for a directory that doesn't answer. |
| MOD-I723 | Groups | `SmartLdapGroupStore` threw a `NullPointerException` when it couldn't build its first tree of groups. It now handles that case. |
| MOD-I724 | Docs | The page about LDAP named settings that the portal doesn't read, and its example stopped the portal's start. The page is corrected. |
| MOD-I725 | Portlets | On MySQL, a portlet that was just published didn't exist for up to half a second, because the database rounded the time up. It is now there at once. |
| MOD-I726 | Admin pages | After a refused form, Firefox and Safari didn't move the focus to the wrong field. All browsers do now. |
| MOD-I727 | Theme | Cancel in the settings of the Dynamic Respondr Skin portlet was sent twice. It is now sent once. |
| MOD-I728 | Gallery | The Customize button ignored clicks for 100 milliseconds after the page had set up the panel. It now works as soon as the panel is set up. |
| MOD-I729 | Import and export | On MariaDB, MySQL and SQL Server, the import refuses a group file when its name differs from an existing group only in upper and lower case, such as `students` and `Students`. |
| MOD-I730 | Import and export | The import took the files of a directory in the order of the file system, so the same data got other ids on another server. The files of each type are now sorted. |
| MOD-I731 | Users | Deleting a user removes exactly the memberships of that user, and it works for a user in a group with a text id. |
| MOD-I732 | Layout | At the sign-in, a layout without its root folder is reset. The user's local account, permissions and memberships stay as they are. |
| MOD-I733 | Sessions | With sessions in Redis, a portlet lost its mode, window state and parameters between two pages. It now keeps them. |
| MOD-I734 | Sessions | With sessions in Redis, the attributes from CAS and from the Attribute Swapper were gone after the sign-in, and the settings of the SQL portlet couldn't be stored. The session now keeps them. |
| MOD-I735 | Statistics | `/api/analytics` answered 500 on PostgreSQL. It now works. |
| MOD-I736 | Statistics | When several users opened the first personal tab of a portal at once, all pages but one failed. They now all load. |
| MOD-I737 | Statistics | Visits to tabs with the same name in two fragments could all count for one of them. New visits now count for the right tab, and statistics that are already stored stay as they are. |
| MOD-I738 | Statistics | The statistics of minutes and hours were never closed, because a query had two dates swapped, so they kept their working data. They are now closed, and `UPGRADING-6.0.md` says how to close older rows. |
| MOD-I739 | Statistics | On PostgreSQL, deleting old raw events left their large objects in the database. In 6.0 the data of events is text, so nothing is left behind. |
| MOD-I740 | Statistics | A group couldn't be in the settings of two aggregators, because the unique key was on the group alone. The unique keys on the group are gone. |
| MOD-I741 | Statistics | Web components don't run as portlets, so the reports of portlet use don't list them. `UPGRADING-6.0.md` says so. |
| MOD-I742 | Sign-in | Members of a group that had only a `DENY` of `MAX_INACTIVE` got error 500 at the sign-in, and an unlimited grant counted only when it was read last. Both cases now work. |
| MOD-I743 | Permissions | `/api/permissionAssignments` answered 500 after a group with permissions had been deleted. It now works. |
| MOD-I744 | REST API | `/api/people` answered 500 for a user name that is an e-mail address. It now finds the person. |
| MOD-I745 | Translations | `MessageImpl.equals` was false for every other message, even one with the same content. It now compares the content. |
| MOD-I746 | Soffit | A soffit with only the annotation `@SoffitApplication` didn't start. It now does. |
| MOD-I747 | uPortal-start | When a user's first two views of Bookmarks ran at once, the user got two rows of settings and the portlet failed from then on. uPortal-start replaces the portlet's class for settings with one that reads the oldest row. The portlet then works with both rows present. |
| MOD-I748 | uPortal-start | The CAS server for development asked for the password again at each sign-in, because browsers drop a cookie with `SameSite=None` over plain HTTP. Its cookie now has `SameSite=Lax`, so single sign-on works. |
| MOD-I749 | Persistence | On Hibernate 6.6, a second import of a PAGS group failed, because the `hashCode` of a test group read its tests too early. The import now works. |
| MOD-I750 | REST API | A `GET` of a background preference can answer 500 in rare cases, because the portlet's entity isn't found at the second lookup. Nobody has reproduced it. |
| MOD-I751 | Portlet Administration | A portlet couldn't be edited when a group with a permission on it was deleted or its source didn't answer. The form now leaves the group out, and a save keeps its permissions. |
| MOD-I752 | REST API | Deleting a portlet through `/api/entity` answered 500 when a deleted group still had a permission on it. The delete no longer looks up the groups, and an export leaves such a permission out with a warning. |
| MOD-I753 | Layout | Two of a user's own tabs could swap places at every sign-in after the user got a new fragment. They now stay in place. |
| MOD-I754 | Layout | A layout file can contain two places for one portlet of a fragment, and after its import the portlet could go back to the older one. The newer place now holds. |
| MOD-I755 | Layout | The portal keeps a user's changes to a fragment that the user can't see, without a time limit. They stay until the user resets the layout or the fragment is deleted. |
| MOD-I756 | Portlets | When a portlet set a new preference to null and then to a value before storing it, the value lost its first character. New values are stored whole, and values that were already stored stay as they are. |
| MOD-I757 | Layout | Reset My Layout and User Administration reset the `default` profile only, so nothing changed for a user of another profile. Both now reset all profiles. |
| MOD-I758 | Users | Deleting a user also deletes their ratings, profile choice, portlet lists and the permissions on the user. Permissions on a name that can also be the key of a group, such as `local.14`, stay, and the log has a warning. |
| MOD-I759 | Marketplace | A portlet kept its old average and count when its last rating was deleted with the user. The job that averages the ratings now clears both. |
| MOD-I760 | Layout | After a tab was renamed, `layout.json` had the old name until the next sign-in, and a rename back to that name wasn't stored. Both now work at once. |
| MOD-I761 | Groups | When SmartLDAP couldn't build its first tree of groups, each look-up of a group tried again and waited. The store now waits 10 seconds before the next try (`groupsTreeFailurePauseSeconds`), and requests don't wait for it. |
| MOD-I762 | Layout | The owner of a fragment without an audience got an error for each saved change, although it was stored, and an import of the layout failed. Both now work. |
| MOD-I763 | Layout | One fragment that couldn't be loaded kept all users from renaming tabs of the fragments after it. It no longer affects the other fragments. |
| MOD-I764 | Sign-in | A browser without a session cookie that signs in through `/Login?userName=` has its password checked twice, before and after the cookie check. That takes about 0.2 seconds more, and CAS isn't affected. |
| MOD-I765 | Portlets | The emergency alert of NotificationPortlet sends a blocking request while a page loads, and Firefox drops keys that are pressed meanwhile. The fix belongs in NotificationPortlet. |
| MOD-I766 | Person attributes | When the cached attributes of a person expired, each portlet of a page that needed them read the directory at the same moment. Now one request reads, and the others wait up to 10 seconds for its answer. |
| MOD-I767 | Import and export | `dataExport` stopped at the permission set of a deleted group or of a user outside the exported list. It now logs a warning and leaves that set out. If a group from an outside source such as Grouper can't be found, its set fails with the group's key in the message, and the export goes on and reports the failure at the end. |
| MOD-I768 | Import and export | `export-group_membership.crn` marks a user that it skips with a `cancel` attribute, which nothing reads. It has no effect on the export. |
| MOD-I769 | Sessions | With sessions in Redis, a user who saved a portlet's settings saw the old ones until the next sign-in, and a second save removed the first. Saved settings now show at once and stay. |
| MOD-I770 | Sessions | With sessions in Redis, a change to the layout could answer 500 while another page of the same user loaded. A change now keeps the layout that it starts with. |
| MOD-I771 | Sessions | With sessions in Redis, a guest who chose a language got only one page in it. The choice now stays for the session. |
| MOD-I772 | Sign-in | A sign-out in one tab could cut off a page that was loading in another. That page is now sent whole, without the portlets that weren't ready, and is missing from the statistics. |
| MOD-I773 | Sign-in | A sign-out while a page is being made writes many error lines to `portal.log`. The user gets the home page, or a page without the portlets that had not finished. With sessions in Redis, the page can still answer 500. |
| MOD-I774 | Import and export | The Export link had no address when the form was filled in before the page's script ran. The script now also reads the form when it starts. |
| MOD-I775 | Layout | A change of the favorites that failed half way still showed on the user's pages, and the next change saved it. What isn't saved when a change ends is now dropped. |
| MOD-I776 | Sessions | With sessions in Redis, two layout changes that one browser sends within about 50 ms can both be answered as saved while only one is kept. `UPGRADING-6.0.md` describes the limit. |
| MOD-I777 | Layout | When a second browser signs in at the moment a layout change is saved, both browsers can show the old layout until the cache drops it. The change is safe in the database. |
| MOD-I778 | Groups | A search for groups from files read the name as a regular expression, so a plus sign failed and a period matched every character. The name is now plain text, and the group picker ignores upper and lower case. |
| MOD-I779 | Groups | SmartLDAP found a person's groups only through `memberOf`, which many directories lack. With `ldap.smartLdap.personGroupsFrom=members` it uses the members that each group lists, and `memberOf` stays the default. |
| MOD-I780 | Groups | SmartLDAP missed a group when `memberOf` wrote its DN with other case or spaces, and logged an error for each group outside the search. The spelling no longer matters, and such values are left out. |
| MOD-I781 | Groups | SmartLDAP needed a copy of `groupsContext.xml` in the overlay. Its settings are now `ldap.smartLdap.*` in `uPortal.properties`. |
| MOD-I782 | Groups | A directory with a size limit gave SmartLDAP only a part of the groups or members, without a message. It now reads in pages and ranges. If the directory still stops at a limit, the log has an error and the earlier groups stay, but after a start of the portal there are none until the limit is raised. |
| MOD-I783 | Groups | `docs/MOVE-LDAP-GROUPS.md` describes how to move from the older LDAP group store to SmartLDAP, with denials and memberships together. The steps are tested with OpenLDAP and not with Active Directory. |
| MOD-I784 | Groups | With `resolveMemberGroups`, SmartLDAP took a connection for each member of a group and never gave it back, so the pool ran empty. It now gives them back. |
| MOD-I785 | Groups | The sample configuration used `distinguishedName` as the key of a group, which OpenLDAP doesn't have, so SmartLDAP couldn't read its groups. Without that attribute, the DN of the entry is now the key. |
| MOD-I786 | REST API | With personalization on, a GET under `/api` whose answer was text other than JSON came back empty, such as an XML export. The portal now personalizes the layout JSON and sends other answers as they are. |
| MOD-I787 | Security | Spring Security sends `X-Frame-Options: DENY` and, on HTTPS, `Strict-Transport-Security` for a year, whatever `sec.anti.click.jacking.*` and `sec.hsts.enabled=false` say. The comments and `docs/audit/secure-setup.md` describe this. |
| MOD-I788 | Security | A site can withdraw HSTS with `sec.hsts.enabled=true` and `sec.hsts.maxage.seconds=0`. The portal then sends a valid header with an age of 0. |
| MOD-I789 | Portlets | After a start, each portlet gets 5 times its timeout for its first five executions, and its first timeout ends that. In 5.17 it was 20 times for six executions, so a stuck portlet held up pages longer. |
| MOD-I790 | Portlets | With `worker.threadPool.queueSize` above 0, a portlet that times out while it waits for a thread still runs later. Keep the default, 0. |
| MOD-I791 | Portlets | The clean-up of a portlet worker thread always runs, also after an `Error`. |
| MOD-I792 | Groups | While Grouper accepted connections and didn't answer, a sign-in could take minutes, because the portal waited for each group. After a failure the portal now leaves Grouper out for 30 seconds. |
| MOD-I793 | Import and export | The test groups in an exported PAGS file have the same order as in 5.17, also after a restart. |
| MOD-I794 | Groups | If the service of the older LDAP store stays in `compositeGroupServices.xml`, every page answers 500, because a missing group could mean a missing denial. The log has the class, the service and the migration guide. |
| MOD-I795 | Import and export | A file can refer to a SmartLDAP group by its DN or its `cn`, also a file from 5.17.9. If several groups have the same `cn`, the import stops and lists them. |
| MOD-I796 | Groups | With `resolveMemberGroups`, SmartLDAP skipped a member group whose DN was spelled in another way than `resolveDn`. It now accepts both spellings. |
| MOD-I797 | Sessions | The portal didn't start when the Redis server refused the command `CONFIG`, as many hosted services do. With `org.apereo.portal.session.redis.skipconfigcommand=true` it doesn't send the command. |
| MOD-I798 | Person attributes | The attribute `impersonating` is read for each request and isn't cached. |
| MOD-I799 | Tests | A nightly test in uPortal-start shows that a Grouper group gives its members a tab, and what people see while Grouper hangs. It uses a small program in place of a real Grouper server. |
| MOD-I800 | Tests | Tests in uPortal-start follow a link to a tab through CAS and sign in while CAS hangs or answers with an error. If CAS hangs, people get an error page after 10 seconds and guests still get the front page. |
| MOD-I801 | Sign-in | About the time limit for answers from CAS. |
| MOD-I802 | Tests | Nightly tests change an OpenLDAP directory while the portal runs and take it away from SmartLDAP. The portal handles both. |
| MOD-I803 | CI | The Integration workflow could record a pass although its job for SmartLDAP groups had failed. The record now waits for that job. |
| MOD-I804 | Tomcat | On Tomcat 11, a request parameter that can't be decoded gave a 500 from `layout.json` and a stack trace in the log. `RequestParametersFilter` now reads the parameters first, and Tomcat answers 400, or 413 for an upload over the limit. |
| MOD-I805 | Tomcat | Code in the portal calls only `sendRedirect(String)`, because the response wrappers of Spring Session and Spring Security override only that form. The newer forms of Servlet 6.1 go past them. |
| MOD-I806 | Layout | A user's first saved layout belonged only to the profile that saved it, and another profile's first save replaced it. All profiles of a user now have the user's layout, and existing users are repaired at their next sign-in. |
| MOD-I807 | Groups | A change of a Grouper group applies to open sessions when the caches expire. For one person it applies at once after a new sign-in, in older sessions too. |
| MOD-I808 | Tomcat | On Tomcat 11 the page for a 500 lost its charset. `web.xml` now gives `.html` files the type `text/html;charset=UTF-8`. |
| MOD-I809 | Persistence | On Hibernate 6 but not in uPortal 5, a cached query could store rows with missing columns, and an account form that was then saved removed attributes. `hibernate.cache.query_cache_layout=auto` prevents that. |
| MOD-I810 | User Administration | An attribute with several values couldn't be removed from a local account. It can be now. |
| MOD-I811 | Import and export | The export named Grouper groups in a way that the import didn't find. It now writes the key where the name doesn't lead back to the group, and uPortal 5 can't import such permission sets and memberships. |
| MOD-I812 | Tests | Tests cover sign-ins while an LDAP directory hangs, is slow or cuts the connection, and through an encrypted connection with good and bad certificates. The portal encrypts LDAP with an `ldaps://` address. |
| MOD-I813 | Tests | Tests cover SmartLDAP groups in the admin pages and with 50,000 people. The page of a very large group is slow when `displayPersonMembers` is on, and it is off by default. |
| MOD-I814 | uPortal-start | `./gradlew tomcatStop tomcatStart` stopped Tomcat and didn't start it again. It now does both. |
| MOD-I815 | Layout | Reading a layout attribute that a node lacks added an unsaved node to the user's preferences, and the next page could fail with a 500. Reading no longer changes the preferences. |
| MOD-I816 | Import and export | On Windows, the permissions of a group with a colon in its key, such as a Grouper group, couldn't be exported. They can be now. |
| MOD-I817 | CI | The index job of uPortal-start didn't report that some sign-ins of its test load failed. Its error limit now holds for each step of a visit. |
| MOD-I818 | Persistence | A cached collection could keep an element that another request had just removed, and the list of all portlets then failed for up to 6 hours. The cached collections now use `READ_WRITE`, and `CachedCollectionRaceTest` checks each one. |
| MOD-I819 | Persistence | After a restart, a returning browser could lose the cookies that portlets had set, because the stored portal cookie was read from the cache only. New portal cookies now start with version 0 and are read from the database. |
| MOD-I820 | Groups | The group "Desktop Device Access" of uPortal-start had the phones in place of the desktop browsers. In 6.0 it has the desktop browsers, and `UPGRADING-6.0.md` says how to find where a site uses it. |
| MOD-I821 | Groups | When the groups of guests weren't cached, each guest request waited for the one before it and asked every source again. A request that waited now takes the answer from the cache. |
| MOD-I822 | Import and export | The import of a user kept attributes that the file didn't have, so it didn't restore the exported account. It now replaces all attributes of the user. |
| MOD-I823 | Groups | To find the PAGS groups of a person, the store read all definitions and then each of them once more by name. It now reads them once. |
| MOD-I824 | Persistence | For the main portal database, Hibernate now loads 16 entities or collections at a time in place of 4. A people search with about 1,250 hits runs 473 statements in place of 1,880. The databases for events still use 4. |
| MOD-I825 | Permissions | The permission editor listed the members of a nested group again at each place of the group. Only the first place lists them now, and the REST API marks the others with `membersAbove`. |
| MOD-I826 | Groups | With `personGroupsFrom=members` and a `personFilter`, every sign-in waited for a directory that hung. For people found in the last 24 hours, SmartLDAP now skips that search for 10 seconds after a failure (`ldap.smartLdap.personFailurePauseSeconds`), and they keep their groups. Others still wait. |
| MOD-I827 | Database | The groups of a member, the attributes of a local account and the layout nodes of a user were read without an index. The 6.0 schema has an index for each. |
| MOD-I828 | Permissions | Each permission check ran in a transaction of its own, which made long lists of portlets slow. The check now runs without one. |
| MOD-I829 | Groups | Group pages and permission lists read each member or target with statements of its own. The sources in the portal's database now read up to 500 of them together, and a source such as LDAP is still asked for one person at a time. Each holder of a permission still needs one statement. |
| MOD-I830 | Caching | The cache for layout nodes was smaller than the one for their attributes, so nodes were read one at a time. It now has room for them. |
| MOD-I831 | Groups | A sign-in clears the groups that the group store has cached for the person. |
| MOD-I832 | Groups | With many groups, the first page of a person was slow, because the portal read all groups below each audience. It now reads the groups above the person, which changes a few answers, and `UPGRADING-6.0.md` lists them. |
| MOD-I833 | Tenants | The files for a new tenant asked for a group and portlets that the data of uPortal-start lacked, so adding a tenant failed. They now need only `data/base`, and CI adds a tenant. |
| MOD-I834 | Sign-in | On MariaDB, MySQL and SQL Server, a user who typed the name of a local account in another case couldn't sign in, and now can. With `REMOTE_USER` in another case the sign-in still fails. |
| MOD-I835 | Copy tool | The copy tool copied each table on one connection, so one large table held up the whole copy. It now copies and verifies tables above 250,000 rows in key ranges. |
| MOD-I836 | Copy tool | `--clear-target` failed on a PostgreSQL target with many raw events, because it removed every large object in one transaction. It can now clear such a target. |
| MOD-I837 | Copy tool | `--clear-target` deleted `UP_PERSON_DIR` very slowly on PostgreSQL. It now uses one TRUNCATE. |
| MOD-I838 | Tenants | The link in the mail to the contact of a new tenant didn't work. It does now, and tests follow it. |
| MOD-I839 | Tenants | The report of the Tenant Manager said that the mail to the contact was sent even when the mail server was down. It now says that the mail couldn't be sent. |
| MOD-I840 | Tests | Tests send the portal's two kinds of mail to a test mail server and follow their links. |
| MOD-I841 | Tests | Sign-in with `REMOTE_USER` has unit tests and an end-to-end test with Shibboleth's identity provider and service provider in containers. |
| MOD-I842 | Sign-in | Attributes that the web server sends over AJP were read as ISO-8859-1, so a name such as "Zoë" was garbled. The attributes in `requestAttributeMapping` are now read as UTF-8, and a value that isn't valid UTF-8 stays as it is. |
| MOD-I843 | Docs | `REMOTE_USER.md` describes a setup with Shibboleth, and `UPGRADING-6.0.md` the change to UTF-8 for its attributes. |
| MOD-I844 | Copy tool | With `--resume`, the copy tool goes on after a failed copy in place of starting over. |
| MOD-I845 | Copy tool | The copy tool can copy only the recent raw events first (`--raw-events recent`) and the older ones while 6.0 runs (`older`). This shortens the time that the portal is off. |
| MOD-I846 | Copy tool | The copy tool could leave a database connection open until it ended, because its login timeout was read as 0. It now closes its connections. |
| MOD-I847 | Copy tool | The copy tool records a finished copy in a table of its own, `UP_DB_MIGRATE`, and then refuses to copy over that database. This protects what people changed in 6.0 since. The option `--discard-target-changes` turns the protection off, and so does deleting the table. |
| MOD-I848 | Sessions | With sessions in Redis, a saved portlet setting could be lost when two portlets of a page saved at once. Each entry now has a session attribute of its own. |
| MOD-I849 | Sessions | With sessions in Redis, a layout change could delete every tab added since the sign-in if another page of the user loaded at that moment. The layout manager now drops its old copy of the layout first. |
| MOD-I850 | Sessions | After a restart of Redis, the portal wasn't told any more when a session ended, because Redis had forgotten the setting for these messages. The portal now checks the setting every 30 seconds. With `org.apereo.portal.session.redis.skipconfigcommand=true` it doesn't check. |
| MOD-I851 | Sessions | The mode and window state of all portlets are in one session attribute. When requests overlap and each changes another portlet's window, one of the changes can be lost. |
| MOD-I852 | Sessions | When two pages show a portlet for the first time and the user saves its settings before the slower page ends, that page can store an empty entry over them. |
| MOD-I853 | Error pages | With sessions in Redis, everybody gets an error page while Redis is down. With `org.apereo.portal.session.redis.timeout=2000`, a signed-in user gets the portal's page after about 2 seconds, and a guest gets Tomcat's plain page after about 8 seconds. Without this setting, a Redis command can take 60 seconds, so both wait longer. |
| MOD-I854 | Sessions | With sessions in a Redis cluster, the portal listens to each master for the sessions that have ended. |
| MOD-I855 | Sessions | With sessions in a Redis cluster, the portal didn't notice when a replica took over from a failed master. It now reads the nodes again every 30 seconds, and at once when a node can't be reached or redirects a command. |
| MOD-I856 | Tests | uPortal-start tests the portal with sessions in real Valkey and Redis servers. |
| MOD-I857 | Groups | A sign-in clears the cached attributes, groups and permissions of the person. A site's own listener that clears a source of attributes needs an order below -1. |
| MOD-I858 | Groups | A page with a long list of people became slow while many others signed in, because it read up to 500 people again for each one. After a sign-in or another change, the next read now has 10 people, and the number doubles up to 500. |
| MOD-I859 | Caching | The caches of the portlet definitions now have room for 5,000 portlets in place of 1,000. With more portlets than the old limit, each request for the portlet registry read the database again. |
| MOD-I860 | Copy tool | The copy into PostgreSQL uses COPY where it can load the table, and INSERT for tables with large objects or rules. It checks the foreign keys once at the end if the database user may turn the checks off and no table has a trigger, a rule or a deferrable unique key. In a test this took less than half the time of single INSERTs. |
| MOD-I865 | Security | The number of iterations of a password hash is a setting, with 600,000 as the smallest value. |
| MOD-I866 | Security | uPortal 5.17 can't check the password hashes of 6.0. A site that goes back to 5.17 needs a build with the reader for them, a backup from before the upgrade, or new passwords. |
| MOD-I867 | Soffit | Tokens for soffits are encrypted with AES-256-GCM in place of jasypt's format. A soffit with an older `uPortal-soffit-renderer` needs a new build, or the portal the setting `encryptionFormat=uportal5`. |
| MOD-I868 | Sessions | The connection to Redis can use TLS and checks the host name of the server. It can also sign in with a user name. |
| MOD-I869 | Mail | The portal can use STARTTLS and sign in to a mail server with a user name and a password. |
| MOD-I870 | Configuration | Secrets can come from files in the folder that `UP_SECRETS_DIR` names, and new `ENC(...)` values use AES-256-GCM. Values in jasypt's format still work. |
| MOD-I871 | Docs | `docs/sysadmin/tls.md` describes which TLS versions and key exchanges a portal has on Java 21 and 25. |
| MOD-I872 | Tenants | Removing a tenant no longer deletes the user who is its contact, because that person may have other rights in the portal. |
| MOD-I873 | Import and export | The Delete page of the Import/Export portlet couldn't be used, because its form didn't react to a click. It now works, asks before it deletes and shows the answer. |
| MOD-I874 | Users | `removePortalUID` failed for a local account whose owner had never signed in. It now deletes such an account. |
| MOD-I875 | Tools | A data tool that ran for more than two minutes also ran the portal's scheduled tasks, which count and delete events. The tools now start without these tasks. |
| MOD-I876 | Import and export | A group or profile without a description got the word `null` as its description. Its description is now empty. |
| MOD-I877 | Import and export | The import of a group with 100,000 members takes about 11 minutes, because `EntityGroupImpl` copies the whole set for each new member. |
| MOD-I878 | Tests | A test in uPortal-start, `tests/db/round-trip.sh`, compares a database with the import of its own export. |
| MOD-I879 | Build | The SpotBugs baseline no longer has entries for code that is gone or was easy to correct. |
| MOD-I880 | Search | Parallel portlet searches could return nothing, because they shared one Lucene query parser. Each search now has its own. |
| MOD-I881 | Search | A portlet search such as `TCP/IP`, or with an open quote, returned nothing. It now looks for the words when the text isn't in the query syntax. |
| MOD-I882 | Search | A deleted portlet stayed in the search files, and its match hid every lower one. It is now removed from them, and a search skips it. |
| MOD-I883 | Search | A portlet search whose last word has a hyphen, such as `e-mail`, finds nothing until a space follows it. 5.17 has this too. |
| MOD-I884 | Gallery | A portlet dragged from the Customize panel onto the page wasn't added, and "Add to my Layout" did nothing. Both now work. |
| MOD-I885 | Gallery | A search or category in the Customize panel was empty after a change of the page in the list. It now shows its results. |
| MOD-I886 | Gallery | The Customize panel was in English for everyone and used `/uPortal` as a fixed path. It now follows the user's language and the portal's own path. |
| MOD-I887 | Tests | The scripts of the Customize panel have unit tests with Vitest, in `uPortal-webapp/src/test/javascript`. The other scripts of the theme don't have unit tests yet. |
| MOD-I888 | Accessibility | The arrows of the Customize panel have no accessible name, so a screen reader can't say what they do. |
| MOD-I889 | User interface | The script of the older entity selector, `modern-entity-selector.js`, uses the fixed path `/uPortal` to create a PAGS group. This fails in a portal with another path. The selector of the admin pages is separate and doesn't use this script. |
| MOD-I890 | Tests | uPortal-start's Integration workflow has a smoke test with a soffit in a running portal. |
| MOD-I891 | Layout | A page that saved the merged layout could overwrite a tab that was saved at the same moment, mostly with sessions in Redis. It now saves only if the stored layout is still the one that it read, and otherwise merges again. |
| MOD-I892 | Sessions | With sessions in Redis, a deleted portlet made another portlet with the same temporary id fail. It no longer does. |
| MOD-I893 | Layout | A layout load used a database connection while it waited for a second one, so many loads at once could use up the pool and fail. A load now takes one connection at a time. |
| MOD-I894 | Spring | uPortal runs on Spring Framework 7.1 and Spring Security 7.2, which have open-source support. Spring Framework 6.2 lost it in 2026. |
| MOD-I895 | REST API | The short JSON of `/health-check` is no longer compressed on Spring 7. The body is the same. |
| MOD-I896 | Persistence | uPortal runs on Hibernate 7.4, which Spring 7.1 supports. On 6.6, calls to methods that are new in Jakarta Persistence 3.2 compiled and then failed at runtime. |
| MOD-I897 | Security | Spring Security 7 redirects to `/login` with a relative address, without the scheme and the host. It leads to the same page. |
| MOD-I898 | Security | An ID token of the portal ends with the session it was issued in, by a sign-out or a timeout. The claim `sid` has the id of the sign-in, and the servers of a cluster tell each other which ones have ended. |
| MOD-I899 | Security | A bearer token signs a user in for its own request only, and the client sends it with each request. The answer to such an API request doesn't set a session cookie. If the session already has a signed-in user, the request belongs to that user. |
| MOD-I904 | Database | MariaDB has a Hibernate dialect of its own in uPortal, which reads the version of the server. On Hibernate 7, a query failed there with the dialect for MySQL. |
| MOD-I905 | Translations | Hibernate 7 can't read a stored locale with a short variant. uPortal reads and writes locales with a converter of its own. |
| MOD-I906 | Persistence | On Hibernate 7, an entity found by a cached natural id could be changed in a read-only transaction. `BaseJpaDao` now passes the read-only mode on. |
| MOD-I907 | Database | On Oracle, a character such as an emoji in a very long text could be stored as two replacement characters. The dialect now sends the long text of events and portlet preferences in a way that keeps it. |

## Questions and their answers

| Number | Area | What it is |
| --- | --- | --- |
| MOD-Q1 | Packaging | uPortal 6.0 is a WAR on an external Tomcat 11, because that runs the portlet WARs next to it in a documented way. Spring Boot inside the WAR can follow later, and Jetty isn't planned. |
| MOD-Q2 | Build | uPortal builds with Gradle 9 and Groovy scripts, with all versions in `gradle.properties`. Convention plugins with a version catalog, the configuration cache and Kotlin scripts can follow in that order. |
| MOD-Q3 | uPortal-start | uPortal-start signs users in with uPortal's own login by default. A CAS 8 server is an option with `authMode=cas`. |
| MOD-Q4 | Database | A fresh database gets its schema from Hibernate, and a 5.17 database is copied into it. Changes of the schema after 6.0 are to use Flyway, because its core has the Apache license, with one SQL file for each database. |
| MOD-Q5 | Portlets | uPortal has its own copies of Pluto and Spring Portlet MVC, and uPortal-start transforms portlet WARs from `javax` to `jakarta` at build time. Web components and admin pages replace uPortal's own portlets step by step. |
| MOD-Q6 | Docs | The design decisions for 6.0 are recorded as ADRs in `docs/developer/adr`, in place of one large RFC. |
| MOD-Q7 | Performance | "High traffic" means a large campus: about 100,000 users, 5,000 sessions at once, 5 million raw events a day kept for 30 days, and 2 years of statistics. The index tests use this size as scale 1. |
| MOD-Q8 | Performance | Query statistics from a real portal, without personal data, would help to check the indexes. None are available so far, and the tests use generated data. |
| MOD-Q9 | Portlets | Only Liferay maintains alternatives to Pluto and Spring Portlet MVC, and every portlet would have to be rebuilt for them. uPortal builds its own copies and replaces its own portlets with web components and admin pages. |
| MOD-Q10 | Caching | uPortal's caches use Caffeine behind Spring's cache API, and the servers of a cluster tell each other about removals through JGroups. Redis or Valkey can hold sessions, and using them for caches is open. |
| MOD-Q11 | Scheduling | Scheduled tasks run on Spring's `ThreadPoolTaskScheduler`, each with its own start delay. Tasks that only one server may run at a time use `IClusterLockService`. |
