# Spikes for three libraries with no Jakarta release

Branch `docs/jakarta-library-spikes` in uPortal, from `feat/uportal-6` at `f3c9d78`. The survey
`.claude/modernization/research/jakarta-readiness.md` (summary items 4 and 5, rows P5-e, P5-f and
P5-g, open questions 3, 4 and 9) found three libraries in the uPortal WAR with no Jakarta
release: person-directory 1.8.16, resource-server 1.5.3 and Cernunnos 1.4.0. The WAR is migrated
in source at the Jakarta step, so nothing transforms the jars inside it. This note gives the owner
the facts for each decision, checked by running.

## Report

* **Head:** see `git log origin/feat/uportal-6..docs/jakarta-library-spikes`. One code commit,
  `d4441d5`, split into three as patches in `.claude/modernization/handoff/jakarta-library-spikes/`
  (section 1), and this note with the spike sources in `notes/jakarta-library-spikes/`.
* **person-directory:** stay on 1.8.16 for 6.0 and copy in the 5 classes that 3.x dropped. The
  code commit does that. 1.8.16 runs on Spring 6.2, 7.0 and 7.1 in a spike outside the portal.
  3.0.1 would change about 25 files in uPortal and every site's LDAP source.
* **Cernunnos:** it can cross unchanged. Only its servlet, portlet and mail classes name renamed
  packages, and uPortal's scripts never load them.
* **resource-server:** copy the classes uPortal uses into uPortal, as was done for Pluto, and
  drop the page cache filter. Serve pre-compressed files instead. In a harness with uPortal's
  filter order, the page cache also replaces the one-year `Cache-Control` with `max-age=0`.
* **Not done:** anything that needs uPortal-start. The session's permission check refused
  `add_repo` for `christianmurphy/uPortal-start` (reported to the coordinator at the start). So
  there is no uPortal-start branch, no `dataInit` or `dataExport` run, and no measurement in a
  running portal.
* **Runs (uPortal, head `8408c3d`):** DB copy tool 47535712341 and DB integration 47535712403
  pass. CI 47535712269 fails only on the known red: the four Havana zone tests in
  `uPortal-events` on Java 25 (job 145724223382, `AggregationIntervalHelperImplZoneTest` and
  `AggregationIntervalJodaParityTest`), which `fix/aggregation-zone-tests` addresses. That job
  stopped after 12 modules. `uPortal-persondir` ran there (10 of 10 pass), and
  `uPortal-security-authn` and `uPortal-webapp` didn't. For those two, the local runs below are the
  evidence. The Java 21 job was cancelled when the Java 25 job failed. uPortal-start's paired
  runs (Integration 47535860757, HTTP replay 47535860967 and others) were started by the
  coordinator, and this session can't read them. No processes are left running. Worktrees:
  `/home/user/wt/pd301` (3.0.1 compile), `/home/user/wt/crn-trace` (class loading trace) and
  `/home/user/wt/split` (the split), all disposable.
* It is Java 17 bytecode (class version 61) built against Spring 6.0.1. uPortal can't take it
  before the Java 17 runtime and the Spring 6 step.
* `IPersonAttributeDao` changed. `getPerson` and `getPeople` take an extra
  `Set<IPersonAttributes>`, `getTags()` is a new abstract method, and the interface extends
  `Ordered`. A compile of uPortal with `-PpersonDirectoryVersion=3.0.1` (on top of the copy
  commit) fails in `uPortal-persondir`, `uPortal-groups-local` and `uPortal-events` tests with
  12 errors, and Gradle stops the modules that depend on them. From the code, 6 classes extend
  person-directory DAOs or their interface, and about 20 files call the changed methods. With tests and
  mocks, that is about 25 to 30 files.
* LDAP: `V3Test` shows the docs' bean failing with `ClassNotFoundException`. The replacement,
  `LdaptivePersonAttributeDao`, takes a connection factory and a search filter in place of a
  context source and a query type. Every site with an LDAP source would rewrite its bean. It also
  finds nobody for `cn=S*`, because its `FilterTemplate` escapes the `*`, while 1.8.16 makes a
  substring filter. The exact match works.
