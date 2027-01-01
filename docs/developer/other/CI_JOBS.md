# CI jobs

This page is for anyone who reads, runs or changes uPortal's CI. It says what each job checks, how
the Gradle cache works, how to run the checks on your machine and how to add a job. The workflows
are in `.github/workflows`, and their scripts are in `.github/scripts`.

## Workflows

| Workflow | Runs on | Checks |
| --- | --- | --- |
| `CI` (`CI.yml`) | Pushes to `master`, pull requests, by hand | The build and the tests, static analysis, the JavaScript, commit messages and prose |
| `DB integration` (`db-integration.yml`) | Pushes to `master`, pull requests, nightly, by hand | The tests of `uPortal-webapp` on PostgreSQL 18, MariaDB 12.3, SQL Server 2025, MySQL 9.7 and Oracle 23 |
| `DB copy tool` (`db-migrate.yml`) | Pushes to `master`, pull requests, nightly, by hand | `uPortal-db-migrate` on real servers, see [Testing the database copy tool](DB_COPY_TOOL_TESTING.md) |
| `AD LDS` (`adlds.yml`) | Nightly, by hand | SmartLDAP and an LDAP attribute source against Microsoft's AD LDS, which has the search limits of Active Directory |
| `Vendored sources` (`vendored-sources.yml`) | Changes of the copies or of the check in pushes to `master` and pull requests, by hand | That the copies of Pluto and Spring Portlet MVC differ from upstream only as recorded |
| `Workflow lint` (`workflow-lint.yml`) | Changes in `.github` in pushes to `master` and pull requests, by hand | zizmor, actionlint and the tests of the scripts in `.github/scripts` |

A newer push to a pull request cancels the older run. A push to `master` waits for the run before
it, and GitHub drops an older run that is still waiting. A push never cancels a run that was started
by hand or by the schedule, because the event is part of the concurrency group.

A push to any other branch starts nothing. Open a pull request, or start a workflow by hand on the
branch. A manual run has all jobs of a push to `master`, except the dependency graph. In
`DB integration` and `DB copy tool` it also has the nightly jobs.

**Merge uPortal 6.0 here before uPortal-start.** The workflows on uPortal-start's `master` build and test the
`master` of this repository. No workflow here starts a portal. A pull request here says nothing about the
portal in a browser, and one in uPortal-start shows only its `CI`, without the Playwright job, and `Workflow
lint`. Its page `docs/developer/ci-jobs.md` has the details.

### CI

Every cell of the build job compiles all Java modules and runs their tests with `./gradlew build
jacocoAggregateReport`.

| Run | Cells |
| --- | --- |
| Push to `master`, pull request, manual run | Linux with Temurin 21 and 25, Windows with Temurin 25 |
| Manual run with `nightly` ticked | The cells above, plus Linux with Zulu and Corretto on 21 and 25, and macOS with Temurin 25 |

`CI` has no schedule, so the `nightly` set runs only when somebody starts it. A failed cell doesn't
cancel the others (`fail-fast: false`), so one run shows whether a failure belongs to one Java
version or one platform.

The cell with Linux and Temurin 21 is in every set, and it alone runs the steps whose result is the
same in each cell:

* The web component tests. They need Chromium, which only this cell installs. The other cells set
  `skipWebComponentTests`, which leaves out the `vpTest` task.
* SpotBugs with FindSecBugs. It fails on a finding that the baseline of the module doesn't list, see
  [Static analysis](STATIC_ANALYSIS.md). The first findings show as annotations, and the reports are
  in the artifact `spotbugs-reports`.
* The number of tests. It fails when a module executes fewer tests than `config/test-counts.txt` says,
  or isn't in that file, because a test that JUnit no longer finds doesn't fail the build. The step
  prints how many more tests each module has than the file says. Rewrite the file when that number
  grows, when you add a module, and after you remove tests on purpose: run `./gradlew test`, then
  `.github/scripts/test-counts.py --write config/test-counts.txt`.
* The JavaScript lint and the theme's JavaScript tests (`lint-js` and `test-js` in `package.json`).
* The upload of the coverage to Coveralls.
* The warnings of javac and Error Prone. The other cells set `quietCompile` and print errors only.

The smaller jobs of `CI`:

| Job | Checks |
| --- | --- |
| `Commit messages` | Conventional Commits subjects, the prose of the messages, and that the ArchUnit store of old API uses didn't grow (`check-freeze-store.py`, not in a manual run) |
| `Prose (Vale)` | The docs that `vale.sh` lists in `DOC_PATHS` |
| `Submit dependency graph` | Nothing. On a push to `master` it sends the dependencies to GitHub |

### DB integration

The jobs run `:uPortal-webapp:test` with the database given in `uportal.test.db.*`, then
`RootContextImportExportTest` on a database of its own (`import-test-db.sh`). The images are pinned
by digest, and Renovate updates the digests. The canaries are the next releases (PostgreSQL 19,
MySQL 26 and MariaDB 13). They run nightly and by hand, and they are the only jobs that may fail.

