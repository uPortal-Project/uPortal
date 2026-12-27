# The step to Hibernate 7.4

Branch `build/hibernate-7` in uPortal and uPortal-start, from `build/spring-7-2` (`5d69f62f` in uPortal,
`7a2650e` in uPortal-start). The target is Hibernate ORM 7.4.18, the last
7.4 release on 2026-12-27.

This is the inventory from before the first change. Its results come from a trial: the version was
raised to 7.4.18 with nothing else changed, and the fixes were then added roughly to see what was
behind each failure. The other sources are Hibernate's migration guides for 7.0 to 7.4 and the source jars
of 6.6.59 and 7.4.18.

## In short

* All main and test code compiles on 7.4.18 without a change.
* The schema can remain the one of 5.17 on all seven databases of `PersistenceUnitDdlTest`. Hibernate
  7.4 would change it in six places, and each one has a small fix (see below).
* On Oracle the portal doesn't start on 7.4 until uPortal's dialect declares one more type.
* Some stored message locales can't be read by 7.4. A converter solves it.
* Only the libraries that Hibernate itself brings are new.

## What uPortal uses

| Area | Where | What 7.x changes |
| --- | --- | --- |
| Mappings | JPA annotations, one `orm.xml` for the Commons Math classes, no `hbm.xml` | The DDL changes below. The effective mapping is the same (`EffectiveMappingGoldenTest`) |
| Hibernate annotations | `@Cache`, `@NaturalId`, `@NaturalIdCache`, `@Fetch`, `@Immutable`, `@BatchSize` | None. They stay |
| | `@GenericGenerator` in `PortletList` and `PortletListItem` | Marked for removal. `@UuidGenerator` makes the same random ids on 7.4 |
| | `@Cascade` in `MarketplaceRatingPK` | Marked for removal. JPA's `cascade` does the same on 7.4 |
| Custom types | None. Six JPA converters in `org.apereo.portal.dao.usertype` and one Java enum converter | None is on an `@Id`, `@Version` or `@Enumerated` attribute, which 7.0 refuses |
| Id generators | `@SequenceGenerator` with the `pooled` optimizer. One-row tables where the dialect has no sequences | The first row of such a table is inserted with the name of the column |
| Naming | `PortalImplicitNamingStrategy` | Same names. It is now also asked for the keys that 7.4 adds |
| Dialects | Six in `uPortal-hibernate6-dialects`, on Hibernate's community dialects | They compile. See the schema and `LockOptions` |
| Schema tool | `MetadataSchemaTool`, `DataSourceSchemaExport`, `TableColumnTypes` | Compiles and works |
| Integrators | `DelegatingHibernateIntegrator`, `StaleCollectionReloadIntegrator`, `ElementCollectionDeleteIntegrator` | Compile. One unit test with mocks fails, because Hibernate's listener reads more of the entry |
| Second-level cache | `InvalidatingRegionFactory` and its storage classes, `InvalidationChannel` with its list of key classes | The SPI and the key classes are the same |
| Session API | `unwrap(Session.class)` in four classes, `byNaturalId`, `byMultipleIds`, `getMappingMetamodel` | `byMultipleIds` and `NaturalIdLoadAccess.with(LockOptions)` are marked for removal, `byNaturalId` is deprecated |
| `save`, `update`, `delete`, `load`, legacy Criteria, `StatelessSession`, `UserType`, string `@Type` | Not used | |
| Queries | JPA Criteria queries in 27 classes, a dozen JPQL strings (one is a named query), one native statement | `DaoQueryGoldenTest` passes |
| Settings | `hibernate.properties`, three `hibernate*.cfg.xml`, the persistence contexts | All names are still known. `hibernate.id.new_generator_mappings` has had no effect since Hibernate 6 |
| Logging | `logback.xml` hides `SqlExceptionHelper` | 7.4 logs those messages as `org.hibernate.orm.jdbc.error` and `org.hibernate.orm.jdbc.warn`. Without a change they would fill the log |

## The schema

What 7.4 generates differently, found by comparing the scripts of the trial with the expected files:

