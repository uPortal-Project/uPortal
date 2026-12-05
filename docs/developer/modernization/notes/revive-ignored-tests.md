# Ignored and empty tests brought back

Branch `test/revive-ignored-tests` in uPortal, made from `feat/uportal-6` at `f3c9d7873`. Tests
only. The test plan audit (`notes/plan-audit.md`, ranks 5, 8 and 10) found these tests ignored or
empty in code the next phases change. P4-3 moves the cache of portlet output to Caffeine, and the
cluster lock and the portlet preference checks change with the persistence and security steps.

## Report

REPORT_PLACEHOLDER

## Ignored since

`git log -S @Ignore` and `git blame` on the annotations, followed across the moves of the files:

| Tests | Ignored by | Reason given | Cause today |
| --- | --- | --- | --- |
| `CachingPortletOutputHandlerTest`, `CachingPortletResourceOutputHandlerTest`, `PortletCacheControlServiceImplTest` | 7fe3d5d90 (2017-05-31, UP-4830, move to Gradle) | "Breaks on move to Gradle" | The handler tests pass as they are. `PortletCacheControlServiceImplTest` fails on stubs that Mockito's strict mode rejects |
| `ClusterLockServiceImplTest`: `testWithinLastRunDelay`, `testWithinServerBiasDelayDifferentServer`, `testLockThreadPoolDead` | 7fe3d5d90, the same commit | "Breaks on move to Gradle" | Each stubs `getLock`, which a skipped run never calls. Mockito's strict mode rejects the unused stub |
| `JpaClusterLockDaoTest.testConcurrentCreateLocking` | ce3a24fd7 (2014-03-12, UP-3998) | nondeterministic under load | It used the mutex name of `testConcurrentLocking`, so when that test ran first the mutex already existed and creation wasn't tested. The create race has had its own handling since `testLostCreationRace` |
| `JpaClusterLockDaoTest.testNotAbandoned`, `testAbandoned` | 12ec0d480 (2014-04-21) | they sleep | They race a 100 ms abandoned-lock age with sleeps of 1 ms and 110 ms |
| `ClusterLockServiceImplDbBackedTest`, both tests | 9a2b50a96 (2014-04-03) | "intermittently failing non-deterministic tests" | The class had no runner and its methods had `@Ignore` without `@Test`, so they never ran. Both pass, also repeated under load (below) |

## Coverage now

### Portlet output cache

`PortletCacheControlServiceImplTest` goes through the service's own methods. Only the fixture
(`newCache` and the tag listener) knows Ehcache. The next provider needs a new fixture and the
same tests. The fixture uses the production settings of `ehcache.xml`: no time to live, an idle
time of 300 s for private output and 600 s for public. The test's own `ehcache.xml` is gone.

| Behavior | Test |
| --- | --- |
| Private output is replayed only in the session that rendered it: not for another user, not for the same user in another session | `privateOutputIsReplayedOnlyInTheSessionThatRenderedIt` |
| Public output is replayed for every user | `publicOutputIsReplayedForEveryone` |
| Public output is kept per locale | `publicOutputIsKeptPerLocale` |
| A portlet can narrow public output to private | `aPortletCanMakeItsPublicOutputPrivate` |
| Output with an expiration time of 0 isn't cached. Output with -1 never expires | `outputWithNoExpirationTimeIsNotCached`, `outputThatNeverExpiresIsReplayed` |
| The portlet runs again once its output expires, and gets the ETag of that output to validate | `expiredOutputIsNotReplayedButItsETagIsOffered`, `expiredOutputWithoutAnETagIsNotReplayed` |
| Per-entry time to live. Output without an ETag leaves a cache with a time to live after its own shorter time. Output with an ETag keeps the cache's time to live, and leaves when that ends | `shortLivedOutputLeavesACacheWithATimeToLive` (one wait of 1.1 s) |
| Render, header and resource output are kept apart | `eachRenderPhaseHasItsOwnCache` |
| Purging removes public output for everyone, and private output of that session only | `purgingRemovesPublicOutputForEveryone`, `purgingRemovesPrivateOutputOfThatSessionOnly` |
| A resource whose ETag the browser sends is not sent again | `aResourceMatchingTheBrowsersETagIsNotSentAgain` |

The size-eviction listener of MOD-D43 (`InsufficientSizeCacheEventListener`) listens on other
caches, which `ehcache.xml` lists. `InsufficientSizeCacheEventListenerTest` in
`uPortal-utils-core` already runs and checks eviction for lack of room through Ehcache.