* Upstream: 3.0.1 (November 2022) is the last release on Central. The survey found the last
  commit on 2024-03-29.

### The code commits

On the branch, `d4441d5` holds the copy and the two fixes together. The coordinator asked for
them as separate commits so the copy can be read against 1.8.16. The split is in
`.claude/modernization/handoff/jakarta-library-spikes/` as patches for uPortal, to replace
`d4441d5` without a force push. After a review, they also include the reviewer's points, so the
result differs from `d4441d5` as the handoff README lists.

1. `refactor(persondir): copy the request attribute classes into uportal` copies the 5 classes
   into `org.apereo.portal.persondir.support` and points `PersonDirectoryConfiguration` and
   `CasAssertionSecurityContext` at them. After it, uPortal doesn't use any person-directory
   class that references `javax.servlet`, with either version. Only the package, the imports,
   the formatting, stale `(non-Javadoc)` comments and `@Required` (Spring 6 removed it) differ
   from 1.8.16. Each class says in its Javadoc that it is a copy and why, and UPGRADING-6.0 gives
   the old and new class and logger names. A site that redefines one of these beans in its
   overlay must use the new class names, because `CasAssertionSecurityContext` casts to the new
   interface, and a `logback.xml` that sets levels for the old loggers must set them for the new ones. On its own,
   this commit passes its tests and fails `spotbugsMain` with 6
   findings in the copied code. The next two commits fix them, and none goes into the baseline.
2. `fix(persondir): remove an attribute when its values are null`. The interface says the
   values may be null, and the original put the null into a `ConcurrentHashMap`, which threw
   `NullPointerException`. uPortal's callers (the filter and `CasAssertionSecurityContext`)
   never pass a null list. A site doesn't see a change. Only custom code that passed null and
   relied on the exception would notice.
3. `fix(persondir): strip line breaks from request values in the filter log`. The filter
   replaces CR and LF with `_` in the 3 log calls that print request values, and builds the
   debug message only when debug logging is on. The stored
   attributes don't change. A site sees a difference only in a log line for a header, cookie
   or parameter value that held a line break, which is the forged-line case the fix prevents.

`CopiedPersonDirectoryClassesTest` runs each copy next to the original from the 1.8.16 jar on the
same input and compares the results. It covers headers with `;` separated values, the user agent
header, `REMOTE_USER`, server name, cookies, parameters, request attributes, the mediating chain,
`clearExistingAttributes`, the current user fallback and clearing the request-scoped bean.
With the cookie step removed from the copied filter, it fails with `expected:<north> but was:<null>`. When uPortal drops
person-directory 1.8.x, delete the comparisons and keep the expected values.

Local results on JDK 21: `:uPortal-persondir:test` 11 of 11 pass on the patches,
`:uPortal-security:uPortal-security-authn:test` 4 of 4, `:uPortal-webapp:test` 418 pass and 76
skipped (the same skips as the tip), `spotbugsMain` on all three modules clean, `spotlessCheck`
and `check-freeze-store.py` pass.

Sessions keep the session-scoped `AdditionalDescriptors` under a new class name. A session that
Tomcat saved before the upgrade won't restore that bean. Sites already lose sessions on a portal
upgrade, so this adds nothing new.

### Recommendation

Stay on 1.8.16 for 6.0, with the 5 classes copied in (the commit above). It runs on the Spring
versions 6.0 targets. Moving to 3.0.1 costs more than it gives, mainly the LDAP change for every
site, and upstream is quiet. Exclude 1.8.16's unused JAXB 2 jars when the build is touched next.

* **Risk if it slips to the Jakarta step:** low. The commit is independent of the other steps.
* **Not verified:** a running portal with Shibboleth or CAS attributes, Active Directory, and
  uPortal's own DAO classes on Spring 6 (they are uPortal code and move with the Spring step).

