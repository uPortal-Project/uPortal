# Handoff: second-level cache region names and missing regions (P4-3 step S2)

## Report: review and replay onto `feat/l2-regions` (2026-12-05)

The work below was done on the old branch `ccr-43ba0785-hzlrj5-l2-regions` (uPortal `e1757b5ce2`,
eight commits on `7b24794905`) and never reviewed. This section is the independent review, and the
replay of the eight commits onto the integration tip `f3c9d7873` as `feat/l2-regions`. The
commits applied without a conflict. The tip had moved by five commits (the semantic branch names,
the staging check and docs), and none of them touch the files of this topic. `git diff e1757b5ce2
<new head>` shows only those five commits. The review adds one fix, for the aggregation unit's
timestamps region (finding 1), in its own commit after this note.

### Findings, most severe first

1. **Fixed: other nodes didn't learn of later changes to an aggregation table.** The test audit
   (`test/plan-audit`) raised it through the coordinator, and this topic renames the entry.
   `AggrEvents.default-update-timestamps-region` replicated with `replicatePuts=true,
   replicateUpdates=false`, and its comment said "not replicated". Hibernate puts a table's change
   time into this region twice for each write (before and after it). Only the first put of a key
   is a put for Ehcache, and every later one is an update, so another node received the first
   change time of each table and none after it. That node then served its cached aggregation
   query results as current. The query regions for quarters, terms and the group and interval
   settings have no expiry at all (`timeToLiveSeconds` and `timeToIdleSeconds` 0), and those of the
   date and time dimensions and the group, tab and portlet mappings expire after ten idle minutes.
   An import of the aggregation settings (`EventAggregationConfigurationImporterExporter`) on one
   node didn't change what the others read until they restarted. The dimension populator and
   the aggregator write the other tables under a cluster lock, and a node that takes the lock over
   can start from its own old cached lists.

   Replication by removal doesn't fix it, because Hibernate takes a table without a change time as
   unchanged. The fix replicates every put and update by copy, which is the setting Ehcache's
   Hibernate documentation gives for this region. Raw events are written through `RawEventsDb`,
   which has no second-level cache. The extra messages come mainly from the node that holds the
   aggregation lock: a few per aggregation pass, sent asynchronously. `ehcache-no-jgroups.xml`
   has no replicators and keeps its entry as it was. UPGRADING-6.0 tells a site with its own `ehcache.xml` to
   make the same change.

   `AggregationTimestampsReplicationTest` starts two nodes of `AggrEventsDb` on one in-memory
   database, each with its own cache manager from `ehcache.xml`. In place of JGroups, a listener
   applies to node B what the region's replicator settings send. Node A adds a quarter, node B
   caches the list, node A adds a second quarter, and node B must then see two.

   | Setting of the region | Result |
   | --- | --- |
   | `replicateUpdates=false` (before) | fails: "Node B after node A added a second quarter … expected:<2> but was:<1>" |
   | `replicateUpdates=true, replicateUpdatesViaCopy=false` (seeded, by removal) | fails the same way |
   | `replicateUpdates=true, replicateUpdatesViaCopy=true` (the fix) | passes |

   The test sets the region factory's lock timeout to 1 ms. With the portal's 60 seconds, node B
   holds the first change time plus 60 seconds, so for that minute it doesn't use its cached
   results. The staleness starts after that minute, and the short timeout lets the test check it in milliseconds.

   The same mechanism applies to `PortalDb` in another form, and this topic leaves it alone (see
   "`PortalDb` query results across nodes" below).
2. **The guest welcome page goes over its query budget once the portal has aggregated. It is on
   the tip too.** Measured with `tests/query-budget/run.sh` in uPortal-start `56c8c36`, against
   uPortal at the tip `f3c9d7873` (`install`, `portalInit`, portal on JDK 11, HSQLDB):

   | Database | guest-welcome first | guest-welcome warm | Budget |
   | --- | --- | --- | --- |
   | New, nothing aggregated (what CI measures) | 7 | 4 | 6 and 4, passes with the tolerance |
   | After the portal ran an aggregation pass | 12 | 10 | 6 and 4, fails (at most 8 and 6) |

   All ten statements of the warm request run in the Portal Activity portlet's render thread: six
   on `UP_LOGIN_EVENT_AGGR`, three on `UP_CONCURRENT_USER_AGGR` and one on `UP_SEARCH_REQ_AGGR`.
   They come from `JpaBaseAggregationDao`, which reads aggregations with `createQuery` and never
   caches them. The other 13 requests stayed within their budgets in both runs. This topic doesn't
   cause it and doesn't fix it: caching those reads changes the events module and how fresh the
   portlet's numbers are, which isn't a cache region question. See the last proposed row.
