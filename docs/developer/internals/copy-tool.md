# The database copy tool

This page is for maintainers of `uPortal-db-migrate`, the tool that copies a uPortal database into
an empty 6.0 one on the same or another vendor. It explains why the tool loads data the way it does,
what it promises about values, and how to extend it.

* The steps for a site: [Plan the copy of a large
  database](../../UPGRADING-6.0.md#plan-the-copy-of-a-large-database).
* Why there is a tool: [ADR 0008](../adr/0008-move-to-an-improved-6-0-schema-with-a-copy-tool.md).
* The tests: [DB_COPY_TOOL_TESTING.md](../other/DB_COPY_TOOL_TESTING.md).

## Steps of a run

`DbMigrate` runs these steps. The source is only read.

1. `Planner` pairs the tables and columns of both databases by name, with the rules of the profiles.
   Anything it can't pair is an error. `TargetConstraintChecks` and `TargetCodePageChecks` look for
   rows that the target would refuse or store changed. `TargetSettingChecks` warns about a database
   setting that the portal expects. Exit status 2 means that nothing was written.
2. `CopyJob` runs a Spring Batch job, with one parallel step for each table, or part of a table, at
   each level of the foreign key order. A cycle is broken at a nullable foreign key, which a second
   pass fills in. The metadata of the job is in memory. `--resume` reads from the two databases what
   is complete (`ResumedCopy`).
3. `GeneratorPositioner` sets each id generator above the largest id and never below its value in
   the source.
4. `TableVerifier` compares the row count and a hash of the normalized rows of each table.

## Why it loads this way

The times below are for 100,000 people and two years of statistics: 16.9 million rows, without raw
events. Both database servers and the tool shared one machine with 4 cores, so the processor was the
limit and there was no network. Each number is one run, and equal runs differed by about 10 %. All
include the verification.

| Target | One connection for each table | In parts | With the PostgreSQL loader and the faster check |
| --- | ---: | ---: | ---: |
| PostgreSQL 18 | 985 s | 481 s | 189 s, or 346 s if each foreign key is checked for each row |
| MariaDB 12.3 | 377 s | 248 s | 210 s |

* **Parts.** `UP_PORTLET_EXEC_AGGR` alone took 830 s on one connection. `TablePart` splits a table
  with more than 250,000 rows (`--part-rows`) by its primary key, if that is one integer column that
  is copied as it is. All large tables of 5.17 have one. If one key lies far from the others, most
  rows can end up in few parts. The copy is then slower and still complete.
* **Foreign keys on PostgreSQL.** The server runs a query for each row and key.
  `PostgresForeignKeys` sets `session_replication_role = replica` in the transaction of each chunk,
  if the user may do that. After the copy one query for each key looks for rows without a parent,
  which took 3 s for all 92 keys. The setting also turns off triggers, rules and the check of
  deferrable unique keys. If one table of the copy has any of these, the whole copy keeps the checks
  for each row.
* **COPY on PostgreSQL.** `PostgresCopyWriter` sends each chunk with COPY. It falls back to INSERT
  for tables with large objects or rules, and for values that need a conversion.
* **Doubles** are verified by their bytes, because their text took most of the time to verify a
  statistics table. A pair with a decimal column or Oracle on one side compares 15 digits
  (`ColumnPair.exactDouble`).

These were measured and left out:

| Idea | Why not |
| --- | --- |
| Create indexes and foreign keys after the load | Saves another 20 s on PostgreSQL and 50 s on MariaDB, but a crash leaves a changed schema behind |
| `unique_checks=0` and `LOAD DATA` on MariaDB | No gain beyond the noise, and InnoDB may then miss a duplicate key |
| Bulk copy of SQL Server's driver | No faster, failed with parallel parts of a table, and can't write identity columns |
| Copy raw events before the 5.17 portal stops | 5.17 still adds, deletes and changes them, so the rows would need a second comparison while the portal is off |

## The table `UP_DB_MIGRATE`

`MigrationRecord` keeps this table in the target, with one row for the first copy (`FIRST`) and one
for the older raw events (`OLDER_RAW_EVENTS`). It lets the tool refuse to copy over a database that
people may have used, and it keeps the date where the raw events were split. The source has no safe
place for that date: if somebody starts 5.17 again, its aggregator moves the date on.

* Dates are ISO text in UTC, so no database rounds or shifts them.
* A run writes its row with a `RUN_ID` before it changes anything else. It checks for that id before
  each delete, each part and the generators, so of two runs the older one stops.
* `COPIED_TABLES` is the number of tables and a hash of their names. A run with other tables can't
  resume the copy.
* `FINISHED_AT` is set only after everything has passed that the run had to do. With `--no-verify`
  that is without the verification. `--verify-only` doesn't report `SUCCESS`
  for an unfinished copy, because whoever reads `SUCCESS` starts the portal.
* If the table is missing, the tool compares only events and dates. That can miss a portal
  without events, or one that has purged them all.

## What it promises about values

`ColumnType` puts each column in a family, `ColumnPair` decides how two columns pair and which notes
go in the report, and `ValueCodec` reads, converts, writes and normalizes.

* **Empty text.** Oracle stores `''` as NULL. The report says so, and the verification treats the
  two as equal only if Oracle is on one side.
* **Text** passes unchanged. HSQLDB counts its length in UTF-16 units, PostgreSQL and MySQL in code
  points. A value that is too long is refused. `CHAR` columns are compared without trailing spaces.
* **Half a character.** HSQLDB and SQL Server's `nvarchar` can hold an unpaired surrogate. Java's
  UTF-8 encoder turns it into `?`, and a changed value would pass the check. So `ValueCodec.text`
  hashes such a string by its UTF-16 units, and the plan warns about the row (`TextEncoding.UTF16`).
* **Numbers.** Integers beyond a `long` keep every digit, and decimals compare by value. Any nonzero
  number is read as `true` for a boolean column.
* **Times without a zone** are read and written as `LocalDateTime`, so the JVM's zone doesn't
  matter. Fewer digits truncate. A timestamp that goes into a `date` or `time` column keeps only
  that part. 5.17 stores dates at midnight and times on 1970-01-01, so the portal's own data loses
  nothing.
* **Local times of 5.17** become UTC through the rule `local-time-to-utc` and only in the columns
  that `profiles/6.0/from-5.17.rules` lists.
* **Generators.** The run fails if the next ids would pass the largest `long`.

`RawEvents` writes dates in SQL as literals of each database. JDBC's `{ts '...'}` isn't safe there:
MySQL's driver reads it in the JVM's zone and moves a time that a daylight saving change skips, so a
copy could miss events.

## Extend it

* **A new entity.** `EntityGeneratorScanner` reads the generators from the entity annotations at
  build time. If the entity is in a module that had none, add the module to `entityScan` in
  `uPortal-db-migrate/build.gradle`. Without it the tool doesn't know which ids the generator
  serves.
* **A schema change.** Most changes don't need any work here, because the tool looks at both
  databases. If a table or column is renamed, dropped or filled another way, add a rule to
  `profiles/6.0/from-5.17.rules`. `RuleSet` documents the syntax. A site can add its own file with
  `--rules`.
* **Another way to change a value.** Add it to `BuiltInTransforms`, and use it with `transform` or
  `derive-column`.
* **A new column type.** Add it to `ColumnType`, `ColumnPair` and `ValueCodec`, and add a column
  with edge cases to `CopyTypeProperties`.
* **Different generators in 5.17 and 6.0.** The build writes one `generators.tsv` for both profiles,
  because they are the same today. Before a mapping changes a generator, check in the present file
  as the one of 5.17.

## Limits

* The tool takes a source and a target with the same URL for the same database, whatever their users
  are. Give `--source-schema` and `--target-schema` for two schemas of one Oracle database.
* The bundled portlets create their own tables, with `varchar` columns on SQL Server. A copy to SQL
  Server still stops at text outside of windows-1252 in them.
* HSQLDB's driver moves dates before 15 October 1582. The verification reports them.
* If the catalog doesn't have a sequence, `GeneratorPositioner` takes its increment for the
  allocation size and casts it to an `int`.
* `dataInit` doesn't drop `UP_DB_MIGRATE`. A new target after a finished copy needs an empty
  database.
