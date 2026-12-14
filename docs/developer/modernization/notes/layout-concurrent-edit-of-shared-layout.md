# Concurrent changes to the shared layout document

Branch `fix/layout-concurrent-edit-of-shared-layout` in uPortal, from `feat/uportal-6`
`d81c079d77` (landing 20). Asked by the coordinator (00:47 UTC): a concurrent `addTab` from two
sessions of one user sometimes answered 500 with a `NullPointerException` at
`HandlerUtils.createOrMovePLFOwnedNode:184` (`plfParent` null).

## Cause

All sessions of a user read the merged layout (the ILF) from one cache entry,
`org.apereo.portal.layout.dlm.LAYOUT_CACHE`, keyed by user name and profile. The cache keeps the
`Document` by reference, so both sessions get the same object. The personal layout (the PLF) is per
session, on the session's person. `DistributedLayoutManager.addNode` appends the new node to
the shared `Document` and then copies it into the session's PLF (`HandlerUtils.createPlfNodeAndPath`).
Neither step held a lock that the other session's request also takes, and a Xerces DOM isn't
safe for concurrent changes.

When both sessions append a tab to the root folder at once, both link their tab after the same last
child. One tab keeps the root folder as its parent but is no longer in the folder's child list.
`createOrMovePLFOwnedNode` looks for the node in its parent's child list to find where it goes, does
not find it, and returns null without an error. So the session's PLF doesn't get the tab. The
`addTab` action then adds a column under the tab. The copy of the tab into the PLF fails again
the same way. That leaves `plfParent` null at line 184.

Of the three suspects in landing 20, only the third, the shared document, is on this path.
`FragmentActivator`'s cache (`c9b9293e34`, `bd30cb9135`) and the deleted-portlet and export
changes don't run in `addNode`.

## Upstream

Upstream `master` has the same code: `addNode` without a lock, `LAYOUT_CACHE` without
`copyOnRead`, and the same `HandlerUtils`. The layout cache has been shared this way since
`8b5eade773` (UP-2106, 2009).

## Change

`addNode`, `moveNode` and `deleteNode` hold the shared `Document`'s monitor while they change it
and copy the change into the session's PLF. Events are still fired outside the lock. Readers of
the document, such as rendering, still don't take the lock (see below).

## Evidence

* `addNodeWaitsWhileAnotherSessionHoldsTheSharedLayout` (characterization test, HSQLDB): two
  sessions of one user share the cached document. While the test locks the document, the
  second session's `addNode` waits for it: the test checks through `ThreadMXBean` that the thread
  is blocked on that document, not on another monitor, and that the tab isn't added yet. Without
  the fix the add doesn't wait, and the test fails with `added while the layout is held`. With
  the fix it passed 10 runs out of 10. The test checks the locking, not the bug itself: it doesn't
  run two adds at once or reproduce the lost child. The stress loop below did that.
* A stress loop, kept out of the branch: 4 sessions of one user signed in with real
  `DistributedLayoutManager`s on HSQLDB, each adding a tab, saving, adding a column under the
  tab and saving, 5 times a round, started together. After each round it counts the tabs that
  `getElementById` finds but whose folder's child list doesn't have them.

  | Build | Rounds | `NullPointerException` at `HandlerUtils:184` | Tabs out of their folder's list |
  | --- | --- | --- | --- |
  | `d81c079d77` | 2 x 200 | 2 | 2 |
  | `d81c079d77`, `FragmentActivator` as before `c9b9293e34` | 150 | 7 | 7 |
  | This branch | 2 x 200 | 0 | 0 |

  Each failure is the stack from the report (`HandlerUtils:184` <
  `createPlfNodeAndPath:75` < `DistributedLayoutManager.addNode:447`). The reverted run shared the
  machine with other builds, which likely explains its higher rate. The rate is low, so the stress
  loop supports the test but doesn't replace it.
* Upstream `master` (`f7f0ad4664`), a stress loop at the `HandlerUtils` level that does what
  `addNode` does (append to a shared document, then `createPlfNodeAndPath` into each session's
  PLF): in 2000 rounds, 2 of the same `NullPointerException` and 4 tabs out of their folder's list.

## Not changed

* Rendering reads the shared document without the lock, so a render can still see a change in
  progress from another session.
* `updateNode` and the other attribute changes don't take the lock.
* `getElementById` reads Xerces' identifier map for the whole document, and the locked block in
  `addNode` writes it (`setIdAttribute`). Readers outside the lock can still race that map:
  `updateNode`, `getParentId`, `getPreviousSiblingId`, `getChildIds`, and the `canAddNode` and
  `canMoveNode` checks before the block. Those checks are also check-then-act across sessions: a
  node they find can be gone or moved by the time the block runs.
* Last-save-wins between sessions is unchanged.

## Proposed LOG rows

| Row | Area | Text |
| --- | --- | --- |
| MOD-I566 | Layout | Sessions of one user that changed the layout concurrently changed the one cached layout document together, which a DOM doesn't allow. A node could drop out of its folder's child list, and the next add under it answered 500 (`NullPointerException` in `HandlerUtils.createOrMovePLFOwnedNode`). Upstream `master` has it. **Fixed** on `fix/layout-concurrent-edit-of-shared-layout`: `addNode`, `moveNode` and `deleteNode` lock the shared document. Test `addNodeWaitsWhileAnotherSessionHoldsTheSharedLayout`. |
| MOD-I569 | Layout | Rendering reads the shared layout document without that lock, so a render can see another session's change in progress. Open. |
| MOD-I570 | Layout | `updateNode` and the attribute setters change the shared layout document without that lock. Readers outside the lock (`updateNode`, `getParentId`, `getPreviousSiblingId`, `getChildIds`, and the `canAddNode` and `canMoveNode` checks before the locked block) read Xerces' identifier map for the whole document, which the locked block in `addNode` writes, and the checks are check-then-act across sessions. Open. |
