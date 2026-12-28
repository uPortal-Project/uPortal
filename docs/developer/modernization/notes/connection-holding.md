# Connections that a request keeps while it needs another

A request thread kept one database connection and asked the pool for a second. When as many requests
as the pool has connections did that at once, all of them waited for each other until the pool gave
up after five seconds ("Pool empty"). This is the open MOD-I244, and what the review of landing 52
asked to measure.

## Causes and changes

| Where | What was held | Change |
| --- | --- | --- |
| Every request | `OpenEntityManagerInViewFilter` keeps an `EntityManager` open for the request, and Spring's `HibernateJpaVendorAdapter` tells Hibernate to keep the connection from the first query to the end. All JDBC code of the request took a second one, and portlets a third | Hibernate gives the connection back after each transaction, or after each read outside of one (`DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION`), for `PortalDb` |
| First sign-in | `getUserProfileByFname` kept one while it read the system user's profile, read the person's profiles, took an id and inserted the copy | One after the other |
| Layout load | The nodes were built, with a look at each portlet definition, while the rows' connection was open | The nodes are built after it |

Hibernate 7.4 gives the connection back by itself after a find by id, `findMultiple`, a query and a lazy load. It
does not after a find with `KeyType.NATURAL`, so that one goes through `BaseJpaDao.loadAndRelease`. A new DAO that
calls Hibernate's `Session` for such a find has to use it too. Hibernate 6.6 kept the connection after a load of
several ids as well.

Spring's dialect prepares and restores the connection of a transaction only if the connection is held. Without that it
refuses an isolation level, and doesn't mark the connection of a read-only transaction. The layout store, the
locale store, the counter and the cluster locks run in READ COMMITTED. `ReleasingHibernateJpaDialect`
prepares the connection at the start. `IsolationRestoringDataSource` restores it when Hibernate closes it, and
rolls back a transaction that a failed commit left open.

A transaction of its own within another one (`REQUIRES_NEW`) still needs a second connection. The counter that
hands out ids does that when it takes its next block inside a caller's transaction, and so does the next
structure id of a layout. The groups look up an entity type while they read a person's groups, once after a start
or after all caches are emptied. Both are as before.

### On the next Hibernate

This was written for Hibernate 6.6 and moved to 7.4.18, where `ConnectionHandlingTest` passes. It checks each case
above, and that JDBC code joins the transaction. The dialect and `loadAndRelease` use Hibernate's SPI:
`SessionImplementor`, `LogicalConnectionImplementor`, `TransactionCoordinatorBuilder` and `afterOperation`. Run that
test and `EntitiesWhileReadTest` first after an update.

### Loads while a query reads its rows

Outside a transaction, Hibernate gives the connection back after each load. If a query on the same session is still
reading its rows, that closes its results, and it fails at the next row: "Error advancing (next) ResultSet position".
Between two rows, a proxy, a lazy collection, `find`, `findMultiple` and another query all do that. While Hibernate
processes a row, as in a setter, a proxy does it and a lazy collection doesn't. Hibernate has a check for
that case in `AbstractPersistentCollection`, but not in `AbstractLazyInitializer`, which looks like a gap. A test
with plain Hibernate and H2 showed the same on 6.6.59, 7.3.13, 7.4.18 and 8.0.0.CR3. It isn't reported there yet.
`loadAndRelease` had the same fault.

`ReadingTransactionCoordinatorBuilder` adds the check for `PortalDb` (`hibernate.transaction.coordinator_class`).
Hibernate releases nothing while a transaction is in progress. A session with open statements now counts as that, and
keeps its connection until the query is done. This also means:

- If JPQL or SQL runs meanwhile, Hibernate writes changed entities first. It also accepts an `executeUpdate` or a
  query with a lock, which it refuses outside a transaction otherwise. This isn't a real transaction. The `PortalDb`
  pool doesn't set auto-commit, so its connections have the driver's default, which is on. Each of those statements
  then commits by itself and can't be rolled back. Finds and lazy loads don't write.
- After a `getResultStream` is closed, the connection goes back with the next load. A stream that is left open keeps
  it until the next transaction ends or the session closes. No DAO of `PortalDb` uses a stream.
- Hibernate logs the warning HHH008193 at each start, that overriding `hibernate.transaction.coordinator_class` is
  dangerous. It does so for any value. Its logger has other warnings too, so `logback.xml` doesn't hide it.

One case is left: a transaction that ends on the session while a query from before it still reads its rows. Its end
always gives the connection back, and the query fails (`aTransactionEndsAQueryFromBeforeIt`). On MariaDB it doesn't
fail. That driver has all rows in memory if no fetch size is set. It returns them even from closed results. Read such results to
the end first, or start the transaction before the query.

By reading Hibernate's code, a statement isn't closed if a `RuntimeException` is thrown while its parameters are bound.
The session then keeps its connection, and later queries write changed entities first, until a transaction or the
session ends. Nothing in the portal is known to cause that.

