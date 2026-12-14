<!-- markdownlint-disable -->

# S3: uPortal's callers onto Spring's cache API

Branch `refactor/cache-api` in uPortal, from `feat/uportal-6` at `f3c9d7873`. This is step S3
of `notes/p4-3-plan.md`: the code that called Ehcache 2 directly now calls Spring's `Cache` and
`CacheManager`, so that the provider can change later (Caffeine with uPortal's own invalidation
channel, MOD-D56) without touching these callers. Ehcache 2 is still the provider. Regions,
lifetimes, sizes and replication are the same, and `ehcache.xml` doesn't change on this branch.

Each commit moves one module or one group of callers, so a commit can be left out at review. The
uPortal-start branch of the same name has no commit of its own. The coordinator pushes it so that
its Integration run builds this branch (the session can't push to uPortal-start).

## Report (2026-12-05)

* **Head:** uPortal `refactor/cache-api`: 32 commits of this topic on `f3c9d7873`, with
  `feat/l2-regions` at `e3fae358c` (S2, merged with `staging/landing-16`) merged in by
  `ef8b4ddd3`, and this note on top. The coordinator merges this topic after S2. The reviewer's
  verdict at `36d5b3331` was ready to land once CI is green and `12275588a` is reworded at replay
  (the coordinator has the new message). uPortal-start `refactor/cache-api` is the integration tip,
  pushed by the coordinator.
* **After the S2 merge (local, JDK 21):** spotless, SpotBugs on all modules, and the tests of the 10
  touched modules pass, uPortal-webapp with 518 tests, 76 skipped, 0 failures. That includes S2's
  `HibernateCacheRegionsTest` and the cache-mode contract test `ClusterCacheInvalidationTest`.
* **Done:** every uPortal caller of Ehcache 2 moved onto Spring's `Cache` and `CacheManager`, apart
  from the `Map` view over the entity caches (plan under "Open"). Four small uPortal interfaces
  cover what Spring's `Cache` lacks: `CacheStatisticsProvider`, `CacheEntryExpiry`,
  `PagsMembershipCachePurger`, and `EhcacheDefaultCaches` for the group store's fallback. Regions,
  lifetimes, sizes and replication are unchanged, and the Ehcache files aren't edited.
* **Freeze store:** the Ehcache rule went from 335 entries to 152. The other two rules are
  unchanged (table under "Freeze store"). `check-freeze-store.py` now fails on an entry added outside the adapter classes.
* **Evidence:** module tests and all of uPortal-webapp on JDK 21 (499 tests, 76 skipped, 0
  failures) and on JDK 25 (at `048271151`), spotless, SpotBugs on all modules, the cache-mode
  contract test from `test/plan-audit`, and seven seeded faults (tables below). uPortal runs:
  DB integration 47536488287 and DB copy tool 47536488779 passed on `777d071e4`. The CI runs of
  `777d071e4` and `048271151` were cancelled by later pushes before they started. CI 47544403715
  on `36d5b3331` failed only on the known red: four Havana zone tests in `uPortal-events` on
  Java 25 (job 145755431455), which `fix/aggregation-zone-tests` fixes. Its JDK 21 job was
  cancelled by fail-fast, and the other jobs and Workflow lint passed. The paired uPortal-start
  runs are still in the queue.
* **For the owner (site-visible b to e):** see "Site-visible changes for the owner". At landing:
  reword `12275588a` without `!` (its fallback is back in `b4551bf02`).
* **Beyond the brief:** the freeze check change (`31f062480`), the PAGS purge interface, and the
  fix of the user view removal that the review found.
* **Open:** the `Map` view over the entity caches, S4 (plan below), and the gaps of the freeze
  check (XML, JSPs, other packages).
* **Processes:** nothing of mine is running apart from the wait on CI. The worktree
  `/home/user/wt/cache-api-audit` holds the contract test run.

## Status

S3 is done for every caller except the `Map` view over the entity caches (see "Open").

## Callers, what they relied on, and the change

Most callers used only get, put and remove. Spring's Ehcache adapter (`EhCacheCache` in
spring-context-support 5.3.39) makes the same Ehcache calls: `put` builds the same `Element`,
`evict` calls `remove`, `clear` calls `removeAll`, and `get(key, loader)` takes Ehcache's write
lock on the key while one thread loads (read from the class file). So for get, put and remove,
replication, tag tracking and the size listener see the same events. The self-populating caches
were the exception: after a failed or empty load, Ehcache's `SelfPopulatingCache` removed the key,
and `Cache.get(key, loader)` doesn't. The review of `048271151` found this for `FragmentActivator`,
whose cache replicates removals, and `24dc0eb79` evicts the key again (seeded fault: without the eviction, 0 removals where 2 are expected).