Findings for P4-3, from reading the code while writing these tests:

* In production the caches for portlet output have `timeToLiveSeconds="0"`. `cacheElement` sets an
  entry's time to live only when it is shorter than the cache's, so in production no entry gets a
  per-entry time to live. Output stays until it is idle for 5 or 10 minutes or is evicted, and the
  output's own expiration time decides whether it is replayed. Caffeine's per-entry expiry would
  change this unless P4-3 keeps the rule.
* `getCachedPortletData` keeps an expired entry that has an ETag. Ehcache 2 drops an expired
  entry when it is read, so that branch never runs. The test pins what happens today: an ETag
  doesn't keep output past the cache's time to live.

### Cluster lock

| Test | Change |
| --- | --- |
| `testWithinLastRunDelay`, `testWithinServerBiasDelayDifferentServer` | no `getLock` stub. Checks that a skipped run never calls `getLock` |
| `testLockThreadPoolDead` | no `getLock` stub. Checks that the lock worker that never started is cancelled |
| `testConcurrentCreateLocking` | its own mutex name, so three threads really race to create it |
| `testNotAbandoned` | no sleeps. With the lock's last update moved back 50 s in the database against a 60 s age, the lock stays. The owner's update makes it current again |
| `testAbandoned` | no sleeps. With the last update moved back 70 s, the next server takes the lock over and the mutex records the previous server. The old owner's update and release both fail |
| `ClusterLockServiceImplDbBackedTest` | runner and `@Test` annotations back |
| `jpaClusterLockDaoTestContext.xml` | abandoned-lock age 60 s instead of 100 ms (see below) |
| `anAbandonedLockIsUnlockedOnce` (new) | two servers unlock the same abandoned lock one after the other; the second leaves it alone |
| `anAbandonedLockUnlockedAtTheSameMomentIsUnlockedOnce` (new) | both read it locked at the same moment; the second's unlock fails its version check and is swallowed |

On their first CI run, `testConcurrentCreateLocking` and `testDbOnlyTryLockFunction` failed on
MariaDB 12.3 (DB integration run 47539743006, job 145740244992), on the MariaDB 13 canary (2 and 3
holders of a lock that one may hold) and on the MySQL 26 canary. The shared test context set a
100 ms abandoned-lock age, and MySQL and MariaDB store the lock times in whole seconds. A lock
stored at the start of its second looked abandoned as soon as it was taken, so each waiting thread
took it over. Production uses 60 s, which is now the test value too. With `ClusterMutex` cutting
its times to whole seconds on HSQLDB (a local change, not committed), `testConcurrentCreateLocking`
fails at 100 ms and every lock test passes at 60 s.

That run also showed a product bug, fixed on this branch in a separate commit. When two servers
found the same abandoned lock one after the other, the second read the mutex after the first had
unlocked it. The mutex was still older than the age, so the second unlocked it again and got an
`IllegalStateException` out of `getLock`, where it should have lost the race quietly. The lock
service logs that and skips its run, so no lock was held twice. `unlockAbandonedLock` now checks
that the mutex is still locked. `anAbandonedLockIsUnlockedOnce` failed with "Cannot unlock already
unlocked mutex" before the fix.

When two servers act at the same moment, both read the mutex as locked and abandoned in their own
transactions. The new check passes for both, and both unlock it. The first commits. The second's
update carries the version it read, which has moved on, so it matches no row. Hibernate raises an
`OptimisticLockException`, `unlockAbandonedLock` catches it, and the transaction rolls back
quietly. The second server loses the race without an error, before and after the fix.
`getLock` then tries again with a fresh read, and the version check lets one server take the lock.
`anAbandonedLockUnlockedAtTheSameMomentIsUnlockedOnce` pauses the second server after its read and
checks this. It fails when the `OptimisticLockException` is rethrown. Operators have nothing to
do: the fix only replaces a warning and a skipped run with a lost race, so a LOG row is enough
and UPGRADING doesn't need a line.

They are in `uPortal-webapp`, so `db-integration.yml` runs them on every vendor with the rest of
that module's tests.

### Portlet preferences

The empty tests of `PortletPreferencesRESTControllerTest`, and the new ones beside them, go through Spring MVC
(`MockMvcBuilders.standaloneSetup`). The user's authorization principal is stubbed where
`AuthorizationPrincipalHelper` creates it (`Mockito.mockStatic`), so the controller's own check
decides.

