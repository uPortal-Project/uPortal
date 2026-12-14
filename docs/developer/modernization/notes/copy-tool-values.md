# Copy tool value conversion and generator tests

Branch `test/copy-tool-values` (uPortal only), from `feat/uportal-6` at `f3c9d78`.

## Report

Done, and the runs on the head passed apart from the events zone tests of the base ("Runs"). The head is the last commit on `test/copy-tool-values` (uPortal only), from `f3c9d78`.

Commits:

1. `4c15e65` fix(db-migrate): refuse a generator position above the largest long
2. `617c910` fix(db-migrate): verify an unpaired surrogate apart from a question mark
3. `144b203` test(db-migrate): cover value conversion and generator positioning
4. `d0ca801` test(db-migrate): raise the copy tool's mutation score floor to 75 %
5. `a900361`, `0d60c2c` and the last commit: this note
6. `4167fee` feat(db-migrate): warn before the copy about unpaired surrogates
7. `e7e5bb3` docs(upgrading): note that HSQLDB moves dates before 1582 in a copy
8. `0c9edda` test(db-migrate): check that a failed generator fails the run
9. `813cd00` test(db-migrate): write times with every fraction digit to the servers
10. `398e955` test(db-migrate): check that HSQLDB text columns read as UTF-16
11. `63d0833` docs(upgrading): say how long the unpaired surrogate check reads
12. `0fbd370` ci(scripts): catch upper-case placeholders of any name in notes
13. docs(modernization): this note
14. The plan warning's two commits, last: the read of each table once, and the UPGRADING wording
15. `faa8013` test(db-migrate): read two large text columns in order after the key
16. `2d18c54` test(db-migrate): let no id collide with an empty table's copied ids

Commits 6 to 10 answer the coordinator's decisions on the first report.

Results:

* PIT on the copy tool core: 496 of 758 mutants killed (65 %) before, 644 of 804 (80 %) after.
  `ValueCodec` went from 59 mutants without coverage to none, and `GeneratorPositioner` from 36 to
  none. Each has one survivor left, and both are equivalent (step 4).
* The properties found two bugs, both fixed with a test that fails before the fix (step 5). A
  generator next to the largest long passed the check while its next ids were taken. A string with
  an unpaired surrogate verified as `?`. The plan now also warns about such strings before the copy.
* SQL Server `time(7)` takes the nine-digit text: `TimeDigitsIT` passed on every server.
* The manual run on `a047b91` failed one property of mine on every server, a fault in the test's
  model and not in the tool. `2d18c54` fixes it, and the manual run on `4738a6a` passed.

Runs: every run before the last code push was cancelled by the next push or by me while still
queued. The runs on the head are in "Runs" at the end of this note, with their results once they
finish.

Review of `813cd00` (reviewer session) and the coordinator's decisions on it:

* The report is up to date, with every commit listed and no placeholder left.
  `check-placeholders.sh` now also catches an upper-case name that ends in `_PLACEHOLDER`,
  `_RESULT`, `_RESULTS`, `_SHA`, `_TODO`, `_TBD` or `_FIXME`, such as `RUNS_RESULT`. The table test's
  new rows for it fail with the old pattern. Across the repository both patterns find the same 23
  placeholders, all in notes of topics that are already merged.
* The plan warning about unpaired surrogates stays, and the coordinator replays it as its own feat
  topic. Its commits, in pick order:
  1. `4167fee` feat(db-migrate): warn before the copy about unpaired surrogates
  2. `63d0833` docs(upgrading): say how long the unpaired surrogate check reads
  3. `65bebc9` perf(db-migrate): read each table once in the code page check
  4. `3e12534` docs(upgrading): say that the surrogate checks don't change the copy
  5. `6cae794` docs(upgrading): name unknown character sets (its subject ends in `[skip ci]`)
  6. `b2c0ebb` fix(db-migrate): read the row key first in the code page check
  7. `faa8013` test(db-migrate): read two large text columns in order after the key. Its result set
     refuses an earlier column, as SQL Server's adaptive buffering may, and the test fails with
     the read order before `b2c0ebb`

  `e7e5bb3` (HSQLDB dates) sits after the paragraph of `4167fee` in UPGRADING-6.0, so picked
  without it, it differs in context only. The rules forbid rewriting the pushed commits into that order. The check now reads
  each table once for all its text columns. On an HSQLDB file database, 200,000 events with 40
  million characters of event JSON took 2.3 to 2.8 seconds over three runs (JDK 21, the
  throwaway timing test is not committed). The uPortal-start harness data isn't reachable from
  this session, so this is a synthetic table of the size of a busy `UP_RAW_EVENTS`.
