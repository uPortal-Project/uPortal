# Maven Central through Google's mirror in CI (`ci/central-mirror`)

## Report

Status: ready for review. Branch `ci/central-mirror` in uPortal, from `staging/landing-17`
(`05572f310`, which holds landing 14). The uPortal-start session reuses
`.github/gradle/central-mirror.init.gradle` byte for byte. Revised after the review of
`9f23bae17`: mirror only, and plugin markers from the portal.

## Why

Maven Central answers 429 to the CI runners, and jobs failed before any test ran, such as the
MySQL harness of uPortal-start's manual Integration run 47528971025 on
`mysql-connector-j-8.4.0.pom`. The owner's answer on the board (`ci-central-mirror`, 2026-12-05
18:25 UTC) allows Google's mirror in CI, prototype only.

## What changed

* `.github/gradle/central-mirror.init.gradle`, an init script marked "Prototype only". For every
  Maven repository whose URL is Maven Central's, in settings `pluginManagement`,
  `dependencyResolutionManagement`, `buildscript` and project repositories, in buildSrc and in
  included builds, it puts the mirror in that repository's place. It also puts the mirror right
  before the Gradle Plugin Portal, declared or not, because the portal answers many requests with
  a redirect to Maven Central. Plugin markers (`<id>.gradle.plugin`) are excluded from that
  mirror, so they always come from the portal.
* There is no fallback to Maven Central (coordinator, after the review of `9f23bae17`). Gradle
  asks the last repository for every version list and every module that no earlier repository
  has, and the first version's fallback was asked for `junit:junit-dep`, `org.hibernate:hibernate`
  and the node plugin's probe for `org.nodejs:node`. A 429 there failed the build. A file the
  mirror lacks now fails the resolution, and `CENTRAL_MIRROR=off` covers a mirror outage.
* `.github/scripts/central-mirror.sh` copies the file into `init.d` of the Gradle user home
  (`GRADLE_USER_HOME`, else `~/.gradle`, through `cygpath` on Windows). Every Gradle job of
  `CI.yml`, `db-integration.yml` and `db-migrate.yml` runs it right after setup-gradle, so that
  setup-gradle's own init scripts and cache restore come first, with `shell: bash` for the
  Windows and macOS cells, in 7 jobs. The `dependency-submission` job runs only on a push to
  `master` and isn't changed.
* The repository variable `CENTRAL_MIRROR=off` turns it off without a commit: the step then
  writes a notice and doesn't install the file.
* `central-mirror.test.sh` (9 rows, in Workflow lint): the default home, a set
  `GRADLE_USER_HOME`, a home that doesn't exist yet, setup-gradle's init scripts and the cache
  untouched, an earlier copy replaced, the file copied byte for byte, and `off`.
* The build files don't change. Sites, upstream and local builds without the script resolve from
  Maven Central as before.

## Evidence

Offline, with file repositories in place of Maven Central, the mirror, the portal and another
repository, through the test properties of the script. The same result on Gradle 9.8.1 (JDK 21)
and Gradle 6.9.4 (JDK 11, the distribution downloaded from services.gradle.org, checksum
checked):

| Repositories | After the script |
| --- | --- |
| settings `pluginManagement` with Maven Central | mirror |
| `buildscript`, buildSrc, an included build, each with Maven Central | mirror |
| project: `mavenLocal`, Maven Central, another repository, Maven Central with a slash | `mavenLocal`, mirror, the other, mirror |
| `buildscript` and project with the portal | mirror without markers, portal |
| no `pluginManagement` repositories | the portal, declared |
| resolution | `a` from the mirror, `c` from the other repository, a marker that is in both from the portal |

Real network, `--refresh-dependencies --info`, fresh Gradle and Maven homes:

