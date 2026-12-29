<!-- markdownlint-disable -->

# Stale entities from nonstrict second-level caches (MOD-I310 to MOD-I312)

Branches `ccr-43ba0785-hzlrj5-cache-races` (MOD-I310) and `ccr-43ba0785-hzlrj5-cache-races-2`
(MOD-I311, MOD-I312) in uPortal, both from the integration branch. All three are cache bugs, merged
in a normal batch together. The uPortal-start branches of the same name have no commit of their
own. Their Integration runs build the uPortal branch of the same name.

This follows MOD-I204, found by `import-export.spec.ts` on Firefox: a request that reads an entity
before a change commits can put the old state back into the second-level cache after the change
evicted it, because hibernate-ehcache 5.2's `NONSTRICT_READ_WRITE` `putFromLoad` compares no
timestamp or version. The audit in `notes/portlet-def-cache.md` listed the other entities on that
strategy. This workstream takes the ones a change can race in place and switches the regions a
test shows stale to `READ_WRITE`, whose soft locks reject a load older than the change.

## The race test

`org.apereo.portal.test.CacheRace` runs a reader and a writer in the order that leaves a stale
entry, if the strategy allows it. Hibernate reads an entity's row, calls the pre-load listeners,
then puts the loaded state into the cache. `CacheRace` pauses the reader at its pre-load of an
entity class (optionally one id, for a collection element), runs the writer to its commit in the
calling thread, then lets the reader go on. `jpaPortalCacheRaceTestContext.xml` is the JPA test
context with the second-level and query caches on, as `properties/db/hibernate.cfg.xml` sets them
for the portal. The shared test context turns them off. Minimal puts were on too until MOD-I920.

Each test caches the whole entity and evicts only the part the change touches. The reader then
reads that part's rows and pauses there. Each region a test shows stale moves to `READ_WRITE`. A region
put back to `NONSTRICT_READ_WRITE` on its own then fails the test, which the commit bodies record.

## Proposed LOG rows (MOD-I310 to MOD-I312)

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I310 | Persistence | **Cache bug.** A password, attribute or account change can be hidden by a stale cache entry for up to 30 minutes on one server, and only for local-login accounts. `LocalAccountPersonImpl`, its attributes and the attribute values used `NONSTRICT_READ_WRITE` (the MOD-I204 race). A login (by user name, then the password check) that read the account before a password change, an attribute change or a delete committed put the old account back into the cache. Until the entry expired, the old password logged in whenever the login's name query came from the query cache, the new password failed, the account screens and password self-service (which load by id) saw the old hash and attributes, and a deleted account still loaded by id. `LocalAccountCacheRaceTest` fails on the integration branch with `[login with old password=true, login with new password=false, ...]`, the old-password login after a removal, and the deleted account still loading by id. | **Fixed** (`cache-races` e71d3e7f4): `READ_WRITE` for `LocalAccountPersonImpl`, its `attributes` collection and `LocalAccountPersonAttributeImpl.values`. The attribute entity keeps `NONSTRICT_READ_WRITE` until MOD-I918 (the test passes with it seeded back). |
| MOD-I311 | Persistence | A PAGS group definition's `members` and its test group's `tests` used `NONSTRICT_READ_WRITE`. PAGS group membership, and so the permissions a group grants, is evaluated from these on each login. A load of a definition racing an import or a PAGS admin change could keep the old membership or tests cached. `PagsDefinitionCacheRaceTest` fails on the integration branch for a changed test value, an added test and an added member group. | **Fixed** (`cache-races-2` 7e4d2e5f0): `READ_WRITE` for `PersonAttributesGroupDefinitionImpl.members` and `PersonAttributesGroupTestGroupDefinitionImpl.tests`. The entities keep `NONSTRICT_READ_WRITE` until MOD-I918. `testGroups` had it until landing 47. |
| MOD-I312 | Persistence | A user's `StylesheetUserPreferencesImpl`, its `parameters` and its per-node `layoutAttributes` used `NONSTRICT_READ_WRITE`. One request of a user loading the preferences while another saved a layout change could undo the change until the entry expired and fail the next save with an optimistic-lock error. `StylesheetUserPreferencesCacheRaceTest` fails on the integration branch with every value stale. | **Fixed** (`cache-races-2` 1e632deb1): `READ_WRITE` for `StylesheetUserPreferencesImpl`, its `parameters` and `layoutAttributes` collections, and `LayoutNodeAttributesImpl.attributes`. The `LayoutNodeAttributesImpl` entity keeps `NONSTRICT_READ_WRITE` until MOD-I918 (seeded back, it passes). `outputProperties` had it until landing 47. |