Every moved class now gets Spring's `CacheManager` (the `ehCacheManager` bean, found by type) and
looks its cache up with `CacheLookup.requireCache`, which fails with the cache's name when it is
missing, as P3-3 did. Spring beans fail when the context starts. The groups classes are built
lazily by the groups service, so for them the first groups call fails instead (and every one
after), with an `ERROR` line each time. UPGRADING-6.0 says so.

| Commit | Caller | Relied on | Now |
| --- | --- | --- | --- |
| `377d84715` | `GroupMemberImpl`, `EntityGroupImpl`, `LocalGroupsCacheAuthenticationListener` | get, put, remove | Spring `Cache` |
| `12275588a`, `b4551bf02` | `RDBMEntityGroupStore` | created its 3 search caches from `defaultCache` when missing | `EhcacheDefaultCaches` creates them as before, with a warning (see below) |
| `a4e303d9e` | `EntityPersonAttributesGroupStore`, `AdHocGroupTester` | get, put, remove; `getQuiet` for the recursion guard | Spring `Cache`. The guard's cache has a TTL and no TTI, so a counted `get` keeps the same lifetime |
| `8b23fb4d1` | `RDBMDistributedLayoutStore` | get, put | Spring `Cache` |
| `8cf2c38a3` | `CachingPipelineComponent`, `RenderingPipelineConfiguration`, `jsonRenderingPipelineContext.xml` | get, put | Spring `Cache`; the XML calls `CacheLookup.requireCache` as a factory method |
| `803dc5d8f` | `EntityManagerCacheImpl` | get, put (purge by tag) | Spring `Cache`; the two test contexts use `NoOpCacheManager`, which misses like the Ehcache mock they had |
| `f642d3c75` | `MarketplaceService`, `PortletMarketplaceController` | get, put | Spring `Cache` (they share the category cache, so one commit) |
| `3f079cba7` | `SqlQueryPortletController` | the static `CacheManager.getInstance()` singleton | injected Spring `CacheManager`; an unknown name throws as before |
| `777d071e4` | `RequestCacheAspect` | `EhcacheHibernateMbeanNames.mbeanSafe` | the same replacement in a small method |
| `fccc2b02a` | `FragmentActivator` | `SelfPopulatingCache` with an error cache; a null view isn't stored | `Cache.get(key, loader)`; the loader signals "no view" with an exception that the activator turns back into null, so nothing is stored |
| `0e9a02888` | `CachingResourceLoaderImpl` | `SelfPopulatingCache` with `ThreadLocalCacheEntryFactory` | `Cache.get(key, loader)` with a lambda; `ThreadLocalCacheEntryFactory` had no other user and is removed |
| `68e6db9b0` | `CacheManagementHelper` (Cache Manager portlet) | Ehcache `Statistics`, `CacheConfiguration`, `removeAll` | new `CacheStatisticsProvider` interface, `EhcacheStatisticsProvider` behind it. Clearing goes through Spring. The JSPs keep the same property names |
| `75d6a1c7a` | `PortletCacheControlServiceImpl` | per-entry TTL, shorter than the cache's TTL | new `CacheEntryExpiry` interface, `EhcacheEntryExpiry` behind it |
| `2896f1fb3` | `SoffitConnectorController` | per-entry TTL from Cache-Control `max-age` (the cache has no expiry of its own) | `CacheEntryExpiry` |
| `b05b31038` | `PagsMembershipCacheAuthenticationListener` | Ehcache's search API (`<searchable>`) to find a person's entries at sign-in | new `PagsMembershipCachePurger` interface, `EhcacheSearchMembershipCachePurger` behind it with today's search; `ehcache.xml` unchanged (coordinator, option 3) |