| Build | Mirror | Portal | Maven Central | Result |
| --- | --- | --- | --- | --- |
| uPortal (Gradle 9.8.1), `:uPortal-concurrency:dependencies`, without the portal rule | 0 | 100 | 11, 429 | failed: plugin artifacts that the portal redirects to Maven Central |
| uPortal, the same with the portal rule and the fallback | 356 | 27 | 0 | passed in 35 s |
| uPortal, mirror only (`887d41d42`): every resolvable configuration of every project (913, with a local `-I` helper that isn't committed) and `:uPortal-webcomponents:nodeSetup` | 1551 | 31 | 0 | passed in 1 min, 0 unresolved |
| uPortal-start `master` (5.17, Gradle 6.9.4), `:overlays:uPortal:dependencies`, first version | 861 | 9 | 7, 429 | failed, see below |

In the mirror-only run the mirror answered 404 for six files: the POMs of five plugins that are
published to the portal only (node 7.1.0, SpotBugs 6.5.12, PIT 1.19.0, Error Prone 5.1.1,
release 3.2.0), which the portal then served, and the node plugin's probe for
`org/nodejs/node/24.11.1/node-24.11.1.pom`, after which Node came from nodejs.org as before.
Nothing that uPortal needs is missing from the mirror.

**Limit.** A script plugin applied with `apply from:` that has its own `buildscript` block isn't
reached, because Gradle has no public hook for those repositories. uPortal has none. uPortal-start has two,
`gradle/tasks/docker.gradle` and `gradle/tasks/perf.gradle`, and the 7 requests above came from
them (`gradle-docker-plugin`, `jasypt`). The uPortal-start session has the options: declare those
plugins in the root `buildscript` or in `pluginManagement`, or accept that they resolve from
Maven Central.

The dependency seed (`gradle-seed.sh`) still packs and unpacks a Gradle home with the script in
`init.d`: 250 MB from the uPortal run above, `caches/modules-2` and `wrapper/dists` only. The init
script isn't part of the seed.

Checks: actionlint 1.7.12, zizmor `--offline`, shellcheck, every `*.test.sh` of
`.github/scripts`, `check-commit-messages.sh`, `vale.sh commits` and `vale.sh docs`.

## Script plugins on Gradle 9 (`ci/central-mirror-script-plugins`)

The uPortal-start session wrote this change, and this branch has the file byte for byte (uPortal-start
commit `4b5fdb54a4`, sha256 `85aa121b16fad24eba2f6b4e8e88479997bcea7610eede2ef9a819c2c07a9bc5`,
after the review of the first version `8466b9fef4`). A
replay run of uPortal-start (47565494507) failed on a 429 for `jasypt` from `perf.gradle`.

* On Gradle 9 the init script replaces `mavenCentral()` and `gradlePluginPortal()` on the class of
  Gradle's repository handlers through the Groovy metaClass. The replacement calls the original
  method and then gives that handler the mirror, so a script plugin's own `buildscript` block is
  covered too. Below Gradle 9 it logs a one-line warning and leaves the handlers as they are. If the change fails,
  it logs a warning and the build goes on as before.
* Each handler gets the mirror once (`useMirrorOnce`, an identity set), however many paths reach
  it.
* Only the Groovy calls without arguments are covered. `mavenCentral { ... }`, `maven { url ... }`
  with Central's URL and Kotlin script plugins aren't, and the file's header says so.
* The metaClass change lasts as long as the Gradle JVM. CI and agents run with `--no-daemon`. In
  a daemon that is reused, a later build without this file still sends those two calls through the
  mirror, and the header says so too. The hook is made again before the settings of each build
  that has the file, and a handler that already has the mirror in front of the portal doesn't get
  a second one.
* uPortal has no script plugin with its own `buildscript` block, so only `useMirrorOnce` matters
  here. Checks on uPortal: the 9-row install test, the offline tests on Gradle 9.8.1 and 6.9.4
  (the same results as above), and a fresh-home run of every resolvable configuration (913) and
  `nodeSetup` with `--refresh-dependencies`: 1551 requests to the mirror, 31 to the portal, 0 to
  Maven Central and 0 unresolved, and the log has no warning from the script.

## Guide

Section 8 of `agent-guide.md` said the init script is never committed. It now says not to commit
a script of your own, and describes the CI script and the variable. Locally an agent may pass the
committed file with `-I`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-D61 | CI | Owner decision, 2026-12-05 (board answer `ci-central-mirror`): CI may resolve Maven Central through Google's mirror, prototype only. | Decided. Dropped before upstreaming, with `.github/gradle/central-mirror.init.gradle` and its step |
| MOD-I485 | CI | Maven Central answered 429 to the CI runners, and jobs failed before any test ran (uPortal-start run 47528971025). The Gradle Plugin Portal redirects many requests to Maven Central too. | Every Gradle job installs an init script that puts the mirror in place of Maven Central, and in front of the portal for everything but plugin markers. No fallback to Maven Central. `CENTRAL_MIRROR=off` turns it off. A script plugin's own `buildscript` block isn't covered (uPortal-start's docker and perf tasks) |
