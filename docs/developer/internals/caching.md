# Caching

How uPortal's caches work, for maintainers who add a cache, change one, or map a cached entity. To
change a cache on a site, see [Change a cache](../../UPGRADING-6.0.md#change-a-cache).

## Overview

[Caffeine](https://github.com/ben-manes/caffeine) keeps every cache in memory. The servers of a
cluster send each other their removals over a channel of uPortal's own, through the database or on
JGroups. uPortal's classes look a cache up in Spring's `CacheManager`, and Hibernate's second-level
cache uses the same caches.

| Part | Where |
| --- | --- |
| The list of all caches, with the settings explained in its header | `cache-regions.properties` in `uPortal-webapp` |
| Reads the list and merges a site's `org.apereo.portal.cache.region.<name>` properties over it | `CacheRegionList` |
| Builds the `cacheManager` bean of `cacheContext.xml` | `PortalCacheManagerFactoryBean` |
| The Spring cache manager and its caches | `InvalidatingCacheManager`, `InvalidatingCache` |
| Sends and applies the removals | `InvalidationChannel`, with `DatabaseInvalidationTransport` (the default) or `JGroupsInvalidationTransport` |
| Puts Hibernate's regions on these caches, for `PortalDb` and `AggrEventsDb` | `InvalidatingRegionFactory` |

The manager, the channel and the region factory are in the module `uPortal-utils-cache`. The factory
bean and helpers such as `CacheLookup` are in `uPortal-utils-core`.

## The invalidation channel

`cluster` in the list says what a cache sends. It maps to `ReplicationMode`.

| `cluster=` | Sent to the other servers | Used for |
| --- | --- | --- |
| `local` | nothing | data that only this server needs, and all `.Query` regions |
| `removals` | removals and clears | answers that each server computes, such as permission decisions |
| `invalidate` | the same, and a removal for each put that replaced an entry | most cached entities |
| `copy` | removals, clears and every put with its value | Hibernate's table timestamps, ended sign-ins and removed users |

The rest of the portal, the [permission decisions](permission-decisions.md) above all, depends on
these properties:

* A put of a new key stays on its server, except in a `copy` cache.
* A removal is sent also when this server doesn't have the key, because another one may.
* All caches of a server share one queue and one sender thread. The other servers apply its removals
  in the order they were made, across caches.
* A writer never waits for the network. The queue holds 10,000 entries. When it is full, or a send
  fails, one clear of every cache replaces what was pending or lost.
* A lost message is noticed. Each batch has the sender's id, new at each start, and a sequence
  number. A receiver that sees a gap empties its caches, and so does one that can't read a batch.
* After a split of a JGroups cluster heals, each server empties its caches.
  `org.apereo.portal.cache.clearCachesOnMerge=false` turns this off. The database transport has [rules of
  its own](#the-database-transport).

"Empties its caches" always leaves out those with `keep-on-clear-all`. A removal that can't be
applied empties its cache. In a `copy` cache it empties all of them, because Hibernate takes a
missing timestamp as "this table hasn't changed".

A server that can't join the cluster doesn't start.

### The database transport

`DatabaseInvalidationTransport` is the default. `ClusterStalenessTest` measures how long a server
serves an old value with it.

* `UP_CACHE_SERVER` has a row for each server, with the number of its newest batch and a heartbeat.
  `UP_CACHE_BATCH` has the batches. A sender writes both in one transaction.
* A server polls the first table, and reads the batches of a server whose number has moved. Each
  server counts its own batches. A reader then misses none when two transactions overlap.
* The rows hold counters and not times. A server counts another one as stopped when it has seen no
  change of its row for a minute by its own clock.
* A server empties its caches when a batch is missing, when its own row was deleted, and when another
  server stops without the mark of an orderly end. It also does when it couldn't read for half a
  minute, and once more when only the batches were unreadable and it can read them again.
* The heartbeat is -1 after an orderly end, and -2 when a server ended before it had sent all.
* A server that can read and not write stays ready, and logs a warning. The others empty their caches
  once, a minute after its last heartbeat.
* These cases use `batchesMissed()` of the receiver, which `clearCachesOnMerge=false` doesn't turn
  off.

Keep these when you change it:

* The thread that reads never writes, and the heartbeat has a thread of its own. A server that hangs
  in a transaction keeps its locks, and what waits for them must not stop the rest.
* The deletes for each server are in a transaction of their own, at `READ COMMITTED`. At the default level of MySQL and
  MariaDB, a delete also locks the gap where another server inserts.
* A starting server inserts its row without an update before it, for the same reason.
* SQL Server lets a read wait for a locked row unless the database has `READ_COMMITTED_SNAPSHOT` on.
  The reads use `READPAST` there, which leaves locked rows out. They also need `ROWLOCK`. In a large
  table SQL Server can otherwise read by page, and then waits for a page with a locked row.
* A second read with `NOLOCK` tells a locked row from a deleted one. It also finds a new server that
  has its row locked since its start. A third read finds the newest batch of a server whose row is
  locked. What a server sent before it hung then reaches the others. With the setting on, the first
  read has every row as last committed.

### The JGroups transport

`JGroupsInvalidationTransport` takes the place of the database with
`org.apereo.portal.cache.cluster.transport=jgroups`.

`properties/jgroups.xml` is the stack `tcp.xml` of JGroups 5 with these changes:

* `TCP` uses TLS, and each side needs the key that the servers share. The stack
  has no `AUTH` and no `ENCRYPT` protocol.
* `TCP` reports a server whose connection ends (`enable_suspect_events`), so there is no `FD_SOCK2` and
  no second port.
* When servers connect to each other at once, they keep one connection and close the other. Each can then
  take the other for gone. `RepeatingVerifySuspect` is `VERIFY_SUSPECT2`, but it asks such a server more
  than once, because one question can be lost with the connection. The cluster could then remove a server
  that was running, until a merge brought it back. Its timeout is longer than `sock_conn_timeout`, because
  a server can be silent for that long while it waits for a connection.
* The servers find each other with `AnnouncingJdbcPing` in the table `UP_JGROUPS_SERVER`, without
  multicast. It is `JDBC_PING2` with two changes for servers that start together. It waits half a second
  between writing a server's row and reading the others', and it writes at `READ COMMITTED`. At the
  default level of MySQL, servers that started together ran into deadlocks, and often formed two
  clusters.
* `MERGE3` looks for other parts of the cluster more often, because parts don't get each other's
  removals.
* `GMS` waits 1 second for an answer to a join, and gives up after about 8.

The number of a batch shows that an earlier one was lost, but nothing comes after the last one. So a
server that ends sends an empty message at the very end, and `RSVP` lets it wait until the others have
it, for up to 5 seconds. When it leaves the view and that message hasn't
arrived, `JGroupsInvalidationTransport` reports `batchesMissed()`, and the others empty their caches. They
also do it when a split takes a server away.

When JGroups can't find the keystore or read the table, it starts all the same, and the server runs alone.
`JGroupsInvalidationTransport` stops the start in both cases. `JGroupsStackTest` checks that, the port,
and that servers that start together form one cluster. It runs on each database.

### Rejected alternatives

* Ehcache 3 was rejected because it clusters only through a Terracotta server.
* Infinispan was rejected after a reading of 14.0.35. Its asynchronous invalidations have no order,
  and its synchronous ones make a writer wait for the other servers, 15 seconds by default. A plain
  put removes the key on the other servers. Its JCache `removeAll()`, which Spring's
  `JCacheCache.clear()` calls, clears only the keys that are in this server's own cache.
* JCache as the API was rejected because it doesn't report evictions, and the portal logs a cache
  that is too small.

Both are behind the interface `InvalidationTransport`. A transport has to deliver each server's
batches in order, and report when servers can reach each other again or batches may be lost.

## Hibernate's regions

Hibernate names the regions, and each one needs a line in the list:

| Region of | Name |
| --- | --- |
| an entity | the class |
| a collection | `<class>.<property>`, with the class that declares the property |
| a natural id | the name in `@NaturalIdCache`, by custom `<class>-NaturalId` |
| a query from `BaseJpaDao.createCachedQuery` | `<class of the first root>.Query` |

* Regions of the aggregation unit start with `AggrEvents.`, which comes from
  `hibernate.cache.region_prefix`. Write it in the list, never in the code.
* Subclasses in one table use the region of the root entity. An embeddable has no region.
* The portal doesn't start without a region of an entity, a collection or a natural id. Hibernate
  builds a query region when the query first runs. If that region is missing, the query fails.

### Query results and table timestamps

Hibernate stores the time of the last change of each table in `default-update-timestamps-region`. It
uses a cached query result only if the session that made it started after the last change of each
table in the query. For that reason both timestamps regions are `copy`, have no `ttl`, and are kept
when the caches are emptied.

For each change Hibernate writes two times: a mark 60 seconds ahead before the change, and the
current time after the commit. `TimestampsStorageAccess` keeps the mark on its own server and sends
only the second one. The receiver stores the time of arrival by its own clock. The clocks of two
servers are never compared. When the mark was copied too, a second server in a test ran one query
about 2,200 times in the 60 seconds after a change before it used its query cache again.

The `.Query` regions are `local` for two reasons. The copied timestamps already say that a result is
old, and the key of a cached query can hold a Hibernate type that can't be serialized.

One gap is left. A server that stops between its commit and the message leaves old query results on
the others until the table changes again or the result expires.

### Which concurrency strategy to use

Use `READ_WRITE` for every cached collection, and for a new cached entity that can change.
`READ_ONLY` is right for one that never changes.

`NONSTRICT_READ_WRITE` only evicts the entry after the commit. A request that read the rows before
the commit can put the old state back after that. The entry then stays until a query reads the row
again or it expires, up to six hours later for portlet types. Such an entry shows old values and
makes the next save fail with an optimistic lock error. A collection is worse: the cache has only
the ids of its elements, and the id of a deleted row makes every load of the owner fail.

`READ_WRITE` puts a lock into the cache before a change, and refuses a load that is older than the
change. In `CachedCollectionRaceTest`, every collection with `NONSTRICT_READ_WRITE` kept removed
elements, and none did with `READ_WRITE`.

Its locks don't make a page measurably slower. The median times of a guest page and of a sign-in, also with
8 sign-ins at once, were the same with both strategies on HSQLDB.

`READ_WRITE` has some limits:

* A change that is rolled back leaves its lock. The row is read from the database until the lock
  times out after 60 seconds.
* It works within one server. A reader on another server can still store what it read before the
  commit. `StaleCollectionReloadIntegrator` repairs this for
  `PortletDefinitionImpl.lifecycleEntries` only: it evicts a lifecycle with the id of a deleted row
  and reads it again once.
* A reader that loaded between two quick changes can still store the state between them.
* A bulk delete, such as the one of expired portlet cookies, only clears the region.

15 entity classes still have `NONSTRICT_READ_WRITE` and can keep an old value this way. The
subclasses of `Evaluator` inherit it. Imports and admins change most of these entities.
Change one together with a race test (see [Tests](#tests)).

### Keep minimal puts off

Keep `hibernate.cache.use_minimal_puts` off. Since Hibernate 7, a load with this setting doesn't
replace the lock of an earlier change in a `READ_WRITE` region when the entry has no version. The
entry then stays out of the cache until the lock is evicted or expires, and every request reads it
from the database. `LoginAggregationCacheTest` checks this with the names of the people who signed
in during an interval.

Without the setting, a load also replaces an entry of a `NONSTRICT_READ_WRITE` or `READ_ONLY`
region, as it did in Hibernate 6.6. This has two effects:

* A late load can put an old state in place of a newer one, and a later load can repair an old one.
* In a cluster, each entry that a query reads again sends a removal, and the other servers then read
  it from the database once. In a test with two servers, each repeated query for 20 messages sent 20
  removals, and none with the setting on.

## Add a cache

1. Add a line to `cache-regions.properties`, with a comment that says what is in it and how many
   entries to expect. A cache that is too small costs messages as well as reads in a cluster: with
   `size=1` on the caches, ten page loads sent 1,019 removals, and with the sizes of the list none.
2. Look it up with `CacheLookup.requireCache(cacheManager, NAME)`, so that a missing cache stops the
   portal at startup. `CacheFactory` is deprecated, and it gives an unknown name a default cache
   with only a warning.
3. Add the cache with its mode to `cluster-cache-modes.txt`, the list of
   `ClusterCacheInvalidationTest`. It is kept apart so that a mode changes only on purpose.
4. If the cache isn't `local`:
   * Its keys must be `Serializable`, and their classes must be in
     `InvalidationChannel.DEFAULT_KEY_FILTER`. Add a sample key to `PortalCacheKeys`.
   * If it is `tagged`, list the types of its tags, as in `tagged=username`. Without them each purge
     by tag, such as the one of each closed entity manager, would go to every server. The portal
     doesn't start without the types.
5. If its answers depend on a source of groups or attributes that can fail, use `SourceAwareCache`
   and add a second cache with the suffix `.incomplete`. See [User and group
   sources](user-and-group-sources.md).

For a cached entity, do steps 1 and 3 for each of its regions. `HibernateCacheRegionsTest` makes the
sample keys itself. An id class of your own has to be in the key filter.

## Portlet output

`PortletCacheControlServiceImpl` caches what portlets render. The key of private output has the
session id, so the same user in a second session gets a new render. The key of public output has the
locale.

The output's own expiration time decides whether it is replayed. The time that an entry stays in
memory is a separate matter. An entry gets its own time to live only when the expiration time is
shorter than the cache's `ttl`, and the output caches have only a `tti` (300 seconds for private
output, 600 for public). So by default no entry gets one, and output stays until it is idle or
evicted. A site that adds a `ttl` to one of these caches turns the rule on. An `ETag` doesn't keep
output past that `ttl`.

## Tests

| Test | What it checks |
| --- | --- |
| `InvalidationClusterTest`, `InvalidationChannelTest` | The channel's properties above, the first with two or three JGroups nodes in one JVM |
| `DatabaseInvalidationTransportTest` | The database transport, also with servers that crash or hang. The DB integration workflow runs it on each database |
| `HibernateRegionClusterTest` | Hibernate on two such nodes |
| `ClusterCacheInvalidationTest` | The mode of each cache, and what each mode does |
| `CacheConfigurationCoverageTest` | Each cache name in the main sources is in the list |
| `HibernateCacheRegionsTest` | Each region is in the list, and another server accepts the keys of each cache that sends |
| `ReplicatedKeySerializationTest` | The keys of Hibernate's regions that send can be serialized |
| `TimestampsReplicationTest` | Late and early timestamps on two servers |
| `CachedCollectionRaceTest` | No cached collection keeps a removed element. It takes the collections from the mappings, so a new one is covered |
| `PortletCacheControlServiceImplTest`, `PortletCacheControlServiceExpiryTest` | Portlet output |

To test an entity for old entries, use `org.apereo.portal.test.CacheRace` with
`jpaPortalCacheRaceTestContext.xml`. It pauses a reader between its read and its put into the cache,
lets a writer commit, and lets the reader go on. `LocalAccountCacheRaceTest` is an example. For a
collection the pause can come too early, because Hibernate caches a collection only after it read
all of its rows. `CachedCollectionRaceTest` pauses after each query for that reason.

`TwoLinkedServers` gives a test two servers with the portal's caches and delivers the messages one
at a time. To show that something wasn't sent, send the removal of another key after it and wait for
that one, as `InvalidationClusterTest` does. A sleep isn't enough.

uPortal-start runs [checks with two real
servers](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/cluster-tests.md).

## Traps

* **A load that fails doesn't send a removal.** `Cache.get(key, loader)` doesn't store anything when the loader
  throws, and the other servers keep their old entry. If they have to drop it, call `evict(key)`
  afterwards, as `FragmentActivator.getUserView` does.
* **A refused key is slow and not wrong.** The receiver empties the whole cache and logs a warning.
  Hibernate's key classes are in the filter by name, so check it with `HibernateCacheRegionsTest`
  when Hibernate is upgraded. The key of a natural id has a `Serializable[]`, so
  `java.io.Serializable` has to stay in the filter.
* **`HibernateCacheRegionsTest` finds cached queries by their source.** It looks for
  `.from(X.class)` in the DAOs that call `createCachedQuery`. It doesn't find a query whose root is
  written in another way. `CacheConfigurationCoverageTest` also works with patterns on the source.
* **`size=0` is an error.** Write `size=unlimited` for no limit.
* **The tests of the DAOs run without the second-level cache.** A fault that needs it doesn't show
  there. Use `jpaAggrEventsCacheTestContext.xml` for the statistics, as `MappingCreationRaceTest`
  does.
* **Hibernate caches the natural id of a new `READ_ONLY` entity before the insert has run.**
  `InvalidatingRegionFactory` leaves that out. Otherwise, other sessions find the id of a row that
  never exists when the insert fails.
* **Each lock of Hibernate sends a removal**, also when it replaced nothing here
  (`InvalidatingStorageAccess`). Without it a late removal could take a lock away, and another
  server would keep the old row.
* **Cluster locks compare stored times.** They are rows in `UP_MUTEX`. In MySQL and MariaDB a plain
  `datetime` column holds whole seconds, so keep `ClusterLockDao.abandonedLockAge` (60 seconds by
  default) well above one second, in tests too. Otherwise a new lock can look abandoned at once.
  It also has to be longer than the largest difference between the clocks of the servers.
