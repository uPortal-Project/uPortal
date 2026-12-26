# First setup and cold start

Branch `perf/first-setup` in uPortal (this note) and uPortal-start (the changes), from uPortal
`25698757` and uPortal-start `7929272`. The owner asked why the schema takes about 100 s and the
portal's first start about 45 s, and whether that can be shorter.

## Result

| On 4 processors, PostgreSQL 18, all webapps | Before | After |
| --- | --- | --- |
| `dataInit` on a deployed checkout | 73.6 s | 42.1 s and 40.5 s |
| `portalInit`, all built again, on HSQLDB | 174.7 s and 174.4 s | 171.3 s and 167.3 s |
| Tomcat's start to the first guest page | 34.7 s and 34.2 s | 29.0 s and 29.7 s |
| CPU time of that start with the first sign-ins | 128 s and 125 s | 106 s and 110 s |
| The same start in a container with 4 processors | 33.2 s | 28.9 s |
| The same start in a container with 2 processors | 56.7 s | 48.4 s |

The machine got slower during the day: the same start took 31.0 s and 30.6 s at first. So the starts before and after ran in turns.
The container is the pinned JDK image of `docker/Dockerfile` with the deployed Tomcat mounted, one
run for each number. MariaDB 12.3 before the changes: `dataInit` 80.4 s, first guest page 35.7 s.

## The parts, before

`dataInit`, 73.6 s. The parts overlap, because Gradle runs tasks in parallel.

| Part | Time |
| --- | --- |
| Gradle's start and configuration | 1.7 s |
| WARs built and deployed again without a change | about 32 s |
| uPortal's import tool: the JVM | 1.3 s |
| Its Spring context | 11.2 s, 9.4 s when nothing else runs |
| Schema: drop and create of three persistence units | 1.0 s |
| `data/base`, 129 files | 4.4 s |
| `data/quickstart`, 150 files | 3.1 s |
| `dataInit` of the portlets, seven JVMs in a row | 18.5 s |

| Entity type | Files | Time |
| --- | --- | --- |
| Portlet definitions | 93 | 3.1 s |
| Groups, in two passes | 44 | 1.3 s |
| Layouts | 14 | 0.8 s |
| PAGS groups, in two passes | 5 | 0.7 s |
| Each other type | 1 to 21 | 0.3 s or less |

The database isn't the cause. All of `dataInit` ran 7,827 statements with 1,733 commits in 52
sessions, and the server spent 0.7 s on the statements. uPortal's part had 7,279 statements, 1,289
commits and 14 sessions.

The first start, 31 s:

| Part | Time |
| --- | --- |
| Tomcat itself | 0.4 s |
| uPortal waits until one of Tomcat's 4 deploy threads is free | 5.8 s |
| Tomcat reads each class in uPortal's 244 jars for servlet annotations | about 6 s |
| uPortal's Spring context | 16 s |
| XML files in it | 1.4 s |
| Hibernate in it, for PortalDb and for the two event databases | 4.3 s, 0.5 s |
| Caches in it, with the JGroups channel | 1.9 s |
| Search index of the portlets in it | 0.8 s |
| First guest page after "Server startup" | 3 s |
| First sign-in, the next one | 1.9 s, 0.5 s |

The processors are the limit: 118 s of CPU time in 31 s, about half of it in the JIT compiler. So a
start gets shorter only by doing less.

## What changed

All in uPortal-start:

* `plutoAssemble` has inputs and outputs. It wrote each WAR again on every run, and the Jakarta
  transform of four portlets, one at a time, followed. `PlutoAssembleTest` runs small builds: the
  task runs again only when the WAR changed or its output is gone.
* Tomcat's skip list names 82 patterns of large libraries. Over all webapps, Tomcat read about
  390,000 classes, and none has an annotation. `jarScanCheck`, part of `tomcatDeploy`, fails when a
  jar on the list has something that Tomcat looks for. It found one in released 5.17.9, the tag
  library of `joda-time-jsptags`, which is scanned now. The check takes about 3 s for uPortal's WAR
  and runs only when a WAR or the list changed. It reads the list of the installed Tomcat too, and
  `deployPortletApp` runs it. It doesn't know the classes that an initializer other than Spring's
  asks for with `@HandlesTypes`.
* `dataInit` runs its JVMs with the first of the two JIT compilers only. uPortal's part uses 18 s of
  CPU time in place of 42 s. On 2 processors it takes 16 s in place of 20 s.
* `dataInit` doesn't join the cluster. That is 1 s, and the stack trace about the missing table
  `JGROUPSPING` on an empty database is gone.
* The skin sources are unpacked without the jars, 1 s for each deploy.

A dump of uPortal's 43 tables after the import is the same before and after, apart from times of
day.

The full Playwright suite on PostgreSQL 18 had 740 tests passed, 68 skipped and none failed.

### Settings that a site can use today

`docs/faster-setup.md` in uPortal-start lists them. Each time is one run after the changes above.

