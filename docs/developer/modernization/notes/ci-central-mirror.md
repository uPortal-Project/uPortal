# Maven Central through Google's mirror in CI (`ci/central-mirror`)

## Report

Status: ready for review. Branch `ci/central-mirror` in uPortal, from `staging/landing-17`
(`05572f310`). The uPortal-start session reuses `.github/gradle/central-mirror.init.gradle`
byte for byte. No CI run yet: the head commit runs the push set.

## Why

Maven Central answers 429 to the CI runners, and jobs failed before any test ran, such as the
MySQL harness of uPortal-start's manual Integration run 47528971025 on
`mysql-connector-j-8.4.0.pom`. The owner's answer on the board (`ci-central-mirror`, 2026-12-05
18:25 UTC) allows Google's mirror in CI, prototype only.

## What changed

* `.github/gradle/central-mirror.init.gradle`, an init script marked "Prototype only". For every
  Maven repository whose URL is Maven Central's, in settings `pluginManagement`,
  `dependencyResolutionManagement`, `buildscript` and project repositories, in buildSrc and in
  included builds, it puts the mirror in that repository's place and adds Maven Central once at
  the end of the same list as the fallback. The fallback moves to the end when more repositories
  are added later, so that an artifact of another repository doesn't cause a request to Maven Central
  first. It also puts the mirror right before the Gradle Plugin Portal, declared or not, because
  the portal answers many requests with a redirect to Maven Central.
* Gradle tries the next repository after a 404 only. A 429, a 5xx or a timeout from the mirror
  fails the resolution, as one from Maven Central did before. The comment in the file says so.
* `.github/scripts/central-mirror.sh` copies the file into `init.d` of the Gradle user home
  (`GRADLE_USER_HOME`, else `~/.gradle`, through `cygpath` on Windows). Every Gradle job of
  `CI.yml`, `db-integration.yml` and `db-migrate.yml` runs it right after setup-gradle, so that
  setup-gradle's own init scripts and cache restore come first, with `shell: bash` for the
  Windows and macOS cells, in 7 jobs. The `dependency-submission` job runs only on a push
  to `master` and isn't changed.
* The repository variable `CENTRAL_MIRROR=off` turns it off without a commit: the step then
  writes a notice and doesn't install the file.
* `central-mirror.test.sh` (9 rows, in Workflow lint): the default home, a set
  `GRADLE_USER_HOME`, a home that doesn't exist yet, setup-gradle's init scripts and the cache
  untouched, an earlier copy replaced, the file copied byte for byte, and `off`.
* The build files don't change. Sites, upstream and local builds without the script resolve from
  Maven Central as before.

## Evidence

Offline, with three file repositories in place of Maven Central (artifacts `a` and `b`), the
mirror (`a` only, with other contents) and the portal, through the test properties of the script.
The same result on Gradle 9.8.1 (JDK 21) and Gradle 6.9.4 (JDK 11, the distribution downloaded
from services.gradle.org, checksum checked):

| Repositories | After the script |
| --- | --- |
| settings `pluginManagement` with Maven Central | mirror, fallback |
| `buildscript`, buildSrc, an included build, each with Maven Central | mirror, fallback |
| project: `mavenLocal`, Maven Central, another repository, Maven Central with a slash | `mavenLocal`, mirror, the other, mirror, fallback (one fallback, last) |
| `buildscript` and project with the portal | mirror, portal |
| no `pluginManagement` repositories | the portal, declared |
| resolution | `a` from the mirror, `b` (not on the mirror) from Maven Central, `c` from the other repository |

Real network, `--refresh-dependencies --info`, fresh Gradle and Maven homes:

| Build | Requests to the mirror | To the portal | To Maven Central | Result |
| --- | --- | --- | --- | --- |
| uPortal (Gradle 9.8.1), `:uPortal-concurrency:dependencies`, without the portal rule | 0 | 100 | 11, 429 | failed: plugin artifacts that the portal redirects to Maven Central |
| the same with the script as committed | 356 | 27 | 0 | passed in 35 s |
| uPortal-start `master` (5.17, Gradle 6.9.4), `:overlays:uPortal:dependencies` | 861 | 9 | 7, 429 | failed, see below |

What the mirror lacked in the uPortal run, all taken from the portal: the plugin markers and
plugins that are published to the portal only (node 7.1.0, SpotBugs 6.5.12, PIT 1.19.0, nebula
lint 21.3.0, Error Prone 5.1.1, release 3.2.0, the Spotless and Spring Boot markers). In the
uPortal-start 5.17 run: the node 7.0.2 and jmeter 1.1.0-4.0 plugins and `kg.apc:jmeter-plugins`.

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

## Guide

Section 8 of `agent-guide.md` said the init script is never committed. It now says not to commit
a script of your own, and describes the CI script and the variable. Locally an agent may pass the
committed file with `-I`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-D? | CI | Owner decision, 2026-12-05 (board answer `ci-central-mirror`): CI may resolve Maven Central through Google's mirror, prototype only. | Decided. Dropped before upstreaming, with `.github/gradle/central-mirror.init.gradle` and its step |
| MOD-I? | CI | Maven Central answered 429 to the CI runners, and jobs failed before any test ran (uPortal-start run 47528971025). The Gradle Plugin Portal redirects many requests to Maven Central too. | Every Gradle job installs an init script that puts the mirror in place of Maven Central and in front of the portal, with Maven Central last as the fallback. `CENTRAL_MIRROR=off` turns it off. A script plugin's own `buildscript` block isn't covered (uPortal-start's docker and perf tasks) |