| 7.4 | Where | Databases | Fix |
| --- | --- | --- | --- |
| `not null` on version columns (7.3) | 27 `ENTITY_VERSION` columns | all | uPortal's schema tool leaves them nullable |
| Check constraints for the discriminator, the required columns of subclasses and the positions of a list. The dialects refuse only checks of columns, and these are checks of the table | `UP_DLM_EVALUATOR`, `UP_DLM_EVALUATOR_PAREN`, `UP_PERSON_ATTR_VALUES`, `UP_PORTLET_PREF`, `UP_PORTLET_PREF_VALUES` | all | `supportsTableCheck()` in uPortal's dialects |
| A unique key on a set of values whose column may be NULL (7.4) | `UP_SS_DESC_LAY_ATTR_ELMS`, `UP_EVENT_AGGR_CONF_INTRVL_INC` and `_EXC` | all | uPortal's dialects leave it out |
| Primary key (`GROUP_ID`) in place of (`UP_EVENT_AGGR_CONF_GROUPS_ID`, `GROUP_ID`), without the unique key on `GROUP_ID` | `UP_EVENT_AGGR_CONF_GROUPS_INC` and `_EXC` | all | uPortal's schema tool declares both keys as before |
| Hibernate's old dialect for this database has no column type for `BIT`, and the session factory fails | every boolean column | Oracle | `number(1,0)` in uPortal's dialect |
| `insert into X_SEQ ( next_val ) values ( 1 )` in place of `insert into X_SEQ values ( 1 )` | the one-row id tables | MySQL, MariaDB, SQL Server | None needed: the row is the same. The expected files change |

The unique key of the two interval tables has the same name in both, because Hibernate takes the name
of the owner's table for it. HSQLDB, PostgreSQL and Oracle refuse the second one, so without the fix
`dataInit` fails there.

With these fixes the trial generated the expected DDL on all seven databases, apart from the `insert`.
7.x also changed defaults that uPortal's dialects already set: `binary_double` and `timestamp(9)` on
Oracle, `datetime2(7)` on SQL Server, `varchar(1)` for a `char` on MySQL, and value LOBs on Oracle 23.

An explicit constraint name on the two group tables isn't an alternative. Hibernate 7.4 then leaves
out the primary key.

## Possible schema changes

These are candidates. The upgrade keeps the 5.17 schema, and each change needs the owner's yes. The
column types come from a second trial in which Hibernate 7.4's own dialects, set to the minimum
versions of 6.0, generated the schema on every database but HSQLDB.

* **With the copy tool,** the target is a fresh 6.0 schema. A change costs the site nothing if the tool
  can pair the two column types. Its plan already refuses NULLs, long values and duplicates that the target
  can't take. "Nearly free" below means that nothing has to be added to the tool.
* **In place,** a change would need statements for each database. 6.0 doesn't support this (owner,
  2026-12-27): it always starts with a fresh database that the copy tool fills. The column on it below
  is from before that decision.

The owner also accepted the recommendations below on that day. The schema step gets a plan of its own,
which the owner sees before anything is applied.

### Changes that Hibernate 7.4 makes by default

| Change | Databases | Existing database in place | Cost of not doing it | Recommendation |
| --- | --- | --- | --- | --- |
| A1. Version columns `not null` (27) | all | Optional `alter`. Hibernate works with either | A few lines in the schema tool, kept until then | Yes, nearly free |
| A2. Checks on the discriminator, required subclass columns and list positions | all | None needed | One method in each dialect | No. A new evaluator type, also a site's own, would need a changed check first |
| A3. `UP_EVENT_AGGR_CONF_INTRVL_INC` and `_EXC`: interval `not null`, primary key on both columns | all | `alter`, two tables with few rows | Rows without a key, and a rule in the dialects | Yes, nearly free |
| A4. `UP_SS_DESC_LAY_ATTR_ELMS`: unique key on both columns, with a name of our own | all | One `alter` | The same rule | Yes, nearly free. Keep the column nullable, because Oracle stores an empty name as NULL (MOD-I144) |
| A5. `UP_EVENT_AGGR_CONF_GROUPS_INC` and `_EXC` | all | Drop one unique key on each | Code in the schema tool that restores both keys, and MOD-I740 | Neither version's keys. Map it as `@ManyToMany`, keep the primary key on both columns and drop the unique key on `GROUP_ID`. A group can then be in the configurations of two aggregators, which solves MOD-I740. Nearly free |
| A6. Unique keys on the four one-to-one columns (already left out since 6.6) | all | Four `alter`s | A rule in the dialects | Yes, nearly free |