* The surrogate fix doesn't change the bytes the copy writes. It changes the verification, which
  now reports the row. `UPGRADING-6.0.md` says so. Proposed body for `617c910` when it is replayed:
  "HSQLDB and SQL Server's nvarchar can hold a string with an unpaired UTF-16 surrogate. A UTF-8
  target receives '?' for it. The verification encoded both sides with Java's UTF-8 encoder, which
  also turns the surrogate into '?', so the changed value passed. The copy still writes the same
  bytes. Only the verification changes. Text with an unpaired surrogate now normalizes to its UTF-16
  units after a 0xFF byte. UTF-8 never contains that byte. Such a row is reported as MISMATCH.
  A string without an unpaired surrogate keeps its UTF-8 bytes, and its row hash doesn't change."
* The `(int)` cast of a sequence increment at `GeneratorPositioner.java:142` was there before this
  branch. It has a proposed row below.

Beyond the brief: the PIT floor rises from 60 % to 75 %, and `DB_COPY_TOOL_TESTING.md` records the
new score. No process of mine is left running. The private Maven repository and the Gradle init
script are under `/home/user/wt`.

## Why

The test plan audit (`test/plan-audit`, section P7 and gap 7) found that PIT killed 65 % of the copy
tool's mutants, and that no test reached 95 of them in `ValueCodec` and `GeneratorPositioner`. A
value the copy converts wrongly corrupts a site's data during its upgrade, and the tool says nothing.

## Step 1: the mutants before

`./gradlew :uPortal-db-migrate:pitest` on `f3c9d78`, JDK 21, the build's fixed seed. The numbers
match the audit's run 42823103142.

| Class | Killed | No coverage | Survived |
| --- | --- | --- | --- |
| Copy tool core (all of it) | 496 of 758 (65 %) | 219 | 43 |
| `ValueCodec` | 86 | 59 | 2 |
| `GeneratorPositioner` | 7 | 36 | 0 |

Every `ValueCodec` mutant without coverage was in `read`, `readInteger`, `write`, `decodeUtf8`,
`selectExpression`, `placeholder` or two branches of `adapt` and `normalize`. Every
`GeneratorPositioner` one was in `run`, the private `position`, `readTarget`, `maxId` and
`resetIdentities`. Only the `Hsqldb*` copy tests run that code, and the PIT configuration leaves
them out because each takes seconds. `truncateNanos`'s `digits >= 9` boundary and the `largeText`
branch of `write` (line 294) survived.

## Steps 2 and 3: the tests

The new properties use jqwik. The module already depends on it (MOD-D29), and `PropertySettings`
sets the seed and the number of tries.

* `ValueCodecRoundTripProperties` moves a value the way `TableCopier` does: stored in a source
  column, `read`, `adapt`, `write` into the target column, read back. It runs 27 pairs of column
  types in an in-memory HSQLDB database: booleans, booleans in numbers and numbers in booleans,
  BIGINT, NUMERIC(19) beyond a long and across 2^63, DECIMAL(38,10) at full precision, doubles
  (negative zero, the smallest and largest), CHAR padding both ways, VARCHAR, CLOB, VARBINARY, BLOB,
  dates, times, timestamps from 9 to 0 digits and back, timestamps with zone, and date-only and
  time-only values in a datetime column, as 5.17 stores them on Oracle and SQL Server. Strings mix
  ASCII, spaces, Latin-1, CJK, characters outside the BMP, a combining accent and unpaired
  surrogates. Timestamps include New York's daylight-saving gap and overlap (the tests' JVM zone).
  The target must store the value exactly or as the pair documents, and `normalize` must give both
  sides the same bytes.
* `ValueCodecVendorTest` checks the JDBC call that each other vendor's column gets, through
  recording fakes (`Jdbc`). It covers Oracle CLOB and NCLOB text written whole across the driver's
  32,768-character chunks, PostgreSQL large objects as strict UTF-8 and SQL Server `time` as text.
  It also covers booleans written as 1 and 0 and integers beyond a long. Nulls are bound with the
  target type. Oracle's empty binary value and types without a family are covered too.
