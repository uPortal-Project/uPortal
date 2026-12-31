# Import and export of portal data

This page is for people who add or change an importer or exporter of portal data. [Data import and
export](../../import_export/README.md) describes the commands.

`JaxbPortalDataHandlerService` runs both. The beans are in
`uPortal-webapp/src/main/resources/properties/contexts/importExportContext.xml`.

## Data keys and importers

Each exported file says which version it has. The files of the older types have the attribute
`script` with the name of an import script, such as `import-permission_set_v5-0.crn`. Java classes
import most of them now, and the name only says which format it is. The others have the attribute
`version`. The root element with that value is the **data key** (`PortalDataKey`).

* An `IPortalDataType` lists the keys that it knows, in the order of their import.
* An importer or an upgrader has to take each key. An upgrader changes the file to a newer version,
  and the import starts over.
* If neither takes the key, the import fails with "has no registered importer or upgrader support".

An import of a directory finishes all files of one key before it starts the next. Within a key,
files are imported in parallel unless the importer isn't `threadSafe`.

### Raise the version of an exporter

1. Add the new key to the data type.
2. Add an importer bean for it. `permissionSet31Importer` and `permissionSet50Importer` are an
   example.
3. Keep the importer of the old key, so that older files can still be imported.
4. Update the table `EXPORTED_DATA_KEYS` in `ImportExportContextTest` (uPortal-webapp).

`testEveryExportedDataKeyHasAnImporterOrUpgrader` in that class fails if the table misses an
exporter, or if nothing imports the key that an exporter writes.
`testPermissionSetExportImportsAgain` runs a real export and import.

`StylesheetDescriptorPortalDataType` lists two keys of uPortal 2.6 that nothing imports. The
exporters don't write them.

## Code that runs in a tool

`dataExport` and `dataImport` start the portal's context without a web request and without the
scheduled tasks.

* **Don't use a DAO that needs a request.** `RDBMDistributedLayoutStore` reads portlet entities with
  the DAO `persistence`. `TransientPortletEntityDao` asks the current request for the user's layout.
  A tool has no request, and in the browser it would be the layout of the administrator who is
  signed in.
* **Scheduled tasks don't run.** `PortalApplicationContextLocator.createContextOfTool` removes them.
  In a long export they would count and delete events in the database that it reads.
  `ScheduledTasksOfToolsTest` checks it. Register a new task with `task:scheduled-tasks`, as
  `schedulerContext.xml` does, because the method removes beans of the type
  `ScheduledTaskRegistrar`.
* **A failure doesn't end an export.** `exportAllDataOfType` goes on with the other items and types.
  It throws at the end, with the number of failures for each type. An import stops after the type
  with the failure, because later types depend on it.

## Preferences of portlets outside of the layout

A user can open a portlet by its address (`/p/<fname>`) without having it on the layout. The
preferences are stored with a node id that starts with `ctf.`
(`TransientUserLayoutManagerWrapper.SUBSCRIBE_PREFIX` and a dot). In a layout file, a portlet is
identified by its place in the layout, and these have none. So the export leaves the preferences out
and logs a warning. The import removes the preferences of each portlet that isn't in the file,
except these.

An export of a user who has changes to a missing fragment writes ids in place of paths and logs a
warning. Its import fails or loses those changes (MOD-I674).

## Portlets and their categories

The groups store has its own database connection and commits at once. The portlet is saved in the
transaction of the import. So for a short time a category has a member whose portlet nobody else can
find.

* **A read must skip such a member and leave it in the category**, as
  `PortletCategoryRegistryImpl.getChildPortlets` does. A read that removes it takes the category
  from a portlet that is being imported. Under load, with four sessions reading the portlet
  registry, all 734 imported portlets kept their categories.
* An import that fails later leaves the membership and the permissions in the database. The lists of
  portlets skip them, with a debug message.
* `PortletDefinitionImporterExporter.deleteData` removes the portlet last, as Portlet Administration
  does. Its categories, permissions and ratings go first. If the last step fails, the portlet is
  still there but has lost them. Deletes and imports change the categories under the same lock,
  `groupUpdateLock`.

`ParentGroupsCacheTest` (uPortal-webapp) covers the read and the delete.

## The round trip

uPortal-start's `tests/db/round-trip.sh` exports a database, imports the files into an empty one and
compares the tables. uPortal-start's `docs/export-import-round-trip.md` describes the check and
lists the data that an export leaves out.

The import of a large group is slow, because `EntityGroupImpl.primAddMember` copies the set of
members for each new one. On HSQLDB, 20,000 members took 43 seconds and 100,000 took 11 minutes.