## 2. Cernunnos (P5-g)

### Jar scan

Cernunnos 1.4.0 has 245 classes. Every renamed EE package is in these:

* `org.danann.cernunnos.runtime.web`: 19 classes name `javax.servlet`, and `CernunnosPortlet`
  and `RequestDispatcherTask` name `javax.portlet`
* `org.danann.cernunnos.mail.SendEmailTask`: `javax.mail`

The rest name only JDK packages: `javax.naming`, `javax.script`, `javax.sql` and `javax.xml`.

### Does it load them?

From the source: `XmlGrammar` builds the main grammar by running `main.grammar`, which only
records each entry's class name. `Entry.lazyLoad` loads a class the first time a script uses that
element. The servlet and portlet grammars are read only by `CernunnosServlet` and
`CernunnosPortlet`, which uPortal doesn't use. The main grammar's `request-dispatcher` entry
points at `RequestDispatcherTask`.

uPortal's 26 scripts use 48 element names and 8 phrases (`groovy`, `valueOf`, `jexl`, `singleNode`,
`crn`, `attributeNode`, `newDoc`, `sql`). None is a web or mail entry, and the Groovy and JEXL code in
the scripts doesn't reference a `javax` class.

### The run

`cernunnos/CrnCompileAllTest.java` compiles all 26 `.crn` files on the classpath and resolves
each phrase above. I copied it into `uPortal-webapp/src/test/java/spike` in the
`/home/user/wt/crn-trace` worktree, added
`jvmArgs "-Xlog:class+load=info:file=..."` to that module's test task there, and ran it together
with the tests that run Cernunnos for real: `ImportExportContextTest` (permission set export, then
import of the result), `ProfileExportTest` (profile export) and
`JaxbPortalDataHandlerServiceTest` (archive imports). 9 tests, all pass.

* 109 Cernunnos classes loaded. None is in `runtime.web` or `mail`.
* Their constant pools name `javax.naming`, `javax.naming.directory`, `javax.script` and
  `javax.sql` only.
* They call 33 Spring and Spring LDAP members (`JdbcTemplate`, `TransactionTemplate`,
  `DataSourceTransactionManager`, `LdapTemplate.search` and so on). `cernunnos/RefCheck.java`
  resolves each member by name and signature. All 33 resolve on Spring 6.2.19 with Spring LDAP
  3.3.8, on 7.0.11 with 4.0.7, and on 7.1.0 with 4.2.0. The check put the `commons-logging`
  1.3 jar on the classpath for the logging API, because Spring 7 drops `spring-jcl`. uPortal
  bans that jar (root `build.gradle`) and gets the same API from `jcl-over-slf4j`, as
  `uPortal-db-migrate` already does on Spring 7. Cernunnos's `XmlGrammar` uses that API too, so
  it is covered the same way.

### Recommendation

Cernunnos can cross unchanged. No transformed jar and no rewrite of the 26 scripts.

* **Risk if it slips:** low. If a later script uses a servlet, portlet or mail element, it fails
  at compile with `NoClassDefFoundError` on the Jakarta classpath.
* **Not verified:** a full `dataInit` and `dataExport` in uPortal-start (blocked). Most import
  scripts were compiled but not run, and SmartLdap's `ldap-search` was loaded but not run against
  LDAP. At the Jakarta step, run uPortal-start's `dataInit` and `dataExport` once with
  `-Xlog:class+load` and check that no `org.danann.cernunnos.runtime.web` class appears.

## 3. resource-server (P5-f)

### The 21 classes

`resource-server-api` has 10 main classes and `resource-server-utils` has 11 (plus an inner
class). `resource-server-core` (the aggregator) runs only in Gradle's build script classpath, and
`resource-server-content` is static files. Neither is in the WAR's Java code.

