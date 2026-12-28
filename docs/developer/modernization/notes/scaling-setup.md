# Scaling setup

Branch `perf/scaling-setup-3` in uPortal and uPortal-start, from `staging/landing-51`. The commits were
made on `perf/scaling-setup` and replayed. The owner asked for smooth autoscaling on Kubernetes, ECS and Fargate, without a cost for
a portal on one server. `docs/several-instances.md` in uPortal-start is the page for sites.

## Result

| Piece | State |
| --- | --- |
| 1. Cluster without multicast | Done. The ports are fixed, the address can be chosen, and servers that start together form one cluster |
| 2. Checks for load balancers | Done. `/health-check/ready` and `/health-check/live` |
| 3. Warm-up | Done, part of `ready`. First sign-in under load 0.8 s in place of 8 s |
| 4. AOT cache of Java 25 | Measured and left out |
| 5. Dump in place of `dataInit` | Done for six databases |
| 6. Connections and sessions | In the docs page |
| 7. Test under load | Done, on k3s. No request failed |
| 8. Docs page | Done. The ECS part was not run |

## Choices and their reasons

* **JGroups stays at 3.6.20, with `JDBC_PING`.** It works without DNS and without rights in Kubernetes. The current
  JGroups settings for discovery and ports are in `jgroups.xml` and `portal.properties`.
* **`AnnouncingJdbcPing`.** `JDBC_PING` reads the table before it writes its own row, and replaces a
  row in two commits. Time until five servers in one JVM had one view, on PostgreSQL 18:

| Starts | Before, median and longest | After |
| --- | --- | --- |
| All at once | 97 s, 103 s (5 rounds) | 1.2 s, 1.6 s (8 rounds) |
| Within 1.2 s | 53 s, 101 s (10 rounds) | 7 s, 9 s (19 rounds) |
| Within 3 s | 53 s, 104 s (10 rounds) | 8 s, 11 s (15 rounds) |

* **`ready` keeps the last answer of the database for 5 s**, and a full pool doesn't count as a failure.
  Otherwise a busy server would leave, and the others would get its load.
* **The first question for `ready` starts the warm-up.** Its request shows the port. A portal that nobody
  asks does nothing new.
* **The stop file.** Traefik keeps a sticky user on a pod that shuts down until the pod isn't ready. With
  a `preStop` that only slept, 24 requests failed. An HTTP address for it would let anyone take a server
  out.
* **`HEALTHCHECK` of `docker/Dockerfile` stays at `/health-check`,** because an image with a released
  5.17 has no `ready`.
* **The dumps are named by a checksum** of what goes into `dataInit`, with what `build.properties` names. A dump of other
  data doesn't fit. Settings outside the checkout aren't seen.
* **New tools**, for the test and the examples only: k3s has the Apache 2 licence, and Traefik has MIT.
  Valkey, which other tests used before, has BSD. HAProxy was not used because of its licence (GPL).

## Java 25 AOT cache

Port open and ready with the warm-up, one run each, or two on 4 and 2 processors:

| Processors | Java 25 | With the cache |
| --- | --- | --- |
| 4 | 24.6 s and 24.4 s, ready 31.8 s and 31.5 s | 21.9 s and 22.2 s, ready 28.2 s and 29.4 s |
| 2 | 42.2 s and 40.6 s, ready 52.5 s and 50.8 s | 39.0 s and 37.7 s, ready 49.2 s and 46.9 s |
| 1 | 80.6 s, ready 100.2 s | 72.5 s, ready 92.1 s |

About 8 %, for 204 MB on disk (58 MB compressed), a database in the image build and a second kind of image.

## Evidence

* `tests/cluster/cluster.sh`, whole run with pieces 1 and 2: 12 of 12 checks passed.
* `JGroupsStackTest`: 3 of its 5 tests fail with the old `jgroups.xml`.
* `tests/scaling/scale.sh`: 5,792 requests, 0 failed. With `--fault no-pre-stop` 42 of 3,616 failed. With
  `--fault no-warm-up` 0 of 4,976 failed, and the first sign-ins took 8.2 s and 8.7 s.
* `etc/db/dump.sh`: same tables, rows and generators as `dataInit` on PostgreSQL 18, MariaDB 12.3,
  MySQL 9.7, Oracle 23 and HSQLDB, and in CI also on SQL Server 2025.
* uPortal-start `Docker images` run 51926994147 on `ed877073`: the images, the dumps of all six databases
  and the scaling test passed (6,572 requests, 0 failed). uPortal `CI` run 51926983530 on `968fd102`
  passed. After the replay, `Docker images` run 51933800696 on `dc0f1338` (6,018 requests, 0 failed) and
  the `CI` runs 51933794590 (uPortal) and 51933796984 (uPortal-start) passed.
* Docker Compose, by hand with the same users: 3,668 requests, 0 failed, on `docs/scaling/compose.yaml`
  before its image became a required setting.
* Going from 1 instance to 3 took 88 to 111 s here and 103 and 188 s on CI runners. Both new instances
  start at once, on the processors that also serve the users.
* The demo image was ready after 33 s with a dump, and after 211 s without one.
* `docker run --user 1000 --read-only`: the portal starts and a user signs in once `temp`, `work`, `logs`
  and `webapps/uPortal/WEB-INF/index` can be written.

## Open

* ECS and Fargate, and the autoscaler's rules under real load.
* "In the cluster" means that the server has joined one. `ready` can't tell that a second one exists.
* `esbuild-java-bundle-original`, a jar of 28 MB, is in seven webapps, about 200 MB of the image. A new
  node pulls it before its first instance starts.
* After a restart of the database, a server was ready again after about 16 s, because the pool
  checks an idle connection only every so often. Users get errors in that time, too.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I214 | Caching | (update) The port settings of the cluster had no effect. | **Fixed**: 7800 and 7900 by default, and `bind_addr` is new. |
| MOD-I908 | Caching | Servers that started together each formed a cluster of their own, for 53 s in the median and up to 104 s. | **Fixed** with `AnnouncingJdbcPing`: 7 to 8 s. |
| MOD-I909 | Operations | `/health-check` answered 200 without a database, so users were sent to servers that don't work. | **Fixed**: `/health-check/ready` and `/health-check/live`. |
| MOD-I910 | Performance | The first users of a new server waited 8 s for the sign-in under load. | **Fixed**: a warm-up before `ready`. |
| MOD-I911 | Operations | A load balancer with sticky sessions sent users to a server that was shutting down (24 requests with 502). | **Fixed**: a stop file, and a hook in the examples. |
| MOD-I912 | Performance | An AOT cache of Java 25 makes a start 8 % shorter. | **Won't do** now. Numbers in the note. |
| MOD-I913 | Build | Demo and test databases ran `dataInit` each time (44 to 61 s). | **Fixed**: `etc/db/dump.sh` loads a dump in 1 to 20 s, if it fits the data. |
| MOD-I914 | Build | The same 28 MB esbuild jar is in seven webapps. | Open. |
