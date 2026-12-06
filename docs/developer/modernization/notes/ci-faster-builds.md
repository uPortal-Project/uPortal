# Faster CI for every agent (`ci/faster-builds`)

## Report

Status: ready for re-review, with proof runs for the uPortal changes on `ci/faster-builds`. The
uPortal-start patches in `.claude/modernization/handoff/ci-faster-builds/` went to the session that
owns `ci/faster-builds` in uPortal-start, which merges them with its own commits and runs them.

Done in uPortal:

1. A topic push skips the slow jobs when an earlier push run of the same branch, or a run on the
   integration branch or a staging branch, passed them for the same tree. The tree leaves out the
   modernization notes, as on staging branches. A push that changes only a note no longer costs
   about 50 runner minutes and a 16 to 18 minute wait.
2. The CI matrix no longer cancels the other cells when one fails (`fail-fast: false`).
3. A manual DB integration run on a topic branch runs the three canaries only when asked.

Patches for uPortal-start:

4. The same topic marker change. There the key also covers the uPortal commit, and a topic push
   that changes only notes in either repository skips Integration, G-index, Migration equivalence
   and the replay, about 100 minutes of runners and a 40-minute wait when G-index runs.
5. `install-browsers.sh` stops a Playwright browser install that runs over 300 s and tries it
   again, at most three times (MOD-I444).
6. Integration runs at most six G-migrate pairs at a time, so the nightly set (36 pairs) leaves
   runners for staging and topic runs.

Second round, asked by the coordinator:

7. SpotBugs in a job of its own: tried and not kept. It would add about 15 percent to a
   topic push's CI job minutes, more than the coordinator's limit of 10.
8. A new branch's first Gradle jobs restore a read-only seed from the last passed push run of
   the integration branch or a staging branch. This topic's staging run proves it.
9. One compile per push for the three workflows: measured, not done (below).

Runs and numbers are under "Changes" and "uPortal-start". Proposals that need a decision are under
"Second round".

## uPortal runs from 2026-11-08 to 2026-12-05

I read every run of the fork in this period with `gh api repos/ChristianMurphy/uPortal/actions/runs`,
with its jobs. There were 274 runs with 900 jobs that ran.
The fork had no runs from 2026-10-16 to 2026-11-07, so the busy days are 2026-11-08 to 2026-11-10.
Times are a job's `started_at` to `completed_at`. The wait is `started_at` minus the job's
`created_at`, so it includes the wait for a runner and not the wait for an earlier job.

| Workflow and job | Jobs | Median | 90th percentile | Wait, median and 90th | Failed or cancelled |
| --- | --- | --- | --- | --- | --- |
| CI, Linux with Temurin 21 (build, tests, SpotBugs, web components, lint) | 71 | 16.5 min | 19.2 min | 0 and 3.7 min | 3 failed, 17 cancelled |
| CI, Linux with Temurin 25 | 34 | 7.3 min | 8.4 min | 0 and 7.9 min | 3 failed, 8 cancelled |
| CI, Windows with Temurin 25 | 24 | 8.8 min | 11.6 min | 0.1 and 2.2 min | 4 failed, 4 cancelled |
| CI, macOS with Temurin 25 | 24 | 8.7 min | 9.4 min | 0.1 and 1.5 min | 1 failed, 6 cancelled |
| CI, commit messages | 76 | 0.2 min | 0.2 min | | 13 failed |
| CI, prose | 76 | 0.3 min | 0.4 min | | 6 failed |
| DB integration, PostgreSQL 18 | 90 | 5.3 min | 6.6 min | 0 and 5.3 min | 2 failed, 18 cancelled |
| DB integration, MariaDB 12.3 | 90 | 5.5 min | 6.5 min | 0 and 5.3 min | 2 failed, 19 cancelled |
| DB integration, SQL Server 2025 | 53 | 8.2 min | 9.4 min | 0.1 and 9.2 min | 5 failed, 4 cancelled |
| DB integration, MySQL 9.7 | 44 | 5.5 min | 6.6 min | | 3 cancelled |
| DB integration, Oracle 23 | 44 | 7.0 min | 8.0 min | | 2 failed, 3 cancelled |
| DB integration, three canaries | 60 | 5.3 to 6.0 min | 6.9 min | | 3 failed |
| DB copy tool, PostgreSQL and MariaDB (topic) | 44 | 4.7 min (step) | 5.4 min (step) | | |
| DB copy tool, with MySQL | 22 | 6.7 min (step) | 7.4 min (step) | | |