`EntitiesWhileReadTest` stores two of every mapped entity of `PortalDb` and reads them outside a transaction, as a list
and one by one, from the database and with the second-level and query caches filled, with and without the other entities as
proxies. Between two rows it calls `equals`, `hashCode` and `toString`. It does so with the class above and without it.
Without it, an entity that loads a proxy there fails the test. None does today, `PortletEntityImpl` and
`StylesheetUserPreferencesImpl` included, which use an association in `equals` and `hashCode`. The test covers the
queries `SELECT e FROM Entity e`, not each query of the DAOs.

Hibernate 7.4 loads proxies for each row itself if its log `org.hibernate.orm.mapping.natural_id` is at TRACE. The
tests of the web application log at TRACE, and `ReplicatedKeySerializationTest` failed that way before this change.

## Measured

PostgreSQL 18, the campus of `tests/db/gindex` at scale 0.01, 4 cores. A temporary interceptor in the
`PortalDb` pool wrote each connection that was taken and given back, with its thread. "Before" is
staging/landing-52 (uPortal d6a19c626e).

One page of a person who signed in before:

| | Before | After |
| --- | ---: | ---: |
| Connections held at once | 3 | 1 |

16 people for four minutes with a pool of 30:

| | Before | After |
| --- | ---: | ---: |
| Most connections in use at once | 25 | 12 |
| Taken by a thread that still had one | 4,853 of 13,762 | 4 of 25,706 |
| Time that request threads held connections, added up | 3,371 s | 220 s |
| Requests served | 4,203 | 4,653 |
| Response, median and 95th percentile | 390 and 4,600 ms | 346 and 4,167 ms |

A request now takes a connection more often, and holds it for 4 ms at the median. The pool tests a
connection only if the last test is a few seconds old.

60 people who had never signed in, all at once, with a pool of 10:

| | Signed in | "Pool empty" |
| --- | ---: | ---: |
| Before | 0 | 580 |
| Only the change to Hibernate | 33 | 86 |
| All changes | 60 | 0 |

With empty caches, on HSQLDB with Spring 7.1: a guest and three people each opened ten pages right after a start, and
again after all caches were emptied. A thread that still had a connection took another one in 2 of about 1,370 cases
each time, for the entity type above. That was the same before the loads by natural id gave theirs back. A load by
natural id kept the connection only if it found nothing, or for an entity without collections. No page here
needed JDBC right after one.

## What else the review asked

* **`NEXT_STRUCT_ID`.** The first load of a new layout read the number, and then set it. A node that the
  person added in between could get an id twice. The update now checks the number again.
* **The system user isn't looked up on every load.** `getSystemUser` asks the database once and keeps the
  answer. That code is as it was.
* **The entity cache of a request never hit**, because it was read under one name and stored under
  another. It is removed, and not repaired. It was kept per thread, and portlets save on threads of
  their own. The request's thread would have gone on with the entity from before the save, and
  storing one without preferences deletes the saved ones.
* **A portlet that is deleted between two lookups** no longer ends in a NullPointerException. The page has no
  window for it, as for any other deleted portlet. That includes an event that looks for the windows of the portlet.

## Fonts from Google

The nightly run 51969154004 had three flaky tests, and a font explains one of them, probably two. For
`portal-administration.spec.ts` the trace shows that the page's load event waited 30 seconds for
`fonts.gstatic.com`. For `popular-portlets.spec.ts` there is no trace. There the
portal answered every request, and the load event was missing. Every page linked the font Oxygen, which no rule
used, and every page for people who are signed in loaded an icon font for one icon in the quickstart's
`feedback-navigation`. Both are gone. MOD-I213, a load event that didn't come, may have been the
same. Nobody checked its old traces.

## A lost rename with sessions in Redis

`two-session-tab-rename.spec.ts` was flaky in the nightly run 51994156904: two sessions of one user renamed
a tab each at the same moment, and one rename was lost. That is MOD-I364. The last save
wins, as the owner decided, and the test allows that now. With sessions in Redis on one
machine, it failed in 2 of 120 runs without these commits and in 1 of 120 with them.

## Would it apply to 5.17 (657741e9b)

Nobody tried it. The changes to `RDBMUserLayoutStore` and the registries use nothing that 5.17 lacks. The
change to Hibernate was written for Hibernate 6.6 with Spring 6.2 and 7.1, and would need its own measurement.

## Proposed LOG rows

| Row | Area | Text | Status |
| --- | --- | --- | --- |
| MOD-I244 | Persistence | (existing row) A request kept its database connection while its portlets rendered | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I900 | Layout | A first sign-in kept one connection and waited for others. With a pool of 10, none of 60 people who came at once could sign in | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I901 | Layout | A node added while a new layout loaded for the first time could get an id that is handed out again | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I902 | Rendering | A portlet deleted between two lookups of one request caused a NullPointerException | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I903 | Skin | Every page waited for a font from Google that nothing used, and told Google about the visit | **Fixed** in landing 57. (`notes/connection-holding.md`) |
