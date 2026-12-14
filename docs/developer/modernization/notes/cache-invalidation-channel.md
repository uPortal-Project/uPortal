<!-- markdownlint-disable -->

# Cache invalidation channel (P4-3 step S6, option (d))

Branch `feat/cache-invalidation-channel` in uPortal, from `feat/uportal-6` at `f3c9d7873`. The
owner chose option (d) of `notes/p4-3-plan.md` (MOD-D56), which keeps Caffeine as the local store
and adds an invalidation channel that uPortal owns between the nodes of a cluster. This branch builds the
channel, a Caffeine `CacheManager` built from a region list and a Hibernate region factory, and
proves the guarantees with tests, while the portal's Spring contexts, properties and `ehcache.xml`
stay as they were.

## Report

Status: ready for review. The channel, the Caffeine cache manager and the Hibernate region factory
are built and tested in the new module `uPortal-utils-cache`, which the portal doesn't use yet.

* Commits on `feat/cache-invalidation-channel`, from `f3c9d7873`: the module, the Hibernate,
  marker and unit tests, this note, the restart, late join and key filter tests, and the SpotBugs
  suppression. `git log origin/feat/uportal-6..` lists them.
* Local results on this machine: `uPortal-utils-cache` 49 of 49 tests and
  `uPortal-security-permissions` 11 of 11 pass on JDK 21 and on JDK 11 (the test JVM was
  `/usr/lib/jvm/java-11-openjdk-amd64`, through a toolchain init script outside the repository).
  The 11 cluster tests passed three runs in a row. `spotlessCheck` and `spotbugsMain` pass for
  both modules. Each guarantee's test catches a seeded fault (table below).
* SpotBugs: FindSecBugs reports the key deserialization (`OBJECT_DESERIALIZATION`). It is
  suppressed at that method with its reason, as `STATIC_ANALYSIS.md` asks, and not added to a
  baseline. The coordinator should review that choice.
* Beyond the brief: the removal by tag that `refactor/cache-api` asked for, the copy mode for
  timestamps regions that `feat/l2-regions` asked for, the Hibernate region
  factory and its test, a gap check by sequence number,
  the clear of every region when the queue is full or a send fails, and the key filter.
* Files outside the new module: one line each in `settings.gradle` and `gradle.properties`
  (`caffeineVersion=3.3.1`), and one test dependency in
  `uPortal-security/uPortal-security-permissions/build.gradle`.
* Open: everything in "What remains" below. The guarantee G5 (MOD-I405) is for S5. Which
  regions copy is for the region list (S4), with `feat/l2-regions`' finding on the `PortalDb`
  timestamps region. No uPortal-start change, so no paired runs are needed yet.
* CI on code head `55a92c39a`: DB copy tool run 47540207873 passed. DB integration run
  47540207832 passed on attempt 2: attempt 1's `postgres-18` job stopped while Gradle configured
  the build, with HTTP 429 from Maven Central, before any test ran (job 145740785602). CI run
  47540207814 failed only on the known red: the four time zone tests in `uPortal-events` on Java
  25 (job 145740845235, fixed on `fix/aggregation-zone-tests`). Fail-fast then cancelled the
  Java 21 job, so CI hasn't run this module's tests yet. They need a CI run once the tip is green.
* No processes of this topic are left running.

## Design

### Module and packages

A new module, `uPortal-utils:uPortal-utils-cache`, with two packages, both `@NullMarked`:

* `org.apereo.portal.cache.invalidation`: the message, the transport interface, the JGroups
  transport, the channel (`InvalidationChannel`), and the Caffeine `CacheManager`
  (`InvalidatingCacheManager` and `InvalidatingCache`).
* `org.apereo.portal.cache.hibernate`: `InvalidatingRegionFactory`, on Hibernate 5.6's
  `RegionFactoryTemplate`, over the same caches.

The module depends on Caffeine 3.3.1 (Java 11 class files), JGroups 3.6.20, `spring-context` and,
at compile time only, hibernate-core. The only user is one test in `uPortal-security-permissions`
(the decision race, below), through a `testImplementation` line in that module's `build.gradle`.

### Region list

Each cache is a `CacheRegion`: name, maximum size, time to live, time to idle, whether entries may
carry their own time to live, an optional eviction listener, and a replication mode:

