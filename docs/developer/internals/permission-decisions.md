# Cached permission decisions

How uPortal caches the answers of permission checks and how a change puts them out of use, for
maintainers of permissions and groups. For the settings and changes that concern a site, see
[Clusters: permission changes and portal
events](../../UPGRADING-6.0.md#clusters-permission-changes-and-portal-events).

## What is cached

| Cache | Holds |
| --- | --- |
| `AuthorizationImpl.PRINCIPAL_HAS_PERMISSION` (180 s) | The decision for a person, an activity and a target |
| `AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT` (300 s) | The policy's answer for a person, and for each group on the way to the grant |
| `org.apereo.portal.security.IPermissionSet` (6 hours) | The permissions of one principal |
| `AuthorizationImpl.ENTITY_PARENTS_CACHE` (180 s) | The groups of a target, such as the categories of a portlet |
| `DecisionCacheMarker` (no time to live) | The marker that says which entries of the others may be used |

These answers are computed from each other. A decision comes from the policy's answers. A member's
answer can come from the group's, and the first one in that chain comes from a permission set.

## The rule

A permission check never uses an answer older than the last permission change that this server knows
of.

`DecisionCacheMarker` has one random value, the marker. Each answer is stored with a marker and used
only while the same marker is in the cache.

* A check reads the marker first, then the cached answer. An answer with another marker counts as
  missing.
* It then computes the answer from data that it reads from now on, and stores it with the marker it
  read at the start.
* A change stores the permissions and then removes the marker. The next check puts a new one.

`ENTITY_PARENTS_CACHE` has the marker in its keys, with the same effect.

Emptying the caches wouldn't be enough. The caches are emptied one by one. A check in between can
compute its answer from an old one that is still there, and put it into a cache that is already
empty. A slow check can store an old answer after the last cache was emptied. With the marker, the
order of the clears and the time of a late put don't matter. `AuthorizationImpl` still clears the
two decision caches after it removed the marker, only to free the memory.

The marker goes also when the store failed, because the change may be in the database all the same.

## In a cluster

The marker's cache has `cluster=removals`. Its removal goes to every server, and each one then puts
a marker of its own. The other servers follow as soon as the message arrives. The [invalidation
channel](caching.md#the-invalidation-channel) keeps the order of the messages, so a server has
forgotten the old groups by the time it loses the marker.

Keep these settings in `cache-regions.properties`:

* The marker has no `ttl` and no `tti`. Its end puts every answer out of use, the permission sets
  too. Don't renew it with a put, which could bring back a marker that a change just removed.
* The marker and `IPermissionSet` have `cluster=removals`. With `invalidate`, a server that replaces
  an old permission set would remove the new sets of the others.

## Changes that don't go through AuthorizationImpl

Code that writes to `UP_PERMISSION` itself calls `IAuthorizationService.forgetPermissionDecisions()`
after the write, also when the write failed. `PermissionImporter` and `RDBMUserIdentityStore` do.

The call may come before the commit. Until then, a check on another connection reads the old rows
and stores them under a new marker. For that reason the method, inside a transaction, removes the
marker at once and again after the outermost transaction has ended, whatever its outcome.

## Changes of groups

A decision depends on the groups of the person and of the target.

1. `RDBMEntityGroupStore` commits the change on its own connection.
2. `ReferenceIndividualGroupService` evicts the changed members from this server's caches of groups.
3. It publishes one `GroupMembersChangedEvent` for each change of members and each deleted group. It
   doesn't publish one for a new name or description.
4. `GroupMembersChangedListener` calls `forgetPermissionDecisions()`.

It is an event because the groups module is below the security modules. All answers go, because
groups contain groups, and finding the people concerned would take a walk through the tree.

`ParentGroupsCacheGuard` keeps a reader from storing groups or a search that it read before a
change. It works within one server. A server that reads groups just before another one changes them
can keep them until its caches expire, as the upgrade guide describes.

`ReadAhead` lets a list read many people or groups at once, for the pickers, the groups manager and
the lists of permissions. What was read ahead before a change must not be used after it, so
`DecisionCacheMarker`, `ParentGroupsCacheGuard` and the caches of person attributes call
`ReadAhead.changed()`. A cache that other
servers evict from doesn't store what `ReadAhead.covers()`.

`RDBMEntityGroupStore` clears its cache of searches itself, because a new name or an empty group
doesn't send an event. Code that writes to `UP_GROUP` with its own SQL calls
`RDBMEntityGroupStore.forgetSearches()` after its commit, as the import of groups does.

### Groups that the portal doesn't store

* Grouper, SmartLDAP and groups in files change without uPortal noticing. The answers follow when
  the caches expire.
* A changed PAGS definition follows after `pagsGroup`, `membership` and `parentGroups` have expired,
  300 seconds each, and then the answers. The event alone wouldn't help, because the answers would
  be computed again from these three caches. To make it immediate, give the caches of the PAGS store
  `cluster=removals`, empty them after the outermost commit, keep late puts out as
  `ParentGroupsCacheGuard` does, and then publish the event.

## Cost

* A check that finds its answer reads two cache entries, the marker and the answer.
* After a change, each server computes its decisions and reads the permission sets again as they are
  needed. A bulk import of permissions removes the marker once for each file.
* An import of 2,000 new groups with three members each took as long with the refresh as without it,
  on HSQLDB (65 to 88 seconds in three runs of each). Under about 90 group changes a second, a page
  took 321 ms where it took 239 ms.

## Tests

| Test | What it checks |
| --- | --- |
| `PermissionDecisionCacheRaceTest` | Checks that are held at each step of a change, on the server that makes it and on another, for a grant and a revocation |
| `DecisionCacheMarkerChannelTest` | The marker over a real JGroups stack |
| `AuthorizationImplCacheTest` | The removal of the marker alone is enough, and a failed change removes it |
| `PermissionWritesOutsideTheServiceTest` | Imports, the removal of a user, rollbacks and a caller's own transaction |
| `GroupChangesRefreshDecisionsTest` | Changes of groups on two servers with the real group store |
| `RootContextImportExportTest` | Imports in the full Spring context |

The `permission-*` checks of uPortal-start's [cluster
tests](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/cluster-tests.md) run
grants and revocations on two real servers.

## Traps

* Read the marker before anything that the answer depends on. An answer stored with the marker from
  the end of the check can be an old one under a new marker.
* An answer that was given while a source of groups failed isn't cached. Keep the
  `SourceFailures.Recorder` around new code that stores a decision. See [User and group
  sources](user-and-group-sources.md).
* An importer that takes the authorization service makes Spring create that service before
  `portalDataHandlerService` has its list of data types. That is why
  `PortalDataTypeTargetProviderImpl` asks for the types each time. Don't let it keep them from its
  creation, or nobody has the right to import or export.
* The marketplace's list for each user depends on permissions but isn't under the marker. It expires
  after 300 seconds.
