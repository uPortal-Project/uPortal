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

Spring refuses a transaction with an isolation level of its own while Hibernate may release the connection,
because it restores the level at the end. The layout store, the locale store, the counter and the
cluster locks ask for READ COMMITTED. `ReleasingHibernateJpaDialect` sets the level at the start, and
`IsolationRestoringDataSource` restores it when Hibernate closes the connection.

### Before Hibernate 7.4

Both classes compile against Hibernate 7.4.18 with Spring 7.1.1. Hibernate 7.4 releases the connection at the same
point, within the commit or rollback, so the level still has to be restored when the connection is closed.
`ConnectionHandlingTest` checks the levels, the release and that JDBC code joins the transaction. It ran on Hibernate 6.6
only.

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
  window for it, as for any other deleted portlet.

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
| MOD-I244 | Persistence | (existing row) A request kept its database connection while its portlets rendered | **Fixed** on `fix/connections-and-fonts-4`. (`notes/connection-holding.md`) |
| MOD-I900 | Layout | A first sign-in kept one connection and waited for others. With a pool of 10, none of 60 people who came at once could sign in | **Fixed** on `fix/connections-and-fonts-4`. (`notes/connection-holding.md`) |
| MOD-I901 | Layout | A node added while a new layout loaded for the first time could get an id that is handed out again | **Fixed** on `fix/connections-and-fonts-4`. (`notes/connection-holding.md`) |
| MOD-I902 | Rendering | A portlet deleted between two lookups of one request caused a NullPointerException | **Fixed** on `fix/connections-and-fonts-4`. (`notes/connection-holding.md`) |
| MOD-I903 | Skin | Every page waited for a font from Google that nothing used, and told Google about the visit | **Fixed** on `fix/connections-and-fonts-4`. (`notes/connection-holding.md`) |