| Setting | First guest page without it | With it |
| --- | --- | --- |
| Only uPortal, ROOT and resource-server deployed | 29.0 s and 29.7 s | 19.0 s |
| `-XX:TieredStopAtLevel=1`, container with 2 processors | 48.4 s | 36.1 s |
| `-XX:TieredStopAtLevel=1`, container with 4 processors | 28.9 s | 25.1 s |

With `-XX:TieredStopAtLevel=1` the first sign-in took 5.0 s in place of 3.2 s on 2 processors, and
4.5 s in place of 2.2 s on 4. `pg_restore` of a dump of uPortal's own tables after its import and a few
sign-ins took 0.8 s, also one run.

## Tried or considered, and left out

| Idea | Finding |
| --- | --- |
| Batches and fewer commits in the import | All statements together take 0.7 s. |
| Import of one type in parallel | The import takes 7 s of 74 s. The order gives the same data the same ids on every server, and that would go. |
| More deploy threads in Tomcat | The start takes as long, because the processors are the limit. |
| `archiveIndexStrategy` of Tomcat's resources (`bloom`, `purged`) | Within the noise of 1 s. |
| `-Xms512m`, `-XX:MetaspaceSize=300m` | Within the noise. |
| The tool's class path without its doubled jars | The import takes as long. |
| Hibernate or the other beans in the background | The processors are busy already on 4 cores, and the profile of Hibernate's start is flat. |
| A class-data archive for the import tool | The JVM refuses one while the class path has a directory. It would be made again after each deploy. I didn't measure one. |
| The portlets' `dataInit` in parallel | They deadlock on SQL Server (MOD-I107). |

## New instances in a cluster

The owner also asked about scaling out on Fargate and Kubernetes. These are measurements after the
changes above, and nothing of them is built.

### Processors, and the first requests

The JDK image of `docker/Dockerfile` with the deployed Tomcat mounted, one run for each row. The
requests came one after the other, right after the first answer.

| Processors | First guest page after | Guest pages 1 to 10, then 41 to 50, then the last 10 | First sign-in | Sign-ins 2 to 10 | Sign-ins 11 to 20 |
| --- | --- | --- | --- | --- | --- |
| 1 | 105 s | 552 ms, 292 ms, 252 ms | 7.0 s | 1.1 s | 0.8 s |
| 2 | 53 s | 300 ms, 117 ms, 100 ms | 4.0 s | 0.5 s | 0.5 s |
| 4 | 34 s | 237 ms, 108 ms, 86 ms | 2.5 s | 0.5 s | 0.5 s |

The numbers for more than one request are medians. A guest page gets steady after about 50 pages,
and a sign-in after the first one. One sign-in before the instance takes traffic would hide the
slowest answer.

### Class archives

| JVM | First guest page | With an archive | Size of the archive |
| --- | --- | --- | --- |
| Java 21, CDS (`-XX:ArchiveClassesAtExit`) | 32.1 s, 29.7 s | 28.1 s once, and 4 of 5 starts crashed | 160 MB |
| Java 25, AOT cache (`-XX:AOTCacheOutput`) | 29.8 s, 31.8 s | 26.9 s, 28.4 s | 192 MB |

* **Java 21:** the JVM ended with a segmentation fault in the first 10 s of 4 of the 5 starts. No
  start without the archive crashed. This is Ubuntu's build 21.0.13.1. I didn't try another one. It
  can't be used.
* **Java 25:** about 3 s shorter, and three of three starts worked. The cache holds classes of the
  webapps too: 1,636 of the 2,236 classes in `org.apereo.portal` came from it.
* **The image build** has to run the portal once with a database and a sign-in. Writing the cache made
  the stop after it take 28 s. The image must then run the same JVM with the same class path.
* I didn't use Spring's `spring.context.exit=onRefresh`. It ends the JVM at the first context, and
  Tomcat starts many.

### Stopping

On SIGTERM the portal stops answering new connections. Running requests get about 2 s, and then the
connection closes without an answer. Four sign-ins and a request of 1 s were cut that way. The JVM
ended after 4 s.

With `gracefulStopAwaitMillis="20000"` on the `Service` element of `server.xml`, the same sign-ins, the
request of 1 s and one of 8 s all got their answers, and the JVM ended after 13 s. A new
request 0.3 s after the signal was still answered. It is a changed
default, so it needs the owner's yes. The orchestrator has to allow more time than that value before
it kills the container.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| (new) | Build | `dataInit` on a deployed checkout assembled, transformed and deployed WARs that hadn't changed. | **Fixed**: 74 s before, 41 s with the next two rows. |
| (new) | Build | Each of the up to 8 JVMs of `dataInit` spent more than half of its CPU time on the second JIT compiler and ended before it paid. uPortal's also joined the cluster whose table it drops. | **Fixed**. `dataImport` and `dataExport` are as before. |
| (new) | Start | Tomcat read about 390,000 classes at each start to look for servlet annotations and found none. | **Fixed** in uPortal-start: 34.5 s to the first page before, 29.3 s after. `jarScanCheck` keeps the list right. A site that has its own `catalina.properties` keeps the slower start until it takes the list. |
