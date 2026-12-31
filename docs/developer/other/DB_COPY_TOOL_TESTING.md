# Testing the database copy tool

The copy tool (`uPortal-db-migrate`) moves a site's whole database, often to
another vendor. These tests are there so that sites can trust it with
production data. Every value must arrive exactly, or converted as documented
and reported. Any other outcome must end the run with a non-zero exit status
and without a SUCCESS line. [The database copy
tool](../internals/copy-tool.md) describes the tool itself.

| Suite | Run | Needs | What |
| --- | --- | --- | --- |
| Unit tests and properties | `./gradlew :uPortal-db-migrate:test` (part of `check`) | nothing | Planning, load order, value conversion, verification hash, generator formula; HSQLDB-to-HSQLDB copies, including the fail-closed plan checks |
| Integration tests | `./gradlew :uPortal-db-migrate:integrationTest` | Docker | Copies between real servers (type and generator properties, fault injection) and the PostgreSQL 16 → MariaDB 12.3 → PostgreSQL 18 chain |
| Mutation testing | `./gradlew :uPortal-db-migrate:pitest`, `./gradlew :uPortal-webapp:pitest` | nothing | PIT on the tool's core and on `JpaClusterLockDao` |

In CI, the `DB copy tool` workflow (`.github/workflows/db-migrate.yml`) runs the
integration tests on pushes to `master` and on pull requests. The nightly run, and
one started by hand, add more tries, the pairs with SQL Server and Oracle, and PIT.

## Integration tests

Testcontainers starts the servers once per run; each test creates its own
databases on them. The images are the servers that 6.0 supports
([ADR 0009](../adr/0009-run-on-current-database-servers-with-a-measured-index-set.md)),
pinned by digest in
`uPortal-db-migrate/src/integrationTest/resources/db-images.properties`
(Renovate updates them). HSQLDB, in memory, always takes part as a source.

```sh
# The servers to use (default postgres,mariadb): postgres, mariadb, mysql, sqlserver, oracle
./gradlew :uPortal-db-migrate:integrationTest -PdbMigrateVendors=postgres,mysql
# One class, with the tool's console output in the log
./gradlew :uPortal-db-migrate:integrationTest --tests '*CopyFaultIT' -PdbMigrateShowOutput
```

| Property | Default | Effect |
| --- | --- | --- |
| `-PdbMigrateVendors` | `postgres,mariadb` | The servers; every ordered pair of them is tested (same vendor: PostgreSQL only). An unknown name or an empty list fails the tests; `hsqldb` alone adds no server to HSQLDB, but `CrossVendorCopyIT` always starts its own |
| `-PdbMigrateSeed` | `20261010` | The property tests' random seed. `random` picks a new one each run. A failing property prints its seed: pass it here to repeat the run |
| `-PdbMigrateTriesFactor` | `1` | Multiplies every property's tries (nightly: 10) |
| `-PdbMigrateMaxLob` | `20000` | Largest generated CLOB/BLOB value, in characters or bytes (nightly: 1,000,000) |

Each server takes 0.3 to 2 GB of memory; on a small machine test one or two
vendors at a time and leave the rest to CI.

### Type properties (`CopyTypeProperties`)

Rows of random values, with listed edge cases mixed in, are written into a
new source database, copied with the tool, and read back from both sides.
The test compares them by its own rules (`PairCopy`), not through the
tool's verification, and also compares dates and timestamps as the servers
print them, so a driver that shifts a value on the way in and back on the
way out cannot hide it. A second test copies every edge case at least once
on every run.

