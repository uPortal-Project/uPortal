# Plan for the 6.0 schema step

The owner approved this plan on 2026-12-27. The work starts on `build/schema-6-0` in both repositories
when the version step has passed its runs. If a database forces a change that this plan doesn't list,
the work stops for a decision. It follows the step to Hibernate 7.4 (`hibernate-7.md`), where the letters come
from. Each 6.0 site starts with a fresh database that the copy tool fills.

## What changes on each database

"Same" means that the type or key is as today, or only has another name on that database. The types
were read from what Hibernate 7.4's own dialects generate, except where the last column says otherwise.

| Item | PostgreSQL 18 | MySQL 9.7 | MariaDB 12.3 | SQL Server 2025 | Oracle 23.26 | Note |
| --- | --- | --- | --- | --- | --- | --- |
| A1. 27 `ENTITY_VERSION` columns | `not null` | `not null` | `not null` | `not null` | `not null` | |
| A3. `UP_EVENT_AGGR_CONF_INTRVL_INC`, `_EXC` | interval `not null`, primary key on both columns | the same | the same | the same | the same | `nullable = false` in the mapping |
| A4. `UP_SS_DESC_LAY_ATTR_ELMS` | unique key on both columns | the same | the same | unique index with a filter | the same | the column can still be NULL. See "SQL Server" |
| A5. `UP_EVENT_AGGR_CONF_GROUPS_INC`, `_EXC` | unique key on `GROUP_ID` goes, primary key as today | the same | the same | the same | the same | `@ManyToMany` |
| A6. `PORTLET_PREFS_ID` and `UNIQUE_STRINGS_ID`, two tables each | unique key | the same | the same | the same, with a filter for `UNIQUE_STRINGS_ID` | the same | see "SQL Server" |
| B1. 49 id generators | same | same, one-row tables | sequences | sequences | same | names, increments and optimizer as today |
| B2. 18 timestamps of entities, 5 of `tables.xml` | `timestamp(6)`, same precision | `datetime(6)` from `datetime` | `datetime(6)` from `datetime` | `datetime2(6)` from `datetime` | `timestamp(6)`, same precision | Hibernate would take 7 digits on SQL Server and 9 on Oracle. MySQL and MariaDB have at most six |
| B4. `DD_DATE`, `TD_TIME` | same | same | same | `date`, `time(6)` from `datetime` | same, `date` | Hibernate would take a timestamp for `TD_TIME` on Oracle. `date` holds the whole seconds it has |
| B5. 11 booleans | same | same, `bit` | same, `bit` | same, `bit` | `boolean` from `number(1,0)` | |
| B6. 42 doubles | same | same | same | same | `binary_double` from `double precision` | |
| B7. `EVENT_DATA`, two tables | `text` with the text itself, today the number of a large object | `longtext`, same | `longtext`, same | `nvarchar(max)` from `varchar(MAX)` | `clob`, same | long text in the mapping in place of `@Lob` |
| B9. Text (MOD-D44) | same | same | same | `nvarchar(n)` and `nvarchar(max)` | same | see "SQL Server" |
| B11. 67 foreign keys and 42 unique keys | readable names | the same | the same | the same | the same | A5 drops two unique keys. A4 and A6 add five, with readable names from the start |

HSQLDB, for development only, gets A1 to A6, B2, B7 and B11.

These defaults of Hibernate stay out:

* No checks (A2) and no `enum` columns on MySQL and MariaDB (B10).
* `PREF_NAME` and `PREF_VALUE` keep `longtext` on MySQL and MariaDB. Hibernate would take `mediumtext`,
  and B14 waits.
* On Oracle 23, Hibernate adds `query as value` to the four `clob` columns. That fails in a tablespace
  without automatic segment space management. Set `hibernate.dialect.oracle.value_lob_enabled=false`.

### Names (B11)

`PortalImplicitNamingStrategy` builds `FK_<table>__<columns>` and `UK_<table>__<columns>` in place of the
MD5 hash. The longest foreign key name today would have 62 characters, and PostgreSQL allows 63. A longer
one is cut and ends with a short hash. Unique keys that come from `unique = true` on a column (six) need
a named constraint on the table, because Hibernate's own dialects create them without a name.

### SQL Server (A4, A6): keys on columns that can be NULL

Decided by the owner on 2026-12-27, after the plan. `UNIQUE_STRINGS_ID` is NULL in each finished
aggregation, and a unique key of SQL Server accepts one NULL. A second closed interval would then
fail with error 2627. SQL Server gets a unique index with `where UNIQUE_STRINGS_ID is not null` in its
place, and A4 gets the same form for `ELEMENT_NAME`. Hibernate's own dialect generates it. The other
databases accept repeated NULLs, so all of them enforce the same rule.