| Class | uPortal uses it | Servlet API | Other EE or Ehcache 2 |
| --- | --- | --- | --- |
| `aggr.ResourcesDao`, `ResourcesDaoImpl` | yes, `RenderingPipelineConfiguration` | none | `javax.xml.bind` (unmarshals `skin.xml`) |
| `aggr.AggregationException` | through the DAO | none | none |
| `aggr.om.Resources`, `Included` | yes, uPortal-web, -rendering, -utils-core | none | `javax.xml.bind` annotations |
| `aggr.om.BasicInclude`, `Css`, `Js`, `Parameter`, `ObjectFactory` | through `Resources` | none | `javax.xml.bind`, and jaxb2-basics `Equals2`, `HashCode2`, `ToString2` |
| `utils.aggr.ResourcesElementsProvider` | yes, 8 main files | `HttpServletRequest`, `ServletContext` in its methods | none |
| `utils.aggr.ResourcesElementsProviderImpl` | yes, `RenderingPipelineConfiguration` | yes, and Spring's `ServletContextAware` | `javax.xml.bind` |
| `utils.aggr.ResourcesElementsProviderUtils` | through the filters | `ServletContext` | none |
| `utils.cache.AggregationAwarePageCachingFilter` | parent of the next | yes | extends `ehcache-web`'s `SimpleCachingHeadersPageCachingFilter` |
| `utils.cache.ConfigurablePageCachingFilter` | yes, `cacheContext.xml` | through its parent | Ehcache 2 `CacheManager` |
| `utils.filter.PathBasedCacheExpirationFilter` | yes, `cacheContext.xml` | yes | none |
| `utils.filter.AggregationAwareFilterBean` | no. uPortal-web has its own | yes | none |
| `utils.filter.CacheExpirationFilter` | no | yes | none |
| `utils.taglib.ResourceIncludeTag`, `AggregatedResourcesTag`, `JavaScriptMinificationTag` | no. `include.jsp` declares the `rs` taglib, and no JSP uses an `rs:` tag | `javax.servlet.jsp` | none |

So uPortal needs 15 of the 21 classes. The 7 `aggr.om` classes are JAXB 2.2.6 output, and the XSD
is not in the jar. The api jar's JAXB is a second renamed package that the survey didn't list:
`javax.xml.bind` moves to `jakarta.xml.bind` at the same step as the servlet API.

### Copy or release upstream

**Copy into uPortal.** About 14 files and 2,600 lines: the api jar (1,700 lines, 1,270 of them
generated) and 4 utils classes (`ResourcesElementsProvider`, its `Impl` and `Utils`, and
`PathBasedCacheExpirationFilter`, 890 lines). The JAXB model either becomes generated code from
the upstream XSD in uPortal's build, or the generated classes are copied and renamed by hand. It
depends on the same jaxb2-basics successor as uPortal's own JAXB classes. The page cache filter is
not copied (below), and the `rs` taglib line goes from `include.jsp`. The build-time aggregator in
`uPortal-webapp/build.gradle` keeps using the upstream `resource-server-core` and `-api` jars on
Gradle's classpath. That is unaffected, because it is not in the WAR. This matches what was done
for Pluto, and the classes then move with uPortal's own Jakarta rename.

**A Jakarta release upstream.** A resource-server 2.0 would move the 2 library jars to Jakarta
(servlet, JSP and JAXB) and to Spring 6 with Java 17. The 2 page cache filters would
go or be rewritten. The project would also keep a 1.x line
for uPortal 5 and the `resource-server` WAR (Spring Boot 2.7, which
the survey puts through the WAR transform). Central shows 1.5.3, released on 2026-04-28. The
survey found the last commit on 2026-10-09 and a Renovate rule that pins `javax` because its
consumers are still on Java 11. The repository is `uPortal-Project/resource-server`, the same
organization as uPortal, so the maintainers are uPortal's. I couldn't check who commits there.
This session can only read the `christianmurphy/uportal` repository.

### The page cache today

