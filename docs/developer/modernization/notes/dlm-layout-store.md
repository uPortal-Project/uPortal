# Characterization tests of the DLM layout store

Branch `test/dlm-layout-store` in uPortal, from the integration tip `f3c9d7873`. Tests only: no
product code changes.

## Report

Done and reviewed. The second push fixes what the first CI round found on the other databases, and its DB integration run passed on all five vendors (see "CI"). The new test class pins what `RDBMDistributedLayoutStore` and
`RDBMUserLayoutStore` read, save, import and export today, on a real database, and runs on every
vendor of the DB integration workflow without a workflow change.

* Coverage of the two store classes and the `dlm` package went up as in the table below.
  `RDBMDistributedLayoutStore` went from 0 to 652 of 934 lines.
* 24 faults were seeded in the product code. 23 were caught. The one left is dead code (F18).
* Behavior that looks like a bug is pinned as it is and marked "Questionable" in the tests (Q1 to
  Q4 below). A deleted portlet takes the rest of its column with it at the next save (Q1), and the
  export leaves out the preferences of the portlets on a user's own tabs (Q2). Both lose user data
  and are on upstream `master` too.

Runs and their results: see "CI" below.

## Why

The plan audit (`notes/plan-audit.md`, branch `test/plan-audit`) measured 6.5 % unit coverage in
`layout/dlm`, with `RDBMDistributedLayoutStore` at 0 of 943 lines. That class and
`RDBMUserLayoutStore` keep every user's layout in hand-written JDBC. They caused concurrency bugs
this autumn (MOD-I361, MOD-I399, MOD-I406, MOD-I427 and the layout save lock), and the Hibernate 6
and Jakarta steps will move the transaction code around them. Only Playwright specs and the HTTP
replay checked them.

## The test class

`RDBMDistributedLayoutStoreCharacterizationTest` (uPortal-webapp, package
`org.apereo.portal.layout.dlm`) runs the store as the portal wires it
(`rdbmDistributedLayoutStoreTestContext.xml`): the real `RDBMDistributedLayoutStore`,
`FragmentActivator`, `FragmentDefinitionUtils`, `RDBMConfigurationLoader`,
`NodeReferenceFactory`, the JPA stylesheet DAOs and the `portal.properties` of uPortal-webapp. Users,
portlet definitions, fragment definitions, portlet entities and the authorization service are
mocks that answer from the test's own data.

The data is the portal's own, copied from uPortal-start commit `56c8c36` (Apache 2.0, header kept
or added). They are the system layout, the quickstart Welcome and favorites fragment layouts and
the migration-equivalence fixture. That fixture is the `fixture-lo` fragment and `fixture-zoe`'s
layout as 5.17.9 exported it after her changes: a renamed tab, a deleted and a moved portlet, a
new tab and a favorite. Each test imports them through `importLayout`, as `dataInit` does. The fragment
audiences are "all users", because the group service isn't in the test.

The layout tables come from the 5.17 schema of the database the test runs on
(`org/apereo/portal/hibernate/ddl/<vendor>.sql`). The DB integration workflow runs all of
uPortal-webapp's tests, so these run on PostgreSQL, MariaDB, SQL Server, MySQL and Oracle. The
goldens are recorded on HSQLDB with `GoldenFiles`, and the test reads each golden line as the
database would return it: SQL Server converts the text of its `varchar` columns to its code page (MOD-I372),
and Oracle stores an empty string as null.

On MySQL and MariaDB the store needs `lower_case_table_names=1`, as the portal does (MOD-I73):
some of its SQL names tables in lower case (`up_user`) and most in upper case. The DB integration
containers can't set that server option. Where table names are case sensitive, the test creates
the tables with lower-case names and upper-case views over them.

The test does what the portal does at startup and in a request:

* `DatabaseMetaDataImpl` checks for outer join support at startup with a query on `UP_USER`. The
  test creates the tables after the context starts, so it runs that check again and asserts it
  passes. Without it the store reads folder parameters through its other path (see Q4).