* `GeneratorPositionerRunProperties` builds a sequence, or a one-row id table that may be empty,
  serving two id columns. Ids are none, negative, small, up to 2^40, or near either end of a long.
  The source generator is a sequence, a table or none, and the target starts anywhere. After `run`,
  the first id that Hibernate's POOLED, POOLED_LO and no optimizer hand out is above every id.
  A generator never moves back, and a check-only run doesn't change anything and reports exactly when the
  position is too low. Examples cover `resetIdentities`, `maxId` and a failed generator next to a
  working one.

The tests pin these promises of the tool:

* Empty string and NULL. Oracle stores `''` as NULL. Into Oracle an empty string or an empty binary
  value becomes NULL, and the pair's notes say so. The verification treats them as equal on any
  pair with Oracle on one side. Elsewhere `''` and NULL stay apart.
* Lengths. Java and HSQLDB count UTF-16 units. PostgreSQL and MySQL count code points, and Oracle
  `VARCHAR2(n BYTE)` counts bytes. `ValueCodec` passes text on unchanged and streams large text with its
  length in UTF-16 units, as JDBC expects. A value too long for the target fails the insert for that
  column. The plan notes a narrower target ahead.
* Trailing spaces. CHAR columns come back padded and the copy keeps the padding. The verification
  compares them without trailing spaces whenever one side is CHAR.
* Numbers. Integers stay `Long` up to the limits of a long and exact `BigDecimal` beyond. Decimals
  compare by value, not scale. Doubles compare at 15 digits, and the notes of a decimal copied into a
  double say that it loses digits.
* Timestamps without zone travel as `LocalDateTime`, never through the JVM zone, so a value inside
  a daylight-saving gap stays as it is. Fewer digits on the target truncate, and SQL Server
  `datetime` keeps its 1/300 s grid. ADR 0007 moves 5.17's local timestamps to UTC with a rule
  (`LocalTimeToUtcTransformTest`), not in `ValueCodec`.

The vendors' own column types run in `CopyTypeProperties` and `GeneratorProperties`, which the
`DB copy tool` workflow runs on PostgreSQL, MariaDB and MySQL on push, and also on SQL Server and
Oracle by hand and nightly. `GeneratorProperties` now copies empty tables too, and its new example
checks on every server that an id too close to the largest long fails the run, with the
generator's name in the report. The new unit properties use HSQLDB in memory. The module's `test`
task runs them in every CI build, without a workflow change.

## Step 5: bugs the properties found

### A generator position past the largest long passed the check

With a copied id within allocationSize of `Long.MAX_VALUE`, `requiredNext` added the two and
wrapped around to a negative floor. `run` then kept the generator where it was and reported it as
positioned, although its next ids were taken. Minimal example: `requiredNext(Long.MAX_VALUE - 9,
10)` returned a negative number. Commit "refuse a generator position above the largest long"
throws instead, and `run` reports that generator as failed, with the max id and the allocation
size, and goes on with the others. `GeneratorPositionerTest.noFloorAboveTheLargestLong` and three
of the new properties fail without the fix. The exit status and the summary already counted a failed
generator. `HsqldbFailClosedTest.anIdTooCloseToTheLargestLongFailsTheRun` now checks both, as the
coordinator asked, and `GeneratorProperties` checks the same on each server.

### An unpaired surrogate verified as a question mark

HSQLDB and SQL Server's `nvarchar` can hold a string with an unpaired UTF-16 surrogate. A UTF-8
target, and the PostgreSQL large objects that the codec encodes itself, receive `?` for it. The
verification encoded both sides with Java's UTF-8 encoder, which also turns the surrogate into `?`,
so the changed value passed. Minimal example: `normalize("a\uD800")` equaled `normalize("a?")` for
HSQLDB VARCHAR into PostgreSQL text. Commit "verify an unpaired surrogate apart from a question
mark" encodes such a string as a 0xFF byte (never in UTF-8) followed by its UTF-16 units. Every
other string keeps its UTF-8 bytes, so no row hash changes for them. The first version took the
units from `getBytes(UTF_16BE)`, which replaces an unpaired surrogate as well. A random seed found
that (`"\uD800"` and `"\uDE00"` normalized alike), and the units are now written out directly.
`ValueCodecTest.anUnpairedSurrogateNeverVerifiesAsAQuestionMark` and
`ValueCodecProperties.aCopiedStringVerifiesAndAChangedOneDoesNot` fail without the fix.