3. **`HibernateCacheRegionsTest` checks that each region has an entry, and not how the entry
   replicates.** A new entry copied without its `JGroupsCacheReplicatorFactory` would pass. I
   compared every entry of the two files with a script: both files list the same 182 names with
   the same attributes, `ehcache-no-jgroups.xml` has no replicator, and each of the twelve new
   entries replicates as its neighbours do (the eight `PortalDb` ones by invalidation, the four
   aggregation ones not at all, like the other aggregation entities). I left the test as it is. A check of the
   replication settings would need a list of the regions that are meant to be local to a node (the PAGS
   entities, `JpaTenant.Query` and the timestamps regions replicate nothing today, on purpose), and that
   belongs to the cache inventory of step S4.
4. **The scan for query regions reads only `.from(X.class)`.** The note says so under "The tests".
   I checked it against the code: the files that call `createCachedQuery` have 25 `.from(` calls,
   all with a class literal (two span lines, which the pattern handles), and they give the 23 roots
   the test finds. No cached query builds its root another way today.

### For the owner: replication of the aggregation timestamps

The fix is the last commit of the branch, so it can be held back on its own.

* **Today:** on a cluster, aggregation settings imported on one node (quarters, academic terms, the
  groups and intervals to aggregate) aren't seen by the other nodes until they restart. Those
  nodes keep their cached lists, which the statistics reports and the aggregator use when it runs
  there. Those nodes use new date dimensions and group, tab and portlet mappings only after ten
  minutes without a read.
* **Change:** every change time of an aggregation table is copied to the other nodes, so they drop
  their cached query results for that table at once.
* **Cost:** two replicated timestamps for each table that a transaction of the aggregation unit
  writes, sent asynchronously by the node that writes. A local portal on the tip under
  steady sign-ins (216 sessions in 5.5 minutes, p6spy with commits and batches logged) ran 7 such
  transactions: an aggregation pass with new events wrote 9 or 10 tables (about 20 timestamps), a
  pass or purge without new events wrote 1 (2 timestamps). That is 48 timestamps in 5.5 minutes,
  about 9 a minute, and JGroups sends asynchronous replication in batches. A portal with one node
  is unchanged.

### `PortalDb` query results across nodes (not changed here)

`default-update-timestamps-region` of `PortalDb` replicates nothing, by its comment on purpose. A
cached query keeps the ids it found, and Hibernate loads each entity through the entity regions,
which JGroups invalidates on every node. So a change to an existing row is seen everywhere. What
another node doesn't see is a row that was added or deleted, until its query region drops the
result:

| Query region | What a user may see on another node | Expiry |
| --- | --- | --- |
| `PortletDefinitionImpl.Query` (all definitions, by fname) | a newly published or imported portlet missing from the portlet registry, the marketplace and the admin list. A lookup of its fname that ran before the import still finds nothing | 6 h |
| `PortletTypeImpl.Query` | a new portlet type missing | 6 h |
| `FragmentDefinition.Query` (all, by name, by owner) | a new fragment not given to its audience | 6 h |
| `PermissionOwnerImpl.Query`, `MarketplaceRatingImpl.Query` | a new permission owner or rating missing | 6 h |
| `LocalAccountPersonImpl.Query`, `PortletEntityImpl.Query` | a new local account missing from search; a user's new portlet entity missing, if the user moves to another node | 30 min |
| `StylesheetUserPreferencesImpl.Query` | a user's new layout or theme preferences missing, if the user moves to another node | 1 h without a read |
| `MessageImpl.Query`, `StylesheetDescriptorImpl.Query` | a new message or stylesheet descriptor missing | 60 s and 5 min without a read |

A deleted row is the other case. The cached ids still hold it, and the load doesn't find the row. The
expiries without a read never end for a result that is read more often than that. Worked out from
the configuration and the code, and not seen in a portal. Sessions that stay on one node hide most
of the per-user rows. The fix would be the one made here for the aggregation unit, with more
messages, since every node writes `PortalDb`. That is a decision for step S4.

Checked and confirmed, with no finding:

* **The twelve missing regions.** On the tip, three portal starts logged HHH90001006 for exactly
  the twelve regions this branch adds, and no other region (portal log of the measurement above).
  HHH90001007 (old default names) appeared 12 times and HHH90001003 3 times, as the note says.
* **The renamed default regions** keep every attribute and listener. Only the `name` lines change.
  `excludedCacheNames` in `cacheContext.xml` has the two new timestamps names, and no file in
  uPortal or uPortal-start outside the modernization notes still uses the old ones.
