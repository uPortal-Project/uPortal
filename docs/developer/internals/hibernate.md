# Hibernate in uPortal

This page is for maintainers who write entities or DAOs, or who raise the version of Hibernate.
uPortal uses Hibernate ORM 7.4 with JPA annotations. The page has the rules that the code alone
doesn't show, the places where uPortal changes Hibernate's behavior, and the tests that check both.

The tables are in [The database schema of 6.0](database-schema.md), dates in [Dates and
times](java-time.md). [The upgrade guide](../../UPGRADING-6.0.md#hibernate-74) lists what changes
for a site's own code.

## Where uPortal changes Hibernate

| Class | What it does |
| --- | --- |
| `PortalDialectResolver` and the dialects in `uPortal-hibernate7-dialects` | Column types and keys of the 6.0 schema, for the minimum version of each database |
| `PortalImplicitNamingStrategy`, `KeyNames` | Readable key names. Hibernate doesn't tell the naming strategy the columns of a natural id, so `KeyNames` names those keys afterwards |
| `MetadataSchemaTool` | The DDL of `dataInit`, also for `tables.xml` |
| `StaleCollectionReloadIntegrator` | Reads the lifecycle of a portlet again if its cached ids are of rows that are gone. It looks before Hibernate fills the collection, because Hibernate can't read a collection again after a failure |
| `ElementCollectionDeleteIntegrator` | Deletes the rows of an element collection that loaded as empty. Oracle stores `''` as NULL, Hibernate skips NULL elements, and the delete of the owner then failed |
| `InvalidatingRegionFactory` | The second-level cache |
| `ReleasingHibernateJpaDialect`, `IsolationRestoringDataSource`, `ReadingTransactionCoordinatorBuilder` | When a session gives its [database connection](#database-connections) back |
| Converters in `org.apereo.portal.dao.usertype` | Column values that Hibernate would store or read another way |

The settings in `hibernate.properties` explain themselves there.
`hibernate.criteria.copy_tree=false` keeps the plans of Criteria queries in the cache, which works
because the DAOs keep each query in a field.

MariaDB has a dialect of its own. With MySQL's, Hibernate puts the subquery of a delete into another
subquery. MariaDB then doesn't find the columns of the outer table, and the purge of expired cookies
fails.

`uPortal-hibernate3-dialects` and `uPortal-hibernate4-dialects` are for portlets that bring their
own old Hibernate. The portal doesn't use them.

## Database connections

A session of `PortalDb` gives its connection back after each transaction, and after each read outside
of one (`DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION`). So the session of a request doesn't keep a
connection while the portlets render, and other code of its thread can use JDBC without a second one. Each
portlet runs on a thread with a session of its own, so portlets that read at the same moment use one
connection each. These classes make this work:

* `ReleasingHibernateJpaDialect` prepares the connection at the start of a transaction. Spring's own
  dialect refuses an isolation level when the session doesn't hold a connection.
* `IsolationRestoringDataSource` restores the connection when Hibernate closes it, and rolls back a
  transaction that a failed commit left open.
* `ReadingTransactionCoordinatorBuilder` keeps the connection while a query still reads its rows.
  Otherwise a lazy load between two rows closes the results. Hibernate logs the warning HHH008193 at
  each start because of it.

Rules for code that uses `PortalDb`:

* Don't call code that needs another connection while you hold one, as in a `ConnectionCallback`.
  When as many requests as the pool has connections do that, all of them wait for each other.
* A transaction inside another one (`REQUIRES_NEW`) needs a second connection. The counter for ids
  does that when it takes its next block, and so does the next structure id of a layout.
* A `find` by natural id through Hibernate's `Session` keeps the connection. `loadAndRelease` of
  `BaseJpaDao` gives it back.
* Read the results of a query to the end before a transaction ends on the same session, or start the
  transaction first. The end of a transaction closes them. MariaDB hides this mistake,
  because its driver has all rows in memory.
* Close a `getResultStream`. An open one keeps the connection.

## Rules for entities

* **Constructor.** The constructor without arguments must not be private, or Hibernate can't build a
  proxy (`EntityConstructorsTest`).
* **`equals` and `hashCode`** must not read a collection of the entity. Hibernate puts the object in
  a set while it still loads it, and can then cache the collection as empty.
* **New objects.** An id or version that looks stored makes `persist` fail. Give a new object the
  values that the constructor without arguments sets, as `ClusterMutex` and `Evaluator` do.
* **References.** In a query, use the stored entity or `getReference`, never a second object with
  the same id. `JpaMarketplaceRatingDao` shows it.
* **Cascades.** `persist` with a cascade to a detached entity throws an `EntityExistsException`.
  Hibernate also follows a cascade inside an embedded id, so `MarketplaceRatingPK` has none.
* **Order.** End each `@OrderBy` and each sorted query with a unique column, because databases
  return ties in different orders. The round trip test fails if an `@OrderBy` leaves elements tied.
* **Ordered lists of strings.** Hibernate leaves out NULL at the end of a list when it reads it.
  Store values that can be empty with `NullSafeStringColumnConverter`, which puts a `_` in front, so
  Oracle doesn't turn them into NULL. On a map, add it for the key and the value.
* **Locales.** Use `LocaleColumnConverter`. Hibernate refuses to read a locale whose variant has
  fewer than five characters, such as `no_NO_NY`.

## Rules for DAOs

* **No cache of portlet entities for a request.** Portlets save on threads of their own. The thread of
  the request would keep the entity from before the save, and storing an entity without preferences
  deletes the saved ones.
* **Natural ids.** Use `createNaturalIdQuery` of `BaseJpaDao`. Hibernate's own `find` with
  `KeyType.NATURAL` ignores the read-only default of the session, so a cached entity could be
  changed in a read-only transaction (`NaturalIdReadOnlyTest`).
* **Merge.** `merge` throws an `OptimisticLockException` if the row of a detached entity is gone. In
  a request nothing is detached, because a filter keeps the entity manager open. Portlet threads and
  scheduled jobs such as `PortletMaintenanceScheduler` can meet it.
  `JpaPortletEntityDao.deletePortletEntity` looks for the row first.
* **Cached queries with a converted parameter.** The key of such a query can't be serialized, so its
  `.Query` region must be `cluster=local` in `cache-regions.properties`.
  `ReplicatedKeySerializationTest` checks the replicated regions.
* **Plain JDBC code** doesn't get Hibernate's time zone or converters. `RDBMEntityLockStore`,
  `RDBMPermissionImpl` and `RDBMUserLayoutStore` write dates and times in the JVM's zone.

### Read a whole list while others delete

A cached query for entities throws an `EntityNotFoundException` in two cases: a row is deleted
between the query and the read of its collections, or the cached result still has a row that another
server deleted.

`JpaPortletDefinitionDao.getPortletDefinitions` avoids both. Its cached query reads only ids, and
`Session.findMultiple` loads the definitions, with null for one that is gone. It needs two things:

* `SessionCheckMode.ENABLED`. Otherwise Hibernate makes a second object of a definition that the
  session has already, and the next flush fails with "Found shared references to a collection".
* One entity manager for the whole method (`@OpenEntityManager`).

With 500 portlets on HSQLDB and empty caches this takes 131 statements. A query for the entities
took 502, and a `find` for each one 1001. The second read takes none.
`PortletDefinitionDeleteRaceTest` stops the reader inside Hibernate until the delete is committed,
so it doesn't depend on timing.

`searchForPortlets` and the reads by name still query for the entities, so a delete at the same
moment can make them fail.

### Search text with LIKE

`searchForPortlets(term, SearchMatch)` finds the same portlets on every database, apart from
accents, which MySQL and MariaDB ignore. Copy its approach for another search:

* Compare `upper()` of both sides for a search that ignores case.
* Escape only `%`, `_` and the escape character `!`. HSQLDB and Oracle refuse an escape character
  before any other character. On SQL Server escape `[` too, because it starts a character class
  there.
* For an exact match, compare again in Java (`exactMatches`). The collations of MySQL, MariaDB and
  SQL Server ignore case.

## Tests

| Test in `uPortal-webapp` | What it pins |
| --- | --- |
| `PersistenceUnitDdlTest` | The DDL for each database, without a server |
| `EffectiveMappingGoldenTest` | The caches and id generators that Hibernate builds from the annotations. It doesn't record the converters of map keys, which `StringColumnTypesTest` covers |
| `EntityRoundTripGoldenTest` | Each entity with edge values, stored and read again, in three time zones |
| `DaoQueryGoldenTest` | The result of each query of the portal's DAOs |
| `CachedQueryStatesTest` | Cached queries return whole collections, for each content of the caches and the session |
| `ParallelIdAllocationTest` | Id allocation by parallel threads |
| `ConnectionHandlingTest` | When a session gives its connection back, and that JDBC code joins a transaction |
| `EntitiesWhileReadTest` | Each entity can be read outside a transaction while a query reads its rows |

[Golden tests](testing.md#golden-tests) says how to record the golden files again.

The `DB integration` workflow runs these tests on the five servers. Known differences between
databases are in `VendorDifferences` and `QueryVendorDifferences`. The tests need 1 GB of heap. With
512 MB they spent 100 seconds in full garbage collections.

## Raise the version

1. Change the version and run the tests above. A difference in the DDL needs a fix in a dialect or
   an intended [schema change](database-schema.md#change-the-schema).
2. Run `ConnectionHandlingTest` and `EntitiesWhileReadTest`, because the classes for connections use
   Hibernate's SPI. `ReadingTransactionCoordinatorBuilder` is needed as long as Hibernate gives the
   connection back when it loads something between two rows of a query. For a proxy, Hibernate 6.6.59,
   7.3.13, 7.4.18 and 8.0.0.CR3 all do that. If `aProxyLoadedForARowFailsTheQueryWithoutTheGuard`
   fails after an update, check whether the class can go. A collection, a `find` and another query
   between two rows must work without it too.
3. Run `JavaTimeColumnStorageTest`, because a version can bind dates with another calendar. See
   [Dates and times](java-time.md#storage).
4. Look for renamed loggers. `logback.xml` turns off `org.hibernate.orm.jdbc.error` and
   `org.hibernate.orm.jdbc.warn`, and a new name would fill the log.
5. Start the `DB integration` workflow. A dialect can break one statement on one database.
6. In uPortal-start, run the database harness, the query budgets and the cluster test.