Whole runs of a topic push that passed, from start to the last job: CI median 17.8 min (90th
percentile 23.7), DB integration 6.5 min (14.3), DB copy tool 5.3 min (9.0). CI sets the wait for a
uPortal push.

Runner minutes on 2026-11-08 to 2026-11-10:

| Workflow | Minutes |
| --- | --- |
| CI | 1564 |
| DB integration | 1934 |
| DB copy tool | 434 |
| The fix branch workflows | 577 |
| Workflow lint | 6 |
| Total | 4515, about 1500 a day |

The wait for a runner is short most of the time, but it reached 10 to 31 minutes in the busy hours
(2026-11-08 13:00, 2026-11-09 21:00 and 22:00, 2026-11-10 04:00, 13:00 and 14:00 UTC), when
both repositories ran topic, staging and manual runs at once. The account runs at most 20 jobs at
a time, so every runner minute saved shortens that wait.

### What failed for reasons outside the change

| Cause | Jobs | Runs | Status |
| --- | --- | --- | --- |
| The Gradle distribution download from services.gradle.org timed out (10 s) | 8 jobs on 2026-11-08 (Chromium install, PostgreSQL, MariaDB, SQL Server, Oracle, canary) | 42464372528, 42464377318, 42465506392, 42465506399, 42473494660 | Fixed before this topic: the wrapper waits 30 s and tries 6 more times (`gradle-wrapper.properties`). No such failure since |
| Maven Central 429 or 403 | 0 | | Not seen in CI in this period. It is a problem of the agents' containers (guide section 8) |
| Runner lost | 0 | | |
| `fail-fast` cancelled the other cells after one failed | 20 cells | 8 runs, such as 47525252420 and 47526753599 today | Fixed here (change 2) |

The other failures came from the changes themselves: the time zone tests of `uPortal-events` on
Java 25 (Windows, macOS, Linux), SQL Server deadlocks and lock tests on the `mssql-id-lock` and
`hibernate56` branches, and commit message and prose findings. The commit message and prose
failures (19) each cost another push, and so another 50 runner minutes, for a check that takes
seconds locally.

### Gradle cache

The log of each Gradle job says whether `setup-gradle` restored an entry. Of 436 Gradle jobs that
passed, 282 (65%) found none and downloaded every dependency and the Gradle distribution.

| Run | Restored | Not restored |
| --- | --- | --- |
| First run of a branch | 3 | 134 |
| Later runs | 151 | 148 |

* A branch reads only its own cache and the default branch's (`master`), and no job saves on
  `master`. So the first run of every topic and staging branch starts cold.
* Only the Linux Temurin 21 cell of CI saves, after 16 minutes. The other jobs of the same push
  start before it saves, and a push that cancels that cell, or a failed cell, saves nothing.
* A job without an entry took longer in its test step: DB integration 336 s against 278 s, the
  copy tool 310 s against 268 s (436 s against 338 s with MySQL), the Java 25 cell 478 s against
  436 s. About 50 s a job, about 70 runner minutes a day.

### Pushes that changed only notes

For each topic branch with more than one push, I compared each push with the one before it
(`gh api repos/ChristianMurphy/uPortal/compare/<before>...<after>`). Of 44 such pushes, 8 changed
only Markdown under `docs/developer/modernization` or `.claude/modernization`, and 1 changed only
other Markdown. Each ran the whole topic set of about 50 runner minutes.

### Canaries in manual runs

A persistence change needs a manual DB integration run (guide section 2). Each one also ran the
three canaries, which are allowed to fail and so prove nothing for the topic. 57 canary jobs ran
in manual runs on topic branches, 309 runner minutes in three days.

## Changes

| # | Commit | Saves |
| --- | --- | --- |
| 1 | `ci: let a topic push skip the slow jobs that passed for its tree` | About 50 runner minutes and the 16 to 18 minute wait on each push that changes only notes. 8 of 44 pushes in the sample, so about 130 runner minutes a day at the November rate |
| 2 | `ci: let every cell of the CI matrix finish when one fails` | The push that agents made only to see the other cells. It costs a few runner minutes when a cell fails |
| 3 | `ci: run the DB canaries on a topic branch only when asked` | About 100 runner minutes a day at the November rate |