| Mode | Sent to the other nodes | Today's `ehcache.xml` equivalent |
| --- | --- | --- |
| `LOCAL` | nothing | no replicator |
| `REMOVALS` | removals and clears | `replicatePuts=false, replicateUpdates=false` (`PRINCIPAL_HAS_PERMISSION`, `HAS_UNBLOCKED_GRANT`) |
| `INVALIDATE` | removals, clears, and a removal for each put that replaced an entry | `replicatePuts=false, replicateUpdates=true, replicateUpdatesViaCopy=false` (most caches) |
| `COPY` | removals, clears, and every put with its value, new or replacing | `replicatePuts=true, replicateUpdates=true, replicateUpdatesViaCopy=true` (the `AggrEventsDb` timestamps region) |

Outside `COPY`, a put of a new key never leaves the node (G1). `COPY` is for Hibernate's update
timestamps regions. Hibernate reads a missing timestamp as "table unchanged". A timestamps
region that sends removals, or nothing, lets another node answer a cached query without the rows
added since (`feat/l2-regions` found this for `PortalDb`, whose timestamps region doesn't
replicate today). A copied value goes through the same key filter, and a value that can't be
serialized is sent as a removal of its key. A region with per-entry expiry can't copy.

A copied `Long`, such as a timestamp, replaces a `Long` already there only when it is larger, so a
copy that arrives late can't move a table's timestamp back. A write on the node itself still
replaces it. This has a cost, because Hibernate first puts a timestamp in the future (`preInvalidate`) and
replaces it with the smaller commit time (`invalidate`). Another node keeps the future one, so
its cached queries on that table miss until that time passes (Hibernate's lock timeout, 60 s by
default) after each write elsewhere. That favors a fresh answer over a cached one.

A region's size must be positive. Caffeine reads 0 as "evict every entry" and Ehcache 2 read it as
"no limit", so a size of 0 is refused, and `unbounded()` gives a region without a limit.

The regions are built in code from the list, so Hibernate's `##NaturalId` names don't have to be
valid in a Caffeine configuration file (`spike-jakarta56.md`). The Hibernate test uses `Thing##NaturalId`.
This branch takes the list as Java objects. Where the list comes from (S4 `-cache-regions`) and
how a site overrides it belong to S6b.

### Message

Each JGroups message contains one batch:

| Field | Type | Meaning |
| --- | --- | --- |
| version | byte | 1. A receiver that can't read a batch empties its caches |
| origin | UUID | the sending channel, new each time a node starts |
| sequence | long | 1, 2, 3 and so on, per origin |
| entries | count, then each entry | kind (1 remove, 2 clear, 3 clear every region, 4 remove tagged), region name, and for a removal the key's or tag's length and bytes |

Keys are written with Java serialization, as ehcache-jgroups does today. The nodes that can send
them are the ones that can join the channel. The channel uses the portal's `jgroups.xml`, which
as released has `AUTH` (`MD5Token`, from `org.apereo.portal.jgroups.auth.token`) and `ASYM_ENCRYPT`, and
finds members through `JDBC_PING` in the portal's database: the same nodes that can join today's
Ehcache replication. The receiver reads them
through an `ObjectInputFilter` (`InvalidationChannel.DEFAULT_KEY_FILTER`): classes of `java.lang`,
`java.util`, `java.time`, `java.math`, `org.apereo.portal..` and `org.hibernate..` and Spring's
`SimpleKey`, at most 20 levels deep and 1 MB. Each `InvalidationChannel` takes its own pattern, so
a site with keys of other classes can widen it. The filter applies to every object in a key, and a
Hibernate key contains Hibernate `Type` objects and the id's classes, which a region list doesn't
name. So the allow-list is by package, and S6b can narrow it once the region list exists. A key the receiver refuses or can't read clears its
region on that node. A key the sender can't serialize is sent as a clear of its region. A removal
is never dropped.

### Ordering and delivery

* All regions of a node share its channel, and one thread sends from one queue. Each other node applies a
  node's removals in the order they were made, across regions (G2).
* JGroups `NAKACK2` delivers each sender's messages reliably and in sequence order while the
  nodes see each other.
* The writer removes or clears its own copy, puts the entry on the queue and returns. It doesn't
  wait for the network or another node (G8). The queue holds 10000 entries by default. When it is
  full, the pending entries are replaced by one clear of every region. That is never wrong, only
  slower. A send that fails is followed by a clear of every region, and the receivers also see
  the skipped sequence number.
