# Readiness of a server

This page is for maintainers who change the checks for load balancers or add one. For the settings of
a site, see [Load balancers can ask whether a server is
ready](../../UPGRADING-6.0.md#load-balancers-can-ask-whether-a-server-is-ready).

`ReadinessController` in the module `uPortal-health` answers both addresses:

* `/health-check/live` answers 200 while the portal answers at all. It leaves the database out, because
  a restart doesn't repair that.
* `/health-check/ready` asks each `IReadinessCheck` and answers 503 with the names of those that fail.
  `web.xml` maps the servlet to exactly these paths.

| Check | Name in the answer | Fails when |
| --- | --- | --- |
| `DatabaseReadinessCheck` | `database` | `PortalDb` doesn't answer |
| `ClusterReadinessCheck` | `cluster` | with clustering on, the server couldn't read the tables of the database transport for half a minute. With JGroups: it hasn't joined a cluster |
| `WarmUp` | `warm-up` | the server hasn't loaded its own pages yet |
| `StopFileReadinessCheck` | `stop` | somebody created the stop file |

* **The database check keeps its answer for 5 seconds.** The last result counts when the pool is
  full or when the database takes longer than a second to answer. Otherwise a busy server would leave the load
  balancer, and the others would get its load. A connection that doesn't answer within 5 seconds is a
  failure. Until the database has answered for the first time, the server isn't ready.
* **The first question starts the warm-up,** when only the warm-up is missing. The request shows the
  port that the portal answers on. A page that fails, or a warm-up that takes too long, is logged, and
  the server gets ready without it.
* **The stop signal is a file.** With an HTTP address, anybody could take a server out.
* **`cluster` can't tell that another server exists.** It says only that this one has joined a cluster.

To add a check, write a Spring component for the interface `IReadinessCheck`. The answer has to come
quickly, because each load balancer asks every few seconds. Anybody can read its name.

`ReadinessController`, `DatabaseReadinessCheck`, `WarmUp` and `StopFileReadinessCheck` have unit tests.
`ClusterReadinessCheck` has none. In uPortal-start, `tests/scaling/scale.sh` adds and removes servers on
Kubernetes while people use the portal, and fails if a request does.