### 1. Topic pushes reuse the markers

`staged.sh check` now also runs on a push to a topic branch, with the same key as on a staging
branch. A marker counts when a push run of this topic branch uploaded it. Markers from the
integration branch and staging branches count too, since those run more jobs than a topic push.
A topic push run uploads a marker when its slow jobs pass.

* A staging branch and the integration branch still ignore a topic's marker, so a landing still
  needs a staging run.
* A marker from another topic branch doesn't count. In uPortal the jobs of a topic push depend
  on the tree alone, but in uPortal-start they also depend on the branch.
* A cancelled run doesn't upload a marker. When a push cancels the run of the push before it,
  the slow jobs of the new push run, even if it changes only notes.
* The marker job of DB integration needed `db` and `db-full`, and a topic push skips `db-full`.
  It now runs when `db` passed and `db-full` passed or was skipped on a topic push.
* `staged.test.sh` has 60 rows, 12 of them new or changed. Seeded faults, each reverted after the
  test failed: a marker from any topic branch counts (1 row failed), a staging lookup accepts a
  topic's marker (5 rows), a topic push ignores its own markers (4 rows).
* The job is still named `Staging check`, so `tip-status.sh` and the guide don't change.

The change to `staged.sh`, for a port:

* `find_marker` takes a third argument, the topic branch. A marker whose run is on a topic branch
  counts only when that branch equals the argument. Integration and staging markers count as
  before, and without the argument a topic marker never counts. `landing` calls it without one.
* `check` sets `topic` to the branch when `branch_kind` says topic, accepts `push:topic` beside
  `push:integration` and `push:staging`, and passes `topic` to `find_marker`.
* The report for a missing marker reads "no earlier push run passed the slow jobs for this tree".

The rows of `staged.test.sh` that changed or are new (60 rows in all):

| Row | skip | mark |
| --- | --- | --- |
| topic branch, marker from a staging branch (was "nothing is asked") | true | false |
| a branch that only starts like a staging branch, marker from itself | true | false |
| new names: topic branch, marker from a staging branch | true | false |
| a topic that starts like the integration branch, marker from itself | true | false |
| topic branch, no marker | false | true |
| topic branch, marker from the same topic branch | true | false |
| topic branch, marker from another topic branch | false | true |
| topic branch, marker from its own manual run | false | true |
| topic branch, marker from another workflow | false | true |
| topic branch, marker from a fork's branch of that name | false | true |
| topic branch, marker from the integration branch | true | false |
| topic branch, another topic's first, then its own | true | false |
| topic branch, the artifacts can't be listed | false | true |
| manual run on a topic branch | false | false |
| staging branch, marker from a topic branch | false | true |

In uPortal-start the `Choose the uPortal repository and ref` step of `Staging check` must also
run on a topic push, or the key leaves out the uPortal commit. Without that step the key is
empty and the jobs run. The port fails safe. Patch 0001 has both.
* uPortal-start has a copy of `staged.sh`. It needs the same change, with the uPortal commit in
  the key as today. This session can't push there.

### 2. `fail-fast: false`

The CI matrix used the default, so a failed cell cancelled the others. Today the Java 25 cell
failed on the time zone tests in runs 47525252420 and 47526753599, and the Java 21 cell was
cancelled both times. The DB integration matrices already had `fail-fast: false`.

### 3. Canaries on topic branches

`db-integration.yml` has a `canaries` input. A manual run on a topic branch runs the canaries only
when it is ticked. The schedule, and manual runs on the integration branch, a staging branch and
any other branch, run them as before. The canary job now needs `Staging check` for the branch
kind.

### Runs

Branch `ci/faster-builds`, on the integration tip `f3c9d7873`.

First push, the three CI commits (`9f99eebc5`):