* A removal is sent whether or not the key was in the local cache (G3). A clear empties the
  region on every node (G4) with Caffeine's `invalidateAll()`. G5 (MOD-I405) is for S5 and isn't
  kept or needed here.
* `putIfAbsent` works on every region (G6 goes, MOD-I404). Ehcache 2 refused it on every
  replicated cache. The permission decisions didn't rely on that refusal. `DecisionCacheMarker`
  uses a plain `put` because of that refusal. Its guard is the marker: `store` compares the marker
  before the put and again after it, and takes the result out if the marker changed. That doesn't
  depend on `putIfAbsent` failing, so allowing it doesn't change any decision path.
  `DecisionCacheMarkerChannelTest` runs the marker over the channel.

### Loss, late join, restart, split and merge

* **Gap.** The receiver remembers the last sequence number of each origin. When a batch skips a
  number, batches were lost. The receiver then empties its caches before it applies the batch.
  A repeated number is dropped. JGroups doesn't lose batches inside a view, so this protects
  against a send that failed and against a transport that is less strict than JGroups.
* **An entry that fails.** The receiver records a batch's number before it applies the entries.
  An entry that throws (a region without a tagger, a key that fails while it is read) is
  replaced by a clear of its region, and the rest of the batch is applied. Otherwise the
  removals after it would be lost without a gap to show it. For a copy region, and for a clear of
  every region, the receiver empties every region in its place: a missing timestamp reads as
  "unchanged", so emptying the timestamps alone would leave the query results looking current.
* **The sender** keeps running after any failure of a send, and follows it with a clear of every
  region.
* **Late join and restart.** Caches are empty when a node starts, so it hasn't missed anything
  that matters. After a restart the node has a new origin, and the others start counting it
  again. A first batch from an origin that doesn't start at 1 counts as a gap: the receiver
  missed that origin's earlier batches, so it empties its caches. A node that joins late does
  this once per other node, while its caches are still small.
* **Split.** Each side of a split sends only to its own members, as today.
* **Merge.** On a `MergeView` the channel empties every cache of this node apart from the
  excluded ones (G7), on its own thread. The JGroups transport sees the view itself, as the
  receiver of its own `JChannel`, so the channel doesn't need `MergeViewNotifier`.
  `MergeViewNotifier` and `MergeViewCacheClearer` stay for Ehcache until S6b. The excluded regions
  are the manager's `excludedFromClearAll`, which also applies to a gap and a full queue.
* **Lost member.** A view without a member that may still be running isn't a reason to clear. If
  it comes back, the views merge and the merge clears. If it restarted, it started empty.

### Transport

```java
public interface InvalidationTransport extends AutoCloseable {
    void start(Receiver receiver) throws Exception;
    void send(byte[] batch) throws Exception;   // from the channel's one sender thread
    void close();
    interface Receiver {
        void receive(byte[] batch);             // another node's batch, in its sending order
        void membersMerged();                    // a split healed: batches may have been missed
    }
}
```

`JGroupsInvalidationTransport` opens its own `JChannel` from a JGroups configuration
(`properties/jgroups.xml` in the portal, so `JDBC_PING`, `AUTH` and `ASYM_ENCRYPT` apply as today)
and joins the cluster `uPortal-cache-invalidation`. Another transport, such as one on ZooKeeper,
has to deliver each node's batches to the other nodes in order and report a merge. The sequence
numbers catch what it loses.

### Spring caches and Hibernate regions

* `InvalidatingCacheManager implements CacheManager` builds one Caffeine cache per region and
  wraps it in `InvalidatingCache extends AbstractValueAdaptingCache`. `evict`, `evictIfPresent`,
  `clear` and `invalidate` publish. `put` publishes a removal when it replaced an entry and the
  region is `INVALIDATE`. Received entries are applied to the Caffeine cache directly and never
  sent on. An unknown cache name gives null, as Spring's contract says.
* `InvalidatingRegionFactory extends RegionFactoryTemplate` takes the manager as an instance (for
  `hibernate.cache.region_factory`). Each entity, collection, natural id, query results and
  timestamps region is a cache of the manager, so it replicates as its region says and a merge
  clears it with the rest. A region missing from the list fails the session factory with the
  region's name (plan Q3 for S6b). The default query and timestamps regions fall back to their
  pre-5.3 names, as hibernate-jcache does. `releaseFromUse` leaves the shared manager open.

