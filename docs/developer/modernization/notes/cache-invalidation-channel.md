<!-- markdownlint-disable -->

# Cache invalidation channel (P4-3 step S6, option (d))

Branch `feat/cache-invalidation-channel` in uPortal, from `feat/uportal-6` at `f3c9d7873`. The
owner chose option (d) of `notes/p4-3-plan.md` (MOD-D56): Caffeine as the local store, with an
invalidation channel that uPortal owns between the nodes of a cluster. This branch builds the
channel, a Caffeine `CacheManager` built from a region list and a Hibernate region factory, and
proves the guarantees with tests. Nothing in the portal uses them yet: no Spring context, property
or `ehcache.xml` changes.

## Report

Status: design written, build in progress. The report replaces this paragraph when the work is
done.

## Design

### Where the code goes

A new module, `uPortal-utils:uPortal-utils-cache`, with two packages:

* `org.apereo.portal.cache.invalidation`: the message, the transport interface, the JGroups
  transport, the publisher and receiver (`InvalidationChannel`), and the Caffeine `CacheManager`.
* `org.apereo.portal.cache.hibernate`: a region factory on Hibernate 5.6's `RegionFactoryTemplate`
  over the same caches.

Both are `@NullMarked`. The module depends on Spring (`spring-context`), Caffeine, JGroups 3.6
and hibernate-core. No other module depends on it yet, apart from one test in
`uPortal-security-permissions` (the decision race, below).

### Region list

Each cache is a `CacheRegion`: name, maximum size, time to live, time to idle, whether entries
may carry their own expiry, and a replication mode:

| Mode | Sent to the other nodes | Today's `ehcache.xml` equivalent |
| --- | --- | --- |
| `LOCAL` | nothing | no replicator |
| `REMOVALS` | removals and clears | `replicatePuts=false, replicateUpdates=false` (`PRINCIPAL_HAS_PERMISSION`, `HAS_UNBLOCKED_GRANT`) |
| `INVALIDATE` | removals, clears, and a removal for each put that replaced an entry | `replicatePuts=false, replicateUpdates=true, replicateUpdatesViaCopy=false` (most caches) |

A put of a new key never leaves the node (G1). The one cache that copies today, the aggregation
timestamps region, has no mode here: see S6b and question Q5 of the plan.

The regions are built in code from the list, so Hibernate's `##NaturalId` names never reach a
Caffeine configuration file (`spike-jakarta56.md`). This branch takes the list as Java objects.
Where the list comes from (S4 `-cache-regions`) and how a site overrides it are S6b's.

### Message

One JGroups message carries a batch:

| Field | Type | Meaning |
| --- | --- | --- |
| version | byte | format version, 1. A receiver drops a batch with another version and empties its caches |
| origin | UUID | the sending channel. A new one each time a node starts |
| sequence | long | 1, 2, 3, ... per origin |
| entries | list | each entry: kind (`REMOVE`, `CLEAR`, `CLEAR_ALL`), region name, and for `REMOVE` the key |

Keys are written with Java serialization, as ehcache-jgroups does today. The receiver reads them
through an `ObjectInputFilter` that accepts `java.*`, `org.apereo.portal.*`, `org.hibernate.*` and
Spring's `SimpleKey`, and can be widened by a site. A key that can't be serialized becomes a
`CLEAR` of its region, so a removal is never lost.

### Ordering and delivery

* One channel carries every region, and one thread sends from one queue. A node's removals reach
  each other node in the order they were made, across regions (G2).
* JGroups `NAKACK2` delivers each sender's messages reliably and in sequence order inside a view.
* The writer removes or clears its own copy, puts the entry on the queue and returns. It never
  waits for the network or another node (G8). The queue is bounded (10000 entries by default).
  When it is full, the pending entries are replaced by one `CLEAR_ALL`, which empties every
  replicated region on the receivers. That is never wrong, only slower.
* A removal is sent whether or not the key was in the local cache (G3). A clear empties the
  region on every node (G4), on the receiver with Caffeine's `invalidateAll()`, which removes
  everything at once from the reader's point of view per key. G5 (MOD-I405) is S5's and isn't
  needed here.
* `putIfAbsent` works, because nothing refuses it any more (G6 goes, MOD-I404).

### Loss, late join, restart, split and merge

* **Gap.** The receiver remembers the last sequence per origin. A batch that skips a number means
  something was lost: the receiver empties every replicated region and logs it. A repeated
  number is dropped. This protects a transport that is less strict than JGroups.
* **Late join and restart.** A node that starts has empty caches, so it hasn't missed anything
  that matters. A restarted node has a new origin, and the others start counting it again.
* **Split.** While the cluster is split, each side sends only to its own members, as today.
* **Merge.** On a `MergeView` the channel empties every replicated region on this node, on its
  own thread, apart from excluded regions (G7). The channel sees the view itself, as the JGroups
  receiver of its own `JChannel`, so it doesn't need `MergeViewNotifier`. `MergeViewNotifier`
  and `MergeViewCacheClearer` stay for Ehcache until S6b.
* **Lost member.** When a member leaves the view while it may still run (suspected, not a clean
  leave), the others can't know what it sent. A view without that member isn't enough reason to
  clear, because the merge does it when it comes back. A member that comes back with a new origin
  started empty.

### Transport