`cacheContext.xml` wraps `ConfigurablePageCachingFilter` in uPortal's `AggregationAwareFilterBean`,
and `web.xml` maps it to `*.js` and `*.css`, ahead of `CacheExpiresFilter`
(`PathBasedCacheExpirationFilter`). It caches only when the skin is aggregated. The cache is
`org.apereo.portal.utils.cache.ConfigurablePageCachingFilter.PAGE_CACHE` in `ehcache.xml`: 250
entries in memory, `timeToIdleSeconds="900"`, `timeToLiveSeconds="0"`, LRU, in memory only. Each entry
holds the whole response.

I couldn't measure it in a running portal. `pagecache/PageCacheSpike.java` measures it in an
embedded Tomcat 9.0.124 with the DefaultServlet, `compression="on"` and the same two filters in
the same order, configured as `cacheContext.xml` and `ehcache.xml` configure them. The files are
uPortal's `font-awesome.css` (28 KB) and 40 of its JS files joined (250 KB), named like aggregated
skin files. Keys seen in the cache: `GET/uPortal/media/skins/respondr/respondr.aggr.min.cssnull`
(method, URI and query string, so each `?v=` value is a new entry), each with TTI 900 and TTL 0.

| Mode | 250 KB JS, gzip asked | `Cache-Control` | ETag and Last-Modified | Requests per second, 1 thread / 8 threads (last round) |
| --- | --- | --- | --- | --- |
| today: page cache, then expires filter | 48,309 bytes, gzip | `max-age=0`, `Expires` = now | strong ETag and Last-Modified from the time the entry was cached | 2,443 / 7,716 (other rounds up to 3,982 / 13,103) |
| no page cache, Tomcat defaults | 249,971 bytes, **not compressed**. Tomcat uses sendfile for files over 48 KB and doesn't compress them | `public, max-age=31536000` | from the file | 1,584 / 4,296 |
| no page cache, `useSendfile="false"` | 48,309 bytes, gzip on every request | `public, max-age=31536000` | from the file | 158 / 684 |
| no page cache, `.gz` files beside the originals, DefaultServlet `precompressed=true` | 47,588 bytes, gzip | `public, max-age=31536000` | from the file, `Vary: accept-encoding` | 4,017 / 12,624 |

Conditional requests answered 304 in every mode. The 28 KB CSS was compressed in every mode.

From the harness, and not yet from a running portal:

* The page cache's main effect today is gzip for files over 48 KB. Pre-compressed files give the
  same speed with no cache.
* With today's order, the page cache sets `Cache-Control: max-age=0` from its TTL of 0, over the
  one-year value the expires filter sets inside it. Browsers then revalidate aggregated files on
  every page view instead of keeping them for a year. If a running portal shows the same, removing
  the page cache changes the headers uPortal sends, and the HTTP replay must register it.

### Recommendation

Copy the 15 classes uPortal needs into uPortal (as for Pluto), with the JAXB model generated from
the XSD. Don't copy the page cache. Write a `.gz` next to each aggregated file in the build step
that already aggregates, and serve them with the DefaultServlet's `precompressed` option. Keep
`PathBasedCacheExpirationFilter` (copied) for the one-year header. A small filter over Spring's
cache API isn't needed. A 2.0 release upstream is possible, but it needs an owner and keeps two
lines alive, and uPortal is its only Java consumer.

* **Risk if it slips to the Jakarta step:** medium to high. uPortal doesn't compile on Jakarta
  without it, and the page cache must go before that anyway, with the Ehcache 2 removal (S6b).
* **Not verified:** the headers and timings in a running portal (uPortal-start blocked), whether
  another filter in uPortal's chain changes `Cache-Control` for these files, and where the
  DefaultServlet's `precompressed` setting belongs (uPortal's `web.xml` or uPortal-start's Tomcat
  `conf/web.xml`).

## Brief for the resource-server copy

