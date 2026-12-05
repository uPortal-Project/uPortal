# Handoff: nightly-failures (the uPortal half)

## Report

Ready for the uPortal-start runs. Each fix has a test that fails before it:

* `0eb93d0` fix(webcomponents): select arrows in right-to-left locales on Firefox and WebKit
* `79707c0` fix(groups): PAGS export of null values on Oracle
* `009351a` fix(db-migrate): the length check on an Oracle `LONG` column

Local module tests pass on JDK 21 and 25, and the web component suite passes. The other session runs
the nightly sets on uPortal-start's branch of the same name against this branch, and those runs
prove the fixes on Oracle, Firefox and WebKit. The uPortal push runs of this branch come next.

Beyond the brief:

* The PAGS description had the same fault, and its fix is in the same commit.
* The round trip test runs the real export and import path in `ImportExportContextTest`.
* The right-to-left browser test also covers `ar-XB` and `he`.

Open: a `build.cssTarget` that keeps `:dir()` is an owner decision (section 3). No processes of
this session are left running. The `upstream` remote was added to the local clone to read
upstream `master`.

## Scope

Branch `fix/nightly-failures` in uPortal, from `feat/uportal-6` at `f3c9d7864`. The uPortal-start
branch of the same name has the triage of the nightly sets of 2026-11-10
(`docs/developer/modernization/notes/nightly-failures.md` there). It found three bugs in uPortal.
This branch fixes them, each in its own commit with a test that fails before the fix.

| Nightly job | Cause | Commit |
| --- | --- | --- |
| Migration, in place: oracle-23, and copy: sqlserver-2019 to oracle-23 | PAGS export adds null text on Oracle | `fix(groups)` |
| Integration, G-migrate: oracle-xe-21 to hsqldb | the copy tool's length check calls `LENGTH()` on an Oracle `LONG` column | `fix(db-migrate)` |
| Integration, browsers: firefox and webkit | the build turns the select arrow's `:dir(rtl)` rule into `:lang()` selectors | `fix(webcomponents)` |

## 1. PAGS export on Oracle

### Cause

uPortal-start's base data, which sites start from, has the "All Users (PAGS)" group. Its test uses `AlwaysTrueTester` with an empty
attribute name and test value. Oracle stores an empty string as NULL, so on Oracle the getters
return null. `PersonAttributesGroupTestDefinitionImpl.toElement` passes the value to dom4j's
`addText`, which throws `IllegalArgumentException: Adding text to an XML document must not be
null`. `dataExport` of PAGS groups then fails.

The same fault was in `PersonAttributesGroupDefinitionImpl.toElement` for the description, a
nullable column too. A group saved with an empty description fails the same way on Oracle.

### Fix

Both `toElement` methods write an empty element for a null value (`Objects.toString(value, "")`),
for the attribute name, the tester class, the test value and the description. The group name and
member names come from a NOT NULL column.

A null exports as an empty element. The import script reads an empty element with
`valueOf()`, which gives `""`, and passes it to the DAOs. Oracle stores that as NULL again, the
value the source row held. The other databases store `""`, the value of their source row, since
there the value was never null. So export and import give the same row on every vendor.

### Import side and neighbouring export code

* The import (`import-pags-group_v4-1.crn` and `PersonAttributesGroupImportHelper`) never sees
  null: `valueOf()` of an empty or missing element is `""`. `addTest` calls
  `testerClass.replace(...)`, which is safe for `""`.
* `addText` is called nowhere else in uPortal's main code (`grep -rn "addText("`).
* The fragment definition export (`FragmentDefinition.toElement` and the DLM evaluators) writes
  nullable values as attributes with `addAttribute`. dom4j leaves an attribute out when its value
  is null instead of throwing, and the import reads a missing `value` attribute back as null
  (`PersonEvaluatorFactory.createAttributeEvaluator`). That round trip is already consistent, so
  this branch leaves it alone.

### Evidence

| Test | Before the fix | After |
| --- | --- | --- |
| `PersonAttributesGroupDefinitionImplTest.testToElementWritesNullColumnsAsEmptyElements` (uPortal-groups-pags) | fails, `IllegalArgumentException` from `group.toElement` | passes |
| `ImportExportContextTest.testPagsGroupWithNullColumnsExportsAndImportsAgain` (uPortal-webapp) | fails, `1 pags-group entities failed to export` | passes |

The second test runs the real `dataExport` and `dataImport` path of `importExportContext.xml`
(exporter, Cernunnos import script, import helper) with mocked DAOs. The group's description, the
attribute name and the test value start as null, as Oracle reads them. The test checks that the
import passes `""` for each and keeps the tester class.

The proof on Oracle is the Migration equivalence nightly job In place: oracle-23 on uPortal-start's
branch of the same name, which builds this branch. It may then show other differences on Oracle,
because no run has compared a 6.0 export on Oracle with the reference yet.

### For upstream

