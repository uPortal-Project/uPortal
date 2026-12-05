<!-- markdownlint-disable -->

# Upstream master merged into the uPortal 6 work (2026-12-05)

Branch `chore/sync-upstream-master` in uPortal, from the integration branch at `f3c9d78737`. It
merges upstream `master` at `f7f0ad4664`, which is 17 commits after the last common commit
`657741e9b3`. uPortal-start's upstream `master` (`2a519ad7f5`) is already part of its integration
branch, so its topic branch is the tip `56c8c36c99` unchanged.

The merge is a merge commit, so upstream's commits keep their ids. The LOG has no entry for an
earlier sync to copy the message from. The message lists the conflicts and how each was
resolved. One change that wasn't a conflict follows in its own commit: the audience of the ID
token (below). SpotBugs 4.10.5 is left for its own topic.

## Conflicts

| File | Resolution |
| --- | --- |
| `build.gradle` | The fork's SpotBugs block, which reads the version from `gradle.properties`. Upstream's only other change there, the release plugin 3.2.0, was already in the fork |
| `gradle.properties` | Upstream's aspectj 1.9.27, commons-compress 1.28.0 and jjwt 0.13.0, beside the fork's own entries. Upstream's Joda-Time lines are left out |
| `uPortal-layout/uPortal-layout-impl/build.gradle` | The fork's file. The portlet API for the tests comes from the `uPortal-pluto` module, which replaces `${portletApiDependency}` |
| `RDBMUserLayoutStore.java` | Upstream's comment, without the LOG id |
| `persistenceContext.xml` | Upstream's comment, without the LOG id |
| `ResourcesElementsXsltcHelperTest.java` | Upstream's file. The fork's differed by one run reference in the Javadoc |
| `ImportExportContextTest.java` | The fork's file. It is upstream's file plus `testPermissionSetExportImportsAgain` |
| `CounterStoreTest.java` | Upstream's file, plus the fork's test under the name `testBlockTakenBetweenReadAndWriteOnPortalDatabase` |

## The owner's fixes that upstream merged

The remaining difference is `git diff upstream/master -- <files>` at the topic head.

| Fix | Version kept | What still differs from upstream |
| --- | --- | --- |
| PR 3046, permission set import (MOD-I411) | Upstream's bean, which was already identical. The fork's test file | `importExportContext.xml`: the schema locations without a version (Spring 5.3). `ImportExportContextTest`: 207 added lines, the test that exports two permission sets and imports them again. The pull request had only the check of the registered keys |
| PR 3047, structure id race (MOD-I361) | Upstream's code and upstream's `RDBMUserLayoutStoreStructIdTest`, unchanged. The fork's `testStructIdTakenBetweenReadAndWrite` in `RDBMUserLayoutStoreConcurrencyTest` stays too | `getNextStructId` is the same as upstream's. The rest of the file's diff is other fork work, mostly the layout save lock (PR 3049, not merged upstream). Upstream's test runs on its own HSQLDB database. The fork's runs on the database of the test context, which the DB integration workflow points at each vendor |
| PR 3048, counter store under READ COMMITTED (MOD-I362) | Upstream's bean comment and upstream's test, unchanged. The fork's test is kept under a new name | `persistenceContext.xml`: the schema locations only. `CounterStoreTest`: 67 added lines. Upstream's test shows the fault on an HSQLDB database with MVCC and SERIALIZABLE connections. The fork's test runs the same race on the portal database, and it is the one that fails on MariaDB 12.3 without the fix. It now builds the bean with upstream's helper and the context's transaction manager |
| PR 3050, skin elements copy (MOD-I408) | Upstream's, both files | Nothing |
| PR 3051, logout session race (MOD-I427) | Upstream's code and test, which were already identical | `UserInstanceManagerImpl`: two Javadoc blocks in the layout of the fork's google-java-format version. `build.gradle`: the `uPortal-pluto` modules, and HSQLDB for the layout save tests |

No test of either side was dropped. PR 3049 (layout save overlap) is open upstream, and the fork's
version is untouched.

## Dependency changes