* A request reads the layout with an entity manager open (`OpenEntityManagerInViewFilter`). The
  store updates stylesheet preferences while it reads, and without an open entity manager that
  update fails with "detached entity passed to persist". The test opens one around each read. The
  Hibernate steps must not close it before the request ends.

| Test | What it pins |
| --- | --- |
| `readsTheMergedLayoutOfAFragmentSubscriber` | zoe's merged layout and fragment preferences (golden `dlm/zoe-merged-layout.txt`) |
| `storesTheImportedLayoutsAsTheseRows` | the rows the import writes for zoe and a fragment owner (`dlm/imported-rows.txt`) |
| `savingTheReadLayoutWritesTheSameRows` | read, save, read gives the same rows and layout. The DLM save ignores the document it is given |
| `firstSignInCopiesTheTemplateProfileAndShowsTheFragments` | profile copy, layout from the system template, rows before and after the first save (`dlm/first-sign-in.txt`) |
| `exportGivesBackTheImportedFiles` | export equals the file from uPortal-start for zoe, a fragment owner and system (`dlm/export-differences.txt`, no differences) |
| `importOfAnExportWritesTheSameRows` | re-import of an export writes the same rows |
| `portletThatNoLongerExists` | placeholder channel, save drops the node (`dlm/missing-portlet.txt`) |
| `deletedPortletTakesItsFollowingSiblingsWithItOnSave` | Q1 (`dlm/missing-portlet-siblings.txt`) |
| `importOfAPortletThatDoesNotExist`, `importOfAnUnknownUser` | the import's error messages, rows unchanged |
| `fragmentThatWasRemoved` | Q3 (`dlm/removed-fragment.txt`) |
| `profiles` | lookup, copy, update, system profiles, unknown profile name |
| `nodeFlagsAreReadFromTheirOwnColumns` | hidden, immutable and unremovable columns, read and saved |
| `importOfAStructureAttributeOnAFragmentNode` | a structure attribute on a fragment node is stored under its noderef |
| `exportOfAPortletThatNoLongerExists` | the export writes the placeholder channel (`dlm/export-missing-portlet.txt`) |
| `fragmentOwnersOwnLayout` | an owner's view: hidden folders kept, deleted portlet left out (`dlm/fragment-owner-layout.txt`) |
| `portletPreferencesThroughExportAndImport` | Q2 (`dlm/portlet-preferences.txt`) |
| `newNodeIds` | channel, folder and directive ids share `UP_USER.NEXT_STRUCT_ID` |
| `subscriberPreferenceEqualToTheFragmentsIsRemovedOnRead` | a read removes a user's stylesheet value that equals the fragment's |

## Questionable behavior (pinned, not fixed)

* **Q1. A deleted portlet takes its following siblings with it.** `saveStructure` returns 0 for a
  channel whose portlet no longer exists before it saves the channel's next sibling. The parent's
  child pointer then ends the list there, so every node after the deleted portlet in that folder
  is gone after the next save. In the test, zoe loses her position set, so the xkcd portlet she
  moved goes back to its fragment column. A portlet of her own after it would be lost. Same code
  on upstream `master` (`RDBMDistributedLayoutStore.java:1735`).
* **Q2. The export drops the preferences of portlets on the user's own tabs.** `exportLayout`
  looks up each portlet entity's node after `getExportLayoutDom` has removed the `ID` attributes
  of a non-owner's layout, so only entities on fragment nodes are found. The import then deletes
  the user's other entities. Checked by keeping the ids (seeded change F21): snappy's preference
  then appears in the export. Same order on upstream `master`.
* **Q3. A read drops a user's changes to a fragment they no longer get.** When a fragment is
  removed, or its audience stops including the user, the merge cleans the user's layout and the
  read saves it: the delete of the Welcome calendar and the whole tab order are gone, and the
  favorites fragment's column order too. They don't come back with the fragment.