## The DLM evaluators

The audit listed `Evaluator` and `EvaluatorGroup.evaluators` as a candidate, because a fragment import
clears and rebuilds them. `FragmentEvaluatorCacheRaceTest` read a fragment while another import ran and
passed three times, so both kept `NONSTRICT_READ_WRITE`. The pause of `CacheRace` came too early to show
the old list. The test in the next section shows it, and `evaluators` uses `READ_WRITE` now.

## Every cached collection

In a browser run on HSQLDB, `PortletDefinitionImpl.parameters` kept the id of a deleted parameter.
From then on the list of all portlets failed with `EntityNotFoundException`. The entry would have
lasted 6 hours. Hibernate puts a collection into the cache only after it has read all rows of the
query. `CacheRace` pauses at the load of an entity, which isn't always late enough.

`CachedCollectionRaceTest` takes the cached collections from the mappings of both persistence
units. While a reader waits after one of its queries, the test removes an element and commits. The
next reads must not find that element. It does this for each query of the reader. With
`NONSTRICT_READ_WRITE`, old elements stayed in the cache in all 18 collections that used it. With
`READ_WRITE` they didn't in any, so these 18 use it now. The entities that still have
`NONSTRICT_READ_WRITE` can go stale as before.

**Still open:**

* This covers one server. With two servers, a reader on one can still cache an old collection after a
  change on the other. `StaleCollectionReloadIntegrator` repairs that for `lifecycleEntries` only.
* An old row of a portlet preference or of an entity of MOD-I918 can also get into the cache of
  another server, which has no lock or entry to compare with. It expires after 15 minutes for
  cookies, and after 30 minutes for preferences, portlets and account attributes. Node attributes
  expire after an hour in which nobody reads them.
* The caches of PAGS groups, test groups and tests are `cluster=local`, so a change on one server
  removes nothing on the others. After any change of a PAGS group, also without a race, another
  server can use its cached copy for up to 5 minutes. This was so before MOD-I918.
* After two changes in quick succession, a reader that loaded the collection between them can still
  cache it.
* The purge of expired portlet cookies deletes rows with a query, which only clears the region. A
  reader from before it can put old cookies back for up to 15 minutes.

## The version of a portlet preference (MOD-I917)

The spec for Cache Manager changes a preference of a published portlet and then opens the portlet.
At the end it deletes it. Once, the delete answered 500: `StaleStateException` on `delete from
UP_PORTLET_PREF where PORTLET_PREF_ID=? and ENTITY_VERSION=?`.

`PortletPreferenceImpl` used `NONSTRICT_READ_WRITE`. A request that loads the portlet while it is
published again can put the old row back into the cache, with the old version. The values of a
preference have a region of their own, so pages show the new value. When the definition comes from
the cache too, as after a page has shown it, a delete compares the old version and fails. If the
definition is read from the database, its query brings the preferences along, and the delete works.

`PortletDefinitionCacheRaceTest` runs this order for a definition that is imported again, and
`PortletPreferencesCacheTest` for the preferences of a user. Both fail with `NONSTRICT_READ_WRITE`
and pass with `READ_WRITE`.

This holds for one server. With several, the old version can still get into the cache of another
server (see "Still open" above).

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I917 | Persistence | After a portlet was published again while another request loaded it, its deletion could answer 500. The cache kept the old version of a preference row. | **Fixed** within one server: `PortletPreferenceImpl` uses `READ_WRITE`. (`notes/cache-races.md`) |

## Entities that users change (MOD-I918)

Eight more entities use `READ_WRITE` now. The tests pause a reader at the entity itself, change it,
and then read or change it again. Each test fails when its own class has `NONSTRICT_READ_WRITE`.

| Entity | What went wrong | Test |
| --- | --- | --- |
| `PortletEntityImpl` | the next change of the window state failed | `PortletEntityCacheRaceTest` |
| `LayoutNodeAttributesImpl` | the next change of the node failed | `StylesheetUserPreferencesCacheRaceTest` |
| `PortalCookieImpl` | the old expiration | `PortalCookieCacheTest` |
| `PortletCookieImpl` | the old value | `PortalCookieCacheTest` |
| `LocalAccountPersonAttributeImpl` | the next change of the attribute failed | `LocalAccountCacheRaceTest` |
| `PersonAttributesGroupDefinitionImpl` | the old description | `PagsDefinitionCacheRaceTest` |
| `PersonAttributesGroupTestDefinitionImpl` | the old test value, if code changed it in place | `PagsDefinitionCacheRaceTest` |
| `PersonAttributesGroupTestGroupDefinitionImpl` | a removed test group was still found by its id | `PagsDefinitionCacheRaceTest` |