| Change | Done | Why |
| --- | --- | --- |
| jjwt 0.11.5 to 0.13.0 (#3010) | Taken | Every fork file that imports `io.jsonwebtoken` is one that upstream's commit migrated. `IdTokenFactory` merged cleanly with the fork's nullness annotations and compiles under NullAway. The jars are Java 7 bytecode. See the first proposed row for a change that sites can notice |
| Jackson 2.22.2 to 2.22.3 (#3043) | Taken | Security release. Java 8 bytecode |
| logback 1.6.3 to 1.6.8 (#3038) | Taken | Java 11 bytecode, like 1.6.3. It asks for SLF4J 2.0.19 where 1.6.3 asked for 2.0.18. The webapp already resolved `slf4j-api` to a 2.0 release |
| aspectj 1.9.25.1 to 1.9.27 (#3054) | Taken | Java 8 bytecode in `aspectjrt` |
| commons-compress 1.27.1 to 1.28.0 (#2972) | Taken | Java 8 bytecode |
| AWS S3 SDK 2.54.17 to 2.59.5 (#3034) | Taken | Java 8 bytecode |
| xmlunit-legacy 2.13.0 to 2.14.0 (#3036) | Taken | Test scope only |
| prettier ~3.9.0 to ~3.10.0 (#3056) | Taken | `npm run lint-js` passes with 3.10.1 |
| SpotBugs 4.10.4 to 4.10.5 (#3055) | Not taken yet | The fork keeps the version in `gradle.properties`, which the merge didn't touch. On staging, 4.10.5 reported 27 findings that 4.10.4 doesn't, in `uPortal-events`, `uPortal-rdbm`, `uPortal-groups-core`, `uPortal-groups-smartldap` and `uPortal-utils-core` (CI run 47541438078). They are lazy initialization of static fields, and fields shared between threads. The update needs its own topic, which fixes them or adds them to the baseline with a reason |
| release plugin 3.1.0 to 3.2.0 (#3039) | Already in the fork | |
| Joda-Time 2.14.3 to 2.15.1 (#3035) | Not taken | The fork has no Joda-Time dependency (ADR 0007). Only the webapp's exclusion of the transitive jar and a freeze rule mention it |

## The audience of the ID token

Upstream's jjwt migration builds the `aud` claim of the OIDC ID token with
`audience().add(iss).and()`. jjwt 0.13 writes that as a JSON array, so `/api/v5-1/userinfo` returned
`"aud": ["/uPortal"]` where uPortal 5.17 and the fork's tip return `"aud": "/uPortal"`. The HTTP
replay found it in run 47525258734 (job 145691163426) for every role:

```
$.jwtClaims.aud: "/uPortal" -> ["/uPortal"]
```

Both forms are valid in a JWT. A client that reads the claim as a string doesn't accept the array,
and jjwt before 0.12 is such a client: its `Claims.getAudience()` returns a `String`. The fork
keeps the string with `audience().single(iss)`, one line that differs from upstream.
`IdTokenFactoryTest.testAudienceIsAString` fails on the merged code (`IdTokenFactoryTest.java:59`)
and passes with the change. The Soffit tokens have no `aud` claim, and the replay didn't report
another difference.

## Checks

Local, on this machine. Maven Central answered 429 on the first compile and again on the one
retry. The builds below used Google's mirror through an init script outside the repository
(agent guide, section 8).

* `compileTestJava` for every module on JDK 21: passed.
* Tests of the modules the merge changes (`uPortal-soffit-core`, `uPortal-soffit-renderer`,
  `uPortal-security-core`, `uPortal-spring`, `uPortal-web`, `uPortal-layout-impl`,
  `uPortal-io-core`, `uPortal-api-rest`, `uPortal-api-internal`, `uPortal-portlets`,
  `uPortal-webapp`): passed on JDK 21 and on JDK 25. Each run had 1698 tests, of which 152 were skipped.
* `spotlessCheck`, and `spotbugsMain` on the six modules whose main code the merge changes:
  passed, with SpotBugs 4.10.5 at the time. CI runs SpotBugs on the other modules, and that is
  where 4.10.5 failed.
* The freeze store check: no rule grew.
* `check-commit-messages.sh` and `vale.sh commits` fail on the range, on upstream's own messages.
  The second proposed row has the list.

CI runs:

uPortal-start's runs are on `56c8c36c99`. The push runs built uPortal `3b1ff4e279`, the head before
the audience change, and the manual runs built `127ab4458c`.

| Repository | Workflow | Run | uPortal commit | Result |
| --- | --- | --- | --- | --- |
| uPortal | CI, push | 47525252420 | `3b1ff4e279` | Failed. Commit messages (job 145690286216) on upstream's messages, and Java 25 (job 145690349436) on the `uPortal-events` zone tests. The Java 21 job was cancelled |
| uPortal | CI, push | 47526753599 | `127ab4458c` | Failed on Java 25 (job 145694915282), the same four tests. Commit messages passed, because the range of this push contains only the commits of the topic. The Java 21 job was cancelled |
| uPortal | DB integration, push | 47525252408, 47526753594 | both | Passed |
| uPortal | DB copy tool, push | 47525252406, 47526753692 | both | Passed |
| uPortal | Workflow lint, push | 47525252548 | `3b1ff4e279` | Passed |
| uPortal | DB integration, manual | 47528967723 | `127ab4458c` | Passed: PostgreSQL 18, MariaDB 12.3, MySQL 9.7, SQL Server 2025, Oracle 23 and the canaries |
| uPortal-start | Integration, push | 47525258795 | `3b1ff4e279` | Passed. Playwright on HSQLDB: 514 passed, none on a retry |
| uPortal-start | HTTP replay, push | 47525258734 | `3b1ff4e279` | Failed (job 145691163426): the `aud` claim, above |
| uPortal-start | CI, G-index, Migration equivalence, push | 47525258735, 47525258786, 47525258838 | `3b1ff4e279` | Passed |
| uPortal-start | HTTP replay, manual | 47528974200 | `127ab4458c` | Passed. "Replay against 5.17" ran (job 145702629878) |
| uPortal-start | Integration, manual | 47528971025 | `127ab4458c` | Passed on the second attempt. In the first, the MySQL 9.7 harness (job 145702668125) stopped before any test, when Maven Central answered 429 for `mysql-connector-j-8.4.0.pom`. That job was run again once (job 145708940272) and passed. Every other job passed in the first attempt, and Playwright passed without a retry on HSQLDB, PostgreSQL 18 and MariaDB 12.3 |

No CI job ran the module tests on Java 21 for this topic, because the Java 25 failure cancels that
job. They passed here on JDK 21 for the modules listed above.

## Proposed LOG rows

| ID | Area | Issue | Resolution / status |
| --- | --- | --- | --- |
| MOD-I? | Security | With jjwt 0.13 the portal derives the HMAC key from `org.apereo.portal.soffit.jwt.signatureKey` when the context starts. A key that decodes from Base64 to fewer than 32 bytes now stops the portal at startup with a message that gives the property. With 0.11.5 such a key failed, or was accepted, when the first token was signed. From upstream PR 3010 | **Open**, for the owner: a line in `docs/UPGRADING-6.0.md` under the security heading. The default key and uPortal-start's settings are long enough |
| MOD-I? | CI | The commit checks fail on a range that contains upstream's commits. With their pull request number, the subjects of six are longer than 72 characters (`514a126290`, `672ee2c30f`, `f0285b6aec`, `c01247abf4`, `fc4d5bc930`, `2484b9a78c`), and `vale.sh commits` flags `f16b5e09cd` for "the tree" and for a trailer that credits a tool. Upstream's history can't be reworded. `vale.sh` can skip commits listed in `.github/vale/commit-exceptions.txt`, and `check-commit-messages.sh` has no such list | **Open**, for the owner. The topic doesn't change the checks. The Commit messages job of its first push (run 47525252420) is red for this reason alone, and a staging branch with the merge will fail the same way. The landing needs a decision: list the seven commits as exceptions and make the subject check read the list, or check only the first-parent commits of a range |
| MOD-I? | Security | Upstream's jjwt 0.13 migration (PR 3010) writes the `aud` claim of the ID token as an array with one element, where 5.17 wrote a string. Found by the HTTP replay (run 47525258734) | **Fixed** in the fork: `IdTokenFactory` writes one audience as a string again, with `IdTokenFactoryTest`. **Open**, for the owner: the same one-line change as a pull request upstream, or the array as an intended difference in 6.0 |
| MOD-I? | Tests | Tests in `uPortal-events` fail in CI on Temurin 25.0.5+2 (run 47525252420, job 145690349436): `AggregationIntervalJodaParityTest.startsAndEndsAsJodaTimeDid` (58 of 532 cases, all `America/Havana`) and `daysStepForwardThroughHavanasMidnightFallBack`, and `AggregationIntervalHelperImplZoneTest.startsATermOnTheMidnightItWasStoredWith` and `startsAQuarterOnTheMidnightOfTheInstantsOffset`. Havana's midnight on 2026-11-01 and on 2027-01-01 has the offset -04:00 there, where the tests expect -05:00. The merge doesn't touch the module. The same tests pass here on OpenJDK 25.0.5 with tzdata 2026e and on JDK 21. The likely cause is newer time zone data in the runner's JDK, in which Cuba no longer returns to standard time. The tip's last CI run is from 2026-11-10. The Java 21 job of the run was cancelled when the Java 25 job failed | **Open**, not fixed on this topic. The tests need dates or a zone whose rules can't change, such as a fixed recording of the rules. Until then the CI run of every topic is red on Java 25 |
| MOD-I? | Build | Upstream `master` merged at `f7f0ad4664` (17 commits since `657741e9b3`). The fixes that upstream merged now have upstream's code, and each keeps the fork's extra test where it has one | **Done** on `chore/sync-upstream-master`. The next sync starts from `f7f0ad4664` |