The bug is in 5.17.9 (the other session read the jar) and still on upstream `master` (`f7f0ad4`,
2026-11-20): `PersonAttributesGroupTestDefinitionImpl.java:154-156` and
`PersonAttributesGroupDefinitionImpl.java:250` call `addText` on the nullable values. A report
would contain:

* Title: dataExport of PAGS groups fails on Oracle.
* On Oracle, `./gradlew dataExport -Dtype=pags-group` fails for "All Users (PAGS)" and
  "Authenticated Users", which every site has, with `IllegalArgumentException: Adding text to an
  XML document must not be null` at `PersonAttributesGroupTestDefinitionImpl.toElement`. Their
  test has an empty attribute name and test value. Oracle stores an empty string as NULL, so the
  getters return null and dom4j refuses `addText(null)`. A group with an empty description fails
  the same way in `PersonAttributesGroupDefinitionImpl.toElement`.
* Seen in 5.17.9 and on `master`.
* Fix: write an empty element for a null value, which the import reads back as an empty string.
  The two `toElement` changes of this branch's `fix(groups)` commit apply to `master` as they are.
  Upstream has no `ImportExportContextTest`, so an upstream change would add the unit test only.

## 2. The copy tool's length check on an Oracle LONG column

### Cause

Before it writes anything, the copy tool checks that no source value is longer than its target
column, so that the copy doesn't fail half-way with some tables loaded (MOD-I164). It counts the
rows with `LENGTH(col) > n` on Oracle. HSQLDB's long text type holds 16777216 characters, so the
check runs for an HSQLDB target. `TOPIC.DESCRP` (Announcements) is a `LONG` column on Oracle, and
Oracle refuses every SQL function on a `LONG` (ORA-00932). G-migrate oracle-xe-21 to hsqldb
failed with:

```text
SELECT COUNT(*) FROM "UPORTAL"."TOPIC" WHERE LENGTH("DESCRP") > 16777216
ORA-00932: inconsistent datatypes: expected CHAR got LONG
```

### Fix

For every `LONG` source column on Oracle, found by its type, the check reads the non-null values row by row and counts
those with more code points than the target holds. Oracle's `LENGTH` counts characters, so the
count is the same. The check keeps its purpose, and a value that doesn't fit still stops the
plan before anything is written. `IS NOT NULL` is allowed on a `LONG`, and the code page check
already uses it on such columns. A `LONG RAW` column is binary, and the length check covers text
only, so nothing changes for it. The NOT NULL check never applies a function to an Oracle source
column, because Oracle has no empty strings.

### Evidence

Equivalence run 47533546049 then failed on a second `LONG` column,
`NEWS_PARAMETER.NEWS_PARAMETER_VALUE`, which the fix covers too.

`TargetConstraintChecksTest.oracleLongColumnsAreMeasuredRowByRow` (uPortal-db-migrate) describes
the HSQLDB fixture as an Oracle schema with `UP_THING.TITLE` and `UP_THING.CODE` as `LONG`
columns, against target columns of 5 and 2 characters. Its JdbcTemplate refuses a function on
those columns with ORA-00932, as Oracle does. Before the fix the check fails with that error.
After it, the plan has one error for each column, the same ones the HSQLDB check gives.

The proof on Oracle is the G-migrate oracle-xe-21 to hsqldb job of the Integration nightly set on
uPortal-start's branch of the same name.

## 3. The select arrow in right-to-left locales on Firefox and WebKit

### Cause

`bootstrap.scss` put the select arrow on the left with `select.form-control:dir(rtl)`. The
build's CSS minifier turns `:dir()` into a list of `:lang()` selectors for the browsers that
`build.target: 'es2023'` implies, and the built `shared-*.js` holds
`select.form-control:is(:lang(ae),:lang(ar),...,:lang(yi))`. Firefox and WebKit don't match
`:lang()` inside a shadow root, so the arrow stayed on the right, over the start of the value,
in Arabic and Hebrew. The component tests run on Chromium, which matches `:lang()` there. Vite's
test server doesn't lower the CSS either. The tests passed.

### Fix

The rule is now `:host([dir='rtl']) select.form-control`. `UpElement.willUpdate` sets `dir` on every
component's host from its locale (MOD-D51), and the minifier leaves the selector as it is. The
host gets `dir` from the component's own locale. A page with `<html lang="ar-XB" dir="rtl">` and
no `locale` attribute gives the component that locale through `lang`. No
`:lang()` list is kept: it matched only in Chromium, and the new selector covers Chromium too.

The other way would be a `build.cssTarget` of browsers that have `:dir()` (all the supported ones
do, `docs/SUPPORTED_BROWSERS.md`). I tried `['chrome120', 'edge120', 'firefox121', 'safari17']`:
it keeps `:dir(rtl)`, and it also drops vendor prefixes and fallbacks in about a dozen other
Bootstrap rules. That is a wider change for the owner to decide, so this branch doesn't make it.