For the session that does the copy once the owner chooses it. Branch `refactor/resource-server-copy`
in both repositories. Only step 5 changes behaviour: it changes headers.

1. **Classes.** Copy these 15 from resource-server 1.5.3 (`-sources.jar` on Central has them),
   keep the code as it is apart from the package, and point uPortal's callers at the copies:
   * from `resource-server-api`: `aggr.ResourcesDao`, `ResourcesDaoImpl`,
     `AggregationException`, and the 7 `aggr.om` classes (`Resources`, `Included`,
     `BasicInclude`, `Css`, `Js`, `Parameter`, `ObjectFactory`, plus `package-info`)
   * from `resource-server-utils`: `utils.aggr.ResourcesElementsProvider`,
     `ResourcesElementsProviderImpl`, `ResourcesElementsProviderUtils` and
     `utils.filter.PathBasedCacheExpirationFilter`

   Put them in `uPortal-utils-core`, which declares the two jars today, such as
   `org.apereo.portal.utils.web.resource` (the owner may prefer another name). Callers: 8 main
   files in uPortal-rendering, uPortal-web, uPortal-utils-core and uPortal-webapp
   (`RenderingPipelineConfiguration`), 5 test files, `cacheContext.xml` and
   `renderingPipelineTestContext.xml`. Then remove `resource-server-api` and `-utils` from
   `uPortal-utils-core/build.gradle`. Keep `resource-server-core` on the build script classpath
   and the `-content` webjar: they don't reach the WAR's Java code. Add a test in the style of
   `CopiedPersonDirectoryClassesTest` that runs each copy next to the original and compares them.
2. **The JAXB model.** The 7 `aggr.om` classes are xjc 2.2.6 output with jaxb2-basics
   (`Equals2`, `HashCode2`, `ToString2`). The XSD isn't in the jar. Take it from the
   `uPortal-Project/resource-server` repository at the 1.5.3 release tag (likely under
   `resource-server-api/src/main/resources`) and generate the classes in `uPortal-io-jaxb`'s
   xjc task, which already runs jaxb2-basics. If the tag can't be reached, `schemagen` on the
   copied classes gives an XSD to start from; check it against `skin.xml` and
   `common_skin.xml`. Generated code then follows uPortal's own JAXB through the Jakarta step.
   Decide this before copying. Keep the class names and the `equals` and `hashCode` behaviour,
   so the callers don't change.
3. **The taglib.** Remove `<%@ taglib prefix="rs" uri="http://www.jasig.org/resource-server" %>`
   from `WEB-INF/jsp/include.jsp`. No JSP in uPortal uses an `rs:` tag. A site whose own JSPs
   do needs a line in `docs/UPGRADING-6.0.md`.
4. **Pre-compressed files.** After `aggregateRespondrSkins` in `uPortal-webapp/build.gradle`
   (and the right-to-left copy of the skin), write `<file>.gz` beside each `*.aggr.min.js` and
   `*.aggr.min.css` under `build/generated-sources/skin/main/webapp`, with
   `java.util.zip.GZIPOutputStream` in a Gradle task so the build doesn't need a `gzip` binary.
   Declare the inputs and outputs so the build cache keeps working.
5. **Serve them and drop the page cache.** Turn on the DefaultServlet's `precompressed`
   option. Either declare a servlet named `default` with
   `org.apache.catalina.servlets.DefaultServlet` and `precompressed=true` in uPortal's
   `web.xml` (the WAR overrides Tomcat's definition, keeps the setting next to the build step,
   and ties `web.xml` to Tomcat), or set it in uPortal-start's Tomcat `conf/web.xml`. I'd take
   uPortal's `web.xml`. Then remove the `pageCachingFilter` bean from `cacheContext.xml`, its
   `<filter>` and `<filter-mapping>` from `web.xml`, and the
   `ConfigurablePageCachingFilter.PAGE_CACHE` cache from `ehcache.xml` and
   `ehcache-no-jgroups.xml`. Run `CacheConfigurationCoverageTest`. Keep `CacheExpiresFilter`,
   now with the copied class.