### Expiry, eviction notices and statistics

* Time to live and time to idle map to `expireAfterWrite` and `expireAfterAccess`, both allowed
  together (the 15 caches with both). A region with per-entry expiry uses a Caffeine `Expiry`, and
  `InvalidatingCache.put(key, value, Duration)` sets an entry's own time to live (portlet output
  caches and Soffit). Such a region has no time to idle.
* An eviction because the region is full reaches the region's `EvictionListener`, from Caffeine's
  `RemovalCause.SIZE` (`InsufficientSizeCacheEventListener`, MOD-D43). Expiry and removals don't
  call it.
* A region can tag its entries (`CacheRegion.Builder.taggedBy`, an `EntryTagger` of key and
  value). `InvalidatingCache.evictTagged(tag)` removes the entries with that tag on this node and
  sends one message, and each other node removes its own entries with that tag. The PAGS
  membership purge at sign-in needs this (from `refactor/cache-api`), because Ehcache's search removes
  only the keys of the signing-in node.
* Every region records statistics. `InvalidatingCacheManager.getStatistics(name)` gives hits,
  misses, evictions and the estimated size, for the Cache Manager portlet.

### Site configuration (after S6b)

* A property such as `org.apereo.portal.cache.cluster.enabled` in place of the choice between
  `ehcache.xml` and `ehcache-no-jgroups.xml`.
* `jgroups.xml` as today, and the JGroups properties it already reads.
* Size and expiry overrides per cache over the region list (plan Q4).
* `org.apereo.portal.cache.clearCachesOnMerge` as today.
* The key filter, only if the site caches keys of its own classes.

## Guarantees and the tests that prove them

The cluster tests run two or three nodes in one JVM, each with its own `JChannel` over JGroups'
`SHARED_LOOPBACK` transport, with `NAKACK2`, `UNICAST3`, `GMS`, `MERGE3`, `MFC` and `FRAG2`
(`TestNode`). Where a test checks that something was not sent, node A first sends a removal of a
fence key and the test waits until node B applied it, so it doesn't rely on a sleep.

