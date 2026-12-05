<!-- markdownlint-disable -->

# Upstream master merged into the uPortal 6 work (2026-12-05)

Branch `chore/sync-upstream-master` in uPortal, from the integration branch at `f3c9d78737`. It
merges upstream `master` at `f7f0ad4664`, which is 17 commits after the last common commit
`657741e9b3`. uPortal-start's upstream `master` (`2a519ad7f5`) is already part of its integration
branch, so its topic branch is the tip `56c8c36c99` unchanged.

The merge is a merge commit, so upstream's commits keep their ids. The LOG has no entry for an
earlier sync to copy the message from. The message lists the conflicts and how each was
resolved. One change that wasn't a conflict follows in its own commit: SpotBugs 4.10.5.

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
| SpotBugs 4.10.4 to 4.10.5 (#3055) | Taken, in its own commit | The fork keeps the version in `gradle.properties`, which the merge didn't touch |
| release plugin 3.1.0 to 3.2.0 (#3039) | Already in the fork | |
| Joda-Time 2.14.3 to 2.15.1 (#3035) | Not taken | The fork has no Joda-Time dependency (ADR 0007). Only the webapp's exclusion of the transitive jar and a freeze rule mention it |

## Checks

Local, on this machine. Maven Central answered 429 on the first compile and again on the one
retry. The builds below used Google's mirror through an init script outside the repository
(agent guide, section 8).

* `compileTestJava` for every module on JDK 21: passed.
* Tests of the modules the merge changes (`uPortal-soffit-core`, `uPortal-soffit-renderer`,
  `uPortal-security-core`, `uPortal-spring`, `uPortal-web`, `uPortal-layout-impl`,
  `uPortal-io-core`, `uPortal-api-rest`, `uPortal-api-internal`, `uPortal-portlets`,
  `uPortal-webapp`): passed on JDK 21 and on JDK 25. Each run had 1698 tests, of which 152 were skipped.
* `spotlessCheck`, and `spotbugsMain` with SpotBugs 4.10.5 on the six modules whose main code the
  merge changes: passed. CI runs SpotBugs on the other modules.
* The freeze store check: no rule grew.
* `check-commit-messages.sh` and `vale.sh commits` fail on the range, on upstream's own messages.
  The second proposed row has the list.

CI runs:

The runs are added below once they finish.

## Proposed LOG rows

| ID | Area | Issue | Resolution / status |
| --- | --- | --- | --- |
| MOD-I? | Security | With jjwt 0.13 the portal derives the HMAC key from `org.apereo.portal.soffit.jwt.signatureKey` when the context starts. A key that decodes from Base64 to fewer than 32 bytes now stops the portal at startup with a message that gives the property. With 0.11.5 such a key failed, or was accepted, when the first token was signed. From upstream PR 3010 | **Open**, for the owner: a line in `docs/UPGRADING-6.0.md` under the security heading. The default key and uPortal-start's settings are long enough |
| MOD-I? | CI | The commit checks fail on a range that contains upstream's commits. With their pull request number, the subjects of six are longer than 72 characters (`514a126290`, `672ee2c30f`, `f0285b6aec`, `c01247abf4`, `fc4d5bc930`, `2484b9a78c`), and `vale.sh commits` flags `f16b5e09cd` for "the tree" and for a trailer that credits a tool. Upstream's history can't be reworded. `vale.sh` can skip commits listed in `.github/vale/commit-exceptions.txt`, and `check-commit-messages.sh` has no such list | **Open**, for the owner. The topic doesn't change the checks. Its Commit messages job is red for this reason alone. The landing needs a decision: list the seven commits as exceptions and make the subject check read the list, or check only the first-parent commits of a range |
| MOD-I? | Build | Upstream `master` merged at `f7f0ad4664` (17 commits since `657741e9b3`). The fixes that upstream merged now have upstream's code, and each keeps the fork's extra test where it has one | **Done** on `chore/sync-upstream-master`. The next sync starts from `f7f0ad4664` |
