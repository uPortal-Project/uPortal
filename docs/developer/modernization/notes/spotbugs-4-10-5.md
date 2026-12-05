<!-- markdownlint-disable -->

# SpotBugs 4.10.5

Branch `build/spotbugs-4-10-5` in uPortal, from the integration branch at `f3c9d7873`. It takes
SpotBugs from 4.10.4 to 4.10.5 (upstream pull request 3055). The fork keeps the version as
`spotbugsVersion` in `gradle.properties` and runs SpotBugs with FindSecBugs at effort max as a
ratchet, with one baseline per module in `config/spotbugs/baseline/` (MOD-D27). There is no
uPortal-start branch: nothing there changes.

## The findings

The staging run for landing 15 (CI run 47541438078, job 145745787771, commit `33710e6af`) built
with 4.10.5 and ran `spotbugsMain` on every module with `--continue`. All 59 module reports are in
its `spotbugs-reports` artifact. The modules below failed with 25 findings in all (the brief
counted 27). The other modules passed against their baselines.

| Module | Class | Pattern | Fields |
| --- | --- | --- | --- |
| uPortal-events | `PortalRawEventsAggregatorImpl` | `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` | `eventAggregationBatchSize`, `intervalAggregationBatchSize` |
| uPortal-rdbm | `HibernateStyleCounterStore` | `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` | `incrementSize`, `initialValue` |
| uPortal-groups-smartldap | `SmartLdapGroupStore` | `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` | `resolveMemberGroups` |
| uPortal-utils-core | `JdbcAuthDao` | `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` | `authTokenLength` |
| uPortal-utils-core | `SmartCache` (entry wrapper) | `AT_NONATOMIC_64BIT_PRIMITIVE` | `lCreationTime`, `lCacheInterval` |
| uPortal-utils-core | `RDBMEntityLockStore` | `LI_LAZY_INIT_STATIC` | `allLockColumns` |
| uPortal-groups-core | `RDBMEntityGroupStore` | `LI_LAZY_INIT_STATIC` | 16 SQL strings, from `allGroupColumns` to `updateGroupSql` |

## Decisions

The branch fixes all 25 findings. The baselines keep their content.

| Finding | Decision | Reason a reviewer can check |
| --- | --- | --- |
| 16 lazy SQL strings in `RDBMEntityGroupStore` | Fix: `static final` constants, and each getter returns its constant | Each string uses only compile-time constants and the static helpers `groupAlias`, `memberAlias` and `sqlQuote`, which read only constants. Nothing set at run time, such as a table prefix or a property, goes into them. `RDBMEntityGroupStoreSqlTest` pins all 16 strings. |
| `RDBMEntityLockStore.allLockColumns` | Fix: `static final` constant after the column names | The column name fields aren't final, but nothing assigns them after their declarations (`grep` for assignments finds only lines 39 to 44). The constant is declared after them, so class initialization reads their values. `RDBMEntityLockStoreSqlTest` pins the list and the insert and select statements that use it. |
| `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` (6 fields) | Fix: `volatile` | Spring sets each field once through a setter (`@Value` on five, a `groupsContext.xml` property on `resolveMemberGroups`), and request or worker threads read it. Setter injection rules out `final`. `volatile` keeps the defaults and the setters. |
| `AT_NONATOMIC_64BIT_PRIMITIVE` in `SmartCache` | Fix: `volatile` | A `volatile` long is written atomically. `get` is synchronized, but `sweepCache` reads the fields without the lock. `setCreationTime` and `setCacheInterval` are unused, so `final` with those setters removed would also work. That removes methods, so this branch keeps to `volatile`. |

A test can't show that `volatile` makes a write visible to another thread, so the `volatile`
changes have no test. The SpotBugs run without the findings is the evidence for them.

## Effect on sites

Nothing. The SQL text is the same, the settings keep their defaults and properties, and SpotBugs
runs only in the build.

## Commits

One commit per kind of fix, and the version bump last. Each commit passes `spotbugsMain` on the
version it builds with.

1. `refactor(groups): build the group store sql as constants`
2. `refactor(utils): build the lock store column list as a constant`
3. `fix: mark settings written by spring setters volatile`
4. `fix(utils): mark the smartcache entry times volatile`
5. `build(deps): update spotbugs to 4.10.5`

## Proposed LOG rows (MOD-I? numbers to be set by the coordinator)

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I? | Static analysis | SpotBugs 4.10.5 reports 25 findings that 4.10.4 doesn't (staging run 47541438078). The 17 `LI_LAZY_INIT_STATIC` findings are SQL strings that `RDBMEntityGroupStore` and `RDBMEntityLockStore` build on first use. The 6 `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` findings are settings that Spring sets through setters. The 2 `AT_NONATOMIC_64BIT_PRIMITIVE` findings are long fields in `SmartCache`. | **Fixed** (`spotbugs-4-10-5`). The SQL strings became `static final` constants, and new tests pin their text. The other fields became `volatile`. The baselines keep their content. |
| MOD-I? | Build | SpotBugs update from 4.10.4 to 4.10.5 (upstream pull request 3055). | **Done** (`spotbugs-4-10-5`). |

## Runs

All local runs used JDK 21 (the default here) without the Google mirror. The permission check
refused the mirror init script. Maven Central answered 429 at times, and the coordinator allowed
up to four retries of the plain command with waits between them. The third retry got through.

| What | Commit | Result |
| --- | --- | --- |
| The two SQL tests, copied onto the old code | `f3c9d7873` | pass (3 tests in uPortal-groups-core, 1 in uPortal-utils-core) |
| Seeded fault: `INSERT_MEMBER_SQL` without the space before `)` | head, reverted | `RDBMEntityGroupStoreSqlTest.memberStatements` fails with `ComparisonFailure` at line 109 |
| `spotbugsMain` on the five modules, SpotBugs 4.10.4 | the last fix commit, before the bump | pass, 0 findings in each report |
| `spotbugsMain` on the five modules, SpotBugs 4.10.5 | head | pass, 0 findings in each report |
| `spotbugsMain` on every module, SpotBugs 4.10.5 | head | 48 modules pass with 0 findings. 10 modules didn't build because of 429 (list below) |
| `test` on the five modules | head | uPortal-groups-core 11 of 11, uPortal-utils-core 49 of 50 with 1 skipped, uPortal-rdbm 3 of 3. uPortal-groups-smartldap has no tests. uPortal-events 23 of 27: the 4 failures are the known Havana time zone tests (`AggregationIntervalHelperImplZoneTest`, `AggregationIntervalJodaParityTest`), which fail on the integration branch until landing 14 is merged |
| `spotlessCheck` on the five modules | head | pass |
| `check-commit-messages.sh`, `vale.sh commits`, `vale.sh docs` on this note | head | pass |
| `check-freeze-store.py` on the merge base and the head | head | pass, no rule grew |

## Not checked

* `spotbugsMain` on 4.10.5 for the 10 modules that 429 kept from compiling: uPortal-api-rest,
  uPortal-db-migrate, uPortal-groups-grouper, uPortal-groups-ldap, uPortal-hibernate3-dialects,
  uPortal-portlets, uPortal-security-authn, uPortal-session, uPortal-web and uPortal-webapp. The
  branch doesn't change them, and the staging run didn't report any new finding in them. The CI run
  on this branch covers them.
* `spotbugsMain` at the first three commits on their own. The fourth commit, which contains them,
  passes on 4.10.4, and each commit only removes findings.
* JDK 25. CI builds on it.
* Thread visibility. No test shows it (see the decisions).
