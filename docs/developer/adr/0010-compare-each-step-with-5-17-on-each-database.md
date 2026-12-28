---
status: proposed
date: 2026-10-10
decision-makers: Christian Murphy
consulted: none yet
informed: none yet

---

# Compare each step with 5.17's output, on each supported database

## Context and Problem Statement

Before this work, uPortal's CI ran its JPA and DAO tests only on in-memory HSQLDB, and
uPortal-start ran on HSQLDB. Adopters run PostgreSQL, MySQL, MariaDB, SQL Server and Oracle. Dialect
problems, isolation level differences and vendor-specific DDL could only show up in production.

The test suites (124 Playwright tests in 24 specs, 244 unit test classes) show that the portal
still works on the paths they click. They miss silent changes: values that read back differently,
JSON formats, routes, security defaults and analytics buckets. Playwright ran with `retries: 2`,
which hides flaky tests.

How can each step to 6.0 prove that it didn't change what 5.17 does, on every database adopters use?

## Decision Drivers

* Each step of ADR 0002 needs an objective pass or fail, on every supported vendor.
* A difference from 5.17 must be either a bug or an intended change that is written down.
* Database runs should be cheap enough for every push, with the slowest sets nightly.

## Considered Options

* Record 5.17's output once, keep it as test fixtures, and compare each step with it on every
  supported database in CI
* Rely on the existing unit tests and Playwright specs on HSQLDB
* Test other databases by hand before each release

## Decision Outcome

Chosen option: "Record 5.17's output once, keep it as test fixtures, and compare each step with it
on every supported database in CI", because only a stored reference can show a silent change, and
only real databases show vendor differences.

The checks:

* **The database upgrade harness in uPortal-start** (`tests/db/harness.sh`). It records the schema of a
  portal on each vendor and compares a later build with it, reporting structure, data, constraint
  names and ID generators separately. 5.17 snapshots were recorded on HSQLDB, PostgreSQL, MySQL,
  MariaDB, SQL Server and Oracle, and each reproduced with zero drift on a fresh database. Since the
  6.0 schema, builds are compared with a 6.0 baseline.
* **uPortal's `DB integration` workflow.** The JPA and DAO tests read their database from system
  properties, with HSQLDB as the default, and run on each 6.0 runtime database (ADR 0009). No test
  is skipped on any vendor.
* **uPortal-start's Integration workflow.** It builds uPortal from source, runs the full Playwright
  suite on HSQLDB, PostgreSQL 18 and MariaDB 12.3 (MySQL 9.7 nightly), runs the harness on each
  runtime database, and runs the copy check (ADR 0008).
* **Data equivalence** (`tests/db/equivalence.sh` in uPortal-start). 5.17 exports every entity type with
  `dataExport`, the copy tool fills a 6.0 database, the new code exports again, and the XML must be
  the same apart from a recorded difference.
* **HTTP replay** (`tests/replay` in uPortal-start). It replays the requests that Playwright and an API
  crawl made against 5.17, and compares status codes, redirects, headers, cookie attributes and
  normalized JSON and HTML. It also checks a security matrix (role and route to status code), sign-in
  with each local account, CSRF and a snapshot of response headers. `intended-differences.json` lists
  each wanted change with its reason.
* **Analytics equivalence** (`AggregationGoldenTest` in uPortal-webapp). One generated event stream that
  crosses daylight saving, month and year boundaries must give the aggregations recorded on 5.17.
* **Portlet conformance** (`pluto-testsuite.spec.ts` in uPortal-start). Apache Pluto's JSR-286 test
  suite must pass on the transformed WAR (ADR 0011).
* **Portlet smoke tests** (`portlet-modes.spec.ts`). Each bundled portlet renders in each mode,
  maximized and in normal state.
* **Persistence** (`EntityRoundTripGoldenTest` and `DaoQueryGoldenTest` in uPortal-webapp). Entities
  with edge values make a round trip on each vendor, and the results of the queries are compared
  with recorded ones.
* **A two-node cluster test** (`tests/cluster/cluster.sh` in uPortal-start). Each scheduled job runs
  on one node only, a cache removal on one node is applied on the other, and the cluster lock
  recovers when a node stops.
* **No hidden flaky tests.** Playwright still retries a failed test to record a trace, but in CI a test
  that passes only on a retry fails the run.

A step is done only when it passes these checks unchanged, or with each difference explained.

### Consequences

* Good, because the checks found real bugs that HSQLDB hid. Under InnoDB's `REPEATABLE READ` on
  MySQL and MariaDB, the cluster lock code couldn't see the row it had just created, and an exception logging aspect hid
  Oracle's constraint errors so two API calls returned 500 instead of 400. Both are fixed with
  regression tests.
* Good, because the Hibernate 5.2 step showed why values matter. Upgraded portals lost their tab
  external IDs while fresh installs and row counts looked fine (ADR 0006).
* Bad, because SQL Server and Oracle containers are slow and large, and the full set of vendors,
  pairs and the campus-scale data has to run nightly.
* Bad, because 5.17 bugs are recorded too, and fixing one means updating the recording on purpose.

### Confirmation

uPortal's `DB integration` workflow runs on pushes to `master` and on pull requests, with its
canaries nightly. uPortal-start's Integration workflow runs nightly and on demand. A failed test or
a drift report fails the job, and each finding is reported as a GitHub annotation. No database job
may be marked allowed-to-fail except the declared canaries for unreleased server versions (ADR
0009).

## Pros and Cons of the Options

### Record 5.17's output once, keep it as test fixtures, and compare each step with it on every supported database in CI

* Good, because it catches changes that a click-through test can't see.
* Good, because it reuses tools that already exist: `dataExport`, Playwright and the Pluto test
  suite.
* Bad, because the recordings need normalizing (generated IDs, timestamps, hashed names) before
  they compare cleanly.

### Rely on the existing unit tests and Playwright specs on HSQLDB

* Good, because it costs nothing more.
* Bad, because the cluster lock and Oracle bugs above passed on HSQLDB.

### Test other databases by hand before each release

* Good, because it doesn't use CI capacity.
* Bad, because a problem shows up long after the change that caused it.

## More Information

* The 5.17 snapshots of the harness are not re-recorded, with one
  documented exception: HSQLDB 2.7.4 names constraint-backing indexes differently from 2.5.1, and
  those 111 names were re-recorded.
* [Testcontainers](https://java.testcontainers.org/),
  [Apache Pluto portlet test suite](https://github.com/apache/portals-pluto)