### The same pattern elsewhere

The new test builds every component, and the output doesn't contain another `:lang()`. The only other
`:dir(rtl)` (`.mirror-rtl` in `shared-styles.ts`) is in a Lit `css` literal, which the build
doesn't transform, and it stays `:dir(rtl)` in the output. Firefox matches `:dir(rtl)` in a shadow
root (checked by the other session in Firefox 157).

### Evidence

| Test | Before the fix | After |
| --- | --- | --- |
| `src/lib/styles/built-styles.unit.test.ts` (new): runs `vp build` in memory and fails on any `:lang()` in the built code | fails, lists the 19 `:lang()` selectors | passes |
| `up-popular-portlets.browser.test.ts`, "right to left" (Chromium): now also `ar-XB` and `he` | passes (Chromium matched the old rule) | passes |

Local browser runs used Chromium revision 1243 (`/opt/pw-browsers`) under Playwright 1.64, which
expects 1248, through a symlink tree in `PLAYWRIGHT_BROWSERS_PATH`. The proof on Firefox and
WebKit is the Browsers: firefox and Browsers: webkit jobs on uPortal-start's branch of the same
name (`tests/ux/i18n/pseudo-locales.spec.ts`, "select arrows").

## Local runs

| Run | Result |
| --- | --- |
| JDK 21: `uPortal-db-migrate`, `uPortal-groups-pags`, `uPortal-webapp` tests | 136, 36 and 495 tests (76 skipped), all passed |
| JDK 25 (`--rerun`): the same three modules | the same counts, all passed |
| JDK 21: `spotbugsMain` of `uPortal-db-migrate` and `uPortal-groups-pags`, `spotlessApply` | passed, and the formatter left the files unchanged |
| `npm run test` in `uPortal-webcomponents` (Chromium 1243) | 51 files, 1536 tests passed, coverage thresholds met |
| `vp check` | passed |

## CI runs on 2388b2c

| Run | Result | What it covers |
| --- | --- | --- |
| DB integration 47536189214 | passed | `uPortal-webapp:test`, `ImportExportContextTest` included, on PostgreSQL 18, MariaDB 12.3 and SQL Server 2025 |
| DB copy tool 47536189258 | passed | the copy tool's integration tests on real servers. They don't include the unit test `TargetConstraintChecksTest` |
| CI 47536189257 | failed | the JDK 25 cell (job 145726356735) stopped at `uPortal-events:test`, the known Havana zone tests that `fix/aggregation-zone-tests` fixes. Fail-fast cancelled the JDK 21 cell, which runs the web component tests and SpotBugs. Attempt 2 cancelled it again within a second (job 145742691970) |

The CI matrix hasn't run the `uPortal-groups-pags` and `uPortal-db-migrate` unit tests or the web
component tests yet. They need a CI run after the zone fix is merged into the integration branch
and then into this branch. The local runs above cover them meanwhile.

## uPortal-start runs

| Run | Job | Result |
| --- | --- | --- |
| Integration nightly 47535788504 (built uPortal 3e99142) | Browsers: webkit, 145724689476 | passed |
| the same | Browsers: firefox, 145724689578 | passed, 368 tests, "up-popular-portlets in ar-XB is translated, unclipped and mirrored" on the first attempt |
| the same | G-migrate oracle-xe-21 pairs | pending |
| Migration equivalence nightly | In place: oracle-23, Copy: sqlserver-2019 to oracle-23, Copy: oracle-xe-21 to hsqldb | pending |

The Firefox and WebKit jobs prove the select arrow fix in both engines. The results of the jobs
on Oracle go here when the other session sends them.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I462 | PAGS `dataExport` failed on Oracle for every site, because Oracle reads the empty attribute name and test value of "All Users (PAGS)" back as NULL, and `toElement` passed null to dom4j's `addText`. A null description failed the same way. In 5.17.9 and on upstream `master`. **Fixed** (`fix(groups)`): an empty element for null, which the import reads back as `""`. `PersonAttributesGroupDefinitionImplTest` and `ImportExportContextTest` fail before the fix. Upstream candidate (`notes/nightly-failures.md`) |
| MOD-I463 | The copy tool's length check failed on an Oracle source with a `LONG` column (`TOPIC.DESCRP`) and an HSQLDB target, because Oracle refuses `LENGTH()` on `LONG` (ORA-00932). **Fixed** (`fix(db-migrate)`): such values are measured row by row. `TargetConstraintChecksTest` fails before the fix |
| MOD-I464 | `up-popular-portlets` kept its select arrows on the right in right-to-left locales on Firefox and WebKit: the build turned the `:dir(rtl)` rule into `:lang()` selectors, which those engines don't match in a shadow root. **Fixed** (`fix(webcomponents)`): `:host([dir='rtl'])`. `built-styles.unit.test.ts` fails on any `:lang()` in the built code |
