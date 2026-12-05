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
Its page still showed the tab, and renaming it called `DistributedLayoutManager.getNode`, which
throws a `PortalException` for an id the layout doesn't have. `renameTab` didn't catch it.

## Change

`UpdatePreferencesServlet` checks the node ids of each action first (`isMissing`). A node that
`getNode` doesn't find gets the answer `updateAttributes` already gave for an unknown node: status
400 and `{"error": "Unable to locate node with id: <id>"}`. The servlet returns before it changes
or saves the layout. The
warning in the log leaves the id out, since it comes from the request (SpotBugs `SECCRLFLOG`).

| Action | Before, for a node that is gone | After |
| --- | --- | --- |
| `renameTab` | 500, `PortalException` escapes | 400 |
| `updateAttributes` | 500: its null check never ran, `getNode` throws first | 400 |
| `addFolder` (target or sibling) | 500, escapes | 400 |
| `changeColumns` (tab) | 500, escapes | 400 |
| `moveElement`, `movePortlet` (source or destination) | 500, escapes | 400 |
| `movePortletAjax` (source or neighbor) | 500, escapes | 400 |
| `addPortlet` (destination tab or column) | 500, escapes | 400 |
| `removeElement` | 500 through `handlePersistError` ("Unable to save attribute changes") | 400 |
| `moveTab` | 500 through `handlePersistError` | 400 |
| `updatePermissions` | 500, escapes | 400 with its own existing body, `{"error": "Invalid node id <id>"}` |

Not changed: `removeByFName` (takes an fname), `addFavorite` and `removeFavorite` (take portlet
ids and find the favorites folder themselves), `addTab` (adds under the root), `chooseSkin`.

A site notices only that an error page becomes a 400 answer with a JSON body.

## Evidence

* `UpdatePreferencesServletMissingNodeTest` (uPortal-api-rest): one test per action above, with a
  layout manager that throws for the missing node as `DistributedLayoutManager` does. Before the
  fix, all 11 failed: a `PortalException` escaped, or the status was 500. After, they pass, and so
  do the module's other 331 tests.
* `RDBMDistributedLayoutStoreCharacterizationTest` (uPortal-webapp), two new tests with two real
  `DistributedLayoutManager` instances for one user, which share one layout cache:
  * `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`: the stored rows and a new
    sign-in have the later session's tab only.
  * `renameOfATabAnotherSessionsSaveRemovedAnswers400`: the earlier session renames its tab
    through `renameTab`. Before the fix: `PortalException: Element with ID="s.." doesn't exist`.
    After: 400 with the body above, and the stored rows are unchanged.
* `spotbugsMain` and `spotlessCheck` of uPortal-api-rest pass.

## CI

To be added after the push.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I? | Layout | When one user has several sessions, each saves its own copy of the user's layout, so a later save from one session replaces an earlier session's edit, as in 5.17 (owner decision 2026-12-05: keep it). Pinned in `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`. Open, by decision. |
| MOD-I? | API | A layout action on a node another session's save removed answered 500, most with a stack trace (`renameTab`, `moveElement`, `addPortlet` and others). **Fixed** on `fix/layout-rename-missing-node`: 400 with the body `updateAttributes` used for an unknown node, and the layout is left as it is. |
