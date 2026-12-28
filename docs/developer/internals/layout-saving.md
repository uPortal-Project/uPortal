# Layout reads, changes and saves

This page is for people who change the layout store, the layout manager or an API that changes a
user's layout. It covers the two layout documents, the locks and their order, the rules for a new
layout action, and the tests. [The merge of fragments](layout-fragments.md) has its own page.

## The user's own layout and the merged one

* **PLF**, the user's own layout. It holds the user's own tabs and portlets, and the changes to
  fragments. It is what the database stores. Each session has a copy, in the attribute
  `Constants.PLF` of its `IPerson`.
* **ILF**, the merged layout that the page shows. All sessions of a user share **one DOM object**
  per profile. It is in the cache `org.apereo.portal.layout.dlm.LAYOUT_CACHE`
  (`LayoutCachingService`).

`DistributedLayoutManager` is one object per session, or per request if the sessions are in Redis.
Its methods change the shared document first and then the session's PLF. Only the PLF is saved.
`RDBMDistributedLayoutStore.setUserLayout` ignores the document that it is given and takes the PLF
of the person.

## The locks

Take them in this order. Never wait for one of them while your thread has a later one:

1. The session's `IUserPreferencesManager`. Only a layout action takes it
   (`UpdatePreferencesServlet.changeLayout`).
2. The shared document.
3. The session's `DistributedLayoutManager`.
4. Database rows: `UP_USER_PROFILE`, then `UP_LAYOUT_PARAM` and `UP_LAYOUT_STRUCT`, then
   `UP_USER_LAYOUT` and `UP_USER`.

Code that holds the layout manager's monitor, or runs in a transaction, may call `getUserLayout()`.
That method doesn't take the document.

### The shared document

A Xerces DOM isn't safe to read while another thread changes it. If two sessions add a tab at once,
both tabs can be linked after the same last child. One tab then drops out of its folder's child list
without an error, and the next change under it fails with a `NullPointerException`. In a stress run
with four sessions, that happened in 2 of 400 rounds without the lock and in none with it.
`getElementById` needs the lock too, because it reads a map that `setIdAttribute` writes.

So each method of `DistributedLayoutManager` holds the document's monitor while it reads or changes
the document. A check and its change, such as `canAddNode` and the insert, are in one locked block.
`SimpleLayout` locks each read.

A render must not hold the lock for as long as the page takes. `getUserLayoutReader()` copies the
document's events into a list under the lock, and the render works from the list. With 20 tabs and
600 portlets (5,014 events) the lock is held for about 1 ms, and a render takes about 0.2 ms longer.
`cloneNode` was rejected because it adds 1 ms.

### The database rows

`RDBMUserLayoutStore.setUserLayout` deletes all rows of the user's layout and inserts them again.
Saves of the same user that overlap, as in parallel sign-ins, have to run one after the other. The
save starts with `lockUserProfiles`:

```sql
UPDATE UP_USER_PROFILE SET LAYOUT_ID=LAYOUT_ID WHERE USER_ID=?
```

* It locks **all** profiles of the user, because they share one layout.
* It is an update of the profile rows, because a first layout has no layout rows to lock.
* The row in `UP_USER` was rejected. `getNextStructId` takes that row while `updateNode` holds the
  layout manager. A save in a caller's transaction keeps its row locks after it has released the
  manager. Both requests could then wait for each other, and the database can't see that.
* A reset (`UserLayoutHelperImpl`) updates the same rows in one statement, before anything else.

A load takes one database connection at a time. Don't call code that opens another connection from a
`ConnectionCallback` of the store. Many loads at once would each take one connection and wait for a
second, until the pool is empty. `RDBMUserLayoutStoreConcurrencyTest` checks this.

The transactions run under **READ COMMITTED**. The save that waited has to see the rows that the
other one committed. With a higher isolation it is rolled back. MariaDB 11.6 and later refuse such a
write with error 1020, because `innodb_snapshot_isolation` is on by default. Other code that reads a
row and then updates it needs the same isolation. `RDBMLocaleStore`, `JpaClusterLockDao` and
`counterStoreTransactionOperations` in `persistenceContext.xml` have it. A transaction that joins an
outer one keeps the isolation of the outer one.

## Reads can write

Each new layout manager removes the user's merged layout from the cache. That is once per sign-in, and
once per request with sessions in Redis. The next read merges again. The merge cleans up the PLF, and
the store saves the result. That has a few consequences:

* `getDistributedUserLayout` drops the session's PLF when the cache is empty, and reads it from the
  database. The session's copy may be older than what another session saved, and the merge would
  save it.
* A save after a merge first compares the stored layout with the one that was read
  (`savePLFIfUnchanged`). If they differ, it saves nothing. It then reads and merges once more,
  unless the session had the PLF from before.
* A read needs an open entity manager for the whole request (`OpenEntityManagerInViewFilter`),
  because it also updates stylesheet preferences. Without one it fails with "detached entity passed
  to persist".

A user's own change has no such comparison: the later save replaces the whole layout. A version
column in `UP_USER_LAYOUT`, checked right after `lockUserProfiles`, could change that.