SQL Server refuses writes to such a table from a session with `QUOTED_IDENTIFIER OFF`, which is the
default of `sqlcmd`. JDBC turns it on.

### SQL Server (B9)

Only the declared types change. Microsoft's driver already sends text as `nvarchar`. The
primary keys of these tables can be longer than the 900 bytes of a clustered index, so they become
nonclustered, which allows 1700:
`UP_SS_USER_PREF_LAY_ATTR_VAL`, `UP_SS_USER_PREF_OUTPUT_PROP`, `UP_SS_USER_PREF_PARAM`,
`UP_TENANT_ATTRIBUTES`, `UP_ENTITY_LOCK` and `UP_GROUP_MEMBERSHIP`.

Such a table has no order of its own, and a lookup reads the row in a second step.
`UP_GROUP_MEMBERSHIP` has all its columns in the key and doesn't need that step. The tables of
attributes (the first four) are read by their owner's id. They get a clustered
index on that column, because the measurement showed a gain.

## Work in the copy tool

The tool looks at the target database. Most items work without a change.

| Item | In the tool today | To add |
| --- | --- | --- |
| A1, A3, A4, A6 | Before it writes, the plan refuses NULLs and duplicates that the target can't take, with the table | NULLs that the filter of a SQL Server index leaves out aren't duplicates. A test for each. A duplicate or a NULL stops a site's copy, so UPGRADING needs a query that finds them |
| A5 | A looser key can't refuse a row | None |
| B1 | It finds out whether the target has a sequence or a table, and sets it above the largest id and never below the source's value. Copies from MariaDB to PostgreSQL do this already | None for the code. The same test for MariaDB and SQL Server as targets with sequences |
| B2 | It pairs the types. Columns that 5.17 wrote in local time (seven) are converted with `--source-zone` (MOD-I141), and the rest are copied as they are | None for the code. Fractions that 5.17 lost can't come back |
| B4 | It pairs `datetime` with `date` and `time` | None |
| B5 | It pairs a one-digit number with a boolean | A test with Oracle on both sides |
| B6 | It pairs them. Oracle's `double precision` is decimal, so digits after the 15th can change. The report says so | None |
| B7 | It reads the large object behind a PostgreSQL source, and writes plain text elsewhere | Remove the two `lob-oid` rules from the 6.0 profile. Text goes to a PostgreSQL target as text. The clean-up of the target's large objects stays for a target of 5.17 |
| B9 | It pairs them. The check of the target's code page passes for `nvarchar` | UPGRADING drops the advice for text outside of windows-1252 |
| B11 | It doesn't compare names | None |

`UP_DB_MIGRATE` stays in the target, as decided.

## What proves it

| Check | What it has to show | Work |
| --- | --- | --- |
| DDL test (`PersistenceUnitDdlTest`) | The expected files of all databases change only as in the table above | New expected files in each commit. The database list moves to the minimum versions |
| DB integration on five servers | All JVM tests, with parallel ids on MariaDB and SQL Server sequences | None |
| DB harness | A fresh 6.0 schema equals a new baseline `6.0`, and its difference from `5.17` is the list above | Record the baseline for six databases |
| G-migrate | A copied schema equals a fresh one plus `UP_DB_MIGRATE`. The rows of each table are the same after the listed conversions, and each entity can insert a row | Compare with the `6.0` baseline. Add the insert for each entity if it is still missing |
| Migration equivalence | 5.17 writes, the tool copies, 6.0 reads the same data | The `in-place` runs end, because 6.0 no longer runs on 5.17's schema. The copies already cover each vendor, nightly |
| Copy tool tests | The types and generators above, on real servers | The tests named above |
| Round trip golden | Stored values read back the same, now with microseconds on every database | New expected files for the changed types |
| G-index on PostgreSQL 18 and MariaDB 12.3 | No new sequential scan, and no index that another one makes redundant | Its generator writes events as text and no longer as large objects |
| SQL Server plans | The queries on the six tables, and logins, at the size of a large campus | See below |
| Query budgets | The same statements for each request | None |

**SQL Server at large-campus size.** `tests/db/gindex/sqlserver_keys.py` in uPortal-start loads the six
tables at scale 1 (100,000 accounts, 381,646 memberships) and runs the portal's statements on them. On
SQL Server 2025, with the default collation, a statement read this many pages:

| Statement | `varchar`, clustered key | `nvarchar`, heap | with an index on the owner |
| --- | ---: | ---: | ---: |
| Attributes of a layout node | 3.0 | 4.0 | 3.0 |
| Parameters of a user's stylesheet | 3.0 | 5.0 | 3.0 |
| Output properties of a user's stylesheet | 2.0 | 4.0 | 2.1 |
| Attributes of a tenant | 3.1 | 12.1 | 3.3 |
| Change one of these values | 2.0 to 3.2 | 3.0 to 4.0 | 4.0 to 6.0 |
| Groups of a member | 2,327 | 6.7 | the same |
| Members of a group | 2,327 | 3.1 | the same |
| Locks of an entity | 50 | 3.0 | the same |

