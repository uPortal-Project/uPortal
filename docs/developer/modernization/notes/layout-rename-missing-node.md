# Layout actions on a node another session removed

Branch `fix/layout-rename-missing-node` in uPortal. It starts from `test/dlm-layout-store`
(`5f7cd0fb3`), whose test context and fixtures its two-session tests use, so it lands after that
topic. Owner decision (17:29 UTC): fix only the 500 on rename and record the lost edit.

## Report

Done, waiting for CI. Layout actions that name a node the user's layout no longer has now answer
400 and leave the layout as it is. Before, they answered 500, most with a stack trace. The
last-save-wins behavior is unchanged and pinned by a test.

## Cause

One user signed in twice (`test/two-session-specs` in uPortal-start). A session holds a separate copy
of the user's personal layout (the PLF on the session's person), while all sessions share the
cached merged layout. Both sessions added a tab and saved. A save writes that session's whole PLF,
so the later save replaced the stored layout without the earlier session's tab. After the next
sign-in evicted the cached layout, the earlier session read the layout again, without its tab.
Its page still showed the tab. In the portal the servlet calls the
`TransientUserLayoutManagerWrapper` around the session's `DistributedLayoutManager`.
`DistributedLayoutManager.getNode` throws a `PortalException` for an id the layout doesn't have,
and the wrapper turns that into null. `renameTab` passed the null to `canUpdateNode`, which failed
with a `NullPointerException` (`TransientUserLayoutManagerWrapper.java:228`). That is the error in
the portal's log in the reproduction by the `test/two-session-specs` session (uPortal-start,
`tests/ux/smoke/two-session-tab-rename.red.spec.ts`, and by hand with curl on the tip `f3c9d787`).

## Change

`UpdatePreferencesServlet` checks the node ids of each action first (`isMissing`, which skips a
blank optional id such as `addFolder`'s `siblingId=""`). A node that `getNode` doesn't find (null
from the wrapper, or a `PortalException` without it) gets the answer `updateAttributes` already gave for an unknown node: status
400 and `{"error": "Unable to locate node with id: <id>"}`. The servlet returns before it changes
or saves the layout. The
log leaves the id out, since it comes from the request (SpotBugs `SECCRLFLOG`).

`renameTab`, `updateAttributes` and `addFolder` look the node up once and use that lookup, so a
node that goes between the check and the action can't fail them. `updateAttributes` lost its
null check, which could no longer be reached (SpotBugs `RCN`). The other actions check the id and
then pass it to the layout manager, which looks the node up again. If another session's save and
a sign-in evict the cached layout between the two lookups, the action still answers 500, and
nothing is saved. Closing that window means catching the failure in each action. The owner's
decision limits this topic to the 500 on rename, so it is left open, with a LOG row.

| Action | Before, for a node that is gone | After |
| --- | --- | --- |
"Escapes" means an exception leaves the servlet, and the portal answers 500 with its HTML error
page.

| Action | Before, for a node that is gone (through the wrapper) | After |
| --- | --- | --- |
| `renameTab` | 500, `NullPointerException` in `canUpdateNode` escapes | 400 |
| `updateAttributes` | 500, `NullPointerException` (`isEditAllowed` on null) escapes | 400 |
| `addFolder` (target or sibling) | 500, `NullPointerException` (`isAddChildAllowed` on null) escapes | 400 |
| `changeColumns` (tab) | 500, `PortalException` from `getChildIds` escapes | 400 |
| `moveElement`, `movePortlet` (source or destination) | 500, an exception escapes | 400 |
| `movePortletAjax` (source or neighbor) | 500, `NullPointerException` escapes | 400 |
| `addPortlet` (destination tab or column) | 500, `NullPointerException` escapes | 400 |
| `removeElement` | 500 through `handlePersistError` ("Unable to save attribute changes") | 400 |
| `moveTab` | 500 through `handlePersistError` | 400 |

Not changed: `updatePermissions` already answered 400 (`{"error": "Invalid node id <id>"}`)
through the wrapper's null, and a test now pins it. `removeByFName` takes an fname, `addFavorite`
and `removeFavorite` take portlet ids and find the favorites folder themselves, `addTab` adds under
the root, and `chooseSkin` takes no node.

`UpdatePreferencesServletTest.testMovePortletAjax` expected a `NullPointerException` from a layout
manager without nodes. That request now gets the 400 for a missing node, and the test checks it.

A site notices only that an error page becomes a 400 answer with a JSON body.

## Evidence

* `UpdatePreferencesServletMissingNodeTest` (uPortal-api-rest): one test per action above, through a
  real `TransientUserLayoutManagerWrapper` around a layout manager that answers for the missing
  node as `DistributedLayoutManager` does. On the old servlet the 10 tests of changed actions fail
  (`renameTab` with the portal's `NullPointerException`), and `updatePermissions` passes. After the
  fix all 11 pass, and so do the module's other tests. Also tested: a layout manager that answers
  null for the node (`renameTabWhenTheLayoutManagerAnswersNull`), and `addFolderWithABlankSibling`,
  which got 400 at `2f3d86760` and adds the folder now.
* `RDBMDistributedLayoutStoreCharacterizationTest` (uPortal-webapp), two new tests with two real
  `DistributedLayoutManager` instances for one user, which share one layout cache:
  * `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`: the stored rows and a new
    sign-in have the later session's tab only.
  * `renameOfATabAnotherSessionsSaveRemovedAnswers400`: the earlier session renames its tab
    through `renameTab` and the wrapper. Before the fix: the `NullPointerException` from the portal's
    log. After: 400 with the body above, and the stored rows are unchanged.
* `spotbugsMain` and `spotlessCheck` of uPortal-api-rest pass.

## HTTP replay

This topic has no replay run. Guide section 2 requires one, and an entry in
`tests/replay/intended-differences.json`, for a change to a status code. The replay sends one
session's requests against a portal, and this change affects only a request for a node that
another session's save removed, which the replay doesn't send. So no response in the replay
changes, and there is nothing to register. Running it here needs a uPortal-start branch, which
this session can't push. Whether to run it is up to the coordinator.

## CI

To be added after the push.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I? | Layout | When one user has several sessions, each saves its own copy of the user's layout, so a later save from one session replaces an earlier session's edit, as in 5.17 (owner decision 2026-12-05: keep it). Pinned in `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`. Open, by decision. |
| MOD-I? | API | The layout actions that check a node id and then pass it on (`removeElement`, `moveElement`, `movePortletAjax`, `moveTab`, `changeColumns`, `addPortlet`) still answer 500 if another session's save and a sign-in remove the node between the check and the action. The layout is left as it was. Open, outside the owner's scope for `fix/layout-rename-missing-node`. |
| MOD-I? | API | A layout action on a node another session's save removed answered 500, most with a stack trace (`renameTab`, `moveElement`, `addPortlet` and others). **Fixed** on `fix/layout-rename-missing-node`: 400 with the body `updateAttributes` used for an unknown node, and the layout is left as it is. |