Smaller differences, each in its commit body:

* A failed user view load now throws Spring's `Cache.ValueRetrievalException` in place of
  Ehcache's `CacheException`, and so does a failed resource load. No caller catches either.
* `PortletCacheControlServiceImpl` no longer checks `Element.isExpired()` after a get. Ehcache's
  `get` already drops an expired element, so that branch couldn't run.
* The portlet output caches in uPortal's `ehcache.xml` set a TTI and no TTL. The service only
  shortens an entry's life when the cache has a TTL above the portlet's expiration, so with
  uPortal's file it never does. The cached data's own expiration time decides. That was already the
  case and is kept, and the new test pins it.

### New interfaces

* `CacheStatisticsProvider`: the running caches' names, the summary per cache (hits, misses,
  size, maximum) and the details page. Caffeine's `stats()` or JCache's statistics bean can back it
  after the switch.
* `CacheEntryExpiry`: a cache's own TTL, and a put with a per-entry TTL. Caffeine can back it with
  a per-entry `Expiry`. Each caller decides when to use it, with the same rule as before.
* `PagsMembershipCachePurger`: remove the cached memberships of one person. After the switch it
  should be a tag of its own type (not `username`, whose purge at sign-in would also empty the
  person's layouts and permissions) on `MembershipCacheKey`, with the purge at sign-in as today and
  on every node. `PagsMembershipCachePurgeTest` goes through the interface and carries over. The
  invalidation channel topic (`feat/cache-invalidation-channel`) has a matching call:
  `InvalidatingCache.evictTagged(tag)` on a region tagged with `EntryTagger`, which removes the
  tagged entries on every node. The purge becomes `evictTagged(personKey)` on the membership region,
  tagged by `MembershipCacheKey.getMemberId().getKey()` for `IPerson` members.

`EhcacheStatisticsProvider`, `EhcacheEntryExpiry` and `EhcacheSearchMembershipCachePurger` contain the Ehcache code that the provider switch replaces, so
the freeze store records them in place of the callers.

### `RDBMEntityGroupStore` keeps the uPortal 5 fallback (coordinator, 2026-12-05)

`RDBMEntityGroupStore` creates `...RDBMEntityGroupStore.search`, `.parentGroupEntity` and
`.parentGroupEntityGroup` from `defaultCache` when a site's `ehcache.xml` lacks them. `12275588a`
required them instead. The review of `048271151` showed that the groups service builds the store
lazily, so a site without them would start and then fail every groups call, sign-in included.
`b4551bf02` brings the fallback back through `EhcacheDefaultCaches`, which creates the cache on
Ehcache 2 and logs one warning with its name. The `!` of `12275588a` can go when it is replayed.

### Site-visible changes for the owner

| | Change | Where |
| --- | --- | --- |
| a | none any more: `RDBMEntityGroupStore` keeps its fallback | `b4551bf02` |
| b | an overlay's Spring XML that passes an Ehcache cache bean to one of the changed setters fails when the context starts | UPGRADING-6.0 |
| c | `GroupMemberImpl`, `EntityGroupImpl`, `EntityPersonAttributesGroupStore` and `AdHocGroupTester` fail on their first use when their cache is missing from a site `ehcache.xml`. Before, they got a null cache and failed with a `NullPointerException` on first use | UPGRADING-6.0 |
| d | Java API for code that extends or calls the moved classes: setters take Spring's `Cache`, `FragmentActivator.setUserViews` and `setUserViewErrors` are replaced by `setCacheManager`, `ThreadLocalCacheEntryFactory` is removed, `CacheManagementHelper.getCacheStatistics` returns `CacheDetails` | UPGRADING-6.0 |
| e | a failed fragment user view or resource load throws Spring's `Cache.ValueRetrievalException` in place of Ehcache's `CacheException` | UPGRADING-6.0, commit bodies |

## Tests

Each moved caller has a test of what it relies on. New test classes:
`AdHocGroupTesterCacheTest`, `EntityPersonAttributesGroupStoreCacheTest`,
`RDBMDistributedLayoutStoreFragmentNodeInfoTest`, `MarketplaceServiceCacheTest`,
`SqlQueryPortletControllerCacheTest`, `RequestCacheAspectMbeanNameTest`,
`FragmentActivatorUserViewCacheTest`, `CacheManagementHelperTest`,
`EhcacheStatisticsProviderTest`, `EhcacheEntryExpiryTest` (a real entry expiring after its own
TTL), `PortletCacheControlServiceExpiryTest`, `SoffitConnectorControllerCacheTest`. Changed:
`RDBMSEntityGroupStoreTest`, `GroupsCacheAuthenticationListenerTest` (also checks that another
user's entries stay), `EntityManagerCacheImplTest`, the two caching pipeline component tests and
`CachingResourceLoaderImplTest` (real Spring caches in place of Ehcache mocks, and they check what
was stored).

Local runs, JDK 21 (`/usr/lib/jvm/java-21-openjdk-amd64`):

* Module tests of every changed module pass. `uPortal-webapp` in full at `803dc5d8f`: 494 tests,
  76 skipped (as on the tip), 0 failures.
* JDK 25 (`/usr/lib/jvm/java-25-openjdk-amd64`) on the tree of `048271151`: the tests of every
  changed module and all of `uPortal-webapp` pass, 877 tests, 77 skipped, 0 failures.
* The cache-mode contract test from `test/plan-audit` (`ClusterCacheInvalidationTest` with
  `cluster-cache-modes.txt`), run on a worktree of `048271151` with those two files added: 8 tests
  pass, so no moved caller changed a cache's mode. This branch doesn't edit the Ehcache files.
* `MigrationFreezeRulesTest`, `CacheConfigurationCoverageTest`, `spotlessCheck` and
  `spotbugsMain` (all modules) pass. SpotBugs found two possible null dereferences of
  `ValueWrapper.get()` in the groups commit, fixed in the code.

Seeded faults (edited, run, reverted):

| Fault | Test that failed |
| --- | --- |
| `AdHocGroupTester` keeps its guard entry (no `evict`) | `AdHocGroupTesterCacheTest`: "the guard entry is removed" |
| `FragmentActivator` returns null from the loader, so null is stored | `FragmentActivatorUserViewCacheTest.fragmentWithoutAudienceHasNoViewAndIsNotCached`: getFragmentByOwnerId wanted 2 times, was 1 |
| `PortletCacheControlServiceImpl` always sets the per-entry TTL | `PortletCacheControlServiceExpiryTest`: two cases, "expected null, but was 900" and "was 30" |
| `EhcacheSearchMembershipCachePurger` finds the entries but doesn't remove them | `PagsMembershipCachePurgeTest.signInPurgesOnlyThatPersonsMemberships`: "expected null" for the person's entry |

## Freeze store

| Rule | Store file | Tip `f3c9d7873` | `b05b31038` |
| --- | --- | --- | --- |
| no new Ehcache 2 use | `bc2ac94a-…` | 335 | 152 |
| no new legacy Hibernate Criteria | `500a02c1-…` | 0 | 0 |
| no `org.hibernate.Session` outside persistence packages | `b40bb80f-…` | 14 | 14 |

`check-freeze-store.py` passes from the merge base, and no push grew a rule over the one before.
Of the 152, 44 are the four Ehcache classes behind the new interfaces (`EhcacheStatisticsProvider`,
`EhcacheEntryExpiry`, `EhcacheSearchMembershipCachePurger`, `EhcacheDefaultCaches`), which the
provider switch replaces. `check-freeze-store.py` now fails on an entry added anywhere else.

## Open

* **`CacheFactory`, `CacheProviderFactory`, `MapCacheProvider`** (23 entries): a `Map` view of
  six caches. `CacheFactoryEntityCachingService` names a cache after each entity type it is asked
  for, and `CacheProviderFactory` creates a missing one from `defaultCache`. One of those caches is
  the `IPermissionSet` cache, whose removals the permission race guard depends on (MOD-I403, G2 and
  G3 of the P4-3 plan). I left the family for a follow-up topic rather than change that path late
  in the day. The plan for it:
  1. `MapCacheProvider` wraps a Spring `Cache`: `get`, `put`, `putAll`, `remove` and `clear` map to
     `get`, `put`, `evict` and `clear`, which make the same Ehcache calls (an `evict` of an absent
     key still sends the removal, so G3 holds). The main code calls only these and `size()`
     (`MapBackedEntityCache.size()`, which nothing in uPortal calls). `size`, `isEmpty`,
     `containsKey` and `containsValue` need the provider: either a third small interface, or
     `UnsupportedOperationException` with an UPGRADING line. `isEmpty()` returns `size() > 0`
     today, the wrong way round.
  2. `CacheProviderFactory` stays the Ehcache adapter that creates a missing cache from
     `defaultCache` (the entity type names aren't a fixed list), and hands out the new
     `MapCacheProvider` over `EhCacheCache`. Whether an unknown name should fail instead is a site
     decision for the owner.
  3. Checks: `PermissionDecisionCacheRaceTest` and `AuthorizationImplCacheTest` unchanged and
     passing, a seeded fault (drop the `evict` in `remove`) that the race test catches, and the
     Cluster job's `invalidation-permission`, `permission-rounds` and `split-heal`.
* **Adapters that stay until the provider switch (S6):** `SpringCacheEventListenerFactory`,
  `TagTrackingCacheEventListener`, `InsufficientSizeCacheEventListener`, `ExpiredElementEvictor`,
  `EhcacheManagerBeanConfigurer`, `EhcacheStatisticsProvider`, `EhcacheEntryExpiry` and
  `SpringBeanEhCacheRegionFactory`. `EhcacheManagerBeanConfigurer` can go once nothing injects a
  cache bean by name; on this branch nothing in uPortal's main code does any more, but site
  overlays may.

## S4, one region list: plan

Not started on this branch. `test/plan-audit` adds `cluster-cache-modes.txt`, one line per cache
with its replication mode, checked by `ClusterCacheInvalidationTest`. S4 should grow that file into
the region list (adding size, TTL, TTI and listeners) rather than start a second one. The steps:

1. A file `uPortal-webapp/src/main/resources/properties/cache-regions.csv` (or `.properties`)
   with one row per application cache: name, `maxElementsInMemory`, TTL, TTI, replication
   (`none`, `invalidate`, `removals-only`, `copy`), listeners (`tag`, `size`) and the reason
   for its size. It starts as a transcript of today's `ehcache.xml`, so it doesn't change any setting.
2. `CacheRegionListTest` in uPortal-webapp parses both Ehcache files with the DOM code
   `CacheConfigurationCoverageTest` already has, and fails, naming the cache and the field, when an
   entry differs from the list or is missing from either side. `ehcache-no-jgroups.xml` is
   compared without the replication column.
3. `CacheConfigurationCoverageTest` checks the names it collects from the code against the list in
   place of the two XML files.
4. Seeded faults: change one TTL in `ehcache.xml`, and remove one row from the list. Each must fail
   with the cache's name in the message.
5. The Hibernate regions join the list after S2 has renamed them, so that the two topics don't
   edit the same entries.

## What is left on Ehcache 2, and the interface for each

The provider switch (S6) needs a replacement for each of these. Freeze store entries in brackets.

| Code | Ehcache feature | uPortal interface for the switch |
| --- | --- | --- |
| `EhcacheStatisticsProvider` (25) | `Statistics`, `CacheConfiguration` | `CacheStatisticsProvider` (on this branch) |
| `EhcacheEntryExpiry` (7) | per-element TTL | `CacheEntryExpiry` (on this branch) |
| `EhcacheSearchMembershipCachePurger`, `EhcacheMemberIdAttributeExtractor` (17) | search API | `PagsMembershipCachePurger` (on this branch), then a tag per person |
| `TagTrackingCacheEventListener` (30), `SpringCacheEventListenerFactory` (31) | put, remove and expiry events wired from `ehcache.xml` | a tagging `Cache` decorator that is also the `TaggedCacheEntryPurger`, applied to the caches the region list marks `tag`. The purge interface stays as it is |
| `InsufficientSizeCacheEventListener` (6) | eviction events | a small `CacheEvictionListener` (cache name) fed by Caffeine's `RemovalListener` with `RemovalCause.SIZE`, reporting to `CacheHealthReporterService` as now (MOD-D43) |
| `ExpiredElementEvictor` (8) | `evictExpiredElements()` job | none, as Caffeine removes expired entries itself. The job and its `schedulerContext.xml` entry go |
| `EhcacheManagerBeanConfigurer` (6) | registers each cache as a bean | none: in uPortal's main code only `EhcacheSearchMembershipCachePurger` still injects a cache bean by name. Site overlays may, which UPGRADING-6.0 says |
| `CacheFactory`, `CacheProviderFactory`, `MapCacheProvider` (23) | `Map` view, caches created from `defaultCache`, `getSize` | `MapCacheProvider` over Spring's `Cache` (see "Open"). Creating a cache for an unknown name becomes a provider setting or a failure |
| `SpringBeanEhCacheRegionFactory` (not counted) | Hibernate region factory | the provider's region factory (S6b) |
| `ConfigurablePageCachingFilter` in `cacheContext.xml` | resource-server's filter takes the Ehcache `CacheManager` | a page caching filter of uPortal's own on Spring's `Cache`, or a release of resource-server built on it |
| Ehcache's `ManagementService` in `jmxContext.xml` | JMX beans | Micrometer through Spring's observation API (ADR 0005) |

Blocking and self-populating caches are gone from uPortal's code: `FragmentActivator` and
`CachingResourceLoaderImpl` use `Cache.get(key, loader)`, which Caffeine also loads once per key.

## Review of `048271151` and what changed

| Finding | Change |
| --- | --- |
| 1, must-fix: a missing `RDBMEntityGroupStore` cache doesn't stop startup, the store is built lazily | the uPortal 5 fallback is back (`b4551bf02`, coordinator's decision), with a test on an Ehcache manager that lacks two of the caches |
| 2: `FragmentActivator` lost the replicated removal after a failed or empty load | the key is evicted again, with `FragmentActivatorEhcacheTest` counting removal events |
| 3: tests on `ConcurrentMapCache` only | `FragmentActivatorUserViewCacheTest` and `CachingResourceLoaderImplTest` run each case on both caches (`731e3c716`), and `FragmentActivatorEhcacheTest` counts the removal events |
| 4: the freeze check only warns on added entries | it fails on an entry added outside the four adapter classes, and on a revision that isn't a commit (`31f062480`, seeded faults in its body) |
| 5: stale commit IDs in this note | fixed |
| 6: overlays that inject Ehcache beans into the changed setters | UPGRADING-6.0 line added |
| Re-review of `f4f420347`, must-fix: the PAGS purger read the search attribute at each sign-in, so a cache without `<searchable>` would fail every sign-in in place of stopping startup | read once in `@PostConstruct` again (`ec5082de4`), with a test |
| Re-review, optional: `FragmentActivator` evicts after the key lock is released, so it can drop a view another thread has just loaded | not changed. It costs one reload |

## Overlap with S2 (`feat/l2-regions`)

None: this branch doesn't edit `ehcache.xml`, `ehcache-no-jgroups.xml` or `cacheContext.xml`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I508 | Caching | uPortal code called Ehcache 2 in 32 main files (P4-3 plan, section 1.4), which ties it to a provider that Spring 6 and Hibernate 6 drop. | S3 on `refactor/cache-api`: the callers use Spring's `Cache` and `CacheManager`. Per-entry expiry and statistics go through two small uPortal interfaces backed by Ehcache 2. Freeze store 335 to 152. |
| MOD-I509 | Caching | The Ehcache freeze check (MOD-D43) failed only when a rule grew in total, so a range that removed uses could add a new one anywhere. It doesn't see Spring XML, JSPs or classes outside `org.apereo.portal`. | `31f062480`: an entry added outside the adapter classes fails. XML, JSPs and other packages are still not checked. A follow-up could scan the XML contexts for Ehcache class names. |