After the fix, such a row fails the verification as MISMATCH instead of passing with a changed
value.

The coordinator then asked for an earlier signal as well (commit "warn before the copy about
unpaired surrogates"). `TextEncoding.UTF16` marks columns that store any UTF-16 string: every
HSQLDB column, and SQL Server's `nchar`, `nvarchar` and `ntext`. When a source column is UTF-16
and its target column isn't, the code page check reads the source column and adds a plan warning
with the number of rows, the key of one of them, and what the target does with them. The copy
goes on, and the verification still reports each changed row as MISMATCH. A code page target
(SQL Server `varchar`) already refused the surrogate as a plan error. `UPGRADING-6.0.md` tells
sites to fix the values in the source and copy again with `--clear-target`. `CopyFaultIT` checks
the warning on each server and prints what the server stored.

### Found and left as they are

* HSQLDB's driver converts a `LocalDate` before 1582-10-15 through the Julian calendar, and each
  write moves the date by the difference (ten days in 1582). The copy then writes another date than
  it read. The verification reads both sides and reports it, which
  `aDateBeforeTheGregorianCalendarIsReportedNotCopiedSilently` checks. The round-trip properties
  generate dates from 1582-10-15 on. `UPGRADING-6.0.md` lists it with the copy tool's limits.
* A timestamp read as a date (Oracle `DATE` or SQL Server `datetime` into a `DATE` column) keeps
  only its date part, and a time read from such a column keeps only its time. 5.17 stores date-only
  and time-only values there at midnight and on 1970-01-01, so nothing is lost for data the portal
  wrote. A value with another time part would lose it without a note.
* SQL Server `time` is written as `LocalTime.toString()`, which prints nine fraction digits when the
  seventh is not zero. The integration values stop at microseconds, so no server run wrote a
  seventh digit. `TimeDigitsIT` now does, on every server of the run.
* Booleans in numbers: `getBoolean` reads any nonzero value as true, so a 2 in a `NUMBER(1)`
  boolean column arrives as 1 (or true). Hibernate reads it as true too.

## Step 4: the mutants after

The same PIT run on the branch head, before and after:

| Class | Before: killed, no coverage, survived | After: killed, no coverage, survived |
| --- | --- | --- |
| Copy tool core | 496 of 758 (65 %), 219, 43 | 644 of 804 (80 %), 115, 45 |
| `ValueCodec` | 86, 59, 2 | 167 (one by timeout), 0, 1 |
| `GeneratorPositioner` | 7, 36, 0 | 45, 0, 1 |

The fixes and the plan warning added 46 mutants. Test strength went from 92 % to 93 %. The survivors left in the two
classes are equivalent:

* `ValueCodec.truncateNanos`, `digits >= 9` changed to `> 9`. At 9 digits the loop multiplies by 1,
  and `nanos - nanos % 1` is `nanos`.
* `GeneratorPositioner.position`, `max > r.maxId` changed to `>=`. An equal max id is assigned again.

The mutant that changes `text`'s loop increment to `-1` never ends, and PIT counts its timeout as a
kill. The 115 mutants still without coverage are in other classes, mostly `TableVerifier`,
`TargetCodePageChecks` and `TextEncoding`, whose SQL the excluded HSQLDB tests run.

The build's floor rises from 60 % to 75 %, a few points under the measured 80 % as before.
`DB_COPY_TOOL_TESTING.md` has the new numbers.

## Checks run locally

JDK 21, HSQLDB in memory, the Google Maven mirror through an init script outside the repository.

* `./gradlew :uPortal-db-migrate:test`: 164 tests pass with the fixed seed, and with
  `-PdbMigrateSeed=random -PdbMigrateTriesFactor=10` (seed 6716950347669381288 for the round trip).
* `:uPortal-db-migrate:compileIntegrationTestJava`, `spotlessCheck` and `spotbugsMain` pass.
  The integration tests need Docker, which this machine doesn't have, so the new
  `GeneratorProperties` cases run in CI only.

## Proposed LOG rows

| ID | Area | Entry |
| --- | --- | --- |
| MOD-I522 | Copy tool | Fixed: a copied id within allocationSize of the largest long made the generator floor wrap around, and the positioner reported the generator as positioned. It now fails that generator with the max id. Found by `GeneratorPositionerRunProperties` |
| MOD-I523 | Copy tool | Fixed: the verification normalized a string with an unpaired surrogate to the same bytes as `?`, so a UTF-8 target's `?` verified. Such strings now normalize to their UTF-16 units after a 0xFF byte. The plan also warns with the row key before the copy, when the source stores UTF-16 and the target doesn't |
| MOD-I524 | Copy tool | Tests: `ValueCodec` and `GeneratorPositioner` mutants. PIT on the copy tool core killed 496 of 758 mutants before and 644 of 804 after (80 %). Both classes have one equivalent survivor left |
| MOD-I525 | Copy tool | Open: `GeneratorPositioner.java:142` casts a sequence's increment to `int` when the catalog has no allocationSize. An increment above 2,147,483,647 would wrap. It was there before `test/copy-tool-values` |
| MOD-I526 | CI | `check-placeholders.sh` also catches an upper-case placeholder that ends in `_PLACEHOLDER`, `_RESULT`, `_RESULTS`, `_SHA`, `_TODO`, `_TBD` or `_FIXME`. A note was reviewed with `RUNS_RESULT` still in it |
| MOD-I527 | Copy tool | `TimeDigitsIT` writes times at each server's full precision through `ValueCodec`, `time(7)` on SQL Server, which gets the nine-digit text of `LocalTime.toString()`. It passes on PostgreSQL, MariaDB, MySQL, SQL Server and Oracle |

## Runs

On `a047b91`:

* DB copy tool, manual (47544365635), with SQL Server, Oracle and PIT. The mutation job passed.
  It killed 648 of 807 mutants (4 of them by timeout) and left 115 without coverage.
  `ValueCodec` and `GeneratorPositioner` keep the one equivalent survivor each of step 4. The three
  server jobs each failed one test, `GeneratorProperties.theNextAllocationsAfterACopyNeverCollide`,
  on every server and only for an empty table with a source next value of 1:
  "value 1 (allocation 5) hands out id -3, not above the copied ids []". The test took 0 as the
  largest id of an empty table, and -3 is what POOLED would hand out from the value 1. There is no
  copied id to collide with, and Hibernate starts at 1 when its first value is the initial value.
  `2d18c54` compares with the copied ids only. The other integration tests passed, among them:
  * `TimeDigitsIT` on PostgreSQL, MariaDB, MySQL, SQL Server `time(7)` and Oracle (skipped there,
    no time type).
  * `CopyFaultIT.anUnpairedSurrogateIsReportedAndNeverCopiedSilently`: the plan warned with the
    row key on each server, and each run ended with status 1. PostgreSQL, MariaDB and MySQL stored
    `?` (`3f`), Oracle stored U+FFFD. SQL Server's windows-1252 column was refused by the code
    page check before the copy.
* DB copy tool, push (47544343080): failed while configuring the build, Maven Central answered 429
  Too Many Requests. Nothing ran.
* CI (47544343050): `:uPortal-events:test` failed four zone tests on JDK 25
  (`AggregationIntervalHelperImplZoneTest`, `AggregationIntervalJodaParityTest`), and the JDK 21
  job was cancelled after it. They fail the same way locally on JDK 21 and on `f3c9d78`, which
  this branch doesn't change in `uPortal-events`: the JDK's America/Havana rules now keep -04:00
  from 2026-11-01 where the tests expect -05:00. It belongs to the events topic.
* DB integration, manual (47544368328): passed.

On `4738a6a`:

* DB copy tool, manual (47552938658): passed. Each server job, both PIT jobs and the push job
  passed, `GeneratorProperties` included.
* DB copy tool, push (47552930658) and DB integration, push (47552930603): passed.
* CI (47552930583): the same four `uPortal-events` zone tests failed on JDK 25, and the JDK 21 job
  was cancelled after it. Landing 14 (`9104e88`, MOD-I450) fixes them on `feat/uportal-6`. This
  branch doesn't merge it, because the replay onto staging picks it up.

The last commit, this note, is docs only with `[skip ci]`, so it doesn't start any runs.
