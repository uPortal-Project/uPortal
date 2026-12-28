# CI jobs

This page is for anyone who reads, runs or changes uPortal's CI. It says what each job checks, how
the Gradle cache works, how to run the checks on your machine and how to add a job. The workflows
are in `.github/workflows`, and their scripts are in `.github/scripts`.

## Workflows

| Workflow | Runs on | Checks |
| --- | --- | --- |
| `CI` (`CI.yml`) | Pushes, pull requests, by hand | The build and the tests, static analysis, the JavaScript, commit messages and prose |
| `DB integration` (`db-integration.yml`) | Pushes, pull requests, nightly, by hand | The tests of `uPortal-webapp` on PostgreSQL 18, MariaDB 12.3, SQL Server 2025, MySQL 9.7 and Oracle 23 |
| `DB copy tool` (`db-migrate.yml`) | Pushes, pull requests, nightly, by hand | `uPortal-db-migrate` on real servers, see [Testing the database copy tool](DB_COPY_TOOL_TESTING.md) |
| `AD LDS` (`adlds.yml`) | Nightly, by hand | SmartLDAP against Microsoft's AD LDS, which has the search limits of Active Directory |
| `Workflow lint` (`workflow-lint.yml`) | Changes in `.github` | zizmor, actionlint and the tests of the scripts in `.github/scripts` |

A newer push to a pull request cancels the older run. A push never cancels a run that was started by
hand or by the schedule, because the event is part of the concurrency group.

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
* The JavaScript lint and the theme's JavaScript tests (`lint-js` and `test-js` in `package.json`).
* The upload of the coverage to Coveralls.
* The warnings of javac and Error Prone. The other cells set `quietCompile` and print errors only.

The smaller jobs of `CI`:

| Job | Checks |
| --- | --- |
| `Commit messages` | Conventional Commits subjects, the prose of the messages, and that the ArchUnit store of old API uses didn't grow (`check-freeze-store.py`) |
| `Prose (Vale)` | The docs that `vale.sh` lists in `DOC_PATHS` |
| `Submit dependency graph` | Nothing. On a push to `master` it sends the dependencies to GitHub |

### DB integration

The jobs run `:uPortal-webapp:test` with the database given in `uportal.test.db.*`, then
`RootContextImportExportTest` on a database of its own (`import-test-db.sh`). The images are pinned
by digest, and Renovate updates the digests. The canaries are the next releases (PostgreSQL 19,
MySQL 26 and MariaDB 13). They run nightly and by hand, and they are the only jobs that may fail.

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
the Windows and macOS cells for their own keys. All other jobs only read. The workflows set this
with `cache-read-only`, from `GRADLE_CACHE_READ_ONLY` and `GRADLE_CACHE_READ_ONLY_SHARED`.

* On `master` every job may save, and pull requests only read. A branch can read its own entries and
  those of `master`.
* An entry stays until a `*.gradle` file or the wrapper's properties change. A new version in
  `gradle.properties` doesn't change the key. GitHub deletes entries that nobody used for 7 days.
* GitHub allows 10 GB of entries per repository.
* With an entry, the test step on PostgreSQL took 146 seconds in place of 306.

### Maven Central mirror

Maven Central answers some requests of CI runners with 429, and jobs failed before their first test.
So each Gradle job runs `central-mirror.sh` after `setup-gradle`. It installs
`.github/gradle/central-mirror.init.gradle`, which resolves Maven Central through Google's mirror.
There is no fallback: a file that the mirror lacks fails the job. The repository variable
`CENTRAL_MIRROR=off` turns it off without a commit. Builds on your machine go to Maven Central,
unless you pass that file with `-I`.

### Seed

A new branch has no entry of its own. Without one from `master` for the same build files, every job
downloads all dependencies. `gradle-seed.sh restore` then unpacks the seed: an artifact with the
dependencies and the Gradle distribution, from a passed push run. When there is no seed, the job
downloads as usual. The step never fails a job.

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
4. In a Gradle job, copy the steps `Setup Gradle` and `Use the Maven Central mirror`, and let the
   job only read the cache. A job that does wider Gradle work than the Linux cell should save in its
   place.
5. Print the cause of a failure as an `::error` annotation or in the last lines of the log. Not
   everybody can download the artifacts.
6. Put more than a few lines of shell into a script with a table test, `<name>.test.sh`, beside it.
   Add the test to `workflow-lint.yml`, which lists them. `check-workflows.sh` finds it by its name.
7. Break something on purpose and see the job fail for that reason.

A required check is known by its job name. When you rename a job, change the branch protection too.

## Rules by branch name

Some rules apply only to branches that `.github/scripts/branches.sh` names. The names are in that
script, and `branches.test.sh` compares the push triggers of the workflows with it:

* Changes go to the integration branch before they go to `master`. It runs what `master` runs.
* A staging branch tests changes before they go to the integration branch. It runs the same jobs.
* A topic branch is for one change. A push runs `CI` on Linux with Temurin 21 and 25 only, and
  `Workflow lint`. Start `DB integration` and `DB copy tool` by hand there. The first runs the
  canaries only when `canaries` is ticked. The second always runs its nightly jobs too, with every
  server and PIT.

These branches save their own Gradle cache. The seed comes from a push run of the integration branch
or a staging branch that passed as a whole. A newer push to a topic or staging branch cancels the
older push run.

The job `Staging check` (`staged.sh`) skips the slow jobs of a workflow when they already passed for
the same files. The proof is a marker, an artifact that the job `Record the pass for this tree`
uploads. A topic branch accepts its own markers and those of the integration and staging branches.
The other two kinds don't accept a topic's. `staged.sh` leaves out the Markdown files that match
`IGNORED`.

`AD LDS` also runs on a push to a branch whose name starts with `test/adlds`.