| Run | Result | Runner seconds | Wall | What it shows |
| --- | --- | --- | --- | --- |
| CI 47533729097 | failed | 969 | 799 s | Java 25 failed at 15:03:35 on the time zone tests of `uPortal-events`. Java 21 went on to 15:14:15 and showed that it fails too, on the same tests and on `TermDateZoneTest` of `uPortal-io-types` (job 145716469310). Before this change that cell would have been cancelled. No marker, because the run failed |
| DB integration 47533729156 | passed | 1150 | 522 s | PostgreSQL 18, MariaDB 12.3 and SQL Server 2025. The marker job ran with `db-full` skipped, and uploaded the topic's marker |
| DB copy tool 47533729170 | passed | 322 | 344 s | Marker uploaded |
| Workflow lint 47533729118 | passed | | | `staged.test.sh`, 60 rows |

Second push, the note alone (`f5f6ac8e3`):

| Run | Result | Runner seconds | Wall | What it shows |
| --- | --- | --- | --- | --- |
| DB integration 47535059245 | passed | 7 | 151 s | Slow jobs skipped. Notice: "skipped: the slow jobs passed for this tree in run 47533729156 on ci/faster-builds" |
| DB copy tool 47535059347 | passed | 7 | 85 s | Slow jobs skipped, with run 47533729170 in the notice |
| CI 47535059349 | cancelled | | | The slow jobs ran. The first CI run had failed and so didn't leave a marker, as designed. I cancelled this run after Java 25 failed again, because it tested the same tree |

The wall times of the second push are the wait for a runner for `Staging check` (77 s and 143 s
at that hour). The skip of CI itself shows once the integration tip passes on Java 21 and 25.

A manual DB integration run on the topic branch without the `canaries` input (run 47536132604):
the canary job was skipped (job 145725669778), and the five `db` and `db-full` jobs were queued as
before. I cancelled the run while they waited for runners, since this topic doesn't change what
they test.

## Second round, asked by the coordinator

### 7. SpotBugs in a job of its own: tried and not kept

Commits `ci: run SpotBugs in a job of its own again` and `revert: run SpotBugs in the main CI cell
again`. The coordinator can drop both at the replay.

In the main cell, SpotBugs runs in the same Gradle call as the tests (MOD-I302, MOD-I346), and the
runner has 4 CPUs. In CI job 129951076952 the tests of `uPortal-webapp` took 5.6 minutes while
SpotBugs ran beside them, and 1.9 minutes in the Java 25 cell of the same run, which runs the Java
tests alone. The main cell's Gradle step took 858 s at the median and the Java 25 cell's 418 s.

A separate job `Static analysis (SpotBugs and FindSecBugs)`, beside the cells on every run that ran
them, gave this pair of topic push runs, both with the tip's failing time zone tests:

| Job | Before: run 47533729097 | After: run 47538517742 |
| --- | --- | --- |
| Main cell, Gradle step | 662 s (with SpotBugs) | 591 s |
| Main cell, `uPortal-webapp:test` | 5.6 min | 2.3 min |
| Main cell, compile from `uPortal-core` to `uPortal-webapp` | 3.3 min | 5.3 min |
| Main cell, whole job | 13.0 min | 11.2 min |
| Static analysis job | | 10.0 min |

The coordinator accepted the split only if the summed job minutes grew by no more than about 10
percent, since runner concurrency is the limit today (about 8 jobs at once with 80 runs waiting).
The numbers, with the medians of passing jobs from 2026-11-08 to 2026-12-05 for "before" and, for
"after", a main cell at about the Java 25 cell's time plus Chromium, the web component tests and
lint (about 10 minutes) and the static analysis job at the measured 10 minutes:

| Push | CI wall, before | CI wall, after | CI job minutes, before | CI job minutes, after |
| --- | --- | --- | --- | --- |
| Topic (Linux 21 and 25) | 16.5 | about 10 | 23.8 | about 27.3 (+15%) |
| Staging (plus Windows and macOS) | 16.5 | about 10 | 41.3 | about 44.8 (+8%) |

A topic push is the common case, and it grows by more than 10 percent. To stay within it, the main
cell would have to fall below about 9 minutes, and the Java 25 cell alone takes 7.3. On the
measured pair, the coordinator's sum from the Actions API went from about 16.3 to 24.2 runner
minutes (+48 percent) for 1.8 minutes of wall time, while jobs waited 31 to 36 minutes for a
runner. So the split was reverted.

Revisit it when the wait for a runner is short most of the day, since the split trades runner
minutes for wall time.

### 8. A read-only Gradle seed for new branches