### Changes that are better on a clean start

| Change | On each database | Copy tool | Cost of not doing it | Recommendation |
| --- | --- | --- | --- | --- |
| B1. Sequences in place of the 49 one-row id tables, with the same names, increments and `pooled` optimizer | MariaDB, SQL Server: 49 sequences. MySQL has none and keeps the tables. PostgreSQL, Oracle, HSQLDB: no change | It has the SQL to restart a sequence. The planned 6.0 generator profile has to say which id a sequence serves | An own lock hint on SQL Server, a transaction and a locked row for each block of ids, old dialect versions | Yes (MOD-D11, MOD-I431). The largest gain |
| B2. Timestamps with microseconds, still without a zone and in UTC | MySQL, MariaDB: `datetime` to `datetime(6)`. SQL Server: `datetime` to `datetime2(6)`. PostgreSQL, Oracle: the same precision under another name | Nearly free | MySQL and MariaDB lose fractions of a second, SQL Server rounds to 1/300 s (MOD-I95) | Yes, also for the five columns in `tables.xml` |
| B3. Timestamps with a zone, Hibernate's default for `Instant` | `timestamptz`, `datetimeoffset`, Oracle's `timestamp with time zone`. MySQL and MariaDB have no such type | It can't pair a timestamp without a zone with one that has it | One setting | No. The meaning would differ between databases, and UTC without a zone is as exact |
| B4. `date` and `time` for the two dimension columns | SQL Server: from `datetime`. Oracle: `DD_DATE` stays `date`, and `TD_TIME` can too | Nearly free | A meaningless time in `DD_DATE` and a meaningless date in `TD_TIME` | Yes on SQL Server |
| B5. Native booleans (11 columns) | Oracle: `number(1,0)` to `boolean`. Others: no change | Nearly free | One line in the dialect. A site's own reports keep comparing with 0 and 1 | Yes, small gain. It needs a line in UPGRADING for reports |
| B6. `binary_double` for the 42 statistics columns | Oracle only | Copied as a double already | One line in the dialect, and decimal arithmetic for values that Java computes as doubles | Yes, nearly free |
| B7. Event data as plain long text | PostgreSQL: `text` that holds the text itself and no longer the number of a large object. MySQL, MariaDB: `longtext` as today. SQL Server: `nvarchar(max)`. Oracle: `clob` | Nearly free to `text`. The tool reads the large objects | `vacuumlo` deletes event data (MOD-I24), and a purge leaves the large objects behind | Yes. Declare the type in the mapping, because Hibernate's own choice is worse: `oid` on PostgreSQL, and `text` on MySQL and MariaDB, which ends at 64 KB |
| B8. Event data as native JSON (MOD-D25) | `jsonb`, `json`, Oracle's `JSON` | It has no JSON type yet | None found: no query looks inside the events | Not in this step. B7 doesn't block it |
| B9. `nvarchar` | SQL Server | Nearly free. The plan checks the text already | Text outside windows-1252 is lost. The driver sends `nvarchar`, so an index on `varchar` helps little | Decided (MOD-D44). See the key lengths below |
| B10. Native enum types | MySQL, MariaDB: `enum (...)` for 13 columns. Others: `varchar` with a check | The driver reports the type as text, so it may work already | None: `hibernate.type.prefer_native_enum_types=false` | No. Each new value would change the table. Keep `varchar` without a check |
| B11. Readable names for the 67 foreign keys and 42 unique keys | all | Free. The tool doesn't copy names | Names such as `UK_9jw0rlw4hvpybrd8usmwua0jm` in error messages, and an MD5 algorithm of Hibernate 4.3 in our naming strategy | Yes. The strategy builds the name from the table and columns, with at most 63 characters for PostgreSQL. That is one class, in place of 109 annotations |
| B12. Join column names from Hibernate's current default strategy | `UP_EVENT_SESSION_GROUPS` changes, all others are named in the mapping or the same | Needs a rename rule | A superclass in our strategy | No. Name that one column in the mapping, and the current strategy gives the same names |
| B13. UUID types for the ids of portlet lists | `uuid`, `uniqueidentifier`, `binary(16)`, `raw(16)`, from `varchar(255)` | It would need a conversion on some databases | Slightly larger keys in two small tables | No |
| B14. `PREF_NAME` as short text | Now `longtext`, `clob` or `varchar(max)`, from a length of 100,000 | Its plan refuses a longer value | A preference name can't be indexed | Decide later, once we know how long the names of real sites are |