6. **What the replay must register.** Run uPortal-start's `tests/replay` against 5.17 first,
   without the change, to see today's headers for an aggregated skin file. The harness predicts
   `Cache-Control: max-age=0` and an `Expires` of the request time. With the change, expect for
   `*.aggr.min.js` and `*.aggr.min.css`: `Cache-Control: public, max-age=31536000`, `Expires` a
   year ahead, a weak `ETag` of the form `W/"<size>-<mtime>"` in place of a time-based strong
   one, `Last-Modified` from the file, a new `Vary: accept-encoding`, and a slightly different
   gzip `Content-Length`. Register each in `tests/replay/intended-differences.json` as
   `visible`, with an UPGRADING-6.0 heading, because browsers and proxies cache differently
   afterwards. If the replay shows the one-year header today, another filter is at work, and
   the note's harness result needs a second look before step 5.
7. **Evidence.** Gradle tests of uPortal-utils-core, uPortal-rendering, uPortal-web and
   uPortal-webapp, `spotbugsMain` on each, the replay run, and `curl -sI -H 'Accept-Encoding:
   gzip'` on an aggregated file in a local portal before and after (headers and bytes).

Size: about 14 copied files (2,600 lines, half of them generated), about 15 changed callers and
configuration files, one Gradle task and one `web.xml` entry. It can be done on `javax` now, before
the Ehcache 2 removal (S6b) and the Jakarta step, and both get smaller for it.

## How to repeat

* Maven Central answered 429 to version listings. All builds used Google's mirror through an init
  script outside the repository that also removes `repo.maven.apache.org` (agent guide section 8).
* person-directory: `cd notes/jakarta-library-spikes/persondir && ./run.sh v1-s6.2.19
  -PspringVersion=6.2.19 -PspringLdapVersion=3.3.8`, and `-PpdVersion=3.0.1` for `V3Test`. The
  script calls uPortal's `gradlew` at `/home/user/uPortal`.
* Cernunnos: copy `CrnCompileAllTest.java` into `uPortal-webapp/src/test/java/spike` and add
  the `-Xlog:class+load` option to that module's test task. `RefCheck.java` runs as
  `java -cp <spring jars> RefCheck.java <refs file>`. The refs file is the `javap -v` member list
  of the loaded Cernunnos classes that name `org/springframework`.
* Page cache: in `pagecache/`, put the two files under `webroot/media/skins/respondr/` as
  `respondr.aggr.min.css` and `.js` (gzip them with `gzip -9 -k` for the precompressed mode),
  then run `gradlew -p . run -Pmode=nocache,nosendfile,current,precompressed`.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I457 | person-directory 1.8.16 runs on Spring 6.2.19, 7.0.11 and 7.1.0 (JDBC, the docs' LDAP bean, merging, additional descriptors) in a spike outside the portal. 3.0.1 needs Java 17 and Spring 6, changes `IPersonAttributeDao`, and dropped the LDAP DAO the docs tell sites to use. |
| MOD-I458 | The 5 person-directory classes 3.x dropped are copied into `uPortal-persondir`. uPortal no longer uses person-directory's `javax.servlet` class. |
| MOD-I459 | Cernunnos 1.4.0 can cross to Jakarta unchanged. Its servlet, portlet and mail classes load only by name from a script, uPortal's 26 scripts use none of them, and the classes that load call Spring APIs that exist in Spring 7.1. |
| MOD-I460 | The resource-server page cache, in uPortal's filter order, sends `Cache-Control: max-age=0` for aggregated JS and CSS in a harness. Its other effect is gzip for files over 48 KB, which pre-compressed files give as fast. Unconfirmed in a running portal. |
| MOD-I461 | resource-server's api jar also uses `javax.xml.bind`, and uPortal uses 15 of its 21 classes. The `rs` taglib is declared in `include.jsp` and never used. |