Commits `ci: seed a new branch's Gradle cache from the integration branch`, `ci: take the Gradle
seed only from a passed integration run` and `ci: upload the Gradle seed from the main cell after
its tests pass`, after the reviews.

* **Producer.** The main Linux Temurin 21 cell of a push run on the integration branch or a
  staging branch packs `caches/modules-2` and `wrapper/dists` of the Gradle user home without
  lock files (`gradle-seed.sh pack`) and uploads them as the artifact `gradle-seed-Linux`,
  uncompressed, kept 14 days. These are its last steps, and they run only when the build, the
  tests, SpotBugs and the lint passed (MOD-I398). An integration push usually skips the cell,
  because a staging run passed its tree. Most seeds come from staging runs.
* **Consumers.** Every Linux Gradle job of CI, DB integration and the copy tool runs
  `gradle-seed.sh restore` after setup-gradle. When setup-gradle restored the branch's own entry
  (`caches/modules-2/files-2.1` exists), it does nothing. Otherwise it downloads the newest seed
  that counts with `gh run download` and unpacks it. Those jobs got `actions: read`.
* **What counts.** A seed counts when a push run of `CI.yml` in this repository uploaded it on the
  integration branch or a staging branch, that whole run ended with success, and the artifact
  hasn't expired. A seed from a topic branch, a manual run, a run that failed, was cancelled or
  hasn't ended, another workflow or a fork is never used. Only the coordinator pushes to those
  branches. The upload steps don't run on a topic push. A seed that a topic run uploaded would
  still be ignored. Both guards hold: the cell uploads only after its tests pass, and a new branch
  takes the seed only from a run that passed.
* **Failure.** When nothing counts, GitHub doesn't answer or the download fails, the step writes a
  notice and ends with success, and Gradle downloads as before. GitHub's listing leaves out an
  expired artifact (`select(.expired == false)`), so an expired seed is the same as none.
* **Saving.** A topic branch still saves its own entry from the main cell, now with the seed's
  files in it. That entry is visible to that branch alone.
* `gradle-seed.test.sh` has 24 rows. 21 rows cover which seed counts (a failed integration run
  and a failed staging run among them), a warm home and a failed download, and 3 rows pack and
  unpack. Workflow lint runs it. Seeded faults, each reverted after the test failed: a topic
  branch's seed counts (3 rows), a warm home downloads the seed too (1), any run's seed counts (2),
  pack takes the whole `caches` directory (1), the run's conclusion is ignored (5).

Proof: the topic push run of `20ce4aa3a` took the warm path. The copy tool job's notice was "not
needed: setup-gradle restored this branch's cache", and the step took under a second. The upload
and the restore of a seed are proven on the staging run of this topic: the coordinator checks that
the main cell uploaded `gradle-seed-Linux`, and the first runs of the next new topic branch for
"Gradle seed: restored the seed of run <id>". Before: 3 of 137 first-run jobs found an entry.

### Notes from the review

* Re-running the failed jobs of a topic run also re-runs `Record the pass for this tree`. If a
  flaky test passes on the re-run, the topic gets a marker for that tree, and a later push of the
  same tree skips the slow jobs. Guide section 10 allows a re-run only when a job stopped before
  its tests, and a staging run still runs everything.
* The DB canary job now needs `Staging check`, which gives it the branch kind. On the schedule
  and in manual runs a failed `Staging check` skips the canaries too.
* `staged.test.sh` has 4 more rows (64 in all) for `staged.sh landing`, which `land-push.sh` runs:
  it passes with markers from a staging branch or the integration branch, and fails with a
  topic's marker alone or none. A seeded fault that let a topic marker count without a topic
  branch failed 5 rows, the landing row among them.
* The comment in `build.gradle` now says that CI runs SpotBugs in the main cell in the same Gradle
  call as the build and the tests. The change moves the Gradle cache key of every job once, so the
  first run of each branch after it misses its own entry, and the seed covers that run.

### One compile per push for the three workflows (not done)

In DB integration job 145716451379 of run 47533729156 (PostgreSQL 18), Gradle started at 15:01:23,
compiled until 15:04:57 and tested until 15:07:26: about 3.5 of the 6 minutes are configuration
and compiling. A topic push compiles the same modules in six Linux jobs: the two CI cells, the
static analysis job, three DB integration jobs and the copy tool.