| Who | Request | Result | Test |
| --- | --- | --- | --- |
| may configure the portlet | read definition preferences | 200 with them | `getDefinitionPrefs` |
| may not | read them, composite or single | refused, the preferences never opened | `getDefinitionPrefsSessionNonConfig`, `getDefinitionPrefsSingleOnlyNonConfig` |
| may configure only another portlet | read or write them | refused | `definitionPrefsNeedConfigurePermissionOnThatPortlet` |
| may configure the portlet | write definition preferences | stored in the definition only | `putDefinitionPrefs` |
| may not | write them | 403, nothing opened or stored | `putDefinitionPrefsSessionNonConfig` |
| any signed-in user | write own entity preferences | stored in the entity, the definition never opened | `entityPrefsNeedNoConfigurePermissionAndLeaveTheDefinitionAlone` |
| any signed-in user | name another user or entity in the request | ignored, the requester's own entity is used | `entityPrefsAreAlwaysTheRequestingUsers` |

Guests, unauthenticated sessions and requests without a session were already tested through
direct calls.

## Seeded faults

Each fault was put in the product code, the test class run, and the file restored with
`git checkout`. JDK 21, HSQLDB.

| Fault | Where | Fails |
| --- | --- | --- |
| The private key ignores the session | `PrivatePortletCacheKey` | `privateOutputIsReplayedOnlyInTheSessionThatRenderedIt` ("the same user in another session"), `purgingRemovesPrivateOutputOfThatSessionOnly` |
| Every scope is public | `PortletCacheControlServiceImpl.getPortletState` | `privateOutput...` ("output is private by default"), `purgingRemovesPrivateOutputOfThatSessionOnly` |
| No per-entry time to live | `cacheElement` | `shortLivedOutputLeavesACacheWithATimeToLive` ("removed after 1 s") |
| Output that never expires (-1) expires | `getPortletState` | `outputThatNeverExpiresIsReplayed` |
| Expired output is replayed | `getPortletState` | `expiredOutputIsNotReplayedButItsETagIsOffered`, `expiredOutputWithoutAnETagIsNotReplayed`, `shortLived...` |
| Purging skips private output | `purgeCachedPortletData` | `purgingRemovesPrivateOutputOfThatSessionOnly` |
| The locale is left out of the public key | `PublicPortletCacheKey` | `publicOutputIsKeptPerLocale`, `shortLived...` |
| Any browser ETag matches | `getPortletState` | `aResourceMatchingTheBrowsersETagIsNotSentAgain` ("the cached copy is sent") |
| An expiration time of 0 is cached | `shouldOutputBeCached` | `outputWithNoExpirationTimeIsNotCached` |
| The cached ETag is not offered | `getPortletState` | `expiredOutputIsNotReplayedButItsETagIsOffered`, `shortLived...` |
| Resources use the render caches | `getPortletResourceState` | `eachRenderPhaseHasItsOwnCache`, `aResourceMatching...` |
| Expired entries with an ETag are dropped | `getCachedPortletData` | none: the branch never runs on Ehcache 2 (see the findings above) |
| Header output uses the render caches | `getPortletRenderHeaderState` | none: header and render output have different keys, so nothing a caller sees changes |
| A lock is never abandoned | `JpaClusterLockDao.isLockAbandoned` | `testAbandoned` ("70 s old, over the 60 s age"), `anAbandonedLockIsTakenOver` |
| The age counts from the lock's start, not its last update | `isLockAbandoned` | `testAbandoned` only |
| Any server may update or release | `validateLockedMutex` | `testAbandoned`, `testWrongServerUpdate`, `testWrongServerRelease` |
| The previous server is not recorded | `ClusterMutex.unlock` | `testAbandoned`, `testWithinServerBiasDelaySameServer` |
| An update doesn't move the last update | `ClusterMutex.updateLock` | `testNotAbandoned` ("the update moved the last update to now"), `aLiveLockStaysWithItsServer` |
| No last-run delay | `ClusterLockServiceImpl.doInTryLock` | `testWithinLastRunDelay` |
| No server bias | `doInTryLock` | `testWithinServerBiasDelayDifferentServer` |
| A worker that never started is not cancelled | `doInTryLock` | `testLockThreadPoolDead` |
| The function runs without the database lock | `doInTryLock` | `testDbOnlyTryLockFunction` ("failed with an exception") |
| A locked mutex is not checked | `JpaClusterLockDao.getLock` | `testConcurrentCreateLocking`, `testNotAbandoned`, `testAbandoned` and others |
| Lock times in whole seconds, as MySQL and MariaDB keep them, at a 100 ms age | `ClusterMutex.now` | `testConcurrentCreateLocking` ("Cannot unlock already unlocked mutex"). At 60 s nothing fails |
| The second unlock at the same moment rethrows its optimistic lock failure | `unlockAbandonedLock` | `anAbandonedLockUnlockedAtTheSameMomentIsUnlockedOnce` ("B failed instead of losing the race") |
| A lost create race throws | `findOrCreateClusterMutex` | `testConcurrentCreateLocking`, `testLostCreationRace`, `testConcurrentCreation` |
| Reading definition preferences skips the check | `getDefinitionPreferences` | `getDefinitionPrefsSessionNonConfig`, `getDefinitionPrefsSingleOnlyNonConfig`, `getDefinitionPrefs`, `definitionPrefsNeedConfigurePermissionOnThatPortlet` |
| Writing definition preferences skips the check | `putDefinitionPreferences` | `putDefinitionPrefsSessionNonConfig`, `definitionPrefsNeed...` |
| `canConfigure` gets another portlet's id | `canConfigure` | `getDefinitionPrefs`, `putDefinitionPrefs`, `definitionPrefsNeed...` |
| Entity writes open the definition preferences | `putEntityPreferences` | `entityPrefsNeedNoConfigurePermissionAndLeaveTheDefinitionAlone` and 9 older entity tests |