| Column | Values (edge cases besides random ones) | Arrives |
| --- | --- | --- |
| SMALLINT, INTEGER, BIGINT | full range; 0, -1, min, max, 2^53+1 | exactly |
| DECIMAL(38,10) | ±(10^28 - 10^-10), ±10^-10, 0, trailing zeros | exactly (by value) |
| DOUBLE | any finite bit pattern, with ±0.0, ±MAX_VALUE, MIN_NORMAL, subnormals, 0.1+0.2 | exactly (bits) |
| BOOLEAN (BIT(1), NUMBER(1)) | true, false | exactly |
| CHAR(10) | as VARCHAR | without trailing padding |
| VARCHAR(1), (255), (4000) | empty, spaces, control characters (no U+0000), combining marks, RTL, CJK, emoji and ZWJ sequences, U+FEFF, U+FFFF, SQL quotes and backslashes, maximal length in 1-, 2-, 3- and 4-byte characters | exactly; '' as NULL on Oracle (reported) |
| CLOB / text, BLOB / bytea | up to `MaxLob`; empty, one NUL byte, all 256 byte values | exactly |
| PostgreSQL `oid` and OIDs in `text` (5.17's `@Lob String`) | as CLOB / BLOB | exactly, re-created as large objects on PostgreSQL |
| DATE | year 1000 (MySQL's minimum) to 9999; 1582-10-04/15, 1900-01-01, 1969-12-31, DST days | exactly |
| TIME | to the microsecond; midnight, 23:59:59.999999, the DST gap's hour | truncated to the lower precision (reported) |
| TIMESTAMP(0), (3), (6) | to the microsecond, year 1000 to 9999; New York's DST gap and overlap (the tests run in America/New_York), its last LMT second, pre-1970, 2038-01-19, 9999-12-31 23:59:59.999999 | exactly |
| 5.17's timestamp (MySQL/MariaDB `DATETIME`, SQL Server `datetime`) | as TIMESTAMP | truncated or on SQL Server's 1/300 s grid (reported) |
| TIMESTAMP WITH TIME ZONE | from 1583 (HSQLDB 2.7 shifts earlier ones), offsets -14:00 to +14:00 | same instant |
| uuid (PostgreSQL to PostgreSQL) | nil, max, v7 | exactly |

A conversion that changes a value must be in the report's notes for the
column and on the console; the tool's exit status must be 0 and its own
verification must agree.

Values a server cannot store at all are left out of these rows (U+0000 in
PostgreSQL text, NaN and infinities in MySQL/MariaDB, dates before 1753 in
SQL Server `datetime`, and so on): copying such a value must fail, which the
fault tests check.

### Generator properties (`GeneratorProperties`)

Random ids and random source generator positions (behind the data, as after
an import with explicit ids, or far ahead) are copied; then two of
Hibernate's next allocations are taken from each target generator,
sequence or one-row table, and the lowest and highest ids they hand out
under POOLED and POOLED_LO are inserted. None may collide.

### Nothing written to the source (`SourceUnchangedIT`)

For each server of the run as the source, `--dry-run`, a copy and
`--verify-only` run with a user who has only the rights that
`UPGRADING-6.0.md` lists. A write by that user fails. The test compares the
rows of every table, the next value of every sequence and PostgreSQL's large
objects before and after each mode. The source is the small test schema, not
uPortal's own.

### Other tests

`NewSchemaIT` copies a 5.17 database into the 6.0 schema of the same vendor, and
back. `CrossVendorCopyIT` has the chain from PostgreSQL 16. `TimeDigitsIT` writes
times with every digit that a column keeps.

### Fault injection (`CopyFaultIT`)

Run for each target server of the run, with the 5.17-shaped fixture as
source:

| Fault | Expected |
| --- | --- |
| Target sessions killed mid-copy | exit 1, the table named, no SUCCESS |
| Target server stopped mid-copy (a container of its own) | exit 1 within minutes, no SUCCESS |
| Copy thread interrupted | never SUCCESS unless every row is there and verified |
| JVM killed (SIGKILL) mid-copy | non-zero exit, no SUCCESS |
| One target row changed, deleted or added; one BLOB byte, one CLOB character, a timestamp one second off, values swapped between rows, a self-reference re-pointed, a boolean flipped, '' made NULL, a large object's byte (PostgreSQL) | `--verify-only` exits 1 and names that table, and only that table |
| A generator set below the copied ids | `--verify-only` exits 1 and names the generator |
| A missing target table, an unexpected source column, a target NOT NULL column nothing fills | exit 2, nothing written |
| A target NOT NULL, length, unique key or foreign key the source rows violate | exit 2, nothing written |
| An emoji in a source title, for a target column in windows-1252 (`VARCHAR` on SQL Server's default collation, a MySQL/MariaDB `latin1` column) or in MySQL/MariaDB `utf8mb3` | exit 2, nothing written, the column and the row's key named |

Before a lost-target fault, the test stops the copy at a known row. A
second session inserts one of the source's keys (`COUNTER_15000`) into the
target and leaves it uncommitted. The copy then waits on that key's unique
index, with thousands of rows already committed. The test injects the
fault once the server's lock views show the copy waiting, or once five
seconds pass without a new committed row, and then rolls the row back.
The copy is still running when the fault comes, however fast the copy or
slow the machine. `-PdbMigrateRepeat=N` runs each fault test N times per
server.

#### After a failed copy

A copy that stops part-way (exit 1, or a killed JVM) leaves in the target the
chunks it had committed: the tables of the finished foreign-key levels, some
of the tables or parts it was loading, nothing of the later levels, deferred
foreign keys not filled in, and the ID generators not positioned. The source
is only read. Without another option the plan refuses the non-empty target
(exit 2).

* `--resume` keeps what is complete, clears the rest and copies it. A part of
  a split table is complete when both sides have the same number of rows, a
  table in one part when its content is the same. The verification of every
  row follows, and `--resume` refuses `--no-verify`.
* `--clear-target` clears every table the run loads and starts over. On
  PostgreSQL it unlinks the large objects in transactions of 1,000 first,
  which takes about two minutes per million.

A copy that stopped during the verification has copied and positioned
everything. `--resume` keeps it all, checks it again and then notes the copy
as finished in `UP_DB_MIGRATE`. `--verify-only` checks it too, but it writes
nothing. So the copy still counts as unfinished, and the run ends with exit 1.

#### After a finished copy

The tool's table `UP_DB_MIGRATE` then has a `FINISHED_AT` for the first copy,
and `--resume` and `--clear-target` are refused (`HsqldbCopyTest`, and
`CopyFaultIT` on each server). With `--no-verify` a copy counts as finished
without the verification. Of two runs that start at once, one stops before it
changes anything, and a run whose row another one replaced can't finish it.
Without the table the tool compares events and dates. The tests of those
checks delete the table first.

## Mutation testing

[PIT](https://pitest.org) changes the compiled code one small mutation at a
time (a flipped condition, a removed call, a changed constant) and runs the
tests against each mutant. When every test still passes with a mutant in
place, the tests don't pin down that piece of code.

```sh
./gradlew :uPortal-db-migrate:pitest   # planning, load order, conversions, verification, generators
./gradlew :uPortal-webapp:pitest       # JpaClusterLockDao
```

Neither runs in `build` or `check`. The `DB copy tool` workflow runs both
nightly and when started by hand, and the reports are in each module's `build/reports/pitest/`.

### Copy tool

PIT mutates the planner and load order, the type classification and value
conversions, the table hash and the generator formula, and runs the unit
tests and properties against them. Of the HSQLDB copy tests only those of the
raw events run too, because they alone reach the checks that keep a run from
deleting what people changed in the target. PIT leaves out the others, because each
takes seconds and would run again for every surviving mutant, which took a
full run past 40 minutes. With the raw events tests a run takes about nine
minutes. The target constraint checks and the PostgreSQL
large-object helpers only build SQL, which the HSQLDB and integration tests
run, so they are not mutated.

| | Mutants | Killed | No coverage | Score | Test strength |
| --- | --- | --- | --- | --- | --- |
| Without the HSQLDB copy tests | 948 | 703 | 189 | 74 % | 93 % |
| With the raw events tests, as configured | 948 | 813 | 66 | 86 % | 92 % |

Test strength counts only the mutants some test reaches. The value and
generator tests run `ValueCodec`'s reading and binding and the generator
positioning against an in-memory HSQLDB database and recording JDBC fakes,
which are fast enough for PIT. Each class has one survivor left, and both
are equivalent: `digits >= 9` against `> 9` in `truncateNanos`, and `>`
against `>=` where an equal max id is assigned again. Most mutants still
without coverage are in the planner and in the checks of the target's code
page, which the excluded tests and the integration tests cover.

A few plain unit tests pin what the properties take as given: the flags and
notes of each column pair (`ColumnPairTest`), the table hash's row count,
width and long value lengths, and rare branches of the planning (a cycle of
NOT NULL foreign keys, identity columns, generators on one side only, a
lob-oid rule on a renamed column). The other survivors are equivalent mutants
(a `round` counter the loop never reaches, `digits >= 9` against `> 9`, a sum
taken by subtraction) or change only the wording of messages and `toString`.

The run fails below 75 % mutation score or 90 % test strength, a few points
under the measured values: a mutant that times out on a loaded machine
counts differently from run to run. `-PpitestThreshold=N` and
`-PpitestStrengthThreshold=N` override them.

### JpaClusterLockDao

PIT mutates `JpaClusterLockDao` and runs `JpaClusterLockDaoTest` and
`JpaClusterLockDaoSnapshotIsolationTest` on HSQLDB.

They kill 39 of 52 mutants (75 %) and leave one without coverage. The line
coverage is 89 %.

The tests of the takeover give a DAO of their own an abandoned-lock age of
1 ms or one hour, so a lock is taken over or kept without timing races.
HSQLDB reads committed rows anyway, so a mock transaction manager checks that
the DAO's transactions are READ COMMITTED. The survivors left remove `persist` and
`flush` calls on entities the session already manages, which matters only
when two servers race, or change the `<` boundary of a millisecond clock. The
run fails below 70 %.