* **The removed entries are unused.** No `@Cache` on `MarketplaceRatingImpl`.
  `PortletLocalizationData` is an `@Embeddable` in an element collection, which has no region of
  its own. The three PAGS entities have no `@NaturalId`. The removed `.Query` regions
  (`PortalCookieImpl` and five aggregation entities) aren't the root of any `createCachedQuery`
  call, and `JpaBaseAggregationDao` uses `createQuery`. No code sets `org.hibernate.cacheRegion`
  outside `BaseJpaDao`. `everyRegionHasAnEntry` boots both units with `fail`, so an entity,
  collection or natural-id region that still needed a removed entry would fail it.
* **`missing_cache_strategy`.** `fail` is only in `build.gradle`'s test JVMs and in the test.
  `hibernate.properties` keeps `create-warn`, and no persistence context sets it for the portal.
* **`@Immutable` on `PortletLifecycleEntryImpl`.** Its constructor sets its fields, and it has no setter.
  `PortletDefinitionImpl` adds entries and removes the scheduled ones that a new state cancels.
  `clearLifecycle` empties the list. The import (`ExternalPortletDefinitionUnmarshaller`) clears the
  lifecycle and adds new entries. The foreign key is written by the collection, which
  `@Immutable` on the entity doesn't block, and `PortletLifecycleCacheTest` saves and reloads it.
* **UPGRADING-6.0** gives a site with its own `ehcache.xml` the renames, the twelve entries to
  copy, the entries it may delete, and how to check its file.

Seeded faults, re-run here on `feat/l2-regions` with JDK 21 and reverted (never committed):

| Fault | Result |
| --- | --- |
| `PortletLifecycleEntryImpl` removed from `ehcache.xml` | `everyRegionHasAnEntry` fails: "PortalDb doesn't start with the caches of ehcache.xml. … not supported `[org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl]`" |
| `AggrEvents.…QuarterDetailImpl.Query` removed from `ehcache.xml` | `aCachedAggregationQueryUsesItsOwnRegion` fails with "… not supported `[AggrEvents.org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query]`", and `everyRegionHasAnEntry` lists the same region |
| `PortletList.Query` removed from `ehcache-no-jgroups.xml` only (not in the old table) | `everyRegionHasAnEntry` fails: "Cached queries read these regions, and ehcache-no-jgroups.xml has no <cache> entry for them … `[org.apereo.portal.dao.portletlist.jpa.PortletList.Query]`" |

### Answers to the review (session `01R6xxMo78`)

* **Green CI.** CI on `cea16ecf0f` and on `1996557a8b` failed only on the four Havana tests of
  `uPortal-events`, before the Java 21 job could run. At the coordinator's request the branch has
  merged `staging/landing-16` (`f036766ffd`). It has the zone fix of landing 14, the upstream sync
  of landing 15 and the plan audit of landing 16.
* **`cluster-cache-modes.txt` and the mapping golden** came with `test/plan-audit` (landing 16),
  which still used the old region names. After the merge the branch has two commits for them. The
  first renames the four default regions with their modes, drops the 14 removed entries, adds the 12 new ones (the 8 `PortalDb` regions `remove replace`, the 4 aggregation
  regions `local`) and records the two mapping lines that changed: the natural-id region of
  `ProfileSelection` and `PortletLifecycleEntryImpl` as immutable. The second belongs with the
  timestamps fix: the aggregation timestamps region becomes `remove copy-replaced copy-new`,
  `aReplacedEntryStaysOnTheOtherNodesWithoutReplace` skips that mode, and a new check
  `aReplacedEntryIsCopiedWithCopyReplaced` fails when the region goes back to
  `replicateUpdates=false` (seeded locally).
* **The UPGRADING line** of the fix is wrapped at 100 characters.
* **Message count** of the fix: see "For the owner".

The timestamps group is the fix, the docs commit after it and the second test commit. The
coordinator can hold the three back together.



### Local results on `feat/l2-regions`

* After the merge of `staging/landing-16` and the two list commits, on JDK 21: `spotlessCheck`
  and the tests of uPortal-webapp (513 ran, 76 skipped, none failed), uPortal-events (27) and
  uPortal-io-types (12) passed, with `ClusterCacheInvalidationTest` (9 tests) and
  `EffectiveMappingGoldenTest`. The results below are from before the merge.
* JDK 21: `spotlessCheck` and `test` of every module (without `vpTest`). 1885 tests ran, 77 were
  skipped, 5 failed: the four Havana tests of `uPortal-events` and `TermDateZoneTest` in
  `uPortal-io-types` (Havana too). The same five fail on the tip `f3c9d7873` here.
  `HibernateCacheRegionsTest`, `PortletLifecycleCacheTest`, `PortletPreferencesCacheTest` and
  `CacheConfigurationCoverageTest` passed.