```java
public interface InvalidationTransport extends AutoCloseable {
    void start(Receiver receiver) throws Exception;
    void send(byte[] batch) throws Exception;   // called only from the channel's sender thread
    interface Receiver {
        void receive(byte[] batch);
        void membersMerged();                    // a split healed: anything may have been missed
    }
}
```

`JGroupsInvalidationTransport` opens its own `JChannel` from a JGroups configuration
(`properties/jgroups.xml` in the portal, so `JDBC_PING`, `AUTH` and `ASYM_ENCRYPT` apply as
today) under its own cluster name, `uPortal-cache-invalidation`. Until S6b removes ehcache-jgroups,
the Ehcache channel and this one would be two channels on the same stack, so the port and the
`JDBC_PING` table must be shared or split: see S6b. Another transport, such as ZooKeeper, only has
to deliver each sender's batches to the others and report a merge or a gap.

### Spring caches and Hibernate regions

* `InvalidatingCacheManager implements CacheManager` builds one Caffeine cache per region and
  wraps it in `InvalidatingCache extends AbstractValueAdaptingCache`. `evict`, `evictIfPresent`,
  `clear` and `invalidate` publish. `put` publishes a removal when it replaced an entry and the
  region is `INVALIDATE`. Received entries are applied to the Caffeine cache directly and are
  never sent on.
* `InvalidatingRegionFactory extends RegionFactoryTemplate` takes the same manager. Each
  Hibernate region (entity, collection, natural id, query results, timestamps) is a cache of the
  manager, so a merge clears them with the rest, and `MergeViewCacheClearer`'s excluded timestamps
  regions are excluded here too. `releaseFromUse` doesn't close the shared manager.

### Expiry, eviction notices and statistics

* Time to live and time to idle map to `expireAfterWrite` and `expireAfterAccess`, both allowed
  together (the 15 caches with both). A region with per-entry expiry uses a Caffeine `Expiry`, and
  `InvalidatingCache.put(key, value, Duration)` sets it (portlet output caches and Soffit).
* Evictions for size reach an `EvictionListener` set on the region, from Caffeine's
  `RemovalCause.SIZE` (`InsufficientSizeCacheEventListener`, MOD-D43). Expiry and explicit
  removals don't call it.
* `recordStats()` is on for every region. `InvalidatingCacheManager.statistics(name)` gives hits,
  misses, evictions and the estimated size for the Cache Manager portlet.

### What a site configures (after S6b)

* `org.apereo.portal.cache.cluster.enabled` (true or false) in place of the choice between
  `ehcache.xml` and `ehcache-no-jgroups.xml`.
* `jgroups.xml` as today, and the JGroups properties it already reads.
* Size and expiry overrides per cache from the region list (plan Q4).
* `org.apereo.portal.cache.clearCachesOnMerge` as today.

### Guarantees and the tests that prove them

The cluster tests run two or three nodes in one JVM, each with its own `JChannel` over JGroups'
`SHARED_LOOPBACK` transport (`InvalidationClusterTest`).

| ID | Guarantee | Test |
| --- | --- | --- |
| G1 | Puts stay local | `aPutOfANewKeyStaysOnItsNode` |
| G1 | A put that replaces an entry removes it elsewhere (`INVALIDATE`), and not in `REMOVALS` | `aPutThatReplacesAnEntryRemovesItOnTheOtherNodes`, `aRemovalsOnlyRegionKeepsReplacingPutsLocal` |
| G2 | Removals reach another node in order, across regions | `removalsArriveInTheOrderTheyWereMade` |
| G2 | A removal on A is applied on B before a later put on B, which is then read | `aRemovalOnAIsAppliedOnBBeforeALaterPutOnB` |
| G3 | A removal for an absent key still reaches B | `aRemovalOfAKeyTheSenderDoesNotHoldStillReachesTheOthers` |
| G4 | A clear reaches every node | `aClearEmptiesTheRegionOnEveryNode` |
| G7 | A split then merge clears, and a removal sent during the split is lost until then | `aMergeAfterASplitEmptiesTheCaches` |
| G8 | A writer never waits for a slow receiver, and an overflowing queue becomes a clear | `aWriterIsNotBlockedByASlowReceiver` |
| | A gap in the sequence empties the caches | `InvalidationChannelTest.aGapInTheSequenceEmptiesTheReplicatedRegions` |
| | The decision race guard holds over the channel | `DecisionCacheMarkerChannelTest` (security-permissions) |

Each fault is placed between two state changes and the test checks that it landed there: the
split test checks that node B still holds the old entry just before the merge, and the slow
receiver test checks that node B applied the first batch and is held on the second.

## Where this meets the other cache topics

* `refactor/cache-api` (S3) moves the remaining Ehcache 2 callers onto Spring's `Cache` API and
  adds interfaces for per-entry expiry, tags and statistics. `InvalidatingCache` should implement
  those interfaces in S6b. This branch doesn't edit any file that S3 moves.
* `feat/l2-regions` (S2) renames the default query and timestamps regions and fills the missing
  ones in `ehcache.xml`. The region list that S6b feeds to `InvalidatingCacheManager` starts from
  that result. This branch doesn't edit `ehcache.xml` or `cacheContext.xml`.
* The three meet in S4 (`-cache-regions`), the one region list, and in S6b, which wires the
  manager and the region factory into `cacheContext.xml` and `persistenceContext.xml`.

## Proposed LOG rows

None yet.
