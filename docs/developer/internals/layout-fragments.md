# The merge of fragments into a layout

This page is for people who change the merge of fragments into a user's layout (DLM) or a source of
groups or attributes. It says what happens to a user's changes when a fragment moves, disappears or
can't be read. [Layout management](../../implement/layout-management/README.md) explains fragments
to administrators, and [Layout reads, changes and saves](layout-saving.md) covers the documents and
the locks.

## Terms

* A **fragment** is the layout of an account, its owner. `FragmentActivator` loads it into a
  `UserView`. The owner and the audience are in the fragment definition.
* A fragment's node has an id such as `u10l1s7`: the owner's user id, the layout id and the node id.
* The **PLF** is the user's own layout. It has an entry for each node of a fragment that the user
  changed. The **ILF** is the merged layout.
* A **move** is stored in the position set of the folder that the node was moved to, and a
  **deletion** in the user's delete set.

## The order of the merge

`RDBMDistributedLayoutStore._getUserLayout` builds the ILF from the fragments as their owners made
them. `PLFIntegrator.mergePLFintoILF` then applies the deletions, the parameters, and for each
folder the user's changes and its position set. An entry whose node isn't there is dropped.

The deletions come first, while a moved node is still in its original column. So when
`DeleteManager` deletes a folder, it takes out the nodes that a position set names and that the user
didn't delete themselves. They wait in the element `movedNodes`, which isn't part of the layout. The
position sets place them, with all their checks, and `PLFIntegrator` removes the element with
whatever is left in it. Applying the deletions last was rejected, because the position sets and
locks of the columns would then count the deleted columns.

A user's changes to a node are stored under its folder. `TabColumnPrefsHandler.moveElement` takes
them along when the node moves. Older layouts can have them under a folder that is gone, and
`mergeFolder` then keeps those for nodes that still exist.

| Case | The portlet that the user moved |
| --- | --- |
| The user removes its original column or tab | stays |
| The user removes the column that it was moved to | goes, see the exception below |
| The fragment's owner removes it, or its original column | goes |
| The owner locks its place, and the user removed its original column | goes |

The design was checked with 700 random sequences of moves, additions and deletions, about 8,500
changes, with sign-ins in between. Without the wait in `movedNodes`, 127 of the sequences lost
something. With it, all of them kept every change.

Known fault:

* If the user moved a fragment's portlet to a column **of their own** and removes that column, the
  portlet is back in its original column at the next sign-in. `TabColumnPrefsHandler.deleteNode`
  doesn't record a deletion there.

## Changes to a fragment that the user doesn't see

The changes stay in the PLF while the user doesn't have the fragment, for any reason and without a
time limit. [The upgrade
guide](../../UPGRADING-6.0.md#users-have-their-changes-back-when-they-get-a-fragment-again)
describes the effect. A portlet without permission is treated the same way.

The database doesn't say which entries are hidden. Each read works it out:

1. `HiddenNodes.getNotShown` collects the ids that the PLF names and the ILF doesn't have.
2. `RDBMDistributedLayoutStore.removeHiddenNodes` looks them up in the cached layouts of all
   fragments.
3. If a fragment still has such a node, the store merges a copy of the PLF, and the PLF keeps the
   entry.
4. Entries whose node is in no fragment are removed.

If a fragment's owner has no layout, all entries for that fragment stay. If any fragment can't be
loaded or has no audience, all hidden entries stay. An id has the owner's user id, and the store
doesn't get that for such a fragment.

The portal writes the order of a column from what is on the page.
`PositionManager.updatePositionSet` leaves the hidden nodes in the order, each after the node that
it followed.

The lookup takes 0.03 to 0.14 ms of a read of 7 to 12 ms, measured with up to 203 fragments.

To build a retention period, store a date per user and fragment in a table of its own. The rows of
`UP_LAYOUT_PARAM` are no place for it, because the portal reuses an entry of an order for another
node. An outage must not start the period. `HiddenNodes.removeChanges` can do the removal.

## A fragment without its owner's layout

After a reset, or after an import of the profile alone, the owner has no layout. [The upgrade
guide](../../UPGRADING-6.0.md#users-can-sign-in-while-a-fragments-layout-is-missing) says what users
and administrators see.

* The fragment then shows the system's layout, and `FragmentActivator` gives it the **layout id 0**.
  Changes to nodes with that id don't count as changes to the owner's layout. If the layout can't be
  read at all, the fragment is left out.
* `hasChangesToMissingFragment` looks for the fragment's ids in the PLF. If there are any, the store
  merges a copy, saves nothing and marks the merged layout
  (`DistributedUserLayout.isFragmentMissing`). The sessions share that layout, so they share the
  mark.
* `DistributedLayoutManager` refuses changes to a marked layout, and the layout and favorites APIs
  answer 409. It refuses all changes. A new order of a column comes from the page, and a portlet
  that the user moved there from the missing fragment isn't on it.
* `isFragmentMissing()` reads the layout again before it returns true. The session gets the fragment
  back without a new sign-in.

After a reset, a new node of the owner can get the id of an old one. A user's change to the old node
then applies to the new one.

## A fragment without an audience

An administrator can switch a fragment off by giving it no audience. It has no view then, and
`FragmentActivator.getUserView` returns null. That isn't an error: the owner can go on saving or
importing the layout, and it shows when the audience is back.

`updateCachedLayout` runs after each save of an owner. It loads the fragment, clears the cache and
loads it again. The first load looks superfluous. It registers the locale, and without it the other
servers keep their old copy.

`getFragmentNodeInfo` looks for a node in all fragments, to find the owner's restrictions. It skips
one that can't be loaded, so that a broken fragment doesn't block changes to the others. If no other
fragment has the node, the call fails. Callers take null for "no restrictions", and the broken
fragment may have some.

## Failed sources of groups or attributes

If LDAP or Grouper is down, "not a member" isn't certain. `SourceFailures` (uPortal-utils-core)
keeps the names of the sources that failed on the current thread. A note never changes an answer.
Code that would store, cache or delete something because of an answer asks first:

```java
try (SourceFailures.Recorder failures = SourceFailures.record()) {
    final boolean member = groupMember.isMemberOf(group);
    if (failures.isEmpty()) {
        cache.put(key, member);
    }
}
```

* **A new store or attribute source** calls `SourceFailures.add` when its server doesn't answer. An
  answer that the person or group doesn't exist is no failure.
  `FailureNotingMergingPersonAttributeDao` does this for the attribute sources that it merges, and
  the Grouper and SmartLDAP stores do it themselves.
* **A cache** has to keep the note with the answer. Otherwise the wrong answer looks certain after
  the outage. The regions that end in `.incomplete` in `cache-regions.properties` hold such answers
  for 60 seconds, the merged layout among them, and `SourceAwareCache` helps with it. PAGS
  memberships and permission checks with a note aren't cached. The times can add up, so an open page
  can need a few minutes.
* **A session** keeps the attributes of its sign-in. `SignInAttributes` marks a person who got too
  few, and adds the missing ones when all sources answer. It leaves a session alone in which an
  administrator acts as the user.

## Tests

`RDBMDistributedLayoutStoreCharacterizationTest` covers the merge, the hidden changes and the
missing fragments, with the real store. `SourceFailuresTest` and `SignInAttributesTest` cover the
notes. In uPortal-start, `tests/directory/directory-away.spec.ts` runs a portal whose LDAP server
refuses connections, and `tests/ux/smoke/layout-change-refused.spec.ts` checks the page after a 409,
with a stub for the API's answer.