Table and column names, id columns and allocation sizes would not change.

**Key lengths with `nvarchar`.** SQL Server allows 900 bytes in the clustered index behind a primary
key. With two bytes for each character, these six pass that limit:

| Table | Bytes with `varchar` | Bytes with `nvarchar` |
| --- | --- | --- |
| `UP_SS_USER_PREF_LAY_ATTR_VAL` | 508 | 1008 |
| `UP_SS_USER_PREF_OUTPUT_PROP` | 508 | 1008 |
| `UP_SS_USER_PREF_PARAM` | 508 | 1008 |
| `UP_TENANT_ATTRIBUTES` | 508 | 1008 |
| `UP_ENTITY_LOCK` | 492 | 972 |
| `UP_GROUP_MEMBERSHIP` | 481 | 962 |

SQL Server creates such a table with a warning, and refuses a row only when its key is too long. A
nonclustered primary key allows 1700 bytes, which is enough for all six. No unique key or other index
passes that. This belongs to the work on MOD-D44.

### Effect on the code

With A1, A3 to A6, B1, B2, B4 to B7 and B11, nearly all of the freeze goes: the exceptions in the schema
tool and most of the dialect classes, with Hibernate's old dialects (`hibernate-community-dialects`).
The settings and mappings that remain keep timestamps without a zone (B3), enums as `varchar` (B10),
tables without checks (A2) and the event data as long text (B7).

### Order

Do the version first with the frozen schema, and the schema right after it as a step of its own, before
6.0 is released. The version step then proves with the 5.17 schema that Hibernate itself changed
nothing. The frozen version costs two small additions that the schema step removes again.

## Stored data

* **Locales of messages.** `UP_MESSAGE.LOCALE` is text such as `de_DE`. Hibernate 6.6 read any text. 7.4
  uses `Locale.Builder`, which refuses a variant of fewer than five characters. A row with `no_NO_NY` or
  `de_DE_EURO`, which `LocaleManagerFactory` accepts, then fails with an `IllformedLocaleException`. A
  converter reads and writes the text as before. 7.4 still writes `de_DE` and not `de-DE`, because
  `hibernate.type.prefer_locale_language_tag` is off.
* **Everything else** in the round trip golden reads the same.

## Unit tests of the trial

With the rough schema fixes, 8 of 4,182 JVM tests failed on JDK 21, all for reasons named above: four
databases of the DDL test for the `insert`, three time zones of the round trip golden for one locale
that 7.4 now reads correctly (`sr_RS_#Latn`), and the unit test with mocks. 34 were skipped. No run on a
real server or a running portal yet.

## Behavior that was checked

* **SQL Server id tables.** `SQLServerFrozenDialect.appendLockHint` is still what `TableStructure` calls.
  `ParallelIdAllocationTest` passed on SQL Server 2025 (run 52048072413).
* **`persist` with a detached reference** throws an `EntityExistsException` where the association
  cascades `PERSIST`. The key of a marketplace rating did. It has no cascade now, and
  `JpaMarketplaceRatingDaoTest` stores a rating of a detached definition. 7.4.18 follows a cascade in an
  id (`Cascade`, lines 99 to 112). The members of a PAGS
  group and the values of a preference cascade too. 6.6 refused a detached one there already. The DAO of
  PAGS merges a stored group first, and a new group has no members yet.
