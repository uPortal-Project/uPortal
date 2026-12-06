# Layout data loss on save and on export

Branch `fix/layout-data-loss` in uPortal. Owner decision (20:44 UTC): fix the two layout
data-loss bugs that the DLM characterization tests found, which 5.17 and upstream `master` also
have. The branch starts from `test/dlm-layout-store` (`c101f0aaa`), whose tests pinned both bugs,
so it lands after that topic. It doesn't need `fix/layout-rename-missing-node`.

## Report

Done, waiting for CI. One commit per bug, each with a test that failed before the fix and a
section in `docs/UPGRADING-6.0.md`. Both fixes change only `RDBMDistributedLayoutStore`, and the
same code is on upstream `master`, so they can go upstream as they are. An upstream pull request
would need its own test, since the characterization test class and its fixtures are on this
project's branches only.

## Q1: a deleted portlet took the rest of its column with it

`RDBMDistributedLayoutStore.saveStructure` saves a folder's children as a list: each node is saved
after its next sibling, and its row points to that sibling. For a channel whose portlet definition
no longer exists, it returned 0 before it saved the next sibling. The folder's list ended at that
node, and every node after it in the folder was gone after the next save of the user's layout.
That includes other portlets in the column and the user's position directives there.

Fix (`549bdcb3a`): drop only the deleted portlet's node, and return the save of its next sibling
in its place.

Test: `deletedPortletKeepsItsFollowingSiblingsOnSave`, formerly
`deletedPortletTakesItsFollowingSiblingsWithItOnSave`. Zoe's second column holds
`fixture-rich-content` and then her position set, which places the `xkcd` portlet she moved there.
With `fixture-rich-content` deleted, the test checks that the column's row points to the
position set and that the position set's rows are kept. Before the fix it failed with the
column's `child=0`. The golden `dlm/missing-portlet-siblings.txt` gains the position set's three
rows.

The review asked for `twoDeletedPortletsInARowKeepTheNodesAfterThem` (two deleted
portlets ahead of an existing portlet and the position set, which are kept. It fails without the
fix) and `deletedPortletThatIsTheOnlyChildLeavesItsFolderEmpty` (the folder stays, without a
child, as it did before the fix).

## Q2: the export left out the preferences of a user's own portlets

`RDBMDistributedLayoutStore.exportLayout` names each portlet entity's node by pathref
(`NodeReferenceFactory.getPathrefFromNoderef`). For a node of the user's own layout, that looks the
node up by its `ID` attribute in the exported layout. `getExportLayoutDom` had already removed
the `ID` attributes for every user who doesn't own a fragment, so only entities on fragment nodes were
found. The others were left out with a warning, and importing the file then deleted them
(`importLayout` deletes the entities that the file doesn't name).

Fix (`0c8d06647`): `getExportLayoutDom` keeps the ids, and `exportLayout` removes them
(`removeSyntheticIds`) after the preferences are matched. The exported file is otherwise the
same: `exportGivesBackTheImportedFiles` still doesn't find a difference from the files from uPortal-start.

Test: `portletPreferencesThroughExportAndImport`. Before the fix it failed: the export had no
entry for snappy's `color`. The golden `dlm/portlet-preferences.txt` gains that entry, and
after the import the entity `n12` has `color=[red, blue]` again.

## Evidence

* Each test failed before its fix and passes after (local, JDK 21, HSQLDB).
* `RDBMDistributedLayoutStoreCharacterizationTest` passes (21 tests). uPortal-layout-impl's tests
  and its `spotbugsMain` pass.

## The two-session lost edit

Not part of this topic. The coordinator's message also pointed to the two-session specs' lost-edits case,
which is the last-save-wins behavior between two sessions of one user. The owner kept that
behavior at 17:29, and neither fix changes it. I asked the coordinator whether it is now in scope.

## CI

To be added after the push.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I529 | Layout | A layout node whose portlet was deleted was dropped at the next save together with every node after it in the same folder, as in 5.17 and upstream `master`. **Fixed** on `fix/layout-data-loss` (`549bdcb3a`): only the deleted portlet's node is dropped. Test `deletedPortletKeepsItsFollowingSiblingsOnSave`. |
| MOD-I530 | Import/export | The layout export left out the portlet preferences of the user's own portlets, and the import of that file then deleted them, as in 5.17 and upstream `master`. **Fixed** on `fix/layout-data-loss` (`0c8d06647`): the node ids are removed after the preferences are matched. Test `portletPreferencesThroughExportAndImport`. |