* **Q4. Folder parameters depend on the startup check.** Without outer join support, the store
  loads parameters for channels only, so folders lose `dlm:origin` and every `dlm:` restriction.
  Every supported database has outer joins, but the check runs once at startup and fails quietly
  when its query fails. The test asserts it passed.
* Smaller: the export's step that drops channels without an fname can never match, because the
  placeholder channel of a deleted portlet has the fname `DLMStaticMissingChannel`. The export
  writes that placeholder, and the import refuses it (`exportOfAPortletThatNoLongerExists`).

## Seeded faults

Each fault was applied to the product code and the class was run. Then `git checkout` reverted
the change. Script: `faults.py` in the session scratchpad, not committed.

| Fault | Caught by |
| --- | --- |
| F1 `dlm:` attributes of a node not saved | 7 tests, among them `storesTheImportedLayoutsAsTheseRows`, `readsTheMerged…` |
| F2 hidden read from the immutable column | `nodeFlagsAreReadFromTheirOwnColumns` |
| F3 export drops `dlm:moveAllowed` of channels | `exportGivesBackTheImportedFiles` |
| F4 import sets `next_struct_id` one lower | 5 tests, among them `storesTheImportedLayoutsAsTheseRows` |
| F5 copied profile keeps the template's layout id | `firstSignIn…` |
| F6 first save leaves the profile's layout id at 0 | 11 tests |
| F7 fragment node ids not prefixed in preferences | `readsTheMerged…`, `subscriberPreference…` |
| F8 user value equal to the fragment's kept | `subscriberPreference…` |
| F9 `NEXT_STRUCT_ID` goes up by 2 | `newNodeIds` |
| F10 `updateUserProfile` swaps the theme and structure ids | `profiles` |
| F11 merge changes not saved | `savingTheReadLayout…`, `fragmentThatWasRemoved` |
| F12 export keeps `dlm:plfID` | `exportGivesBackTheImportedFiles` |
| F13 import gives an incorporated node no `ID` | `importOfAStructureAttributeOnAFragmentNode` |
| F14 save skips `LST_CHAN_UPDT_DT` | 4 tests |
| F15 missing portlet's siblings saved (a fix of Q1) | `deletedPortletTakesItsFollowingSiblingsWithItOnSave` |
| F16 first sign-in reads the user, not the template | `firstSignIn…` |
| F17 unknown portlet on import dropped | `importOfAPortletThatDoesNotExist` |
| F18 export keeps channels without an fname | none: dead code, see above |
| F19 owner's view keeps deleted portlets | `fragmentOwnersOwnLayout` |
| F20 folder parameter rows not read | 13 tests: the import fails with a null pointer |
| F21 export keeps database ids | `portletPreferences…`, `exportOfAPortletThatNoLongerExists` |
| F22 export skips preferences | `portletPreferences…` |
| F23 import keeps entities not in the file | `portletPreferences…` |
| F24 save writes hidden to the immutable column | `nodeFlagsAreReadFromTheirOwnColumns` |

The first round left F2, F10, F13 and F19 uncaught. Tests were added for each and the faults run
again. F24 came from the review: the flags test checked only the read, and now saves too.

## Coverage

JaCoCo line coverage of `uPortal-layout-impl`, from its own tests and uPortal-webapp's
`org.apereo.portal.layout.*` tests, without and with the new class (local, JDK 21, HSQLDB). The
audit's whole-build numbers were 216 of 3342 lines for `dlm` and 0 of 943 for the store.

| Code | Before | After |
| --- | --- | --- |
| `RDBMDistributedLayoutStore` | 0 of 934 | 652 of 934 (69.8 %) |
| `RDBMUserLayoutStore` | 142 of 577 (24.6 %) | 470 of 577 (81.5 %) |
| package `layout/dlm` | 124 of 3156 (3.9 %) | 1448 of 3156 (45.9 %) |
| package `layout/simple` | 162 of 637 | 514 of 637 |
| `FragmentActivator`, `PLFIntegrator`, `ILFBuilder`, `NodeReferenceFactory` | 0 % | 76 %, 68 %, 65 %, 81 % |
| `DistributedLayoutManager` | 10 % | 10 % |