| ID | Guarantee | Test (`InvalidationClusterTest` unless named) |
| --- | --- | --- |
| G1 | A put of a new key stays on its node | `aPutOfANewKeyStaysOnItsNode` |
| G1 | A put that replaces an entry removes it elsewhere in `INVALIDATE`, and only on its own node in `REMOVALS` | `aPutThatReplacesAnEntryRemovesItOnTheOtherNodes`, `aRemovalsOnlyRegionKeepsReplacingPutsLocal` |
| G1 | A `LOCAL` region doesn't send anything | `aLocalRegionSendsNothing` |
| G2 | Another node applies removals in order, across two regions. After each batch, every key received so far is gone and every later one is still there | `removalsArriveInTheOrderTheyWereMade` (2000 removals) |
| G2 | A removal on A is applied on B before a later put on B, which B then reads | `aRemovalOnAIsAppliedOnBBeforeALaterPutOnB` |
| G3 | A removal of a key the sender doesn't hold reaches B (`evict` and `evictIfPresent`) | `aRemovalOfAKeyTheSenderDoesNotHoldStillReachesTheOthers` |
| G4 | A clear empties the region on three nodes and leaves the other regions | `aClearEmptiesTheRegionOnEveryNode` |
| G6 | `putIfAbsent` works on a replicated region | `InvalidatingCacheManagerTest.putIfAbsentWorksOnAReplicatedRegion` |
| G7 | Split {A, B} and {C}. B applies A's removal and C doesn't. After the merge, C empties its caches, also of a key nobody removed, without a gap | `aMergeAfterASplitEmptiesTheCaches` |
| G8 | B holds a batch. A's 20000 writes each return at once, and B applies everything when released | `aWriterIsNotBlockedByASlowReceiver` |
| G8 | A's send is held. A's writes return at once, and the queue overflows into a clear of every region, which B applies | `aWriterIsNotBlockedByASlowNetworkAndAFullQueueBecomesAClear` |
| | A gap empties the caches. The channel drops a repeated batch and clears for an unreadable batch or a refused key. After a failed send it sends a clear | `InvalidationChannelTest` (10 cases) |
| | Hibernate regions replicate. An update on A removes the entity on B, and only that one, so Hibernate's key passed the filter. Natural id regions and the legacy query region names work, and a missing region fails with its name | `HibernateRegionClusterTest` |
| | The decision marker over the channel. A check on B that read the marker before A's change doesn't store its result, and one held in its put during the change takes it out again. A check after the change stores | `DecisionCacheMarkerChannelTest` (security-permissions) |
| | Expiry, per-entry expiry, eviction notices, statistics, null values | `InvalidatingCacheManagerTest` |
| | A copy region sends every put with its value, in order with removals, also a null value and `putIfAbsent` | `aCopyRegionSendsEveryPutWithItsValue` |
| | A row added on A is seen by B's cached query once the timestamps region copies. With it `LOCAL`, as `PortalDb`'s is today, B's query still missed the row when the 30 s wait ran out | `HibernateRegionClusterTest.aRowAddedOnOneNodeIsSeenByACachedQueryOnTheOther` |
| | A removal by tag (a purge by person) removes each node's own entries of that person, also entries the sender didn't hold, and keeps the others | `aRemovalByTagRemovesTheTaggedEntriesOnEveryNode` |
| | A key of a class outside the filter is never read: its `readObject` doesn't run, and the receiver clears the region in its place | `InvalidationChannelTest.aKeyOfAClassOutsideTheFilterIsNeverInstantiated` |
| | A restarted node's new origin starts at 1, and the receiver applies its batches as new | `InvalidationChannelTest.aRestartedNodeIsCountedFromOneWithoutAGap` |
| | A node that joins after a removal starts empty. Its first batch from A empties its caches again before the removal in it is applied | `aLateJoinerStartsEmptyAndAppliesLaterRemovals`, `InvalidationChannelTest.aFirstBatchThatDoesNotStartAtOneEmptiesTheCaches` |
| | An entry that throws, in the target or while its key is read, becomes a clear of its region, and the next entry of the batch is applied | `InvalidationChannelTest.anEntryThatFailsIsReplacedByAClearAndTheRestOfTheBatchIsApplied` |
| | A READ_WRITE region and a region prefix work across nodes | `HibernateRegionClusterTest.aReadWriteUpdateOnOneNodeReachesTheOther`, `aRegionPrefixQualifiesEveryRegion` |
| | A copied timestamp only moves forward | `aCopiedTimestampOnlyMovesForward` |
| | An entry of a copy region that can't be applied empties every region, because a missing timestamp reads as "unchanged" | `InvalidationChannelTest.anEntryOfACopyRegionThatFailsEmptiesEveryRegion` |
| | The key filter bounds array length and reference count and rejects unlisted classes. A pattern without `!*` is refused | `InvalidationChannelTest.aKeyOverTheFilterLimitsClearsItsRegion`, `aKeyFilterMustRefuseWhatItDoesNotName` |
| | A size of 0 is refused, and `unbounded()` keeps every entry | `InvalidatingCacheManagerTest.aSizeOfZeroIsRefusedAndUnboundedHasNoLimit` |

Each fault is placed between two state changes, and the test checks that it is there: the
split test checks that B applied A's removal and C still holds the key just before the merge, the
slow receiver test checks that B applied its first batch and holds its second, the slow network
test that B applied the first batch and A's sender holds the second, and the marker test that the
marker was gone on B while the check was inside its put.

### Seeded faults

Each fault was put into the main code, the module's tests and `DecisionCacheMarkerChannelTest`
ran, and the fault was reverted (`faults.py`, kept outside the repository). Every fault made at
least one test fail.