My first try at the private key fault changed only `equals`; `hashCode` still told the sessions
apart, and no test failed. The fault above sets the key's session to one value.

Timing: under a load average of 7.5 on 4 cores, both DB-backed service tests passed 10 runs each
and `testConcurrentCreateLocking` passed 20 runs (a local loop, not committed). The 2014 failures
didn't come back.

## Runs

Before each push I ran `uPortal-webapp` and `uPortal-api-rest` in full on JDK 21 and 25 with
`spotlessCheck`. Of 829 tests none failed, and 50 belong to other ignored classes. After the lock
fix: the lock package and `uPortal-utils-core` on JDK 21 and 25, `spotbugsMain` on
`uPortal-utils-core`.

First push, uPortal `1078e5b92`:

| Run | Result |
| --- | --- |
| CI 47539714699 | red on JDK 21 only from the time zone tests in America/Havana: the four known ones in `uPortal-events` and `TermDateZoneTest` in `uPortal-io-types`. JDK 25 was cancelled after that |
| DB integration 47539743006 (manual, all vendors) | PostgreSQL 18, MySQL 9.7, Oracle 23, SQL Server 2025 and the PostgreSQL 19 canary passed. MariaDB 12.3 and the MariaDB 13 and MySQL 26 canaries failed the lock tests (see Cluster lock) |
| DB copy tool 47539714681 | passed |
| uPortal-start, paired by the coordinator | Integration 47539766393, CI 47539766382, HTTP replay 47539766520, Migration equivalence 47539766412, G-index 47539766392 |

SECOND_RUNS

## Proposed LOG rows

| ID | Area | Entry | Status |
| --- | --- | --- | --- |
| MOD-I? | Tests | The tests of the portlet output cache run again (ignored since 2017). `PortletCacheControlServiceImplTest` goes through the service and checks who gets cached output and until when, and that purging removes it. Only its fixture knows Ehcache. Closes rank 5 of `notes/plan-audit.md`. | Done |
| MOD-I? | Tests | Each ignored test of the cluster lock runs again. The abandoned-lock tests move the last update back in the database instead of sleeping. Closes rank 10 of `notes/plan-audit.md`. | Done |
| MOD-I? | Tests | The empty tests of the definition preference checks now go through Spring MVC and check who may read and write definition and entity preferences. Closes rank 8 of `notes/plan-audit.md`. | Done |
| MOD-I? | Locking | **Bug.** When servers found the same abandoned cluster lock one after the other, the second unlocked the already unlocked mutex again and `getLock` threw `IllegalStateException`, so that server skipped its run with a warning. The lock still had one holder. Found by the revived lock tests on MariaDB (run 47539743006). | **Fixed** on `test/revive-ignored-tests`: `unlockAbandonedLock` checks that the mutex is still locked; `anAbandonedLockIsUnlockedOnce` |
| MOD-I? | Tests | The lock tests' shared context used a 100 ms abandoned-lock age, below the whole seconds of MySQL and MariaDB lock times, so concurrent lock tests saw fresh locks as abandoned. | **Fixed**: 60 s, the production default |
| MOD-I? | Cache | In production no portlet output entry gets a per-entry time to live, because the caches have none to compare with. The expired-with-ETag branch of `getCachedPortletData` never runs on Ehcache 2. For P4-3 to decide. | Open |