The last two can't go wrong with the code of uPortal alone. Imports, the REST service and the admin
pages replace the test groups and their tests, and the list of them was `READ_WRITE` already.

The cache that finds a portal cookie by its value takes its mode from the entity, so it uses
`READ_WRITE` too. With this mode, Hibernate also caches a portal cookie when it inserts it. Before,
the first read after the insert put it there.

The tests of MOD-I310 and MOD-I312 passed for the account attribute and the node attributes. They
never change the same attribute or node a second time, which is where an old version shows.

The locks of `READ_WRITE` cost nothing that shows on a page. These are the medians of the portal on
HSQLDB after a warm-up, with a restart between the runs. The runs of the modes were mixed.

| Request | Runs per mode | `NONSTRICT_READ_WRITE` | `READ_WRITE` |
| --- | --- | --- | --- |
| Guest page, one at a time | 6 and 5, each measured twice | 7.5 to 9.9 ms | 7.8 to 9.9 ms |
| Sign-in, one at a time | 3 and 3 | 675 to 715 ms | 690 to 701 ms |
| Sign-in, 8 at once | 3 and 3 | 975 to 1,059 ms | 995 to 1,070 ms |

Each guest page adds about half a megabyte to the file of HSQLDB. A comparison needs a fresh copy of
the database for each run, or the later runs are slower. The runs with sign-ins didn't have one.

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I918 | Persistence | A page that loaded a portlet, a layout node, an account attribute or a PAGS group during a change could cache its old version, and the next change failed. A portlet cookie could keep its old value. | **Fixed** within one server: these eight entities use `READ_WRITE`. (`notes/cache-races.md`) |

## How long a stale entry lasts (MOD-I310, for UPGRADING)

`ehcache.xml` gives the `LocalAccountPersonImpl` region, its attributes, the attribute values and
the per-name query region `timeToLiveSeconds=1800` and `timeToIdleSeconds=900`.

* A stale entry from one lost race lasts at most 30 minutes from the put, and goes sooner if
  nothing reads it for 15 minutes. A login that reads it resets the idle clock but not the
  30-minute limit.
* The old password works on some attempts and not others during that window. A login looks the
  account up by name through its own cached query region
  (`LocalAccountPersonImpl.Query`, same 1800/900 limits). When that query runs SQL (its entry
  expired, or `UP_PERSON_DIR` changed since), the login reads the current row and the new password
  works, and it caches the query result again. When the query is served from the cache, the login
  takes the stale entity and the old password works. A by-id lookup takes the stale entity every
  time.
* An account change commits a write to `UP_PERSON_DIR`, which invalidates the cached name query, so
  the next login runs SQL.
* It ends sooner on a restart (these regions are memory only), on a cache clear, on LRU eviction
  (`maxElementsInMemory=500`), or on another committed change to the account.
* In a cluster the stale entry exists only on the server that lost the race: entity puts aren't
  replicated (`replicatePuts=false`), so other servers read the current row.
* After the fix a load that read before the change can't put its old state back; the entry holds
  the committed state, or nothing.

## MOD-D54 (clearing replicated caches after a split)

`READ_WRITE` doesn't change what the MOD-D54 work must do. A clear removes items and soft locks; an update
whose lock was cleared leaves the key uncacheable until the lock timeout
(`net.sf.ehcache.hibernate.cache_lock_timeout`, 60 s by default), and reads go to the database
meanwhile. Replication still sends removals only, so a load on another server that read before a
commit can still cache the old state there, as under `NONSTRICT_READ_WRITE`. `READ_WRITE` fixes the
single-server race.

## Runs

On `cache-races` e71d3e7f4 (MOD-I310), uPortal CI 38156609053, DB copy tool 38156609027 and
DB integration 38156613032 on six databases ran, with uPortal-start Integration 38156619164.

On `cache-races-2` 1e632deb1 (MOD-I311, MOD-I312), uPortal CI 38160040204, DB copy tool
38160040169 and DB integration 38160044193 on six databases ran, with uPortal-start Integration
38160049629.