* **Read-only entities by natural id.** `find` with `KeyType.NATURAL` ignores the default of the session.
  6.6 followed it when the id was in the cache. `NaturalIdQuery` passes the mode now
  (`NaturalIdReadOnlyTest`). When the id isn't in the cache, the loader of both versions sets
  read-only to false (`AbstractNaturalIdLoader`).
* **Collections of read-only entities** (7.3) can't be changed. The `@Immutable` entities have none.
* **Bulk changes of `@Immutable` entities** (7.0) throw. No query does that.
* **Limits with a fetched collection** (7.4) are applied in SQL. No query has both.
* **MySQL** no longer has a default fetch depth of 2. uPortal sets 3, so nothing changes.
* **Older versions of MariaDB.** The dialect takes the version of the server. The DDL test covers 10.6 and
  11.4 with the product name that MariaDB's own driver reports. No test ran on such a server, because
  12.3 is the version that 6.0 needs.
* **Statement counts** at sign-in and page load are within the query budgets (run 52052359719).

## Libraries

Hibernate 7 is under the Apache License 2.0 (6.6 was LGPL). `hibernate-models` 1.1.2 (Apache-2.0, by the
same project) replaces `hibernate-commons-annotations`, `jandex` and `classmate`. Byte Buddy goes from
1.18.12 to 1.18.14, the version that 7.4.18 is built with. `hibernate-jpamodelgen` is an old name for
`hibernate-processor`.

## Commits

These also work on 6.6:

* Message locales through a converter. Without it the new test fails on 7.4 with an
  `IllformedLocaleException`.
* `supportsTableCheck()` in the dialects, and `BIT` in `OracleFrozenDialect`.
* The unused `new_generator_mappings` setting goes, and `NaturalIdQuery.with(LockOptions)`.
* The unit test of the stale collections mocks the event.

These need 7.4:

* The version, with the rest of the schema freeze and the expected DDL.
* The rating key has no cascade to the portlet definition any more. 6.6 ignored it in an embedded key,
  and 7.4 follows it.
* `@UuidGenerator`, `findMultiple` and `find` with `KeyType.NATURAL` replace what 7.x marks for removal
  or deprecates.
* The new logger names, the new name of the annotation processor and `uPortal-hibernate7-dialects`.
* `MariaDBFrozenDialect`. With the dialect of MySQL, the purge of expired cookies failed on MariaDB
  12.3 with an unknown column (run 52045921522). Hibernate 7 puts the subquery of a delete into another
  one for MySQL.

In uPortal-start, the inventory of generators learned `@UuidGenerator`. It stopped with a
`NullPointerException` before that (run 52048079924).

## Evidence

* JVM tests on `edbe160e`, locally on JDK 21: 4,186 tests, none failed, 34 skipped.
* uPortal CI 52048068994 on JDK 21 and 25. This run and the next one are on `87e3d4c7`, the last commit
  with code.
* DB integration 52048072413 on the five servers that 6.0 supports.
* The copy tool's workflow: 52048398814.
* Integration 52052359719. The DB harness didn't find drift on PostgreSQL 18, and Playwright passed there
  and on HSQLDB. The query budgets and the cluster of two nodes passed as well.
* G-index 52048400530, migration equivalence 52048402661 (a copy, and new code on a 5.17 database) and
  the HTTP replay 52048404501.

## LOG rows

* `MOD-I896` is fixed by this step.
* `MOD-I904` (persistence): uPortal's dialect of MySQL doesn't work for MariaDB on Hibernate 7. Fixed with
  a dialect of its own.
* `MOD-I905` (i18n): a locale with a short variant can't be read by Hibernate 7. Fixed with a converter.
* `MOD-I906` (persistence): a cached natural id gave an entity that can be changed in a read-only
  transaction. Fixed by passing the mode.
* `MOD-D74` (owner, 2026-12-27): 6.0 only starts with a fresh database that the copy tool fills.
* `MOD-D75` (owner, 2026-12-27): the changes of the 6.0 schema in `notes/schema-6-0-plan.md`.
