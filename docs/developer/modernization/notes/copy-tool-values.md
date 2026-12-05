# Copy tool value conversion and generator tests

Branch `test/copy-tool-values` (uPortal only), from `feat/uportal-6` at `f3c9d78`.

## Report

Done, pending CI. Head `a900361` on `test/copy-tool-values` (uPortal only), from `f3c9d78`.

Commits:

1. `4c15e65` fix(db-migrate): refuse a generator position above the largest long
2. `617c910` fix(db-migrate): verify an unpaired surrogate apart from a question mark
3. `144b203` test(db-migrate): cover value conversion and generator positioning
4. `d0ca801` test(db-migrate): raise the copy tool's mutation score floor to 75 %
5. `a900361` docs(modernization): this note

Results:

* PIT on the copy tool core: 496 of 758 mutants killed (65 %) before, 626 of 782 (80 %) after.
  `ValueCodec` went from 59 mutants without coverage to none, and `GeneratorPositioner` from 36 to
  none. Each has one survivor left, and both are equivalent (step 4).
* The properties found two bugs, both fixed with a test that fails before the fix (step 5). A
  generator next to the largest long passed the check while its next ids were taken. A string with
  an unpaired surrogate verified as `?`.
* Open for the coordinator: whether the plan should refuse unpaired surrogates before the copy, and
  a SQL Server run for `time(7)` values with seven fraction digits.

Runs: RUNS_RESULT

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
of the new properties fail without the fix.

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
value. The plan's code page checks don't look for unpaired surrogates, because they take a UTF-8
target to store every character. Refusing these strings in the plan, before the copy, is an
open question for the coordinator.

### Found and left as they are

* HSQLDB's driver converts a `LocalDate` before 1582-10-15 through the Julian calendar, and each
  write moves the date by the difference (ten days in 1582). The copy then writes another date than
  it read. The verification reads both sides and reports it, which
  `aDateBeforeTheGregorianCalendarIsReportedNotCopiedSilently` checks. The round-trip properties
  generate dates from 1582-10-15 on.
* A timestamp read as a date (Oracle `DATE` or SQL Server `datetime` into a `DATE` column) keeps
  only its date part, and a time read from such a column keeps only its time. 5.17 stores date-only
  and time-only values there at midnight and on 1970-01-01, so nothing is lost for data the portal
  wrote. A value with another time part would lose it without a note.
* SQL Server `time` is written as `LocalTime.toString()`, which prints nine fraction digits when the
  seventh is not zero. No server run covers whether `time(7)` takes nine digits, since the
  integration values stop at microseconds. A SQL Server copy of a `time(7)` value such as
  `23:59:59.9999999` would answer it.
* Booleans in numbers: `getBoolean` reads any nonzero value as true, so a 2 in a `NUMBER(1)`
  boolean column arrives as 1 (or true). Hibernate reads it as true too.

## Step 4: the mutants after

The same PIT run on the branch head, before and after:

| Class | Before: killed, no coverage, survived | After: killed, no coverage, survived |
| --- | --- | --- |
| Copy tool core | 496 of 758 (65 %), 219, 43 | 626 of 782 (80 %), 112, 44 |
| `ValueCodec` | 86, 59, 2 | 167 (one by timeout), 0, 1 |
| `GeneratorPositioner` | 7, 36, 0 | 45, 0, 1 |

The fixes added 24 mutants. Test strength went from 92 % to 93 %. The survivors left in the two
classes are equivalent:

* `ValueCodec.truncateNanos`, `digits >= 9` changed to `> 9`. At 9 digits the loop multiplies by 1,
  and `nanos - nanos % 1` is `nanos`.
* `GeneratorPositioner.position`, `max > r.maxId` changed to `>=`. An equal max id is assigned again.

The mutant that changes `text`'s loop increment to `-1` never ends, and PIT counts its timeout as a
kill. The 112 mutants still without coverage are in other classes, mostly `TableVerifier`,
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
| MOD-I? | Copy tool | Fixed: a copied id within allocationSize of the largest long made the generator floor wrap around, and the positioner reported the generator as positioned. It now fails that generator with the max id. Found by `GeneratorPositionerRunProperties` |
| MOD-I? | Copy tool | Fixed: the verification normalized a string with an unpaired surrogate to the same bytes as `?`, so a UTF-8 target's `?` verified. Such strings now normalize to their UTF-16 units after a 0xFF byte. Open: refuse them in the plan, or copy them with a note |
| MOD-I? | Copy tool | Tests: `ValueCodec` and `GeneratorPositioner` mutants. PIT on the copy tool core killed 496 of 758 mutants before and 626 of 782 after (80 %). Both classes have one equivalent survivor left |
| MOD-I? | Copy tool | Open: SQL Server `time(7)` and a nine-digit fraction from `LocalTime.toString()`. No server run covers it |