## Still untested

* `DistributedLayoutManager` (the layout manager the UI calls to add, move and delete nodes), and
  most of `EditManager`, `DeleteManager`, `PositionManager` and the parameter edits.
* Concurrency: two sessions of one user reading and saving at once. `RDBMUserLayoutStoreConcurrencyTest`
  still covers only the save lock.
* The import of a `profile` element, the import with `errorOnMissingUser=false` (user creation),
  the import and export caches, `getFragmentLayoutCopies`, `getFragmentNodeInfo`, the corrupt
  layout check, structure parameter overrides of a portlet definition, and the outer join
  fallback path.
* Group audiences: every fragment applies to every user here.

## CI

First push, head `798d4933b`:

* CI 47539969721: JDK 25 failed on the four known time zone tests in `uPortal-events`
  (`AggregationIntervalHelperImplZoneTest`, `AggregationIntervalJodaParityTest`, being fixed on
  `fix/aggregation-zone-tests`). JDK 21 was cancelled with it, so uPortal-webapp's tests didn't
  run there. DB copy tool 47539969842 passed.
* DB integration 47539980445 (manual, five vendors and the canaries): PostgreSQL 18 and the
  PostgreSQL 19 canary passed. The new class failed elsewhere, for test reasons:
  * MySQL 9.7, MariaDB 12.3 and the MySQL 26 and MariaDB 13 canaries: `Table 'uportal.up_user'
    doesn't exist`. The table names are case sensitive there (see above).
  * Oracle 23: the row goldens of four tests, where an empty `NAME` or `TYPE` reads back as null.
    The merged layouts and the export matched.
  * SQL Server 2025: the export test compared the exported names, converted to the code page, with
    the file's. Every other test matched.

Second push, head `5f7cd0fb3`: the fixes above and the save check of the node flags.

* DB integration 47546768865 (manual): every job passed. PostgreSQL 18, MariaDB 12.3, SQL Server
  2025, MySQL 9.7, Oracle 23, and the PostgreSQL 19, MariaDB 13 and MySQL 26 canaries.
* CI 47546741077: JDK 25 failed on the same four known time zone tests in `uPortal-events`, and
  JDK 21 was cancelled with it. uPortal-webapp's tests didn't run in this workflow. Locally the
  whole uPortal-webapp suite passed with the new class (JDK 21, HSQLDB).
* DB copy tool 47546741084 passed.
* The independent review (session_01R6xxMnQSVTkWiqQMSMYVVa) approved `5f7cd0fb3`, on condition
  that these runs pass and are recorded here.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I528 | Tests | `RDBMDistributedLayoutStoreCharacterizationTest` pins what `RDBMDistributedLayoutStore` reads, saves, imports and exports on each vendor, with the portal's own layout files and a 5.17 export (`notes/dlm-layout-store.md`). Coverage of `RDBMDistributedLayoutStore` went from 0 to 652 of 934 lines. 23 of 24 seeded faults are caught. The other is dead code. |
| MOD-I529 | Layout | A layout node whose portlet was deleted is dropped at the next save together with every node after it in the same folder (`saveStructure` returns before it saves the next sibling). Pre-existing, also on upstream `master`. Pinned in `deletedPortletTakesItsFollowingSiblingsWithItOnSave`. Open. |
| MOD-I530 | Import/export | The layout export leaves out the portlet preferences of the user's own portlets, because it removes the node ids before it resolves each entity's node. The import then deletes those entities. Pre-existing, also on upstream `master`. Pinned in `portletPreferencesThroughExportAndImport`. Open. |
| MOD-I531 | Layout | When a fragment is removed or stops applying to a user, the next read saves the user's layout without the delete and position directives for that fragment. The tab order goes with them. Pinned in `fragmentThatWasRemoved`. Open: is it intended? |