* JDK 25: `test` of every module. The same counts and the same five failures.
* `spotbugsMain` on uPortal-content-portlet, uPortal-groups-pags and uPortal-layout-core passed.
* The commit message check, Vale on the commits and on the two docs, and the freeze store check
  passed. `check-placeholders.sh` reported the rows below as placeholders until the coordinator could
  number.

### Heads and runs

* Head for landing: uPortal `e3fae358c3`, merged with `staging/landing-16` (`f036766ffd`). Push
  runs on it all passed: CI 47549123851 (Java 21 and 25, commit messages, Vale), DB integration
  47549123817, DB copy tool 47549123923 and Workflow lint 47549123847. The re-review on it had no
  findings. uPortal-start Integration 47542004294 on `feat/l2-regions` was still queued when this
  was written, and it builds the uPortal branch's head when it starts.
* Earlier heads below.

* uPortal `feat/l2-regions`: `cea16ecf0f` (the eight commits), then this note, then the fix of
  finding 1 (`1996557a8b`) and a docs commit after it with the message count and a wrapped
  UPGRADING line. The last two commits go together, and can be held back together.
* uPortal-start: this session can't push there (`add_repo` with push access was refused). The
  coordinator pushes uPortal-start's tip under `feat/l2-regions` so its runs build this branch.
* uPortal push runs on `cea16ecf0f`: CI 47535120304, DB integration 47535120381 (passed), DB copy
  tool 47535120359 (passed). CI's Java 25 job stopped while Gradle configured the build, on a 429
  from Maven Central, before any test ran, and its Java 21 job was cancelled with it. Both were
  started again once. In the second attempt the Java 25 job failed on the four known Havana tests
  of `uPortal-events` only, and the Java 21 job was cancelled with it.
* Manual DB integration run 47537287696 on `cea16ecf0f` passed on SQL Server 2025, PostgreSQL 18,
  MySQL 9.7, MariaDB 12.3 and Oracle 23, with the three canaries.