Sharing the compiled classes would need a job that compiles once and hands its outputs on through
an artifact of the Gradle build cache. The other jobs would then wait for it. Their wall time
stays about the same. The saving is runner time, about 2.5 minutes in each of the four DB and copy
tool jobs: about 10 runner minutes per topic push and 15 per staging run.

Against that:

* A job can only wait for a job of the same workflow. DB integration and the copy tool would
  have to move into `CI.yml`, with their markers, concurrency groups, manual inputs, schedules
  and check names. Or they would poll for an artifact of another run.
* The build cache keys hold the compiler arguments and the JDK. The DB jobs compile with
  `-PquietCompile` on Temurin 21, and the main cell without it, so only the static analysis job
  would match them.
* The build cache isn't on in this build (`org.gradle.caching` is unset), so turning it on needs
  its own check that every task caches correctly.

I propose not to do it now. The seed (item 8) and the topic markers (item 1) save more with less
coupling. If runner minutes become the limit again, the first step is a measured trial of the
Gradle build cache on one workflow.

## uPortal-start

This session can read uPortal-start with git only. The coordinator read its Actions data on
2026-12-05 and sent these numbers: 189 runs from 2026-11-09 to 2026-12-05, minutes from the start
of a run to its last update.

| Workflow | Passed runs | Median | 90th percentile | Cancelled runs |
| --- | --- | --- | --- | --- |
| CI | 28 | 9 | 20 | 5 |
| G-index | 27 | 46 | 68 | 6 |
| HTTP replay | 27 | 10 | 35 | 6 |
| Integration | 22 | 32 | 64 | 11 |
| Migration equivalence | 25 | 18 | 47 | 7 |
| Workflow lint | 12 | 1 | 6 | |

Jobs of an Integration topic push (run 47525258795, no wait for runners), in minutes: the uPortal
build 4.0, DB harness on PostgreSQL 18 3.9, G-migrate 9.8, Playwright on HSQLDB with CAS 6.0, Cluster
11.3, Query budgets 4.9, Playwright on PostgreSQL 18 16.8 and on HSQLDB 14.8. A G-index topic push
(run 47525258786) built uPortal in 2.9 minutes, then ran its one job for 40.4 minutes. That job is
the longest wait of a topic push that changes persistence.

Failures outside the change: the browser install hung to the job's time limit in three
Integration jobs on 2026-11-10 (MOD-I444). A MySQL harness of a manual run (47528971025) failed
on a Maven Central 429 before any test, and a macOS runner was cancelled before its first step. The
nightly Integration set of 2026-11-10 started its 36 G-migrate pairs at once and held staging runs
back for over an hour.

### 4. Topic markers in uPortal-start

Patch 0001. `staged.sh` and `staged.test.sh` are the same as in uPortal, apart from the list of
workflows. The `Staging check` job of the four workflows that build uPortal now also chooses the
uPortal commit on a topic push. The key covers it, as on a staging branch. A topic push of
uPortal-start finds a marker when neither tree changed outside the notes.

On a topic push some needed jobs are skipped by design: the G-index and replay jobs when their paths
didn't change, and the harnesses, G-migrate pairs and Playwright databases that only staging runs.
The marker job used to need every job to pass. It now runs when no needed job failed or was
cancelled, and on a staging branch or the integration branch also when none was skipped, as
before.

### 5. Browser install with a time limit

Patch 0002. The eight `npx playwright install --with-deps` steps call `install-browsers.sh`. Each
try has 300 s. When a try runs over, `timeout` stops its whole process group, the script writes a
warning, and the next of at most three tries starts. The
install takes 10 to 30 s with the browser cache (`ci-speed.md`). A hang now costs at most 15
minutes instead of the job's time limit. Tests are not retried.

`install-browsers.test.sh` (8 rows) runs the script with a fake `npx` that hangs, fails or passes.
Workflow lint runs it. Seeded faults, each reverted after the test failed: `timeout --foreground`,
which leaves the hanging child running (3 rows failed), one try only (4 rows), and a hang reported
as an exit status (1 row). The first version of the test counted a stopped child that no parent
had reaped yet as running. It now reads the process state.

### 6. Six G-migrate pairs at a time

