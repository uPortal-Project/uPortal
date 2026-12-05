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

`renameTab`, `updateAttributes` and `addFolder` look the node up once and use that lookup. The
other actions check the ids, and the layout manager looks the node up again when it changes the
layout. Another session's save and a sign-in can remove the node in between. Where each action
changes the layout, a failure is now caught: if one of the request's nodes is gone by then, the
action answers the same 400 (`goneSinceCheck`), and otherwise the failure is thrown again as
before. Every such failure comes before `saveUserLayout`. The stored layout stays as it was.
A node that the request removes itself doesn't count: `removeElement` checks only the failure of
`deleteNode`, so a failed save still answers 500 through `handlePersistError`, and
`changeColumns` leaves out the columns it has already deleted (tests
`removeElementWhoseSaveFails` and `changeColumnsFailureAfterItsOwnDelete`).
The session's layout in memory can keep part of the change, as before this topic. Examples are
the portlets that `changeColumns` moved out of a deleted column before it failed, and the column
that a move to an empty tab adds first. The session's next save writes those edits.
`updateAttributes` lost its null check, which could no longer be reached (SpotBugs `RCN`).

`docs/UPGRADING-6.0.md` has the section "Layout actions on a node the layout no longer has answer
400", with the log line that replaces the stack trace.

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
* The same class, for a node that goes after the check: one test per action that catches
  (`…OfANodeThatGoesAfterTheCheck`, 8 tests), where the first lookup finds the node and the later
  ones don't. All 8 fail at `cb34e9235` (an escaping `PortalException`, or 500) and pass now.
  `otherFailuresAreThrownAsBefore` shows that a failure with every node still there is thrown as
  before.
* `RDBMDistributedLayoutStoreCharacterizationTest` (uPortal-webapp), two new tests with two real
  `DistributedLayoutManager` instances for one user, which share one layout cache:
  * `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`: the stored rows and a new
    sign-in have the later session's tab only.
  * `renameOfATabAnotherSessionsSaveRemovedAnswers400`: the earlier session renames its tab
    through `renameTab` and the wrapper. Before the fix: the `NullPointerException` from the portal's
    log. After: 400 with the body above, and the stored rows are unchanged.
* `spotbugsMain` and `spotlessCheck` of uPortal-api-rest pass.

## HTTP replay

The replay sends one request this change answers differently. Its routes
(`tests/replay/routes.json` in uPortal-start `56c8c36`) include the CSRF probe `POST
/uPortal/api/layout?action=removeElement&elementID=u999l1n999` ("unknown element"). 5.17 answered
401 for the guest and 500 for student, staff, faculty and admin (`fixtures/5.17/security-matrix.json`,
`crawl.json`, `security.json`). With this change the signed-in roles get 400 with the JSON body.
A search of `tests/replay` for the other actions (`renameTab`, `moveElement`, `movePortlet`,
`movePortletAjax`, `moveTab`, `changeColumns`, `addPortlet`, `addFolder`, `updateAttributes`,
`updatePermissions`) doesn't find any request.

So uPortal-start needs entries in `tests/replay/intended-differences.json` on its branch
`fix/layout-rename-missing-node`, which this session can't push. A draft, in the file's format:

```json
{
  "id": "layout-missing-node-400",
  "path": "/uPortal/api/layout?action=removeElement*",
  "field": "status",
  "from": 500,
  "to": 400,
  "reason": "A layout action on a node the user's layout doesn't have answered 500 with the error page; it now answers 400 with a JSON body and leaves the layout unchanged (uPortal fix/layout-rename-missing-node).",
  "log": "MOD-I?",
  "visible": true,
  "upgrading": "Layout actions on a node the layout no longer has answer 400"
}
```

with matching entries for `header:content-type` (HTML to `application/json`) and `body`, and a
`security` entry if the CSRF matrix records the outcome "server-error" as a check. No replay ran
here. The staging replay shows whether these are all.

## CI

To be added after the push.

## Finding: the page doesn't show a failed layout action

No change here: the owner limited this topic to the 500. Respondr's layout scripts send these
actions through `ModernLayoutPreferencesPersistence.update`
(`media/skins/common/javascript/uportal/modern-layout-preferences-persistence.js`). On an answer
that isn't 2xx it logs to the browser console and calls `showErrorMessage`, which writes into a
`.layout-persistence-error-message` element. No template has that element. The user sees
nothing, and the page keeps showing the change, such as the new tab name, until it is loaded
again. That was true for the 500 too.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I? | Layout | When one user has several sessions, each saves its own copy of the user's layout, so a later save from one session replaces an earlier session's edit, as in 5.17 (owner decision 2026-12-05: keep it). Pinned in `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`. Open, by decision. |
| MOD-I? | API | A layout action on a node another session's save removed answered 500, most with a stack trace (`renameTab`, `moveElement`, `addPortlet` and others). **Fixed** on `fix/layout-rename-missing-node`: 400 with the body `updateAttributes` used for an unknown node, and the layout is left as it is. |
| MOD-I? | UI | A layout action that fails shows the user nothing: `modern-layout-preferences-persistence.js` writes its message into a `.layout-persistence-error-message` element that no template has, and the page keeps the change until it is reloaded. Open, outside the owner's scope for `fix/layout-rename-missing-node`. |
| MOD-I? | API | A layout action that fails part way leaves its first edits in the session's layout, which the session's next save writes: `changeColumns` with several deleted columns, and a move to an empty tab, which adds a column first. Pre-existing. Open. |