* Paired uPortal-start Integration 47535135613 on `cea16ecf0f` (coordinator's report): the cluster job with
  two nodes, Query budgets and Playwright on HSQLDB passed.

## The original handoff

Branch `ccr-43ba0785-hzlrj5-l2-regions` in uPortal, based on the integration branch at
`7b24794905`. uPortal-start had a branch of the same name at its tip `39ca485901`, without a
change, so that its runs built that uPortal branch.

The step is S2 of `notes/p4-3-plan.md`, with the owner's answer to Q3 (MOD-D56): configure every
region in use, delete the dead entries and annotations, `fail` in tests and `create-warn` in
production.

## Status

| Commit | Subject | State |
| --- | --- | --- |
| 1 | `fix(cache): rename the default query regions to the hibernate 5.6 names` | done |
| 2 | `fix(cache): give every hibernate region its own ehcache entry` | done |
| 3 | `refactor(cache): drop region entries and annotations that nothing uses` | done |
| 4 | `test(cache): fail a test on a region without an ehcache entry` | done |
| 5 | `fix(portlet): mark the portlet lifecycle entries immutable` | done |
| 6 | `docs(upgrading): say what a site's own ehcache.xml needs for 6.0` | done |
| 7 | `test(cache): run a cached aggregation query against its region` | done |

## The regions that the units build

A scratch test booted `PortalDb` and `AggrEventsDb` on the caches of `ehcache.xml` with
`missing_cache_strategy=create` and listed `sessionFactory.getCache().getCacheRegionNames()`.
`PortalDb` and `AggrEventsDb` build 98 entity, collection and natural-id regions between them,
and one default region for query results each. The DAOs that call `createCachedQuery` read 23
named query regions.

The list differs from Appendix A of the plan in three places:

* `@NaturalIdCache` is on each PAGS definition entity, and none of them has a `@NaturalId`.
  Hibernate doesn't build a natural-id region for them, and they don't need an entry. The
  annotations are removed.
* `PortletList.items` is a cached collection (`PortletList.java:72`) and had no entry. The plan
  didn't list it.
* `PortletList`, `PortletListItem` and `PortletLayoutAggregationImpl` do have `@Cache`, written
  with the package name. They aren't `@Cacheable`-only.

So 12 regions lacked an entry, where the plan counted 14. S1's portal log had 11 HHH90001006
lines: the 11 regions built at startup. The twelfth, `PortletList.Query`, is built by its first
query.

## What changed for each region

`ehcache.xml` and `ehcache-no-jgroups.xml` get the same change, and the second file has no
replicators. Both files had 184 caches and now have 182. "inval" means that removals and updates
are replicated as removals (`replicatePuts=false, replicateUpdates=true,
replicateUpdatesViaCopy=false, replicateRemovals=true`), as on the regions beside them. `…` stands
for `org.apereo.portal.` and `A.…` for `AggrEvents.org.apereo.portal.events.aggr.`.

| Region | Before | After |
| --- | --- | --- |
| `org.hibernate.cache.internal.StandardQueryCache` | 1000, TTL 300, not replicated | renamed `default-query-results-region`, same settings |
| `org.hibernate.cache.spi.UpdateTimestampsCache` | 1000, no expiry, not replicated | renamed `default-update-timestamps-region`, same settings |
| `AggrEvents.org.hibernate.cache.internal.StandardQueryCache` | 100, TTI 300, not replicated | renamed `AggrEvents.default-query-results-region`, same settings |
| `AggrEvents.org.hibernate.cache.spi.UpdateTimestampsCache` | 100, no expiry, replicated by copy | renamed `AggrEvents.default-update-timestamps-region`, same settings |
| `…portlet.dao.jpa.PortletLifecycleEntryImpl` | no entry. From the defaultCache: 1000, TTL 600 and no replication | own entry: 1000, TTL 600, inval |
| `…portlet.dao.jpa.PortletDefinitionImpl.lifecycleEntries` | no entry | own entry: 1000, TTL 600, inval |
| `…layout.profile.dao.jpa.ProfileSelection` | no entry | own entry: 1000, TTL 600, inval |
| `…layout.profile.dao.jpa.ProfileSelection##NaturalId` | no entry | named `ProfileSelection-NaturalId` in the annotation, own entry: 1000, TTL 600, inval |
| `…dao.portletlist.jpa.PortletList` | no entry | own entry: 1000, TTL 600, inval |
| `…dao.portletlist.jpa.PortletList.items` | no entry | own entry: 1000, TTL 600, inval |
| `…dao.portletlist.jpa.PortletListItem` | no entry | own entry: 1000, TTL 600, inval |
| `…dao.portletlist.jpa.PortletList.Query` | no entry | own entry: 1000, TTL 600, inval |
| `A.…action.SearchRequestAggregationImpl` and its `-NaturalId` | no entry | own entries: 1000, TTL 600, not replicated |
| `A.…portletlayout.PortletLayoutAggregationImpl` and its `-NaturalId` | no entry | own entries: 1000, TTL 600, not replicated |
| `…layout.dlm.providers.AllUsersEvaluatorFactory`, `AttributeEvaluator`, `GroupMembershipEvaluator`, `GuestUserEvaluatorFactory`, `ProfileEvaluator` | entries that no region used: the subclasses use the region of `Evaluator` | removed |
| `…layout.dlm.FragmentDefinition.evaluators`, `…layout.dlm.providers.Paren.evaluators` | entries that no region used: the role is `EvaluatorGroup.evaluators` | removed |
| `…portlet.dao.jpa.MarketplaceRatingImpl` | entry for an entity without `@Cache` | removed. `MarketplaceRatingImpl.Query` stays |
| `…portlet.dao.jpa.PortalCookieImpl.Query` | entry that no cached query reads | removed |
| `A.…login.LoginAggregationImpl.Query`, `concuser.ConcurrentUserAggregationImpl.Query`, `tabrender.TabRenderAggregationImpl.Query`, `portletexec.PortletExecutionAggregationImpl.Query`, `session.EventSessionImpl.Query` | entries that no cached query reads | removed |
| the other 86 regions and 22 query regions | own entry | unchanged |

The new entries keep the size and expiry the regions had from the defaultCache, so a portal with one node
behaves as before. Whether 1000 entries and ten minutes suit them is a sizing question that this
step leaves alone (see "For the owner"). The new aggregation regions aren't replicated, as the
aggregation regions beside them aren't.

Annotations removed: `@NaturalIdCache` on `PersonAttributesGroupDefinitionImpl`,
`PersonAttributesGroupTestDefinitionImpl` and `PersonAttributesGroupTestGroupDefinitionImpl`, and
`@Cacheable` with `@Cache` on the embeddable `PortletLocalizationData`. The eight `Evaluator`
subclasses lost theirs in `-h56-query-budget` (MOD-I437).

This step leaves the application caches without a reader alone (plan, 1.3). They aren't
Hibernate regions, and step S4 lists every cache.

`cacheContext.xml` gives `mergeViewCacheClearer` the two new timestamps names in
`excludedCacheNames`. `MergeViewCacheClearerTest` uses cache names of its own and needed no
change. No other file in uPortal or uPortal-start lists the old names, apart from two research
notes that describe Hibernate 4.3.

## The tests

`HibernateCacheRegionsTest` (uPortal-webapp) has four tests. None opens a JGroups channel: the
cache manager is built from the parsed file without its peer provider, and each cache keeps its
settings and listeners.

* `everyRegionHasAnEntry` boots `PortalDb` and `AggrEventsDb` with plain JPA on a private
  in-memory HSQLDB, on the caches of `ehcache.xml` and then of `ehcache-no-jgroups.xml`, with
  `hibernate.cache.ehcache.missing_cache_strategy=fail`. Hibernate builds a named query region
  at its first query. For that reason the test also gets `<entity>.Query` from the session factory's
  cache for every entity that a DAO with cached queries selects from. It finds those DAOs in the main sources (`createCachedQuery(` and
  `.from(X.class)`), which is 23 regions today.
* `theDefaultRegionsUseTheCurrentNames` fails when a file lacks a new default name or still has
  an old one. With `fail`, Hibernate still accepts the old names (HHH90001007).
* `aMergeKeepsTheTimestampsRegions` reads `cacheContext.xml` and fails when a timestamps region
  isn't in `excludedCacheNames`.
* `aCachedAggregationQueryUsesItsOwnRegion` is the check of MOD-I125 below.

Every test JVM gets `hibernate.cache.ehcache.missing_cache_strategy=fail` as a system property
(`build.gradle`). Hibernate's `Environment` puts system properties over `hibernate.properties`,
so the portal keeps `create-warn`. A persistence unit's own properties win over both.
`jpaPortalCacheRaceTestContext.xml` and `jpaPortalSecondLevelCacheTestContext.xml` use an Ehcache
file with only a defaultCache and set `create` for themselves.

### Before the fix and with seeded faults

On the integration tip, the first three tests failed with these messages:

```text
ehcache.xml lacks default regions expected:<[]> but was:<[AggrEvents.default-query-results-region,
  AggrEvents.default-update-timestamps-region, default-query-results-region,
  default-update-timestamps-region]>
AggrEventsDb doesn't start with the caches of ehcache.xml. Give the region its own <cache> entry
  in both Ehcache files: On-the-fly creation of Ehcache Cache objects is not supported
  [AggrEvents.org.apereo.portal.events.aggr.portletlayout.PortletLayoutAggregationImpl]
cacheContext.xml must list AggrEvents.default-update-timestamps-region in excludedCacheNames
```

Faults seeded on the finished branch and reverted, never committed:

| Fault | Result |
| --- | --- |
| `PortletLifecycleEntryImpl` removed from `ehcache.xml` | `everyRegionHasAnEntry` fails: "PortalDb doesn't start with the caches of ehcache.xml. … On-the-fly creation of Ehcache Cache objects is not supported `[org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl]`" |
| `ProfileSelection` removed from `ehcache-no-jgroups.xml` | Both tests of `PortletPreferencesCacheTest` fail with "… not supported `[org.apereo.portal.layout.profile.dao.jpa.ProfileSelection]`". That context doesn't set a strategy of its own, which shows that the test JVM had the system property |
| `PortletList.Query` removed from `ehcache.xml` | `everyRegionHasAnEntry` fails: "Cached queries read these regions, and ehcache.xml has no <cache> entry for them expected:<[]> but was:<`[org.apereo.portal.dao.portletlist.jpa.PortletList.Query]`>" |
| `default-query-results-region` renamed back in `ehcache.xml` | `theDefaultRegionsUseTheCurrentNames` fails: "ehcache.xml lacks default regions … `[default-query-results-region]`" |
| The old aggregation timestamps name in `cacheContext.xml` | `aMergeKeepsTheTimestampsRegions` fails with the missing name and the list it found |
| `AggrEvents.…QuarterDetailImpl.Query` removed from `ehcache.xml` | `aCachedAggregationQueryUsesItsOwnRegion` fails: "… not supported `[AggrEvents.org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query]`" |

The scan for query regions has a limit. It reads `.from(X.class)` in the DAO's source. It doesn't
find a cached query whose root is written another way, and that query's missing region would only
warn in the portal.

## HHH90001003

`PortletLifecycleEntryImpl` is cached read-only and wasn't marked immutable, which Hibernate 5.6
reports once at startup. The class has no setter, and `PortletDefinitionImpl.updateLifecycleState`
only adds and removes entries. It is now marked `@Immutable`. `PortletLifecycleCacheTest` saves a
lifecycle with the second-level cache on, changes the state so that a scheduled entry is removed,
and reads both results twice. The DDL and persistence goldens didn't change.

## MOD-I125: the prefix twice

`aCachedAggregationQueryUsesItsOwnRegion` runs a query in `AggrEventsDb` with the two hints of
`BaseJpaDao.createCachedQuery`, on the caches of `ehcache.xml` with `fail`. The result is stored
in `AggrEvents.org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query` (one entry after
two runs), and the cache manager has no cache whose name starts with `AggrEvents.AggrEvents.`.
With `fail`, Hibernate would also have refused to build a region with the prefix twice, since no
such entry exists. The portal log check is under "Portal log".

## Portal log

A local portal from this branch (uPortal `bc1acd07c4`, uPortal-start `39ca485901`, HSQLDB, ports
8480, 8405 and 8487), started once on JDK 21.0.12 and once on JDK 11. Each time: `portalInit` or
`dataInit`, `tomcatStart`, a sign-in as `admin` and as `student`, `GET /api/portlet-list/` (the
first query of `PortletList.Query`), and a wait until `UP_EVENT_AGGR_STATUS` showed a finished
aggregation pass (14:11:27 on JDK 21, 14:25:46 on JDK 11). No browser was used.

| Message | S1's log | JDK 21 | JDK 11 |
| --- | --- | --- | --- |
| HHH90001007 (old default region names) | 4 | 0 | 0 |
| HHH90001006 (region built from the defaultCache) | 11 | 0 | 0 |
| HHH90001003 (read-only cache, mutable entity) | 1 | 0 | 0 |
| HHH020100 (the Ehcache provider is deprecated) | 2 | 2 | 2 |
| a cache or log line with `AggrEvents.AggrEvents.` | 0 | 0 | 0 |

The counts are for `portal.log` and `catalina.out`. `dataInit` logged HHH020100 twice and none
of the other three, on both JDKs. After the aggregation pass, the Cache Manager portlet listed 49
caches whose name starts with `AggrEvents.`, the same 49 names as `ehcache.xml`, and the eight
new `PortalDb` regions under their own names.

MOD-I125's doubled prefix is settled: the aggregation ran its cached queries in a portal on both
JDKs and built no extra region, and the test above shows where a cached query's result goes.

## uPortal-start

No file in uPortal-start overrides `ehcache.xml` or lists a region name. `etc/portal/uPortal.properties`
only offers `org.apereo.portal.ehcache.filename`, and the cluster test's `replication-off` profile
sets it to `ehcache-no-jgroups.xml`. The branch of the same name is pushed without a change.

## Evidence

Local, with Maven Central replaced by the approved mirror through an init script outside the
repositories (Maven Central answered 429):

* JDK 21: `spotlessCheck` and `test` of every module. 1884 tests ran, none failed, 77 were skipped
  (76 vendor tests in uPortal-webapp, as on the tip). `:uPortal-webcomponents:vpTest` failed
  because Chromium 1248 isn't installed here (MOD-I373). After commit 7, the four tests of
  `HibernateCacheRegionsTest` passed.
* JDK 25: `test` of every module without `vpTest`. 1885 ran, none failed, 77 skipped.
* SpotBugs (`spotbugsMain`) on uPortal-content-portlet, uPortal-groups-pags and
  uPortal-layout-core passed. The check of commit messages, Vale on the commits and on
  UPGRADING-6.0, remark and the freeze store check passed (335, 0 and 14 recorded uses, unchanged).
* The seeded faults in the table above, each with uPortal-webapp's tests on JDK 21.
* `tests/query-budget/run.sh` with the portal on JDK 11, after a new `dataInit`: all 14 requests
  within their budgets (student-login 100 and 12, admin-login 60 and 12, guest-welcome 7 and 4).
* The portal log checks under "Portal log".

One result needs a word. A first budget run on a database in which an aggregation pass had
already run put guest-welcome at 12 and 10 statements, over its budget of 6 and 4. The ten
statements of a warm request all come from the Portal Activity portlet on the guest page, which
reads the login, concurrent user and search aggregations through `JpaBaseAggregationDao`'s
queries. Those use `createQuery` and were never cached, on this branch or before. On a new
database the dimensions don't exist yet and the portlet doesn't run a query, which is the state CI
measures. See the proposed row.

`run.sh` leaves its p6spy settings in the deployed `portal/uPortal.properties`. A `dataInit`
after it fails with `ClassNotFoundException: com.p6spy.engine.spy.P6SpyDriver` until those lines
are removed or the portal is deployed again, as the script's header says.

The CI runs are in the report to the coordinator.

## For the owner

* **Sizes of the twelve new entries.** They keep the defaultCache's 1000 entries and ten minutes.
  `PortletLifecycleEntryImpl` and `lifecycleEntries` belong to `PortletDefinitionImpl`, which is
  cached for six hours. A definition that is read from the cache then still loads its lifecycle
  entries from the database once they are older than ten minutes. Giving them the definition's
  lifetime would save those statements. It is a change in behaviour, so it isn't made here.
* **`create-warn` in production** stays, as decided. With it, a new cached query whose region has
  no entry warns once, at the first query, and runs unreplicated.

* **The guest page after an aggregation pass.** See the last proposed row. The budget job
  doesn't see it, because it measures a portal that hasn't aggregated yet.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I512 | Caching | Step S2 of the P4-3 plan. The default query regions of both units had their Hibernate 4 names (HHH90001007), and `mergeViewCacheClearer` excluded the timestamps regions by those names. Of the regions in use, 12 had no `ehcache.xml` entry (HHH90001006) and didn't replicate: the portlet lifecycle entries and their collection, `ProfileSelection` and its natural id, `PortletList` with its items, item entity and query region, and two aggregation entities with their natural ids. The plan counted 14: the three PAGS natural-id regions aren't built, and `PortletList.items` was missed | **Fixed** in `-l2-regions`: renamed, twelve entries added with the defaultCache's size and expiry and the replication of their neighbours, `HibernateCacheRegionsTest`, and `missing_cache_strategy=fail` in every test JVM. Production keeps `create-warn` |
| MOD-I513 | Caching | A named query region is built at the first query that uses it. A missing entry doesn't show at startup, and with `fail` it fails the query | `HibernateCacheRegionsTest` asks for the query region of every entity that a DAO with cached queries selects from. UPGRADING-6.0 tells sites to sign in before they read the log |
| MOD-I424 (update) | Caching | 14 dead Hibernate entries are removed from both Ehcache files, with `@NaturalIdCache` on the three PAGS entities (they have no `@NaturalId`) and the cache annotations on the embeddable `PortletLocalizationData`. The unused application caches stay for step S4 | Done for the Hibernate regions |
| MOD-I125 (update) | Runtime | HHH90001006 and HHH90001007 are gone. HHH90001003 is gone: `PortletLifecycleEntryImpl` is `@Immutable`. A cached aggregation query stores its result in the region with the prefix once, and no `AggrEvents.AggrEvents.*` cache exists (`HibernateCacheRegionsTest`). HHH020100 stays until the provider step | Done, apart from HHH020100 (S6) |
| MOD-I514 | Caching | `AggrEvents.default-update-timestamps-region` replicated new keys only (`replicateUpdates=false`). Hibernate writes a table's change time as an update after the first write, so other nodes kept serving cached aggregation queries after later changes. The query regions for quarters, terms and the group and interval settings never expire. After an import of those settings on one node, the other nodes used the old ones until they restarted. Raised by the test audit | **Fixed** in `feat/l2-regions`: every put and update replicated by copy. `AggregationTimestampsReplicationTest` fails with the old setting and with replication by removal. UPGRADING-6.0 tells sites with their own file |
| MOD-I515 | Caching | `PortalDb`'s `default-update-timestamps-region` isn't replicated, by design. Entity regions are invalidated across nodes, so changed rows are seen everywhere, but a cached query result on another node misses added rows and keeps deleted ones until its region expires: 6 h for portlet definitions and types, fragments, permission owners and ratings (a newly published portlet missing from another node's registry and marketplace), 30 min for local accounts and portlet entities, and idle expiries of 60 s to 1 h for messages, stylesheet descriptors and user preferences. Worked out from the configuration and code, not seen in a portal | Open, for step S4. Copy replication as in the aggregation unit costs more messages, since every node writes `PortalDb`. Shorter query regions are the other way |
| MOD-I516 | Performance | Once an aggregation pass has run, each render of the guest welcome page runs 10 statements, where the budget is 4: the Portal Activity portlet reads the login, concurrent user and search aggregations with uncached queries (`JpaBaseAggregationDao`). Measured on the tip `f3c9d7873` with `tests/query-budget/run.sh`. A new database gave 7 and 4. After an aggregation pass it gave 12 and 10, and the warm ten were the portlet's reads of `UP_LOGIN_EVENT_AGGR` (6), `UP_CONCURRENT_USER_AGGR` (3) and `UP_SEARCH_REQ_AGGR` (1). The "Query budgets" job measures a new portal, before any aggregation, and passes | Open. Options: cache the portlet's report, or let the budget job wait for one aggregation pass so it measures this state |
