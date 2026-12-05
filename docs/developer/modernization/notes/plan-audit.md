# Test plan audit

Branch `test/plan-audit` in uPortal, from the integration tip `f3c9d7873`. The owner asked
whether the test plan is strong enough for the rest of the migration. Part 1 answers with
evidence. Part 2 adds tests for the worst gaps.

## Report

Part 1 (the audit) and Part 2 (tests for gaps 1 to 3) are done. Part 2 is described after
section 5, with the seeded faults each test caught.

**Short answer: no, not yet.** The plan catches what it was built for: schema and data drift
against 5.17, rendering of each bundled portlet, and request and response changes on one database.
It doesn't reliably catch the two kinds of fault the remaining phases are most likely to cause:

1. **Stale data on a cluster.** The cache provider switch rewrites the replication of 112 caches.
   A unit test guards 3 of them. The two-node Cluster job checks a few flows on one database and
   found the last permission race once in 24 runs (MOD-I403).
2. **Changed framework behavior that only shows under concurrency or in a cache.** Of the 43
   product findings in MOD-I361 to MOD-I449, 11 were first seen as a spec that passed only on its
   retry, one by the Cluster job once in 24 runs, and 19 by a person reading code or measuring.
   Only 5 were caught by the topic's own tests before the merge. Every Hibernate 5.6 behavior change in the range
   (MOD-I432, MOD-I434, MOD-I437) was found by a person or by a job after the landing.