On SQL Server, the tests of the cache removals between servers also run with `READ_COMMITTED_SNAPSHOT`
off and on.

### Vendored sources

`uPortal-pluto` and `uPortal-spring-portlet` have source copied from other projects. The file
`expected-import.diff` in each module has every difference from the official `-sources` jars. The
job runs the module's `verify-import.sh`, which downloads the jars from Maven Central, checks their
SHA-256 and compares the differences with that file. A change to a copy has to update the file in the
same commit, so that a reviewer sees it:

```bash
uPortal-pluto/verify-import.sh --update
```

| Exit status | Meaning | What to do |
| --- | --- | --- |
| 1 | The differences aren't the recorded ones. The log has what changed | Run it with `--update` and commit the file, or take the change back |
| 2 | A download failed, so the job compared nothing | Run the job again |
| 3 | A jar has another SHA-256 than the recorded one, so the job compared nothing | Find out why before anything else. A released jar never changes on Maven Central |
| 4 | `diff` isn't GNU diff, so nothing was compared. Other programs group the changed lines in another way | Install GNU diffutils. The runners of the job have it |

It is a workflow of its own because it needs Maven Central, and its result can change only with these
files.

## Why SpotBugs shares a cell

SpotBugs runs in the same Gradle call as the tests, on a runner with 4 CPUs. Beside it the tests of
`uPortal-webapp` took 5.6 minutes, and 1.9 minutes without it. The whole cell took about 16 minutes,
and the cell with Temurin 25 about 7. A job of its own would cut the wait for a push to about 10
minutes. It would also cost about 15 percent more runner time, because it compiles every module
again. Split it when waiting costs more than runner time.

One compile shared by the three workflows was rejected. It would save about 10 runner minutes a
push, but a job can only wait for jobs of its own workflow.

## Gradle cache

Each Gradle job uses `gradle/actions/setup-gradle` with `cache-provider: basic`. The enhanced
provider has cleanup and shares parts of entries, but it's under a commercial license.

The key of an entry is the operating system and a hash of the build files, without a job name.
GitHub never replaces an entry, so the first job to finish decides what is in it. The copy tool's
job is often the first. Its entry had 416 MB, and the widest job needs 550 MB. The jobs that need more
would then download the rest in every run. So
one job per key saves it, the one with the widest Gradle work: the Linux cell with Temurin 21, and
the Windows and macOS cells for their own keys. All other jobs only read, with
`cache-read-only: true`.

* Only a run on the default branch saves an entry. Pull requests and other branches read the entries
  of the default branch.
* An entry stays until a `*.gradle` file or the wrapper's properties change. A new version in
  `gradle.properties` doesn't change the key. GitHub deletes entries that nobody used for 7 days.
* GitHub allows 10 GB of entries per repository.
* With an entry, the test step on PostgreSQL took 146 seconds in place of 306.

## Run the checks on your machine

```bash
./gradlew build -PskipWebComponentTests                 # what most cells run, without Chromium
./gradlew :uPortal-webcomponents:installChromium build  # with the web component tests
./gradlew spotbugsMain                                  # SpotBugs, which build leaves out
npm run lint-js && npm run test-js
.github/scripts/check-commit-messages.sh origin/master..HEAD
.github/scripts/vale.sh commits origin/master..HEAD
.github/scripts/vale.sh docs
.github/scripts/check-docs.py                           # links, paths of pages and MOD numbers
.github/scripts/check-freeze-store.py "$(git merge-base origin/master HEAD)"
.github/scripts/check-workflows.sh                      # after a change in .github, needs actionlint
uPortal-pluto/verify-import.sh                          # after a change there, needs Maven Central
uPortal-spring-portlet/verify-import.sh                 # the same
```

Some tests fail on one Java version only. Set `JAVA_HOME` for the Gradle call to test on both Java
21 and Java 25. [Testing a change](../internals/testing.md) says which tests a change needs, and how
to run them on another database.

## Add a job

1. Decide whether it needs a job. A step in the Linux cell with Temurin 21 saves the start of a
   runner and a compile. A job of its own gives its result sooner.
2. Pin each action to a commit and note its version in a comment. Pin images to a digest. Renovate
   updates both.
3. Set `permissions` to what the job needs, `persist-credentials: false` at the checkout, and
   `timeout-minutes`. Pass `${{ }}` values to a script through `env`. zizmor checks most of this.
4. In a Gradle job, copy the step `Setup Gradle` with `cache-read-only: true`. A job that does wider
   Gradle work than the Linux cell should save the cache in its place.
5. Print the cause of a failure as an `::error` annotation or in the last lines of the log. Not
   everybody can download the artifacts.
6. Put more than a few lines of shell into a script with a table test, `<name>.test.sh`, beside it.
   Add the test to `workflow-lint.yml`, which lists them. `check-workflows.sh` finds it by its name.
7. Break something on purpose and see the job fail for that reason.

A required check is known by its job name. When you rename a job, change the branch protection too.