| Fault | Tests that failed |
| --- | --- |
| F1: `evict` sends a removal only when this node held the key | 9 cluster tests, among them `aRemovalOfAKeyTheSenderDoesNotHoldStillReachesTheOthers` and every test that waits for a fence |
| F2: a merge doesn't clear | `aMergeAfterASplitEmptiesTheCaches`, `InvalidationChannelTest.aMergeEmptiesTheCaches` |
| F3: a writer waits while the queue is full | `aWriterIsNotBlockedByASlowNetworkAndAFullQueueBecomesAClear` (timed out after 120 s) |
| F4: a batch is sent in reverse order | `removalsArriveInTheOrderTheyWereMade` |
| F5: every put is sent as a removal | 4 cluster tests, among them `aPutOfANewKeyStaysOnItsNode`, and `DecisionCacheMarkerChannelTest.aCheckOnBAfterTheChangeStoresItsResult` |
| F6: a gap doesn't clear | `InvalidationChannelTest.aGapInTheSequenceEmptiesTheCaches` |
| F7: the key filter is off | `aKeyOfAClassOutsideTheFilterIsNeverInstantiated`, `aKeyOfAClassTheFilterRefusesClearsItsRegion` |
| F8: the last sequence number isn't kept per origin | `aRestartedNodeIsCountedFromOneWithoutAGap` |
| F9: a receiver ignores a removal by tag | `aRemovalByTagRemovesTheTaggedEntriesOnEveryNode`, `InvalidationChannelTest.entriesAreAppliedInOrder` |
| F10: a `COPY` region doesn't send its puts | `aCopyRegionSendsEveryPutWithItsValue`, `HibernateRegionClusterTest.aRowAddedOnOneNodeIsSeenByACachedQueryOnTheOther` |
| F11: an entry that throws ends the batch | `InvalidationChannelTest.anEntryThatFailsIsReplacedByAClearAndTheRestOfTheBatchIsApplied` |
| F12: the filter doesn't bound array length | `InvalidationChannelTest.aKeyOverTheFilterLimitsClearsItsRegion` |
| F13: a first batch is accepted at any number | `aFirstBatchThatDoesNotStartAtOneEmptiesTheCaches`, `aLateJoinerStartsEmptyAndAppliesLaterRemovals` |
| F14: a filter pattern without `!*` is accepted | `InvalidationChannelTest.aKeyFilterMustRefuseWhatItDoesNotName` |
| F15: an entry of a copy region that fails empties only that region | `InvalidationChannelTest.anEntryOfACopyRegionThatFailsEmptiesEveryRegion` |

In the first round, F2 and F3 seemed to pass, because the runs didn't write any test result. The
F2 edit didn't compile under NullAway, and F3 hung the run until Gradle's timeout. The script now treats a
missing result as a failure, F2 removes the clear itself, and the cluster tests have a 120 s
timeout. The second round is the one in the table.

## What remains for the real switch (S6b) and its risks

Steps, in order:

1. **Region list (S4).** One list of every cache with size, expiry, mode and listeners, from
   `ehcache.xml` after S2's renames, checked against `ehcache.xml` until it goes. The modes come
   from today's replicator settings (table above). Both timestamps regions are `COPY`, which
   fixes the `PortalDb` one (Q5, `feat/l2-regions`).
2. **Interfaces from S3 on `InvalidatingCache`.** Per-entry expiry, tags, statistics and the
   PAGS purge, as S3 defines them. `put(key, value, Duration)` and `getStatistics` are here.
   For the purge, S3 defines `PagsMembershipCachePurger.purgeMemberships(String personKey)`,
   which returns the number of entries removed for a debug log. In S6b it calls
   `evictTagged(personKey)` on the membership region, tagged by
   `MembershipCacheKey.getMemberId().getKey()` for `IPerson` members, and counts the entries
   removed on this node.
3. **Spring wiring.** In `cacheContext.xml`: the channel (`JGroupsInvalidationTransport` on
   `properties/jgroups.xml`) when the cluster property is on, else none. The manager in place of
   `ehCacheManager`. `MergeViewCacheClearer`'s excluded regions become the manager's
   `excludedFromClearAll`, with S2's new names.
4. **Hibernate wiring.** `InvalidatingRegionFactory` as an instance in both cached persistence
   units, `missing_cache_strategy` no longer used. The `region_prefix` of the aggregation unit
   must match the list's names.
5. **Narrow the allow-list before wiring.** The key filter allows `org.apereo.portal..` and
   `org.hibernate..`. Narrow it to the key classes the region list's caches and Hibernate's
   keys use before the channel is wired in. From the review of `b8a68e7b9`, also: refuse a
   pattern that allows every class before its final `!*` (such as `*;!*`); give the
   forward-only rule for copied `Long` values its own region setting in place of the value's
   type.
6. **Remove Ehcache.** `ehcache.xml`, `ehcache-no-jgroups.xml`, ehcache-jgroups, the listener
   factory, `ExpiredElementEvictor` (Caffeine expires by itself), `EhcacheManagerBeanConfigurer`,
   `CacheProviderFactory`, Ehcache's JMX registration, and `MergeViewNotifier` in `jgroups.xml`
   if nothing else uses it. The freeze store goes to 0.