Also, sets that the plan counts on haven't run. uPortal has never had a scheduled run on the fork
(the schedules don't fire there), uPortal-start's nightly sets last ran on 2026-10-11
(MOD-I443). The Load job hasn't run since its artifact was renamed (MOD-I371).

uPortal-start couldn't be read from this session: attaching it was refused by the permission
check. Its parts below come from uPortal's LOG, ADR 0010 and the notes. The coordinator or a
session with uPortal-start should check the rows marked *(from LOG)*.

## 1. Detection of the recent regressions (MOD-I361 to MOD-I449)

The table lists the product findings. CI and test-only rows (MOD-I367 to MOD-I371, MOD-I376,
MOD-I377, MOD-I384, MOD-I388, MOD-I393, MOD-I395 to MOD-I398, MOD-I401, MOD-I402, MOD-I407,
MOD-I409, MOD-I410, MOD-I421, MOD-I428, MOD-I438, MOD-I440 to MOD-I447, MOD-I449) are left out.

"First seen by" uses these labels:

* **topic**: the topic's own tests or required runs, before the merge.
* **review**: a person or agent reading code, a spike or a measurement. No test failed.
* **retry**: a Playwright spec that passed only on its retry (`failOnFlakyTests`), on any branch.
* **tip**: a job that topic pushes didn't run, red on the integration tip after a landing.
* **local**: an agent's local matrix.

| Row | What broke | First seen by | How late | Got past |
| --- | --- | --- | --- | --- |
| MOD-I361 | Same structure id given to two requests | review (MOD-I360 work) | before any run failed | every test on every vendor |
| MOD-I362 | Counter store 1020 on MariaDB 11.6+ | review | same | same |
| MOD-I363 | Lost layout changes between sessions (5.17 bug) | tip, `reset-my-layout` failures | tip runs 38204127794, 38672160727 | unit tests |
| MOD-I364 | Old layout copy overwrites a save | review | open | everything |
| MOD-I375 | Entity registry request cache never hits | review | open | everything |
| MOD-I378, MOD-I400 | French Calendar loses its labels | retry, `visual-resource-server` | several runs | everything, deterministic for French users |
| MOD-I386, MOD-I389 | Admin overflow, row order differs by database | local matrix | before tip | push runs (pair not on push) |
| MOD-I391 | Locale save from two sessions answers 500 | retry (MOD-I390 analysis) | tip | unit tests |
| MOD-I392 | Random "Invalid username or password" on Spring 5.3 | retry, 3 specs in landing 2 tip run 42463431999 | tip | every topic check of the Spring 5.3 step |
| MOD-I394 | Concurrent user import deadlocks on MariaDB | retry, `self-edit-account` | tip | unit tests (single thread) |
| MOD-I399 | Concurrent layout saves fail on PostgreSQL | retry, `background-preference` sign-in | tip | unit tests |
| MOD-I403 | Old permission decision kept after a change | Cluster job, once in 24 runs | tip run 42458398202 | `AuthorizationImplCacheTest` |
| MOD-I404, MOD-I405, MOD-I406 | `putIfAbsent` refused, marker gaps, reload deadlock | review | open | everything |
| MOD-I408 | 500 on page render under load (shared DOM) | retry, `portlet-list` | several runs, also on HSQLDB | everything |
| MOD-I411 | Import of an exported permission set fails since 5.0 | review (measurement) | years | every import test |
| MOD-I412 | 2.6 stylesheet keys have no importer | topic (the MOD-I411 check) | before merge | |
| MOD-I414 | Jadira user types block Hibernate 6 | review | open | |
| MOD-I415, MOD-I416, MOD-I417 | Joda-Time parsing, jar, zone ids | review and the topic's comparison | before merge | |
| MOD-I418, MOD-I419 | `java.time` floors differ from Joda-Time | topic (`AggregationIntervalJodaParityTest`) | before merge | |
| MOD-I422 | NewsReader error with two sessions of one user | retry, `portlet-modes` | tip | everything, portlet bug |
| MOD-I423 | Hibernate 5.6 compile and boot breaks | topic (spike) | before merge | |
| MOD-I424, MOD-I425, MOD-I426 | Regions on `defaultCache`, Infinispan `removeAll`, timestamps not replicated | review (P4-3 plan) | open | `CacheConfigurationCoverageTest` checks names only |
| MOD-I427 | A request racing a logout shows the old user | retry, `session-timeout` on G-migrate | tip, pre-existing | unit tests |
| MOD-I429 | `JvmTimeZoneCheckTest` fails on Java 25 | tip | landing 8 | topic push ran Java 21 only |
| MOD-I430 | SQL Server id deadlock under parallel inserts | DB runs after the test pool changed (`-hibernate56` review), then tip | weeks: since the Hibernate 5.2 step | DB integration, whose old pool opened connections one at a time |
| MOD-I432 | Hibernate 5.6 cache lock timeout 0 | review | before merge | every test |
| MOD-I433, MOD-I435 | Two JPA jars, extra JAXB runtime | review | before merge | every test |
| MOD-I434 | Oracle increment check across schemas | review | before merge | |
| MOD-I436 | Test pool exceeds server connection limits | topic (DB integration) | before merge | |
| MOD-I437 | Hibernate 5.6 left 8 `Evaluator` subclasses uncached | tip, Query budgets | landing 10 (run 42743207405) | every unit test and every topic run |
| MOD-I439 | Failed sign-in message missing after a logout | retry, `reset-password` | open, cause unknown | |
| MOD-I448 | Header type-ahead slower than 5 seconds | retry, `search` | open, not looked into | |
| `aud` claim | jjwt 0.13.0 (upstream PR 3010) writes `aud` as a one-element array where 5.17 wrote a string | HTTP replay on `/api/v5-1/userinfo` (uPortal-start run 47525258734, job 145691163426) | on the upstream sync branch, before the merge | every unit test. Recorded in `notes/sync-upstream-2026-12.md` on `chore/sync-upstream-master` |

Counted by first detector (43 rows, MOD-I378 and MOD-I400 counted apart): review 19, retry 11,
topic 5, tip 4, local matrix 2, Cluster job 1, replay 1. What it shows:

* **Concurrency bugs are found by chance.** The retry finds that were looked into (all but
  MOD-I439 and MOD-I448) were real bugs, and 7 of them were races between requests or nodes (MOD-I391, MOD-I394, MOD-I399, MOD-I403,
  MOD-I408, MOD-I422, MOD-I427). MOD-I392 depended on the garbage collector. Each fix added a
  deterministic test, but nothing looks for the next one.
  `failOnFlakyTests` turns them into red runs, which is good, but a race that shows once in 24
  runs passes most topic pushes.
* **Framework behavior changes are found by people.** MOD-I432, MOD-I434 and MOD-I437 changed what
  Hibernate does with the same mapping. No test compares the effective mapping (cache regions,
  access strategies, id generators) before and after a step.
* **Jobs that run late find things late.** MOD-I429, MOD-I430 and MOD-I437 each made the tip red
  after a landing. Staging branches now run those jobs before a landing (MOD-D57, MOD-I440), which
  closes that part.
* **Pre-existing 5.17 bugs keep appearing** (MOD-I363, MOD-I411, MOD-I422, MOD-I427). They are
  found when a test happens to use two sessions of one user.

## 2. Remaining phases: what can break and whether a check would see it

Marks:

* **covered**: a check that runs on every topic push would fail.
* **nightly**: only a nightly or manual set would fail. Those sets haven't run since 2026-10-11
  (see section 3.6).
* **one**: covered by one database vendor or one browser only, or by a probabilistic check.
* **none**: no check would fail.

### P4-3 S2 to S6: the cache provider switch

| Way it can break a site | Check today | Mark |
| --- | --- | --- |
| A replicated cache stops invalidating on the other node (the switch rewrites 112 replicators) | `PermissionDecisionCacheRaceTest` for the 3 permission caches. Cluster job flows `invalidation-portlet`, `invalidation-layout`, `invalidation-permission` *(from LOG)* | one for 3 caches and 3 flows, **none** for the other 109 |
| A removal of a key the sender doesn't hold isn't sent (G3) | the permission race test, through Ehcache's own listener | one |
| `clear()` empties only the local node (G4, the Infinispan fault of MOD-I425) | the permission race test | one |
| Removals arrive out of order across the three permission caches (G2) | the permission race test, Cluster `permission-rounds` | covered (unit), one (cluster) |
| Puts start to replicate, or updates replicate by copy (G1) | the permission race test asserts no put is replicated, for its 3 caches | one |
| After a split heals, caches aren't cleared (G7) | `MergeViewCacheClearerTest`, Cluster `split-heal` | covered |
| Hibernate query results stale on another node (timestamps region, MOD-I426) | nothing | **none** |
| A cached portlet output served to the wrong user, or with the wrong lifetime (per-entry TTL changes in Caffeine) | `CachingPortletOutputHandlerTest`, `CachingPortletResourceOutputHandlerTest`, `PortletCacheControlServiceImplTest`, `HeaderSettingCacheControlTest` are all `@Ignore`d ("Breaks on move to Gradle"). Package coverage 7.3 % | **none** |
| A region falls to `defaultCache` (MOD-I424) | planned: missing cache strategy `fail` (S2) | none today |
| Site `ehcache.xml` files aren't converted | planned converter test (S6b) | none today |
| More database reads after the switch | Query budgets, on topic pushes since landing 12 | covered, one vendor *(from LOG)* |
| Slower pages under load | Load job, nightly, untested since MOD-I371 | **none** in practice |

### P5: javax-era cleanups (portlet upgrades, Jadira user types, JGroups 5, Tomcat 11 fixes)

| Way it can break a site | Check today | Mark |
| --- | --- | --- |
| A rewritten user type reads a 5.17 value differently (`fname`, `qname`, `json`, `stats_json`, `windowState`, `nullSafeString`, MOD-I414) | `EntityRoundTripGoldenTest`, goldens recorded on HSQLDB, run on 3 vendors per topic push and 6 at staging | covered |
| An upgraded bundled portlet renders differently or fails | `portlet-modes.spec.ts` (94 portlets, every mode), Pluto suite | covered, Chromium |
| A portlet keeps per-user state wrong with two sessions (MOD-I422 kind) | nothing deliberate | **none** |
| JGroups 5 join or auth fails (`HashedDaoAuthToken`) | Cluster `cluster-join`, `join-gives-up` | one |

### P6-1 and P6-2: the Jakarta switch on Spring 6.2, Spring Security 6, Tomcat 10.1, Hibernate 5.6 Jakarta

| Way it can break a site | Check today | Mark |
| --- | --- | --- |
| A transformed portlet WAR fails to start or render | Playwright `portlet-modes`, Pluto suite, Tomcat log summary | covered, Chromium |
| Sign-in keeps the session it arrived with (session fixation), or the security context isn't stored (Spring Security 6 no longer saves it by default) | Playwright sign-in specs pass or fail on the result. No test asserts that the session id changes at sign-in. The filter's unit tests mock one session object for both `getSession` calls | **none** for fixation, covered for "can sign in" |
| A request racing a sign-in or a logout sees the wrong user | `UserInstanceManagerImplTest` for the logout race (MOD-I427). MOD-I439 open | one |
| CSRF token format changes (Spring Security 6 masks tokens) break the web components | REST controller tests with CSRF, Playwright | covered |
| Cookie, header or redirect behavior of Tomcat 10.1 changes | HTTP replay against 5.17 | one (replay runs on one portal, one database) *(from LOG)* |
| Soffit or ID token claims change (jjwt, Jackson) | HTTP replay. Unit coverage of `soffit` packages 0 to 11 % | one |
| CAS sign-in breaks | the CAS job | one |
| Data written differently through `hibernate-core-jakarta` | goldens, DB integration | covered |

### P6-3: Hibernate 6.6

| Way it can break a site | Check today | Mark |
| --- | --- | --- |
| A column value is written or read differently (user types, `DATE` binding MOD-I413, enums, booleans) | `EntityRoundTripGoldenTest`, `JavaTimeColumnStorageTest` | covered (3 vendors per push, 6 at staging) |
| A query returns other rows or another order (HQL 6 semantics, Criteria removal) | `DaoQueryGoldenTest`. The layout store has 0 % unit coverage (`RDBMDistributedLayoutStore` 0/943 lines), so its queries are checked by Playwright only (the MOD-I224 lesson) | covered for DAOs, one for layout queries |
| Cache settings change silently (the MOD-I437 kind) | Query budgets catch more reads. No test compares the effective cache and id generator mapping | one |
| Id generators change behavior (increment, table or sequence, lock hints: MOD-I430, MOD-I434) | `ParallelIdAllocationTest` on every vendor | covered for parallel inserts, **none** for increment and naming |
| Upgrade in place from 5.17 fails or changes data | DB harness on each runtime database, Migration equivalence in place on PostgreSQL 18 and one copy pair per push *(from LOG)* | covered for PostgreSQL, nightly for the rest |

### P7: Spring 7, Hibernate 7.4, Tomcat 11, and the 6.0 schema with the copy tool

| Way it can break a site | Check today | Mark |
| --- | --- | --- |
| The copy tool converts a value wrongly (data corruption) | copy tool tests, row hashes, jqwik properties. PIT kills 65 % of the mutants. No test covers 219 of them (59 in `ValueCodec`, 36 in `GeneratorPositioner`) | covered for the common types, **none** for 219 mutants |
| The copy breaks on SQL Server or Oracle | copy tool pairs with SQL Server and Oracle, manual only | nightly |
| Jackson 3 changes a JSON format | HTTP replay | one |
| Path matching, trailing slashes, error pages (Spring 7, Tomcat 11) | HTTP replay, Playwright | one |
| The cluster lock is taken over wrongly | Cluster `failover-takeover`. `JpaClusterLockDaoTest.testAbandoned`, `testNotAbandoned` and `testConcurrentCreateLocking` are `@Ignore`d, and PIT leaves `isLockAbandoned`'s boundary alive | one |
| A 5.17 site on MySQL or Oracle can't upgrade | DB harness and goldens run there only at staging and by hand | nightly |

## 3. Weak evidence

### 3.1 Unit coverage of the code the next phases change

From Coveralls build 82945304 (tip run 42823091920, 2026-11-10), line coverage of the Java unit
tests only. Playwright doesn't count here. A low number means that only Playwright, or nothing, runs the code.

| Package | Covered lines | Phase |
| --- | --- | --- |
| `layout/dlm` | 216 of 3342 (6.5 %). `RDBMDistributedLayoutStore` 0 of 943, `DistributedLayoutManager` 55 of 549 | P6-3, P7 |
| `portlet/container/cache` | 48 of 661 (7.3 %) | P4-3 S6 |
| `spring/web/portlet` and its subpackages (the copied Portlet MVC) | 161 of 2359 (6.8 %) | P6-1 |
| `security/filter` | 0 of 426. `CorsFilter` 0 of 339 | P6-1 |
| `security/provider` | 488 of 1543 (31.6 %). `RDBMPermissionImpl` 0 of 354, `AuthorizationImpl` 41 % | P4-3, P6-1 |
| `security/provider/cas` | 5 of 116 | P6-1 |
| `soffit/*` | 0 to 11 % | P6-1, P7 |
| `utils/cache` | 394 of 745 (52.9 %). `CacheManagementHelper` 0 % | P4-3 |
| `concurrency/caching` | 110 of 195 (56.4 %) | P4-3 |
| `jgroups/auth` | 52 of 90 (57.8 %) | P5 |
| `hibernate`, `jpa`, `jpa/cache` | 79 to 91 % | |
| whole build | 25536 of 73545 (32.7 %) | |

### 3.2 Mutation testing

Run 42823103142 (manual DB copy tool run, 2026-11-10):

* Copy tool core: PIT killed 496 of 758 mutants (65 %). The test strength is 92 %, and 219 have no coverage
  (`ValueCodec` 59, `GeneratorPositioner` 36, `TableVerifier` 27, `TargetCodePageChecks` 24,
  `TextEncoding` 18). Survivors with coverage: `TargetCodePageChecks.read` 7, `ColumnPair.resolve`
  5, `RowHasher.add` 3. A surviving `RowHasher` mutant means a row hash can miss a changed value.
* `JpaClusterLockDao`: PIT killed 40 of 56 mutants (71 %), with a test strength of 75 %. Removing
  `EntityManager.persist` (lines 146 and 209), `flush` (211) and `setRollbackOnly` (299) survives.
* Nothing else in the build runs PIT.

### 3.3 Tests that assert little

A scan of the 1678 `@Test` methods in uPortal (`scratchpad` script, heuristics, checked by hand
for the cases named here):

* 25 `@Ignore` annotations, 15 of them with "Breaks on move to Gradle". They include the four
  classes that test the portlet output cache, `AuthorizationTester`, `ImportTest`, three
  `JpaClusterLockDaoTest` methods and five `ClusterLockServiceImpl*` methods. All of them guard areas the next phases change.
* `PortletPreferencesRESTControllerTest`: `getDefinitionPrefs`, `putDefinitionPrefs` and their
  `SessionNonConfig` cases are empty, with a comment that the authorization check "has been
  thoroughly tested through manual testing". The check that only administrators change a
  portlet's definition preferences has no test.
* `JpaStatisticalSummaryTest.testJpaStatisticalSummary` is commented out.
* About 90 more test methods have no assertion the scan could find. Most call a helper that
  asserts, or check that something compiles. The cases above are the ones that matter.
* 19 empty `catch (Exception e) {}` blocks in tests, 10 of them in `RequestCacheAspectTest`.
* 35 `Thread.sleep` calls in 11 test classes, 11 in `JpaPortalEventStoreTest` and 5 each in
  `JpaClusterLockDaoTest` and `DynamicThreadPoolExecutorTest`. None failed in the range, but they
  are the timing tests that slower database containers would hit first.

### 3.4 Specs that passed only on retry

Open: MOD-I439 (`reset-password.spec.ts:134`), MOD-I448 (`search.spec.ts:146`), MOD-I383 (three
unattributed), MOD-I385 and MOD-I387 (the set changes from run to run under load). Each earlier
retry in this range turned out to be a product bug (section 1), so these should be treated the
same way.

### 3.5 Checked on HSQLDB, one vendor or one browser only

* Goldens are recorded on HSQLDB and compared on other vendors with recorded differences.
* Playwright: HSQLDB, PostgreSQL 18 and MariaDB 12.3, with MySQL 9.7 nightly. Firefox and WebKit
  run only the layout checks at two widths *(from LOG)*.
* HTTP replay, query budgets and the Cluster job each run on one database *(from LOG; to be
  confirmed in uPortal-start)*.
* Migration equivalence: in place on PostgreSQL 18 and the MariaDB 11.4 to PostgreSQL 18 copy on
  push. Other pairs only nightly *(from LOG)*.
* DB integration on a topic push: PostgreSQL 18, MariaDB 12.3 and SQL Server 2025. MySQL and
  Oracle at staging and by hand.

### 3.6 Checks that haven't run

* uPortal: no scheduled run has ever happened on the fork (`actions/runs?event=schedule` returns
  0). The nightly CI cells ran by hand in run 42823091920 on 2026-11-10 and passed. The copy
  tool's SQL Server and Oracle pairs and PIT last ran by hand in run 42823103142.
* uPortal-start: the nightly and manual-only sets last ran on 2026-10-11 (MOD-I443). The Load
  job has never run since its artifact name changed (MOD-I371).
* The integration tip's last runs are from 2026-11-10.

## 4. Gaps ranked, with the cheapest test that would close each

| Rank | Gap | Cheapest effective test | Size |
| --- | --- | --- | --- |
| 1 | Cluster invalidation of all caches, before the provider switch | A unit test that pins which caches invalidate on other nodes (a list in a test resource) and checks G1, G3 and G4 for each of them through Spring's `Cache` API on two nodes. The two-node fixture is the only part that changes with the provider. **Part 2** | 1 day |
| 2 | Hibernate behavior changes in the mapping (MOD-I432, MOD-I437 kind) at 6.6 and 7.4 | A golden of the effective mapping, read from the session factory. It lists the cache region and access type of each entity and collection, and the id generator of each entity with its table or sequence and increment. A step that changes it shows a diff on the topic push. **Part 2** | half a day |
| 3 | Sign-in and logout session handling across the Spring Security 6 switch | A filter-level test with real mock sessions. It checks that a sign-in never keeps the session it arrived with, and that the signed-in person is never visible in the old session. **Part 2 if time allows** | half a day |
| 4 | Nightly and manual sets don't run | Run the full uPortal-start nightly set on each staging branch, or once a week by hand, and make `tip-status.sh` report its age | process, an hour |
| 5 | Portlet output cache untested | Make the four `@Ignore`d classes run again, and add a test that a private cache key differs per user and session | 1 day |
| 6 | Concurrency bugs found by chance | A Playwright spec per main flow that runs it in two sessions of one user at once, repeated, and a nightly "stress" profile with more workers | 1 to 2 days, uPortal-start |
| 7 | Copy tool value conversion | jqwik properties for `ValueCodec` per column type and vendor, until the 59 uncovered mutants die. Add `GeneratorPositioner` | 1 day |
| 8 | Portlet definition preference authorization untested | Fill the four empty tests with a stubbed `AuthorizationPrincipalHelper` path, or a Playwright case as a non-admin | 2 hours |
| 9 | Hibernate query results stale on another node (MOD-I426) | A Cluster job case: change a portlet definition on node A, list it on node B | uPortal-start, half a day |
| 10 | Cluster lock tests ignored | Make `testAbandoned` and `testNotAbandoned` run without sleeps, with a clock | half a day |

## 5. Sessions to start

1. **Concurrency in uPortal-start** (gap 6, with MOD-I439 and MOD-I448): a two-sessions-per-user
   spec for sign-in, layout edits, locale and preferences. MOD-I439's likely cause should be
   checked first: a guest request that starts a new session while the failed sign-in redirects.
2. **Portlet output cache** (gap 5), before P4-3 S6b, since Caffeine's per-entry expiry replaces
   what these classes do.
3. **Copy tool mutants** (gap 7), before the 6.0 schema step.
4. **Cluster job cases** (gap 9 and the caches that the list from gap 1 marks as invalidating but
   no flow checks), in uPortal-start, after Part 2 is merged.
5. **Run the nightly sets** (gap 4): the coordinator, once per landing.

## Part 2: tests for the top gaps

The tests below change only test code. Each was run against seeded faults on JDK 21 with
HSQLDB. The faults were reverted and never committed.

### Gap 1: `ClusterCacheInvalidationTest` (uPortal-webapp)

`cluster-cache-modes.txt` lists all 184 caches of `ehcache.xml` with what a change on one node
does on the others. Of them, 109 are `remove replace` and 72 `local`. The permission decision
caches are `remove`, and the AggrEvents update timestamps cache is `remove copy-new`. The test checks the
configuration against the list. On two nodes, through Spring's `Cache` API, it then checks for
every cache that a removal is applied on the other node also when the sender has no entry (G3),
that a clear empties the other node (G4), and that a replacement removes the other node's entry
where the mode says so. New entries must not be copied (G1), and local caches must not send
anything. Only its nested `EhcacheTwoNodes` class knows Ehcache 2 and JGroups. Step S6a of the P4-3
plan can add a second class like it on uPortal's own channel and keep the list and the tests.

| Seeded fault | Result |
| --- | --- |
| JGroups replicator removed from `PortletDefinitionImpl` in `ehcache.xml` | 5 of 8 tests fail. The mode test says `listed as 'remove replace', configured as 'local'`, and each behavior test gives the cache's name |
| `replicatePuts=true` on `PortletDefinitionImpl` | 2 fail: the mode test, and `aNewEntryReachesTheOtherNodesOnlyWithCopyNew` with "copied a new entry" |
| The test's recorder drops "remove all", as Infinispan does (MOD-I425) | `aClearEmptiesTheCacheOnTheOtherNodes` fails and lists all 112 caches |
| The test's recorder sends a removal only for a key in the sender's cache (G3) | `aRemovalReachesTheOtherNodesAlsoWhenTheSenderHasNoEntry` fails and lists all 112 caches |

The last two faults change the test's stand-in for JGroups, not uPortal. They show what the
channel of step S6a must do, since that channel takes the recorder's place.

Limits: the test's keys and values are strings. The real replicator skips a key or value that
can't be serialized and only logs a warning, so a cache whose real keys can't be serialized
passes here and still doesn't reach the other nodes. The modes follow the defaults of
ehcache-jgroups3replication 1.7.4, read from its jar: `replicateUpdatesViaCopy` is false unless
set, the other settings are true, and puts are always sent as copies. Every cache in `ehcache.xml`
sets these values itself today. `PermissionDecisionCacheRaceTest` assumes every default is true,
which doesn't matter while the values are set.

The test runs in under 2 seconds.

The words map to the modes of the `feat/cache-invalidation-channel` topic: `local` is LOCAL,
`remove` is REMOVALS and `remove replace` is INVALIDATE. That branch wasn't pushed when this was
written, so the mapping is taken from the coordinator's description. `remove copy-new` has no
counterpart there. Appendix A lists each cache that sends anything today, from `ehcache.xml`.

**Finding (not fixed, product code).** The AggrEvents update timestamps cache copies a new key to
the other nodes, but doesn't send a replaced value (`replicatePuts=true`,
`replicateUpdates=false`), and its comment in `ehcache.xml` says "not replicated". Hibernate
stores a table's invalidation time by replacing that key. So after the first change to a table,
the other nodes don't learn of later changes, and the AggrEvents query cache is on
(`hibernate-aggr-events.cfg.xml`). On a cluster, a node that doesn't run the aggregation can show
statistics query results from before the latest aggregation until the entries expire. This is read
from the configuration and from what the test shows on two nodes. It wasn't seen in a portal. The
PortalDb timestamps cache isn't replicated at all (MOD-I426). The cache provider switch should
decide both.