`saveUserLayout` saves the session's PLF and doesn't look up the merged layout. A lookup could load
the layout again and drop the change. A reset purges the user's cache entries after its commit, so the
next session that reads gets the new layout.

## Layout actions

An action changes the session's layout in steps and saves it at the end. All actions of
`UpdatePreferencesServlet` run in `changeLayout`, which does this:

* It lets one action of a session run at a time.
* It calls `IUserLayoutManager.keepLayout()`. The manager then works on the same layout until the
  action ends, also when another request empties the cache.
* It answers 409 if the layout has changes to a [fragment that is
  missing](layout-fragments.md#a-fragment-without-its-owners-layout).
* After a failure it reads the saved layout again, so that the next save doesn't write half an
  action. A `RuntimeException` that leaves the action is always a failure. An answer of 400 or above
  is one only if the layout has changed. All guests share a layout, and a refused action shouldn't
  make them load it again.

Rules for a new action:

* Run it in `changeLayout`. Don't call it from code that has already taken one of the other locks.
* Check all input before the first change.
* If the action catches an exception and answers it itself, call `markFailed(request)`, as
  `handlePersistError` does. Don't let a checked exception out after the first change, because the
  layout isn't read again then.
* Save once, at the end.
* Write values that are stored outside of the layout, such as column widths, after the save. They
  are stylesheet preferences, and reading the layout again doesn't take them back.
  `updateAttributes` still writes its structure attributes before the save.
* Answer with JSON. `modern-layout-preferences-persistence.js` shows an error for any other answer,
  such as a sign-in page.

[What users see after a
failure](../../UPGRADING-6.0.md#a-layout-change-that-fails-is-reported-and-taken-back) is in the
upgrade guide.

## Known gaps

* After a reset, another session can fill the cache before the user's second open session reads. The
  second one then keeps its old PLF, and its next save brings the old layout back.
  This doesn't happen with sessions in Redis.
* `FavoritesService` keeps the layout but doesn't take the first lock. `UserLocaleHelper` does
  neither. A layout action of the same session that fails at that moment can drop their change.
* `LayoutRESTController` and `PortletMarketplaceController` call the store's `getUserLayout`. That
  merges into the session's PLF, and may save it, without the layout manager's monitor.
* `addNode`, `moveNode` and `deleteNode` change the PLF with only the document locked. `updateNode`
  alone takes the manager too. Use `keepLayout()` around changes, so that no reload replaces the PLF
  meanwhile.
* `TransientUserLayoutManagerWrapper.getSubscribeId` looks up a portlet and then adds it, without a
  lock. If the first requests of a session for one portlet overlap, it can get two ids. This was read
  from the code and never seen.
* The setters of `StylesheetUserPreferencesServiceImpl` run in a transaction and may load the layout
  in it. If that load saves, the transaction keeps the row locks after the manager is free, and a
  second request of the session can block it. Load the layout before you call them. `changeLayout`
  does.
* A few database queries run while the document is locked: those for the ids of a set of edits, and
  those in `getFragmentNodeInfo`. All sessions of the user wait for them.
* The deletion of a user, or the import of a profile, can deadlock with a save of the same user. The
  database detects it and rolls one of them back.

## Tests

| Test | What it covers |
| --- | --- |
| `RDBMDistributedLayoutStoreCharacterizationTest` (uPortal-webapp) | What the store reads, writes, merges, exports and imports, and the locks on the document |
| `RDBMUserLayoutStoreConcurrencyTest` (uPortal-webapp) | Saves that overlap. It stops one thread before a chosen SQL statement |
| `DistributedLayoutManagerReloadTest` (uPortal-layout-impl) | Two sessions, a reset and an empty cache |
| `UpdatePreferencesServletTest`, `UpdatePreferencesServletMissingNodeTest` (uPortal-api-rest) | The layout actions and their failures |
| `tests/ux/smoke/layout-action-error.spec.ts` (uPortal-start) | The message on the page |

Extend the characterization test for any change to `RDBMDistributedLayoutStore`,
`RDBMUserLayoutStore` or the merge. It runs the real store with the quickstart's own layouts and a
layout that 5.17.9 exported. Users, portlet definitions and permissions are mocks. The expected rows
are in `src/test/resources/golden/dlm`. Record them on HSQLDB with `-Duportal.golden.record=true`.

Both store tests use in-memory HSQLDB unless you name another database. Run a change to the locks on
a real server too:

```sh
./gradlew :uPortal-webapp:test --tests '*RDBMUserLayoutStoreConcurrencyTest' \
  -Duportal.test.db.driver=org.postgresql.Driver \
  -Duportal.test.db.url=jdbc:postgresql://localhost:5432/uportal \
  -Duportal.test.db.username=uportal -Duportal.test.db.password=uportal
```

Traps for tests:

* On HSQLDB a test of overlapping saves needs MVCC (`hsqldb.tx=mvcc` in the test contexts). The
  default table locks make every save wait, which hides the fault.
* The store asks once, at startup, whether the database has outer joins. If that query fails, it
  reads the parameters of portlets only, and folders lose `dlm:origin` and all `dlm:` restrictions.
  A test that creates the tables later has to repeat the check, as the characterization test does.