Patch 0003. `max-parallel: 6` on the G-migrate matrix. A push or staging run has six pairs and a
topic push one, so only the nightly set changes: it runs all 36 pairs, six at a time. At 7 to 20
minutes a pair that takes about 90 minutes instead of about 25, and the other 14 runners stay
free for staging and topic runs.

### G-index on topic pushes

The coordinator asked whether G-index must run on every topic push that changes persistence. It
already runs only then (MOD-I306), and staging runs always include it. A topic push caught a
fault there that every branch built on Hibernate 5.2 shared. G-index keyed its findings by the
statement text, and Hibernate renumbered its column aliases (MOD-I240, run 38130071085). The
findings MOD-I184 to MOD-I189 came from its workload at large-campus scale. I propose no change.
Most of the 40 minutes is the Playwright workload that drives the audit (1025 s in job
114547143098, `ci-speed.md`), and a smaller workload would audit fewer statements.

### Not measured

The npm and Gradle downloads of each uPortal-start job, and the time each workflow spends building
uPortal again, need job logs. Ask the coordinator for the logs of one Integration run to measure
them.

## Before you push: local runs

Each push of a topic branch costs about 50 runner minutes in uPortal and more in uPortal-start, and
a new push cancels the runs of the one before. In the period above, 19 pushes failed on commit
message or prose checks that take seconds locally, and 3 failed on Java 25 alone.

1. Run the four checks of guide section 7 on your range before each push. They take under a
   minute.
2. Test the modules you changed on Java 21 and on Java 25:
   `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 ./gradlew --no-daemon :<module>:test`. Several
   failures reached CI only on Java 25 (MOD-I429, the `uPortal-events` time zone tests).
3. For a Java change, also run `./gradlew --no-daemon :<module>:spotbugsMain`. Only CI runs it on
   `build`.
4. Use the Google mirror init script of guide section 8 and a Maven repository of your own, so the
   first build doesn't wait on Maven Central's 429s. After the first build, `--offline` skips the
   lookups.
5. Let a run finish before you push again. A cancelled run doesn't leave a marker. The next push
   then runs every slow job, even if it changes only notes.
6. Push a note update on its own when the code before it has passed. The slow jobs then skip.
   If the code hasn't passed yet, wait, or put the note in the next code push.
7. A manual DB integration run on a topic branch no longer runs the canaries. Tick `canaries` only
   when the change concerns the next server releases.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I486 | CI | A topic push that changed only the modernization notes ran every slow job again, about 50 runner minutes. 8 of 44 later pushes from 2026-11-08 to 2026-12-05 did. | A topic push looks up the markers of `staged.sh` and accepts one from an earlier push of the same branch, the integration branch or a staging branch. uPortal-start needs the same change |
| MOD-I487 | CI | The CI matrix cancelled every cell when one failed: 20 cells in 8 runs, so a Java 25 failure hid the Java 21 result. | `fail-fast: false` |
| MOD-I488 | CI | A manual DB integration run on a topic branch also ran the three canaries, 309 runner minutes in three days. | They run there only with the `canaries` input |
| MOD-I489 | CI | 65% of the Gradle jobs didn't find a cache entry. Every new branch starts cold, and the 16-minute main cell is the one job that saves. About 50 s a job. | A read-only seed from the last passed push run of the integration branch or a staging branch, uploaded by the main cell after its tests (`gradle-seed.sh`). A seed from any other branch or run is never used |
| MOD-I490 | CI | SpotBugs in the main cell slows the tests of `uPortal-webapp` from 1.9 to 5.6 minutes and the cell to about 16 minutes. | Won't fix for now: a job of its own would add about 15 percent to a topic push's CI job minutes while runner concurrency is the limit. Tried and reverted on `ci/faster-builds` |
| MOD-I491 | CI | A topic push of uPortal-start that changed only notes, in either repository, ran Integration, G-index, Migration equivalence and the replay again. | uPortal-start patch 0001: the topic markers of uPortal, with the uPortal commit in the key |
| MOD-I492 | CI | MOD-I444: a hanging `npx playwright install --with-deps` held a runner until the job's time limit. | uPortal-start patch 0002: `install-browsers.sh`, 300 s a try, three tries |
| MOD-I493 | CI | The nightly Integration set started 36 G-migrate pairs at once against a limit of 20 jobs for the account, and staging runs waited over an hour. | uPortal-start patch 0003: at most six pairs at a time |