### Gap 2: `EffectiveMappingGoldenTest` (uPortal-webapp)

It writes what Hibernate built for the PortalDb unit to `golden/mapping/PortalDb.txt` (66 lines):
for each entity the root, the cache region and access type, the natural id cache, whether it is
versioned or mutable, and the id generator with its sequence or table, initial value, increment and
optimizer, and for each collection its cache. It compares with the golden through `GoldenFiles`,
so a change shows as a diff, and the golden is re-recorded on purpose like the others. The lines
don't depend on the database. The test runs on every vendor of the DB integration workflow.

| Seeded fault | Result |
| --- | --- |
| `@Cacheable` and `@Cache` on `GroupMembershipEvaluator` (MOD-I437 put back) | fails: the entity's line changes from `cache=org.apereo.portal.layout.dlm.Evaluator/EntityNonStrictReadWriteAccess` to `cache=none` |
| `allocationSize` 5 to 50 on `MessageImpl`'s generator | fails: `increment=5` becomes `increment=50` |
| `PortletList.items` from NONSTRICT_READ_WRITE to READ_WRITE (the reviewer's fault) | fails: `CollectionNonStrictReadWriteAccess` becomes `CollectionReadWriteAccess` |

The golden records the class of each access strategy, such as `CollectionNonStrictReadWriteAccess`,
because Hibernate 5.6's collection classes report READ_WRITE as their access type for the
nonstrict strategy too. The first version recorded that type, and a reviewer showed that changing
`PortletList.items` from NONSTRICT_READ_WRITE to READ_WRITE passed it. With the class recorded, the
same change fails the test.

Limit: it covers the PortalDb unit only. AggrEvents and RawEvents could get the same test with
their contexts. `CachedEntityHierarchyTest` stays, because it explains why a subclass must not have
its own `@Cache`.

### Gap 3: `PortalSignInSessionTest` (uPortal-spring)

It runs `PortalPreAuthenticatedProcessingFilter` at `/Login` with Spring's mock sessions and a
person manager that keeps the person in the session, as `BasePersonManager` does.

| Test | Seeded fault | Result |
| --- | --- | --- |
| `aSignInDoesNotKeepTheSessionItArrivedWith` | the `s.invalidate()` before a sign-in removed | fails: "The session the sign-in arrived with is still valid". `aWrongPasswordLeavesAGuestInANewSession` fails too |
| `aSignInThatFailsLeavesTheErrorAndNoSignedInPerson` | the `invalidate()` in the filter's `catch` removed | fails: "A signed-in person is in the session of a failed sign-in" |
| `aSignInWithTheCookieOfAnEndedSessionGetsANewSession` | | passes, holds the case after a logout (MOD-I439's flow) |

It doesn't reproduce MOD-I439. That failure needs the browser's cookie handling, so it belongs in
the uPortal-start session of section 5.

### Runs

Push runs on `3bcccb6`:

* DB integration 47535175269 passed on PostgreSQL 18, MariaDB 12.3 and SQL Server 2025. Every
  vendor gave the same mapping golden lines as HSQLDB. MySQL and Oracle run at staging.
* DB copy tool 47535175279 passed.
* CI 47535175297 failed in the Java 25 cell (job 145721230360). The only failures are the four
  known time zone tests in uPortal-events (`AggregationIntervalHelperImplZoneTest` and
  `AggregationIntervalJodaParityTest`), which `fix/aggregation-zone-tests` fixes. That failure
  stopped the build before uPortal-spring and uPortal-webapp, and the Java 21 cell was cancelled.
  So CI hasn't run the new tests yet. Locally they pass on JDK 21 (full uPortal-spring and
  uPortal-webapp suites) and on JDK 25 (the three new classes, 13 tests).

The `feat/cache-invalidation-channel` branch wasn't on the remote when this was written, so the
list file hasn't been compared with its region modes yet.

### Not done

* Gaps 4 to 10. Section 5 has the sessions to start for them.
* uPortal-start: no branch, because attaching the repository was refused here.
* SpotBugs: not run, since no main code changed.

## Appendix A: caches that send changes to other nodes today

From `ehcache.xml` on the integration tip (`f3c9d7873`). Every cache below replicates
asynchronously through JGroups. The 72 caches not listed are local. `cluster-cache-modes.txt`
has the same list, and `ClusterCacheInvalidationTest` checks both the configuration and the
behavior against it. This is the specification the provider switch has to meet, or change on
purpose.

| Cache | Mode in the list | Channel name | Removal and clear | Replaced value | New key |
| --- | --- | --- | --- | --- | --- |
| `AggrEvents.org.apereo.portal.events.aggr.UniqueStrings` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.UniqueStrings.uniqueStringSegments` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.UniqueStringsSegment` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.UniqueStringsSegment.uniqueStrings` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AcademicTermDetailImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AcademicTermDetailImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedGroupConfigImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedGroupConfigImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedGroupConfigImpl.excludedGroups` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedGroupConfigImpl.includedGroups` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedIntervalConfigImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedIntervalConfigImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedIntervalConfigImpl.excludedIntervals` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.AggregatedIntervalConfigImpl.includedIntervals` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.DateDimensionImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.DateDimensionImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.DateDimensionImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.EventAggregatorStatusImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.TimeDimensionImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.TimeDimensionImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.TimeDimensionImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.groups.AggregatedGroupMappingImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.groups.AggregatedGroupMappingImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.groups.AggregatedGroupMappingImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.portlets.AggregatedPortletMappingImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.portlets.AggregatedPortletMappingImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.portlets.AggregatedPortletMappingImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.tabs.AggregatedTabMappingImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.tabs.AggregatedTabMappingImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.apereo.portal.events.aggr.tabs.AggregatedTabMappingImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `AggrEvents.org.hibernate.cache.spi.UpdateTimestampsCache` | `remove copy-new` | REMOVALS, and new keys copied | removed on the others | not sent | copied |
| `org.apereo.portal.EntityTypes.ALL` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.EntityTypes.CLASS_BY_ID` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.EntityTypes.ID_BY_CLASS` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.concurrency.locking.ClusterMutex-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.groups.EntityGroupImpl.children` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.groups.GroupMemberImpl.parentGroups` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.groups.IEntity` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.groups.IEntityGroup` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.i18n.dao.jpa.MessageImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.i18n.dao.jpa.MessageImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.LayoutAttributeDescriptorImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.LayoutAttributeDescriptorImpl.targetElementNames` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.LayoutNodeAttributesImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.LayoutNodeAttributesImpl.attributes` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.OutputPropertyDescriptorImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl.layoutAttributes` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl.outputProperties` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl.stylesheetParameters` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetParameterDescriptorImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetUserPreferencesImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetUserPreferencesImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetUserPreferencesImpl.layoutAttributes` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetUserPreferencesImpl.outputProperties` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dao.jpa.StylesheetUserPreferencesImpl.parameters` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.Evaluator` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.FragmentActivator.userViews` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.FragmentDefinition.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.FragmentDefinition.evaluators` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.LAYOUT_CACHE` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.AllUsersEvaluatorFactory` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.AttributeEvaluator` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.EvaluatorGroup.evaluators` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.GroupMembershipEvaluator` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.GuestUserEvaluatorFactory` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.Paren.evaluators` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.layout.dlm.providers.ProfileEvaluator` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.permission.dao.jpa.PermissionActivityImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.permission.dao.jpa.PermissionOwnerImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.permission.dao.jpa.PermissionOwnerImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.permission.dao.jpa.PermissionOwnerImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.permission.dao.jpa.PermissionOwnerImpl.activities` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonAttributeImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonAttributeImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonAttributeImpl.values` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.persondir.dao.jpa.LocalAccountPersonImpl.attributes` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.MarketplaceRatingImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.MarketplaceRatingImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortalCookieImpl.portletCookies` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletCookieImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.localizations` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.parameters` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletDefinitionParameterImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletEntityImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletEntityImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletEntityImpl.windowStates` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl.values` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletPreferencesImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletPreferencesImpl.portletPreferences` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletTypeImpl` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletTypeImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.portlet.dao.jpa.PortletTypeImpl.Query` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.security.IPermissionSet` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.security.provider.AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT` | `remove` | REMOVALS | removed on the others | not sent | not sent |
| `org.apereo.portal.security.provider.AuthorizationImpl.PRINCIPAL_HAS_PERMISSION` | `remove` | REMOVALS | removed on the others | not sent | not sent |
| `org.apereo.portal.tenants.JpaTenant` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.tenants.JpaTenant.attributes` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |
| `org.apereo.portal.version.dao.jpa.VersionImpl-NaturalId` | `remove replace` | INVALIDATE | removed on the others | removed on the others | not sent |

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I465 | Tests | Test plan audit (`notes/plan-audit.md`). Of the 43 product findings in MOD-I361 to MOD-I449, a person found 19 by reading code, and 11 showed up as a spec that passed on its retry. No test checks that 109 of the 112 replicated caches invalidate on other nodes, or the effective Hibernate mapping, or the session id at sign-in. Open, with the ranked gaps in the note. |
| MOD-I466 | Tests | The tests of the portlet output cache, `AuthorizationTester`, `ImportTest` and eight tests of the cluster lock are `@Ignore`d ("Breaks on move to Gradle"). Open: rank 5 and 10 in `notes/plan-audit.md`. |
| MOD-I467 | Tests | `PortletPreferencesRESTControllerTest` has four empty tests for the definition preference authorization. Open. |
| MOD-I468 | CI | uPortal has never had a scheduled run on the fork, and uPortal-start's nightly sets last ran on 2026-10-11 (MOD-I443). Open, for the coordinator. |
| MOD-I469 | Caching | The AggrEvents update timestamps cache copies new keys to the other nodes but not replaced values (`replicatePuts=true`, `replicateUpdates=false`), and its comment says "not replicated". After the first change to a table, other nodes don't learn of later changes while the AggrEvents query cache is on. Found by `ClusterCacheInvalidationTest`, not seen in a portal. Open, for the provider switch with MOD-I426. |
| MOD-I470 | Tests | `ClusterCacheInvalidationTest` pins the cluster mode of each of the 184 caches and checks G1, G3 and G4 on two nodes through Spring's `Cache` API. `EffectiveMappingGoldenTest` records Hibernate's mapping of PortalDb (cache regions, access types, id generators). `PortalSignInSessionTest` checks the session a sign-in leaves the person in. Each fails on seeded faults (`notes/plan-audit.md`, Part 2). |