7. **Tests.** `PermissionDecisionCacheRaceTest` on two nodes of the channel in place of its
   recording replicator. Its `putIfAbsent` case becomes a case that the marker is created once.
   `MergeViewCacheClearerTest` moves to the channel's merge. `CacheConfigurationCoverageTest`
   reads the region list.
8. **Cluster job (uPortal-start).** `cluster.sh` reads `net.sf.ehcache.distribution` log lines
   today. It needs the channel's log lines (logger `org.apereo.portal.cache.invalidation`), and
   `permission-rounds` with 50 rounds, `split-heal`, `invalidation-*`, `permission-*` and the
   seeded faults `replication-off`, `join-gives-up` and `merge-clear-off` on the new names.
9. **Site migration.** UPGRADING-6.0 says that `ehcache.xml` is no longer read. A startup check fails when
   `org.apereo.portal.ehcache.filename` is set and names what replaces it, and a converter prints
   the overrides for an old `ehcache.xml`.

Risks:

* **Ehcache's channel and this one side by side.** If S6a (the channel on Ehcache 2) is done at all,
  ehcache-jgroups and this channel would run two `JChannel`s from one `jgroups.xml`, each binding
  TCP port 7800 and writing to one `JGROUPSPING` table. The second needs another port and its own
  `JDBC_PING` rows (JGroups 3.6 keys them by cluster name). Doing S6b in one step avoids it.
* **Hibernate keys over the wire.** The filter allows `org.hibernate..`. A composite id of a site's
  own class is refused, and the receiver clears the region in its place. Correct, and slower;
  the log says so.
* **Updates that send a removal.** In `INVALIDATE` regions a Hibernate `READ_WRITE` update puts a
  lock and then the new item, and each replacing put sends a removal, as Ehcache does with
  `replicateUpdates=true`. A `putFromLoad` over an entry that is already there sends one too.
  The cluster job should count the messages per request against today's.
* **Timestamps regions.** They must be `COPY`. In `REMOVALS` or `INVALIDATE` a timestamp update on
  node A removes node B's timestamp, and Hibernate counts a missing timestamp as no change. A
  `COPY` region sends a message for each table change, which is more traffic than today's
  `PortalDb` setting.
* **Merge clears everything but the excluded regions,** as today. A large cluster that splits
  often pays for a full reload each time.
* **JGroups 3.6** is from 2020, with `MD5Token` and `FD` in `jgroups.xml` (step S6c).
* **Deserialization.** Keys are Java serialized between nodes that authenticate (`AUTH`) and
  encrypt (`ASYM_ENCRYPT`), as today. The filter is new and narrows what a node reads.

## The other cache topics

* `refactor/cache-api` (S3) moves the remaining Ehcache 2 callers onto Spring's `Cache` API and
  adds interfaces for per-entry expiry, tags and statistics. `InvalidatingCache` gets them in S6b
  (step 2). This branch doesn't edit any file S3 moves. It edits `settings.gradle`,
  `gradle.properties` (one line each) and `uPortal-security-permissions/build.gradle` (one test
  dependency), where a merge conflict would be small.
* `feat/l2-regions` (S2) renames the default query and timestamps regions and fills the missing
  ones in `ehcache.xml`. The region list for `InvalidatingCacheManager` starts from that result.
  Until then the region factory falls back to the old default names. This branch leaves
  `ehcache.xml` and `cacheContext.xml` as they are.
* S2, S3 and this branch come together in S4, the one region list, and in S6b, which wires the manager and the region
  factory into `cacheContext.xml` and the persistence contexts.

## Proposed LOG rows

* `MOD-I519` | Caching | The uPortal cache invalidation channel (P4-3 option (d), MOD-D56) exists
  as `uPortal-utils-cache`, with a Caffeine `CacheManager` and a Hibernate region factory, not yet
  used by the portal. Its tests prove G1 to G4, G7 and G8 on two and three JGroups nodes in one
  JVM, and the decision marker over it. | Open, for S6b (`notes/cache-invalidation-channel.md`). |
* `MOD-I520` | Caching | Hibernate's timestamps regions can't use a removal-only mode: a removed
  timestamp counts as no change, so a cached query result on another node looks current. The
  channel's `COPY` mode copies every put. `HibernateRegionClusterTest` shows the stale query with
  a `LOCAL` timestamps region, as `PortalDb` has today, and the fresh one with `COPY`. | Open,
  for the region list (S4) and S6b, with the fix for Ehcache on `feat/l2-regions`. |
