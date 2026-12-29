# The database schema of 6.0

This page is for maintainers who change uPortal's tables. It lists every difference between the 6.0
schema and the one of 5.17 with its reason, and says where the schema is defined, how to change it
and what to watch for on each database. What a site has to do is in [the upgrade
guide](../../UPGRADING-6.0.md#the-database-schema-of-60).

The decisions behind it are [ADR
0008](../adr/0008-move-to-an-improved-6-0-schema-with-a-copy-tool.md) (a new schema, filled by the
[copy tool](copy-tool.md)) and [ADR
0009](../adr/0009-run-on-current-database-servers-with-a-measured-index-set.md) (the minimum
versions).

## The changes since 5.17

| Change | Databases | Reason |
| --- | --- | --- |
| The 49 id generators are sequences in place of one-row tables. Names, increments and the pooled optimizer are the same | MariaDB, SQL Server | A one-row table needs a locked row and a transaction of its own for each block of ids. MySQL has no sequences and keeps the tables |
| `EVENT_DATA` of `UP_RAW_EVENTS` and `UP_ANALYTICS_EVENTS` holds the text itself | PostgreSQL | 5.17 holds the number of a large object there. `vacuumlo` doesn't count references from a `text` column |
| `EVENT_DATA` has room for 1 GB in place of 10,000 characters | HSQLDB | Follows from the same mapping as the row above |
| The 23 timestamps are `datetime(6)` in place of `datetime` | MySQL, MariaDB | They held whole seconds only |
| The 23 timestamps are `datetime2(6)` in place of `datetime` | SQL Server | `datetime` rounds to 1/300 s |
| `DD_DATE` is a `date` and `TD_TIME` a `time(6)`, in place of `datetime` | SQL Server | The other half of the value had no meaning |
| Text is `nvarchar` in place of `varchar` | SQL Server | `varchar` keeps only the characters of the collation's code page. The driver sends `nvarchar`, so an index on `varchar` also helped little |
| The primary keys of six tables aren't clustered. Four of the tables have a clustered index on the owner's id | SQL Server | Follows from `nvarchar`. See [SQL Server](#sql-server) |
| 11 booleans are `boolean` in place of `number(1,0)` | Oracle | Oracle 23 has the type |
| 11 booleans are `bit(1)` in place of `tinyint(1)` | MySQL, MariaDB | Hibernate 4.2 of 5.17.9 made them `tinyint(1)`. 4.3 and 7.4 make them `bit(1)` |
| 32 indexes on foreign keys are gone | MySQL, MariaDB | Hibernate 4.2 made an index with each foreign key, also where another index starts with the same column |
| 42 numbers are `binary_double` in place of `double precision` | Oracle | Java computes them as doubles. `double precision` is decimal there and changed the last digits of 986 of 3,000 random values, `binary_double` of none |
| The 27 `ENTITY_VERSION` columns are `not null` | all | Hibernate always writes a version, and declares the column so |
| `UP_EVENT_AGGR_CONF_INTRVL_INC` and `_EXC` have a primary key on both columns, and `AGGR_INTERVAL` is `not null` | all | The mapping is a set, and the tables had no key |
| `UP_SS_DESC_LAY_ATTR_ELMS` has a unique key on both columns | all | The same. `ELEMENT_NAME` can still be NULL, because Oracle stores an empty name so |
| Unique keys on `PORTLET_PREFS_ID` of `UP_PORTLET_DEF` and `UP_PORTLET_ENT`, and on `UNIQUE_STRINGS_ID` of `UP_LOGIN_EVENT_AGGR` and `UP_CONCURRENT_USER_AGGR` | all | The associations are one-to-one, and no database enforced it |
| No unique key on `GROUP_ID` of `UP_EVENT_AGGR_CONF_GROUPS_INC` and `_EXC` | all | A group can be in the settings of several aggregators. The mapping is `@ManyToMany` |
| An index on `UP_GROUP_MEMBERSHIP (MEMBER_KEY, MEMBER_SERVICE, MEMBER_IS_GROUP)` | all | Finds the groups of a member |
| An index on `UP_PERSON_ATTR (USER_DIR_ID)` | all | Finds the attributes of a local account at sign-in. MySQL and MariaDB index a foreign key by themselves |
| An index on `UP_LAYOUT_STRUCT (USER_ID)` | all | Finds the layout nodes of a user. The primary key starts with `LAYOUT_ID` |
| Foreign and unique keys have names such as `FK_UP_PORTLET_DEF__PORTLET_TYPE_ID` | all | An error message then says which key it means. The names were hashes |

Some columns hold other values with the same type, such as timestamps in UTC. Those are in [Dates
and times](java-time.md).

## What stays as it was on purpose

Hibernate's own dialects would declare these:

* **Check constraints.** A new evaluator type, also one of a site, would first need a changed
  constraint.
* **`enum` columns on MySQL and MariaDB.** Each new value would change the table.
* **Timestamps with a time zone.** MySQL and MariaDB have no such type, and UTC without a zone is as
  exact.
* **`mediumtext` for the names and values of portlet preferences.** They stay `longtext`, and no
  database can index the name.
* **`query as value` for `clob` columns on Oracle.** It fails in a tablespace without automatic
  segment space management.

JSON and UUID types and partitioned event tables, which ADR 0009 describes, aren't in the schema.

## Where it is defined

* The JPA entities of the three persistence units, and `properties/db/tables.xml` for the tables
  that plain JDBC code uses. `dataInit` creates both through `MetadataSchemaTool`.
* The dialects in `uPortal-hibernate7-dialects` choose the column types of the entities.
  `TableColumnTypes` chooses those of `tables.xml`. Change both together.
* `KeyNames` builds the names of keys from the table and the sorted columns. PostgreSQL allows 63
  characters, so a longer name is cut and ends with a short hash. It stops the start if two keys
  would get the same name.

The portal never changes the schema when it starts.

## SQL Server

* A clustered index has room for 900 bytes, and a nonclustered key for 1700. `SQLServerTables`
  counts the bytes of each primary key and declares a longer one `nonclustered`. If the key is an
  owner's id and a name, the table gets a clustered index on the id.
* A unique key accepts one NULL. `SQLServerUniqueKeys` names the three columns that are NULL in many
  rows, and gives their keys the form of a unique index that leaves NULLs out. A new unique key on
  such a column has to go in that list. A session with `QUOTED_IDENTIFIER OFF` can't change a table
  with such an index, so list only columns that need it.
* The driver sends a time as a `datetime`, which SQL Server doesn't compare with a `time` column.
  `SQLServerTimeJdbcType` sends text.

These are the pages that a statement read, with 100,000 accounts and 381,646 memberships on SQL
Server 2025 with the default collation:

| Statement | `varchar`, clustered key | `nvarchar`, no clustered index | `nvarchar`, clustered index on the owner |
| --- | ---: | ---: | ---: |
| Attributes of a layout node | 3.0 | 4.0 | 3.0 |
| Parameters of a user's stylesheet | 3.0 | 5.0 | 3.0 |
| Attributes of a tenant | 3.1 | 12.1 | 3.3 |
| Change one of these values | 2.0 to 3.2 | 3.0 to 4.0 | 4.0 to 6.0 |
| Groups of a member | 2,327 | 6.7 | 6.7 |

The portal reads these rows much more often than it changes them.
`tests/db/gindex/sqlserver_keys.py` in uPortal-start repeats the measurement.

## Oracle

* The driver sends a string in chunks of 32,768 characters and breaks a character that lies across
  the end of one. `OracleClobJdbcType` sends longer text as a Clob.
* The driver refuses doubles above 1E126, for a `binary_double` column too.
* `varchar2` columns count characters. With the default `MAX_STRING_SIZE=STANDARD` a value still has
  at most 4000 bytes, so a column of more than 1000 characters can refuse long text in scripts that
  need three or four bytes for each character.

## Text and its length

A field where people type text accepts any Unicode text, and its check counts what the column
counts.

* Count code points (`codePointCount`), as most databases do. HSQLDB counts UTF-16 units.
* Limit the characters only if the value is an identifier for URLs, keys or file names, and list the
  allowed ones in the message. `\w` in Java is ASCII only, so it is for identifiers. Portlet fnames
  are `[A-Za-z0-9_-]+` in `FunctionalNameType`, in `common-types-4.0.xsd` and in URLs. Keep these
  equal.
* Name UTF-8 wherever text becomes bytes, and use `Locale.ROOT` to change case.
  `SearchRequestAggregationUtil.normalizeSearchTerm` and `LowercasedRegexTester` keep the server's
  locale, because a change would alter stored or configured values.
* The tables of MySQL and MariaDB have the server's default character set. If that isn't `utf8mb4`,
  they can't store every character.
* MySQL and MariaDB ignore accents in searches with their default collations, and the others don't.
* `UP_PROFILE_SELECTION.USERNAME` holds 70 characters, and a user name can have 100.

`EntityRoundTripGoldenTest` writes `EdgeValues.UNICODE_TEXT` into each text field on every database.

## Change the schema

1. Change the mapping or `tables.xml`. For another column type, change the dialect and
   `TableColumnTypes`.
2. Run `./gradlew :uPortal-webapp:test --tests '*PersistenceUnitDdlTest'`. It creates the DDL for
   every database without a server. Compare `build/ddl` with the expected files in
   `src/test/resources/org/apereo/portal/hibernate/ddl`, and copy it over them if the difference is
   the one you want.
3. Check whether the [copy tool](copy-tool.md#extend-it) needs a rule, and whether rows of 5.17 can
   break a new key. If they can, add a query that finds them to the upgrade guide.
4. Record the 6.0 baseline of uPortal-start's database harness again (`tests/db/snapshots/6.0`,
   `docs/db-upgrade-harness.md`). Merge both repositories together, because the harness refuses a
   schema that differs from its baseline.
5. Add the change to the list on this page and in the upgrade guide.

The `DB integration` workflow runs the tests of `uPortal-webapp` on all five servers. The index
check (G-index, `docs/g-index.md` in uPortal-start) fails on a new sequential scan of a large table,
a foreign key without an index and a redundant index.

## Known leftovers

* `PortletDefinitionImpl` and `ExternalPortletDefinitionUnmarshaller` cut lifecycle dates to
  seconds, which only the old `datetime` columns needed.
* The aggregation tables have no column for the UTC offset, so [the repeated
  hour](java-time.md#limits) of autumn is missing from the hourly statistics.
* Some indexes are redundant. The allowlist of G-index names them.