* An index on the owner's id saves reads, so the tables of attributes get it. The portal reads these rows
  much more often than it changes them.
* With `varchar`, SQL Server scans the memberships, because the driver sends `nvarchar` and the default
  collation then can't seek. `nvarchar` columns end that.
* The tables take about twice the space, as expected.

## Order of the commits

Each one compiles, passes and changes the expected DDL only for its own item.

uPortal:

1. `test(db-migrate)`: a target with sequences on MariaDB and SQL Server, and booleans on Oracle. These
   pass before the schema changes.
2. `feat(schema)!`: readable names for keys (B11). First, because it touches every line of the expected
   files that later commits change.
3. `feat(events)!`: event data as text (B7), with the change of the 6.0 profile of the copy tool.
4. `feat(schema)!`: sequences on MariaDB and SQL Server (B1). The lock hint for SQL Server goes.
5. `feat(schema)!`: timestamps with microseconds (B2), also in `tables.xml`.
6. `feat(schema)!`: date and time on SQL Server (B4).
7. `feat(schema)!`: booleans and doubles on Oracle (B5, B6).
8. `feat(schema)!`: keys and version columns (A1, A3, A4, A6).
9. `fix(statistics)!`: a group in the configurations of two aggregators (A5, MOD-I740), with a test that
   fails before.
10. `feat(schema)!`: `nvarchar` on SQL Server, with the six nonclustered keys (B9, MOD-D44).
11. `refactor(hibernate)`: use Hibernate's current dialects at the minimum versions. What is left of ours is
    small. `hibernate-community-dialects`, `FrozenKeys` and the MD5 names go.
12. `docs(upgrade)`: UPGRADING with the queries for duplicates and NULLs, reports that read booleans on
    Oracle, `vacuumlo`, and ADR 0006, 0008 and 0009.

uPortal-start:

1. The `6.0` baseline, and the harness and G-migrate that compare with it.
2. The end of the `in-place` runs.
3. G-index with events as text.
4. The script for SQL Server's plans.

Merge both branches together, because the harness of one side doesn't accept the schema of the other.

## Risks

* **B1.** The version step showed what a dialect of another version can do: a query failed on MariaDB
  only. Commit 11 changes the dialect version on every database, so it comes last and alone.
* **B7.** 6.0 databases of testers from before this step hold large object numbers in `EVENT_DATA`. They
  have to be created again.
* **A4, A6.** The keys were never enforced. A site with duplicates learns of them from the copy tool, before
  anything is written.
* **B5.** SQL of a site that compares these columns with 0 or 1 fails on Oracle.

## Changes and limits since the plan

* **Long text on Oracle.** The driver sends a string in chunks of 32,768 characters. A character outside
  of the Basic Multilingual Plane that lies across the end of a chunk was stored as two U+FFFD. The dialect
  now sends such text as a Clob, for events and for portlet preferences. The owner accepted this as an extra commit.
* **Times on SQL Server.** The driver sends a time as a `datetime`, and SQL Server doesn't compare that with
  a `time` column. Every query for an interval of the statistics failed. The dialect sends text, and a
  site doesn't have to set `sendTimeAsDatetime=false`.
* **Doubles on Oracle.** The driver converts a double to a decimal number and refuses magnitudes above
  1E126, also for a `binary_double` column. 5.17 had the same limit. In a test with 3,000 random values,
  `binary_double` kept each one, and `double precision` changed 986 of them.
* **G-migrate.** It filled its sources with the build under test. Oracle 21 has no `boolean` type, so 6.0
  can't create its schema there, and a site has a 5.17 source anyway. The sources are now filled with 5.17.9.
* **The bundled portlets on SQL Server.** They create their own tables, with `varchar`. A copy from another
  database still stops when News Reader has a feed whose name isn't in windows-1252. This needs a change in the
  portlets.
* **The copy tool with two schemas of one Oracle database.** It takes two users with the same URL for the same
  database and refuses, unless `--source-schema` and `--target-schema` are given.

`PortletDefinitionImpl` and `ExternalPortletDefinitionUnmarshaller` still cut the date of a portlet's
lifecycle to whole seconds, because MySQL and MariaDB did it before. A later change can remove that.

## LOG rows

* `MOD-I740` is fixed by this step.
* `MOD-I907` (persistence): in text of 32,768 or more characters, Oracle could lose a character outside of
  the Basic Multilingual Plane. Fixed by sending it as a Clob.
