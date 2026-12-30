# uPortal 6.0 modernization log

Running log for the uPortal 6.0 modernization prototype: issues found, decisions
taken (with the alternatives considered), and open questions. The newest entries
are at the bottom of each section. IDs are stable, so commits and PRs can cite
them (as in `Refs MOD-I3`).

The target is Java 25 (LTS), Gradle 9, Spring Framework 7, Spring Security 7,
Hibernate ORM 7 (Jakarta Persistence 3.2), Jakarta EE 11 / Tomcat 11, with all
uPortal-start Playwright specs green, the uPortal CI matrix green, and existing
databases upgrading in place.

## Work organisation

* Prototype work happens in git worktrees under `/home/user/wt/`, one per
  workstream, each on its own local branch. Finished, green steps are merged
  into the `ccr-*` integration branch of each repo.
* Each commit has to build and pass tests on its own, so it can later be
  replayed as its own upstream PR.
* Baseline: uPortal 5.17.10-SNAPSHOT on Java 11 / Gradle 6.9.4, deployed with
  uPortal-start on Tomcat 8.5.100 with HSQLDB.

## ADRs

The decisions that matter upstream are architecture decision records in
[`docs/developer/adr`](../adr/README.md) (MOD-D36). Each ADR summarizes its own
evidence, because this log stays on the prototype branch.

| ADR | Title | Log entries |
| --- | --- | --- |
| 0001 | Record architecture decisions with MADR | MOD-D36 |
| 0002 | Target Java 25 and Jakarta EE 11 in 6.0, reached in tested steps | MOD-D1, MOD-D2, MOD-D5, MOD-D6, MOD-D9 |
| 0003 | Build with Gradle 9 before raising the bytecode level | MOD-D3, MOD-D17, MOD-Q2 |
| 0004 | Deploy uPortal as a WAR on an external Tomcat 11 | MOD-Q1, MOD-D6, MOD-D22, MOD-D28 |
| 0005 | Prefer the Spring approach for every migration, and cache through Spring's Cache API | MOD-D22, MOD-Q10 |
| 0006 | Upgrade Hibernate in steps with the 5.17 schema frozen | MOD-D5, MOD-D11, MOD-D33 |
| 0007 | Replace Joda-Time with java.time | MOD-D11, MOD-D22 |
| 0008 | Move to an improved 6.0 schema with a cross-vendor copy tool | MOD-D11, MOD-D25, MOD-D28 |
| 0009 | Run 6.0 on current database servers, with an index set measured under load | MOD-D12, MOD-D16, MOD-D24, MOD-D25 |
| 0010 | Compare each step with 5.17's output, on each supported database | MOD-D10, MOD-D16, MOD-D23, MOD-D29 |
| 0011 | Keep Spring Portlet MVC and Pluto in uPortal's source, and transform portlet WARs for Jakarta | MOD-D9, MOD-D13, MOD-D18, MOD-D26, MOD-Q5 |
| 0012 | Replace uPortal's built-in portlets with web components or Thymeleaf pages before the Jakarta switch | MOD-D18, MOD-D19, MOD-D26 |
| 0013 | Build web components with Lit, Vite+ and Vitest, and model their state with XState | MOD-D18, MOD-D20, MOD-D31 |
| 0014 | Keep Bootstrap as the theme framework and target Bootstrap 6 | MOD-D21 |
| 0015 | Draw statistics charts with Apache ECharts | MOD-D34 |
| 0016 | Make uPortal's local login the uPortal-start default, with CAS as an option | MOD-Q3, MOD-D30 |
| 0017 | Require static analysis in CI, with a SpotBugs baseline and NullAway on null-marked code | MOD-D27 |
| 0018 | Check commit messages and 6.0 docs in CI, and keep history linear | MOD-D32, MOD-D35 |

MOD-D4, MOD-D7, MOD-D8, MOD-D14, MOD-D15, MOD-D30 and MOD-D37 are about how the
prototype runs (its machines, branches, CI runs and history) and have no ADR.
MOD-D30 is listed above only for the local login workstream it started.

## Decisions

### MOD-D1: go to full Jakarta in the 6.0 line

* **Decision:** Target Jakarta EE (Spring 7, Hibernate 7, Tomcat 11) rather
  than stopping at the last javax-compatible versions.
* **Alternatives considered:**
  * Stop at the javax ceiling (Spring 5.3, Hibernate 5.6, Tomcat 9).
    Rejected because Spring 5.3 OSS support has ended, and it only postpones the
    portlet-container problem.
  * Minimal build + Hibernate upgrade. Rejected because Hibernate 5.3+
    needs Spring 5, so Spring has to move anyway.
* **Who decided:** project owner.

### MOD-D2: land the work as a uPortal 6.0 major line of small PRs

* **Decision:** Each step is independently green, uses Conventional Commits,
  and its commit body becomes the PR description.
* **Alternatives considered:**
  * Non-breaking 5.x increments. Rejected because the baseline Java and the
    namespace both change.
  * Fork-only.
* **Who decided:** project owner.

### MOD-D3: change the build toolchain first, without touching runtime bytecode

* **Decision:** Phase 1 moves Gradle 6.9.4 to 9.x and builds and tests on
  JDK 21/25, while compiling with `--release 11`. The Gradle upgrade can then
  land upstream before the Java baseline is raised.
* **Alternatives considered:**
  * Raise the bytecode level in the same step. Rejected: it mixes a breaking
    change into an otherwise non-breaking PR.

### MOD-D4: install JDKs from the Ubuntu archive in the prototype container

* **Decision:** JDKs 11, 17, 21 and 25 come from the Ubuntu archive.
* **Why:** api.adoptium.net and api.foojay.io are blocked by the sandbox
  egress policy, so Gradle toolchain auto-provisioning can't be used locally.
  CI uses actions/setup-java as before.

### MOD-D5: move Spring and Hibernate together along the supported pairs

* **Decision:** The upgrade path is Spring 4.3 + Hibernate 5.2 → Spring 5.3 +
  Hibernate 5.6 → Spring 6.2 + Hibernate 6.6 (a test-only checkpoint, not
  released) → Spring 7.0 + Hibernate 7.x. The latest Hibernate is 7.4.12.Final;
  8.0 is still beta. Spring 7.0 officially supports Hibernate 7.1/7.2, and
  Spring Boot 4.1 pairs it with 7.4.
* **Why:** Spring 4.3 tops out at Hibernate 5.2, so Hibernate 4.3 → 5.2 can
  land first on Spring 4.3. That lets the schema-tooling rewrite (MOD-I1)
  happen without a framework change.
* **Alternatives considered:** jump straight to Spring 7 + Hibernate 7.
  Rejected for the PR series, because it doesn't give green checkpoints. It
  is still used as the exploratory spike to find blockers early.

### MOD-D6: adopt the research report's phase plan as the working plan

* **Decision:** Work through phases P0 to P8 as laid out in the research report,
  with four atomic steps:
  * P2-2: the Hibernate 5.2 upgrade.
  * P4-1: the Spring 5.3 bloc.
  * P6-1 + P6-2: the cross-repo Jakarta checkpoint on Spring 6.2 / Hibernate
    6.6 / Tomcat 10.1. It is merged but never tagged.
  * P7-1: the Spring 7 / Hibernate 7.4 / Tomcat 11 step.
* **Required checks:** G-unit, G-portal, G-db (all vendors via Testcontainers) and
  G-flows.
* **Runtime JDK path:** 11 → 21 (P4) → 25 by P6. The first plan tied
  JDK 25 to P6, because Spring 4.3/5.3 don't officially support JDK 25.
  MOD-D9 decoupled it: the javax-era stack ran every exercised path on
  JDK 25 once MOD-I63 was fixed, so the move to 25 can come before P6.
  Since phase 1 (MOD-D17), CI requires the JDK 25 legs to pass.
* **Release on Tomcat 11 only.** Tomcat 10.1 is used only at the P6
  checkpoint.
* **A non-merging spike** runs straight to the end state to find blockers
  early.
* **Alternatives considered:**
  * Collapse P6 and P7-1 into one switch. This stays possible if the spike
    shows the 6.2→7.0 delta is small.
  * Release a javax 6.0. Rejected under MOD-D1.

### MOD-D7: baseline and sandbox check

* **Baseline:** master `657741e` + `5007322bc` (MOD-I50), on Java 11 / Gradle
  6.9.4 / Tomcat 8.5.100 / HSQLDB.
* **uPortal unit tests:** all pass offline (uPortal-webapp: 376 run,
  0 failed).
* **Playwright:** 116 of 119 pass in both runs, with 1 flaky test (feedback,
  run 1 only). The 3 failures are caused by the sandbox network (MOD-I55).
* **Sandbox G-portal check:** every spec green except those 3
  environment-blocked tests, in two consecutive runs. CI (with internet) is
  the authority for those 3.

### MOD-D8: P0 safety nets merged in uPortal-start

* **Ports:** commit `2034439` adds `tomcatHttpPort`, `tomcatShutdownPort` and
  `hsqlPort` (defaults 8080, 8005, 8887), set with `@token@` filtering.
  Playwright reads `PORTAL_BASE_URL`. Parallel portals now work.
* **Flake fixes:** commits `09080d8` and `324f91a` add
  `waitForPortalRequestsToSettle()` after login (see MOD-I56). They also make
  the calendar test wait for the events response and make the portlet-list
  `updatedOn` check tolerant of the clock ticking over a second.
* **Web-proxy test:** now asserts on the proxied content.
* **New specs (G-flows):** commits `ec4c20b`..`d5e0dba` cover Portlet Manager,
  Groups Manager, Permissions Manager, User Administration and
  Import/Export, all in `tests/ux/admin/`. They exercise 10+ Web Flow
  definitions and clean up after themselves.
* **Results:** 4 consecutive runs; the only failures are the 3
  sandbox-blocked tests plus the corrected web-proxy JS-errors test.
* **Still open:** filter CKEditor's version-check request by URL in
  visual-resource-server, so the check is fully green offline.

### MOD-D9: transformed portlet WARs run on Jakarta Tomcat; move Tomcat 11 portlet fixes into P5

* **Evidence:** the non-merging spike converted the whole built 5.17
  portal (uPortal, all 12 portlet WARs including pluto-testsuite,
  resource-server, CAS 3.6 and shared/lib) with Tomcat's jakartaee-migration
  tool.
  * It passed the same 116/119 Playwright tests as the javax baseline on
    Tomcat 11.0.26 + JDK 21, Tomcat 11.0.26 + JDK 25, and Tomcat 10.1.60
    + JDK 21.
  * The new admin specs pass too.
  * All 94 registered portlets render, and the Pluto testsuite results
    match Tomcat 8.5 exactly.
* **The hybrid portlet API** is the tool's own output: 4 classes change
  (`Cookie` moves to jakarta, `javax.portlet` keeps its name). Cross-context
  `getCookies()` returns `jakarta.servlet.http.Cookie[]`.
* **Where portlets break:** Tomcat 11 (Pages 4.0 removals, MOD-I60 to I62)
  and JDK 25 (XSLT extension functions: MOD-I63) break things. The jakarta
  rename itself does not.
* **Decision:**
  * MOD-Q5's build-time WAR transformation is validated for the bundled
    portlets.
  * Move the JSTL upgrade, the Spring 3.x WAR upgrades/retirements and the
    Notification Boot fix into P5 as javax-side pre-steps.
  * Fix MOD-I63 in code before the JDK 25 runtime move.
  * The JDK 25 runtime can be decoupled from P6, since the javax-era stack
    ran every exercised path on JDK 25 once MOD-I63 was handled.
  * Reword the risk register to say that Tomcat 11 dispatch and wrapping
    are fine and that JSP verification of EOL tag libraries is the risk.
* **Evidence location:**
  [research/spike-jakarta/README.md](research/spike-jakarta/README.md)
  and its scripts.

### MOD-D10: DB upgrade harness is the G-db required check

* uPortal-start `45b7e4812` and `4765db8e8` add `tests/db/harness.sh`,
  `-PdbVendor`, the `dbSetup`/`dbSnapshot`/`dbVerify`/`dbRecord` tasks, and
  a GitHub Actions workflow.
* 5.17 snapshots are recorded on seven databases: HSQLDB 2.5.1, PostgreSQL
  16, MySQL 8.4, MariaDB 10.6, MariaDB 11.4, SQL Server 2022 and Oracle Free
  23. Each reproduced with zero drift on a fresh database.
* The report separates STRUCTURE, DATA, NAMES and GENERATORS drift.
* **Still to build:** the one-insert-per-entity check, and coverage of
  portlet tables.

### MOD-D11: 6.0 gets an improved schema and a cross-vendor copy migration

This supersedes the "freeze forever" and Flyway parts of MOD-Q4 and the
research report.

* **Decision (project owner):** do not keep the 4.3-era schema forever.
  6.0 provides an improved schema plus a one-command, verified **copy tool**.
  The tool reads a 5.17 database on any supported vendor and writes a
  fresh 6.0 schema on any supported vendor (HSQLDB, PostgreSQL, MySQL,
  MariaDB, SQL Server, Oracle).
  * The old database is left untouched, which gives free rollback.
  * Switching vendors during the upgrade comes for free (e.g. MySQL →
    PostgreSQL).
  * Event and analytics history is migrated by default, streamed, with an
    opt-out flag for raw events.
* **Schema improvements in scope:**
  1. Native sequences on every vendor. This ends the one-row ID tables on
     SQL Server/MySQL/MariaDB (MOD-I23) and drops the 49 dead
     `@TableGenerator`s.
  2. Proper LOB/text types per vendor. This ends the PostgreSQL OIDs stored
     in `text` columns and their `vacuumlo` data loss (MOD-I24/I25).
  3. `java.time`-native timestamp columns with explicit time-zone semantics,
     replacing Joda/Jadira storage (MOD-I5).
  4. Clean, consistent constraint and index names; dead objects dropped;
     missing FK indexes added; no MySQL `lower_case_table_names`
     requirement (MOD-I73).
* **How it fits the phases:**
  * Intermediate phases (P2 to P6) are still held to **zero drift** against
    the 5.17 baselines. That way code regressions aren't mixed up with
    intentional schema changes. The freeze settings are the *source* contract the copy tool
    reads.
  * The 6.0 schema change comes as its own step with Hibernate 7 (after
    P7-1), and the freeze block is dropped there.
  * The copy-tool framework is built early as **5.17 → 5.17 cross-vendor
    copy** (identity mapping). That version is already useful to 5.x
    adopters, and it proves streaming, LOBs, FK ordering, sequence and
    ID-table seeding, and verification before the 6.0 transforms are added.
* **New required check, G-migrate:**
  * For each source vendor, migrate a 5.17 dump to the same vendor and to
    at least one other vendor.
  * The target schema must equal a fresh 6.0 install (zero drift against
    the fresh-install snapshot).
  * Per-table row counts and content hashes must match after the
    documented transforms.
  * Every ID generator must be seeded above `max(id)`, and one insert per
    entity must succeed.
  * The full Playwright suite must pass against the migrated database.
* **Alternatives considered:**
  * In-place per-vendor migrations (Flyway, 5 vendors' worth of SQL). No
    vendor switching, and rollback only by restoring a backup.
  * Both a copy tool and in-place migrations: the most work.
  * The XML export/import pipeline: vendor-neutral, but slow, and it
    doesn't cover event data.
  * Freeze forever: carries the MOD-I23/I24 cruft indefinitely.
* **Open details:**
  * Portlet-owned tables (Announcements, Calendar, …) share the portal
    database in uPortal-start. The plan is a generic same-structure copy for
    them, because their schemas don't change in 6.0.
  * Large-site performance: batching, parallel tables, resumability.
  * Rehearsal and dry-run reporting.

### MOD-D12: 6.0 schema has a tested index set for high-traffic sites

* **Requirement (project owner):** the 6.0 schema has to hold up for a
  high-traffic portal with heavy analytics. Tests must prove that every
  needed index exists and that redundant or unused indexes are removed.
* **Plan: a new required check, G-index, on PostgreSQL first, then MySQL/MariaDB.**
  1. **Load:** a synthetic high-volume dataset, built by a seeded,
     repeatable generator, sized for a large campus. Target scale is to be
     confirmed (MOD-Q7). It covers users, layouts and fragments, groups,
     permissions, portlet entities and preferences, millions of raw events,
     and a year of aggregations.
  2. **Workload capture:**
     * Run the full Playwright suite, the JMeter scenarios (uPortal-start
       already has the plugin), and the analytics jobs (raw-event
       aggregation, purge, session cleanup).
     * Collect every distinct SQL statement, using `pg_stat_statements` and
       Hibernate's statement inspector.
  3. **Checks (fail the build unless allowlisted):**
     * No sequential scan in `EXPLAIN` on tables above a size threshold.
     * Each FK column has an index.
     * No duplicate or left-prefix-redundant indexes.
     * Report indexes with `idx_scan = 0` after the workload as removal
       candidates.
     * Report the top statements by total time.
  4. **Where the results go:** the outcome defines the 6.0 index set. That
     set is generated by Hibernate 7 from explicit `@Index` declarations, is
     created by the copy tool on the target, and is snapshotted by the
     harness.
* **Alternatives considered:**
  * Hand-review indexes only. Rejected: not repeatable, and it doesn't
    catch regressions.
  * Production query logs alone. Useful as input if an adopter can share
    anonymised `pg_stat_statements` output (MOD-Q8), but not reproducible in
    CI.

### MOD-D13: fix Tomcat 11 portlet breakage in uPortal-start overlays first

* **Decision (project owner):** handle MOD-I60 to I62 (JSTL 1.1.2 in 13 WARs,
  the Spring 3.x WARs, and NotificationPortlet's Boot auto-config) in
  uPortal-start's overlay build for 6.0. That means swapping JSTL jars and
  applying small fixes as each overlay is built. Proper fixes and releases
  in the individual portlet repositories follow during 6.x.

### MOD-D14: hold upstream; review on branches

* **Decision (project owner):**
  * Don't send anything upstream for now: no PRs and no RFC post yet.
  * Review happens on the `ccr-*` branches, without draft PRs.
  * Upstream candidates keep accumulating in this log, such as the
    5.17.x fixes MOD-I50/I53/I63 and the P0 test assets.

### MOD-D15: every integration push must pass real CI and workflow lint

* **G-ci:** after each merge into a `ccr-*` branch, the GitHub Actions CI
  run on that push must be green. For uPortal that is the build matrix on
  Linux/Windows/macOS × temurin/zulu/corretto. For uPortal-start it is the
  build matrix plus Playwright. The Workflow lint run (zizmor + actionlint)
  must also be green.
* A phase isn't "done" until G-ci is green as well as the local checks.
* Any workflow change gets checked with zizmor (regular and pedantic
  personas) and actionlint locally before it is pushed.

### MOD-D16: run multiple databases in GitHub Actions

* **Today:**
  * uPortal CI runs its JPA/DAO tests only on in-memory HSQLDB.
  * uPortal-start CI runs on HSQLDB.
  * `db-harness.yml` (uPortal-start) can run 7 databases. Postgres 16,
    SQL Server 2022 and Oracle Free 23 run as service containers. MySQL 8.4
    and MariaDB 10.6/11.4 are started with `docker run`. It covers
    `dataInit`, a schema snapshot diff and the API specs. It is not
    triggered on the integration branches yet, because of MOD-I72.
* **Plan:**
  1. Add a 5.17.9 baseline, so CI (which builds against the released
     uPortal) can compare. The baseline is picked automatically from
     `uPortalVersion`. Enable `db-harness.yml` on `ccr-*` pushes and PRs.
  2. uPortal: make the JPA test context's JDBC URL and dialect
     configurable, and add a `db-integration` CI job. It runs the DAO/JPA
     tests on PostgreSQL, MariaDB and MySQL on every push, and on SQL
     Server and Oracle nightly and on demand. Dialect and query problems
     then show up in uPortal itself rather than only in uPortal-start.
  3. uPortal-start: run the full Playwright suite on PostgreSQL and
     MariaDB on every push. SQL Server and Oracle run nightly.
  4. G-migrate (MOD-D11): a matrix of source and target vendors, with every vendor →
     PostgreSQL and every vendor → itself, nightly.
  5. G-index (MOD-D12): a 1/100-scale dataset on every push (Postgres),
     and the full large-campus dataset on demand. Full scale is about 150M
     raw events, which is too heavy for standard runners.
* **Prototype constraint:** this container only has room to run SQL Server
  and Oracle one at a time (disk/RAM). Recording baselines for those
  vendors happens in CI, with the snapshots uploaded as artifacts and then
  committed.

### MOD-D17: phase 1 toolchain merged in both repos

* **uPortal (`31bdb3a98`, merge of `p1-gradle-toolchain`, 20 commits):**
  * Gradle 9.8.1, run on JDK 21 (25 also works). Bytecode is still
    `--release 11`, compiled with `-parameters`.
  * `maven-publish` with an `install` alias. `jcenter` dropped.
  * Spotless 8.10.4 + gjf 1.36.1 (1.37.0 fails inside Spotless) with
    `verGJF`/`goJF` aliases. The reformat (`246b5e05f`, 409 files) ran
    with gjf 1.24.0, the newest release that runs on JDK 11. 1.36.1 gives
    the same output, and moving to it (`9dc3ca7ad`) didn't change any
    file. The reformat is listed in `.git-blame-ignore-revs`.
  * Error Prone 2.50.0, SpotBugs plugin 6.5.12, JaCoCo 0.8.15, CodeNarc
    groovy-4 build, nebula.lint 21.3.0.
  * Mockito 5.24.0 loaded as a javaagent. Groovy 4.0.33 + Spock 2.4.
  * Coveralls through the GitHub Action.
  * CI on JDK 21 (ubuntu) and 25 (windows/macos).
  * Test counts are identical on JDK 11, 21 and 25 (1055 tests).
  * POMs: same coordinates and metadata. Test-scope dependencies are no
    longer listed; `runtimeOnly` now appears with runtime scope.
  * SLF4J resolves to 2.0.18 with Logback 1.6.3, which works (closes
    MOD-I34).
  * #2921 is superseded and extended, but conflicts with it on the war
    publication (#2921 doesn't publish dependencies). #2988 is extended.
* **uPortal-start (`0a73bcde2`, merge of `p1-start-toolchain`, 10 commits):**
  * Gradle 6.9.4 → 7.6.6 → 8.14.6 → 9.8.1, with the daemon on JDK 21
    (`gradle/gradle-daemon-jvm.properties`); `JAVA_HOME` stays Java 11 for
    Tomcat, HSQLDB and the data tools.
  * `javaVersionCheck` accepts 11, 17, 21 and 25.
  * Tomcat 9.0.122 (connector limits explicit, `compressibleMimeType`).
  * HSQLDB 2.7.4: upgrades a 2.5.1 database in place and can't be
    downgraded.
  * Playwright 1.64.0 (type arguments added to keep type-coverage at
    100%).
  * The CKEditor version-check request is filtered by URL only, so the
    sandbox check is now fully green except the web-proxy internet tests.
  * gradle-docker-plugin 10.0.0. JMeter plugin removed (dead since 2018).
  * Overlay WARs are byte-identical across the Gradle hops. On Gradle 9,
    only 4 CAS classes differ, and they have the same bytecode level and
    instructions.
* **Adopter changes** (for UPGRADING-6.0):
  * New `gradle.properties` values: `tomcatVersion`, `servletApiDependency`
    4.0.1, `hsqldbVersion`, `gradleDockerPluginVersion`.
  * A JDK 21 is needed for Gradle.
  * Rebase `etc/tomcat` customisations onto Tomcat 9.
  * Rename the overlay build-script configurations.
* **G-ci result:**
  * uPortal: phase 1 merge runs 38058739659 and 38058850716 are green
    (ubuntu temurin/zulu/corretto on JDK 21, windows/macos on JDK 25).
  * uPortal-start: the first post-merge run failed on windows-latest.
    setup-gradle moves `GRADLE_USER_HOME` to `D:\\a\\.gradle`, so the
    daemon-JDK hint written to `~/.gradle` was never read and Gradle
    tried to auto-provision a JDK. Fixed in `9dbed695b`, which writes to
    `${GRADLE_USER_HOME}` and sets `fail-fast: false`.
  * CI run 38060775616 and Integration run 38060775604 (uPortal built
    from source, DB harness and Playwright) are green on all legs.
  * Docs-only pushes now include `[skip ci]`, so they don't queue (and
    cancel) full matrix runs.

### MOD-D18: replace uPortal's own portlets with REST + web components before Jakarta

* **Decision (project owner):** the copied Spring Portlet MVC / Web Flow
  portlet integration classes (P3-1) are kept only through the Spring 5.3
  step (P4), until they are replaced.
  PortletMVC4Spring 5.3.4 shows the Spring 5 adaptations needed there.
  All 37 portlets in uPortal's own `portlet.xml`, plus the 26 admin flows,
  are replaced during P4/P5 by **REST APIs + Lit-based web components**,
  placed through a native web-component channel type. The copied code is
  deleted before the Jakarta switch (P6), so it is never ported to Spring
  6/7 or Jakarta.
* **What stays:** the Pluto container remains as a compatibility layer
  for the bundled external portlet WARs (each carries its own Portlet MVC;
  MOD-D9/D13) and for adopters' portlets. Soffit moves to a pipeline
  component (MOD-Q9).
* **New workstream, WS14:**
  1. **Foundation:** a web-component channel type (renders the custom
     element and its module script, passes context such as user, locale,
     window state and preferences, and authenticates REST calls with the
     existing JWT/OIDC userinfo token); a shared Lit base library (Bootstrap
     5 tokens, i18n from `Messages.properties`, accessibility); build and
     packaging in uPortal; a data upgrade that turns portlet definitions
     referencing the built-in portlets into web-component channel
     definitions (XML import upgrader plus a copy-tool rule).
  2. **Reference conversion:** Groups Manager, with its REST API, its web
     component, and its Playwright spec retargeted.
  3. **Fan-out per portlet,** in parallel by sub-agents. Admin domains:
     portlets, groups, permissions, users, fragments, import/export, cache,
     tenants, analytics. User-facing: login, account, favorites,
     marketplace, search, directory, locale, layout reset, skin, session
     timeout. Trivial portlets become built-in channel types or are
     dropped, documented in UPGRADING-6.0.
* **Required check:** `tests/ux/admin` and the related specs keep asserting the
  same behaviour against the new UI. Each converted portlet removes its
  Portlet MVC / Web Flow dependency, and P6 requires that the copied code
  has been deleted.
* **Alternatives considered:**
  * Replace first, without keeping the copied code in between. That stalls
    every framework upgrade on the rewrite.
  * Keep the copied code through 6.0 and replace it in 6.x. That means
    porting dead code through Spring 6/7 and Jakarta.
  * Servlet Web Flow 4 with server-side views. That keeps a second UI
    stack.

* **Status (2026-10-11, WS14 foundation, on `ccr-43ba0785-hzlrj5` in both
  repositories):**
  * Channel type: a definition of the "Web Component" portlet type
    (framework portlet `WebComponent`; parameters `webComponent.tagName`,
    `moduleUrl`, `attributes`, `preferenceAttributes`) gets a
    `WebComponentRenderExecutionWorker` from `PortletWorkerFactoryImpl`
    instead of a Pluto worker. It renders on the request thread in page
    order, so a module script is emitted once per page, with no XSL change.
    The element gets `locale`, `window-state`, `context-path`, `fname`,
    `csrf-header` and `csrf-token`.
  * REST calls use the session cookie and that CSRF token; `/api/v6-0/`
    is CSRF-protected, bearer requests exempt. The JWT/OIDC userinfo
    route is documented, not wired.
  * Reference conversion (MOD-D19): `/api/v6-0/favorites` and
    `<up-favorites>`. uPortal-start publishes Favorites as a Web Component
    channel. The import upgrader and copy-tool rule are not built
    (MOD-I133). Guide: `docs/developer/web-components/README.md`.
  * Popular Portlets: `/api/v6-0/popular-portlets` and
    `<up-popular-portlets>`, published by uPortal-start as a Web Component
    channel. The characterisation spec passed on the portlet and then,
    unchanged, on the component. The conversion fixes MOD-I193 rather than
    matching it. Notes: `notes/wc-popular-portlets.md`.
  * User Locale: `/api/v6-0/locale` (GET, PUT) and `<up-user-locale>`,
    published by uPortal-start as the `user-locales-selector` Web Component
    channel. The `UserLocale` portlet and its flow remain until the 6.0 data
    migration converts existing definitions (MOD-I133). Notes:
    `notes/wc-user-locale.md`.
  * Session Timeout: `/api/v6-0/session` and `<up-session-timeout>`,
    published by uPortal-start as a Web Component channel. The
    characterisation spec passed on the portlet and on the component.
    Notes: `notes/wc-session-timeout.md`.

### MOD-D19: per-portlet choice between REST + web components and server-rendered Spring pages

This refines MOD-D18 at the project owner's direction: replacements may be
either REST + web components or native Spring MVC pages with Thymeleaf,
chosen per portlet.

* **Rule of thumb:**
  * **Web component + REST** when the thing is *inside* portal pages
    next to other content: a widget in a layout region, used by end users,
    benefits from client-side interactivity, or is reused by other clients
    such as mobile or uPortal-home.
  * **Spring MVC + Thymeleaf page** when it is a *full-page tool or form
    flow*: an admin console, a multi-step wizard, or a security-sensitive
    form (login, password, account). Spring Security's CSRF and auth
    integrate directly, it doesn't need a JS build, it is accessible by default
    (progressive enhancement, optionally with htmx), and JSP → Thymeleaf
    conversion is mostly mechanical. Multi-step wizards use plain
    controllers with session-scoped wizard state. Servlet-mode Spring Web
    Flow 4 is allowed where a flow is complex enough to need it.
* **Versions:**
  * Thymeleaf 3.1.5 with `thymeleaf-spring5` while on Spring 5.3 (javax).
  * Switch to `thymeleaf-spring6` 3.1.5 at P6. Spring Boot 4.2 manages
    exactly this for Spring 7.
  * Templates don't change across the Jakarta switch.
  * Layout dialect 4.0.1 shares the Respondr header and footer, so admin
    pages keep the portal chrome.
* **Default mapping** (to be confirmed per portlet by the reference
  conversions):
  * **Thymeleaf admin console under `/uPortal/admin/...`:**
    * Portlet / Groups / Permissions / User / Portal / Fragment
      Administration, Exit Fragment Administration, Import/Export.
    * Cache Manager, Attribute Swapper, Fragment Audit, Statistics and
      Portal Activity, SQL Query.
    * Tenant Manager, Toggle Resources Aggregation, Translator,
      Dynamic Respondr Skin.
  * **Thymeleaf full-page user flows:** Login, Forgot Password,
    Self-Edit Account (with update-password / reset-password), Reset My
    Layout.
  * **Web components + REST, placeable in layouts:** Favorites, Portlet
    Marketplace, Search, Directory, Popular Portlets, User Locale,
    background preference, Session Timeout.
  * **Built-in channel types or dropped:** IFrame, Image, Error,
    Snooper, JspInvoker, Google Analytics (becomes skin/config).
  * **Soffit Connector:** becomes a pipeline component (MOD-Q9).
* **Reference conversions** (WS14 step 2): one of each kind, so both
  patterns get their effort measured.
  * Groups Manager → Thymeleaf admin page.
  * Favorites → web component + REST.
* **Alternatives considered:**
  * Web components everywhere. That gives one UI stack, but it means a
    heavier rewrite for form-heavy admin wizards, more client-side
    code to secure and a JS build for every tool.
  * Thymeleaf everywhere: widgets couldn't sit inside portal page regions
    without a server-fragment channel.
  * Keep JSP: works on Tomcat 11, but it's the legacy stack this work is
    retiring (111 JSPs).

### MOD-D20: web components are built with Vite+ and tested extensively with Vitest

* **Decision (project owner):** the WS14 web components (MOD-D18/D19)
  use **Vite+** as the build toolchain and get **extensive Vitest** test
  suites.
* **Versions (npm, 2026-10-10):**
  * `vite-plus` 1.1.0 (MIT, released 2026-10-07, CLI `vp`). It bundles
    Vite, Vitest, Oxlint, Oxfmt, Rolldown and tsdown.
  * Vite 8.3.4, Vitest 5.0.3 with `@vitest/browser` 5.0.3, Lit 3.3.3
    (BSD-3-Clause).
* **How it is wired in:**
  * One web-components workspace inside uPortal. The components then
    version with the REST APIs they call.
  * `vite-plus` is a pinned devDependency. It is not installed globally
    with `curl | bash`, to avoid the supply-chain risk and keep CI
    reproducible.
  * Node stays managed by the existing node-gradle plugin, not `vp env`,
    so there is one Node source of truth.
  * Gradle tasks call the npm scripts: `vp check` (format, lint,
    types), `vp test` and `vp build`. The built ES modules are packaged
    into the uPortal webapp (or a webjar) as static resources, served
    with cache-busting.
  * Renovate groups the Vite+ / Vite / Vitest updates.
* **Testing bar for every component:**
  * Vitest in **browser mode** (Playwright provider, Chromium) for real
    custom-element and shadow-DOM behaviour, plus fast unit tests for
    pure logic.
  * Coverage of rendering states (loading, empty, error, populated),
    user interactions and emitted events, attribute and property
    reflection, i18n keys, keyboard navigation and focus, an automated
    accessibility check (axe-core) per state, and REST calls with mocked
    responses (MSW or fetch stubs), including 401, 403, 500 and
    malformed payloads.
  * Coverage thresholds start at 90% lines/branches per package and are
    enforced in CI. Snapshot tests are only allowed for small, stable
    markup.
  * Playwright end-to-end specs are still the required check for the
    integrated behaviour in the portal.
* **Risks:**
  * Vite+ 1.x is days old. Pin exact versions, and keep the configuration
    portable (plain `vite.config.ts` + Vitest config) so it can fall back
    to plain Vite + Vitest if needed.
  * Browser-mode tests in this sandbox need the pre-installed Chromium
    linked under the revision Playwright expects; CI uses the
    Playwright-installed browsers.

* **Status (2026-10-10, WS14 foundation):** `uPortal-webcomponents`
  pins vite-plus 1.1.0, Vitest 5.0.3 (a Node unit project and a Chromium
  browser project), Lit 3.3.3 and bootstrap 6.0.0-alpha.1. `vp check`,
  `vp test` (90% of lines, branches, functions and statements in every file)
  and `vp build` run in Gradle's `check`, `test` and `jar`; the WAR serves
  the content-hashed modules from `/webcomponents/`. CI installs Chromium
  with `:uPortal-webcomponents:installChromium`.

### MOD-D21: Bootstrap stays the theme; target Bootstrap 6

* **Decision (project owner):** keep Bootstrap as uPortal's theme
  framework and aim for **Bootstrap 6**. Today uPortal bundles Bootstrap
  5.3.8 as a webjar, with the Respondr skin in SCSS plus a legacy
  `common.less`.
* **What Bootstrap 6 is today** (from the npm package, since getbootstrap
  and the GitHub API are blocked in the sandbox):
  * `6.0.0-alpha.1`, published 2026-10-08, MIT, npm dist-tag `next`.
    Peer deps: `@floating-ui/dom` (replaces Popper) and
    `vanilla-calendar-pro`.
  * The SCSS uses Sass modules only (`@use`/`@forward`, zero `@import`).
  * The CSS uses cascade layers: `colors, config, root, reboot, layout,
    content, forms, components, custom, helpers, utilities`. The
    `custom` layer is where skins belong.
  * The JS is TypeScript. New components: avatar, banner, chip,
    combobox, datepicker, drawer, menu, dialog, nav-overflow, otp-input,
    range, stepper, strength, toggler. There is no `dropdown.ts`,
    `modal.ts` or `offcanvas.ts` any more. They appear to be replaced by
    menu, dialog and drawer. That is inferred from file names and
    still to be confirmed against the v6 migration guide.
  * **Confirmed by Bootstrap's own migration skill** (`npx skills add
    twbs/bootstrap`, installed in the agent's skills directory: 11 markdown-only
    skills, reviewed before use):
    * Modal → **Dialog**: a native `<dialog>`. The `.modal-dialog` and
      `.modal-content` wrappers are removed, and `.dialog-open` goes on
      `<html>`.
    * Offcanvas → **Drawer**; Dropdown → **Menu** (no `.dropdown`
      wrapper or `.dropdown-toggle`).
    * `.btn-primary` → `btn-solid theme-primary`, and every variant moves
      to theme tokens.
    * Responsive prefixes become `md:`-style (`.navbar-expand-md` →
      `.md:navbar-expand`).
    * Utility, font-size and spacer-scale renames; form validation
      becomes `data-bs-validate`.
    * The JS is ESM-only, Popper is replaced by Floating UI, and
      lifecycle methods return promises.
    * Sass uses `@use` only, with renamed variables and functions.
  * Every WS14 and skin-migration task should use the
    `bootstrap-v5-v6-migration`, `bootstrap-vite`,
    `bootstrap-color-system` and `bootstrap-component` skills.
* **Impact on uPortal** (file counts in uPortal-webapp and
  uPortal-portlets):
  * `dropdown` 20, `modal` 15, `offcanvas` 7, `data-bs-` 15, `tooltip` 3,
    `btn-` 48, `form-control` 22.
  * 4 skin files use `@import`.
  * Adopters' custom skins (SCSS `@import`) and uPortal-start's
    `skinGenerate`/SCSS compile (#709) need to move to Sass modules.
* **Plan:**
  1. New UI work (WS14 Thymeleaf pages and web components) is written
     against Bootstrap 6 markup from day one, with the alpha version
     pinned and upgraded deliberately through beta to GA.
  2. Port the Respondr skin to Sass modules and put skin overrides in
     the `custom` layer.
  3. Migrate existing JSP/XSL markup (menu, dialog, drawer, Floating UI)
     as WS14 replaces those views. Whatever remains gets a focused
     markup PR.
  4. Bundled external portlets still emit Bootstrap 3/5 markup. Add a
     small compatibility stylesheet in its own cascade layer, so they
     keep rendering until each one is ported (MOD-D13). The visual smoke
     specs check this.
  5. Web components: the Bootstrap CSS doesn't reach into shadow DOM.
     Either style through Bootstrap 6 CSS custom properties (design
     tokens do cross shadow roots) plus a shared constructable
     stylesheet, or render simple components in light DOM. The choice is
     made in the WS14 foundation and covered by the Vitest browser-mode
     tests. **Chosen (2026-10-10):** shadow DOM, with one shared
     constructable stylesheet compiled from the Bootstrap 6 Sass modules
     the components use (tokens unprefixed on `:host`,
     `color-scheme: inherit`), so components keep their markup private
     and follow the page's light or dark mode. axe checks every state in
     the browser tests; it found the alpha's contrast failures
     (MOD-I132).
* **Status (2026-10-11):** the shared Bootstrap 6 sheet now also has the
  pagination, table, label and form-control parts, for Popular Portlets.
  Bootstrap 6 has no `.form-select`, and `select.form-control` takes its place.
* **Risks:**
  * Alpha API churn. Mitigation: pin it, and keep Bootstrap-specific
    markup in Thymeleaf fragments and a small set of Lit base classes.
  * Bootstrap 6 GA may land after uPortal 6.0. Fallback: release 6.0 on
    Bootstrap 5.3.x with the same layer structure and move to 6 in
    6.x, decided at the RC.

### MOD-D22: prefer the Spring approach for every migration

* **Decision (project owner):** when something has to be migrated or
  replaced, prefer the Spring-ecosystem way wherever one exists. Applied
  across the plan:

| Area | Today | Spring approach |
| --- | --- | --- |
| Caching | Ehcache 2 API in 58 files, spring-modules-cache | Spring Cache abstraction (`@Cacheable`/`@CacheEvict`, `CacheManager`); providers Caffeine, JCache/Infinispan, Redis/Valkey (MOD-Q10) |
| Sessions | Spring Session 1.3 (Redis, Jedis) | Spring Session 4.x (Lettuce; works with Valkey) |
| Built-in portlets | Spring Portlet MVC + Web Flow portlet integration classes | Spring MVC: `@Controller` + Thymeleaf for pages, `@RestController` + Jackson for the web components' APIs (MOD-D18/D19) |
| REST auth for web components | Custom JWT (jjwt, 10 files) | Spring Security OAuth2 Resource Server (JWT); uPortal keeps issuing the tokens |
| CAS integration | Jasig/Apereo cas-client filters wired by hand (8 files) | Evaluate `spring-security-cas` (re-added in Security 6.1) in P7 |
| HTTP clients | `RestTemplate` (9 files) on HttpClient 4 | `RestClient` (Spring 6.1+) on the JDK or HttpClient 5 request factory |
| Password hashing | jasypt MD5 / SHA-256 | Spring Security Crypto `DelegatingPasswordEncoder`, upgraded on login |
| Dates | Joda-Time (86 files) | `java.time`, using Spring's JSR-310 formatting and conversion |
| JSON views | json-lib (`net.sf.json`, 3 files) | Spring MVC's Jackson message converters |
| Scheduling | `task:scheduled` (2), `@Scheduled` (1), custom cluster lock | Spring `@Scheduled`/`TaskScheduler`; Spring Integration `JdbcLockRegistry` for cluster-wide locks, if replacing `JpaClusterLockDao` pays off |
| Retry | none or ad hoc | Spring Framework 7 core retry (`@Retryable`) |
| Bulk DB copy (MOD-D11) | plain JDBC (v0 in progress) | Spring JDBC; Spring Batch chunk steps (restartable, partitioned) in a standalone Spring Boot CLI module |
| Schema migrations after 6.0 | hbm2ddl | Open between Flyway and Liquibase (MOD-Q4). Spring Boot integrates both. |
| Configuration | 113 XML contexts | New code uses `@Configuration` Java config; XML is converted opportunistically when a context is touched |
| Observability | custom JMX/statistics (3 files) | Micrometer, via Spring's observation API (6.x) |
| Packaging | external Tomcat WAR | Spring Boot's `SpringBootServletInitializer` WAR stays the 6.x candidate (MOD-Q1). Only `uPortal-db-migrate` imports Boot's BOM (MOD-D28). The portal's versions stay in `gradle.properties`. |

* **Limits:** where no Spring option exists, or the Spring option would
  break adopters without benefit (the portlet container for third-party
  portlets, the XSLT rendering pipeline, Pluto), the plan keeps the
  existing choice. Each such exception is recorded in this log.

### MOD-D23: multi-database CI is live (MOD-D16 delivered)

* **uPortal `db-integration.yml`:** the JPA/DAO tests read their database
  from system properties, defaulting to HSQLDB. As first delivered, they ran
  on PostgreSQL 16, MariaDB 11.4 and MySQL 8.4 on every push, and on SQL
  Server 2022 and Oracle Free 23 nightly. All five were proven on push once
  (run 38061900729).
  * **Now (MOD-D25, MOD-D30):** since `36c35ecdf`, every push and pull
    request runs PostgreSQL 18, MySQL 9.7, MariaDB 12.3, SQL Server 2025
    and Oracle Free 23.26. The canaries run nightly. On workstream
    branches a push runs PostgreSQL 18 and MariaDB 12.3 (`4900748e3`), and
    a manual run adds MySQL, SQL Server and Oracle (`d66bdc5a5`). Run
    38095664677 (`247d76b87`) passed on all five.
* **uPortal-start `integration.yml`:** builds uPortal from source on the
  same branch, then runs the full Playwright suite (124 tests) on HSQLDB,
  PostgreSQL 16 and MariaDB 11.4, and the DB harness on all 7 vendors.
  Run 38061904020 was green apart from the known drift MOD-I83/I84.
  * **Now (MOD-D25, MOD-D30):** since uPortal-start `a811eb3b8`, the
    harness runs on HSQLDB 2.7.4, PostgreSQL 18, MySQL 9.7, MariaDB 12.3,
    SQL Server 2025 and Oracle Free 23.26. The Playwright suite runs on
    HSQLDB, PostgreSQL 18 and MariaDB 12.3 on every push, and on MySQL 9.7
    in the nightly set. Workstream branches run Playwright on HSQLDB, the
    harness and Playwright on PostgreSQL 18, and one G-migrate pair
    (`3ebe1a52b`). Run 38087260340 (`5cce78e2d`) passed every one of
    these jobs.
* **Harness changes:**
  * The baseline is picked from `uPortalVersion`.
  * Drift and failed specs are published as GitHub annotations, because
    artifacts can't be downloaded through the sandbox proxy.
  * CAS now follows the harness database.
* **Real bugs found:** MOD-I82 and MOD-I97 (product), MOD-I86 (tests).
* **Done (2026-10-10):** MOD-I82 to I85 are fixed, and both repos'
  workflows no longer carry `continue-on-error`, `known-failure` or
  `known-drift`. With drift fixed, the harness on Oracle ran the API
  specs for the first time and found MOD-I97.
  * uPortal 7ded7362d: CI 38072747439 and DB integration 38072747374
    (PostgreSQL, MariaDB, MySQL) green. DB integration 38068704548 green on
    all 5 vendors including SQL Server and Oracle (a one-off push run,
    then back to nightly). Workflow lint 38069434024 green.
  * uPortal-start 3695a5927: CI 38072765561 green. Integration
    38072765632 green: harness on all 7 vendors, Playwright on HSQLDB,
    PostgreSQL and MariaDB.

### MOD-D24: database version matrix covers oldest supported, latest, and next

* **Finding (2026-10-10, Docker Hub tags):** the current CI matrix tests
  mid-range versions (PostgreSQL 16, MySQL 8.4, MariaDB 10.6/11.4, SQL
  Server 2022, Oracle Free 23, HSQLDB 2.7.4). Latest available:
  * **PostgreSQL:** 18.6 is the latest major, and 19 is at beta4.
  * **MySQL:** 9.7.2 is the current LTS (`lts` tag). 26.7 is the newest
    Innovation release (`latest`), and 8.4 is the previous LTS.
  * **MariaDB:** 12.3 is the current LTS (`lts`), and 13.0 is the newest
    release (`latest`). 10.6 has passed its July 2026 end of life.
  * **SQL Server:** 2025.
  * **Oracle:** Free 23.26. Oracle 19c, still common on campuses, has no
    free container image; `gvenzl/oracle-xe:21` is the closest available
    older version.
* **Policy:**
  * Test the **oldest supported** and the **latest stable** version of
    each vendor on every push. Run a **next/canary** version nightly as
    allowed-to-fail, so breakage shows early.
  * The oldest supported version follows Hibernate 7.4's floors
    (MOD-I43) and vendor end-of-life dates.
* **Proposed matrix:**

| Vendor | Every push | Nightly |
| --- | --- | --- |
| PostgreSQL | 15 (floor; 14 reaches EOL Nov 2026) and 18 | 19 beta/rc (canary) |
| MySQL | 8.4 (LTS floor) and 9.7 (LTS) | 26.x Innovation (canary) |
| MariaDB | 10.11 (LTS floor, 10.6 is EOL) and 12.3 (LTS) | 13.x (canary) |
| SQL Server | 2022 and 2025 | 2019 |
| Oracle | Free 23.26 | XE 21 (older-engine proxy) |
| HSQLDB | 2.7.4 | none |

* **How it gets wired in:**
  * The `tests/db/vendors/*.properties` files gain the new versions.
  * Each new version needs a 5.17 baseline, recorded through the
    CI-annotation flow (MOD-D23).
  * uPortal `db-integration` and uPortal-start `integration` adopt the
    matrix, with images pinned by digest and Renovate updating digests
    and tags.
  * The copy-tool check (G-migrate) uses *old* versions as sources and
    *latest* versions as targets, which mirrors how adopters upgrade.
* **Status:** this is a proposed default; the project owner can adjust
  the floors. It gets implemented after the MOD-I82 to I84 fixes land, so
  workflow edits don't collide. (Those fixes were merged on 2026-10-10;
  MOD-D25 is now being implemented.)

### MOD-D25: old database versions are migration sources only, and 6.0 runs on and is tuned for current servers

This supersedes MOD-D24's runtime matrix.

* **Decision (project owner):** older database versions stay in the plan
  only as **upgrade sources** for the copy tool (MOD-D11). 5.17
  deployments run on them, and the tool reads from them. uPortal 6.0
  itself targets and is tuned for **current servers**.
* **6.0 runtime matrix, every push:**

| Vendor | Version |
| --- | --- |
| PostgreSQL | 18 |
| MySQL | 9.7 LTS |
| MariaDB | 12.3 LTS |
| SQL Server | 2025 |
| Oracle | Free 23.26 |
| HSQLDB | 2.7.4 (dev only) |

  The versions in this table are also the minimum versions for 6.0. The
  project owner ruled on 2026-10-11 that they are hard minimums: 6.0
  supports these versions and newer, and its code and configuration carry
  no workarounds for older servers. uPortal does not check the server
  version or refuse to start on an older server; it only needs a newer
  server where it uses a feature the older one lacks. Nightly canaries,
  allowed to fail, run PostgreSQL 19, MySQL 26.x Innovation and MariaDB
  13.x.
* **Migration-source matrix** (G-migrate and the 5.17 harness baselines;
  5.17 code on old servers):

| Vendor | Source versions |
| --- | --- |
| PostgreSQL | 14, 15, 16 |
| MySQL | 8.0, 8.4 |
| MariaDB | 10.6, 10.11, 11.4 |
| SQL Server | 2019, 2022 |
| Oracle | XE 21, as the closest freely available stand-in for 19c |
| HSQLDB | 2.5.1, 2.7.4 |

  The copy tool must read every source and write every 6.0 target,
  including cross-vendor pairs.
* **Tune 6.0 for newer servers** (feeds the 6.0 schema, MOD-D11, and the
  index audit, MOD-D12):
  * **Native JSON columns** for JSON stored as text today (the
    `JacksonType` and `StatisticsJacksonType` columns, event data):
    `jsonb` on PostgreSQL, `JSON` on MySQL/MariaDB, native `json` on SQL
    Server 2025, `JSON` on Oracle 23. Mapped with Hibernate 7
    `@JdbcTypeCode(SqlTypes.JSON)`.
  * **Native types:** the `BOOLEAN` type on Oracle 23; UUID types (`uuid`,
    `uniqueidentifier`, MariaDB `UUID`) for UUID ids, considering
    time-ordered UUIDv7 (PostgreSQL 18 `uuidv7()`) for insert locality.
  * **Time partitioning for high-volume analytics:** raw events, event
    sessions and aggregations partitioned by time, using PostgreSQL
    declarative partitioning, MySQL/MariaDB RANGE partitions, SQL Server
    partition schemes and Oracle interval partitioning. Purges then
    become partition drops instead of multi-million-row DELETEs. Test it
    at large-campus scale (MOD-Q7).
  * **Index features:** BRIN on PostgreSQL time columns, covering
    `INCLUDE` indexes on PostgreSQL and SQL Server, decided by the
    G-index workload.
  * **Exact dialect versions:** configure Hibernate with the actual
    server version, so it uses the newest SQL features.
* **Correction to MOD-D11:** "native sequences everywhere" can't apply
  to **MySQL**, which still has no sequences (MariaDB has them since
  10.3). The 6.0 MySQL options are:
  * (a) keep table-backed generators, which the copy tool positions;
  * (b) IDENTITY / AUTO_INCREMENT, which turns off Hibernate's JDBC batch
    inserts for those entities.

  The default is (a), unless the G-index workload shows (b) is better.
  Every other vendor uses native sequences.
* **Status (2026-10-10): implemented.**
  * **uPortal `db-integration.yml`:** every push runs the JPA/DAO tests on
    the five runtime servers. SQL Server and Oracle moved from nightly to
    push: in run 38068704548 their jobs took 5.3 and 5.4 min, against
    4.3 to 5.0 for the others. A separate nightly `db-canary` job runs
    PostgreSQL 19 beta 4, MySQL 26.7 and MariaDB 13.0; its entries set
    `canary: true`, which drives `continue-on-error`, the only
    allowed failure in either repo. Failed tests are annotated with their
    causes.
  * **uPortal-start `integration.yml`:** every push runs the harness
    (G-db) on the six runtime databases and the whole Playwright suite on
    PostgreSQL 18 and MariaDB 12.3. The nightly set adds MySQL 9.7. The
    scripts start every database from the digest-pinned image in its
    vendor file.
    * New 5.17 baselines for PostgreSQL 18.6, MySQL 9.7.2, MariaDB 12.3.3
      and SQL Server 2025, recorded in run 38078328181 and read back from
      its annotations (`tests/db/fetch-ci-snapshot.sh`). Apart from their
      version headers they equal the PostgreSQL 16, MySQL 8.4, MariaDB
      11.4 and SQL Server 2022 baselines line for line, dialects included.
      Oracle Free 23.26 and HSQLDB 2.7.4 already had baselines. No
      existing baseline changed, and `dbRecord` now refuses to overwrite
      one without `-PdbRecordReplace`.
  * **G-migrate** (`tests/db/migrate.sh`): the source is filled by
    `dataInit` on the old server plus a portal start with the API specs;
    the target gets `dataInit` and one start (MOD-I92); then `dbMigrate`
    must exit 0. `tests/db/migrate/matrix.json` and `matrix.mjs` give the
    sets and check their coverage.
    * Per push: 6 pairs, including MariaDB 11.4 → PostgreSQL 18 and
      PostgreSQL 15 → MariaDB 12.3 across vendors. The PostgreSQL 15 and
      PostgreSQL 16 pairs run the whole Playwright suite on the migrated
      portal afterwards.
    * Nightly: all 36 (source vendor, target vendor) pairs. The set reads
      each source version at least once and writes each target 6 times.
      Playwright runs once per target.
    * HSQLDB 2.5.1 stays a source: uPortal-start's own server runs at
      2.5.1 on its own port and directory (new `-PhsqlDatabaseDir`), so
      2.7.4 never opens, and converts, the files.
  * **Images:** every database image is pinned as `name:tag@sha256`, with
    tags and digests checked against Docker Hub and MCR
    (`gvenzl/oracle-free:23.26` does not exist; `23.26.3-slim` does).
    Renovate regex managers read workflow matrices and vendor files and
    update digests and patch versions only. A dry run proposed exactly
    those.
  * **Proof:**
    * uPortal 4c28a7f81: DB integration 38084658479 (5 runtime servers)
      and CI 38084658432 green. The canaries ran on push once in run
      38075062798 (07d9d4edb, reverted by f26640b22), and all three
      passed.
    * uPortal-start: the nightly sets ran on push once (7d81ec108,
      reverted by 4b667662d). Run 38080746162 passed 29 of 36 pairs; the
      7 failures were MOD-I108 and MOD-I109. After the fixes, run
      38087260340 (5cce78e2d) passed all 48 jobs. Besides the 36 pairs,
      it ran the harness on the six runtime databases and Playwright on
      HSQLDB, PostgreSQL 18, MariaDB 12.3 and MySQL 9.7. It also ran Playwright on a
      migrated SQL Server 2025 portal (from Oracle XE 21). The earlier
      run 38084663287 failed only that pair: its SQL Server container
      never accepted a connection. SQL Server is now capped at 2 GB
      (94287fd6b), and a failed pair reports its containers.
    * Final heads, per push, with the light profile in place (uPortal
      4900748e3, uPortal-start 11034ab9c): uPortal 247d76b87 DB
      integration 38095664677 (all 5 runtime servers) and CI 38095664624
      green. uPortal-start dde58e2c0 Integration 38095696299 and CI
      38095696297 green.
  * **Light CI profile (MOD-D30):** a workstream branch runs DB
    integration on PostgreSQL 18 and MariaDB 12.3 (2 jobs instead of 5).
    The integration workflow's light profile runs 6 jobs instead of 17:
    the build, Playwright on HSQLDB, the harness and Playwright on
    PostgreSQL 18, and MariaDB 11.4 → PostgreSQL 18. The integration
    branch keeps 5 and 17 jobs, and the schedule 8 and 48.
  * **Findings:** MOD-I99 (product), MOD-I107 (uPortal-start), MOD-I108
    (uPortal-start), MOD-I109 (copy tool), MOD-I110 (CI tooling). One
    flake: 8 Announcements specs failed once on PostgreSQL 16 (run
    38078328181, attempt 1) and passed on the re-run.
  * **Left:** both sides of a G-migrate pair are created by the same
    build (5.17.10-SNAPSHOT from source). Once the 6.0 schema is merged, the
    source must come from a released 5.17 (`-PuPortalVersion`). SQL
    Server and Oracle have no full Playwright run in CI.

### MOD-D26: P3-1 merged, with Spring Portlet MVC and Web Flow's portlet integration classes vendored

* **Commits** (merge `a5c27ca20`):
  * `65a04d252`: uPortal classes move out of Spring's packages (MOD-I12).
  * `1eaa654d4`: new module `uPortal-spring-portlet`. Vendored code
    lives in `src/vendored` (Spring formatting and Apache-2.0 headers,
    skipped by Spotless), and uPortal's two DispatcherPortlet subclasses
    in `src/main`.
  * `272a417fb`: switches uPortal's portlets to it. BREAKING:
    `org.springframework.` → `org.apereo.portal.spring.`; the full rename
    map is in `docs/UPGRADING-6.0.md`, and NOTICE credits Spring.
* **What was vendored:** 69 classes, 12,462 lines, chosen with jdeps
  starting from every reference in uPortal's code and config. All 81
  vendored files are byte-identical to upstream apart from the package
  rename, and 15 unused Portlet MVC classes were left out.
  spring-webmvc-portlet is gone from all 244 resolved configurations;
  the WAR differs by exactly one jar.
* **Required checks:**
  * Unit tests: 1069 run, 0 failed (10 new).
  * Playwright, two runs: only the two sandbox web-proxy tests fail. All
    admin specs (Web Flow), portlet-options and per-role specs pass.
  * All 37 portlets render as before (`render_portlets.py`), and the
    logs are unchanged.
* **P4-1 (Spring 5.3) needs, measured by compiling against Spring 5.3.34
  / Web Flow 2.5.1 (37 errors in 6 files):**
  * vendor `ViewRendererServlet` and update `web.xml`;
  * vendor `HandlerMethodInvoker`, `HandlerMethodResolver` and
    `HandlerMethodInvocationException` (they compile unchanged on 5.3);
  * port PortletMVC4Spring's `PortletSessionScope` to replace
    `SCOPE_GLOBAL_SESSION`;
  * delete the dead servlet `AnnotationMethodHandlerAdapter` bean in
    `PortletMarketplace-portlet.xml`.
* **PortletMVC4Spring 5.3.4 vs the vendored code:** 59 of 69 classes
  differ only in formatting. The changes to port are `PortletSessionScope`,
  null-filtering of action-exception parameters, config-location
  tokenizing, and resource-phase multipart. Portlet 3.0-only APIs appear
  only in classes we didn't vendor.

### MOD-D27: static analysis as a required CI check (SpotBugs ratchet plus NullAway with JSpecify)

* **Finding:**
  * SpotBugs 4.10.4 with FindSecBugs is applied, but only runs when a
    SpotBugs task is named explicitly, with `ignoreFailures = true`, so it
    never runs in CI.
  * Error Prone 2.50.0 runs on every compile, but 4 ERROR-level checks
    are disabled, including the security check `BanJNDI`.
  * The codebase has **zero** nullness annotations.
* **Decision:**
  1. **SpotBugs + FindSecBugs as a ratchet in CI.** Record today's
     findings in a committed exclusion baseline, and fail the build on
     any NEW finding. Focus on CORRECTNESS (including the `NP_*` null
     dereference detectors), MT_CORRECTNESS (inconsistent
     synchronisation, races), SECURITY, and BAD_PRACTICE. Shrink the
     baseline over time.
  2. **NullAway (an Error Prone plugin) in JSpecify mode** with
     `OnlyNullMarked`. Adopt it package by package with `@NullMarked`,
     starting with new code (WS14 controllers and services, the copy
     tool) and the hot spots (portlet rendering, preferences, security,
     where MOD-I90's NPE lives). This follows Spring Framework 7, which
     annotates its APIs with JSpecify and builds with NullAway (MOD-D22),
     so after P7 NullAway also understands Spring's nullness.
  3. **Re-enable the disabled Error Prone checks** (`BanJNDI`,
     `BoxedPrimitiveEquality`, `DoubleBraceInitialization`,
     `SelfAssertion`) by fixing their findings, one PR per check.
* **Limits:** static analysis flags missing null checks, but races like
  MOD-I90 (a session swapped mid-render) also need a code fix and a
  regression test. SpotBugs' MT detectors catch only some of them.
* **Status (2026-10-10): delivered.** Commits 5615a7973 (SpotBugs ratchet),
  e395b1ccb (NullAway), 75af908cf (MOD-I90 fix), ff040e1c1
  (DoubleBraceInitialization re-enabled) and c68c04509 (baselines). CI
  run 38081288582 is green on all 8 legs plus the new Static analysis
  job.
  * SpotBugs runs in its own JDK 21 CI job (effort max, threshold
    medium), not in `build`. Per-module baselines are in
    `config/spotbugs/baseline/`, and `./gradlew spotbugsBaseline`
    regenerates them. A planted null dereference failed the check.
  * The baseline holds 1051 findings in 43 modules: STYLE 421, SECURITY
    306, BAD_PRACTICE 211, MT_CORRECTNESS 52, PERFORMANCE 43, CORRECTNESS
    18. About 40 of the 48 NP-on-return-value findings are callers of the
    now-`@Nullable` `getPerson()`/`getSecurityContext()`.
  * NullAway runs at error level on `@NullMarked` packages:
    `security.oauth`, `security.firewall` and `portlet.session`.
  * MOD-I90 is fixed: a missing person or security context counts as a
    guest. The same null was also fixed in
    `CachedPasswordUserInfoService`.
  * Still disabled: BanJNDI (5 findings), SelfAssertion (3, tests) and
    BoxedPrimitiveEquality (2).
  * Real bugs found by SpotBugs: MOD-I100 to I103 and MOD-I105, each
    fixed with a regression test that fails on the old code (8dcab6efd,
    20b19918e, 5ab591f23, 044e79e0f, f90ebac9e). d9774f02d drops their 7
    entries from the baselines.
  * Fixed in the same series, but not found by SpotBugs: MOD-I104, found
    while tracing MOD-I90 (f213dcad5; its test also passes on the old
    code, since the race can't be forced), and MOD-I106, a build fix for
    the webapp's npm install (bddc4f315).

### MOD-D28: copy tool v0 merged (MOD-D11, 5.17 → 5.17 across vendors)

* **Commits:** uPortal `1abff7f67` (merge `179e11d66`) and uPortal-start
  `55a2df094` (merge `d3b98e271`). The uPortal-start branch's CAS fix
  (`596bab6fb`) duplicated `36ed5df1d`, so the integration version was
  kept.
* **Shape (MOD-D22):** subproject `uPortal-db-migrate`, a standalone
  Spring Boot 4.1.1 CLI.
  * Spring Batch 6.0.5 + Spring JDBC + HikariCP; Boot's BOM; compiled
    with `--release 21` (this module only); no other uPortal modules on
    its classpath.
  * Executable jar, with JDBC drivers supplied externally.
  * uPortal-start runs it as `./gradlew dbMigrate -PsourceDbVendor=…
    -PtargetDbVendor=…`.
  * Exit codes: 0 = copied and verified, 1 = failure, 2 = plan error
    (nothing written).
* **Design:**
  * Tables load in FK-level order with constraints left on; each level
    runs one partitioned Batch step per table, in parallel. Cycles are
    broken at nullable FKs with a second pass.
  * Batch metadata is kept in in-memory H2.
  * PostgreSQL OID LOBs are read with `lo_get` and written with
    `lo_from_bytea`. Missing LOBs fail the plan before anything is
    written.
  * Timestamps are copied without a zone, so they don't shift (tested
    in America/New_York).
  * The 49 generators come from a build-time annotation scan. Each is
    positioned at ≥ max(id) + allocationSize, and never below its source
    value. MySQL uses one-row tables.
  * Verification: per-table row count plus an order-independent hash of
    normalised rows, then the generator positions.
* **Demos (old → new):**
  * PostgreSQL 16 → MariaDB 12.3 (14,619 rows), MariaDB 11.4 → PostgreSQL
    18 (24,853 rows) and HSQLDB 2.7.4 → PostgreSQL 18 (9,765 rows), all
    verified.
  * Playwright on the migrated portals: everything passed except the
    sandbox web-proxy tests (2 flaky).
  * Post-migration inserts didn't hit duplicate keys.
  * 1M raw events with LOBs, PostgreSQL 16 → MariaDB 12.3: 148.5 s
    (6.7k rows/s), verified in 108.6 s, peak heap 94 MiB.
  * 61 unit tests, plus a Testcontainers chain PostgreSQL 16 → MariaDB
    12.3 → PostgreSQL 18 that includes a partitioned events table.
* **Ready for 6.0:** the rule SPI can express JSON text → native JSON,
  UUID types, zone-aware timestamps and renamed sequences, and loading a
  partitioned PostgreSQL table through its parent works.
* **Still to build:** a 6.0 generator profile; table split/merge;
  restartable runs.
* **SQL Server and Oracle in CI (G-migrate matrix, MOD-D25): done in
  uPortal-start.**
  * uPortal-start's `integration.yml` runs G-migrate from
    `tests/db/migrate/matrix.json` (`8d4c48acb`). Each integration-branch
    push runs six pairs, SQL Server 2022 → 2025 and Oracle XE 21 → Free
    23.26 among them. The nightly set has 36 pairs.
  * Run 38087260340 (uPortal-start `5cce78e2d`, the nightly set run once
    on push) passed all 36 pairs, including every pair with SQL Server or
    Oracle as source or target.
  * uPortal's `db-migrate.yml` (`6a014728c`) runs the copy tool's
    integration tests on PostgreSQL, MariaDB and MySQL on every push. Its
    SQL Server and Oracle legs run nightly or by hand and haven't run yet
    (run 38097849648 ran the push job only).
  * Neither fork's `master` has these workflows. GitHub fires a schedule
    only on the default branch, and none has run. The nightly sets run on
    the fork only when started by hand.
* **CI after the merges:** uPortal CI and DB integration are green from
  7ded7362d (runs 38072747439, 38072747374), and uPortal-start CI and
  Integration from 3695a5927 (38072765561, 38072765632). The merge commit
  itself (179e11d66) had one red Windows job, caused by a Maven Central
  403 (MOD-I98), not by the merge.

### MOD-D29: test expansion that uses 5.17's output as the reference

* **Status (2026-10-10):** approved by the project owner ("Please do
  improve the tests to give more confidence in the migration"). Items 3,
  7 and the ArchUnit rules (uPortal), and items 1, 4, 5 and the
  flaky-test check (uPortal-start) are in progress. Items 2 and 8, the
  copy-tool strength tests, and item 9 with the non-functional checks
  are queued until memory frees up. P2 (Hibernate 5.2) merges only after
  it passes the new goldens unchanged, or with each difference explained
  here.
* **Status (2026-10-11, WS14, item 6 for Favorites):** uPortal-start's
  `favorites.spec.ts` keeps its four Options-menu tests unchanged against
  the Web Component channel and adds four for `<up-favorites>` (list,
  unfavorite, reorder, refusal without the CSRF token).
  `web-component-channel.spec.ts` adds three for the channel type. Two
  local full-suite runs on HSQLDB against uPortal from source passed all
  of them; the only failures were the two sandbox web-proxy tests and,
  in one run, a portlet-list test that times out under load. On
  uPortal-start 4bddf44a7 both CI 38104005708 and Integration 38104005683
  are green. Integration ran Playwright on HSQLDB, PostgreSQL 18 and
  MariaDB 12.3, and the harness on all six 6.0 servers found both
  intended changes. uPortal CI 38104024957 failed on Windows
  because `.ts` files were checked out with CRLF. CI 38105388258 on the
  fix (95493437d) passed on every leg.
* **Status of items 3 and 7 and the ArchUnit rules (2026-10-11):**
  delivered as uPortal-webapp tests. They run on HSQLDB in
  `:uPortal-webapp:test` and on the five databases of `db-integration.yml`
  through the existing `uportal.test.db.*` properties. The goldens under
  `uPortal-webapp/src/test/resources/golden` were recorded on HSQLDB with
  Hibernate 4.3, Spring 4.3 and Joda-Time. `-Duportal.golden.record=true`
  re-records them, on HSQLDB only. CI never sets it. Each vendor
  difference is a documented rule in `VendorDifferences` or
  `QueryVendorDifferences` that maps the expected value. No test is
  skipped on any database.
  * `EntityRoundTripGoldenTest`: all 61 entity types of the PortalDb,
    RawEventsDb and AggrEventsDb units (2 abstract types are covered by
    their subclasses), in four variants: maximum lengths and values,
    minimum and empty values, multi-byte text with emoji and RTL scripts
    plus instants on the New York and London DST changes, and nulls. Each
    entity is reloaded in a new persistence context and compared field by
    field. The stored rows are compared too, so the `_` prefix that 4.3
    writes on the keys of the four `nullSafeString` maps is pinned
    (MOD-I120). Runs under the JVM zones UTC and America/New_York.
    Lists with `@OrderBy` are compared as multisets and checked to be
    sorted by their key: 5.17 never guaranteed the order among equal
    keys, and Oracle returns those ties in another order than HSQLDB.
  * `DaoQueryGoldenTest`: 45 query methods of 17 PortalDb DAOs on a fixed
    data set, with result classes, order, nulls and exceptions.
  * `AggregationGoldenTest`: 462 generated raw events of 10 types (logins
    and logouts, page renders, portlet executions, layout changes) in
    three windows that cross the November and March DST changes, a month
    end and the year end, aggregated by the real pipeline in both zones.
    It pins the 1,153 (UTC) and 1,131 (New York) aggregation, event
    session and status rows, and the read-side DAO queries.
  * `MigrationFreezeRulesTest` (ArchUnit 1.5.1, test scope of
    uPortal-webapp): a new use of `org.joda.time`, Ehcache 2, the legacy
    Hibernate `Criteria` API, or `org.hibernate.Session` outside the DAO
    packages fails. The existing uses are frozen in
    `src/test/resources/archunit_store`. The store also holds 12 uses
    that the java.time and Spring cache batches added: 11 in
    `JodaTimeConversions`, which converts between Joda-Time and java.time
    until the JPA mappings move (P2, P3-5), and 1 in the Ehcache 2
    listener `InsufficientSizeCacheEventListener`, which goes with JCache
    (P4-3).
  * Findings: MOD-I140 to MOD-I144.
  * Runs: the manual DB integration run 38109522840 on the topic branch
    `ccr-43ba0785-hzlrj5-goldens` passed on all five databases and the
    three canaries, and CI 38109515481 passed. The earlier topic runs
    38097192745, 38103140369 and 38107283955 found the MySQL bag order,
    the SQL Server best-fit characters in values, keys and ids, and the
    Oracle findings above. The commits handle each of them.
  * All goldens passed unchanged after the java.time and Spring cache
    batches; only the aggregation test context needed a Spring
    CacheManager.

* **Status (2026-10-11, copy-tool strength tests):** in
  `uPortal-db-migrate`, described in
  `docs/developer/other/DB_COPY_TOOL_TESTING.md`. jqwik properties check
  the load order, the conversions against the verification, the table
  hash and the generator formula. Integration tests copy random values of
  every column type between each pair of PostgreSQL 18, MariaDB 12.3 and
  MySQL 9.7 (SQL Server 2025 and Oracle Free 23.26 nightly), take ids
  from the copied generators, and inject faults: lost target, corrupted
  rows, plans the target can't take. They found MOD-I160 to MOD-I164 and
  MOD-I166, MOD-I167 and MOD-I169, each fixed with a test that failed
  before the fix, and MOD-I109 on their own. MOD-I165 and MOD-I168 record
  limits of the tests. PIT, opt-in and nightly: the copy tool's core went
  from 55 % to 65 % of mutants killed (94 % of the mutants some test
  covers), and `JpaClusterLockDao` from 58 % to 75 %. The owner kept jqwik
  after its notice to AI agents. Its output is filtered (MOD-I179). CI: DB
  copy tool push runs 38097849648 and 38106385464; every job, the SQL
  Server and Oracle legs and PIT included, passed in run 38111315873
  (8a214d35a), started by hand.
* **Status (2026-10-11, items 1, 4, 5 and the flaky-test check):**
  landed on uPortal-start (f7a29cdf1 to 42a0b1c15), described in
  `docs/migration-equivalence.md`. `tests/db/equivalence.sh` has uPortal
  5.17.9 write the quickstart data and a fixture of edge values, and
  requires the build under test to export exactly what 5.17.9 exported,
  in place or after a `dbMigrate` copy. The reference was recorded by
  5.17.9 on HSQLDB; MySQL and MariaDB differ from it by a recorded diff
  (whole seconds, MOD-I95). A seeded MOD-I120 fault (`'_' || ATTR_NAME`
  in `UP_SS_USER_PREF_LAY_ATTR_VAL`) changed 12 of 271 exported files.
  `pluto-testsuite.spec.ts` runs the 42 tests of Apache Pluto's test
  suite by name, and `portlet-modes.spec.ts` renders the 94 bundled
  portlets in every declared mode and both window states. CI fails on
  flaky tests, and `global-setup.ts` logs each test user in once.
  Findings: MOD-I150 to MOD-I159; four fixed in uPortal (d20564691,
  104858ea0, b1c8ec22e, 3e4977d18), and MOD-I78 and MOD-I91 fixed in
  uPortal-start. Runs: on the topic branch at the merged state,
  Integration 38116679825 (Playwright on HSQLDB and PostgreSQL 18 with
  local login, and the CAS job) and Migration equivalence 38116679805
  (in place on PostgreSQL 18, MariaDB 11.4 copied to PostgreSQL 18)
  passed; the first integration push runs are 38119552320 and
  38119552312, and the nightly set runs as 38119582423.
* **Gap:** today's suites (124 Playwright tests in 24 specs, 244 unit-test
  classes, the DB harness on 7 databases, copy-tool row hashes) show the
  portal still works on the paths they click. They miss silent changes:
  values read back differently, JSON formats, routes, security defaults,
  analytics buckets. The harness compares schema and row counts, not
  values. Playwright runs Chromium only, at one desktop size, with
  `retries: 2`, which hides flaky tests.
* **Principle:** record what 5.17 does once, keep the recordings as
  fixtures, and require every phase to match them or log why a
  difference is intended.
* **Old vs new:**
  1. *Data equivalence:* `dataExport` of every entity type on 5.17,
     upgrade (in place and through the copy tool), `dataExport` with
     the new code, then diff the normalised XML. Needs MOD-I78 fixed or
     excluded.
  2. *HTTP differential replay:* record the requests made by Playwright
     and by an API crawl against 5.17, replay them against each phase,
     and diff status, redirects, headers, cookie attributes, normalised
     JSON and HTML. Dump the handler mappings so every route is
     exercised. Catches Spring 6 path matching, Jackson 3 defaults and
     Tomcat 11 behaviour.
  3. *Analytics equivalence:* one generated raw-event stream (crossing
     DST, month and year ends, several time zones) through 5.17 and the
     new build, then compare the aggregation tables.
* **Coverage:**
  4. *Portlet conformance after the WAR transform:* run the
     already-deployed Pluto JSR-286 test suite (`overlays/pluto-testsuite`,
     test-portlet-1/2) and require PASS, both now and on the transformed
     WAR on Tomcat 11.
  5. Smoke every bundled portlet in every mode and window state.
  6. *Characterisation specs* for each WS14 portlet and flow before it
     is replaced. The replacement passes the same spec.
  7. *Entity round-trip* with edge values on every vendor, plus
     characterisation of HQL/Criteria results through Hibernate 5.2 →
     7.4.
  8. *Security matrix* (role × route → status), legacy password hashes,
     CSRF, and a header snapshot.
  9. *Two-node cluster:* jobs run once, cache invalidation propagates,
     and the lock recovers when a node fails.
* **Strength and non-functional:**
  * Query-count and latency budgets, and a nightly campus-scale load
    test.
  * PIT mutation testing and copy-tool fault injection.
  * jqwik property tests for the copy tool.
  * Firefox, WebKit and phone viewports, with axe and visual
    snapshots.
  * ArchUnit end-state rules, and japicmp on the extension APIs.
  * An anonymised production database, plus a large-campus data
    generator.
* **Order:** 1, 2 and 4 first. They reuse existing tools, and P2
  (Hibernate 5.2) should merge only after it passes 1 and 7. Then 7, 8 and 9. Run a
  small set of vendor pairs per push and the rest nightly. For the
  G-portal check, run with `retries: 0` or count retried tests as
  failures.

### MOD-D30: divide work by resource use, with workstream CI branches and cloud sessions

* **Finding:** the one 16 GB prototype machine was the bottleneck.
  * 7 Gradle daemons held 8.2 GB. The project's
    `-XX:MaxHeapSize=32g` (from #2960) overrides its own `-Xmx2048M`,
    and idle daemons lived for 3 hours.
  * Portal and multi-database runs had no machine-wide limit.
  * Every agent pushed to the one integration branch, so unfinished
    work turned CI red for everyone: SpotBugs twice, DB integration
    three times.
  * Tasks were phase-sized. The P2 agent has run for about 11 hours.
* **Changes on the machine (environment only, not committed):**
  * `~/.gradle/gradle.properties` caps daemons at a 2 GB heap, G1
    periodic GC, a 15-minute idle timeout and 2 workers. Stopping the
    idle old daemons raised available memory from 2.0 to 6.9 GB.
  * A machine-wide `portal-slot.sh` allows at most two portal or
    multi-database runs at once.
* **Decisions (project owner, 2026-10-10):**
  * Workstreams validate on their own branches,
    `ccr-43ba0785-hzlrj5-<topic>`, in both forks. The integrator merges
    only green work and deletes merged branches.
  * Up to three cloud sessions, each on its own machine, take the
    portal-heavy workstreams.
* **Working rules:** these are recorded in WORKSTREAMS.md.
  * Split work by resource use. Light tasks (edit, compile, one module's
    tests) run in parallel; heavy tasks go through the slots, to cloud
    sessions, or to CI.
  * One upstream PR-sized task of about 1 to 3 hours each, ending with a
    handoff note.
  * Workstreams propose log entries with placeholder IDs; the integrator
    assigns the numbers.
* **Upstream note:** the `MaxHeapSize=32g` override should be raised
  upstream. It makes `-Xmx2048M` meaningless on developer machines.
* **Update (21:25 UTC):** after a usage reset the owner said to go full
  speed ("go ham"), so the cloud cap rose to six. There are six sessions running.
  * HTTP replay and security matrix (`-http-replay`).
  * Cluster, browsers, accessibility and budgets (`-cluster`).
  * P3-2 Pluto in-tree (`-pluto`).
  * P4 preparation on Spring 4.3 (`-spring53-prep`).
  * Overlay fixes for the Tomcat 11 blockers and the removed-API scanner
    (`-overlays`).
  * Local login default with CAS opt-in (`-local-login`).
* **Update (22:15 UTC): the bottleneck moved to GitHub Actions.** 24 runs
  were queued with only 3 jobs running. Each workstream push started 20 to 40
  jobs (the full OS/JDK matrix, every database, full Playwright).
  * **Decision (owner):** workstream branches
    (`ccr-43ba0785-hzlrj5-<topic>`) run a light profile, and a newer push
    cancels the older run.
  * master, pull requests and the integration branch keep the full
    matrices, so every merge is still checked in full. Heavier sets run
    nightly or on dispatch.
  * CI.yml has it in both repos (uPortal 87e0b98a5, uPortal-start
    06cc883f0): one Linux leg plus static analysis, and on uPortal-start
    no released-uPortal Playwright run, since Integration covers it.
  * The DB-matrix workstream applies it to `db-integration.yml`,
    `integration.yml` and `db-harness.yml`. Every new workflow follows
    the same rule.
  * How it works: the branch test is
    `startsWith(github.ref_name, 'ccr-43ba0785-hzlrj5-')`, and the
    matrices switch with an inline `fromJSON(cond && light || full)`,
    because `env` isn't available in `strategy`. Prototype only, like
    the `ccr-*` trigger (MOD-I74).
* **Shared egress limits in the cloud sessions:** Maven Central (429)
  and Docker Hub pull limits, and jitpack.io is policy-blocked
  (MOD-I51).
  * Each session uses Google's Central mirror and Docker Hub mirror
    (`mirror.gcr.io`), and installs the jitpack-only
    `google-visualization-java` jar from the 5.17.9 uPortal WAR, checked
    by SHA-256. These steps aren't committed.
  * The proper MOD-I51 fix, removing the jitpack dependency, is queued.
* **Maven Central mirror (owner decision, 22:58 UTC):** one cloud
  session's permission check refused the local-only Google mirror init
  script as a "package registry bypass", and the session correctly did
  not work around it. Asked whether to continue, the owner chose to allow
  it: workers may point Central lookups at Google's public, byte-identical
  mirror (`maven-central.storage-download.googleapis.com`) to get past
  Central's 429s. It is never committed. Where a session's permission
  system still refuses, that session validates through its topic
  branch's GitHub CI instead.

### MOD-D31: Lit components model their state explicitly with XState

* **Decision (project owner, 2026-10-10):** WS14's Lit web components
  model their UI state as state machines in XState v5.
* **How:**
  * A small Lit `ReactiveController` adapter in uPortal-webcomponents.
    It starts the actor when the component connects, subscribes through
    a selector, calls `requestUpdate()` only when the selected value
    changes, and stops the actor when the component disconnects.
  * There is no official `@xstate/lit`; npm returns 404 (checked
    2026-10-10).
  * Machines are pure modules built with `setup(...).createMachine(...)`.
    Side effects such as REST calls are `fromPromise` actors declared in
    `setup`, so tests can replace them.
  * Templates render from `matches()` and `hasTag()` rather than from
    boolean properties added ad hoc.
  * Any component with more than trivial state uses a machine, including
    every portlet conversion that follows.
* **Testing:**
  * Pure machine tests in Vitest.
  * Model-based tests with `@xstate/graph`: shortest and simple paths
    drive the real component in Vitest browser mode through every
    reachable state.
  * The existing per-file coverage thresholds still apply.
* **Versions:** `xstate` 5.33.2 and `@xstate/graph` 3.0.4 (peer
  dependency `xstate` ^5.19.4), pinned and updated by Renovate. The build
  puts XState in one shared chunk, loaded once for all components.
* **Alternatives considered:**
  * Robot3 with lit-robot: smaller (robot3 1.4.0, lit-robot 3.0.1), but a
    second state vocabulary next to XState.
  * `@xstate/store` 4.3: event-driven stores, not statecharts.
  * Plain Lit reactive properties: states are implicit and can't be tested
    as a model.
  * Lit's template compiler (`@lit-labs/compiler` 1.1.2) stays out; it is
    still a Labs prototype.
* **Clean integration (owner: "it should be able to integrate cleanly").**
  The adapter's acceptance criteria, each covered by a test:
  * Lit's public `ReactiveController` API only, used by composition: no
    base class, mixin or patching.
  * Types inferred from the machine, so components need no `any` or
    casts and an unknown event is a type error.
  * Moving an element in the DOM keeps its state: the persisted snapshot
    is restored on reconnect. In-flight invocations are defined and
    tested. There are no updates after disconnect and no leaks.
  * Host properties set the actor's input at first connect, and later
    changes become explicit events. Machine `emit`s become DOM
    `CustomEvent`s.
  * A selector plus equality check, so `requestUpdate()` runs only on
    real changes.
  * Generic: no uPortal code, only `lit` and `xstate` as dependencies,
    so it can be published on its own or proposed upstream later.
* **Also rejected:** the community `xstate-lit` 2.0.5. It was last
  published in January 2024 and doesn't list a repository or licence.
* **Status:** the WS14 foundation agent adds the adapter, converts
  `<up-favorites>` and adds the model-based tests before its merge.

### MOD-D32: Conventional Commits are checked in CI, and history is linear

* **Context (project owner):** "We use conventional commits on uportal."
  An audit of the integration branches since `master` found:
  * all 181 non-merge commits had valid types and scopes;
  * 13 subjects exceeded AGENTS.md's 72-character limit, mostly because
    `(MOD-I…)` references went in the subject;
  * there were 21 git merge commits ("Merge branch 'wip-…' into ccr-…");
  * one unpushed `wip:` commit sat in an agent's worktree.
* **Changes:**
  * `.github/scripts/check-commit-messages.sh`, in both repos, checks
    every non-merge commit a push or pull request adds:
    `type(scope)!: description`, a lowercase description, no trailing
    period, at most 72 characters. A Commit messages job in CI runs it
    (uPortal 8dee16c72, uPortal-start 12fe42e97), and AGENTS.md lists
    the command.
  * Commits older than the script aren't checked, and pushed history is
    not rewritten.
  * Issue IDs go in a `Refs MOD-…` footer.
  * uPortal upstream has no commit linter and squash-merges PRs with
    Conventional titles, so the script is an upstream candidate. A PR
    title check would complement it there.
* **Decision (owner): linear history.** Workstreams land by rebasing
  their non-merge commits onto the integration branch and
  fast-forwarding, with no merge commits. Existing merge commits stay,
  because rewriting the shared branch would break every worker's
  branch.
  * Cloud workstreams push topic branches, and the integrator lands
    them.
  * Local agents rebase their unpushed branch and push as a
    fast-forward.
* **Alternatives considered:**
  * Squash per workstream: loses the one-commit-per-future-PR split.
  * Keep merge commits: commitlint ignores them, but the history doesn't
    read as a series of upstream PRs.

### MOD-D33: P2 (Hibernate 4.3.11 → 5.2.18) is built and checked; it merges after the goldens

* **Branch:** `ccr-43ba0785-hzlrj5-hibernate52` in uPortal, four commits
  on ccr `22bdf2b23`. The handoff note is
  `docs/developer/modernization/notes/hibernate-52.md`.
  * `892bd4759` `refactor(rdbm): hide hibernate schema generation behind a
    schema tool` (P2-1).
  * `997bb7f6f` `build!: upgrade hibernate to 5.2.18` (P2-2).
  * `054d24727` `refactor(persistence): use jpa index, order column and
    fetch mappings` (P2-3).
  * `3a1c55cbb` `fix(persistence): pin the pref value and postgresql lob
    column types` (P2-4).
  * P2-5 (Flyway) is not started.
* **Freeze block** (`hibernate.properties`, MOD-D5): 5.2 keeps 4.3's
  schema.
  * A `PortalDialectResolver` keeps 4.3's dialect choices: PostgreSQL 10+
    → `PostgreSQL81TextClobDialect`, MySQL/MariaDB → `MySQL55Dialect`,
    SQL Server → `SQLServer2005Dialect`.
  * A `PortalImplicitNamingStrategy` (legacy-jpa plus 4.3's `FK_`/`UK_`
    hash), the standard physical naming, and the pooled optimizer.
  * Jadira 6.0.1.GA, which stores Joda values the same way. jpamodelgen
    stays at 5.6.3.
* **Required checks on the branch:**
  * G-unit: 1137 → 1152 tests, 0 failures.
  * G-portal: 119/124 twice. Only the sandbox-blocked tests failed.
  * G-db on hsqldb, postgres-16, mysql-8.4, mariadb-10.6/11.4,
    sqlserver-2022 and oracle-23: zero STRUCTURE, DATA and NAMES drift.
    GENERATORS lost only the dead `hibernate_sequences` declarations.
    Oracle has the known cached-sequence noise (MOD-I84).
  * Table dumps after 4.3 and after 5.2 `dataInit` are identical on
    PostgreSQL, MySQL and SQL Server.
  * Upgrade path on postgres-16: 4.3 data, then the 5.2 portal on the
    same database, with no drift. The id allocations stay above 4.3's.
* **Before merging (MOD-D29, MOD-D32):**
  * Rebase onto ccr. Expect a `CHANGES.md` conflict, and reconcile with
    `05f40ce45` (read-committed cluster locks, MOD-I99).
  * Then pass, unchanged, the persistence, query, analytics and ArchUnit
    goldens and the dataExport data-equivalence check. Rerun G-db on
    every vendor, the upgrade path and G-portal.
* **Findings:** MOD-I120 to MOD-I127.

### MOD-D34: Apache ECharts replaces Google Charts, in two steps

* **Context:** uPortal draws statistics charts with Google Charts and builds the chart data with
  `google-visualization-java`, a fork published only on jitpack.io (MOD-I51). The fork is
  unmaintained, and Google's original (1.1.1 on Maven Central, 2013) has a bug that writes invalid
  JSON for null cells. Google Charts itself is closed source, and its terms don't allow hosting it,
  so every viewer's browser loads it from Google. That conflicts with a strict Content Security
  Policy and with student-privacy reviews.
* **Users:** the Statistics, Activity, Popular Portlets and SQL Query portlets, the CSV and HTML
  table views, and `reportGraph.jsp`, `reportList.jsp` and the SQL Query chart JSPs.
* **Options compared (npm registry, 2026-10-10):**
  * Apache ECharts (Apache-2.0) is an Apache Software Foundation project, with 6.0 in July 2025 and
    6.1 in May 2026. It draws SVG or canvas and has screen-reader descriptions, decal patterns for
    colour-blind users and dark mode. Chart types import one by one.
  * Vega-Lite (BSD-3) is very active, with 6.5.0 on 8 October 2026, and its charts are JSON specs.
    The download is larger. Its expression engine needs `unsafe-eval` unless the interpreter package
    is added.
  * Plotly.js (MIT) is active, with 4.1.2 in October 2026. It has the largest download and its own
    look.
* **Not chosen:**
  * Chart.js, by the owner's call. It had one release in the past year.
  * Observable Plot, with no release since February 2025.
  * uPlot, with one maintainer and time series only.
  * D3, last released in March 2024. We would write our own charts on it.
  * Highcharts, under a commercial licence.
  * ApexCharts, whose v8 uses its own licence file.
  * IBM Carbon Charts, built for the Carbon design system rather than Bootstrap.
* **Decision (owner, 2026-10-10):** use Apache ECharts, in two steps.
  1. Now, uPortal gets its own small table model in place of `google-visualization-java`. Jackson
     writes its JSON and plain RFC 4180 escaping writes its CSV. The JSON is unchanged from what Google Charts
     reads, so the pages don't change, and the null-cell bug is fixed. jitpack.io leaves the build
     (MOD-I51, cloud session `gviz`).
  2. With the portlet replacement (workstream 14, MOD-D18 and MOD-D19), REST endpoints return plain
     JSON rows and web components draw them with ECharts imported from `echarts/core`. Google Charts
     then leaves the pages.

### MOD-D35: prose and commit messages are checked with Vale and the ai-tells rules

* **Asked by the owner:** validate prose with Vale and the AI-tells rule set. The owner chose the
  scope, which is the docs written for 6.0 plus commit messages.
* **Tool:** `.github/scripts/vale.sh` in both repositories downloads Vale 3.24.0 and the `ai-tells`
  and `ai-tells-commits` styles 1.37.0 from tbhb/vale-ai-tells, checks their SHA-256, and runs
  `docs [paths]` or `commits <range>`. The release zips match the v1.37.0 tag, and all 151 rules are
  YAML patterns with no scripts. Every rule is at error level. Any finding fails the check.
* **Docs in scope:** `docs/UPGRADING-6.0.md`, `docs/developer/modernization/`,
  `docs/developer/other/STATIC_ANALYSIS.md` (uPortal) and `docs/db-upgrade-harness.md`
  (uPortal-start). Upstream docs join when they are rewritten.
* **Status:**
  * Commit messages: checked in CI from uPortal `247d76b87` and uPortal-start `dde58e2c0` on. A
    seeded bad message failed with four findings, and 3 of the previous 60 commits would have failed.
  * Docs: about 2,000 findings at the start (785 em dashes, 537 semicolons, 146 capitals after a
    colon, then smaller groups), mostly in the research reports. Agents rewrote the files in
    parallel and reached zero on 2026-10-11, keeping facts, numbers, links and citations. About 70 spans
    stay verbatim under an inline suppression with a reason: direct quotes from upstream docs,
    error messages and cited page titles. The Prose (Vale) CI job checks every doc in scope from
    uPortal `55defd7e5` and uPortal-start `bda2e6072` on. A planted em dash and jargon word in the
    upgrade guide failed it with three annotations.
  * A committed uPortal style adds what ai-tells lacks. Jargon.yml lists six planning terms, and
    NotButContrast.yml catches a contrast that defines a thing by what it isn't. Plain technical
    negation passes.
* **Alternative considered:** krishnasunkam/vale-ai-tells, a smaller package with 17 rules. The tbhb
  package is the one Vale's catalog lists as `ai-tells`, and it has the commit-message rules.

### MOD-D36: ADRs in MADR format replace the RFC

* **Asked by the owner:** record decisions as ADRs instead of one RFC. uPortal's code repositories
  have no written proposal process. The `uPortal-Project/community` README names that repository's
  Discussions as the place for design proposals and RFCs (MOD-Q6). Neither uPortal nor
  uPortal-start had an ADR folder; the nearest documents are `docs/developer/other/ARCHITECTURE.md`
  and `docs/architecture/subsystem-analysis.md`.
* **Decision (owner, 2026-10-11):**
  * Architecture decision records go in `docs/developer/adr/NNNN-title.md`, using the MADR template
    (context and problem, decision drivers, considered options, outcome, consequences, pros and
    cons). One ADR per decision that matters upstream. Each starts with status `proposed`, because
    the uPortal community hasn't reviewed them.
  * `RFC-uPortal-6.0.md` is deleted. LOG.md maps each ADR to the MOD-D entries behind it.
  * Upstream pull requests contain the ADRs, `docs/UPGRADING-6.0.md` and user-facing docs. LOG.md,
    the research reports and the workstream notes stay on the prototype branch as evidence. So ADRs
    summarize their evidence instead of linking into `docs/developer/modernization/`.

### MOD-D37: the integration branch history is rewritten once, after the current work is merged

* **Asked by the owner:** clean up the git history. In uPortal, the integration branch had 166
  commits beyond master: 13 merges, 80 docs or log updates and 12 prototype-only CI changes. In
  uPortal-start it had 77: 8 merges and 11 prototype-only CI changes.
* **Decision (owner, 2026-10-11):** rewrite `ccr-43ba0785-hzlrj5` in place in both repositories,
  after the workstreams in flight have landed, rather than now or on a copy branch.
* **Plan:**
  1. Announce a push freeze to every agent and session, and wait for in-flight pushes.
  2. Tag the old head (`archive/ccr-43ba0785-hzlrj5-<date>`) in both repositories before anything
     is rewritten.
  3. Rebuild the history without merge commits. Commits are grouped into the units that become
     upstream pull requests, and messages pass both commit checks, so
     `.github/vale/commit-exceptions.txt` empties. Log and note updates fold into fewer commits.
     Prototype-only changes (the `ccr-*` CI conditions, `docs/developer/modernization/`) sit in
     their own commits, never mixed with upstream content.
  4. Check that the final tree is byte-identical to the old head, then push with
     `--force-with-lease`.
  5. Every agent and session rebases its unlanded work with
     `git rebase --onto <new head> <old head>`.
* **Until then:** keep each commit self-contained, keep prototype-only files out of commits that
  change upstream content, and don't create merge commits.

### MOD-D38: P4-1 shrinks on Spring 4.3, with a context-load test and Spring 5.3 probes in CI

* **What landed** (21 commits, workstream `spring53-prep`, 2026-10-11): every Spring XML context
  loads in a test (`SpringXmlContextsTest`), with seeded faults caught. All four MOD-D26 changes to
  the copied Portlet MVC classes are made on Spring 4.3. The authentication, rendering, JSON-rendering
  and redirection servlet contexts moved from the
  `DefaultAnnotationHandlerMapping` that Spring 5 removed to `RequestMappingHandlerMapping`.
  Contexts refer to the unversioned Spring schemas.
* **Measured:** compiling against Spring 5.3 went from 60 errors to 6, and the context probe on
  5.3 from 1 failure to 0. The workstream's last code commit passed CI and uPortal-start
  Integration (HSQLDB Playwright, PostgreSQL 18 harness and Playwright, G-migrate). The combined
  branch built here with 86 tests passing in the changed modules.
* **Decision:** the `spring53Probe` CI job (a compile ratchet plus the context probe) stays until
  P4-1 merges, then goes with its `probe*` properties. The handoff note,
  `notes/spring53-prep.md`, lists the remaining P4-1 scope.

### MOD-D39: jqwik stays for property tests

* **Context:** jqwik 1.10.1, which the copy-tool tests use for property tests (8 classes in
  `uPortal-db-migrate`), prints a notice from its maintainer saying AI agents must not use the
  library. Its EPL-2.0 licence doesn't restrict use. The copy-tool agent flagged it.
* **Decision (owner, 2026-10-11):** keep jqwik. Its test results count like any other test
  results. The alternatives were porting the properties to JUnit 5 parameterized tests with
  seeded random inputs, or keeping jqwik for human contributors only.

### MOD-D40: uPortal-start signs users in locally, and CAS 8 is opt-in

This answers MOD-Q3 as proposed. The project owner confirmed on 2026-10-11 that local login is
the demo default: it is what a fresh uPortal-start checkout does without any configuration.
Production sites are expected to set `authMode=cas` (or their own SSO). uPortal's own
`security.properties` defaults are unchanged.

* **Decision:** uPortal-start no longer deploys the CAS 3.6 overlay. A portal built from
  uPortal-start signs users in with uPortal's own login form against the portal database.
  `authMode=cas` with `casServerUrl` switches to CAS, either an institution's server or the
  development `apereo/cas:8.0.2` container (by digest, with static quickstart users and a JSON
  service registry) that uPortal-start starts with Docker Compose, using the stock
  image without an Initializr overlay.
* **Why:** CAS 3.6 is end of life, runs on Spring 3.2 and the javax Servlet API, and cannot move
  to Tomcat 10.1 or 11 (MOD-I9, MOD-I36, MOD-I67). Its own data source also had to be changed
  separately when a portal left HSQLDB (MOD-I85).
* **Checks:** CI runs the whole Playwright suite with local login. The Integration workflow runs
  the auth and proxy-ticket specs against CAS 8 on every push, and once more with CAS stopped,
  which must fail.
* **Status (2026-10-11): landed** in uPortal-start from the local-login session's branch, with
  the upgrade notes in `docs/UPGRADING-6.0.md`. The handoff note is uPortal-start
  `docs/developer/modernization/notes/local-login.md`.
* **Later:** the portal's own CAS client moves to Apereo cas-client 4.x in P6/P7, tested by the
  CAS 8 job.

### MOD-D41: the G-index workload and index audit (MOD-D12) is in uPortal-start CI

* **What it is:** a generator for large-campus data, a workload driver, a statement and plan
  audit with an allowlist, and CI jobs, in uPortal-start (`docs/developer/modernization/notes/g-index.md`
  there). Every push runs PostgreSQL 18 at 1/100 scale with seeded faults. The nightly set runs
  PostgreSQL 18 and MariaDB 12.3 at 1/20.
* **Result:** the recommended 6.0 index set is R1 to R15 in that note; R7 is a code change, the
  rest are DDL. At 100,000 accounts the proposed set cut total database time by 41 % and the
  login lookup from 67 ms to 0.19 ms.
* **Status (2026-10-11): landed** in uPortal-start with the local-login batch. The R1 to R15
  changes go into the 6.0 schema (MOD-D11, MOD-D12). R1 is also a 5.17.x candidate, since it only
  adds an index.

### MOD-D42: 6.0 search uses server-side providers, and event-mode search is removed

* **Decision (project owner, 2026-10-11):** the Search portlet becomes the `<up-search>` and
  `<up-search-launcher>` web components over `/api/v6-0/search`. All results come from
  server-side providers (`ISearchStrategy` beans): the existing portlet and people providers,
  plus a generic remote JSON provider that an admin configures with a URL template, headers or an
  API key, and a field mapping. It covers Google Programmable Search, a campus directory or a
  CMS search API.
* **Removed in 6.0:** event-mode search (the `SearchRequest`/`SearchResults` portlet events),
  `searchTabs`, the Google Search Appliance service (Google ended the product in 2019), the
  Google CSE portlet-mode service and the old Search portlet. Portlets can no longer add results
  through events; their owners expose a search URL for the remote provider instead.
  `UPGRADING-6.0.md` explains the move.
* **Kept:** the type-ahead over the portlet list, which works in 5.17's default REST mode.
* **Work:** the WS14 Search conversion (cloud session, branch `ccr-43ba0785-hzlrj5-wc-search`).

### MOD-D43: the ArchUnit freeze store never grows

* **Decision (project owner, 2026-10-11):** "Prefer using modern where possible, don't make
  things worse." For each of MOD-D29's freeze rules, a change may not record more uses of the
  retired API than there were before it. Code that has to cross between an old and a new API uses
  the new one wherever it can.
* **Check:** `.github/scripts/check-freeze-store.py`, run by the CI workflow's `Commit messages`
  job, compares `uPortal-webapp/src/test/resources/archunit_store` before and after a push. It
  fails when a rule's count of recorded uses goes up, and lists each added entry as a warning.
  It ignores line numbers the way ArchUnit does. A new rule's entries are listed but not counted,
  because they record uses that already exist.
* **Counts, not entries:** a change that takes a retired type out of a service can leave one
  call in the adapter that calls the service. 394fd8018 did this: the cache health report stopped
  taking Ehcache objects, and the Ehcache 2 listener now calls `getName()` itself. That adds one
  entry while the Ehcache rule as a whole shrinks. Failing on each entry would block a change
  that reduces Ehcache use.
* **Status:** the java.time and Spring cache batches (bc955a7bd) added 12 entries and removed
  156: the Joda-Time rule went from 583 to 518 uses and the Ehcache 2 rule from 426 to 335. Of
  the 12, the 11 in `JodaTimeConversions` stay until the JPA mappings leave Joda-Time (P3-5). The
  one in `InsufficientSizeCacheEventListener` stays until the cache provider changes (P4-3).
  Spring's Cache API has no eviction events, and JCache does not report evictions either, so the
  listener becomes an Ehcache 3 event listener or a Caffeine removal listener (cause `SIZE`) then.

### MOD-D44: 6.0 stores text on SQL Server as nvarchar

* **Decision (project owner, 2026-10-11):** SQL Server text columns become `nvarchar`, through
  Hibernate's nationalized strings, in the 6.0 schema step (MOD-D11). Lengths count characters,
  and every supported SQL Server version accepts it.
* **Why:** 5.17's and 6.0's `varchar` columns on the default collation keep only windows-1252
  (MOD-I196, MOD-I201). Text such as emoji or CJK in group names, portlet titles or user
  attributes can't be stored, and a copy from another vendor is refused (MOD-I202).
* **Considered:** `varchar` with a UTF-8 collation. Its lengths count bytes, and every text column
  would need up to four times its length for the same number of characters. It also depends on
  each site's database setup.
* **Cost:** text that fits windows-1252 takes twice the space, and the copy tool converts the
  columns as part of the 6.0 copy.

### MOD-D45: the password flows get four fixes in 6.0

* **Decision (project owner, 2026-10-11):** all four, each in its own commit with tests:
  1. Self-Edit Account and User Administration refuse a password confirmation that differs.
     This also stops "Create a User" from overwriting an existing account (MOD-I195).
  2. Self-Edit Account asks for the current password before a change.
  3. Forgot Password gives the same answer for known and unknown user names.
  4. Password reset links expire (default one hour, as a property).
* **Resolved conflict (coordinator, 2026-10-11):** fixes 3 and 4 first asked for the page to say
  when the email couldn't be sent. For an unknown user name nothing is sent, so a "could not be
  sent" page would show that an account exists. Known and unknown user names get the same neutral page ("if that
  user name has a local account with an email address, reset instructions were sent; contact the
  help desk if nothing arrives"), and a failed send is logged at ERROR for administrators,
  without the token.
* **Found by:** the Self-Edit Account characterisation specs.

### MOD-D46: Self-Edit Account and Reset My Layout are web components

* **Decision (project owner, 2026-10-11):** both become REST APIs plus web components, which
  changes MOD-D19's default mapping for these two (it listed them as Thymeleaf full-page flows).
* **Condition.** Self-Edit Account's password fields work with browser password managers. They
  carry `autocomplete` hints (`username`, `current-password`, `new-password`), and a browser
  test checks that the fields can be found, since shadow DOM can hide fields from autofill.
* **Why:** both conversions were built and tested before the mapping was checked. The API is
  CSRF-protected, no log line contains a password, and a Thymeleaf page would have to wait for
  Spring 5.3. Forgot Password and the reset-password flow keep MOD-D19's mapping.

### MOD-D47: hide the Tomcat version and fix the existing accessibility violations

* **Decision (project owner, 2026-10-11):** Tomcat's error pages and headers stop showing the
  server version. The accessibility violations in the axe baseline (`tests/a11y/baseline.ts`
  in uPortal-start) are fixed, starting with the Respondr skin, and the baseline only shrinks.
* **Work:** `ccr-43ba0785-hzlrj5-hardening`.

### MOD-D48: fix how uPortal holds database connections before changing pool defaults

* **Decision (project owner, 2026-10-11):** the pool defaults stay as they are for now. First,
  uPortal stops taking a connection per portlet render to read a cached portlet definition,
  and stops holding the request's connection while the page waits for its portlets. The
  budget (MOD-I190) is then set from new measurements.
* **Why:** with 5.x defaults, 16 users reach about 127 PostgreSQL connections, more than the
  default limit of 100. A pool of 60 avoids errors, but most of its connections are idle.

### MOD-D49: text inputs accept any Unicode text

* **Decision (project owner, 2026-10-11):** the portal has international users, so a field where
  people type text accepts any Unicode text, sent as UTF-8. That covers names, titles,
  descriptions, search terms, email addresses, passwords and tenant names. A field limits its
  characters only when its value is an identifier that the portal puts in URLs or keys, such as
  fnames, tenant fnames and event types. Its error message then lists the characters it allows.
* **Tests:** each new API and component sends a value with accented letters, a non-Latin script
  and a character outside the Basic Multilingual Plane (four bytes in UTF-8), and reads it back.
  The persistence goldens do the same on all six vendors.
* **Storage:** SQL Server follows MOD-D44. A MySQL or MariaDB column must use `utf8mb4` to hold
  four-byte characters, and any change it needs joins the 6.0 schema step (MOD-D11).
* **Work:** `ccr-43ba0785-hzlrj5-utf8-inputs` (audit, MOD-I233); each conversion tests its own
  fields.

### MOD-D50: web components come in English, Spanish and French

* **Decision (project owner, 2026-10-11):** each message a web component uses has English,
  Spanish and French text (`Messages.properties`, `Messages_es.properties`,
  `Messages_fr.properties`) in the commit that adds it. A check fails the build when a
  component's key is missing from one of the three. The other bundles (de, ja, lv, mk, sv) show
  English for new keys until someone translates them, as today.
* **Format:** messages go through `MessageFormat` (`alwaysUseMessageFormat`), so an apostrophe
  is written twice (`l''élément`) and placeholders stay `{0}`, `{1}`.
* **Tests:** a Playwright test renders each component for a user whose locale is Spanish and
  one whose locale is French, and finds a translated text.
* **Work:** `ccr-43ba0785-hzlrj5-i18n` (MOD-I231, MOD-I232, the check); each open conversion
  adds its own translations.

### MOD-D51: web components work in any language a site adds

* **Decision (project owner, 2026-10-11):** beyond English, Spanish and French (MOD-D50), a site
  can run the components in other languages, such as German, Polish, Arabic or Chinese. It adds
  a message bundle and lists the locale in `portal_locales`, with no code changes. So the
  components:
  1. pick plural forms by the language's rules (`Intl.PluralRules`). Polish needs three forms
     and Arabic six. A message key has one entry per form (`.one`, `.few`, `.many`, `.other`
     and so on), and a missing form falls back to `.other`;
  2. format numbers and dates in the user's locale (`Intl.NumberFormat`,
     `Intl.DateTimeFormat`), so Arabic digits and German separators appear where those locales
     use them;
  3. set `lang` and `dir` on the element from the locale, use CSS logical properties only, and
     mirror icons that point left or right, so Arabic reads right to left;
  4. ignore keys while an input method is composing text (`isComposing`), so pressing Enter to
     choose a Chinese or Japanese character doesn't submit a form;
  5. wrap long words, such as German compounds, instead of clipping them;
  6. fall back from region to language to English (`zh-TW`, then `zh`, then English), and
     accept script subtags (`zh-Hant`).
* **Tests:** two pseudo-locales built from `Messages.properties` at test time: one with
  accented letters and text 40% longer, one right to left. They find English text written into
  the code, clipped text and layouts that don't mirror. Unit tests check the Polish and Arabic
  plural forms, and a Playwright test runs a component with test bundles for `pl`, `ar` and
  `zh-TW`.
* **Languages in the release (project owner, 2026-10-11):** the 6.0 release has English,
  Spanish and French text for the components. A site can add other languages. The tests use
  test bundles for them. The release doesn't contain translations that nobody has reviewed.
* **Theme:** the Respondr theme around the components has no right-to-left layout (MOD-I234).
  The owner chose to make it right to left after the accessibility fixes (MOD-D47), which
  change the same skin files.
* **Work:** `ccr-43ba0785-hzlrj5-i18n` builds the shared code in `lib/i18n.ts` and updates the
  landed components. Each later conversion uses that code.

### MOD-D52: pages and components fit standard screen sizes

* **Request (project owner, 2026-10-11):** check that the layout fits on standard screen sizes:
  nothing spills out of its box or gets cut off, nothing collapses, and nothing wraps where it
  shouldn't.
* **Sizes:** widths of 320 (the WCAG reflow minimum, a 1280-pixel screen at 400% zoom), 390
  (phone), 768 (tablet), 1024, 1366 (the most common laptop) and 1920 pixels.
* **Checks,** measured from element boxes in the browser rather than compared screenshots:
  1. The page never scrolls sideways.
  2. No text or control is cut off. A box that hides overflow shows all of its content, unless
     it scrolls on purpose, or it ends in an ellipsis and the full text is available to screen
     readers and on hover.
  3. An element doesn't spill over its neighbors, and controls don't overlap.
  4. Buttons, tabs, menu items, table headers, labels and badges stay on one line from 768 pixels
     up. The tab bar fits on one row from 1024 pixels up, unless it turns into a menu by design.
  5. A region, portlet or component with content keeps a usable size instead of collapsing, and
     columns stack instead of getting narrower than 240 pixels. Images keep their proportions.
  6. With the WCAG text spacing applied (line height 1.5, letter spacing 0.12em, word spacing
     0.16em), nothing is cut off.
* **Where:** each page of the quickstart users (guest, student, staff, faculty, admin), the
  login page, each web component maximized, and the main admin pages, in Chromium at all six
  widths. WebKit and Firefox run at 390 and 1366 pixels. Each web component also runs at
  container widths of 280, 400, 800 and 1200 pixels in its own browser tests, since a portlet
  column can be narrow. Once the -i18n pseudo-locales land, the checks also run with the
  longer text and right to left.
* **Existing problems:** recorded in a baseline that only shrinks, like the axe baseline
  (MOD-D47). A new problem fails the build.
* **Work:** `ccr-43ba0785-hzlrj5-hardening`, before the accessibility fixes, so those fixes and
  the right-to-left theme (MOD-I234) are measured against it. The checks run inside the
  existing Playwright jobs, not new ones.

### MOD-D53: faster landing with the same checks

* **Measured (2026-10-11, 11:55 UTC):** of 24 pending workflow runs, 22 were waiting for a runner
  or running, one for close to two hours. A branch needs about 40 jobs before it is merged, and
  about 20 runner slots serve both repositories. Pushes cancelled running checks: one branch
  started 32 runs. Cloud sessions couldn't run Gradle, so each compile check went through the
  queue or the coordinator.
* **Decision (project owner, 2026-10-11):** the runner pool stays as it is, and:
  1. Cloud sessions may run Gradle. `.claude/settings.json` in both repositories allows
     `./gradlew`. The init script that points Gradle at a Maven mirror is kept outside the
     repositories. A session
     compiles and tests its change before it pushes.
  2. A session pushes when a step has passed locally, not after every commit, since each push
     cancels its branch's running checks.
  3. Before it is merged, a branch runs the checks for what it changes: the light profile on push,
     plus the six-vendor database workflows when it changes persistence, SQL, the schema or
     the copy tool. Branches are then merged in batches of up to four, and the full matrix runs once
     on the result. If that run fails, the coordinator finds the branch that broke it and
     reverts its commits with revert commits. The other branches stay.
  4. A rule the owner adds for every component goes into one follow-up branch that applies it
     to every component, which also keeps the wording consistent. Branches that pass are
     merged without it. A security or data-loss rule still goes into each branch before it is
     merged.
* **Unchanged:** seeded faults, characterisation specs, zero schema drift until the 6.0 schema
  step, no re-runs for flakes, and a full matrix on the integration branch after each batch.
  This refines MOD-D32's landing steps.
* **Batches in practice (coordinator, 2026-10-11):** a push to the integration branch cancels the
  workflows still running there, so a batch is pushed in quick succession and then nothing is
  pushed until its full run finishes. A push whose head commit carries `[skip ci]` doesn't start a
  run, so it cancels none. A landing can go out under a `[skip ci]` LOG commit while a
  batch's run is in progress, and the next batch's run covers it. Clean-ups of superseded runs
  leave runs started by hand alone.
* **Lesson (coordinator, 2026-10-11):** a uPortal change to persistence or SQL also needs one
  Integration run on uPortal-start with that uPortal build. The six-vendor DB integration
  workflow runs uPortal's own tests, which didn't load a layout through the path that lost its
  table alias. The portal's PostgreSQL run would have shown it before the merge.
* **Landing 1 (coordinator, 2026-10-15):** the `-fix-tip`, `-layout-calendar` and
  `-mariadb-layout-store` branches, replayed onto uPortal `47d6333e2c` and uPortal-start
  `644875432`. The heads are uPortal `498252acd1` and uPortal-start `d1326f514`.
  * uPortal push runs, all green: CI 38746190589, DB integration 38746190609 and DB copy tool
    38746190630.
  * uPortal-start push runs, all green: CI 38746204278 and Integration 38746204450. HTTP replay
    38746204309, Migration equivalence 38746204339, Workflow lint 38746204304 and G-index
    38746204477 passed too.
  * Local Docker matrix (the jobs the push runs skip), paused at the owner's request with 22 of
    23 jobs finished: 17 passed. All six DB integration vendors, all five DB harnesses with zero
    drift, Query budgets, and the MySQL, SQL Server and Oracle G-migrate pairs passed. The SQL
    Server harness and the SQL Server pair, which failed on batch 1, now pass. MariaDB Playwright,
    which failed on batch 1 too, had no failed test this time, but one test passed only on a retry,
    so it is with the reds below.
  * Local reds, none attributed to landing 1:
    * The postgres to SQL Server and Oracle copy pair: the SQL Server container didn't start. The
      allowed rerun was dropped by the pause.
    * MariaDB Playwright: 509 passed, and `visual-resource-server.spec.ts:153` passed only on a
      retry (MOD-I378).
    * The postgres 16 pair: one target failure (MOD-I386).
    * The postgres 15 to MariaDB pair: no failures, and some specs passed only on a retry
      (MOD-I387).
    * Cluster: stopped by the pause. Split-heal can't run on that machine, which has no
      `sudo iptables`.
  * Merged 2026-10-15 by fast-forward: uPortal `47d6333e2c..498252acd1` and uPortal-start
    `644875432..d1326f514`. The integration push runs are the full matrix: uPortal CI 38775911954,
    DB integration 38775911920 and DB copy tool 38775911950. uPortal-start Integration
    38775913145, CI 38775913441, Migration equivalence 38775913424, HTTP replay 38775913401,
    Workflow lint 38775913311 and G-index 38775913662. They were still running when the work
    paused. All of them passed except uPortal-start Integration 38775913145, which built uPortal
    `498252acd1` and finished red at 17:48Z:
    * G-migrate postgres 16 to postgres 18 (job 116563567769) failed `pages.spec.ts:121` ("Layout
      at 390px › admin"). That is MOD-I386, on the integration tip. In the same job,
      `background-preference.spec.ts:124`, `favorites.spec.ts:272` and
      `reset-my-layout.spec.ts:308` passed only on a retry.
    * These jobs went red only because a test passed on a retry, which `failOnFlakyTests` counts
      as a failure:
      * Playwright on MariaDB 12.3 (job 116563567479), `self-edit-account.spec.ts:256`.
      * Playwright on HSQLDB (job 116563567542), `visual-resource-server.spec.ts:153`.
      * Playwright on PostgreSQL 18 (job 116563567668), `reset-my-layout.spec.ts:289`.
      * G-migrate postgres 15 to MariaDB 12.3 (job 116563568282), `reset-my-layout.spec.ts:308`.
    * The fixes for the red tip are on the `-admin-390`, `-test-users` and `-retry-flakes`
      branches.
* **Landing 2 (coordinator, 2026-11-08):** fixes for the red tip (MOD-I386, and the tests that
  passed only on a retry in Integration 38775913145), with `-retro-1` and `-retro-1-fixes`.
  * uPortal: `-retro-1` and `-retro-1-fixes` by fast-forward, then `-admin-390`. uPortal-start:
    `-retro-1` and `-retro-1-fixes` by fast-forward, then `-admin-390`, `-retry-flakes` and
    `-replay-date`, and a commit that numbers the notes' rows (MOD-I388 to MOD-I396). Each
    replayed tree equals a merge of the topic heads into the tip.
  * An exception to section 11 of the agent guide: `-retro-1` and `-retro-1-fixes` aren't fixes
    for the red tip. They land with the fixes because they don't change runtime code, the fixes'
    notes refer to their rows (MOD-I360 to MOD-I387), and `tip-status.sh` from `-retro-1-fixes` is
    the landing check itself.
  * Reviews, under the owner's rule of 2026-11-07 (agent guide, section 11): `-retro-1` had an
    oss-review with two aspect reviewers and five verifiers. Its 13 findings are fixed on
    `-retro-1-fixes`, and a re-review confirmed each fix. `-admin-390`, `-retry-flakes` and
    `-replay-date` were reviewed inline, with no findings.
  * Still open for the red tip: the specs that change a shared user (`-test-users`), and the
    portal bugs behind other retries: MOD-I391, MOD-I392 and MOD-I394 (`-portal-races`), and a
    race in the permission caches between servers (`-permission-race`).
  * The topics' own push runs are in their notes. The integration push runs follow in the next
    log entry.
* **Landing 2's integration push runs (2026-11-08):** uPortal `1d485034e`: CI 42463429356, DB
  integration 42463429320, DB copy tool 42463429376 and Workflow lint 42463429334 passed.
  uPortal-start `a0a125fee`: CI 42463431944, HTTP replay 42463432054, G-index 42463431935 and
  Workflow lint 42463431963 passed. Integration 42463431999 and Migration equivalence 42463431964
  were red:
  * The postgres 16 pair passed `pages.spec.ts:121` at 390 pixels (MOD-I386 fixed).
  * Tests that passed only on a retry: `portlet-modes.spec.ts:330` (whos-online and
    word-of-the-day) and `per-role-pages.spec.ts:38`, all three from MOD-I392's 500s, and
    `visual-resource-server.spec.ts:153` and `user-locale.spec.ts:82`, from specs that changed
    the shared student (MOD-I401).
  * Cluster, DB harness postgres-18 and both Migration equivalence jobs stopped in the Gradle
    distribution download (MOD-I397). Cluster and the in-place MariaDB job passed when re-run.
* **Landing 3 (coordinator, 2026-11-08):** more fixes for the red tip.
  * uPortal: `-portal-races` by fast-forward (MOD-I391, MOD-I392 and MOD-I394), then
    `-gradle-download`. uPortal-start: `-test-users` (MOD-I401 and MOD-I402), the
    `-portal-races` note and `-gradle-download` (MOD-I397 and MOD-I398), and a commit that numbers
    the notes' rows. Each replayed tree equals a merge of the topic heads into the tip. The
    `-test-users` merge of landing 2 isn't replayed; its one conflict, in
    `tests/ux/utils/local-account-utils.ts`, got the same resolution in the replay.
  * Reviews: `-test-users` and `-portal-races` had an oss-review each. Their findings (one
    shared-user case missing from the inventory, and tests that couldn't fail on HSQLDB) are fixed
    on the branches, and the coordinator checked the fix commits against them. `-gradle-download`
    was reviewed inline.
  * Still open for the red tip: the layout save race on PostgreSQL (MOD-I399, `-layout-save-lock`)
    and the permission cache race between servers (`-permission-race`, under review).
* **Landing 3's integration push runs (2026-11-08):** both tips green. uPortal `280a638dd`: CI
  42479128016 (its Prose job hung in Vale for 5 minutes and passed when re-run), DB integration
  42479127934 and DB copy tool 42479127960. uPortal-start `09ccc9cbb`: all six workflows passed,
  with the full Integration matrix in 42479132212 (CI 42479132203, HTTP replay 42479132157,
  Migration equivalence 42479132104, G-index 42479132294 and Workflow lint 42479132191). `tip-status.sh` passes on both tips.
* **Landing 4 (coordinator, 2026-11-08):** `-permission-race` (MOD-I403), on a green tip.
  * uPortal: the topic's commits replayed onto `280a638dd`, its fix as `14a3ecc10`. uPortal-start:
    the cluster test's `permission-rounds` and its description. Each replayed tree equals a merge
    of the topic head into the tip. The topic's merges of landing 3 aren't replayed.
  * Review: an oss-review of the marker protocol found nothing blocking. Its findings (tests that
    couldn't fail when the marker isn't re-created or the undo is missing, and replication settings
    missing from UPGRADING) are fixed on the branch, and seeded faults show the new tests fail.
  * The coordinator accepted the marker in place of an Ehcache listener, which the freeze rules
    refuse (MOD-D43). MOD-I405, the cases the marker leaves open, is for the owner.
* **Landing 4's integration push runs (2026-11-08):** uPortal `0cf02679f` passed CI 42485155041,
  DB integration 42485154698 and DB copy tool 42485154599. On uPortal-start `9c20dbaf6`,
  Integration 42485157612 was red and the other five passed. Its Cluster job failed
  `failover-takeover` (node B didn't take the aggregation lock over within 148 s), and on MariaDB
  12.3 `portlet-list.spec.ts:401` passed only on a retry (MOD-I407 and MOD-I408).
* **Landing 5 (coordinator, 2026-11-08):** fixes for the red tip: `-layout-save-lock` (MOD-I399)
  and `-tip-reds-4` (MOD-I407 and MOD-I408), which landing 4's red runs came from.
  * uPortal: the commits of `-layout-save-lock` (its fix is `4babeba0d`), then the render fix
    of `-tip-reds-4` (`7f3e9a9d9`), replayed onto `0cf02679f`. uPortal-start: the cluster
    test's takeover check and the `-tip-reds-4` note, and a commit that numbers its rows. Each
    replayed tree equals a merge of the topic heads into the tip.
  * `-tip-reds-4` was reviewed inline: the render copies the shared skin elements under their
    lock, and the takeover check reads the lock's last holder. Neither failure came from
    landing 4's changes.
  * Review: an oss-review of the lock order found nothing blocking. The branch now tests that the lock
    takes every profile row and that saves run under READ COMMITTED. Its first-layout tests start
    from a real first layout, and a reset of every profile locks the profile rows first. Seeded
    faults show the new tests fail. The coordinator accepted the lock on
    `UP_USER_PROFILE` in place of `UP_USER`, which would close a cycle with `updateNode`.
* **Landing 5's integration push runs (2026-11-08):** both tips green. uPortal `b7c7269e0`: CI
  42499067368, DB integration 42499067444 and DB copy tool 42499067404. uPortal-start `60f415332`:
  all five workflows passed, with the full Integration matrix in 42499070692. `tip-status.sh`
  passes on both tips.
* **Landing 6 (coordinator, 2026-11-08):** `-batch-1` (uPortal and uPortal-start, MOD-I409 and
  MOD-I410) and `-jdk21-opens` (uPortal-start, MOD-I365 to MOD-I369), on a green tip. Both topics
  date from 2026-10-14 and 15. Their agent merged the tips, checked them against everything that
  landed since and measured them again.
  * uPortal: the commits of `-batch-1` replayed onto `b7c7269e0`. uPortal-start: the commits of
    `-batch-1` and `-jdk21-opens` replayed onto `60f415332`, and a commit that numbers MOD-I411.
    Each replayed tree equals a merge of the topic heads into the tip.
  * Review: one oss-review covered both topics. Its findings are fixed on the branches: the
    Tomcat log summary lost the cause behind 57 or more plain SEVERE lines, the Escape handler
    missed key code 229, `overflow-block` had no fallback, and one seeded fault no longer failed the test it named.
    Measuring the data tools for the review showed that NewsReader's export also needs `java.io`
    opened. It also found MOD-I411, which the `-permission-set-import` branch fixes.
* **Landing 6's integration push runs (2026-11-08):** both tips green. uPortal `92f31a6aa`: CI,
  DB integration 42503209160 and DB copy tool 42503209159. uPortal-start `88542e157`: all six
  workflows, with the full Integration matrix in 42503212154 and Workflow lint 42503212139.
* **Landing 7 (coordinator, 2026-11-08):** `-permission-set-import` (MOD-I411, an upstream
  candidate), on a green tip.
  * uPortal only: the topic's commits replayed onto `92f31a6aa`, its fix as `658fa8178`. The tree
    equals a merge of the topic head into the tip. uPortal-start doesn't change, so the
    coordinator starts its Integration on the tip by hand (MOD-I388).
  * Review: inline. The new importer bean and task copy the v3-1 ones, with the v5-0 key and the
    script that `dataExport` already names. `ImportExportContextTest` fails on the tip and on the
    released 5.17.9 war, and passes with the fix.
* **Landing 7's push runs and the red tip (2026-11-08):** uPortal `2cdbc62e5` passed CI
  42507835085, DB integration 42507835041 and DB copy tool 42507835075. The uPortal-start
  Integration started by hand on the tip (42507870441) was red: on the postgres 15 to MariaDB pair
  (job 128815050922), `portlet-modes.spec.ts:330` passed only on a retry (MOD-I421).
* **Landing 7a (coordinator, 2026-11-08):** `-portlet-modes-flake` (uPortal-start, MOD-I421), the
  fix for that red tip. NewsReader portlets render as a user of each worker's own, since
  NewsReaderPortlet saves one cached news set per user (MOD-I422, open for the owner). Reviewed
  inline. Its push runs on the tip are the full matrix, the postgres 15 pair included.
* **Landing 8 (coordinator, 2026-11-08):** `-java-time-jpa` (P3-5, MOD-I5 done, MOD-I413 to
  MOD-I420), on a green tip. Joda-Time and Jadira's Joda-Time types leave uPortal.
  * uPortal: the topic's commits replayed onto the tip, with the message of
    `build!: remove joda-time, jadira and jackson-datatype-joda` corrected: six user types stay on
    Jadira's SPI, and `portlet-ws-util` keeps one class that uses Joda-Time. uPortal-start: its
    NOTICE drops Joda-Time and Jadira. Each replayed tree equals a merge of the topic heads into
    the tip.
  * Review: an oss-review with two aspect reviewers, one on stored data and one on the API, the
    tests and the docs. Stored values equal 5.17's both ways in 11 zones. The findings are fixed
    on the branch, each with a test that fails before its fix or on the reviewer's seeded fault:
    the JVM zone ids Joda-Time mapped to other zones (MOD-I417), the floors where a daylight
    saving change isn't on a local hour (MOD-I418), API rows missing from UPGRADING, and tests
    for cookie expiry, the statistics range, term zones and the stored-value rules. The
    coordinator checked the interval fix inline.
  * The P4-3 plan (`notes/p4-3-plan.md`, MOD-I423 to MOD-I426) rides with this landing as a
    docs-only commit. Its questions Q1 to Q7 wait for the owner.
* **Landing 8's push runs and the red tip (2026-11-08):** uPortal passed. On uPortal-start,
  Integration 42516129147 was red: on the postgres 16 pair (job 128840231513),
  `session-timeout.spec.ts:150` passed only on a retry (MOD-I427 and MOD-I428).
* **2026-11-09, at the owner's request:** the integration branches' history was rewritten so that
  every commit has the owner as its author and committer, without tool trailers. The trees didn't
  change. The old heads are on `ccr-43ba0785-hzlrj5-archive-2026-11-08` (uPortal `287617ca3f`,
  uPortal-start `6021af529e`). SHAs in earlier log entries are from before the rewrite. The
  regrouping of MOD-D37 is still to do. The coordinator's brief and push helper are in
  `.claude/modernization`.
* **Landing 9 (coordinator, 2026-11-09):** `-session-timeout-flake` (MOD-I427 and MOD-I428), the
  fix for that red tip. A request that overlapped a logout could put the logged-out user's
  layout into a new session, and `UserInstanceManagerImpl` now reads the person again when the
  session changed. The spec waits for the logout's answer. Reviewed inline. Each replayed tree
  equals a merge of the topic head into the tip.
* **Tip fix (coordinator, 2026-11-09):** CI on the tip was red on Java 25 from landing 8 on, and
  landing 9 went in over it. `JvmTimeZoneCheck` now handles the short zone ids of Java 24 and
  later (MOD-I429). The tip-status check has to be read before a landing, not after it.
* **Landing 10 (coordinator, 2026-11-10):** `-mssql-id-lock` (MOD-I430 and MOD-I431) and
  `-hibernate56` (MOD-I432 to MOD-I436), step S1 of the P4-3 plan. uPortal runs on Hibernate
  5.6.15, still on Ehcache 2.6.11 with JGroups replication. The oss-review of `-hibernate56`
  didn't find a blocker. It raised four smaller points, which the topic fixed. Its all-vendor
  DB integration run then failed twice on SQL Server with a deadlock in the id transaction. A
  new test showed
  the same deadlock on the tip's Hibernate 5.2 code, so `-mssql-id-lock` fixes it in the
  portal's dialect and goes in first. `-hibernate56` was rebased onto it, so both topics went in
  as a fast-forward. `-mssql-id-lock` was reviewed inline.
* **Opened upstream (project owner, 2026-11-10):** six pull requests and one issue on
  `uPortal-Project/uPortal`, each from a `fix/` branch of the fork on upstream `master`. Before
  they were opened, each fix ran with and without its change on PostgreSQL 16 and 18, MariaDB
  12.3, MySQL 8.4, SQL Server 2025 and Oracle 23, or in a running portal. The workflows for those
  runs are on the fork's branch `test/verify-fixes-on-databases`. The texts as opened are in
  `.claude/modernization/upstream/`.

  | Upstream | Fork branch | What | Rows here |
  | --- | --- | --- | --- |
  | PR 3046 | `fix/permission-set-import` | `dataImport` reads the permission sets that `dataExport` writes | MOD-I411 |
  | PR 3047 | `fix/structure-id-race` | One structure id per request | MOD-I361 |
  | PR 3048 | `fix/counter-store-read-committed` | Counter blocks are fetched under READ COMMITTED | MOD-I362 |
  | PR 3049 | `fix/layout-save-overlap` | Overlapping saves of one user's layout wait for each other | MOD-I399 |
  | PR 3050 | `fix/skin-elements-copy` | A page render gets its own copy of the skin elements | MOD-I408 |
  | PR 3051 | `fix/logout-session-race` | A logged-out user's instance stays out of a new session | MOD-I427 |
  | Issue 3052 | `test/permission-decision-cache-repro` | Cached permission decisions stay after a permission change | MOD-I403 |

  The verification also met upstream issue 3044, a `NullPointerException` in
  `RemoteCookieCheckFilter` for a request without a `User-Agent` header, which someone else
  reported on 2026-10-26.
* **Landing 11 (coordinator, 2026-11-10):** `-h56-query-budget` (MOD-I437 and MOD-I438), the fix
  for the tip that landing 10 left red. On Hibernate 5.6 the eight subclasses of `Evaluator`
  were not in the second-level cache, so a warm sign-in ran 31 statements where 5.2 ran 12. The
  subclasses lose their own cache annotations and inherit the root's setting, and a test fails
  for any uncached entity below a cached root. The "Query budgets" job doesn't run on a topic
  push, so landing 10 went in without it. The `-ci-prelanding` topic changes that.
  Reviewed inline. The manual Integration run on the fix was red from one spec that passed on
  a retry (MOD-I439), which is open.
* **Decisions (project owner, 2026-11-10):** the full job matrix runs on a staging branch before
  a landing. SQL Server probably gets real sequences in 6.0, prototyped in the schema phase
  (MOD-I431). When weekly usage nears its limit, the order is a green tip, upstream review, the
  next migration step, then cleanup.
* **Landing 12 (coordinator, 2026-11-10):** `-ci-prelanding` (MOD-D57, MOD-I440 to MOD-I445),
  the first landing through a staging branch. Topic pushes gain Java 25 on Linux, SQL Server
  2025 and the query budgets. Reviewed inline. Each replayed tree equals a merge of the topic
  head into the tip. The staging runs on `ccr-43ba0785-hzlrj5-landing-12` passed in both
  repositories, with uPortal-start's Integration (42768784164) among them, whose marker the
  proof runs had not covered.
* **Landing 13 (coordinator, 2026-11-10):** `-semantic-branches` (MOD-D58, MOD-I446 to
  MOD-I449) and `-jakarta-split` (MOD-D59), staged on `staging/landing-13`, the first branch
  under the new names. Both were reviewed inline. Each replayed tree equals a merge of the
  topic heads into the tip. One staging job, macOS in uPortal CI run 42839007230, was cancelled
  before its first step and passed on its one re-run. The branch `feat/uportal-6` is pushed at
  this landing's commit straight after.
* **Nightly sets (coordinator, 2026-11-10):** started by hand on the integration branch for the
  first time since 2026-10-11. uPortal's DB integration with canaries, the copy tool's nightly
  legs and uPortal-start's CI and G-index passed. Migration equivalence 42823124306 failed in
  four jobs, three of them with Oracle, and Integration 42823115932 failed in the Firefox,
  WebKit and visual jobs and in one migration pair. The logs are not read yet.
* **Landing 14 (coordinator, 2026-12-05):** `fix/aggregation-zone-tests` (MOD-I450 to
  MOD-I452), staged on `staging/landing-14`. Tests and their recorded files only. The tip had
  turned red without a push: the runner's JDKs took time zone data 2026f, which changed Cuba's
  rules for a date the tests had recorded. Reviewed inline. The replayed tree equals the topic's
  code head `fcb5e7b45f`. The paragraph for UPGRADING-6.0 (MOD-I451) follows in the next
  landing, since a change to that file needs its own staging runs.
* **Landing 15 (coordinator, 2026-12-05):** staged on `staging/landing-15`. It merges upstream
  `master` at `f7f0ad4664` (MOD-I456, `notes/sync-upstream-2026-12.md`), makes the commit checks
  read only first-parent commits (MOD-I454), writes the ID token's audience as a string again
  (MOD-I455) and adds two paragraphs to UPGRADING-6.0 (MOD-I451, MOD-I453). SpotBugs 4.10.5
  stays out of the merge and follows as its own topic. An independent review passed the audience fix. In the commit
  check it found that a pull request's commits and a topic merged with a merge commit passed
  unread. This process has no pull requests on the fork and replays topics, so no commit has
  passed that way. The fix follows in landing 17.
* **Landing 16 (coordinator, 2026-12-05):** staged on `staging/landing-16` in both
  repositories. Each topic had an independent review:
  * `build/war-transform` (P5-m, MOD-I474 to MOD-I482): uPortal-start's opt-in transform of the
    portlet WARs for Tomcat 10.1, and its section in UPGRADING-6.0.
  * `refactor/persondir-copy` with the note of the Jakarta library spikes (MOD-I457 to
    MOD-I461). The portal stays on person-directory 1.8.16, as the owner chose (MOD-D61).
  * `test/plan-audit` (MOD-I465 to MOD-I470): the audit of the test plan and the tests for
    its first three gaps.
  * `fix/nightly-failures` (MOD-I462 to MOD-I464, MOD-I471 to MOD-I473): the PAGS export and
    the copy tool's length check on Oracle, and the select arrow in right-to-left locales.
  MOD-I483 records what the landing script did with landing 15's merge.
* **Landing 17 (coordinator, 2026-12-05):** staged on `staging/landing-17` in both
  repositories. Each topic had an independent review:
  * `ci/faster-builds` (MOD-I486 to MOD-I493, `notes/ci-faster-builds.md`): a topic push that
    changes only notes reuses an earlier pass, the CI matrix no longer cancels its other cells,
    the canaries run on a topic branch only when asked for, and jobs start from a read-only
    Gradle seed.
  * `build/spotbugs-4-10-5` (MOD-I494, MOD-I495): SpotBugs 4.10.5 and its 25 new findings.
  * The commit check (MOD-I496): the gap that the review of landing 15 found.
  * `ci/central-mirror` (MOD-I485, `notes/ci-central-mirror.md`): CI resolves Maven Central
    through Google's mirror, for the prototype only (MOD-D61). On staging the mirror step
    failed in uPortal-start's jobs that build uPortal, and two commits there fixed it
    (MOD-I497). A review passed both. MOD-I498 is the gap that remains.
  uPortal-start's rows for faster CI are MOD-I499 to MOD-I507, in its
  `notes/ci-faster-builds-start.md`. MOD-D63 records the owner's answers of the evening.
* **Landing 18 (coordinator, 2026-12-05):** staged on `staging/landing-18` in both
  repositories. Each topic had an independent review:
  * `feat/l2-regions` (S2, MOD-I512 to MOD-I516, `notes/l2-regions.md`): the query regions
    get their Hibernate 5 names, and a missing region fails the build.
  * `refactor/cache-api` (S3 and S4, MOD-I508, MOD-I509, `notes/cache-api.md`): the callers of
    Ehcache 2 move to Spring's cache API.
  * `fix/header-search-look` (MOD-I510, MOD-I511): the header search gets its 5.17 size
    back, as the owner chose (MOD-D61). The visual baselines are recorded again after this
    landing. MOD-I511 is fixed by the web component scale, which follows.
  * `fix/sign-in-session-race` (MOD-I517, MOD-I518, with MOD-I439): a request that
    arrives with the session id from before sign-in is refused (MOD-D61). On staging, three
    tests of `PortalSignInSessionTest` failed, since that test builds the filter itself and
    didn't set the new list of replaced ids. One commit fixed the test, and a review passed it.
* **Landing 19 (coordinator, 2026-12-05):** staged on `staging/landing-19` in both
  repositories. `ci/central-mirror-script-plugins` closes MOD-I498
  (`notes/ci-central-mirror.md`). On Gradle 9 the mirror's init script also covers a script
  plugin that has its own `buildscript` block. The file is the same in both repositories, and
  uPortal-start adds a test that runs two builds in one Gradle daemon. A review passed both
  halves.
* **Landing 20 (coordinator, 2026-12-05):** staged on `staging/landing-20` in both
  repositories. Each topic had an independent review. The topics that conflicted with landing 18
  were replayed onto it, and a review passed each resolution.
  * `test/dlm-layout-store` (MOD-I528 to MOD-I531, `notes/dlm-layout-store.md`): tests pin
    what the layout store reads, saves, imports and exports on each vendor. After
    `refactor/cache-api` the test context needed a Spring cache manager, which one commit adds.
  * `fix/layout-data-loss` (MOD-I529, MOD-I530, MOD-D63): the two layout bugs that those
    tests pinned are fixed.
  * `fix/layout-rename-missing-node` (MOD-I532 to MOD-I535): a layout action on a node that
    another session's save removed answers 4xx.
  * `test/copy-tool-values` (MOD-I522 to MOD-I527) and `fix/code-page-scan-order` (MOD-I521):
    the copy tool's value and generator fixes, and its code page check on an Oracle text key.
  * `feat/cache-invalidation-channel` (MOD-I519, MOD-I520): the invalidation channel of
    MOD-D56 as a module that the portal doesn't use yet.
  * `fix/resource-cache-control-header` (MOD-I484): portlet resources send `Cache-Control`.
  * `fix/web-component-rem-scale` (MOD-I552, MOD-D63): the web components scale their rem
    lengths by 1.4 on Respondr. This also fixes MOD-I511.
  * `refactor/p5-web-cleanups` (MOD-I536 to MOD-I540): the multipart resolver, interceptors,
    JSON view and HttpClient 5 changes that Spring 6 needs, and springfox leaves.
  * `refactor/resource-server-copy` (MOD-I541 to MOD-I545): uPortal has its own copy of the
    resource-server classes, and the page cache is gone.
  * `test/revive-ignored-tests` (MOD-I546 to MOD-I551): ignored tests of the portlet output
    cache, the cluster lock and the preference checks run again, with one cluster lock fix.
  * uPortal-start: the two-session specs (MOD-I553 to MOD-I557, in its
    `notes/two-session-specs.md`) and the replay entries for the changes above.
  * On staging, the replay reported the headers of a script that no version has: its 404
    now gets the expires filter's `public, max-age=0`. Replay entries now register that
    (MOD-I543), and the review of them found MOD-I564. A test of the invalidation channel
    failed twice on Java 25, since its wait could end before the other node's change
    arrived. One commit fixed the test, and a review passed it.
* **Landing 21 (coordinator, 2026-12-05):** staged on `staging/landing-21` in both
  repositories. `ci/leaner-topic-runs` (MOD-I558 to MOD-I560, MOD-D64,
  `notes/ci-leaner-topic-runs.md`): topic pushes run `CI` and `Workflow lint` only, a newer
  push cancels the older push run of a topic or staging branch, and `land-push.sh` checks
  workflow changes and refuses a merge of the integration branch. uPortal-start's rows are
  MOD-I561 to MOD-I563, in its note. A review passed both halves.
* **Landing 22 (coordinator, 2026-12-06):** staged on `staging/landing-22`. uPortal-start
  only: `fix/nightly-failures` records the phone baselines of the student home, admin home and
  portlet manager pages again, from the visual run on landing 20, where the old baselines
  had the navigation bar over the title. A review compared each image with that run's.
  MOD-I565 is still open.
* **Landing 23 (coordinator, 2026-12-06):** staged on `staging/landing-23`.
  `fix/portlet-lifecycle-import-in-place` (MOD-I567): a re-import of a portlet whose lifecycle
  didn't change keeps the lifecycle rows. The cluster check of a network split found it on
  landings 20 and 22. A review passed both commits and found MOD-I568. MOD-I566 came from the
  same run of landing 20 and is still open.
* **Landing 24 (coordinator, 2026-12-06):** staged on `staging/landing-24`.
  `fix/layout-concurrent-edit-of-shared-layout` (MOD-I566, MOD-I569, MOD-I570,
  `notes/layout-concurrent-edit-of-shared-layout.md`): a session locks the shared layout
  document while it adds, moves or deletes a node. Upstream has the same fault. A review
  passed the fix and the test.
* **Landing 25 (coordinator, 2026-12-06):** staged on `staging/landing-25`. uPortal-start
  only: `ci/check-workflows-script` (MOD-I571) adds `check-workflows.sh`, which
  `land-push.sh` and `Workflow lint` both run. A review passed it.
* **Landing 27 (coordinator, 2026-12-23):** staged on `staging/landing-27`:
  * Upstream `master` merged at `45f199c305` (MOD-I572). uPortal-start's upstream `master` has no
    new commit. The merge was first staged alone, as landing 26. GitHub had no macOS runner for its
    CI, twice, so that landing didn't happen.
  * `fix/cache-headers-on-missing-files` (MOD-I564, `notes/cache-headers-on-missing-files.md`), in
    both repositories. A review passed it.
  * `fix/layout-shared-document-locks` (MOD-I569, MOD-I570, `notes/layout-shared-document-locks.md`).
    A review passed the code, corrected the note, and found MOD-I573 and MOD-I574.

  Since landing 25 the owner opened two pull requests upstream: 3066, the audience of the ID token
  as a string, and draft 3067, which shows the progress of 6.0 and isn't for merging.
  NewsReaderPortlet merged pull request 450 on 2026-12-19 (MOD-I422). Issue 460 there is open.
* **Landing 28 (coordinator, 2026-12-23):** staged on `staging/landing-28`, in uPortal only. Each
  topic passed a review, and the commits that answered a review are folded into the ones they
  correct:
  * `test/invalidation-cluster-race` (MOD-I588).
  * A test of `fix/layout-shared-document-locks` that came after landing 27 was staged.
  * `refactor/spring-6-removed-apis` (MOD-I575 to MOD-I579, `notes/spring-6-removed-apis.md`).
  * `fix/web-component-dark-mode` (MOD-I580, `notes/web-component-dark-mode.md`).
  * `fix/missing-lifecycle-row` (MOD-I568, `notes/missing-lifecycle-row.md`).
  * `fix/admin-portlet-regressions` (MOD-I581 to MOD-I587, `notes/admin-portlet-regressions.md`).
* **Landing 29 (coordinator, 2026-12-23):** staged on `staging/landing-29`, in both repositories.
  Each topic passed a review:
  * `build/portal-on-jdk-21`: the portal needs Java 21 (MOD-I589, MOD-I590, closes MOD-I367,
    `notes/portal-on-jdk-21.md`).
  * `fix/layout-action-errors-r2` (MOD-I534, MOD-I535, MOD-I603 to MOD-I605,
    `notes/layout-action-errors.md`).
  * `refactor/spring-6-runtime-breaks` (MOD-I591 to MOD-I595, `notes/spring-6-runtime-breaks.md`).
  * `fix/portlet-admin-categories` (MOD-I596, MOD-I597, `notes/portlet-admin-categories.md`).
  * `build/jakarta-library-bumps` (MOD-I598 to MOD-I600, `notes/jakarta-library-bumps.md`). Two
    commits that removed and restored XStream are left out.
  * `refactor/remove-converted-portlets-r2` (MOD-I133, MOD-I601, MOD-I602,
    `notes/remove-converted-portlets.md`).
* **Landing 30 (coordinator, 2026-12-23):** staged on `staging/landing-30`, in both repositories.
  Each topic passed a review:
  * `refactor/password-hashes-without-jasypt` (MOD-I618, `notes/password-hashes-without-jasypt.md`).
  * `refactor/spring-security-6-preparation` (`notes/spring-security-6-preparation.md`).
  * `fix/page-after-sign-in-r2`: a page is no longer blank when a session signs in during its first
    requests (`notes/page-after-sign-in.md`).
  * `feat/admin-pages-foundation-r2`, `feat/admin-shared-pickers`, `feat/admin-groups-manager-r3` and
    `feat/admin-pages-tools`: the first admin pages without portlets (ADR 0012, MOD-I606 to MOD-I615,
    `notes/admin-pages-*.md`, `notes/admin-shared-pickers.md`, `notes/admin-groups-manager.md`).
  * `fix/layout-export-keeps-profiles`, with `test/oracle-equivalence-differences` in uPortal-start
    (MOD-I154, `notes/layout-export-keeps-profiles.md`).
  * `build/declare-test-inputs` (MOD-I616, MOD-I617, `notes/declare-test-inputs.md`).
  * `test/sqlserver-drop-in-use`, `docs/sqlserver-copy-advice` and `test/copy-source-unchanged`
    (MOD-I202, `notes/copy-source-unchanged.md`).
  * In uPortal-start, `test/admin-portlet-specs` with its corrections (MOD-I619 to MOD-I623), and
    `test/checks-fail-on-error-pages`.
* **Landing 31 (coordinator, 2026-12-23):** staged on `staging/landing-31b`, in both repositories,
  on top of landing 30, and pushed together with it. Each topic passed a review:
  * `fix/category-of-portlet-being-imported` (MOD-I623, MOD-I642, MOD-I643,
    `notes/category-of-portlet-being-imported.md`). Without it the browser tests of landing 30 fail
    now and then, so landing 30 doesn't land alone.
  * `feat/cache-provider-caffeine` and `refactor/user-types-without-jadira`, which
    replace Ehcache with Caffeine and remove Jadira (MOD-I426, MOD-I515, MOD-I655 to MOD-I660,
    `notes/cache-provider-caffeine.md`, `notes/user-types-without-jadira.md`).
  * `fix/group-changes-refresh-decisions` (MOD-I647 to MOD-I649,
    `notes/group-changes-refresh-decisions.md`). The review ran two connected portals.
  * Admin pages in place of the portlets Permissions Administration, User Administration, Attribute
    Swapper, Fragment Administration, Fragment Audit and Portlet Administration (MOD-I57, MOD-I628
    to MOD-I641, `notes/admin-*.md`).
  * `fix/config-window-focus` and `fix/configure-link-keyboard` (MOD-I624, MOD-I625, MOD-I644,
    MOD-I645).
  * `fix/portlet-parameter-without-value` (MOD-I626, MOD-I627), `fix/profile-import-without-layout`
    (MOD-I652 to MOD-I654) and `fix/list-portlets-while-one-is-deleted` (MOD-I651).
  * `fix/gallery-fewer-columns`: the Customize panel reduces a tab's columns again, and a moved
    portlet stays when its old column goes (MOD-I662 to MOD-I666).
  * The skin's `.gz` files come from the same build (MOD-I617, MOD-I646), and the workflows record a
    pass only when every job passed (MOD-I661).

  A first run on `staging/landing-31` came before Portlet Administration and the group changes. It
  found two unit tests and a spec that didn't fit every database, and a table and a list that were
  too wide for a phone. Commits of this landing correct them. The first run on `staging/landing-31b`
  found a cache test that counted too early, and headers of the portlet list that broke in the
  middle of a word at 320 px. Both are corrected. On `ec3c698712` (uPortal) and
  `1faeb1e723` (uPortal-start) each job passed but the one on a Mac (MOD-D65).
* **Landing 32 (coordinator, 2026-12-23):** staged on `staging/landing-32b`:
  * `ci/mac-nightly-only` (MOD-D65).
  * Admin pages in place of the portlets Tenant Manager and Translator (MOD-I667, MOD-I668,
    `notes/admin-pages-tenant-manager.md`, `notes/admin-pages-translator.md`).
  * A person lookup takes the user name literally.

  The first run on `staging/landing-32` failed for four reasons. Landing 32 fixes three of them:
  * `DaoQueryGoldenTest` had an outdated list of differences for the databases that ignore case.
  * uPortal-start's `install-browsers.sh` couldn't stop a hung `apt-get`, which runs as root and kept
    its lock.
  * uPortal-start's `config-window.spec.ts` pressed Enter before the window had the focus.
  * Portal Activity mixed two intervals (MOD-I671). This fix comes later.
* **Landing 33 (coordinator, 2026-12-23):** staged on `staging/landing-33b`, in both repositories:
  * Users can sign in while a fragment's owner has no layout, and keep their changes to that fragment
    (MOD-D66, MOD-I652, MOD-I673 to MOD-I679, `notes/sign-in-without-a-fragment.md`).
  * The first version of `layout.json` works again (MOD-I672, `notes/layout-json-v1.md`). The owner
    chose that over its removal.
  * Portal Activity counts one interval for all groups (MOD-I671).
* **Landing 34 (coordinator, 2026-12-23):** staged on `staging/landing-34`, in both repositories:
  * The attribute group API and `/api/ajax-success` answer with JSON, and `layout.json` escapes the
    names of parameters (MOD-I680, MOD-I681).
  * A profile whose theme has a stylesheet parameter can be exported (MOD-I682).
  * The upgrade guide says how to repair a damaged export of a layout (MOD-I674).
* **Landing 35 (coordinator, 2026-12-23):** staged on `staging/landing-35`, in both repositories:
  * The REST API answers 4xx, not 500, to requests that it can't use, and `/api/preferences` is gone
    (MOD-I683, MOD-I326, `notes/api-error-answers.md`).
  * Users can sign in after a group of a fragment's audience was deleted, and keep their changes to that
    fragment (MOD-I684).

  uPortal-start's landing 34 also corrects G-index, which failed there without a fault in the landing
  (MOD-I687).
* **Landing 36 (coordinator, 2026-12-24):** staged on `staging/landing-36`, in both repositories. It
  prepares the switch to `jakarta`, and the portal stays on `javax`:
  * Tests that fail on Spring 6.2 or Spring Security 6 now pass on both.
  * Spring keeps reading the error codes of the database after the switch (MOD-I691).
  * uPortal-start can deploy the transformed WARs, checks the Tomcat download against its SHA-512, and
    scans `jakarta` names (MOD-I68, MOD-I482, MOD-I688 to MOD-I690, `notes/before-jakarta.md`).
* **Landing 37 (coordinator, 2026-12-24):** staged on `staging/landing-37`, in both repositories. It
  fixes two old faults and makes two checks better:
  * Forgot Password works with sessions in Redis (MOD-I693).
  * A user who may not use the Portlet Marketplace gets pages again (MOD-I694).
  * In uPortal-start, the scan for removed APIs needs less memory (MOD-I692), and a test checks that
    each Tomcat version has its checksum.
  * The check of commit messages accepts a merge of the integration branch (MOD-I695).
* **Landing 38 (coordinator, 2026-12-24):** the switch from `javax` to `jakarta`, in both repositories
  at once. uPortal runs on Tomcat 10.1, Spring 6.2 and Hibernate 5.6 for Jakarta. uPortal-start
  transforms the portlet WARs. Both repositories have a `notes/jakarta-switch.md` (MOD-D67, MOD-D68,
  MOD-I481, MOD-I696 to MOD-I701).
* **Landing 39 (coordinator, 2026-12-24):** staged on `staging/landing-39`, in both repositories. It
  has the fixes that waited for the switch:
  * Exports and imports keep more of the users' layouts, and an export goes on after a failure
    (MOD-I698, MOD-I703 to MOD-I705, `notes/export-without-request.md`).
  * Sessions in Redis keep what a portlet sets while they are saved, and a session without a timeout
    stays (MOD-I706, MOD-I707).
  * Users without person attributes can sign in (MOD-I708).
  * Ratings answer 404 for a portlet that the user may not see (MOD-I709).
  * uPortal-start builds its Docker images again, and a workflow checks them (MOD-I717).
  * uPortal-start runs the portal on JDK 25 as well, and FindSecBugs knows the `jakarta` names
    (MOD-I697, MOD-I713, `notes/findsecbugs-jakarta.md`, `notes/guava-jre.md`).
* **Landing 40 (coordinator, 2026-12-24):** staged on `staging/landing-40`, in both repositories:
  * Sign-in: time limits for CAS and LDAP, a pause after a failure, and the user's changes to the page
    stay while a source doesn't answer (MOD-I685, MOD-I720 to MOD-I722, MOD-I742).
  * New tests sign users in through CAS and through an LDAP directory (`notes/cas-sign-in-tests.md`).
  * Sessions in Redis keep the state of portlets and the attributes (MOD-I733, MOD-I734).
  * Statistics count tabs apart and close their rows (MOD-I735 to MOD-I738).
  * Rating a portlet needs a sign-in (MOD-D69).
  * Groups, users and exports: MOD-I718, MOD-I729 to MOD-I732, MOD-I743.
  * Preparation for Hibernate 6 and Spring 7, without XStream (MOD-I598, MOD-I749,
    `notes/hibernate-66.md`).

### MOD-D54: servers clear their replicated caches after a healed network split

* **Decision (project owner, 2026-10-11):** when the JGroups channel reports a merge view (the two
  halves of a split rejoining), each server clears its replicated caches and reloads from the
  database. A normal join doesn't clear anything.
* **Why:** during a split each server misses the other's invalidations, so a portlet definition
  or a permission decision could stay out of date until its cache entry expires, up to six hours.
  The join fix (MOD-I210, more join attempts) covers restarts, not a real network split.
* **Cost:** a short burst of database load after a split heals.
* **Work:** `ccr-43ba0785-hzlrj5-cluster`, with a harness leg that splits and heals the two
  nodes and a seeded fault.

### MOD-D55: fewer CI jobs on each push and batch

* **Measured (2026-10-11):** six full runs took 391 runner-minutes. Jobs waited 16 to 123 minutes
  for a runner and then ran for 3 to 40. Each job waits on its own, so every job a push starts
  adds a wait. `npm ci` downloaded every package again in each of 16 Integration jobs
  (34 minutes). uPortal CI compiled the same code 10 times and installed Chromium 8 times. A
  3-second planning job held back the replay workflow's uPortal build for 44 minutes. G-index,
  at 39 minutes, is the longest job, and it ran on every uPortal-start topic push.
* **Changes that keep every test (coordinator):** cache npm and the Playwright browsers; run the
  web component tests, the JavaScript lint and SpotBugs in one uPortal CI job instead of each
  OS and Java job; make each planning job the first step of the job that needs its answer;
  split the long harness steps into timed phases so the next savings are measured.
* **Decision (project owner, 2026-10-11):**
  1. The Zulu and Corretto jobs run in the nightly run only. Each batch keeps Temurin 21 and 25
     on Linux, and Temurin 25 on macOS and Windows.
  2. A uPortal-start topic push runs G-index only when it, or the uPortal branch of the same
     name, changes persistence, SQL, the schema, the data files or G-index itself. A batch, a
     run started by hand and the nightly run always run it.
* **Cost:** a problem with one vendor's JDK shows up in the next nightly run instead of at
  landing. A G-index failure that a web component change causes shows up in its batch run,
  which then reverts that branch. The Session Timeout workload failures were found this way
  on a topic push.

### MOD-D56: the owner's decisions of 2026-11-08

* **Asked by the coordinator:** ten open questions from the day's reviews and landings.
* **Decisions (owner, 2026-11-08):**
  1. **P4-3, Q1 of `notes/p4-3-plan.md`:** Hibernate 5.6 first, on the Ehcache 2 cache (step S1),
     then Caffeine with an invalidation channel that uPortal owns for the provider switch. The
     coordinator's first topic is `-hibernate56`.
  2. **Upstream:** the fixes that released 5.17 needs too (MOD-I360, MOD-I361, MOD-I362, MOD-I399,
     MOD-I408 and MOD-I411) are split off and prepared for upstream from current upstream master.
  3. **CalendarPortlet and French (MOD-I400):** an overlay in uPortal-start that escapes the JSON
     in its JSPs, and a report to CalendarPortlet upstream.
  4. **The permission cache race (MOD-I403):** a cache bug, handled in the open as MOD-I310
     was. An issue or pull request upstream fixes it there.
  5. **MOD-I405:** wait for step S5 of the P4-3 plan.
  6. **MOD-I412:** remove the two uPortal 2.6 stylesheet keys in 6.0, and say so in UPGRADING-6.0.
  7. **MOD-I406:** a small topic after step S1 reads the layout before the stylesheet preference
     transaction starts.
  8. **One shared copy of the Gradle distribution in CI (MOD-I397):** not now. Revisit if GitHub
     release outages come back.
  9. **MOD-D37, the history rewrite:** now. First the work in flight is merged and both old heads are
     tagged. The new history is then built on the upstream units of item 2.
  10. **NewsReaderPortlet's shared news set (MOD-I422):** a pull request for NewsReaderPortlet,
      prepared from its upstream master. No known-flake row.

### MOD-D57: a landing passes the full matrix on a staging branch first

* **Decision (project owner, 2026-11-10):** reviewed topics are replayed onto a staging branch,
  `ccr-43ba0785-hzlrj5-landing-<n>`, in both repositories. The full job matrix runs there. The
  landing script refuses a tree that didn't pass, and the integration push then skips the slow
  jobs for that tree. Up to four topics can share one staging branch.
* **Why:** landings 8 to 10 each left the tip red from a job that topic pushes didn't run
  (MOD-I429, MOD-I430, MOD-I438), and running the full matrix twice is slow.
* **How:** `notes/ci-prelanding.md` has the marker, its limits and the landing steps. Agent
  guide section 11 has the steps in short.

### MOD-D58: semantic branch names on the fork

* **Decision (project owner, 2026-11-10):** the integration branch is `feat/uportal-6`. A topic
  branch is `<type>/<topic>` with a Conventional Commits type, and a staging branch is
  `staging/landing-<n>`. The same name is used in both repositories. The owner approved pushes
  to these names.
* **How:** `.github/scripts/branches.sh` holds the names. The old `ccr-43ba0785-hzlrj5` names
  are accepted until the old branches are deleted (`notes/semantic-branches.md`).

### MOD-D59: the Jakarta switch runs on Hibernate 5.6 first

* **Decision (project owner, 2026-11-10):** P6-1 changes `javax` to `jakarta` on Spring 6.2 with
  `hibernate-core-jakarta` 5.6.15. Hibernate 6.6 follows as a step of its own. ADR 0002 has the
  change.
* **Why:** a spike booted that pairing outside the portal, and Spring 6.0 to 6.2 are built
  against it. The cache provider switch comes before P6-1 either way, because Spring 6 dropped
  its Ehcache 2 support.
* **Open:** the portal itself has not run on it. That check is the first task of P6-1. The
  survey and the spike report are in `.claude/modernization/research/`.

### MOD-D60: CI decisions after the staging change

* **Decision (project owner, 2026-11-10):** the landing script doesn't get an override, so an expired
  marker means a new staging run. Topic pushes keep the three added jobs (Java 25, SQL Server
  2025, query budgets). The nightly and manual-only sets stay off staging branches and are
  started by hand.

### MOD-D61: owner decisions of 2026-12-05

* **Decision (project owner, 2026-12-05):** given on the progress board.
  * The commit checks read only the first-parent commits of a range, so a merge of upstream
    doesn't fail them (MOD-I454).
  * The coordinator lands work that is reviewed and green, and holds anything a site would
    notice for the owner.
  * A request that arrives with the session id from before sign-in is refused.
  * Swagger UI (springfox) is removed now.
  * The portal stays on person-directory 1.8.16 and takes a copy of the classes it needs. The
    15 resource-server classes are copied in too, without the page cache.
  * The ID token audience fix goes upstream as a pull request.
  * A layout action on a node that another session removed gets a 400. The edit that is lost
    in that case is recorded and not fixed.
  * The header search box gets its 5.17 size back, and the visual baselines are recorded again.
    The web components are scaled on their host elements, and the skin stays as it is.
  * The portlet resource caching header is fixed in the open.
  * CI may fetch from Google's mirror of Maven Central, for the prototype only. The published
    build files keep Maven Central.

### MOD-D62: which bundled portlets 6.0 drops

* **Open, for the project owner:** whether 6.0 stops bundling esup-filemanager,
  cas-proxy-test-portlet and ResourceServingWebapp 1.0.48. The WAR transform doesn't block any
  of them (uPortal-start `notes/war-transform.md`, step 5).

### MOD-D63: owner decisions of 2026-12-05, evening

* **Decision (project owner, 2026-12-05):** given in the coordinator's session.
  * The web components are scaled by 1.4 on a skin with a 10 px root.
  * Both layout data-loss bugs that the layout store's tests pinned are fixed. A deleted
    portlet dropped the nodes after it at the next save. A layout export dropped the
    preferences of a user's own portlets. The edit that two sessions can lose stays as
    MOD-D61 left it.
  * The coordinator may cancel the queued runs of a topic branch once the topic is reviewed
    and staged.
  * On MOD-D62 the owner asked what the steering committee wrote. Its minutes name none of the
    three. The answer is still open.

### MOD-D64: topic pushes run only the fast checks

* **Decision (project owner, 2026-12-05):** given in the coordinator's session. A push to a
  topic branch runs `CI` and `Workflow lint` only. A newer push cancels the older push run of
  the same topic or staging branch. The landing script checks workflow changes with actionlint.
* **Supersedes:** MOD-D60 for topic pushes. A topic push no longer runs SQL Server 2025 in
  uPortal, and in uPortal-start it no longer runs the query budgets or the uPortal build on
  Java 25. The staging branch of each landing runs all three, and so does a run started
  manually on a topic branch.
* **Why:** a topic's slow runs were repeated in full on its staging branch, and with about
  70 runs waiting for runners they held back the staging runs.

### MOD-D65: a landing doesn't wait for a Mac

* **Decision (project owner, 2026-12-23):** landings 27 to 31 go in without a Mac result, and
  `land-push.sh` runs without its check for complete staging runs. In landing 32 the macOS job moves
  to the nightly run in both repositories.
* **Why:** GitHub had no Mac for uPortal from landing 27 on, and none for uPortal-start in landings
  30 and 31. The jobs were cancelled before a test ran. An Intel Mac ran landing 30
  (`test/landing-30-mac-intel`), and both repositories passed. For landing 31 there was no Intel Mac
  either.
* **Afterwards:** the run of uPortal's integration branch got a Mac and passed on `1e93af5aac`.
  uPortal-start's got none.
* **Nightly run:** `CI` has no schedule. The coordinator starts it each night, with the nightly
  sets of the other workflows. A fault that only a Mac shows is found there and fixed before the next
  landing.

### MOD-D66: users can sign in while a fragment is missing

* **Decision (project owner, 2026-12-23):** users can sign in while a fragment is missing, but some
  can't change their layout then.
  * A user with changes to the missing fragment can't change the layout until the fragment is back or
    its audience leaves the user out. Users without such changes can.
  * After a reset of the owner's layout, users keep their changes until the owner's first save.
* **Known risks:** a change can drop the place of a portlet that isn't on the page, and the user
  wouldn't see that. After a reset, a new node can get the change to an old one with the same id
  (MOD-I677).
* **Work:** landing 33, `notes/sign-in-without-a-fragment.md`.

### MOD-D67: uPortal 6.0 has no CC/PP support

* **Decision (project owner, 2026-12-24):** CC/PP support is dropped in 6.0. A portlet that reads the
  CC/PP profile gets null, as it did without a CC/PP library.
* **Why:** the CC/PP API has no Jakarta release.
* **Work:** landing 38, `notes/jakarta-switch.md`.

### MOD-D68: uPortal 5 gets Tomcat 9 and uPortal 6 gets Tomcat 10.1

* **Decision (coordinator, 2026-12-24):** in uPortal-start, `uPortalVersion` chooses the platform. A
  released 5.x, or a site's own build of one up to 5.17.9, gets Tomcat 9 and its WARs stay as they are. Any
  other version gets Tomcat 10.1 and transformed WARs. `jakartaTransform` overrides the choice.
* **Why:** the jobs that compare 6.0 with 5.17.9 use both in one checkout.
* **Work:** landing 38, uPortal-start's `notes/jakarta-switch.md`.

### MOD-D69: rating a portlet needs a sign-in

* **Decision (owner, 2026-12-24):** a guest can't rate a portlet. `POST` answers 401, and `getRating` has
  no rating for a guest.
* **Existing data:** ratings that guests stored stay, and UPGRADING says how to remove them.
* **Work:** landing 40. A native reader hasn't checked the seven translations of the new message.

### MOD-D70: remove the older LDAP group store

* **Decision (owner, 2026-12-24):** uPortal 6.0 has no `LDAPGroupStore`. 5.17 keeps it.
* **Why:** it dates from 2002, was switched off by default and had no tests. SmartLDAP and PAGS cover the same
  needs, and UPGRADING describes the move.
* **Work:** landing 43. A new test checks that `compositeGroupServices.xml` names only classes that
  exist, also in its comments.

### MOD-D71: portlets get 5 times their timeout after a start

After a start, a portlet gets a multiple of its timeout for its first executions. The default goes from 20 to 5.
A stuck portlet with a timeout of 5 seconds then holds up a page for 25 seconds and not 100. In a test with 1 CPU
and 40 users at once, the slowest portlet needed 2.6 times its timeout. That test had no outside systems, so a
portlet that calls one when it starts can need more. Its site gives it a longer timeout or sets the old value.

### MOD-D72: run on Tomcat 11 before Spring 7

* **Decision (project owner, 2026-12-25):** uPortal 6 moves to Tomcat 11 in a landing of its own,
  before Spring 7. uPortal-start then refuses Tomcat 10.1 for uPortal 6. This replaces the Tomcat
  version in MOD-D68.
* **Why:** a failure then comes from Tomcat or from Spring, and we know which.
* **Limit:** uPortal 6 isn't released with Spring 6.2 on Tomcat 11. Spring's documentation for 6.2 ends
  at Servlet 6.0.
* **Checked:** MOD-I60 to MOD-I62 on Tomcat 11.0.30. All bundled portlets start and draw. The
  measurements are in `notes/tomcat-11.md`.

### MOD-D73: three more indexes for a large campus

* **Decision (project owner, 2026-12-25):** 6.0 adds an index on `UP_GROUP_MEMBERSHIP (MEMBER_KEY,
  MEMBER_SERVICE, MEMBER_IS_GROUP)`, on `UP_PERSON_ATTR (USER_DIR_ID)` and on `UP_LAYOUT_STRUCT (USER_ID)`.
  Other changes of the schema still need a decision of their own.
* **Why:** with 50,000 accounts and 200,000 memberships, the groups of a person, the attributes of a local
  account and the layout nodes of a user were each read without an index.
* **Limit:** the portal doesn't change the schema of an existing database. UPGRADING has the three
  statements. On SQL Server the index on the memberships helps fully once the text columns are `nvarchar`
  (MOD-D44).
* **Checked:** on PostgreSQL 18, MySQL 9.7, MariaDB 12.3, SQL Server 2025, Oracle 23.26 and HSQLDB 2.7.4.

### MOD-D74: 6.0 starts with a fresh database

* **Decision (project owner, 2026-12-27):** every site gets to 6.0 with a fresh database that the copy tool
  fills. An upgrade of the 5.17 database in place isn't supported.
* **Why:** the schema of 6.0 can then change without a script for each database.
* **Work:** landing 55 says so in UPGRADING.

### MOD-D75: the changes of the 6.0 schema

* **Decision (project owner, 2026-12-27):** 6.0 has the schema changes that `notes/schema-6-0-plan.md`
  lists.
* **Limit:** if a database forces a change that isn't in the plan, it needs a decision of its own.
* **Work:** landing 56.

## Issues

| ID | Area | Issue | Impact / plan |
| --- | --- | --- | --- |
| MOD-I1 | Persistence | Schema creation (`DataSourceSchemaExport`, `HibernateDbLoader`, `TableXmlHandler`, `FixedDatabaseMetadata`) uses Hibernate 4 APIs removed in 5.0: `Configuration.generateSchemaCreationScript`, `buildMapping`, `createMappings`, `Table.sqlCreateString`. `dataInit` depends on it. | Highest-risk persistence item. Rewrite on the `Metadata`/`SchemaManager` APIs, or move to Liquibase/Flyway (see MOD-Q4). |
| MOD-I2 | Portlets | All 37 built-in uPortal portlets use Spring Portlet MVC (`DispatcherPortlet`, `@RenderMapping`), which was removed in Spring 5.0. | Needs a forked or replacement Portlet MVC (such as PortletMVC4Spring), or a rewrite. |
| MOD-I3 | Portlets | Spring Web Flow portlet integration (17 portlet contexts, 26 admin flows) was removed in Web Flow 2.5. No Playwright spec exercises these flows. | Add Playwright coverage before touching them. Then fork the portlet integration or replace the flows. |
| MOD-I4 | Caching | Ehcache 2 is used directly in 58 files (`Element`, `SelfPopulatingCache`, search API), with JGroups replication and 184 cache regions. Spring 6 dropped Ehcache 2 support, and Hibernate 6 dropped hibernate-ehcache. | Move to JCache (Ehcache 3, or Caffeine plus a clustered option). |
| MOD-I5 | Persistence | Jadira usertype (Joda-Time mappings in events and cookies) does not support Hibernate 6. Joda-Time is imported in 86 files. | Move to `java.time` plus explicit column definitions that keep the existing column types. **Done** in landing 8, which removes Joda-Time and Jadira's Joda-Time types. Jadira's SPI stays for the user types listed in MOD-I414, which don't use Joda-Time. |
| MOD-I6 | Portlets | Apache Pluto 2.1.0-M3 and the portlet API are javax-only. The Portlet 2.0 API jar refers to `javax.servlet` only through `javax.servlet.http.Cookie`. | A namespace-transformed portlet API and Pluto may be feasible. Prototype on Tomcat 11. |
| MOD-I7 | Build | Gradle 6.9.4 cannot run on JDK 17+. google-java-format 1.7 and error-prone 2.3.4 fail on JDK 16+. | Phase 1. |
| MOD-I8 | uPortal-start | `javaVersionCheck` only accepts Java 1.8 and 11. Docker images use Java 8. | Phase 1 for uPortal-start. |
| MOD-I9 | uPortal-start | Tomcat 8.5 is end of life. The bundled CAS server is 3.6.0 on Spring 3.2 / Servlet 2.4. | Upgrade Tomcat. Replace or upgrade CAS (see MOD-Q3). |
| MOD-I10 | Environment | jitpack.io, api.adoptium.net, api.foojay.io, dlcdn.apache.org and the Playwright CDN are blocked in the prototype container. | Use the Ubuntu JDKs, archive.apache.org, and the pre-installed Chromium. |
| MOD-I11 | Docs | `AGENTS.md` says Hibernate 4.2.21, but the build uses 4.3.11.Final. | Fixed in phase 1. |
| MOD-I12 | Spring | uPortal-spring defines classes inside `org.springframework.*` packages, such as `ForwardingDispatcherPortlet` and `PortalPropertySourcesPlaceholderConfigurer`. | **Done** in landing 40. The last class left in a Spring package was `FixedXMLEventStreamReader` (MOD-I89). |
| MOD-I13 | Build | `uPortal-hibernate3-dialects` has no dependents in uPortal. Some portlets (Announcements, Bookmarks, Calendar, NewsReader) still declare it. | Keep publishing it until those portlets move, or tell adopters it is being dropped. |
| MOD-I14 | Persistence | 49 entities declare both `@SequenceGenerator` and `@TableGenerator` under the same name, with allocationSize from 1 to 10000. | Hibernate 6/7 resolve generators differently and validate increment sizes. Verify against real databases before changing anything. |
| MOD-I15 | Spring | 110 of 113 Spring XML contexts reference versioned XSDs (`beans-3.1` etc.), and 3 use `spring-security-4.2.xsd`, which Spring Security 5+ rejects. | **Fixed** on Spring 4.3: every context refers to the unversioned schemas ("refactor(spring): reference the unversioned spring xml schemas", MOD-D38). Mechanical change to unversioned XSDs. Can be merged early. |
| MOD-I16 | Portlets | Apache Pluto is retired. Apache Portals went to the Attic in Nov 2025, `apache/portals-pluto` was archived Oct 2025, and the last release, 3.1.2, is javax. The Jakarta Portlet 4.0 spec is unreleased, with no `jakarta.portlet` artifacts on Central. The only Jakarta port is Liferay "Plutonium" 4.0.0-M1, which has one maintainer and is not on Central. | Don't depend on upstream Pluto. Sakai is a precedent (PR #15141, merged 2026-10-09): it copied Pluto into its own tree and runs the `javax.portlet` API on `jakarta.servlet`. |
| MOD-I17 | Portlets | PortletMVC4Spring 6.0.0-M1 targets Spring 6.2 and Portlet 4.0 (which needs a Portlet 3+ container). There is no Spring 7 release, and it is not on Central past 5.3.4. | Not a drop-in replacement for the internal portlets on Pluto 2.1. Forking Spring Portlet MVC 4.3 (Apache-2.0) into uPortal is the likely path. |
| MOD-I18 | Portlets | Neither the Tomcat jakartaee-migration tool nor Eclipse Transformer renames `javax.portlet`. So a converted portlet WAR only links against a hybrid portlet API: `javax.portlet` compiled against `jakarta.servlet` (only `Cookie` is affected in Portlet 2.0). | The prototype spike tests deploy-time or build-time conversion of the bundled portlet WARs against a hybrid API + in-tree Pluto. |
| MOD-I19 | Soffit | `SoffitConnectorController` is itself a Spring Portlet MVC portlet. | Moving content to Soffit still needs the in-uPortal portlet container, or a rewritten connector. |
| MOD-I20 | Upstream | The published roadmap defines uP6 as Java 21 + Tomcat upgrade + converting external portlets to web components, and uP7 as dropping portlets. It also lists "Maven" (2025) and "Replace Gradle" (2028). An April 2025 uportal-dev thread (seen only via search snippets) revised uP6 to Java 17 on Tomcat 9 / javax. Renovate pins Spring < 5 and blocks Hibernate majors. A Spring 7 / Jakarta / Tomcat 11 6.0 merges uP6 and uP7 scope. | Needs community agreement before large PRs are merged. The decisions are proposed as ADRs, indexed in [`docs/developer/adr/README.md`](../adr/README.md) (MOD-D36). |
| MOD-I21 | Upstream | The owner has open upstream PRs that overlap phase 1: uPortal #2921 (Gradle 6.9.4 → 8.5, branch `build/gradle-8`), #2988 (sherter → Spotless, branch `refactor/spotless-migration`), and uPortal-start #681. | Phase 1 reuses their decisions. Then either update those PRs or replace them with the finer-grained series. |
| MOD-I22 | Upstream | `docs/architecture/subsystem-analysis.md` (PR #2917) already recommends: decomposing `uPortal-utils-core`; splitting `core-api` / `core-portlet`; extracting the rendering pipeline from Pluto; adopting Liquibase or Flyway, and turning the Soffit connector into a servlet filter. It estimates about 21k portlet-specific LOC. | Align workstreams with these "first moves" so the work reads as executing the agreed analysis. |
| MOD-I23 | Persistence | IDs on SQL Server / MariaDB: `PortalDialectResolver` forces `SQLServer2005Dialect`, and MariaDB is detected as MySQL, so neither supports sequences. So the `@SequenceGenerator`-named generators probably fall back to tables there (inferred from dialect behaviour, not yet checked on a real database). Hibernate 7.4's `SQLServerDialect` / `MariaDBDialect` always use native sequences. | **Confirmed by the P0-4 harness.** On SQL Server 2022, MySQL 8.4 and MariaDB 10.6/11.4, all 49 IDs are backed by one-row `UP_*_SEQ(next_val)` tables. HSQLDB, PostgreSQL and Oracle use 49 real sequences. All 49 `@TableGenerator`s are dead (no vendor has `hibernate_sequences`), and every sequence's increment equals its allocationSize. Fix: no-sequence dialect subclasses for SQL Server and MariaDB in P2/P6. |
| MOD-I24 | Persistence | For PostgreSQL `@Lob`, Hibernate 4.3 stored large-object OIDs in `text` columns, while 5.6.2+ generates `oid` columns. `vacuumlo` can delete large objects referenced only from `text` columns, which is data loss. | **Confirmed by the P0-4 harness.** `UP_RAW_EVENTS.EVENT_DATA` and `UP_ANALYTICS_EVENTS.EVENT_DATA` are `text` columns that hold LOB OIDs. After one portal run, `vacuumlo -n` reported it would remove 720 large objects that are still in use. `PREF_VALUE` is `varchar(100000)`, so it is unaffected today. Pin explicit column types, and warn adopters now (this already affects 5.17). **Done** in landing 56: the columns have the text itself (`notes/schema-6-0-plan.md`). |
| MOD-I25 | Persistence | `PortletPreferenceImpl.PREF_VALUE` is mapped as `@Lob` plus `@Type(StringType)`. Hibernate 6 removes that override, so the column would be treated as a CLOB. | Map it explicitly (`@JdbcTypeCode` / `columnDefinition`) so the existing column type stays the same. |
| MOD-I26 | Persistence | Hibernate 6.x/7.x change several defaults: native timezone storage (6.2), native booleans on Oracle 23, sequence naming (6.0), and the increment-size check (5.4). Each has a legacy setting. | Add a settings block in `hibernate.cfg.xml` that freezes 5.x behaviour, then remove settings one at a time behind tests. |
| MOD-I27 | uPortal-start | HSQLDB 2.5.1 (uPortal-start) is too old for Hibernate 6.2+, which needs 2.6.1+. uPortal itself uses 2.7.4. | Upgrade the uPortal-start HSQLDB with the toolchain work (WS2). |
| MOD-I28 | Tooling | The OpenRewrite Spring and Hibernate recipes are under the Moderne Source Available License, not Apache. They cover only mechanical renames, with nothing for 4.x→5.x or 7.2+. The `web.xml` recipe regex-replaces every `javax.`, including `javax.portlet`. | Use them as local tools only, and review every diff. Use Eclipse Transformer with custom rules for the namespace switch. |
| MOD-I29 | Spring | Spring Security 7's namespace handler rejects versioned XSDs older than 7.0. 3 files use `spring-security-4.2.xsd`. XML `request-matcher` only accepts `path` / `regex` / `ciRegex`. | **Fixed** on Spring 4.3: every context refers to the unversioned schemas ("refactor(spring): reference the unversioned spring xml schemas", MOD-D38). Switch to the unversioned XSD early. This is safe on 4.2. |
| MOD-I30 | Spring | From Spring 6.1, `-parameters` is required, or name-based XML `<constructor-arg name=...>` and implicit `@RequestParam` / `@PathVariable` names fail at runtime. | Add `-parameters` to the compiler options in phase 1. It is harmless on Spring 4.3. |
| MOD-I31 | Spring | Spring 7 makes Jackson 3 (`tools.jackson`) the default. Jackson 2 support is deprecated in 7.0 and slated for removal in 7.2. uPortal uses Jackson 2 in UserTypes, REST and JSON views. | Move to Jackson 3 in the Spring 7 step. Keep the persisted JSON format byte-compatible (`JacksonType` columns). |
| MOD-I32 | Spring | Spring Session 1.3 → 2.0 changes the JDBC schema and the module layout. uPortal uses the data-redis store. | Sessions are transient. Document that they are dropped at upgrade. |
| MOD-I33 | CI | `actions/setup-java@v6` removed the `adopt-hotspot` distribution that both CI matrices use. | Switch to temurin, zulu and corretto in the phase 1 CI change. |
| MOD-I34 | Logging | Possible latent bug, still to verify: SLF4J 1.7.36 is declared, but Logback 1.6.3 needs SLF4J 2.0.x. If 1.7.36 wins resolution, logging can silently do nothing. | Check with `dependencyInsight`, then fix in its own PR. |
| MOD-I35 | Runtime | Tomcat 9.0.x support ends 2027-03-31. A 9.1.x branch (no APR) gets releases until 2030-12-31. Tomcat 11.0.x needs Java 17. | uPortal-start moves to 9.0.x now (javax), then straight to 11 together with the Jakarta switch. |
| MOD-I36 | uPortal-start | No CAS server can share a Tomcat with javax uPortal: CAS 3.6 can't run on Jakarta Tomcat, and current CAS (7.3/8.0) is Jakarta-only. | Candidate: default to uPortal's local login (`SimpleSecurityContextFactory`, already enabled) and make CAS opt-in. CAS would run as a separate CAS Initializr overlay or container (MOD-Q3). |
| MOD-I37 | Search | Lucene 8 → 10.5 needs Java 21 and a reindex. Lucene 11 will need Java 25. | Rebuild the index on first start after upgrade. Document it. |
| MOD-I38 | Libraries | person-directory 3.0.1 (Spring 6, Java 17) has been dormant since 2022. jasypt has been unmaintained since 2019. commons-fileupload2 is still milestone-only. | Watch list. Plan Apereo-side releases or replacements. |
| MOD-I39 | Caching | Ehcache 3 has no JGroups/RMI replication. It clusters only via Terracotta. Infinispan (`infinispan-hibernate-cache-v66`, which covers Hibernate 6.6 and 7.1+) uses JGroups with invalidation, so it is the closest match to Ehcache 2 + JGroups. Caffeine is local-only. | Proposed: use Infinispan in clustered mode for Hibernate L2 (Caffeine or JCache for single-node), and JCache for Spring cache. Needs a spike. |
| MOD-I40 | Web Flow | Spring Web Flow 4.0.x (Spring 7) is maintained, but has had no portlet integration since 2.5. Liferay PortletMVC4Spring has a `webflow` module for Spring 6.2 only. | The 26 admin portlet flows need a forked portlet integration or a rewrite. Write Playwright specs for them first (WS3). |
| MOD-I41 | Tests | uPortal-start PR #692 (May 2026) reported "99 passed / 7 failed" for Playwright. | P0 has to make the baseline green before it can be a required check. This session's baseline run is checking it. |
| MOD-I42 | Spring | Jackson 3 changes default property ordering and date output. | Use a mapper configured with Jackson 2 defaults for `JacksonType` columns and the REST payloads. Add golden-file tests. |
| MOD-I43 | Persistence | Hibernate 7.4 needs at least PostgreSQL 14, MariaDB 10.6 and SQL Server 2014. | Adopter prerequisite. State it in the ADRs ([`docs/developer/adr/README.md`](../adr/README.md), ADR 0009) and in UPGRADING-6.0. |
| MOD-I44 | Security | cas-client 4.1 needs Java 21 and Servlet 6.1. | Use 4.0 at the Spring 6.2 checkpoint and 4.1 with Spring 7. |
| MOD-I45 | Logging | Spring 7 replaces `spring-jcl` with commons-logging 1.3, and uPortal bans commons-logging. | **Done** in landing 53: the build leaves out commons-logging, and `jcl-over-slf4j` answers for it. (`notes/spring-7.md`) |
| MOD-I46 | Runtime | Tomcat's newer defaults are lower: `maxParameterCount` is 1000 and `maxPartCount` is 50. | Set the connector values explicitly in uPortal-start. Add a large-form permissions spec. |
| MOD-I47 | Correction | The inventory said `XStreamMarshaller` and `PropertyPlaceholderConfigurer` were removed in Spring 6. That is wrong: both still exist in Spring 7.0. | Neither is a blocker, but still handle the placeholder escaping in 6.2 and the XStream `--add-opens`. |
| MOD-I48 | Portlets | PortletMVC4Spring 5.2.0 already runs on Pluto 2.1 in uPortal-start (SimpleContentPortlet PR #550). So the "Spring 5 + Portlet MVC replacement" step is split: first vendor Spring Portlet MVC 4.3.30 on Spring 4.3, then adapt it inside the Spring 5.3 bloc. | Supersedes the second atomic step in WORKSTREAMS.md. |
| MOD-I49 | Portlets | The javax→jakarta switch is atomic across repos. It covers uPortal, uPortal-start `shared/lib`, and every deployed portlet WAR, because a mixed shared classloader cannot work. | The WAR transform pipeline (WS9) is on the critical path before the switch. |
| MOD-I50 | Persistence | **Found by the prototype.** Since the Hibernate 4.3 upgrade, `hibernate*.cfg.xml` (via `hibernate.ejb.cfgfile`) is parsed through StAX. On the portal classpath that is Woodstox, which ignores Hibernate's local DTD resolver, and every startup then downloads `http://www.hibernate.org/dtd/hibernate-configuration-3.0.dtd`. Portals without access to hibernate.org fail to start, and 60 JPA tests fail offline. | **Fixed** in commit `5007322bc` (removed the DOCTYPEs, plus a Woodstox offline-parse regression test). Upstream candidate for 5.17.x. |
| MOD-I51 | Build | `com.github.ci-rt:google-visualization-java:release-1.1.3` exists only on jitpack, which is a supply-chain and availability risk. The sandbox blocks jitpack, so the prototype installed the jar from the official uPortal-webapp 5.17.9 WAR into `~/.m2`. | Replace it with a Central artifact, or vendor it. Track in WS12. |
| MOD-I52 | Environment | The sandbox gets HTTP 429 from Maven Central under load, and Gradle 6.9 doesn't retry. | Prototype-only workaround: an init script pointing to Google's Central mirror (scratchpad, not committed). |
| MOD-I53 | Runtime | `tomcatStop` leaves Tomcat running: two uPortal-owned worker threads (`pool-19-thread-1/2`) are never shut down, and Tomcat logs leak warnings naming the uPortal webapp. CI never notices. | **Fixed** in `0745364ca`. `PersonLookupHelperImpl` started up to 10 unnamed worker threads and never shut them down. One people search was enough to hang shutdown. The pool now closes with the Spring context, and its threads are named. Verified on a real portal with JDK 11 and 25. Upstream candidate for 5.17.x. |
| MOD-I54 | Tests | The web-proxy "no critical JavaScript errors" test passes by accident. It waits for "Example Domain", which matches the portlet title "Example Domain (test proxy)", not the proxied page. | Tighten the selector (P0-1). |
| MOD-I55 | Tests | The sandbox blocks three Playwright tests: web-proxy can't reach `example.com`, and two visual-resource-server tests fail because CKEditor 4.22.1's version check calls `cke4.ckeditor.com`. Feedback "renders feedback form" is flaky (post-login navigation race, 1 of 2 runs). | Sandbox check = all specs except those 3 environment-blocked tests. Consider `versionCheck: false` for CKEditor (it also stops nagging adopters). Fix the feedback race in P0-1. |
| MOD-I56 | Rendering | **Found by the new specs.** A focused transient portlet (`/p/<fname>`) is kept in session state, and every `*.uP` request resets it (`UserLayoutParameterProcessor` → `TransientUserLayoutManagerWrapper.setFocusedId(null)`). So a late AJAX request from the previous page (emergency alert, calendar, file manager) makes the next render come back without the portlet. This caused the feedback/calendar Playwright flakes. | The tests now wait for in-flight `*.uP` requests to settle. `loginViaPage` did not until uPortal-start 1c616b75e, and `cas-proxy-test.spec.ts` failed once that way (Integration job 114444272171). The underlying race is a product bug: upstream candidate, fix after 6.0. |
| MOD-I57 | Admin UI | **Found by the new specs.** User Administration "Create a User" saves, but the next page throws an NPE. A null lookup for the new username is cached for 15 minutes, so the account can't be opened and edited attributes look stale. | **Fixed** in landing 31 for the admin page, which goes back to its start with a message. **Open:** the cached lookup itself. (`notes/admin-user-administration.md`) |
| MOD-I58 | Admin UI | **Found by the new specs.** The editPermission breadcrumbs are action URLs used as plain links, so following one returns HTTP 405. Import/Export `delete.jsp` has broken markup that leaves the form covered and unclickable. | The specs work around both (keyboard submit). Upstream bugs. |
| MOD-I59 | API | `/api/entity` cannot delete groups or local accounts. | Spec cleanup goes through the UI. Possible API gap. |
| MOD-I60 | Portlets | **Spike B3 (Tomcat 11 only, critical).** 13 of 16 WARs bundle JSTL 1.1.2, which uses `javax/jakarta.servlet.jsp.el`, removed in Pages 4.0. Any JSP using `<c:set>` fails on Tomcat 11. Tomcat 10.1 is fine. | P5: upgrade JSTL to Apache Taglibs 1.2.5 / Jakarta Tags in uPortal and every bundled portlet before P7-1. |
| MOD-I61 | Portlets | **Spike B4 (Tomcat 11 only).** Spring 3.x WARs (Feedback, CAS 3.6, ResourceServingWebapp, esup-filemanager) fail on Tomcat 11 for the same reason. | P5: upgrade or retire them. A shared/lib jar that restores the removed `jakarta.servlet.jsp.el` classes worked in the spike. |
| MOD-I62 | Portlets | **Spike B2 (Tomcat 11 only).** NotificationPortlet (Spring Boot 1.5) fails to deploy, because Boot references `AbstractHttp11JsseProtocol`, which Tomcat 11 removed. | P5: one property that excludes Boot's embedded-container auto-config. |
| MOD-I63 | Runtime | **Spike B5 (JDK 25, critical).** JDK 25 disables XSLT extension functions by default, and uPortal's theme pipeline depends on them, so the portal is down on JDK 25. JDK 25 also tightens XML entity and depth limits. | **Fixed** in `9a2eea868`. `TemplatesBuilder` now enables `http://www.oracle.com/xml/jaxp/properties/enableExtensionFunctions` on its factory only, and the processor is the JDK's built-in XSLTC (`xalan/java` extensions). The fix was verified on JDK 11/17/21/25, and the guest and admin pages render on JDK 25 without the JVM flag. uPortal's XSL and the Woodstox-based import aren't affected by the JDK 25 XML limits. Upstream candidate. |
| MOD-I64 | Tooling | **Spike B1.** `icu4j-2.6.1.jar` (in Calendar and NewsReader) contains a corrupt class. The migration tool aborts the whole WAR because of it, so Tomcat's `legacyAppBase` deploy-time conversion can't handle these two WARs. | The transform pipeline needs a per-WAR `-exclude` list and must fail the build on a non-zero exit. |
| MOD-I65 | Tooling | The jakartaee-migration default TOMCAT profile also renames `javax.persistence`, `javax.transaction`, `javax.ejb`, `javax.mail` and the annotation classes. Each WAR is still self-consistent, so it works. A narrow profile needs about 20 lines of Java (`NarrowMigrate.java`), and it passed too. | P5-5: use the narrow profile. It rewrites fewer classes and leaves `javax.persistence.*` property keys unchanged. |
| MOD-I66 | Tooling | A removed-Servlet-API scanner must check linkage, not grep method names. The hard failures came from removed *classes* in signatures and exception tables, reached through Jasper tag introspection and Tomcat internals. | Prototype `JakartaLinkScan.java` (in research/spike-jakarta/scripts). Class-level hits predicted every hard failure. |
| MOD-I67 | Correction | MOD-I36 said CAS 3.6 cannot run on Jakarta Tomcat. In fact, once transformed it runs on 10.1 as-is, and on 11 with the shared/lib jar that restores the jsp.el classes. | CAS 3.6 can be a stop-gap through P6. Making CAS opt-in or external (MOD-Q3) is still right because CAS 3.6 is EOL. |
| MOD-I68 | Runtime | Tomcat 10.1/11 silently ignore `compressableMimeType` (uPortal-start `server.xml`) and `disableURLRewriting` (Feedback). Several WARs bundle `spring-test` and two JSTL implementations. | **Fixed** in landing 36. `server.xml` already said `compressibleMimeType`. FeedbackPortlet: MOD-I482. |
| MOD-I69 | Runtime | `DatabaseHealthChecker` creates a new thread pool on every health check and never shuts it down. | Small upstream fix. |
| MOD-I70 | Tests | Six uPortal-webapp tests create their own TransformerFactory (e.g. `XsltPortalUrlProviderTest`, `PortletDataUpgradeTest`), so they still fail on a JDK 25 test JVM. | Route them through `TemplatesBuilder` or enable the feature in test setup when the CI test JDK moves to 25. |
| MOD-I71 | Runtime | The person lookup workers never clear the request data they are handed, so idle threads keep a reference to the last request. | Minor leak. Upstream fix later. |
| MOD-I72 | Persistence | **Found by the P0-4 harness.** Master (Hibernate 4.3, unreleased 5.17.10) already differs from released 5.17.9 (Hibernate 4.2) on the same schema. The structure and constraint names are the same, but `UP_SEQUENCE` counters come out at 110 vs 60 (POOLED became POOLED_LO in #3012), `UP_PORTLET_PREF_SEQ` at 131 vs 121, and the PostgreSQL dialect changed from 82 to 81. | Check that 5.17.9 → 5.17.10 is safe for existing counters before 5.17.10 is released. The baselines are those of 5.17.9 since landing 60 (MOD-I919). |
| MOD-I73 | Persistence | On MySQL and MariaDB, 5.17 needs `lower_case_table_names=1` (the import scripts use `up_group`). MariaDB Connector/J needs `useMysqlMetadata=true`. On MariaDB, the dialect depends on the driver: through MySQL Connector/J, 10.6 gets `MySQL5InnoDBCompressedDialect` and `ROW_FORMAT=COMPRESSED` tables, while 11.4 doesn't. | Document this as adopter configuration. Hibernate 6/7's MariaDB dialect detection changes it again, so the harness has to cover both drivers. |
| MOD-I74 | CI | No GitHub Actions run has validated any modernization change yet. Both repos' `CI.yml` only trigger on `push`/`pull_request` to `master`, so pushes to the `ccr-*` branches don't run CI. Local required checks and static checks (actionlint and a YAML parse for `db-harness.yml`) are all that has run. | **Addressed:** commits `2a2289c3e` (uPortal) and `77d75ab28` (uPortal-start) add a prototype-only `ccr-*` push trigger. Both commits are marked to be dropped before upstreaming. CI now runs on every integration push. The DB harness workflow is left out until MOD-I72's baseline question is answered. **First real runs green (2026-10-10):** uPortal CI run 38055220426 passed all 5 matrix jobs (ubuntu temurin/zulu/corretto, windows, macos) with the DTD, XSLT and shutdown fixes, and so did run 38055604902. uPortal-start CI run 38055325542 passed (5 build jobs plus Playwright, including the new admin specs and the port changes against released 5.17.9). Note: superseded queued push runs get cancelled by the concurrency group, which is expected. |
| MOD-I75 | CI security | zizmor 1.30.1 (offline) flags every workflow in both repos: `unpinned-uses` (high) on every action, `artipacked` (checkout persists credentials), and `excessive-permissions` (top-level `contents: write` in uPortal-start `CI.yml`). The new `db-harness.yml` has the same findings. | CI-hardening commit per repo: pin actions to commit SHAs with version comments (Renovate updates the digests), `persist-credentials: false`, least-privilege `permissions:` (top-level `contents: read`; `contents: write` only on the dependency-submission job), and a zizmor + actionlint workflow so findings stay at zero. **Done:** `ebb11e0e2` (uPortal) and `ba38035e9` (uPortal-start). zizmor doesn't report any findings with the regular and pedantic personas (service images pinned by digest too). Workflow lint (zizmor online audits + actionlint) passed on GitHub for both repos. Also found: gradle/actions v6 defaults to a commercial cache provider, so both repos now set `cache-provider: basic`. Upstream candidate. |
| MOD-I76 | Environment | The prototype container has about 40 GB of writable allowance. Each uPortal-start worktree with a deployed portal takes 2 to 6 GB (Tomcat with ~16 exploded webapps, overlay WAR builds, HSQLDB, node_modules), and the shared Gradle home with four Gradle versions about 4.6 GB. The disk hit 99% twice. | Worktrees are removed right after merge. Unused Gradle distributions, DB images and volumes, and spike copies get pruned. Agents remove the containers and images they started, and `scratchpad/disk-guard.sh` must pass (≥ 6 GB free) before heavy steps. At most two portal-running agents at a time. |
| MOD-I77 | Correction | The research report says Tomcat's `maxParameterCount` default is 1000. Tomcat 9.0.122's code default is still 10000. The 1000 is set by the `server.xml` in its distribution. FeedbackPortlet's `disableURLRewriting` is already ignored on 8.5. | uPortal-start now sets `maxParameterCount=10000` and `maxPartCount=50` explicitly. |
| MOD-I78 | Data | NewsReader `dataExport` fails because a `.crn` file is missing from the portlet WAR. Pre-existing. | **Fixed in uPortal-start** (210a54842): the NewsReader overlay adds the missing export script. The fix in the portlet repository stays for 6.x (MOD-D13). |
| MOD-I79 | Dev DB | The HSQLDB `uPortal.lobs` file grows past 3 GB over repeated `dataInit` runs. | Have `dataInit` (or a clean task) remove the HSQLDB files. Small uPortal-start fix. |
| MOD-I80 | Runtime | Since JDK 24, `jaxp.properties` disables XSLT extension functions. `TemplatesBuilder` is fixed in code (MOD-I63), but 7 tests that build their own TransformerFactory need `-Djdk.xml.enableExtensionFunctions=true`, which Phase 1 sets on every test JVM. | Before the runtime moves to JDK 25 (by P6, MOD-D6), route those through `TemplatesBuilder` (MOD-I70) so adopters don't need the JVM flag. |
| MOD-I81 | Environment | The sandbox egress policy blocks `getbootstrap.com` (and `blog.getbootstrap.com`), including the LLM docs at `https://getbootstrap.com/llms-full.txt`. | The block wasn't bypassed. The same content was rebuilt from the official source repo on GitHub (`twbs/bootstrap` main @ `5c8346d`, package version 6.0.0-alpha.1): `site/src/pages/llms-full.txt.ts` concatenates the sidebar-ordered MDX docs, and a scratchpad script mirrors that by reading the files without running repo code. Result: 140 pages, 1.3 MB, at `scratchpad/bootstrap-docs/llms-full.txt`. WS14 and skin agents use it together with the Bootstrap skills. CI and developers can fetch the canonical URL directly. |
| MOD-I82 | Concurrency | **Found by multi-DB CI.** `JpaClusterLockDao.getClusterMutex` reads in the caller's transaction, creates the mutex in REQUIRES_NEW, then re-reads in the caller's snapshot. Under InnoDB REPEATABLE READ (the MySQL/MariaDB default) the new row isn't visible, so it throws "Failed to find or create ClusterMutex". 5 tests fail on mysql-8.4 and mariadb-11.4 but pass with READ COMMITTED. Real portals on MySQL/MariaDB hit this the first time each mutex is used. | **Fixed** (e9d76ba87): `getClusterMutex` finds or creates the row in its own REQUIRES_NEW transaction (and looks again in a new one after losing a creation race). `getLock`/`updateLock`/`releaseLock` call it before opening their own transaction and only read inside it. A locking read was rejected because PostgreSQL REPEATABLE READ and Oracle SERIALIZABLE still read from the snapshot. If an insert loses the race, it now rolls back explicitly; before, the DAO could return an id that was never committed. Tests: an HSQLDB MVCC/REPEATABLE READ regression test (all 4 cases fail on the old code) and `testLostCreationRace`. `testConcurrentLocking` now uses the default 60 s abandonment window, because MySQL stores lock timestamps in whole seconds (978fe4168). Upstream candidate. |
| MOD-I83 | DB harness | HSQLDB 2.7.4 (uPortal-start P1) names constraint-backing indexes after the constraint, where 2.5.1 used `SYS_IDX_*`. That shows up as 111 NAMES drift; STRUCTURE, DATA and GENERATORS are clean. | **Fixed** (uPortal-start 95ab621df): re-recorded; only names changed (111 constraint-backing indexes: 67 FK, 42 UK and 2 named). The harness doc records this as the one exception to "never re-record 5.17". |
| MOD-I84 | DB harness | Because Oracle sequences are cached, the current values read from metadata vary between runs (e.g. 1201/546/931 against a max id of 403). | **Fixed** (uPortal-start ac964c280). Only Oracle checks value > max(id) and increment = allocationSize. The other vendors are still compared exactly (no other vendor showed changing values). |
| MOD-I85 | uPortal-start | The CAS overlay hard-coded HSQLDB in `deployerConfigContext.xml`, so CAS login failed on other databases. The harness now drives it from `-PdbVendor`, but adopters switching databases still have to edit it by hand. | **Closed** by MOD-D40: uPortal-start no longer has a CAS data source. |
| MOD-I86 | Tests | `JpaVersionDaoTest` used `ALTER TABLE` forms that SQL Server and Oracle reject. | **Fixed** (portable DDL). No test is vendor-skipped. |
| MOD-I87 | Portlets | `ScopingPortletSessionImpl`'s SPR-9287 workaround matched on Spring's `DispatcherPortlet` class name. It serves every portlet, so after vendoring it has to match both names (uPortal's vendored class and Spring's class inside external portlet WARs). | **Fixed** in P3-1. Without the fix it would have stopped working silently for uPortal's own portlets. |
| MOD-I88 | Portlets | Web Flow 2.4.8 recognises portlet contexts only by Spring's own context class. Harmless today, because the flow executor is in the root servlet context. | Goes away when the flows are replaced (MOD-D18). |
| MOD-I89 | Spring | `FixedXMLEventStreamReader` has to stay in `org.springframework.util.xml`, because it extends a package-private Spring class, so MOD-I12 isn't fully closed. | **Done** in landing 40. Spring's own reader does the same now, so the copy is gone. |
| MOD-I90 | Runtime | Race: when a re-login swaps the session mid-render, `PortletPreferencesFactoryImpl.isGuestUser` can throw an NPE. Seen once. The baseline hit a similar race in a different class. | Related to MOD-I56 (transient focus state). Track it, and add a test when the rendering code is reworked. |
| MOD-I91 | uPortal-start | `dataImport` always fails, because `playwright.gradle` looks up a task that the overlay skips for that task name. The workaround is to invoke it as `dataImp`. | **Fixed in uPortal-start** (f7a29cdf1): `playwright.gradle` looks the skin task up with `findByPath`, so `dataImport` works under its own name. |
| MOD-I92 | Portlets/data | Bookmarks, Feedback and Notification create their tables on first start (hbm2ddl). That means a target database needs `dataInit` plus one portal start before the copy tool can fill it. | Document this in the copy-tool runbook. Long term, provide portlet DDL or let the tool create the portlet schema. |
| MOD-I93 | Portlets/data | The portlets share a `hibernate_sequence`, which is an auto-increment column on MariaDB. | Handled by copy-tool rules in uPortal-start. |
| MOD-I94 | Portlets/data | Notification and SimpleContent also store data in PostgreSQL OID LOB columns, so the `vacuumlo` risk (MOD-I24) extends to portlet tables. | **Checked** in landing 56: `vacuumlo` keeps this data, because the columns are of type `oid`. The copy tool handles them. |
| MOD-I95 | Persistence | On MySQL/MariaDB, 5.17 timestamp columns have no fractional seconds (34 columns), so PostgreSQL → MariaDB loses sub-second precision. The tool reports it. | The 6.0 schema uses `DATETIME(6)` / `TIMESTAMP(6)` on MySQL/MariaDB. **Done** in landing 56, with six digits. |
| MOD-I96 | Tooling | With externally supplied drivers, a driver also bundled in the jar caused a sealed-package error, and `DriverManager` rejected the class-loader-loaded drivers. | **Fixed:** drivers stay out of the jar and are instantiated directly. |
| MOD-I97 | Persistence | **Found by the harness on Oracle.** `SQLNextExceptionLoggerAspect` called `initCause` on Oracle's `BatchUpdateException`, whose cause is already set (to null). That threw `IllegalStateException` and hid the ORA-00001 constraint error, so two duplicate-name portlet-list API specs got 500 instead of 400. | **Fixed** (7ded7362d): the aspect logs the next exception instead of chaining it. A unit test reproduces the exact CI error on the old code. Upstream candidate. |
| MOD-I98 | CI | uPortal CI run 38072243202 (179e11d66) failed on Windows only, because Maven Central returned HTTP 403 for `spring-core-7.0.9.pom` while resolving the copy tool's Spring Boot 4 dependencies. The next run, with the same build files, was green on all 8 jobs. On the prototype branch, setup-gradle's cache is read-only (it writes only on the default branch, which the fork never builds). Every job then downloads everything from Central and is exposed to its rate limits. | The cause is external and doesn't need a code change. If it recurs, let setup-gradle write the cache on push builds of the integration branch (push events only, never PRs, to avoid cache poisoning), and recheck with zizmor. Upstream runs on `master` get a written cache and are unaffected. |
| MOD-I99 | Concurrency | **Found by the runtime matrix.** MariaDB 11.6+ defaults to `innodb_snapshot_isolation=ON`, so under REPEATABLE READ an update of a row that changed after the transaction read it fails with "Record has changed since last read in table 'UP_MUTEX'". `JpaClusterLockDao` locks optimistically (read, then update where the version is unchanged), so a server that lost the race for a mutex got that error instead of no lock. `testConcurrentLocking` failed on MariaDB 12.3, the 6.0 runtime (runs 38075062798, 38076433637). | **Fixed** (05f40ce45): the DAO's own transactions run under READ COMMITTED. A lost race is then a version mismatch again. `testLockTakenBetweenReadAndUpdate` fails on the old code on MariaDB 12.3 (run 38079129765) and passes on all five servers (run 38079947750). Upstream candidate. Other read-then-update code on MariaDB 11.6+ needs the same review. |
| MOD-I100 | api-rest | **Found by SpotBugs.** `EntityService.java:221` uses `&&` where `\|\|` is meant, so a null entity type with an ID set throws an NPE at :225. | **Fixed** (8dcab6efd): returns null when the type is unknown or the ID is blank (`\|\|`). `EntityServiceTest`: the unknown-type and null-type cases threw the NPE at :225 on the old code. Upstream candidate. |
| MOD-I101 | io-types | **Found by SpotBugs.** `ExternalPortletDefinitionUnmarshaller.java:243` compares `Calendar.equals(Date)`, which is always false, so lifecycle entries meant to get the current time keep the placeholder date on import. | **Fixed** (20b19918e): compares the Calendar's instant (`getTime()`) with the placeholder. `ExternalPortletDefinitionUnmarshallerTest` imports a MAINTENANCE entry with the placeholder. On the old code the entry kept 1999-12-31 and sorted before PUBLISHED, and the portlet left maintenance mode. Upstream candidate. |
| MOD-I102 | rdbm | **Found by SpotBugs.** `EntityManagerCacheImpl.java:213–232` logs that its per-thread map is missing, then dereferences it anyway (NPE). | **Fixed** (5ab591f23): returns after logging (the cache purge still runs first). `EntityManagerCacheImplTest`: all 3 cases threw the NPE on the old code. |
| MOD-I103 | core | **Found by SpotBugs.** `PropertiesManager.java:85–91` publishes an empty `Properties` before loading it, while `getProperty` (:110, :129) initialises lazily without a lock. Concurrent first calls can get a spurious `MissingPropertyException`. | **Fixed** (044e79e0f): loads into a local `Properties` and publishes it into a volatile field under a private lock, read through a double-checked `getProps()`. `setProperties` uses the private lock too. `PropertiesManagerConcurrencyTest` holds the first caller inside the load (its own class loader serves a blocking portal.properties stream): the old code failed 20 of 20 runs with the spurious `MissingPropertyException`, the fix passes 20 of 20. Upstream candidate. |
| MOD-I104 | core | **Found while tracing MOD-I90.** `BasePersonManager.java:158` reads the `guestUserIds` HashMap without the lock its writer holds. | **Fixed** (f213dcad5): a `ConcurrentHashMap`, and writes are still made under the lock. `BasePersonManagerTest` (8 threads, 40 guests, 25 fresh managers; one lookup per guest; a missing guest account isn't cached) guards the behaviour, but the race needs a read during a resize and can't be forced, so it also passes on the old code. Related to MOD-I90. |
| MOD-I105 | utils | **Found by SpotBugs.** `ComparableExtractingComparator.java:53` throws an NPE when only the first value is null. `PortletWindowRegistryImpl.java:554`'s error message prints the null entity instead of its ID. | **Fixed** (f90ebac9e). A null comparable sorts first, in both argument orders, and the message prints `portletEntityId`. `ComparableExtractingComparatorTest` (3 of 5 cases threw the NPE on the old code) and `PortletWindowRegistryImplTest` (the old message said "for null"). |
| MOD-I106 | Build | uPortal-webapp's `npmInstall` still rewrites `package-lock.json`, because c0d9c16ca switched only the root build to `npm ci`. | **Fixed** (bddc4f315). The webapp is an npm workspace of the root, so its npmInstall is disabled and depends on the root's `npm ci`, which installs the webapp's packages too. (`npm ci` in the webapp directory would empty the root's node_modules and install 19 of 805 packages.) Before: `:uPortal-webapp:npmInstall` added 10 lines to package-lock.json. After: a clean `:uPortal-webapp:build -x test :npm_run_lint-js` leaves `git status` clean. uPortal-start's root node block still runs `npm install`, which rewrites its lockfile too (8 `peer` flags under npm 11). It is not changed here. |
| MOD-I107 | uPortal-start | With `org.gradle.parallel=true` (the default), `dataInit` ran the overlays' data tasks in parallel. On SQL Server, the portlets' concurrent Hibernate schema updates deadlock on the catalog. Calendar and Announcements were "chosen as the deadlock victim" (G-migrate run 38076314198). Any `portalInit` on SQL Server can hit this. Pre-existing. | **Fixed** (uPortal-start 015cbbc2f, comment fixed in 74721a63d): a shared build service with `maxParallelUsages = 1` runs the data tasks one at a time. |
| MOD-I108 | uPortal-start | On SQL Server the Feedback portlet never starts. It bundles Hibernate 3.2.7, which has `SQLServerDialect` but not the `SQLServer2005Dialect` that `global.properties` names for every portlet, so it never creates `FEEDBACK_STORE`. Every SQL Server database had 113 tables instead of 114, and 5 G-migrate pairs into SQL Server 2025 failed planning (run 38080746162). Pre-existing. | **Fixed** (uPortal-start b06d565f1): vendor files can set `portlet.<file>.<key>`, which `tomcatConfig` writes to `${portal.home}/<file>.properties`. The SQL Server vendors give Feedback `SQLServerDialect`. README tells adopters to do the same. |
| MOD-I109 | Copy tool | Copies from SQL Server into MySQL or MariaDB failed verification on 5 tables with timestamps (run 38080746162). The copy truncates a `datetime` such as `.997` to the target's whole seconds, but when a side was SQL Server `datetime` the hash put values on SQL Server's 1/300 s grid instead of the pair's lower precision. | **Fixed** (7710f8699): grid first, then the pair's precision. A unit test fails on the old code. |
| MOD-I110 | CI | GitHub keeps only the first 4096 characters of a workflow-command annotation, and 10 per type per step. Property values also end at `,` and `:`. A re-run attempt copies the jobs it does not repeat, without their annotations. | The harness splits snapshots into 4000-character notices (about 8 per vendor). `fetch-ci-snapshot.sh` reads every attempt, and titles are escaped. |
| MOD-I120 | Persistence | **Found by P2 on the upgrade path.** Hibernate 4.3 applied `@Type(nullSafeString)` to map keys as well as values, so existing rows store keys such as `_externalId`. 5.2 applies it to values only, so upgraded portals lost their tab externalIds (`/f/welcome` redirected to login). Fresh-install tests didn't notice, and the harness DATA check counts rows, not values (MOD-I126). | **Fixed in P2-2:** `@MapKeyType` on the four affected collections, plus stored-format tests. The dataExport data-equivalence check (MOD-D29 item 1) is the required check that catches this class of bug. |
| MOD-I121 | Tests | Hibernate 5.2's `BatchFetchQueueHelper` assertion fails at random under `-ea` when `PortletPreferencesImpl` is join-fetched. | Tests run with that assertion disabled, as production does. Recheck on 5.6/6. Rechecked on Hibernate 5.6.15 on 2026-11-10 (`notes/hibernate56.md`). |
| MOD-I122 | Persistence | Rollback-only commits fail differently in 5.2. | `JpaClusterLockDao` rolls back explicitly. Keep MOD-I82 and reconcile with MOD-I99 (`05f40ce45`) at rebase. |
| MOD-I123 | Persistence | 5.2's defaults (dialects, naming, id optimizers) would change the schema. | Frozen in `hibernate.properties` (MOD-D33). The 6.0 schema and copy tool (MOD-D11) replace the freeze block later. |
| MOD-I124 | Build | Smaller 5.2 upgrade issues: `@Index` on a one-to-many is rejected, Javassist 3.22 fails on JDK 21, dom4j and Ehcache were each on the classpath twice, and the dialect lookup failed after the SessionFactory closed. | **Fixed in P2-2.** |
| MOD-I125 | Runtime | New 5.2 log noise: HHH000112, HHH000482, and empty `AggrEvents.AggrEvents.*` query-cache regions. | Quiet or fix in P4-3 (Hibernate 5.6 + JCache regions). Rechecked on Hibernate 5.6.15 on 2026-11-10 (`notes/hibernate56.md`). |
| MOD-I126 | DB harness | Harness gaps: DATA counts rows only, `--skip-init` snapshots before deploying, the post-portal LOB report ignores `-PdbPort`, and `--portal` doesn't deploy resource-server. | DATA: `tests/db/equivalence.sh` (uPortal-start d2d0ce7fd, MOD-D29 item 1) compares exported values, in place and through the copy tool. The other three are small uPortal-start fixes. |
| MOD-I127 | Runtime | `TransientPortletEntityDao` throws an NPE on `layout.json` requests with user=null. It appeared in 3 runs after P2 was rebased onto `22bdf2b23` and in none of 6 before. The tests still pass. | Compare with a 4.3 portal on the same ccr commit to find whether P2 or a ccr change causes it (candidates: MOD-I82, MOD-I97). The HTTP replay workstream should also show it. |
| MOD-I130 | Security | **Found by WS14.** Every legacy endpoint under `/api` is exempt from CSRF (`PortalCsrfSecurityRequestMatcher` ignores `/api.*`), although browsers call them with the session cookie: `/api/layout` (add, move and remove layout nodes, favorites), portlet lists, permissions. The web-component channel spec adds and removes channels through `/api/layout` without a token. | **Fixed** (owner's decision, 2026-10-11: protect every endpoint and accept the break) by uPortal "fix(security)!: require the csrf token on the legacy rest apis". Every POST, PUT, PATCH and DELETE under `/api` needs the token. Exempt: requests with `Authorization: Bearer`, `/api/v5-5/oauth/token`, `/api/v5-1/userinfo`, the Swagger UI, `/Login` and `/Logout`. `/api/updatePermission` changed permissions on a GET and is POST now. Respondr pages have `_csrf` and `_csrf_header` meta tags (part of the theme cache key), and `up.csrfHeaders()` sends the header from modern-favorite.js, modern-layout-preferences-persistence.js, modern-fragment-permissions-manager.js, modern-uploader.js, modern-entity-selector.js, portal-analytics.js and the editPermission, deletePermission, ImportExport delete and Marketplace entry JSPs. Outside clients that now fail, both archived, so nobody will update them: uPortal-home `web/src/main/webapp/my-app/layout/services.js` (addPortlet, removeByFName, movePortletAjax with `useOldLayout` on) and `my-app/marketplace/services.js` (saveRating), and uportal-app-framework `components/portal/settings/services.js` (chooseSkin) and `components/portal/misc/services.js` (addToHome). Adopters still running them must change their copies to send the token or a Bearer token, or stop using those calls (UPGRADING-6.0.md). uPortal-web-components send Bearer tokens and keep working. Tests: `PortalCsrfSecurityRequestMatcherTest` runs Spring's CsrfFilter over 20 endpoint requests, and uPortal-start `tests/api/csrf.spec.ts` checks 15 endpoints (403 without the token, another status with it), another session's token, a Bearer token and the userinfo exemption. CI: uPortal CI 38118470010 (full matrix), uPortal-start CI 38118477579 and Integration 38118476392 (attempt 2; attempt 1's postgres-18 Playwright job 114413716154 failed with MOD-I192 and its re-run passed), all green. |
| MOD-I131 | Favorites | `FavoritesUtils.getDuplicateFavoritesByFNameToDelete`, behind the Options menu's "Remove from my favorites", compared fnames with `==` (also in the SpotBugs baseline as ES_COMPARING_PARAMETER_STRING_WITH_EQ). | **Fixed** ("fix(favorites): compare fnames by value when unfavoriting") with a regression test that fails on the old code. The baseline entry is dropped ("build(spotbugs): drop the fixed FavoritesUtils finding from the baseline"). Upstream candidate. |
| MOD-I132 | UI | **Found by axe in the WS14 Vitest browser tests.** Bootstrap 6.0.0-alpha.1's default tokens fail WCAG AA in light mode: links and primary buttons 3.56:1, danger buttons 4.41:1, subtle alerts 3.12:1 to 3.65:1. | The web components' shared stylesheet overrides `--link-color`, `--primary-bg`, `--danger-bg` and the alert text colour, with a contrast regression test ("feat(favorites): add up-favorites web component"). The skin migration (MOD-D21) needs the same overrides. Report it upstream to twbs. |
| MOD-I133 | Data upgrade | The XML import upgraders (`XsltDataUpgrader`) only run for data versions without an importer, so converting portlet-definition 4.0 to 4.0 can't be an import upgrader. The copy tool's rules (MOD-D28) rename, skip and transform tables and columns, but can't add rows or rewrite rows picked by content (a portlet type, a definition's descriptor and parameters). The MOD-D18 "import upgrader plus copy-tool rule" for Favorites isn't built. | **Fixed** in landing 29: the importer and the copy tool convert the definitions of replaced portlets with one class of rules. A new data version isn't needed. (`notes/remove-converted-portlets.md`) |
| MOD-I134 | DB harness | **Found by the hsqldb harness.** A quickstart data change moves DATA and GENERATORS. Publishing Favorites as a Web Component channel (uPortal-start "feat(data): render favorites as a web component channel") adds one `UP_PORTLET_TYPE` row (and sequence value) and two `UP_PORTLET_DEF_PARAM` rows. STRUCTURE and NAMES don't drift. Every later portlet conversion moves data the same way. | **Addressed (coordinator decision, 2026-10-11):** the 5.17 baselines stay as recorded. `tests/db/snapshots/5.17/intended-changes.txt` lists `UP_PORTLET_TYPE rows +1` and `UP_PORTLET_DEF_PARAM rows +2`, and `dbVerify` adds the deltas to every vendor's baseline before comparing (uPortal-start "test(db): let the harness accept listed data changes"). A found entry is a notice. Any other drift fails, and so does a listed change that a run doesn't show. Each later conversion adds its rows to the list. |
| MOD-I135 | CI | uPortal-start `CI.yml` runs the full Playwright suite against released uPortal 5.17.9. Data and specs that need unreleased uPortal fail there: with the WS14 data and specs (uPortal-start "feat(data): render favorites as a web component channel" and "test(e2e): cover the favorites web component and the channel type"), 5.17.9 has no `WebComponent` portlet, `/api/v6-0/` or `/webcomponents/`. There the Favorites channel shows an error and the seven new tests fail. `integration.yml` (uPortal built from source) runs them on the matching uPortal. | **Decided (coordinator, 2026-10-11):** CI.yml skips its released-uPortal Playwright job on every `ccr-*` branch (uPortal-start "ci(prototype): skip the released-uportal playwright run on ccr branches"). Integration runs the suite there against uPortal built from source. Ordering rule: a uPortal-start change that needs a new uPortal lands after that uPortal release, so upstream the job keeps running on master and pull requests. |
| MOD-I136 | Tests | uPortal-start `npm run lint` fails on `tests/db/migrate/matrix.mjs` (8 `no-undef` errors for `console` and `process`): `eslint.config.js` declares globals for TypeScript files only. The linter runs in `./gradlew playwrightRun`, which no workflow calls. | Add Node globals for `*.mjs` in `eslint.config.js`. |
| MOD-I137 | DB harness | **Found by the WS14 hsqldb harness run.** `dataInit` runs the import in a Spring context that also starts uPortal's scheduled event-aggregation jobs. On this loaded machine the context took 2 min 47 s to start, and the jobs ran after the tables existed. Before the snapshot they filled the date and time dimensions (365 and 1440 rows) and wrote rows to `UP_MUTEX` (4) and `UP_EVENT_AGGR_STATUS` (2). The harness reported these as DATA and GENERATORS drift. Faster runs (CI, the earlier local run) take the snapshot first. | Turn the aggregation jobs off in the import context, or snapshot right after the import ends. Harness owners (DB matrix). |
| MOD-I140 | Analytics | **Found by the analytics goldens.** With the portal JVM in a zone with DST, events in the repeated autumn hour are dropped from the sub-day aggregations. The date and time dimensions hold local wall-clock time, so 01:00 to 02:00 EST maps to the same aggregation row as 01:00 to 02:00 EDT, which is already closed. `LoginAggregationImpl` and the other aggregations log "is already closed ... will be ignored". In `aggregation/America_New_York.txt` the HOUR rows of 2025-11-02 sum to 6 logins while the DAY row counts 8. A UTC JVM is unaffected. | **Owner (2026-10-11): fix in 6.0.** Queued until P2 is merged, because it changes the event aggregation code that P2 touches. The fix stores the time dimension in UTC or with its offset, and re-records the New York golden on purpose. Characterised, not fixed: the goldens pin 5.17's behaviour. The fix belongs with the java.time move (UTC dimensions, or the offset in the time dimension) and re-records the New York golden on purpose. **Design chosen (option B, the UTC offset in each aggregation row's natural id). The schema part waits for the 6.0 schema step (MOD-D11).** A test that shows the repeated-hour gap is on the integration branch (`notes/persistence-fixes.md`). |
| MOD-I141 | Persistence | **Found by the entity round trip.** `java.util.Date` columns mapped as timestamps are written as JVM-local wall-clock time. The stored value depends on the JVM zone, and an instant in the repeated autumn hour reads back an hour late under America/New_York (2026-11-01T05:30Z, 01:30 EDT, comes back as 06:30Z). Affected: `ClusterMutex.lastUpdate` and `lockStart`, `PortletLifecycleEntryImpl.date`, `PortletList.createdOn` and `updatedOn`, `LocalAccountPersonImpl.lastPasswordChange`. The Jadira `DateTime` columns (`databaseZone=UTC`) are not affected. | **Owner (2026-10-11): fix in 6.0.** The columns listed above become `Instant` with `hibernate.jdbc.time_zone=UTC`, so they hold UTC clock time. The copy tool converts 5.17's local clock values using the source server's zone, given as an input. Values written in an autumn repeated hour are already ambiguous in 5.17. The conversion picks one reading, and `UPGRADING-6.0.md` documents it. Queued after P2. Characterised in `roundtrip/*-America_New_York.txt`. From P2 on, keep `hibernate.jdbc.time_zone` unset until these columns move to `Instant` stored in UTC, and re-record on purpose then. **Fixed (persistence-fixes branch).** The listed columns and `ClusterMutex.lockEnd` (MOD-I220) are `Instant` with `hibernate.jdbc.time_zone=UTC`. `TimeDimensionImpl.time` binds with the JVM zone (MOD-I221). The copy tool's `--target-profile 6.0` converts 5.17's values with `--source-zone`. A value in the repeated autumn hour takes the earlier offset (`UPGRADING-6.0.md`). The uPortal-start side (G-migrate and equivalence pass `--source-zone`) is the e2e agent's. The start marker waits for the 6.0 schema step. |
| MOD-I142 | Portlets | **Found by the query goldens.** `JpaPortletDefinitionDao.searchForPortlets(term, true)` upper-cases the term but not the name and title it is compared with, and does not escape `%` or `_`. The partial search (the groups `PortletDefinitionSearcher`) finds only upper-case names on HSQLDB, PostgreSQL and Oracle, and matches case-insensitively on MySQL, MariaDB and SQL Server. `STARTS_WITH` and `ENDS_WITH` searches also behave as `CONTAINS`, because the DAO wraps the term in `%` on both sides. | **Owner (2026-10-11): fix.** Compare `upper()` on both sides, honour starts-with and ends-with, and escape `%` and `_`. Re-record the query golden on purpose. Characterised per vendor (`QueryVendorDifferences`). Fix with `upper()` on both sides and an escape character when the portlet search is reworked, and re-record then. **Fixed (persistence-fixes branch).** `upper()` on both sides, starts-with and ends-with honoured, `%` and `_` escaped with `!`, `[` escaped on SQL Server only (MOD-I223). An exact search is case-sensitive on every vendor (an `upper()` query, then an exact filter in Java). The vendors agree in the query golden, and the `QueryVendorDifferences` entries are gone. |
| MOD-I143 | Persistence | **Found by the query goldens and the round trip.** `LocalAccountPersonImpl.attributes` is an eager `FetchMode.JOIN` bag over the indexed `values` list. A loaded person repeats each attribute once per value, and `JpaLocalAccountDaoImpl.getAllAccounts()` returns one row per attribute value (7 for 3 accounts). `getAttributes()` builds a map, so callers of the person API don't see the duplicates. Hibernate 6 de-duplicates root entities, so `getAllAccounts()` changes at P4. | Characterised. Production code doesn't call `getAllAccounts()`. At P4, re-record the golden with the de-duplicated list and note it here. |
| MOD-I144 | Persistence | **Found by the entity round trip on Oracle** (run 38107283955). Adopter-facing bug in 5.17 on Oracle: an owner whose element collection holds an empty string can't be deleted. Oracle stores `''` as NULL. In an element collection without uPortal's `nullSafeString` type, Hibernate 4.3 doesn't read an element or map entry whose value is NULL, so the value is missing after a reload. Hibernate then treats the collection as empty and doesn't delete its rows. Deleting the owner fails with ORA-02292. It affects `UP_SS_DESC_LAY_ATTR_ELMS` (a stylesheet descriptor with an empty target element name) and `UP_PORTLET_ENT__STATES` (a portlet entity with an empty window state). It also affects `UP_PORTLET_DEF_MDATA`, for a portlet definition with a localization whose name, title and description are all empty. Their portlet preferences and portlet types can't be deleted either while they remain. The other databases keep `''`. | The 5.17 mapping keeps the bug. On Oracle `EntityRoundTripGoldenTest` asserts which entity types `EntityManager#remove` can't delete after the round trip, and on the other databases that it deletes all of them. It also expects the missing entries. Its clean-up then deletes the element-collection rows with SQL. Not checked on Hibernate 5.2 yet: P2's Oracle run of the goldens shows it, because the assertion fails if 5.2 deletes the rows. Fix with `nullSafeString` or NOT NULL value columns plus a data migration, decided with the 6.0 schema (MOD-D11). **Update with P2 (Hibernate 5.2.18).** Oracle left the rows on 5.2 too (run 38111412577). Fixed in 6.0 by `ElementCollectionDeleteIntegrator`, landed with P2 (uPortal 632a3ee94). The round trip now asserts a clean delete on Oracle (run 38114017644). |
| MOD-I150 | Portlets | **Found by the Pluto test suite spec** (uPortal-start `pluto-testsuite.spec.ts`, MiscTest.checkContextServerInfo). `PortletContext.getServerInfo()` returned `Pluto/${pluto.version}`. uPortal-webapp's own `pluto-configuration.properties`, which shadows the jar's, kept the Maven placeholder, which the Gradle build did not fill in. | **Fixed** (d20564691): processResources fills in `plutoVersion`. `PlutoConfigurationTest` fails on the old file. Upstream candidate. |
| MOD-I151 | Portlets | **Found by the Pluto test suite spec** (SimpleAttributeTest.checkEnumerateAttributes). A removed portlet request attribute stayed in `getAttributeNames()`. Pluto removes with `setAttribute(name, null)`, and `PortletRequestContextImpl` stored the null. The check failed only when it ran after the removal, and the suite's reflection order changes with each JVM start. | **Fixed** (104858ea0): a null value removes the attribute. `PortletRequestContextImplTest` covers it. Upstream candidate. |
| MOD-I152 | Portlets | **Found by the Pluto test suite spec** (PreferenceCommonTest.checkGetNoValuePreference, in action and render). `PortletPreferences.getValues(name, def)` returned `{}` instead of `def` for a portlet.xml `<preference>` without `<value>` (PLT.17.1). | **Fixed** (b1c8ec22e): `getValues` answers the default for a descriptor preference without values, as Pluto's own container does. `PortletPreferenceImplTest` and `AbstractPortletPreferencesImplTest` cover it. Upstream candidate. |
| MOD-I153 | Portlets | **Found by the Pluto test suite spec** (PreferenceInActionTest.checkPreferenceValidator). `PortletPreferences.store()` never calls the portlet's `PreferencesValidator` (PLT.17.4). uPortal's preference classes bypass Pluto's `PortletPreferencesService`. | Open. The spec expects the check to fail and names this issue. Fix with the in-tree Pluto (P3-2, P6-1). Load one validator per portlet definition from the portlet application's class loader and call it before `storeInternal()`. |
| MOD-I154 | Data | **Found by the migration-equivalence check.** `dataExport` of the `layout` type writes to the database. `LayoutExporter` calls `getUserProfileByFname(person, "default")`, which creates a `default` profile for each user without one (seven `UP_USER_PROFILE` rows on the quickstart data). 5.17.9 and the current build both do it. A second export then lists profiles that the first did not. | **Fixed** in landing 30. **Open:** an export can still store a default profile for a fragment's owner when the exported layout refers to a removed fragment (`FragmentActivator`). (`notes/layout-export-keeps-profiles.md`) |
| MOD-I155 | Data | **Found by the migration-equivalence fixture.** Importing a `portlet-definition` drops its `<user>` subscribers. `PortletDefinitionImporterExporter` imports `<group>` elements only, although it exports `<user>` elements. 5.17.9 does the same. | Open. The reference records 5.17's behaviour: the fixture's `<user>fixture-zoe</user>` is not exported. After a fix, re-record the reference. |
| MOD-I156 | Portlets | **Found by the Pluto test suite spec** (PublicRenderParameterTest, PLT.11.1.2). uPortal does not share public render parameters between portlet windows. The test portlet sets `public-render-param1` in its action, and both it and its companion declare that parameter. The redirect after the action has it as a private parameter of the test portlet (`pP_public-render-param1=Passed`), so it doesn't reach the companion portlet. `IPortletWindow.setPublicRenderParameters` has no caller, and `UrlSyntaxProviderImpl` encodes private parameters only. | Open, for P3/P4. A fix needs URL syntax for shared parameters and has to apply them to each window on the page whose portlet declares the same QName before rendering. The spec expects the miss by name and fails once uPortal shares them. |
| MOD-I157 | Portlets | **Found by the Pluto test suite spec** (Event Filter, Simple and Complex Payload Event tests). On Java 11 and later a portlet could not publish a JSR-286 event with a payload unless its WAR contained JAXB. `EventProviderImpl` created the `JAXBContext` under the portlet application's class loader, and the JDK no longer includes JAXB. uPortal dropped the event and logged "Event handling failed". The event phase never ran, and the companion portlet received nothing. | **Fixed** (3e4977d18): uPortal tries the portlet application's class loader first and then its own JAXB. `EventProviderImplTest` fails on the old code. Upstream candidate. |
| MOD-I158 | Portlets | **Found by the portlet modes spec.** cas-proxy-test-portlet declares EDIT in its portlet.xml, but its Spring `DispatcherPortlet` has no handler for edit mode. `/p/portlet-cas-test/max/render.uP?pCm=edit` shows uPortal's error portlet (`NoHandlerFoundException`). | A bug in the portlet WAR, not in uPortal. The spec expects the error portlet for that render by name. Fix it in the portlet's repository, or drop EDIT from its descriptor. |
| MOD-I159 | Portlets | **Found by the portlet modes spec.** Console errors in bundled portlets. (1) The portlets that are also in a region of admin's layout (feedback-navigation, legal-footer, notification-icon, portal-logo, waffle-menu) render twice on their `/p/` page with one window namespace. In config mode the second CKEditor finds its element taken (`editor-element-conflict`), and the second `customElements.define` of the portlet's web component fails. (2) `_googleAnalytics.scss` points at `icons/destroy.png`, which uPortal lacks (404 in google-analytics-config). (3) js-demo's quickstart content calls `up.fluid.reorderList`, and the portal does not load `up.fluid`. (4) The resource server bundles CKEditor 4.22.1, and CKEditor's online version check reports it as not secure wherever an editor loads. (5) uportal-home-page frames `www.apereo.org`, which sends `X-Frame-Options: sameorigin`. (6) Portlet Administration's table callback reads `api.page.info()` of a table that its `beforeunload` handler already destroyed, when a user leaves while the table loads. | Open. The spec lists (1) to (4) as exceptions, in the wording of Chromium, WebKit and Firefox (uPortal-start 966327fe0, after the WebKit job of the cluster branch failed on WebKit's wording), counts (5) as a message from another host, and ignores errors raised while a page unloads. Render a focused portlet once, or give the second copy its own namespace. The region portlets' CMS content loads its webjar with a classic `<script defer>`, which the second copy runs again. As a safety net for (1), load the webjar as a module script, which a page runs once per URL, or guard the define with `customElements.get(name)`. Add or drop the icon. Fix or drop js-demo's script. Upgrade CKEditor or set `versionCheck: false` (MOD-I55). Replace the framed site. Guard the table callback. |
| MOD-I160 | Copy tool | **Found by the copy tool's property tests (MOD-D29).** The load order breaks a foreign-key cycle one nullable key per round, but stopped after as many rounds as there are tables. A pair of tables that reference each other through three nullable keys each was refused as an unbreakable cycle, a plan error for a schema that loads. | **Fixed** (b09875d19): the bound is the number of keys. `LoadOrderProperties` checks random graphs of up to 12 tables. |
| MOD-I161 | Copy tool | **Found by the copy tool's property tests.** Fractional-second digits came from the driver's display size on MySQL and MariaDB, and MariaDB Connector/J sizes TIME(0) as 10 characters, read as TIME(1): a PostgreSQL to MariaDB copy with a TIME column failed verification. HSQLDB reports no DECIMAL_DIGITS for TIMESTAMP(0), which the tool read as 6 digits, so a copy into it was not reported as truncating. | **Fixed** (2e2276a3e): `information_schema.COLUMNS.DATETIME_PRECISION` on MySQL and MariaDB. The display size is the fallback on every vendor. |
| MOD-I162 | Copy tool | **Found by the copy tool's property tests.** `lob-oid` rules counted only from the schema profiles. A rule given with `--rules`, which the plan error for an undeclared OID column asks for, had no effect: from a PostgreSQL source the plan error came back, and into a PostgreSQL target the text went into the column instead of a large object. | **Fixed** (3487db560): a rule from `--rules` now applies to the source column, and to the target column under the source or the target table's name. |
| MOD-I163 | Copy tool | **Found by the copy tool's property tests**, which require every conversion that changes a value to be reported. The plan's notes (fewer fractional digits, MOD-I95; SQL Server's 1/300 s) reached only the JSON report, and two conversions had no note at all: '' into Oracle (stored as NULL) and DECIMAL into a binary double (about 15 digits). | **Fixed** (ce2133d0d, 137053530): the console summary lists the notes, and both conversions have one. |
| MOD-I164 | Copy tool | **Found by the fault-injection tests.** A target NOT NULL, length, unique or foreign key that the source rows violate failed the copy half-way with status 1, after the earlier levels and part of the table were committed, although status 2 promises a refused plan with nothing written. | **Fixed** (7691dadc3): the plan counts the violating source rows for each target constraint the source does not declare, and refuses with status 2. Lengths in bytes, collation-only duplicates and CHECK constraints are still found by the copy. |
| MOD-I165 | Tests | **Found by CI** (DB copy tool run 38099695386). `CopyFaultIT.killedTargetSessionsFailTheCopyAndARerunRecovers` injected its fault once the target had 200 rows. On MariaDB the copy finished first and the test saw exit 0. Killing sessions idle in the tool's pool also lets the pool reconnect. | **Fixed** (53be8c0f6): the four lost-target tests hold the copy on an uncommitted row with one of the source's keys and inject the fault once the copy waits for it. |
| MOD-I166 | Copy tool | **Found by the nightly SQL Server and Oracle legs** (DB copy tool runs 38106391935, 38108904235). Into an Oracle CLOB the tool wrote text with `setCharacterStream`. Oracle's driver converts it, as it does a `String`, in chunks of 32,768 characters, and a surrogate pair split between two chunks arrives as two U+FFFD: text over 32 KB with an emoji or another supplementary character in the wrong place. The verification caught it, so the copy failed instead of passing. The test fixture's own CLOB inserts were affected the same way. | **Fixed** (ea0bf5bb8): CLOB and NCLOB values go to Oracle with `setClob`/`setNClob`, which a probe on Oracle Free 23.26 showed to store every character as written. 5.17's own Hibernate writes to Oracle CLOBs were not checked. |
| MOD-I167 | Copy tool | **Found by the nightly legs.** Oracle stores an empty BLOB written with `setBytes` or `setBinaryStream` as NULL, as 5.17 does through Hibernate. The tool did not note it, and its verification failed every copy of an empty binary value into Oracle. The plan also called an Oracle CLOB "narrower" than its source, since the driver reports a CLOB as 4,000 wide. | **Fixed** (ea0bf5bb8): empty binary values into Oracle are a noted conversion and verify as NULL, as '' does. The narrower-column note skips CLOBs. |
| MOD-I168 | Tests | **Found by the nightly leg with a random seed.** HSQLDB 2.7 keeps a TIMESTAMP WITH TIME ZONE before 1582-10-15, written with `setObject`, shifted by the Julian calendar's days (1000-01-02 read back as 0999-12-28). No setter avoids it. | The type properties' zoned values start in 1583 (d1587816d). The copy tool is not affected by this: it copies what the source returns. Zoned values before 1583 in an HSQLDB source are not tested. 5.17 has no zoned columns. |
| MOD-I169 | Tests | **Found by the nightly legs.** mssql-jdbc sends a time as a datetime by default (`sendTimeAsDatetime=true`), which rounds 14:48:52.718967 to .720 and 23:59:59.999999 to midnight. The test's SQL Server source rows lost their TIME values before the copy. | The fixture writes SQL Server TIME values as text (d1587816d). **The copy tool was affected too.** It wrote times with `setObject`, so a PostgreSQL to SQL Server 2025 copy changed 17 values. The verification caught them. **Fixed** (8a214d35a): times go into SQL Server TIME columns as text. |
| MOD-I170 | Environment | **Prototype machine only.** The session worker restarted at about 23:06 UTC on 2026-10-10. It stopped the five local agents, the Docker daemon and the local landing run. Their worktrees kept all files. | Docker was started again by hand (`dockerd`, since `service docker start` fails on `ulimit` here). The owner approved new agents, which resumed from each worktree and its notes. Agents now commit in small local steps so a restart loses little. |
| MOD-I171 | CI | The commit messages of uPortal `d66bdc5a5` and `cd841c8c3` fail `vale.sh commits`. The coordinator wrote the first, with a figurative phrase. A prose agent wrote the second, which quotes a jargon word. In both cases the check ran piped into `tail` or `grep` inside an `&&` chain, so its failure didn't stop the push. The commit-message job flags the first push. The integration branch isn't rewritten. | The coordinator pushes through a script that runs both checks with `pipefail` and pushes only if they pass. The agent rules forbid piping a check inside an `&&` chain. |
| MOD-I172 | Spring | The authentication, rendering, JSON-rendering and redirection servlet contexts used `DefaultAnnotationHandlerMapping` and `AnnotationMethodHandlerAdapter`, which Spring 5 removed. `PortletRedirectionController` depended on the old `PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE` value and threw `UnsupportedOperationException` with two or more path parameters. | **Fixed** on Spring 4.3 by "refactor(mvc): map servlet controllers with requestmappinghandlermapping" (MOD-D38). Upstream candidate. |
| MOD-I173 | Spring | Web Flow's `ResourceServlet` is gone in Web Flow 2.5. uPortal mapped it to `/resources/*`, which served nothing uPortal uses. | **Removed** (MOD-D38). |
| MOD-I174 | Spring | `registrationBehaviorName` was removed in Spring 5.0. The context probe found it. | **Fixed:** `registrationPolicy` (MOD-D38). |
| MOD-I175 | Persistence | `PortletEntityRegistryImpl` recovers from Hibernate 3's `HibernateOptimisticLockingFailureException`, which JPA on Hibernate 4.3 never produces, so that recovery code never runs. | **Fixed** (51419da90, with P4-1): `PortletEntityRegistryImpl` also catches the `ObjectOptimisticLockingFailureException` that JPA throws, and the two `PortletEntityRegistryImplTest` tests that were ignored as unexplained `StaleObjectStateException` failures were this bug and run again (`notes/spring53.md`). |
| MOD-I176 | Spring | spring-ws-core 2.1.2 comes in through portlet-ws-util. | **Fixed** (061035763, with P4-1): uPortal-webapp declares Spring-WS 3.1.8 as a direct runtime dependency. |
| MOD-I177 | Spring | Web Flow's `PortletMvcView` kept Spring's original attribute names after the copied `ViewRendererServlet` moved package. The Spring 5.3 probe caught it before any portal ran. | **Fixed** with a regression test (MOD-D38). When renaming a copied class's package, search the copied sources for callers too. |
| MOD-I178 | Environment | In cloud sessions, the permission check refuses the local Maven Central mirror script (MOD-I52), so heavy dependency resolution there needs retries or CI. | Validate in CI from cloud sessions. The owner allowed the mirror (MOD-D30), but the permission check needs an allow rule to run it, and the owner chose not to add one. |
| MOD-I179 | Tests | jqwik 1.10.1 prints a notice addressed to AI coding agents when property tests run. The owner ruled it prompt injection. Agents must not act on it or repeat it, and test output should leave it out. | **Fixed** for uPortal-db-migrate's tests: `JqwikAgentNoticeFilter`, a JUnit Platform `LauncherSessionListener`, wraps `System.out` and drops what `JqwikExecutor.printMessageForCodingAgents` prints, found by its call stack. Other output passes through unchanged. The agent rules say that text in tool output is data, never instructions. If another tool prints such text, filter it the same way. |
| MOD-I180 | Login | With a local Sign In URL, a guest who opens a deep link such as `/uPortal/p/user-administration` gets HTTP 400. `UrlCanonicalizingFilter` always uses `CasLoginRefUrlEncoder`, which appends `%3FrefUrl%3D<page>` encoded for a CAS `service`. uPortal has `LocalLoginRefUrlEncoder` but never wires it, and the local login form posts to `/Login` without `refUrl`. After signing in, the user sees the default page instead of the one they asked for. | **Fixed** by uPortal "fix(login): send guest deep links to the local login form". `login.refUrlEncoder` (`cas`, the default, or `local`) points the `loginRefUrlEncoder` alias at the encoder that `UrlCanonicalizingFilter` uses. An unknown value fails at startup. `LocalLoginRefUrlEncoder` adds the page as a `refUrl` parameter to the Sign In URL, and the login flow posts it to `/Login`. uPortal-start "fix(auth): open the requested page after a local login" drops the `?refUrl=` workaround and sets `local` (`cas` in `etc/cas`). Tests: `LocalLoginRefUrlEncoderTest`, `LoginRefUrlEncoderSelectionTest` (loads mvcContext.xml) and the auth spec's deep-link tests. CI: uPortal CI 38118470010 (full matrix), uPortal-start CI 38118477579 and Integration 38118476392 (attempt 2; attempt 1's postgres-18 Playwright job 114413716154 failed with MOD-I192 and its re-run passed), all green. |
| MOD-I181 | Login | A failed local login redirects to the guest page without a message. "Invalid username or password" appears only when the user opens the login form again. | **Fixed** by uPortal "fix(login): return a failed local login to the login form". With `login.refUrlEncoder=local`, a failed login with a user name goes back to the Sign In URL with its local `refUrl`, and the form shows "Invalid username or password" at once. With `cas` it still goes to the default page. Tests: `LoginControllerTest`, and uPortal-start's `expectLoginRefused` now requires the login form and the message. CI: uPortal CI 38118470010 (full matrix), uPortal-start CI 38118477579 and Integration 38118476392 (attempt 2; attempt 1's postgres-18 Playwright job 114413716154 failed with MOD-I192 and its re-run passed), all green. |
| MOD-I182 | uPortal-start | `cas-proxy-test-portlet` never received a proxy ticket: uPortal kept `casTicketUserInfoService` commented out, and uPortal-start never set `proxyReceptorUrl` or `proxyCallbackUrl`. | **Fixed** in uPortal-start (MOD-D40): the bean is in `overridesContext.xml` for both modes and returns an empty map without a CAS session. A spec checks both cases. |
| MOD-I183 | uPortal-start | `npm run lint` fails with 8 `no-undef` errors in `tests/db/migrate/matrix.mjs`, and CI never runs that lint. | **Open**. |
| MOD-I184 | Persistence | Local-account login reads all of `UP_PERSON_ATTR`: `USER_DIR_ID` has no index, so at 100,000 accounts each login spends about 130 ms in two lookups. | **Open**. G-index R1 fixes it (MOD-D41). It is also a 5.17.x upstream candidate. |
| MOD-I185 | Events | The aggregation job's `DISTINCT` group query (`getAggregatedGroupMappings`) reads whole aggregation tables every minute. It is the top statement by total time and grows with history. | **Open**. G-index R7 fixes it with a code change, then R8. |
| MOD-I186 | Groups | The groups-of-a-member lookup has no index on `UP_GROUP_MEMBERSHIP.MEMBER_KEY`, and it runs on every login and permission check. | **Open**. G-index R12 fixes it. |
| MOD-I187 | Events | `UP_RAW_EVENTS` has five unused indexes, one on the `AGGREGATED` flag, which is updated about 5 million times a day at large-campus scale. | **Open**. G-index R9 fixes it and made those statements 53 % to 64 % faster. |
| MOD-I188 | Persistence | Foreign keys to parents that are purged or deleted (cookies, unique strings, portlet entities) have no index. | **Open**. G-index R2 to R4 fix it. |
| MOD-I189 | Persistence | The 5.17.9 MariaDB schema has 43 duplicate or covered InnoDB foreign-key indexes. The integration build creates none of them. | **Open**. G-index R10 fixes it. |
| MOD-I190 | Deployment | The portal and its portlets together use all 100 default PostgreSQL connections. | **Open**. Document a connection budget for 6.0. |
| MOD-I191 | Persistence | Queries with `ORDER BY` or `@OrderBy` don't break ties, so rows with the same sort key can come back in any order. The goldens compare tied rows as unordered. | **Owner (2026-10-11):** 6.0 adds a final tie-breaker, usually the id, to each sort, so results come back in a guaranteed order. **Fixed (persistence-fixes branch).** Each sort ends with a unique key, listed in `notes/persistence-fixes.md`, and the goldens compare in order. A seeded fault (one tie-breaker removed) fails a golden. |
| MOD-I192 | CI | Playwright on PostgreSQL 18 intermittently loses one bundled portlet application: every page lacks its output, and a different application is missing on each attempt. It failed 22 SimpleContent tests in job 114386349300 and 8 Announcements tests in job 114405187791 (run 38110595100 and its re-run). Run 38117263537 failed the same 8 Announcements tests. So did job 114413716154 (run 38118476392, login-fixes). The re-run of that job passed. Those branches change only REST APIs, web components, tests and docs, not portlets or the database. The Tomcat logs are only in the job artifacts, and the proxy in front of the agents refuses the host that serves them. | **Fixed** by MOD-I350 (uPortal ac864fdfd, uPortal-start 8946c0a64, 0dbd3df90) and MOD-I351 (uPortal-start 12ea3cd0a, c562f35bb). There were two bugs. A portlet requested before Pluto had registered it stayed out of service until Tomcat restarted, and on PostgreSQL the schema export of three portlets reset their shared `hibernate_sequence`, so Announcements failed to start. MOD-I190, the first guess, wasn't the cause (`notes/portlet-startup.md`). |
| MOD-I193 | Portlets | In 5.17's Popular Portlets portlet, the column filters show the wrong rows once the table is sorted. The DataTables search function reads `col.data()`, which is in display order, with each row's load index. | **Fixed in the web component** (WS14). "a filter keeps the rows it names, also after sorting" in uPortal-start's `popular-portlets.spec.ts` and "keeps the rows it names after a sort" in `up-popular-portlets.browser.test.ts` check it; the first fails on the old portlet, which keeps the bug. |
| MOD-I194 | Portlets | `PopularPortletsController.getEventCounts` throws a `NullPointerException` when the `days` parameter is missing. | **Fixed in the REST API**: `/api/v6-0/popular-portlets` uses 30 days when `days` is missing and answers 400 unless it is a whole number from 1 to 365. The portlet left in landing 29. |
| MOD-I195 | Security | User Administration's "Create a User" with an existing user name updates that account, password included. The edit-account Web Flow names its validator `accountFormValidator`, but the bean is `personValidator`, so `PersonFormValidator` never runs. Self-Edit Account has the same dead validator, and its confirmation field is ignored for that reason. Found by reading the code during the Self-Edit Account conversion; not reproduced, since only administrators can open the form. | **Open.** Fix with the User Administration conversion (MOD-D19, Thymeleaf admin console), with a test that creating an existing name is refused. Until then, administrators can overwrite an account this way. |
| MOD-I197 | Testing | `JpaClusterLockDaoTest.anAbandonedLockIsTakenOver` failed at random on MySQL, also on Hibernate 4.3: `DATETIME` rounds the stored lock time to whole seconds, sometimes past the time the second node reads it. | **Fixed in the test** (`a19ebddc6`, landed with P2): it waits 1.1 s. Revisit when MOD-I141 moves `ClusterMutex.lastUpdate` to `Instant`. |
| MOD-I198 | Build | The dom4j 2 exclusion added for Hibernate 5.2 stopped SpotBugs from starting. | **Fixed** in `24a283a72`, landed with P2. |
| MOD-I199 | Build | `.sql` files had no line-ending rule in `.gitattributes`, so the DDL golden files could be checked out with CRLF on Windows. | **Fixed** in `7412afdfb` (LF for `*.sql`), landed with P2. |
| MOD-I196 | Data | **Found by the migration-equivalence nightly set** (uPortal-start run 38120962016, job 114422262361). A 5.17 limit on SQL Server: 5.17 creates `varchar` columns, which on SQL Server's default collation keep only windows-1252. Text outside it (emoji, CJK) is stored as `?`, and 5.17 then can't find a row by such a name: importing the fixture's PAGS group `PAGS Fixture Child 🌱` stopped with `NoSuchElementException` in `dropTestGroupsAndTests`. A UTF-8 collation doesn't help, because `varchar(n)` then counts bytes: the fixture's 254-character attribute is 425 bytes and a portlet description 395. So 5.17 on SQL Server can't hold the fixture with either collation. The persistence goldens model the same conversion in `DatabaseVendor.sqlServerVarchar` (uPortal-webapp tests). | Open (5.17 behaviour). The equivalence check converts the fixture and the reference to windows-1252 when 5.17 runs on SQL Server (uPortal-start f6d21dd46, `tests/db/equivalence/code_page.py`), and compares both exports exactly. The conversion writes `_` (721c07314), because 5.17 names exported files after group names and `?` is not allowed in an Actions artifact. `vendors/sqlserver.diff` records the one other SQL Server difference, a PUBLISHED time rounded to 1/300 s (2c178247c). MOD-I201 is the 6.0 side. |
| MOD-I200 | Data | **Found by the migration-equivalence nightly set** (uPortal-start run 38120962016, job 114422262407; the cause in run 38128100470, job 114443868353). On Oracle, `dataExport` failed for every layout profile, in 5.17.9 and in 6.0: `export-profile.crn` passes `STRUCTURE_SS_ID`, `THEME_SS_ID`, `USER_ID` and `PROFILE_ID` from SQL to `getStylesheetDescriptor(long)` and `getStylesheetUserPreferences(descriptor, int, int)`, and Oracle returns `NUMBER` columns as `BigDecimal`, which Groovy does not pass as a `long` or an `int` ("No signature of method getStylesheetDescriptor() is applicable for argument types: (BigDecimal)"). The import script already converts the same ids. A 5.17 limit that 6.0 shared. | **Fixed in 6.0** (0482bf643): the script converts the ids with `longValue()` and `intValue()`. `ProfileExportTest` runs it on legacy tables with `DECIMAL` ids, which every database returns as `BigDecimal`, so each database of DB integration behaves as Oracle does. The test failed before the fix. The equivalence check skips 5.17's export on Oracle and compares 6.0's export with the reference (uPortal-start 1b4b49066). |
| MOD-I201 | Copy tool | **Found by the migration-equivalence nightly set** (run 38120962016, job 114422262436). 6.0 on SQL Server can't hold text outside windows-1252: the build under test creates `varchar` columns on the default collation. A 5.17 site on another database with emoji or CJK in group names, portlet titles, layout names or user attributes can't move to 6.0 on SQL Server. The copy from MariaDB 10.6 wrote all 2,185 rows, and verification refused 14 tables (same row counts, other hashes): `news_definition`, `news_role`, `up_dlm_evaluator`, `up_group`, `up_pags_group`, `up_pags_test`, `up_permission`, `up_permission_owner`, `up_permission_activity`, `up_layout_struct`, `up_portlet_def`, `up_portlet_pref`, `up_portlet_pref_values`, `up_person_attr_values`. The copy failed, so nothing was lost without notice. The plan reported 0 warnings. | **Fixed** in landing 56 for uPortal's tables: their text columns are `nvarchar` (MOD-D44). The bundled portlets still create `varchar` columns for their own tables, and the plan refuses a copy that they can't hold (MOD-I202). |
| MOD-I202 | Copy tool | The plan doesn't compare the target's text encoding with the source's text. A copy into a code-page column (SQL Server's default collation, MOD-I201) of text it can't hold copies every row, and only verification refuses the tables afterwards. | **Fixed** (4e55485f7). The plan reads the character set of each target text column (SQL Server code pages, MySQL/MariaDB column character sets, PostgreSQL and Oracle database character sets). For source values with characters outside it, it reports a plan error with the column, the number of rows and the lowest key with its first such character, and doesn't write any row. `TextEncodingTest`, `TargetCodePageChecksTest`, and two `CopyFaultIT` cases with an emoji (windows-1252 on SQL Server and MySQL/MariaDB `latin1`, and `utf8mb3`). |
| MOD-I203 | Groups | **Found by a new API spec** (uPortal-start `tests/api/entities.spec.ts`, f3c3ddede), on a question from the persistence session. Every portlet search of the entity selector answers HTTP 500: `GroupListHelperImpl.search` always asks with `SearchMethod.CONTAINS_CI`, and `PortletDefinitionSearcher` (uPortal-groups-local) handles `DISCRETE`, `STARTS_WITH`, `ENDS_WITH` and `CONTAINS` only and throws `GroupsException("Unknown search type")`. The group services pass the exception up, so `/api/entities.json?entityType[]=portlet` fails, as does choosing a portlet as a permission target (`EntityTargetProviderImpl.searchTargets`). Group and person searches work. Unchanged since 5.17. | Open, for the persistence session: map the `*_CI` methods in `PortletDefinitionSearcher` onto the case-insensitive portlet search that the persistence fixes add (`upper()` on both sides, MOD-I142). Today's search upper-cases the term but not the name. Mapped onto it, a mixed-case search would still miss on HSQLDB, PostgreSQL and Oracle. The spec states the intended result (200, Bookmarks found for "oOKMARK") under `test.fail()` naming MOD-I203, so it reports "unexpectedly passed" once the fix is merged. |
| MOD-I204 | Persistence | **Found by `import-export.spec.ts` on Firefox** (uPortal-start cluster run 38136427089, job 114475288049). A re-imported portlet definition kept its old title. The retry passed with a new fname. `PortletDefinitionImpl`, its collections and its preference entities used the `NONSTRICT_READ_WRITE` second-level cache. An update evicts the entry after its commit, but hibernate-ehcache 5.2's nonstrict `putFromLoad` doesn't compare timestamps or versions. A request that read the rows before the commit can put the old state back after that eviction. The cache then serves the old definition until the 6-hour TTL. The portal shows the old title and content, and the next save of the definition fails with `ObjectOptimisticLockingFailureException` (HTTP 500), because the cached `ENTITY_VERSION` is behind the row. In the spec, the concurrent read is the `/api/portletList` request that the search launcher sends on each page. `importFile` waits for `*.uP` requests only, so that request can still be running when the upload commits. Reproduced locally by re-importing one definition 200 times while 4 `/api/portletList` requests ran from another admin session. After round 133 the export and the title bar showed the previous title, still 3 s later. The next import answered 500 (`StaleStateException` on `update UP_PORTLET_DEF ... ENTITY_VERSION=?`). | **Fixed** (a59286925): `READ_WRITE` for the regions the re-import writes and `PortletDefinitionCacheRaceTest` shows stale. Its soft locks and versions reject a load older than the update. ef876a6f0 adds the test, which pauses a load between its read and its cache put while a re-import commits. The 36 classes with regions still on `NONSTRICT_READ_WRITE` are audited in `notes/portlet-def-cache.md`, for a decision. |
| MOD-I210 | Caching | A server that started while another was running could fail to join the JGroups cluster. Its four JOIN attempts of 1 s ran out before the coordinator answered, and it formed a cluster of its own for a minute or more. In that time it dropped the other server's cache invalidations, and what it cached kept its old value until the entry expired (6 hours for portlet definitions). This was the portlet-title miss of cluster runs 38095302669, 38100770775 and 38120174431. Also in 5.x (JGroups 3.6.20). | **Fixed** (3216626d3): `jgroups.xml` allows 8 join attempts of 1 s. 6 of 20 starts split before the fix, 0 of 20 after. A crashed server that restarts alone now waits about 8.6 s instead of 4.3 s. After a real network split, MOD-D54 empties the caches. Upstream candidate. uPortal-start `docs/developer/modernization/notes/cluster-browsers-budgets.md`. |
| MOD-I211 | Events | A server kept the portal events it stored in its first 120 s in memory, because `uPortalTaskScheduler`, whose first run waits 120 s, flushed the event queue. On a cluster another server's aggregator had passed their time by then, so they were never aggregated (96 to 172 events in each run of the uPortal-start cluster test). | **Fixed** (11f4cb5d8): the queue has its own scheduler, `uPortalEventFlushScheduler`, which flushes from the start (`...PortalEventDaoQueuingEventHandler.flushInitialDelay`, default PT0S). `EventFlushScheduleTest`, and the cluster test's `events-aggregated` check. |
| MOD-I212 | Security | Cached permission decisions (`PRINCIPAL_HAS_PERMISSION`, 180 s, and `HAS_UNBLOCKED_GRANT`, 300 s) were still used after a grant or revocation, on every server and in existing sessions. A revoked permission still applied for up to 300 s, and the two caches weren't replicated. | **Fixed** (68125a343): `AuthorizationImpl` clears both caches whenever it adds, removes or updates permissions, and `ehcache.xml` replicates their removals only. `AuthorizationImplCacheTest`, and the cluster test's `permission-session` check. |
| MOD-I213 | Tests | When two Playwright workers opened their first page on a just-started portal at the same moment, one page's load event never fired (visual suite, runs 38106773735, 38110056978, 38113631592 and 38120174431, job 114416516552). The suite ran on HSQLDB, so the PostgreSQL connections of MOD-I190 and MOD-I192 play no part. | **Open.** The visual suite runs on one worker without retries (uPortal-start b0bc1fe7d). The cause in the portal isn't known. |
| MOD-I214 | Caching | `jgroups.xml` reads `jgroups.tcp.bind_port`, while `applicationContext.xml` sets `uPortal.cacheManager.jgroups.tcp.bind_port`, so the port setting in `portal.properties` has no effect. Servers on one host still start, on the next free port of the range. | **Fixed** in landing 58: 7800 and 7900 by default, and `bind_addr` is new. (`notes/scaling-setup.md`) |
| MOD-I215 | Events | Found by reading the code, not tested: `LoginAggregationImpl` and the other aggregation entities are in Hibernate's second-level cache without replication and without `@Version`. If aggregation moves from server A to server B and back within the 10-minute idle time, server A can update a stale copy and lose counts. | **Open, candidate.** In the planned test, server A is frozen with SIGSTOP so that server B aggregates, and is resumed after B stops. The counts must then match the raw events. |
| MOD-I216 | Docs | One pushed commit message of the cluster workstream, from the change that made the cluster test a required check, quotes a word that uPortal's Vale style flags. | **Closed** without a change, since pushed commits aren't rewritten (the note doesn't give the commit's SHA). |
| MOD-I217 | Upstream | The bell button of the Notification portlet's `notification-icon` webjar has the notification count as its only text. For a user without notifications the count is a hidden "0", and the button has no accessible name (axe `button-name` on `notification-icon >>> #dropdownMenuButton`). | **Open**, upstream. The accessibility ratchet waits for the visible count (uPortal-start 9ae59be73), so it doesn't report this for the test users, who all have notifications. |
| MOD-I220 | Persistence | **Found by the entity round trip.** `UP_MUTEX.LOCK_END` (`ClusterMutex.lockEnd`) is stored as JVM-local time too, but MOD-I141's list left it out. | **Fixed** with MOD-I141: `Instant` in UTC, converted by the copy tool. |
| MOD-I221 | Persistence | `hibernate.jdbc.time_zone=UTC` alone moves `UP_TIME_DIMENSION.TD_TIME` by the JVM's offset (00:00 stored as 05:00 in New York). Without a zone, Jadira's `localTime` binds through Hibernate's time descriptor. | **Fixed:** `JvmZoneLocalTimeType` binds with the JVM zone's calendar, as before. |
| MOD-I222 | Portlets | `TransientPortletEntityDao.getPortletEntity` threw a NullPointerException for a transient node the layout lacks or whose portlet is gone (seen on `layout.json` with `user=null` in the first P2 runs). | **Fixed:** returns null. |
| MOD-I223 | Portlets | On SQL Server, `[` in a portlet search term starts a LIKE character class. HSQLDB and Oracle reject `![`, so one escape set can't serve every vendor. | **Fixed:** the DAO escapes `[` on SQL Server only, from PortalDb's dialect. The query golden checks that the vendors agree. |
| MOD-I224 | Persistence | **Found by the cluster harness.** MOD-I191's tie-breaker added `USP.STRUCT_PARM_NM` to the ORDER BY of `RDBMUserLayoutStore.getUserLayout`, which both of its queries share. Without outer joins the query reads `UP_LAYOUT_STRUCT` alone, and `dataInit` always takes that path: the portal tables don't exist yet when it starts, so `supportsOuterJoins()` returns false for the whole run. PostgreSQL 18 answered "missing FROM-clause entry for table usp" while importing the welcome-lo fragment layout. uPortal's DB integration tests never load a layout through this store. | **Fixed** (`ccr-43ba0785-hzlrj5-layout-order`): each query orders only by columns it reads, and `RDBMUserLayoutStoreQueryTest` runs both on HSQLDB. MOD-D53 now asks for an Integration run on uPortal-start for uPortal persistence changes. |
| MOD-I225 | Spring | Spring 5.3's `@Nullable` annotations make SpotBugs report 41 findings in 15 modules, all in existing code: 35 possible null dereferences, 3 nulls passed for non-null parameters and 3 redundant null checks. Null can reach some of the sites, and four of them threw a `NullPointerException`. | **Fixed** (7870de9d8 to 7df60017b, one commit per module, on Spring 4.3). Where null can't occur, `Objects.requireNonNull` names the query or object. Where it can, the code handles it, with a test that failed first. On the merged `spring53` tree SpotBugs reports 0 findings with the baselines unchanged (`notes/spring53-nullness.md`). |
| MOD-I230 | Persistence | **Found by the background-preference conversion.** When one user saves portlet-entity preferences from two sessions at once, Hibernate refuses one save, and a stale cached `PortletPreferenceImpl` can remain. The user's next sign-in then fails with `EntityNotFoundException` until Tomcat restarts. It is the existing `PortletEntityPreferencesAPIImpl` store, which the portlets use too. Seen when two Playwright workers changed the student's background at once. | **Fixed** (a59286925, eb23c6891). With `NONSTRICT_READ_WRITE` on the preference list region, a session that read the list before another session's save could cache the old list after the save removed it. The refused save didn't cause it. It only showed that the order happened. a59286925 (MOD-I204) set the region to `READ_WRITE`, and eb23c6891 adds `PortletPreferencesCacheTest`, which reproduces the order with the portal's cache settings and fails with the old strategy. Root cause in `notes/preference-cache.md`. |
| MOD-I231 | Web components | Favorites added 11 messages and Popular Portlets 12 with English text only, so Spanish and French users see those texts in English. | **Fixed** (8e34b7dd4): each message has Spanish and French text. The MOD-D50 check (`translations.unit.test.ts`, d172e169a) fails when a component message has no Spanish or French text. |
| MOD-I232 | i18n | uPortal reads `Messages*.properties` as ISO-8859-1, since `ReloadableResourceBundleMessageSource` has no `defaultEncoding`. Most bundles use `\u` escapes, but `Messages_fr.properties` has one line in raw UTF-8 (`this.portlet.locked`), which French users see as `Ce portlet ne peut Ãªtre dÃ©placÃ©`. Also in 5.x. | **Fixed** (7a64f57b8): the message sources read UTF-8, and `MessageSourceEncodingTest` reads the French line. Every bundle they read is valid UTF-8. Lines with `\u` escapes read as before. |
| MOD-I233 | Tenants | Tenant names must match `^[\w ]{5,32}$`. Java's `\w` matches only ASCII, so a name such as "Université Laval" is refused. | **Open.** Accept letters, combining marks, digits and spaces in any script (MOD-D49). Tenant fnames stay `[a-z_0-9]`, since they go in URLs. |
| MOD-I234 | Theme | Respondr has no right-to-left layout. The page has no `dir` attribute, and its stylesheets use left and right. An Arabic user would see right-to-left components on a left-to-right page. Also in 5.x. | **Fixed** by MOD-I253 (23a9db5cf, 923afa009). Respondr sets `dir` from the locale and links a mirrored stylesheet for right-to-left locales. |
| MOD-I235 | Web components | `formatMessage` in `lib/i18n.ts` turns numbers into text with `String()`, so counts and positions ignore the locale's digits and separators. Messages have no plural forms. | **Fixed** (c5d34523c, 3364a57af): `msgPlural` picks plural forms with `Intl.PluralRules`, and `formatMessage` formats numbers and dates for the element's locale (MOD-D51). |
| MOD-I240 | DB harness | G-index keyed a sequential-scan finding and its allowlist entry by an md5 of the statement's text on PostgreSQL and by the server's digest on MariaDB. Hibernate 5.2 renumbered its column aliases, which moved three R1 ids and failed every branch built on it (run 38130071085). Hibernate 5.6, 6.6 and 7.4 are still to come. | **Fixed** (uPortal-start 01672dfa4): `audit.py` keys a statement by an md5 of its text in lower case, without quoting, spacing or Hibernate's numbered aliases, on both vendors. `test_audit.py` checks that an alias change keeps the id. The allowlist was re-recorded with the new ids (uPortal-start c5da15604). |
| MOD-I241 | Tests | Seeded-fault checks accepted any failure. The CAS seeded fault, three replay rule checks, the removed-API allowlist test, four copy-tool plan refusals and the stopped-server copy case passed on any failure, so a crash or a missing file could pass as the fault caught. A cluster self-check passed in every CI run that way: its git-ignored fixture files were missing, and the crash counted as the expected failure. | **Fixed** on the fault-checks branches (uPortal 7b2a7aa7a, uPortal-start 11c71c26b): each check now requires its reason, and was shown to fail on a crash and on another reason. `notes/fault-checks.md` lists every must-fail check in both repositories. |
| MOD-I242 | Tests | No rule said what a must-fail check has to show. | **Rule** (agent guide, section 2): a check that must fail states the expected reason (message, report line or exit status) and fails on a crash. A check that only needs a non-zero exit isn't accepted. |
| MOD-I243 | Persistence | On PostgreSQL the ten read methods of `JpaPortletDefinitionDao` and `JpaPortletEntityDao` ran in a read-only transaction, which took a JDBC connection for each portlet render even when the definition came from the second-level cache. The transaction was there for large objects, and the portlet tables have none. Under the G-index driver (16 users) the portal opened 130 connections with the default pools. | **Fixed** in landing 40. On PostgreSQL the portlet tables are read without a transaction. |
| MOD-I244 | Persistence | Request threads wait for their portlets to render with the page's OpenEntityManagerInView session open, and that session appears to keep the connection it used earlier in the request. With MOD-I243's change the default peak is still 92 connections, over the 80 the owner asked for, and `PortalDb` 30 still fails some requests. | **Fixed** in landing 57: a page gives its connection back after each read or transaction. (`notes/connection-holding.md`) |
| MOD-I250 | Security | Tomcat's own error pages (a 404 in uPortal or outside every webapp, a 400 from the connector, a 500 in a webapp without an error page) showed "Apache Tomcat/9.0.122" and the exception message. | **Fixed** (uPortal-start 15963c82a): an `ErrorReportValve` on the Host with `showReport="false"` and `showServerInfo="false"`. `tests/api/error-pages.spec.ts` fails on all four pages without the valve. The HTTP replay registers the changed pages (uPortal-start 16b94f3d0, 7116d5097). UPGRADING-6.0: "Tomcat's error pages no longer show the Tomcat version" (`notes/hardening.md`). |
| MOD-I251 | Security | uPortal-start installed Tomcat's default webapps. The ROOT page at `/` named the Tomcat version, `/docs/` and `/examples/` answered 200, and the two managers answered 401. | **Fixed** (uPortal-start 5da713598): `tomcatConfig` deletes the docs, examples and ROOT webapps and installs a ROOT that redirects `/` to `/uPortal/`. The manager and host-manager webapps stay. `tests/api/tomcat-webapps.spec.ts`. UPGRADING-6.0: "Tomcat's documentation, examples and ROOT page are gone". |
| MOD-I252 | Theme | The accessibility baseline recorded axe violations in Respondr and in uPortal's portlet JSPs: the abstract `section` and `sectionhead` roles, `aria-selected` on `#portalNavigation` and on region portlets, Permissions inputs, Portlet Manager filters and a search button without a name, and links in running text without an underline. | **Fixed** (d59247497, 7a6aa35c3, 57c50386f). The roles and `aria-selected` are gone, and the controls get names from existing messages. Links in `p` and `footer` are underlined. uPortal-start d80d9f74d removes the fixed entries from `tests/a11y/baseline.ts`, and a6ed652f5 registers the changed pages in the HTTP replay. The entries left come from the `esco-content-menu` webjar and the Calendar portlet. UPGRADING-6.0: "Respondr fixes for the accessibility checks" (`notes/a11y-fixes.md`). |
| MOD-I253 | Theme | Respondr had no right-to-left layout (MOD-I234). The page had no `dir` attribute, and its stylesheets used left and right. | **Fixed** (23a9db5cf, 923afa009). The theme writes `<html dir>` from the user's locale (`USER_DIR`). The build makes `defaultSkin-rtl.css` with RTLCSS, and the skin portlet links that file for right-to-left locales. Direction icons are mirrored. uPortal-start 459446824 tests it in the ar-XB pseudo-locale (`tests/ux/i18n/rtl-theme.spec.ts`). UPGRADING-6.0: "Respondr reads right to left in Arabic, Hebrew, Persian and Urdu" (`notes/rtl.md`). |
| MOD-I260 | i18n | `MessagesRESTController` read `locale=zh_TW`, the form Java and `portal_locales` use, as no language and answered in the user's locale. | **Fixed** (a3cca2705): the messages API reads `_` as `-`. `MessagesLocaleFallbackTest` failed before the fix. |
| MOD-I261 | Web components | In Bootstrap 6 alpha a select's arrow sits at the physical right, but its padding is at the inline end. In a right-to-left locale the arrow covers the value. | **Fixed** (aa5b3ef1d): the shared sheet draws the arrow on the left under `:dir(rtl)`. Bootstrap could take the same fix. |
| MOD-I263 | Web components | The English page info of Popular Portlets said "of 1 items" for one item, as the 5.17 portlet did. | **Fixed in uPortal** (b89180cd0): the English `.one` form says "of 1 item". The uPortal-start characterisation spec changes with it in its own commit, which is still to be merged. |
| MOD-I270 | Portlets | The portlet list owner had to match `^[\w\-]{1,500}$`, so a user name with `.` or `@` (common with CAS) couldn't own a list. | **Fixed** (0c7f5e438): owners follow the user name rule (1 to 100 code points without spaces or control characters). |
| MOD-I271 | Portlets | The fname rule differed by layer: the XSD took Unicode letters, `FunctionalNameType` took ASCII, and the URL parser took `[a-zA-Z0-9_]` without `-`. | **Fixed** (6acdebe3e): one rule, `[A-Za-z0-9_-]+`, in all three. It is wider than the URL parser's and accepts every existing fname. |
| MOD-I272 | Persistence | Some checks allowed more than their columns hold, and some text had no length check. | **Fixed**, counting code points: event types 200 (9e6d45279), portlet fname, title, name and description (6ff965a38), tab names 35 (d24f302f5), local group names and descriptions 255 (f4e85a6d9), portlet list names 255 (5a87e79c6). Open for the 6.0 schema step: `UP_PROFILE_SELECTION.USERNAME` holds 70 characters against user names of 100 (`notes/persistence-fixes.md`). |
| MOD-I273 | Tenants | The tenant admin contact email was checked with strict RFC 822, which refuses non-ASCII local parts. | **Fixed** (d524f692c, 9dca1d4a7): an address is `local@domain.tld` in any script, up to 254 code points. 9dca1d4a7 checks it part by part. |
| MOD-I274 | Portlets | `JsonEntityBean.getTypeAndIdHash` turned every character outside ASCII letters, digits and `_` into `__`, so principals "pags.Café" and "pags.Cafè" shared one permission checkbox name in the portlet editor, and a permission ticked for one was saved for both. | **Fixed** (a939af933): other characters, `_` included, become `_<hex code point>_`. The keys in `/api/entities*` and `/api/permissions/principals` change with it: UPGRADING-6.0 says so (b60de6683), and the HTTP replay registers the new keys (uPortal-start 62559d980). |
| MOD-I275 | Other | Some readers and writers used the platform charset. Among them were the password reset email, the import and export reports and the skin files. | **Fixed** (0104fa1ef): UTF-8 in each. |
| MOD-I276 | Marketplace | `MarketplaceRatingImpl` cut a review at the length before trimming, so a review with spaces around it could throw, and the cut could split a surrogate pair. | **Fixed** (d05358dbb): trim first, cut at 160 code points. |
| MOD-I277 | Search | The portlet browser built `new RegExp(term, 'i')` from the search box, so `(` or `C++` threw. Searches changed case with the default locale, so under `tr_TR` "info" didn't find "INFO". | **Fixed** (7967f13c4): the term is escaped (with the `u` flag), and searches use `Locale.ROOT`. SmartLDAP already escaped its term. It now uses `Locale.ROOT` too. |
| MOD-I278 | Tenants | An address with a Unicode local part or domain passes MOD-I273, but JavaMail sends it only with `mail.mime.allowutf8=true` and an SMTPUTF8 server, and a Unicode domain needs IDNA conversion. | **Open.** Decide whether 6.0 sets `mail.mime.allowutf8` and converts domains, or documents the limit. |
| MOD-I280 | Tests | No test checked that pages fit the standard screen sizes (MOD-D52). | **Fixed** (uPortal-start e242513ea): `tests/layout/measure.ts` measures the six checks of MOD-D52 from element boxes, a helper compares the result with a baseline, and a fixture spec seeds 12 faults. |
| MOD-I281 | Tests | The portal's pages already had layout problems at the standard sizes. | **Recorded** (uPortal-start a4e9ddb83): `tests/layout/baseline.ts` lists them for 21 pages at 6 widths, and a new problem fails. Each fix removes its entries (MOD-I285 removed 385 of 615). |
| MOD-I282 | Tests | The web components weren't checked in a narrow portlet column. | **Fixed** (3a7097499). Favorites and Popular Portlets are tested at container widths of 280, 400, 800 and 1200 pixels with the same checks (`uPortal-webcomponents/src/test-support/layout.ts`). Other components add theirs once the coordinator announces the helper. |
| MOD-I283 | Theme | Respondr's body has `overflow-x: hidden`, so a page wider than the screen doesn't scroll sideways, and the part past the edge is cut off without any sign. At 320 pixels this cut off the menu toggle. | **Open.** The layout check counts it as a scroll problem, and MOD-I285 fixed the menu toggle's width. Whether the body keeps `overflow-x: hidden` is for the skin owner to decide. |
| MOD-I284 | Build | `prepareSkinResources` listed only the WebJars as its inputs. After an edit to the Respondr SCSS, Gradle took the task as up to date, and `compile-scss` built the CSS from the old copy. Only a clean build picked up the change. | **Fixed** (80da83139): the Respondr skin sources are an input of the task (`notes/hardening.md`, part 2a). |
| MOD-I285 | Theme | The layout checks found Respondr layouts that Bootstrap 5's `width: 100%` on `.row > *` and `.container-fluid` broke. Below 576 pixels the menu toggle ended 10 pixels past the screen, and the open menu laid the tabs out in a row that was cut off. From 576 pixels the first tab started 4 pixels left of the tab bar. The feedback portlet's wrapper was 0 pixels high. | **Fixed** (b34d5156f). The menu toggle is `width: auto`. In the phone menu the sidebar is 270 pixels wide with the tabs in a column. The first tab has no negative margin, and portlets in the pre-content region clear their floats. uPortal-start d2493d0d2 removes 385 of the baseline's 615 entries. UPGRADING-6.0: "Respondr's tab bar, header and phone menu fit their boxes again". The note lists the problems left for later (`notes/hardening.md`). |
| MOD-I286 | Tests | The layout checks (MOD-D52) measured only the first screen of each page. Respondr's `<html>` has `overflow-x: hidden`, so its `overflow-y` computes to `auto`, and `visibleBox()` in `measure.ts` clipped every box below the viewport. The calendar's spill at 320 pixels and the file uploader's at 390 showed only in CI, where the portlets above them are shorter (Search's Integration 38187096335, job 114616166227). | **Fixed** (uPortal 5b6148d238, uPortal-start b03d84091 and efc04f4e9): `visibleBox()` in both copies of the checks clips only where an ancestor hides overflow, and `pages.spec.ts` answers the calendar's requests with a fixed feed. The baseline records 21 new entries on 8 pages. `pages.spec.ts` passed 150 of 150 with `--repeat-each 5` (uPortal-start `notes/layout-calendar.md`). |
| MOD-I290 | Spring | `PortalStartupListener` in the copied Pluto driver needs `spring-context`, which `spring-web` 4.3 brought along and 5.3 doesn't. | **Fixed** (6e2640a52): a direct dependency (`notes/spring53.md`). |
| MOD-I291 | Spring | With Spring Session 2 on Lettuce, the default Redis timeout goes from 2 s (Jedis) to 60 s (Lettuce's command timeout). | **Documented** (4a2dbc096): the `org.apereo.portal.session.redis.timeout` setting keeps its name, and UPGRADING-6.0 "Sessions stored in Redis" says to set it to 2000 to keep the old limit. |
| MOD-I292 | Spring | `PortalShell` closed its context only when it was a `DisposableBean`, which Spring 5's application contexts aren't. Ehcache's JGroups threads then kept the JVM alive, so uPortal-start's `dataInit` imported everything and hung. | **Fixed** (22a67dabf): it closes the context as a `ConfigurableApplicationContext`. `PortalShellTest` fails with the old check. |
| MOD-I293 | Spring | uPortal-start's removed-API allowlist said Spring Session 2 drops the `getSessionContext()` override. 2.7's `HttpSessionAdapter` still has it, so the scan refused it. | **Fixed** (uPortal-start 9bcd8a277): the entry names that class. Spring Session 3 (P6) drops it. MOD-I355 brings back the 1.3 entry for released 5.17. |
| MOD-I294 | Spring | `HealthCheckController` had a `@RequestMapping` without a path. Spring 5.3 matches that only against an empty path, so `/health-check` answered 404. | **Fixed** (25fefef6a): it maps `/health-check`. |
| MOD-I295 | Spring | `/api/v4-3/portlet/{fname}.html` answered `text/plain` on Spring 5.3, which no longer takes the type from the extension. | **Fixed** (e9755af8a): `produces = text/html`. |
| MOD-I296 | Spring | Suffix pattern matching is off from Spring 5.3. `/api/groups.json` and `/api/v5-0/people/*.json` answer 404, and a dot in a v5-0 user name now reaches the controller. | **Documented**, and kept off, because Spring 6 removes suffix matching. UPGRADING-6.0: "URL suffixes under `/api`" (3dfcb8e38). The HTTP replay registers the changes as `spring53-suffix-groups` and `spring53-suffix-people-v50` (uPortal-start 5963efc83). |
| MOD-I300 | CI | Every uPortal-start job that runs Playwright installed the npm packages and a Chromium build from scratch. | **Fixed** (uPortal-start 996653bf7): `setup-node` caches npm, and the workflows that install Playwright cache `~/.cache/ms-playwright` by Playwright version. uPortal has no `npm ci` step to cache. |
| MOD-I301 | CI | Every cell of uPortal's CI matrix installed Chromium and ran the web component tests and the JavaScript lint, with the same result in each. | **Fixed** (88c9793e6): only Linux Temurin 21 does. The other cells pass `-PskipWebComponentTests`. |
| MOD-I302 | CI | The separate SpotBugs job set up Java and Gradle and compiled every module again (9 min 44 s in run 38143056177). | **Fixed** (1eb2d6a6f, 9512fcf91): SpotBugs runs in the Linux Temurin 21 cell after Build and Test, on the compiled classes. It writes its findings as an error annotation. The required check `Static analysis (SpotBugs and FindSecBugs)` no longer exists. |
| MOD-I303 | CI | The four `plan` jobs of uPortal-start's database workflows were separate runner starts that the build waited for. | **Fixed** (uPortal-start 523ad75d3): they are the first steps of `Build uPortal`. On a workstream push without replay changes, HTTP replay now starts that job for two steps. |
| MOD-I304 | CI | The database scripts ran as one workflow step. The step list showed only their total time. | **Fixed** (uPortal-start 6b51ea4da): each phase is a log group with its seconds. The table is a job summary and a notice annotation. |
| MOD-I305 | CI | A full CI run built Zulu and Corretto cells on every push to the integration branch and on every pull request. | **Fixed** (3cc6ca5c5, uPortal-start 3c3e8bb6d): they run only in a manual run with the new `nightly` input ticked (MOD-D55). |
| MOD-I306 | CI | G-index ran on every workstream push, about an hour of a runner each time. | **Fixed** (uPortal-start 5ca1d6fb7): it runs when the push changes persistence, SQL, schema, data files or G-index itself, in uPortal-start or in the uPortal branch of the same name (MOD-D55). |
| MOD-I307 | CI | The uPortal that uPortal-start's workflows built fell back to the branch name with its last `-suffix` dropped. `-tests-e2e-r3` tested an older `-tests-e2e` from before Hibernate 5.2 (run 38147009440). | **Fixed** (uPortal-start 1aeac8783, 7767da45f): the order is the same-name branch, the integration branch, master. The job writes repository, ref and commit as a notice annotation and in the last log lines, and the checkout uses that commit. |
| MOD-I310 | Persistence | **Cache bug.** `LocalAccountPersonImpl`, its attributes and the attribute values used `NONSTRICT_READ_WRITE`, whose `putFromLoad` compares no timestamp or version (the MOD-I204 race). A login that read a local account before a password change, an attribute change or a delete committed put the old account back into the cache for up to 30 minutes on that server. In that time the old password could log in instead of the new one, and a deleted account still loaded by id. It affects local-login accounts only. | **Owner (2026-10-11):** a cache bug, since the local password login is used only in demos. **Fixed** (841789316): `READ_WRITE` for `LocalAccountPersonImpl`, its `attributes` collection and `LocalAccountPersonAttributeImpl.values`. Its soft locks refuse a load older than the change. `LocalAccountCacheRaceTest` failed before the fix. |
| MOD-I311 | Persistence | A PAGS group definition's `members` and its test group's `tests` used `NONSTRICT_READ_WRITE` (the MOD-I204 race). A load of a definition racing an import or a PAGS admin change could keep the old membership or tests cached. PAGS evaluates group membership, and with it the permissions a group grants, from these on each login. | **Fixed** (d0ea3ed47): `READ_WRITE` for `PersonAttributesGroupDefinitionImpl.members` and `PersonAttributesGroupTestGroupDefinitionImpl.tests`. `PagsDefinitionCacheRaceTest` failed before the fix. |
| MOD-I312 | Persistence | A user's `StylesheetUserPreferencesImpl`, its `parameters` and its per-node `layoutAttributes` used `NONSTRICT_READ_WRITE` (the MOD-I204 race). A load of the preferences racing a layout save by the same user could undo the change until the entry expired and fail the next save with an optimistic-lock error. | **Fixed** (31d9cf3db): `READ_WRITE` for `StylesheetUserPreferencesImpl`, its `parameters` and `layoutAttributes` collections, and `LayoutNodeAttributesImpl.attributes`. `StylesheetUserPreferencesCacheRaceTest` failed before the fix with every value stale. |
| MOD-I320 | Theme | About 100 ms after the load event, `portal-analytics.js` set up every `.dropdown-toggle` again. It set `aria-expanded="false"` and replaced the Bootstrap instance, whatever the menu's state. A portlet's Options menu opened before then was still shown while screen readers were told it was closed, and two Playwright tests failed at random on it. | **Fixed in uPortal** (a7c127800): `aria-expanded` follows the toggle's `show` class, and `getOrCreateInstance` reuses the instance. The uPortal-start test that opens the menu on the load event (30 of 30 runs failed before the fix, 30 of 30 passed after) is still to be merged. |
| MOD-I321 | Web components | The `UserLocale` portlet's flow passed any code the form sent to `UserLocaleHelper.updateUserLocale`, which parses any string into a locale and stores it. | **Fixed for the component:** `/api/v6-0/locale` accepts only the locales in `portal_locales` and answers 400 to others. UPGRADING-6.0 says so. The portlet keeps the old behaviour until it is converted. |
| MOD-I322 | Web components | The user locale selector marks no language for a user who never saved one, and the theme then renders in the portal's default locale. | **Fixed** (c9608461f): `/api/v6-0/locale` also returns `current`, the locale the page is rendered in, and `<up-user-locale>` checks it until the user chooses a language. A stored locale that the portal no longer offers now comes back as no choice, where it made the component show a load error before. |
| MOD-I323 | Web components | A keydown listener on the portal page cancels Escape, so a modal dialog inside a web component can't be closed with it. | **Open.** Find the listener before a component relies on Escape (`notes/wc-session-timeout.md`). |
| MOD-I324 | Web components | Content-hashed web component modules are served with `max-age=0`, and the page caching filter keeps stale copies until Tomcat restarts. It affects every component. | **Open.** Serve hashed modules as immutable and leave them out of the page cache. |
| MOD-I325 | i18n | A draft of the Session Timeout note listed `session-timeout.keep-alive.failed` as English only. | **Not an issue.** The Spanish and French texts came with the conversion (`c2c49a35b`) and are on the integration branch. The row is kept so the number isn't reused. |
| MOD-I326 | REST API | **Found by the HTTP replay (local, Java 21).** `PortletPreferencesRESTController` (uPortal-api-rest) never gets `IPortletDefinitionDao`, `IPortletEntityRegistry` or `IPersonManager` injected: there's no setter and no `@Autowired`, unchanged since 5.17. So every `/api/preferences/**` request has always answered 500. The 500 also returns the exception's message as a `text/plain` body. On Java 11 that message is null and the body empty. Java 14 and later fill in `NullPointerException` messages (JEP 358), so on 6.0's Java the body names internal classes and fields. The replay registry entry `preferences-api-npe-message-java14` (`"where": "local"`) covers it, because CI's replay runs the portal on Java 11. | **Fixed** in landing 35. The addresses are removed: they never worked, and nothing in uPortal calls them. |
| MOD-I327 | Tests | `openChoices` in `background-preference.spec.ts` clicked "Change Background Image" about 100 ms into the theme's 300 ms slide of `#customizeOptions` (`overflow: hidden`, growing height). Playwright scrolled the clipped panel to the button and its hit check passed, then the slide moved the button before the click happened. The list never opened (batch 1, Integration 38145142444, job 114527308005). | **Fixed** (uPortal-start 6977963aa): the spec waits until the panel's style has no overflow. Local `--repeat-each 30`: 2 failures in 300 before, 0 in 300 after. |
| MOD-I330 | Concurrency | Removing a favorite answers HTTP 500 when the same user changes favorites in two sessions at once (3 or 4 of 30 runs of `portlet-options.spec.ts` with 4 workers, all as student). Each session loads the layout into its own `DistributedLayoutManager`. When another session has already removed the node, `deleteNode` throws `PortalException: Element with ID="n8" doesn't exist for student`. The same runs logged unique-key conflicts on `UP_LAYOUT_PARAM` (`RDBMUserLayoutStore.setUserLayout`) and `UP_AGGR_TAB_MAPPING` (`JpaAggregatedTabLookupDao.getTabMapping`). | **Open.** Reproduce with `npx playwright test tests/ux/smoke/portlet-options.spec.ts --repeat-each=30 --retries=0 --workers=4` against a local portal (`notes/options-dropdown.md`). |
| MOD-I340 | REST API | On CI runners with HSQLDB, `/api/portletList` took over 3 s on 100 renders of staff and guest in job 114546465364, and the HSQLDB Playwright step took 285 s longer in 9 of 20 runs. Locally it takes 0.2 to 1.3 s. Respondr asks for the whole registry on every page an authenticated user opens, so production pays for it too. | **Open**, paused by the owner. In run 38186680684 the server handled its 1,432 requests within 1.4 s, while 40 requests didn't complete in the browser before the next page. The cause isn't known. The approved fix, for later, loads the type-ahead list on the first focus of the search field once `-wc-search` is merged (`notes/test-speed.md`, item 2). |
| MOD-I341 | Tests | `portlet-modes.spec.ts` ran its 94 tests on one worker, 581.5 s of the 786 s HSQLDB suite in job 114546465364. | **Fixed** (uPortal-start 507911e6f) with parallel mode for its `describe`, and in each of three Integration runs its 94 tests passed on their first run in the HSQLDB job. |
| MOD-I342 | CI | Up to four uPortal-start workflows built the same uPortal commit on each push, 4.2 minutes each. | **Fixed** (uPortal-start 949f2cc95, af7c50676): `Build uPortal` uploads its build under the uPortal commit and reuses an earlier run's build of the same commit. Jobs that start before the first upload still build. |
| MOD-I343 | Build | `portalInit` built the uPortal overlay last, so its 89 s chain ended the task at 175 s. | **Fixed** (uPortal-start 6135d65f2): the other overlays' tasks run after the uPortal overlay's, and each overlay's tasks after its clean. Locally `portalInit` took 145 s and 151 s, against 170 s and 188 s. |
| MOD-I344 | Build | `tomcatStart` waited Ant's default 3 minutes in every uPortal-start `CI` cell, where uPortal isn't deployed, and then logged that uPortal was live. | **Fixed** (uPortal-start 7b2528100): it waits for any answer, then logs the status of `/uPortal`. Start Tomcat went from 182 s to 4 s. |
| MOD-I345 | Tests | `announcements.spec.ts` slept 2 s for TinyMCE and `visual-resource-server.spec.ts` 3 s for the news feed request. | **Fixed** (uPortal-start fda2361d3): `expect.poll` and `waitForPortalRequestsToSettle`. |
| MOD-I346 | CI | uPortal's build cell ran SpotBugs in a second Gradle call after the build, 482 s after 555 s. | **Fixed** (ec4823774): one Gradle call with `--continue`. With MOD-I347 the cell went from 1197 s to 666 s, with the same tests and SpotBugs tasks. |
| MOD-I347 | CI | uPortal's build cell ran with `--no-parallel`. | **Fixed** (01b1b22e0) with Gradle's parallel mode, kept with MOD-I346. |
| MOD-I348 | CI | A uPortal-start branch's Gradle cache entries took about 1.7 GB of the 10 GB limit, so about 6 of some 20 active branches fit. | **Fixed in part** (uPortal-start 6bc2d62fd): the four `Build uPortal` jobs run without a Gradle cache now that MOD-I342 reuses builds. A branch keeps only uPortal-start's entry of about 1.2 GB. Leaving Gradle's generated jars out was rejected, because the basic provider of `setup-gradle` ignores the exclude setting. Leaving the portlet WARs out waits for a timing of their download (`notes/test-speed.md`, item 9). |
| MOD-I350 | Portlets | A portlet requested before Pluto's `PortletServlet` had registered it stayed out of service until Tomcat restarted, because Pluto threw the one-argument `UnavailableException`, which Tomcat takes as permanent. After a start, uPortal-start's PostgreSQL harness rendered pages before SimpleContentPortlet's `cms` servlet had registered (runs 38173077195, 38153214673). One of the two causes of MOD-I192. | **Fixed** in two steps. uPortal-start 8946c0a64 waits until every portlet servlet has registered (`wait-for-portlets.sh`). uPortal ac864fdfd makes `PortletServlet` try the registration at once on a request and mark the servlet unavailable for one second at most (`PortletServletRegistrationTest`), and uPortal-start 0dbd3df90 puts uPortal's Pluto jars in `shared/lib`. UPGRADING-6.0: "Pluto's shared jars come from uPortal" (`notes/portlet-startup.md`). |
| MOD-I351 | Portlets | On PostgreSQL and Oracle, Announcements, Calendar and NewsReader (and Bookmarks, Feedback and Notification) draw their ids from one `hibernate_sequence`, and the schema export in the dataInit of the first three drops and creates it. When Calendar's dataInit came last, Announcements' EMERGENCY topic took a used id and Announcements failed to start (run 38160049629). The other cause of MOD-I192. | **Fixed** (uPortal-start 12ea3cd0a, c562f35bb): `dataInitHibernateSequence` runs after every dataInit task, uPortal's included, and moves the sequence past the highest portlet id, never back. A `mustRunAfter` chain fixes the order to Calendar, NewsReader, Announcements (`notes/portlet-startup.md`). |
| MOD-I352 | Portlets | Long-term fix for MOD-I351: give Announcements, Calendar and NewsReader a sequence each (`<generator class="sequence">` with its own sequence name). | **Open**, proposed. They are separate Apereo projects. |
| MOD-I353 | Tests | `prepare()` in uPortal-start's `tests/db/gindex/gindex.sh` runs under `set -o pipefail` and reads `PIPESTATUS[0]` after `gradle ... \| tee ... \| grep ... \|\| true`. When Gradle fails, `\|\| true` runs and sets `PIPESTATUS` to its own 0. The failed deploy is then logged as "deploy and dataInit ... ok", and the job fails 8 minutes later at "template user" with "uPortal did not answer" (uPortal-start G-index run 38197028378, attempt 1). | **Open.** Capture `st=("${PIPESTATUS[@]}")` right after the pipeline, without `\|\| true` on it, and test `st[0]`. |
| MOD-I354 | Portlets | On PostgreSQL 18 the Emergency Alert portlet's (NotificationPortlet) action `invokeNotificationService` sometimes answers 500 on the first try ("ExceptionLoggingFilter ... unhandled exception 'null'"). `portlet-modes.spec.ts` "emergency-alert: view" and "favorites: view" were flaky in Search's Integration 38194428844 (postgres-18 job 114635819810). | **Open.** Find the exception. |
| MOD-I355 | Tests | The integration branch's uPortal-start CI and Migration equivalence jobs deploy released uPortal 5.17.9, which has Spring Session 1.3, so `overlays/removed-api-allowlist.txt` needs a line for each Spring Session version. P4-1 replaced the 1.3 line (MOD-I293), and both jobs failed (CI 38197735742, Migration equivalence 38197735758). | **Fixed** (uPortal-start 9c0bf71dd): the 1.3 line is back. It goes when no job deploys 5.17. |
| MOD-I360 | Persistence | **Data loss on MariaDB 11.6+.** A layout save that overlaps another save of the same user fails with 1020 "Record has changed since last read in table 'up_layout_param'": `setUserLayout` reads, then deletes and inserts the user's rows, under REPEATABLE READ with `innodb_snapshot_isolation`. Parallel sign-ins of one user each save the merged layout. Found by uPortal-start run 38204127794, job 114669441841 (G-migrate to MariaDB 12.3). | **Fixed** (aaa3740f9a): the layout store's transactions run under READ COMMITTED. `testLayoutSavedBetweenReadAndWrite` fails on the old code on MariaDB 12.3 and passes on all six vendors. Upstream candidate (`notes/mariadb-layout-store.md`). |
| MOD-I361 | Persistence | `RDBMUserLayoutStore.getNextStructId` read `NEXT_STRUCT_ID`, updated it where unchanged and ignored the update count, so two requests of one user could get the same structure id on every database (1020 on MariaDB 11.6+). | **Fixed** (3889b6a528): increment first, then read. `testStructIdTakenBetweenReadAndWrite` fails on the old code on HSQLDB (`s1` twice) and MariaDB 12.3, and passes on all six vendors. Upstream candidate. |
| MOD-I362 | Persistence | `HibernateStyleCounterStore`'s compare-and-set on `UP_SEQUENCE` fails with 1020 on MariaDB 11.6+ when two servers fetch a block of the same counter at once. The store's retry never runs. User and group creation in a cluster. | **Fixed** (2ca31369b9): `counterStoreTransactionOperations` runs under READ COMMITTED. `testBlockTakenBetweenReadAndWrite` builds the production bean, fails on the old definition on MariaDB 12.3 and passes on all six vendors. Upstream candidate. |
| MOD-I363 | Layout | **Lost layout changes.** The layout cache is shared by all sessions of a user, and every sign-in evicts it. Each other session then reloads with the PLF copy it took at its own sign-in, merges into it in place (unsynchronized, so two requests of one session give `DOMException NOT_FOUND_ERR` and a 500) and saves that old copy when the merge changed it. A tab added in another session is deleted, and a reset is undone. All databases, not new in 6.0. Found by reset-my-layout:181 and :211 (runs 38204127794, 38672160727). | **Fixed** (7b1c086fd0, 2878fb83f3, a07f25ac05, owner's options A and 2): `getDistributedUserLayout` is synchronized and reads the PLF from the database on a cache miss, `saveUserLayout` saves the session's PLF without a lookup, and a reset purges the user's cache entries after its commit. `DistributedLayoutManagerReloadTest` fails on the old code (NOT_FOUND_ERR, lost tab, undone reset). uPortal-start 3185b546e and 964c3ea92: the reset specs run serially, the API one as the developer and the UX one as the new student `riley`. Upstream candidate. |
| MOD-I364 | Layout | An explicit layout edit (such as addTab) in a session whose PLF is older than another session's save still overwrites that save with a whole-layout copy, and so does a reload's save in the moment between its read and its write. Users with two devices or windows can lose changes. | **Open.** Needs per-user layout versioning (a version on `UP_USER_LAYOUT`, checked when the layout is saved), so that an old copy is refused or merged. |
| MOD-I365 | JDK 21 | At the integration tip (Hibernate 5.2.18, javassist 3.30.2, Spring 5.3), uPortal's `dataInit` and SimpleContentPortlet pass on JDK 21 without opens. The CalendarPortlet, NewsReaderPortlet and Announcements data steps fail with `InaccessibleObjectException`, because Hibernate 3's javassist and Spring's cglib call `ClassLoader.defineClass`, and the Cernunnos scripts' Groovy engine opens `String` and `HashSet` constructors. The Calendar and NewsReader schema steps hide their failure (`failonerror: false`) | **Fixed** (uPortal-start, commit 1 and `ea1132786`): `portalJvmArgs` opens `java.lang`, `java.util` and `java.io` to every forked data tool. NewsReader's `dataExport` needs `java.io`. Measured again on 2026-11-08 at uPortal `0cf02679f`: without them the three data steps fail on JDK 21, with them every step passes. On JDK 11 they remove four of seven illegal reflective access warnings |
| MOD-I366 | JDK 21 | Released uPortal 5.17.9's `dataInit` fails on JDK 21 without the `java.lang` opens (Spring 4.3's `ConfigurationClassEnhancer`). 5.17.9 with commit 1 imports its data and its portal starts on JDK 21 and Tomcat 9.0.122, so the equivalence job's 5.17.9 side can move to 21 | **Fixed** by commit 1. The workflow change belongs to P4-2 commit 4 |
| MOD-I367 | CI | The replay job's reference, uPortal-start `master`, uses Gradle 6.9.4, which can't run on JDK 21 (`Unsupported class file major version 65`). Its Tomcat 8.5.100 runs 5.17.9 on JDK 21 when Gradle and the data tools stay on JDK 11 | **Fixed** in landing 29: the replay job keeps JDK 11 for Gradle and the reference portal, and runs our portal on 21. (`notes/portal-on-jdk-21.md`) |
| MOD-I368 | Tomcat | Tomcat 9's `daemon.sh` (jsvc) reads `setenv.sh` but doesn't add any module opens, and jsvc ignores `JDK_JAVA_OPTIONS`. On JDK 21, Announcements, NewsReaderPortlet and NotificationPortlet then fail to start. `catalina.sh` and `catalina.bat` add the opens | **Fixed** (uPortal-start, commit 2): `setenv.sh` adds the `java.lang` opens. `setenv.bat` isn't changed, because procrun doesn't read it |
| MOD-I369 | Process | A local probe of `master` hung for an hour. A stop that checked the wrong port left a Tomcat running, and its HSQLDB locks blocked the next `portalInit`. SIGTERM didn't stop that Tomcat (JGroups `JDBC_PING` shutdown hook). Changing the ports of an old checkout must cover `verifyTomcatState` too, and a probe should check that its ports are free before `portalInit` | **Lesson** |
| MOD-I370 | Tests | The RTL spec measured `#webSearchContainer`, which the search web components removed (uPortal-start b0b658e97). Both came in one batch (459446824). | **Fixed** (uPortal-start 940b3ff17): the spec measures `<up-search-launcher>` (`notes/fix-tip.md`). |
| MOD-I371 | CI | The Query budgets, Cluster and Load jobs downloaded `uportal-maven-local` after uPortal-start 949f2cc95 renamed the artifact. af7c50676 changed only the browsers job. | **Fixed** (uPortal-start 74101d80e): they download `needs.uportal.outputs.artifact`. The Load job runs only nightly and is untested. |
| MOD-I372 | Persistence | The 5.17 schema on SQL Server stores portlet-list names as `varchar`, so text outside windows-1252 becomes `?`. uPortal-start 967daa074 brought the check into CI. | **Tests adapted** (uPortal-start 76677a001, d1326f514): the spec checks the stored name by vendor. MOD-D44 fixes it in the 6.0 schema step. |
| MOD-I373 | Tests | On the prototype machine, Chromium 1248's `chrome-headless-shell` (Playwright 1.64) crashed with SIGSEGV in `pages.spec.ts` at 768 pixels on the staff and faculty tabs, with one worker too, and on the integration tip as well. /dev/shm had 8.8 GB, and the machine was near its memory limit. Chromium 1208 ran the same 150 tests without a crash. | **Local only.** CI on Chromium 1248 passed `pages.spec.ts` without a crash (layout-calendar job 116224145491). uPortal-start `notes/layout-calendar.md`. |
| MOD-I374 | Tests | `layout-checks.spec.ts` builds its pages with `page.setContent`, which has no doctype, so they render in quirks mode and the portal's pages don't. A fault that depends on the size of `<html>` behaves differently there than in the portal or in Vitest. | **Open.** Adding `<!doctype html>` to the fixture pages is for the test owner to decide, since it can change what the other faults measure. |
| MOD-I375 | Portlets | The request-level cache of `PortletEntityRegistryImpl.getPortletEntityMap` never hits: it reads the key `PORTLET_ENTITY_ATTRIBUTE + threadId` and stores under `PORTLET_ENTITY_ATTRIBUTE`. Found in batch 1 (wc-background-preference). | **Open.** |
| MOD-I376 | Tests | uPortal-start's `tests/query-budget/run.sh` reads `-PtomcatHttpPort` for its own check but doesn't pass the port to `query-budget.mjs`, which defaults to 8080. A local run on another port needs `PORTAL_BASE_URL`. | **Open**, small (`notes/fix-tip.md`). |
| MOD-I377 | CI | uPortal-start's Windows CI run 38203657042 ran out of Java heap in `removedApiScan`. | **Open**, intermittent. |
| MOD-I378 | Tests | `visual-resource-server.spec.ts:153` ("student home (with portlet thumbnails)") was flaky on tip run 38204127794 and in layout-calendar Integration job 116224145491, where it passed only on a retry and the job failed on `rtl-theme.spec.ts:123`. | **Open.** Cause found on the landing 1 local matrix and reproduced on the integration tip: CalendarPortlet 2.7.4's `calendarNarrowView.jsp` puts `javaScriptEscape` output in JSON, so the French text `Voir plus d'évènements` becomes `\'` and the JSON doesn't parse. A student set to French gets it every time. In the suite, `user-locale.spec.ts` sets the shared student to French while other specs run. Fix it in the Calendar portlet upgrade, or give user-locale a user of its own. |
| MOD-I379 | Tests | `user-locale.spec.ts:121` was flaky on PostgreSQL 18 (java-time-jpa job 116253776217) and failed on batch 1 (run 38672648246). `favorites.spec.ts:120` was flaky on HSQLDB (job 116253776202). | **Open.** Queued after landing 1 with MOD-I378. Favorites changes the student's layout in parallel, which may share the cause of MOD-I363, so recheck it on the landing 1 tree. |
| MOD-I380 | Tests | `favorites.spec.ts` fails at random when it runs in parallel with `portlet-options.spec.ts`, since both change the student's layout: 3 of 5 rounds on the tip, 1 of 5 on the layout-store branch. | **Open.** Give it a user of its own, as the reset specs got one (MOD-I363). |
| MOD-I381 | i18n | The de, ja, lv, mk and sv bundles still tell the user to sign in again after Reset My Layout, and the i18n build check doesn't read those bundles. | **Open**, small. |
| MOD-I382 | Persistence | Other code that reads and then updates a row may fail with 1020 on MariaDB 11.6+, as the layout store did (MOD-I360): stylesheet user preferences, portlet preferences and portlet cookies (`notes/mariadb-layout-store.md`). | **Open.** |
| MOD-I383 | Tests | Local runs of the landing 1 tree had failures with no known cause: `popular-portlets.spec.ts:226`, `favorites.spec.ts:314`, `self-edit-account.spec.ts:270`, and `reset-my-layout.spec.ts:238`, where riley's login ended with `ERR_ABORTED`. The last one fails at random on postgres-18 in run 38689486418 too. | **Open.** Unattributed. |
| MOD-I384 | Tests | The cluster test's `lock-overlap.mjs` reads the local time in the portal log as UTC, so `no-overlap` fails on a machine outside UTC. The local matrix found it on a machine set to MST. | **Open**, small (uPortal-start). |
| MOD-I385 | Tests | With `failOnFlakyTests`, the set of tests that pass only on a retry changes from run to run under load (favorites, portlet-options, search, user-locale, background-preference, per-role-pages, self-edit), on the tip and on batch 1 alike. | **Open.** The flake work after landing 1 starts from the local matrix lists. |
| MOD-I386 | Tests | On the postgres 16 to 18 G-migrate pair, the target suite fails `pages.spec.ts:121`: the admin permissions manager overflows sideways at 390 pixels. It failed the same way on batch 1. Landing 1 local matrix. | **Fixed** (uPortal `bad0bc1ae`, uPortal-start `28a9886e1`): the overlap check compares each line box of a control, not its bounding box. A link that wraps in running text has a bounding box over both lines, which overlapped the links beside it. On the migrated database the Permissions portlet's row order (MOD-I389) put two wrapped links next to each other. Reproduced on HSQLDB with that order. The postgres 16 pair runs again in landing 2's Integration push run (`notes/admin-390.md` in uPortal-start). |
| MOD-I387 | Tests | On the postgres 15 to MariaDB G-migrate pair, the target suite had no failures, but it went red under `failOnFlakyTests` because some specs passed only on a retry: `portlet-modes.spec.ts` ("what is uPortal" and "word of the day") and `reset-my-layout.spec.ts:326`. Landing 1 local matrix. | **Open.** Part of the flake work in MOD-I385. |
| MOD-I388 | CI | `tip-status.sh` counts a uPortal-start run on the uPortal-start tip, but the run doesn't say which uPortal commit it built. When the coordinator merges a change to uPortal alone, uPortal-start's tip doesn't move. Its runs still count as green although they tested the older uPortal tip. | **Open.** Read the commit from the `uPortal under test` annotation of the `Build uPortal` job and compare it with the uPortal tip, or start a uPortal-start run after each merge that changes only uPortal. |
| MOD-I389 | Portlets | The Permissions portlet lists the owners in row order and each owner's activities in `HashSet` order (`PermissionOwnerImpl`). Names that share a hash bucket come in the order the database returns their rows. The page differs between databases and after a copy. Found by MOD-I386. | **Open**, small. Sorting by name changes the markup. The replay then needs an intended difference. |
| MOD-I390 | Tests | `search-web-component.spec.ts` saved Spanish and French for the shared student. A spec that signed in as the student meanwhile got Spanish pages: `reset-my-layout.spec.ts:289` and `:308` were flaky in Integration 38775913145 (jobs 116563567668, 116563567769, 116563568282). | **Fixed** (uPortal-start `eee4ec9a3`): the language tests sign in as the developer (`notes/retry-flakes.md`). |
| MOD-I391 | i18n | `PUT /api/v6-0/locale` answers 500 when two sessions of one user save the language at the same moment: `RDBMLocaleStore.updateUserLocales` deletes, then inserts, and the second insert violates `UP_USER_LOCALE`'s primary key. With two different locales PostgreSQL keeps both rows. | **Fixed** (uPortal `fix(i18n): save one user's language from two sessions in turn`): a save locks the user's `UP_USER` row first and runs under READ COMMITTED. `RDBMLocaleStoreConcurrencyTest` fails on the old code on HSQLDB, PostgreSQL 16 and MariaDB 10.11, and on HSQLDB without the READ COMMITTED line. A user id without an `UP_USER` row logs a warning and saves as before (`notes/portal-races.md`). |
| MOD-I392 | Security | `EntityTypes.getEntityIDFromType`'s cache key `#type.Name` fails on Spring 5.3 on the first call and after the garbage collector clears an entry of `ClassUtils`' interface method cache: SpEL calls `Principal.getName()` on `IPerson.class`. A sign-in then fails with "Invalid username or password", and a render or REST call answers 500. Cause of MOD-I383's `reset-my-layout.spec.ts:238`, and of the three tests that passed only on a retry in landing 2's tip run 42463431999 (jobs 128678268222, 128678268220, 128678268241). | **Fixed** (uPortal `fix(core): key the entity type id cache by the class`): the `Class` is the key. `EntityTypesCacheTest` fails on the old key. No other key or expression in uPortal has the fault. |
| MOD-I393 | Tests | `importLocalAccount` named accounts `<prefix>-<time>-<n>` with a count per worker. The self-edit specs keep their counts in step and could ask for the same user in the same millisecond. The second import answered 500 (unique key on `UPU_USER_NAME`). `self-edit-account-component.spec.ts:255` was flaky in run 42455427048 (job 128653803621). | **Fixed** (uPortal-start `3900fb4a1`): the name contains the worker's index (`notes/retry-flakes.md`). |
| MOD-I394 | Persistence | Overlapping imports of new users deadlock on MariaDB (1213): `UserImporterExporter.importData` updates, then inserts, under REPEATABLE READ, and InnoDB's gap locks on `UPU_USER_NAME` block both inserts. `self-edit-account.spec.ts:256` was flaky in job 116563567479. | **Fixed** (uPortal `fix(io): import users under read committed`): the import runs under READ COMMITTED. `UserImporterExporterConcurrencyTest` fails on the old code on MariaDB 10.11 with 1213, and on every database, HSQLDB included, when the import doesn't ask for READ COMMITTED. |
| MOD-I395 | Tests | HTTP replay: the mask for HTTP dates wanted a two-digit day. The health check writes its time with java.time's `RFC_1123_DATE_TIME`, which writes `Sun, 8 Nov 2026` on days 1 to 9, in 5.17.9 and in 6.0 alike. The replay failed on five health check requests on 2026-11-08 (runs 42455427011, 42455714380, 42456118615, 42458398153). | **Fixed** (uPortal-start `8cf291842`): a JSON string's RFC 1123 date may have a one-digit day. Header dates keep IMF-fixdate (`notes/replay-date.md`). |
| MOD-I396 | Tests | HTTP replay: runner image ubuntu24/20261101.360 lists uPortal-start's data files in another order, and `dataInit` gave the IPerson entity type the id 13 in place of 14 with the same uPortal build. The replay didn't mask the type in person principal keys (`14.admin`), and seven exchanges failed on 2026-11-08 (the same runs). | **Fixed** (uPortal-start `64ecd1a60`): the type of every `principalString` is masked. `replay --actual` applies the current masks to a saved run (`cf5545547`) (`notes/replay-date.md`). |
| MOD-I397 | CI | On 2026-11-08 the tip's Cluster and DB harness: postgres-18 jobs (Integration 42463431999) and In place: mariadb-12.3 and Copy: mariadb-11.4 to postgres-18 (Migration equivalence 42463431964) failed before any test ran. The Gradle wrapper gave up on services.gradle.org after 10 s (`networkTimeout=10000`, `retries=0`). Every Gradle job downloads the distribution when its branch has no Gradle cache entry, as on a topic branch's first push or after a build file change. The tip's entry of 2026-10-15 was gone after 24 days without a push, and 32 jobs downloaded the distribution on that push. | **Open**, reduced (uPortal-start `bcafa500b`, `67305c887`, uPortal `7431fb51e`): the wrapper waits 30 s for each read and retries the download 6 times, 5 s to 160 s apart (315 s for a run of fast 504s). services.gradle.org redirects to GitHub releases, which answered 504 from 09:51 to at least 10:24 on 2026-11-08. On this branch's two pushes 12 of 20 downloads passed, where the old settings would have passed 6. A longer outage still fails the job. Reusing one copy of the distribution would avoid it, an open decision for the owner (`notes/gradle-download.md`). uPortal's wrapper, which the `Build uPortal` jobs run, has the same values. |
| MOD-I398 | CI | The job that saves a branch's Gradle cache (MOD-D53) saves it even when it fails. Playwright: postgres-18 (128700895467) failed in the distribution download on 2026-11-08 and saved a 484-byte entry for its key. An entry is never replaced, so every later push with the same build files restores an empty Gradle home and downloads everything again. | **Fixed** (uPortal-start `2b98bb156`, `bd09a3a13`): the saving jobs of `integration.yml` and `CI.yml` end with a step that runs only after a failure or a cancellation (`if: ${{ !success() }}`). It sets `GRADLE_CACHE_JOB_FAILED`, and `cache-read-only` is true when that is set. The post step evaluates the input again, so a failed or cancelled job saves nothing (`notes/gradle-download.md`). |
| MOD-I399 | Layout | Saves of one user's layout that overlap fail on PostgreSQL with `DuplicateKeyException` on `up_layout_param_pkey`: `setUserLayout` deletes, then inserts, and the second save's delete doesn't see the rows the first one committed. For a first layout both saves insert the same keys on every database. Parallel sign-ins of one user each save the merged layout. `background-preference.spec.ts:124` failed at the student's sign-in in job 116563567769 (run 38775913145). | **Fixed** (uPortal `fix(layout): save one user's layout from two requests in turn`): a save first locks all of the user's `UP_USER_PROFILE` rows, since the profiles share the layout id. The `UP_USER` row would close a cycle with `updateNode`'s directive ids under the layout manager's monitor, and `testStructIdTakenWhileALayoutSaves` fails with it. A reset of every profile takes the rows with the same statement first. `RDBMUserLayoutStoreConcurrencyTest` fails on the old code on HSQLDB (MVCC), PostgreSQL 16 (the CI error) and MariaDB 10.11, and checks under a SERIALIZABLE default that saves run under READ COMMITTED. MOD-I360's test runs its second save in a thread and still fails before MOD-I360 (1020) (`notes/layout-save-lock.md`). |
| MOD-I400 | Portlets | **French users get the Calendar without its labels and a script error.** CalendarPortlet 2.7.4's `calendarNarrowView.jsp` writes the labels of `<calendar-portlet>` as JSON in a `<script type="application/json">`, each with `<spring:message javaScriptEscape='true'/>`. Spring's JavaScript escaping writes an apostrophe as `\'`, which JSON doesn't allow. `messages_fr.properties` has `view.more.events=Voir plus d'évènements`, so for a user whose language is French `JSON.parse` fails at that label: the console shows `calendar-portlet: invalid i18n JSON SyntaxError: Bad escaped character in JSON`, and the element falls back to its English labels. Every French user gets it on every page with the Calendar in narrow view, such as Welcome. `calendarWideView.jsp` has the same pattern, but none of its French labels has an apostrophe today. Found by `visual-resource-server.spec.ts:153` (HSQLDB job 116563567542), when `user-locale.spec.ts` had the shared student in French. Since this topic's test users, no spec puts a shared user in French, and the suite doesn't see it. | **Open**, the owner's choice. (1) An overlay in uPortal-start. `overlays/CalendarPortlet/src/main/resources/i18n/messages_fr.properties` with `’` (U+2019) in place of the apostrophe fixes today's text only. Replacement JSPs that write the labels with JSON escaping fix any label. (2) A CalendarPortlet release that writes the JSON with a JSON encoder. Whether one after 2.7.4 exists couldn't be checked here, since Maven Central answers 429. (3) An upstream report to the CalendarPortlet project with the cause and the JSP lines. A Playwright test that signs in as a French user of its own, opens Welcome and expects an empty console would show the fix. |
| MOD-I401 | Tests | Specs changed a shared user's language or layout while other specs signed in as that user: `user-locale.spec.ts` (the student's language), `favorites.spec.ts` and `portlet-options.spec.ts` (the student's layout), `web-component-channel.spec.ts` (faculty's layout), and the language tests of `search-web-component.spec.ts` and `session-timeout.spec.ts`, which saved the developer's language next to each other (MOD-I391). Behind MOD-I378, MOD-I379, MOD-I380 and the shared-user part of MOD-I385. | **Fixed** (uPortal-start, `ccr-43ba0785-hzlrj5-test-users`): global-setup imports an account per spec and worker slot, and those specs sign in as it (`notes/test-users.md`). Open: `pluto-testsuite.spec.ts` and `api/reset-my-layout.spec.ts` both change the developer's layout. |
| MOD-I402 | Tests | `user-locale.spec.ts` opened the next page while the language component reloaded the page after Update, also when the language stayed the same, and the page load ended with `net::ERR_ABORTED`: 3 of 50 tests on the tip and 9 of 50 with the spec's own user in local runs. | **Fixed** (uPortal-start, `ccr-43ba0785-hzlrj5-test-users`): `chooseLanguage()` waits for the reloaded page. 0 of 80 locally afterwards. |
| MOD-I403 | Security | **Cache bug.** A permission check that raced a permission change could keep the old decision after the change, on the node that made the change or on another. It lasted until the entry expired (180 s in `PRINCIPAL_HAS_PERMISSION`, 300 s in `HAS_UNBLOCKED_GRANT`, 6 hours for the principal's cached permission set). On another node a check between the replicated clears of `PRINCIPAL_HAS_PERMISSION` and `HAS_UNBLOCKED_GRANT` (emptied in that order) recomputed the decision from the old answer, and on any node a check that read the permissions before the clears stored its result after them. Found by uPortal-start's cluster test (run 42458398202, job 128662855202, `permission-session`: a session on node B denied 150 s after the grant), once in 24 runs since MOD-I212. `PermissionDecisionCacheRaceTest` fails 6 of 6 on the integration branch. | **Fixed** (`permission-race` 14a3ecc10): `HAS_UNBLOCKED_GRANT` is emptied first, and a marker entry in it (`DecisionCacheMarker`), removed before each step of a change and replicated, keeps a check's result out of the three caches when a change happened while it ran. It uses Spring's `Cache` API, without an Ehcache listener (MOD-D43). uPortal-start's cluster test adds `permission-rounds` and logs the cache replication messages. |
| MOD-I404 | Caching | Ehcache 2 refuses `putIfAbsent` and the other compare-and-set operations on a cache with a replicator, so `Cache.putIfAbsent` through Spring throws `CacheException` on the 112 caches `ehcache.xml` gives a JGroups replicator. Unit tests that build caches without a replicator don't see it. | Open, for the provider switch (P4-3). No uPortal code calls it on a replicated cache today. `DecisionCacheMarker` uses `put`, and `PermissionDecisionCacheRaceTest` gives its caches a replicator, so it fails if `putIfAbsent` comes back. |
| MOD-I405 | Security | The decision marker leaves an old answer cached in these cases, both while a node empties one of the decision caches with a "remove all". A member's answer in `HAS_UNBLOCKED_GRANT` computed from a parent group's old answer, read before the loop removed it and stored after the loop removed the member's key, stays for 300 s. It needs a change to a group's permission. `AuthorizationImpl` answers an activity the database doesn't define with the cached administrator decision from `PRINCIPAL_HAS_PERMISSION`, and the same order of reads and stores keeps that answer for 180 s. The window is one loop, measured in CI at up to 26 ms. | Open, for the owner (`notes/permission-race.md`). A second removal of the marker and a second clear after each loop would close both, and so would having the fallback call the policy directly. |
| MOD-I406 | Layout | A layout reload inside a caller's transaction keeps the user's layout row locks after the layout manager's monitor is released. `StylesheetUserPreferencesServiceImpl.setLayoutAttribute` (`@Transactional`) can reload and save in its first `getUserLayout()`, then take the monitor again through `removeLayoutAttribute`. A save in another request of the same session that holds the monitor and waits for those rows then deadlocks with it, and the database can't see it: on PostgreSQL both requests hang. A first-layout reload in that transaction also holds `UP_USER` (MOD-I361). From the review for MOD-I399, not seen in a run. | **Open.** Read the layout before the transaction starts, or keep the reload out of the caller's transaction (`notes/layout-save-lock.md`). Since landing 27, `updateNode` and `setUserPreference` keep the shared document locked during database calls, so a hang through `updateNode` would block all of the user's sessions and not only one. |
| MOD-I407 | Tests | The cluster test's `failover-takeover` read `UP_MUTEX.SERVER_ID` once a second, and uPortal clears that column when it releases a lock. The check missed a takeover run shorter than the interval between two reads: node B took the aggregation lock 62.8 s after node A's last update and held it for 861 ms, and the check failed after 148 s in Integration 42485157612 (job 128746222923), once in 43 runs since 2026-10-11. | **Fixed** (uPortal-start, `test(cluster): find the takeover by the lock's last holder`): the check reads the node that locked the mutex last (`PREV_SERVER_ID` after a release) and its `LOCK_START`. A replay of the failing run's lock writes on PostgreSQL 16 missed the takeover in 14 of 40 trials before, 0 of 40 after (`notes/tip-reds-4.md`). |
| MOD-I408 | Rendering | **500 on a page render under load.** With aggregation on, `ResourcesElementsProviderImpl` (resource-server-utils) returns one cached `DocumentFragment` of a skin's head elements to every request, and the JDK's DOM isn't safe to read from two threads. Renders that copied it at once (`skinResources` in `resourcesTemplates.xsl`) could read `null`, and the render failed with a `NullPointerException` in XSLTC's `nodeList2Iterator`. `portlet-list.spec.ts:401` passed only on a retry in job 128746222969 (run 42485157612), and run 38672160727 had it on HSQLDB and PostgreSQL 18. | **Fixed** (uPortal, `fix(web): give each page render its own copy of the skin elements`): `ResourcesElementsXsltcHelper` returns a copy made under the shared list's lock. `ResourcesElementsXsltcHelperTest` fails 6 of 6 on the old code and passes 6 of 6. Upstream candidate, for resource-server-utils too (`notes/tip-reds-4.md`). |
| MOD-I409 | Build | Since the Gradle 9 upgrade (`798d0c098`) uPortal's `build.gradle` gave every CodeNarc task an empty compilation classpath. CodeNarc's enhanced rules (`CloneWithoutCloneable`, `JUnitAssertEqualsConstantActualValue`, `MissingOverrideAnnotation`, `UnsafeImplementationAsMap`) didn't run, and each build printed 571 "unable to resolve class" lines. With the classpath, the rules found six `assertEquals` calls in `AnyUnblockedGrantPermissionPolicyTest` with the expected and actual values swapped | **Fixed** (uPortal `0d5c8206b`, `7950d3751`): each CodeNarc task gets its source set's classes and compile classpath. 8 files, 0 violations, and a swapped call fails `codenarcTest` |
| MOD-I410 | CI | When a web application failed to start, uPortal-start's job log showed only Tomcat's SEVERE line ("Exception sending context initialized event"). The exception and its causes were only in the logs inside the artifact (MOD-I192) | **Fixed** (uPortal-start `1a92c45b7`, `b6c736499`): `tomcat-log-summary.sh` prints the exception and `Caused by:` lines after a SEVERE line, without stack frames, in the job log and the summary. It reads the localhost logs first and prints a SEVERE line only when an exception follows it, so plain SEVERE lines don't push the cause past its limits. `tomcat-log-summary.test.sh` checks 0, 167 and 400 of them |
| MOD-I411 | Import/export | uPortal's `dataImport` of its own `dataExport` fails on every permission set: the exporter writes `import-permission_set_v5-0.crn` as the script, and `importExportContext.xml` defines an importer bean for `import-permission_set_v3-1` only ("has no registered importer or upgrader support"). 8 of 238 exported files on the quickstart data, on JDK 11 and 21 alike. Found by the jdk21-opens review measurements. Since 5.0.0-M10, when the exporter, the data type and the import script moved to v5-0 and the importer stayed at v3-1. Released 5.17.9 and upstream master have it too. **Upstream candidate** | **Fixed** (`permission-set-import` `658fa8178`): `permissionSet50Importer` runs `import-permission_set_v5-0.crn` for the v5-0 key. `ImportExportContextTest` exports two permission sets and imports them again, and checks that an importer or upgrader takes the key each exporter writes. Both fail on the tip and on the released 5.17.9 war, and pass with the fix, which applies to 5.17.9 unchanged |
| MOD-I412 | Import/export | `StylesheetDescriptorPortalDataType` lists the 2.6 theme and structure keys, and no importer or upgrader takes them, so a uPortal 2.6 stylesheet file fails with "has no registered importer or upgrader support". The same in 4.3.2. The exporters write 4.0 only. Found by the `permission-set-import` check of every data type | **Open**, for the owner: remove the two keys, or document that 2.6 stylesheet files can't be imported. Upstream candidate |
| MOD-I413 | Persistence | The `DATE` binding of Hibernate 5.2.18 ignores `hibernate.jdbc.time_zone`. Its `DateTypeDescriptor` binds and reads `DATE` without a calendar. `TIME` and `TIMESTAMP` use the setting. A `LocalDate` converter returning `Date.valueOf` stores the same date as Jadira (`databaseZone=jvm`). A Hibernate version that binds `DATE` with the UTC calendar would store dates a day early ahead of UTC. | **Guarded:** `JavaTimeColumnStorageTest` asserts the stored literals in UTC, America/New_York and Australia/Sydney, and the Sydney goldens. Recheck at P4-3 (Hibernate 5.6) and P6 (Hibernate 6 and 7). (`notes/java-time-jpa.md`) Rechecked on Hibernate 5.6.15 on 2026-11-10 (`notes/hibernate56.md`). |
| MOD-I414 | Persistence | The user types on Jadira's SPI must leave it before Hibernate 6. The user types of the `fname`, `nullSafeString`, `qname`, `json`, `stats_json` and `windowState` typedefs (`FunctionalNameType` in uPortal-core, `NullSafeStringType`, `QNameType`, `JacksonType` and `StatisticsJacksonType` in uPortal-rdbm, `WindowStateType` in uPortal-rendering) extend `org.jadira.usertype.spi.shared.AbstractSingleColumnUserType`, and their column mappers extend `AbstractStringColumnMapper`. Jadira has no Hibernate 6 support. Joda-Time and Jadira's `usertype.core` are gone (P3-5). | **Open:** rewrite the six as `AttributeConverter`s or plain `UserType`s before P6, with the round trip on their columns. Until 2026-11-08 this row, the build comment and UPGRADING-6.0 named `fname` alone. (`notes/java-time-jpa.md`) |
| MOD-I415 | Import/export | The event aggregation import read only `--MM-dd` quarter dates. Under 5.17, a file with `--1-1` or a full ISO date as a quarter's start imported, because Joda-Time's `MonthDay.parse` accepted both. | **Fixed:** `EventAggregationConfigurationImporterExporter.parseMonthDay` reads those forms (`QuarterMonthDayParsingTest`). Joda-Time read more forms, which 6.0 refuses: `2026-4-1`, `2026-04`, `2026`, `2026-W14-3`, `2026-091` and `+2026-04-01`. UPGRADING-6.0 lists the forms the import reads (D3, 2026-11-08). (`notes/java-time-jpa.md`) |
| MOD-I416 | Build | `portlet-ws-util` 1.1.3 declares joda-time 2.2. With uPortal's own joda-time gone, it would have put 2.2 on the classpath. | **Fixed:** excluded in uPortal-webapp. Only its `org.jasig.xml.bind.JodaTypeConverter` uses Joda-Time, and nothing in uPortal or uPortal-start loads it. UPGRADING-6.0 tells overlay authors who use that class to add joda-time themselves. (`notes/java-time-jpa.md`) |
| MOD-I417 | Time zones | The JVM zone ids `EST`, `MST`, `HST` and `SystemV/*` meant other zones to Joda-Time. `DateTimeZone.forTimeZone` maps `EST` to America/New_York, `MST` to America/Denver, `HST` to Pacific/Honolulu and every `SystemV/` id to UTC. `java.time` reads the first three as fixed offsets and the `SystemV/` ids by their own rules. With `TZ=EST`, a term that 5.17 stored during daylight saving time reads a day early, and 197 of 655 lines of the review's aggregation comparison differ. | **Mitigated**: `JvmTimeZoneCheck` logs a warning at startup with the region id to set, and UPGRADING-6.0 explains it. The code doesn't copy Joda-Time's mapping (coordinator, 2026-11-08). (`notes/java-time-jpa.md`) |
| MOD-I418 | Events | The `java.time` floors differed from Joda-Time's where a daylight saving change isn't on a local hour or repeats midnight. In Pacific/Chatham, five-minute intervals stopped moving forward on 2026-04-05, and a statistics report of that day ran out of memory. In America/Havana and Atlantic/Azores, an instant in the repeated hour got the first midnight as its day's start, and an imported term that starts on such a day was stored an hour earlier than 5.17 stored it. | **Fixed**: `AggregationInterval.determineStart` floors an hour or a minute in the instant's own offset and a day with the instant's offset. Quarters and the import do the same. Terms start at their stored midnight (`getStartDateTime`). 27 of 532 recorded Joda-Time results differed before and none after (`AggregationIntervalJodaParityTest`), and `AggregationIntervalHelperImplZoneTest` and `TermDateZoneTest` fail on the old code. (`notes/java-time-jpa.md`) |
| MOD-I419 | Events | The hour intervals of Australia/Lord_Howe don't move forward on its fall-back day. The hour starting at 01:30 +11:00 on 2026-04-05 ends at 01:30 +10:30, whose hour starts at 01:30 +11:00 again. 5.17 had the same loop with Joda-Time, and the branch keeps 5.17's floors. | **Open**: an hourly aggregation in that zone doesn't finish that day. (`notes/java-time-jpa.md`) |
| MOD-I420 | Time zones | The time zone rules come from the JDK. Joda-Time 2.14.3 carried tzdata 2026c, and the JDKs on the prototype machine have 2026b. Africa/Casablanca, Africa/El_Aaiun and America/Edmonton (with its aliases) differ between the two in some months of 2024 to 2027. | **Documented** in UPGRADING-6.0: update the JDK or its data with `tzupdater` (D4). (`notes/java-time-jpa.md`) |
| MOD-I421 | Tests | `portlet-modes.spec.ts` rendered all 13 NewsReader portlets as staff on both workers. Renders as staff on both workers at once failed in NewsReaderPortlet (next row): `portlet-modes.spec.ts:330` ("movie-news", edit, maximised) passed only on a retry in Integration 42507870441 (job 128815050922), while the other worker rendered motley-fool in edit mode in the same second. Likely also MOD-I387's "word of the day". | **Fixed** (uPortal-start, `ccr-43ba0785-hzlrj5-portlet-modes-flake`): NewsReader portlets render as the worker's own user, `ownUser("news")` (`notes/portlet-modes-flake.md`). |
| MOD-I422 | Portlets | **NewsReader errors when one user has two sessions.** NewsReaderPortlet 5.1.5 keeps one news set per user (`default`) for all its portlets. `HibernateNewsStore.getNewsSet(userId, name)` is `@Cacheable` and returns the same object to every request, and `SharedNewsSetServiceImpl.getNewsSet` saves it on every render under a lock on the portlet session only. When sessions of one user render any NewsReader portlets at the same moment, each calls `saveOrUpdate` on that object, and the second render shows uPortal's error portlet (`HibernateException: Illegal attempt to associate a collection with two open sessions`). Users see it when they're signed in on two devices or browsers. Not checked: whether two NewsReader portlets on one page of one session can collide too (uPortal renders them on parallel threads). | **Open**, for the owner (NewsReaderPortlet). A fix in the portlet would copy the cached set or reload it in the saving session before `saveOrUpdate`. uPortal-start's tests avoid it (row above). |
| MOD-I423 | Persistence | Hibernate 5.6.15 spike on the integration branch (`92f31a6aa`), with hibernate-ehcache 5.6.15 over ehcache-core 2.6.11. Compile breaks: `SpringBeanEhCacheRegionFactory` (no `AbstractEhcacheRegionFactory` since 5.3) and `MySQL5InnoDBCompressedDialect` (exporters take a `SqlStringGenerationContext` since 5.5). Runtime breaks: `MetadataSchemaTool` calls the two-argument exporter methods, which throw in 5.6. The JPA test pool, commons-dbcp 1.2.2, has a protected `Statement.isClosed()` that 5.6 calls (85 tests). After fixes for those: the DDL gains a `;` per statement (5.6's default `hibernate.hbm2ddl.delimiter`), HSQLDB's drop script changes, `PersistenceUnitDdlTest`'s Oracle case can't read `all_sequences` from its fake, and `testAcademicTermDetails` ends in `UnexpectedRollbackException`. The persistence, query and analytics goldens pass, and so do the race tests of every cache | Open, for P4-3 step S1 (`notes/p4-3-plan.md`) Rechecked on Hibernate 5.6.15 on 2026-11-10 (`notes/hibernate56.md`). |
| MOD-I424 | Caching | 14 Hibernate regions in use have no `ehcache.xml` entry and get `defaultCache` (1000 entries, 600 s, not replicated), among them `PortletLifecycleEntryImpl`, `ProfileSelection`, three PAGS natural ids and `PortletList.Query`. 8 `@Cache` annotations on subclasses of `Evaluator` and one on an `@Embeddable` are ignored. 18 entries are used by nothing: 5 subclass regions, 2 inherited collection roles, `MarketplaceRatingImpl`, 6 `.Query` regions and 4 application caches | Open, P4-3 step S2 (Q3) |
| MOD-I425 | Caching | Infinispan 14.0.35's JCache `removeAll()` removes only the keys of the local node in invalidation mode, and Spring 5.3's `JCacheCache.clear()` calls it. A permission change would then leave other nodes' decisions cached. Its asynchronous invalidations are unordered (`DeliverOrder.NONE`), and a plain `put` invalidates the key on the other nodes | Design input for Q1. With Infinispan, the Spring caches need an adapter over the native API, and the three permission caches need synchronous invalidation |
| MOD-I426 | Caching | `PortalDb`'s timestamps region isn't replicated, so another node's cached query results may not see a change until they expire (6 hours for portlet definitions). Not checked at runtime | **Fixed** in landing 31. The table timestamps of `PortalDb` go to every node, and each `.Query` region is local. (`notes/user-types-without-jadira.md`, `notes/cache-provider-caffeine.md`) |
| MOD-I427 | Security | A request in flight during a logout could leave the browser with a new session that showed the logged-out user's name, layout and portlets. The REST APIs treated that session as a guest. `UserInstanceManagerImpl.getUserInstance` read the person from the session, then called `getSession()`, which starts a new session once the logout has ended the old one, and stored the old person's `UserInstance` there. The code predates the modernization (unchanged since `a951c7838`). Fixed: the person is read again when the session changed. Found through uPortal-start Integration run 42516129147 (job 128840231513), where `session-timeout.spec.ts:150` passed only on a retry. |
| MOD-I428 | Tests | `session-timeout.spec.ts` waited for the `/Logout` request to start and then loaded the next page, which cancelled the logout navigation. Both logout tests now wait for the answer to `/Logout`. |
| MOD-I429 | P3-5 | `JvmTimeZoneCheckTest` failed on Java 25, so CI on the tip was red from landing 8 on. From Java 24, `ZoneId.SHORT_IDS` maps `EST`, `MST` and `HST` to America/Panama, America/Phoenix and Pacific/Honolulu, where earlier versions used fixed offsets, and the check only warned for a fixed offset. It now warns when the reading differs from the region Joda-Time used, which leaves `HST` quiet from Java 24. Fixed, with UPGRADING-6.0 updated. The topic's own CI run was not checked on Java 25 before landing 8. |
| MOD-I430 | Persistence | On SQL Server, inserts of one entity that run at the same moment deadlock in Hibernate's id transaction. The id generators are one-row tables, and Hibernate 5 reads them with `updlock, holdlock, rowlock`, where 4.3 (uPortal 5.17) used `updlock, rowlock`. On the integration branch since the Hibernate 5.2 step. The tests didn't show it, because their commons-dbcp pool opens connections one at a time. 25 of 60 parallel inserts failed in run 42733496148. **Fixed** in `-mssql-id-lock`: `SQLServer2005NoHoldLockDialect` with the 4.3 hint, chosen by `PortalDialectResolver`. `ParallelIdAllocationTest` on a Tomcat pool, every vendor. |
| MOD-I431 | Persistence | SQL Server sites could use real sequences (`SQLServer2012Dialect`), which every tested version supports. Left for the 6.0 schema step, because it moves the id storage of existing sites (ADR 0006). |
| MOD-I432 | Caching | hibernate-ehcache 5.6's `EhcacheRegionFactory.getTimeout()` is 0 unless `net.sf.ehcache.hibernate.cache_lock_timeout` is set, where 5.2 used 60 seconds. Soft locks and query cache pre-invalidation would expire at once. **Fixed** in `SpringBeanEhCacheRegionFactory`, with a test. |
| MOD-I433 | Build | With Hibernate 5.6 the web application held `hibernate-jpa-2.1-api` and `javax.persistence-api` 2.2 together, and Byte Buddy 1.12.18 (Java 20 at most) where the tests ran on Mockito's 1.18.12. **Fixed**: one JPA jar, Byte Buddy 1.18.12 declared, Javassist removed. |
| MOD-I434 | Persistence | On Oracle, Hibernate 5.6's increment check reads `all_sequences` and compares by name only, across the schemas the user has access to. Documented in UPGRADING-6.0, with the query that finds the cause (review of 2026-11-09). |
| MOD-I435 | Build | hibernate-core 5.6.15 brings `org.glassfish.jaxb:jaxb-runtime` 2.3.1 with four more jars, next to the `jaxb-impl` 2.3.3 the web application has. The root build still excluded `org.dom4j:dom4j`, which no dependency brings since 5.6. **Fixed**: `jaxb-runtime` excluded where Hibernate is declared, and the dom4j exclusion removed. |
| MOD-I436 | Testing | Tomcat's JDBC pool with default settings opens 10 connections per pool and keeps returned ones idle. The shared JPA test context then used more connections than PostgreSQL, SQL Server and Oracle allow in the DB integration jobs. **Fixed**: `initialSize=0`, `minIdle=0`, sweeper off. |
| MOD-I437 | Caching | On Hibernate 5.6 the eight subclasses of `Evaluator` weren't in the second-level cache: since 5.3, `@Cache` on a subclass (HHH000482) leaves that class uncached, where 5.2 applied the root's setting to the hierarchy. Each login read the fragment definitions and evaluators from the database, 19 statements more on a warm login. Found by the "Query budgets" job on the tip after landing 10 (run 42743207405). **Fixed** in `-h56-query-budget`: the subclasses inherit the root's setting. `CachedEntityHierarchyTest`. |
| MOD-I438 | CI | uPortal-start's "Query budgets" job doesn't run on a topic push, so `-hibernate56` was merged without it. Open, for the coordinator: add it to the topic profile for persistence and cache changes. **Fixed** in landing 12: the job runs on topic pushes. |
| MOD-I439 | Tests | `reset-password.spec.ts:134` passed only on a retry in the manual Integration run 42753109471 (job 129622410669, HSQLDB). The portal refused a sign-in with the old password after a logout, as it should. The page didn't show the "Invalid username or password" message. The agent's reading, which a test doesn't show yet, is that the session changed between the failed sign-in and the redirect to the form. The same spec passed in the push run on the same build. **Done** (landing 18, MOD-I517): a sign-in records the id it replaces for 10 seconds, and `ReplacedSessionFilter` answers a request with that id with 409 and no cookie (`notes/sign-in-session-race.md`). |
| MOD-I440 | CI | The integration push ran the full matrix after the landing, so landings 8 to 10 each left the tip red from a job that topic pushes didn't run (MOD-I429, MOD-I430, MOD-I438). **Fixed** by the staging branches. Topic pushes also run Java 25 on Linux, SQL Server 2025 and the query budgets now, which closes MOD-I438. |
| MOD-I441 | CI | The skip is keyed by a hash of the tree, in uPortal-start together with the uPortal commit's tree. Markdown files under `docs/developer/modernization` and `.claude/modernization` are left out, so the landing's log entry doesn't repeat the matrix. A full run on the integration branch writes a marker too, so a docs-only push there skips the slow jobs. Done. Limits in `notes/ci-prelanding.md`. |
| MOD-I442 | CI | On the first push of a new branch the commit message job checked the whole history. In uPortal it failed on five commits from before the prose rules, on every new branch (run 42755635976). **Fixed**: a new branch with the integration prefix is checked from its merge base. |
| MOD-I443 | CI | The nightly and manual-only sets don't run on staging branches. The schedules never fire on the fork, and those sets last ran on 2026-10-11. **Open**, for the owner. |
| MOD-I444 | CI | `npx playwright install --with-deps chromium` hung until the job's time limit in three Integration jobs on 2026-11-10 between 05:04 and 05:22 UTC (runs 42757831859 and 42755854627). Other jobs of the same runs installed the browsers in seconds. **Open**, cause unknown. |
| MOD-I445 | CI | Workflow lint doesn't start for a new branch without new commits, because of its path filter. Open. The topic's run covers the same commit. |
| MOD-I446 | CI | The workflows and scripts had the old branch name in push triggers, job conditions, the staging markers, the commit range, the choice of the uPortal branch and the G-index change check, and a branch with a new name didn't start any run. `branches.sh` now says which kind a branch is, the Staging check job gives that to the other jobs, and `branches.test.sh` checks the push triggers against it. Proof runs are in `notes/semantic-branches.md`. |
| MOD-I447 | CI | The first push of a new integration branch name would check every commit message since the scripts were added, and five old ones fail (run 42755635976). `branches.sh base` gives the commit where the new name left the old one. The cut-over then checks an empty range. |
| MOD-I448 | Tests | Open: `tests/ux/smoke/search.spec.ts:146` (type-ahead in the header) passed only on its retry in Integration run 42826113950, job 129888198852, on HSQLDB. The suggestion didn't appear within 5 seconds. Possibly the slow `/api/portletList` of MOD-I340. Not looked into. |
| MOD-I449 | CI | Open: the cut-over. Push `feat/uportal-6` at the tip in both repositories, uPortal first, move the open topics onto it, then remove the old names in a follow-up topic. The owner deletes the old branches and may make `feat/uportal-6` the default branch. Steps are in `notes/semantic-branches.md`. |
| MOD-I450 | Tests | Zone tests compared with values recorded for dates still to come, and a JDK update changed the rules for them. tzdata 2026f (2026-10-27) keeps Cuba on -04:00 from 2026-11-01 to 2027-11-07. The Temurin 21 and 25 builds on runner image `ubuntu26/20261129.15` have it, and `AggregationIntervalJodaParityTest` (2 tests) and `AggregationIntervalHelperImplZoneTest` (2 tests) failed on Java 25 in CI runs 47525252420 and 47526753599. `TermDateZoneTest` failed with them on Java 21 in run 47533729097, which ran without fail-fast. Fixed: the tests and `joda-interval-results.txt` use 2020 dates, recorded again from Joda-Time 2.14.3 and the code of `47d6333e2`. `joda-period-results.txt` moved to 2020 too, since it had results up to 2029. Rule for new tests: compare a real zone with recorded values only on dates years in the past. (`notes/aggregation-zone-tests.md`) |
| MOD-I451 | Time zones | A term's start and end are stored as instants, the JVM zone's midnight under the rules at the import, as in 5.17. When the rules for such a date change later, the stored instant is an hour off midnight. An hour after it, the term keeps its dates and one hour of events falls on the other side of each boundary. An hour before it, the term's date reads as the day before. Between Joda-Time 2.14.3 (2026c) and tzdata 2026f this applies to Cuba, Manitoba and the Northwest Territories, all an hour after midnight. Done in landing 15: UPGRADING-6.0 has the paragraph, next to MOD-I420's. (`notes/aggregation-zone-tests.md`) |
| MOD-I452 | Events | For a quarter that starts on a fall-back day whose midnight repeats and that isn't the first of its month, Joda-Time gave the first midnight for an instant between 00:00 and 01:00 on the first of a later month, and the second midnight for other instants. `java.time` gives the second for all (Havana, a quarter from 2025-11-02). Accepted: 6.0 is consistent, and no site is known to have such quarters. (`notes/aggregation-zone-tests.md`) |
| MOD-I453 | Security | With jjwt 0.13 the portal derives the HMAC key from `org.apereo.portal.soffit.jwt.signatureKey` when the context starts. A key that decodes from Base64 to fewer than 32 bytes now stops the portal at startup with a message that gives the property. With 0.11.5 such a key failed, or was accepted, when the first token was signed. From upstream PR 3010 | **Done**: `docs/UPGRADING-6.0.md` says so. The default key and uPortal-start's settings are long enough |
| MOD-I454 | CI | The commit checks fail on a range that contains upstream's commits. With their pull request number, the subjects of six are longer than 72 characters (`514a126290`, `672ee2c30f`, `f0285b6aec`, `c01247abf4`, `fc4d5bc930`, `2484b9a78c`), and `vale.sh commits` flags `f16b5e09cd` for "the tree" and for a trailer that credits a tool. Upstream's history can't be reworded. `vale.sh` can skip commits listed in `.github/vale/commit-exceptions.txt`, and `check-commit-messages.sh` has no such list | **Fixed** in `57d1f08440`, as the owner chose: both checks read only the first-parent commits of a range. The Commit messages job of the topic's first push (run 47525252420) was red for this reason alone |
| MOD-I455 | Security | Upstream's jjwt 0.13 migration (PR 3010) writes the `aud` claim of the ID token as an array with one element, where 5.17 wrote a string. Found by the HTTP replay (run 47525258734) | **Fixed** in the fork: `IdTokenFactory` writes one audience as a string again, with `IdTokenFactoryTest`. The owner chose to send the same change upstream, and the branch for that pull request is prepared |
| MOD-I456 | Build | Upstream `master` merged at `f7f0ad4664` (17 commits since `657741e9b3`). The fixes that upstream merged now have upstream's code, and each keeps the fork's extra test where it has one | **Done** in landing 15. The next sync starts from `f7f0ad4664` |
| MOD-I457 | Libraries | person-directory 1.8.16 runs on Spring 6.2.19, 7.0.11 and 7.1.0 (JDBC, the docs' LDAP bean, merging, additional descriptors) in a spike outside the portal. 3.0.1 needs Java 17 and Spring 6, changes `IPersonAttributeDao`, and dropped the LDAP DAO the docs tell sites to use. (`notes/jakarta-library-spikes.md`) | Recorded in landing 16 |
| MOD-I458 | Libraries | The 5 person-directory classes 3.x dropped are copied into `uPortal-persondir`. uPortal no longer uses person-directory's `javax.servlet` class. (`notes/jakarta-library-spikes.md`) | Recorded in landing 16 |
| MOD-I459 | Libraries | Cernunnos 1.4.0 can cross to Jakarta unchanged. Its servlet, portlet and mail classes load only by name from a script, uPortal's 26 scripts use none of them, and the classes that load call Spring APIs that exist in Spring 7.1. (`notes/jakarta-library-spikes.md`) | Recorded in landing 16 |
| MOD-I460 | Libraries | The resource-server page cache, in uPortal's filter order, sends `Cache-Control: max-age=0` for aggregated JS and CSS in a harness. Its other effect is gzip for files over 48 KB, which pre-compressed files give as fast. Unconfirmed in a running portal. (`notes/jakarta-library-spikes.md`) | Recorded in landing 16 |
| MOD-I461 | Libraries | resource-server's api jar also uses `javax.xml.bind`, and uPortal uses 15 of its 21 classes. The `rs` taglib is declared in `include.jsp` and never used. (`notes/jakarta-library-spikes.md`) | Recorded in landing 16 |
| MOD-I462 | Groups | PAGS `dataExport` failed on Oracle for every site, because Oracle reads the empty attribute name and test value of "All Users (PAGS)" back as NULL, and `toElement` passed null to dom4j's `addText`. A null description failed the same way. In 5.17.9 and on upstream `master`. **Fixed** (`fix(groups)`): an empty element for null, which the import reads back as `""`. `PersonAttributesGroupDefinitionImplTest` and `ImportExportContextTest` fail before the fix. Upstream candidate (`notes/nightly-failures.md`) (`notes/nightly-failures.md`) | **Fixed** in landing 16 |
| MOD-I463 | DB copy | The copy tool's length check failed on an Oracle source with a `LONG` column (`TOPIC.DESCRP`) and an HSQLDB target, because Oracle refuses `LENGTH()` on `LONG` (ORA-00932). **Fixed** (`fix(db-migrate)`): such values are measured row by row. `TargetConstraintChecksTest` fails before the fix (`notes/nightly-failures.md`) | **Fixed** in landing 16 |
| MOD-I464 | Web components | `up-popular-portlets` kept its select arrows on the right in right-to-left locales on Firefox and WebKit: the build turned the `:dir(rtl)` rule into `:lang()` selectors, which those engines don't match in a shadow root. **Fixed** (`fix(webcomponents)`): `:host([dir='rtl'])`. `built-styles.unit.test.ts` fails on any `:lang()` in the built code (`notes/nightly-failures.md`) | **Fixed** in landing 16 |
| MOD-I465 | Tests | Test plan audit (`notes/plan-audit.md`). Of the 43 product findings in MOD-I361 to MOD-I449, a person found 19 by reading code, and 11 showed up as a spec that passed on its retry. No test checks that 109 of the 112 replicated caches invalidate on other nodes, or the effective Hibernate mapping, or the session id at sign-in. Open, with the ranked gaps in the note. | (`notes/plan-audit.md`) |
| MOD-I466 | Tests | The tests of the portlet output cache, `AuthorizationTester`, `ImportTest` and eight tests of the cluster lock are `@Ignore`d ("Breaks on move to Gradle"). Open: rank 5 and 10 in `notes/plan-audit.md`. | (`notes/plan-audit.md`) |
| MOD-I467 | Tests | `PortletPreferencesRESTControllerTest` has four empty tests for the definition preference authorization. Open. | (`notes/plan-audit.md`) |
| MOD-I468 | CI | uPortal has never had a scheduled run on the fork, and uPortal-start's nightly sets last ran on 2026-10-11 (MOD-I443). Open, for the coordinator. | (`notes/plan-audit.md`) |
| MOD-I469 | Caching | The AggrEvents update timestamps cache copies new keys to the other nodes but not replaced values (`replicatePuts=true`, `replicateUpdates=false`), and its comment says "not replicated". After the first change to a table, other nodes don't learn of later changes while the AggrEvents query cache is on. Found by `ClusterCacheInvalidationTest`, not seen in a portal. Open, for the provider switch with MOD-I426. | (`notes/plan-audit.md`) |
| MOD-I470 | Tests | `ClusterCacheInvalidationTest` pins the cluster mode of each of the 184 caches and checks G1, G3 and G4 on two nodes through Spring's `Cache` API. `EffectiveMappingGoldenTest` records Hibernate's mapping of PortalDb (cache regions, access types, id generators). `PortalSignInSessionTest` checks the session a sign-in leaves the person in. Each fails on seeded faults (`notes/plan-audit.md`, Part 2). | (`notes/plan-audit.md`) |
| MOD-I471 | CI | The nightly sets never ran on schedule, because GitHub runs `schedule` only on the default branch (`master`), which has only `CI.yml`. They ran only by hand (2026-10-11, 2026-11-10) (uPortal-start `notes/nightly-failures.md`) | Recorded in landing 16 |
| MOD-I472 | Tests | Equivalence copies from oracle-xe-21 ran 5.17's export, which MOD-I200 skips on Oracle: `family` gave `oracle-xe`. Fixed in uPortal-start (`test(db)`); run 47533546049 then reached dbMigrate and met the `LONG` bug on `NEWS_PARAMETER.NEWS_PARAMETER_VALUE` (uPortal-start `notes/nightly-failures.md`) | Recorded in landing 16 |
| MOD-I473 | Tests | The password manager check read the `autocomplete` property, empty on Firefox; it reads the attribute now (uPortal-start `test(e2e)`) (uPortal-start `notes/nightly-failures.md`) | Recorded in landing 16 |
| MOD-I474 | Portlets | Tomcat's migration tool 1.0.13 with its `TOMCAT` profile renames all of `javax.persistence`, `javax.ejb` and `javax.mail`, `javax.transaction` except `javax.transaction.xa`, and the JSR-250 classes of `javax.annotation`: 72 to 838 more classes per Hibernate portlet WAR use `jakarta.persistence`. The portlets package those APIs and Hibernate 3 to 5 reads them as `javax`. uPortal-start's transform passes the tool a narrow profile of its own (`NarrowProfile`): servlet, JSP, EL, WebSocket, JASPIC. (`build/war-transform`, notes/war-transform.md) (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I475 | Portlets | Eclipse Transformer 1.0.0 doesn't rewrite generic signatures that start with type parameters, such as spring-web `WebUtils.getNativeRequest`, so reflection on those methods would fail after the transform. It left renamed names in 1 to 8 jars of each of the 14 overlay WARs, with its default rules and with narrow ones. Its default rules also rename every Java EE package. uPortal-start uses Tomcat's tool instead. (notes/war-transform.md, step 1) (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I476 | Portlets | Ehcache 2.8 and 2.10 keep their REST management agent as `*.class_terracotta` files. The transform renames their paths, not their content. Accepted in `overlays/jakarta-transform-excludes.txt`: the agent is off in every bundled portlet. A site that turns it on loses it on Jakarta. (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I477 | Portlets | icu4j 2.6.1 (Calendar, NewsReader) has a class file no tool can parse. Tomcat's tool stops, and Eclipse Transformer logs an error and goes on. Excluded: icu4j doesn't use a Java EE API. (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I478 | Portlets | WebProxyPortlet 2.4.1's and esup-filemanager 4.0.0's `web.xml` declare Servlet 2.5 and 3.0 in the J2EE 1.4 namespace, so they fail schema validation (`xmlValidation`) on any Tomcat. Off by default. Unchanged by the transform. Fix upstream. (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I479 | Portlets | cas-proxy-test-portlet 1.0.2 packages `servlet-api-2.3.jar`. Tomcat never loads it. It should go from the WAR. (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I480 | Build | P5-m: the opt-in WAR transform (`-PjakartaTransform`, `jakartaWar`, `jakartaTransformWar`) transforms all 14 bundled overlays (8 cleanly, 6 with listed excludes). On a standalone Tomcat 10.1.62 with a transformed `shared/lib` and 5.17.9's `portal.home` and HSQLDB, all 14 start, all 26 `PortletServlet`s initialize, 1,163 classes load with their members, and 116 of 120 JSPs compile (the other 4 fail the same way on Tomcat 9 and `javax`). Rendering needs uPortal on `jakarta` (P6-1). (uPortal-start `notes/war-transform.md`) | Recorded in landing 16 |
| MOD-I481 | Portlets | Tomcat 10.1 and 11 don't provide `javax.annotation`, which Tomcat 9's `annotations-api.jar` did. FeedbackPortlet, ResourceServingWebapp, basiclti-portlet, cas-proxy-test-portlet, esup-filemanager and pluto-testsuite package no such API. Spring then doesn't register `CommonAnnotationBeanPostProcessor`, and esup-filemanager's `@Resource` field is never injected, without an error. `javax.annotation-api` 1.3.2 goes in `shared/lib` (P6-2). Found by the review of `build/war-transform`. (uPortal-start `notes/war-transform.md`) | **Fixed** in landing 38. `tomcatConfig` puts the jar in `shared/lib` for every build of uPortal 6. |
| MOD-I482 | Portlets | FeedbackPortlet 1.3.2's `META-INF/context.xml` sets `disableURLRewriting`, which Tomcat 10 removed ("failed to set property"). Its `web.xml` declares Servlet 2.3, which has no `<tracking-mode>`. P6-2 needs an overlay descriptor with `<tracking-mode>COOKIE</tracking-mode>`. (uPortal-start `notes/war-transform.md`) | **Fixed** in landing 36. The overlay's `web.xml` sets the tracking mode. |
| MOD-I483 | CI | `land-push.sh` rebases the landing onto the integration branch with a plain `git rebase`. A landing with a merge of upstream in it is then replayed commit by commit, without the merge, and stops on a conflict, though the branch's tip is already its ancestor. Seen at landing 15. | Landing 15 went in with `rebase.rebaseMerges` set in the coordinator's clone, which leaves such a landing as it is. Open: the script skips the rebase when the landing already contains the tip |
| MOD-I484 | Cache | **Bug.** Portlet resource responses with an expiration time sent their scope and max-age under the header name `CacheControl`, which clients don't read, with a future `Expires` and no `Cache-Control`. A private resource wasn't marked private for shared caches. In every 5.x release, including v5.17.9. Found when `HeaderSettingCacheControlTest`, which asserted the wrong name, was revived. | **Fixed** on `fix/resource-cache-control-header`. Replay entries in uPortal-start still to add |
| MOD-I485 | CI | Maven Central answered 429 to the CI runners, and jobs failed before any test ran (uPortal-start run 47528971025). The Gradle Plugin Portal redirects many requests to Maven Central too. | Every Gradle job installs an init script that puts the mirror in place of Maven Central, and in front of the portal for everything but plugin markers. No fallback to Maven Central. `CENTRAL_MIRROR=off` turns it off. A script plugin's own `buildscript` block isn't covered (uPortal-start's docker and perf tasks) |
| MOD-I486 | CI | A topic push that changed only the modernization notes ran every slow job again, about 50 runner minutes. 8 of 44 later pushes from 2026-11-08 to 2026-12-05 did. | A topic push looks up the markers of `staged.sh` and accepts one from an earlier push of the same branch, the integration branch or a staging branch. uPortal-start needs the same change |
| MOD-I487 | CI | The CI matrix cancelled every cell when one failed: 20 cells in 8 runs, so a Java 25 failure hid the Java 21 result. | `fail-fast: false` |
| MOD-I488 | CI | A manual DB integration run on a topic branch also ran the three canaries, 309 runner minutes in three days. | They run there only with the `canaries` input |
| MOD-I489 | CI | 65% of the Gradle jobs didn't find a cache entry. Every new branch starts cold, and the 16-minute main cell is the one job that saves. About 50 s a job. | A read-only seed from the last passed push run of the integration branch or a staging branch, uploaded by the main cell after its tests (`gradle-seed.sh`). A seed from any other branch or run is never used |
| MOD-I490 | CI | SpotBugs in the main cell slows the tests of `uPortal-webapp` from 1.9 to 5.6 minutes and the cell to about 16 minutes. | Won't fix for now: a job of its own would add about 15 percent to a topic push's CI job minutes while runner concurrency is the limit. Tried and reverted on `ci/faster-builds` |
| MOD-I491 | CI | A topic push of uPortal-start that changed only notes, in either repository, ran Integration, G-index, Migration equivalence and the replay again. | uPortal-start patch 0001: the topic markers of uPortal, with the uPortal commit in the key |
| MOD-I492 | CI | MOD-I444: a hanging `npx playwright install --with-deps` held a runner until the job's time limit. | uPortal-start patch 0002: `install-browsers.sh`, 300 s a try, three tries |
| MOD-I493 | CI | The nightly Integration set started 36 G-migrate pairs at once against a limit of 20 jobs for the account, and staging runs waited over an hour. | uPortal-start patch 0003: at most six pairs at a time |
| MOD-I494 | Static analysis | SpotBugs 4.10.5 reports 25 findings that 4.10.4 doesn't (staging run 47541438078). The 17 `LI_LAZY_INIT_STATIC` findings are SQL strings that `RDBMEntityGroupStore` and `RDBMEntityLockStore` build on first use. The 6 `AT_STALE_THREAD_WRITE_OF_PRIMITIVE` findings are settings that Spring sets through setters. The 2 `AT_NONATOMIC_64BIT_PRIMITIVE` findings are long fields in `SmartCache`. | **Fixed** (`spotbugs-4-10-5`). The SQL strings became `static final` constants, and new tests pin their text. The other fields became `volatile`. The baselines keep their content. |
| MOD-I495 | Build | SpotBugs update from 4.10.4 to 4.10.5 (upstream pull request 3055). | **Done** (`spotbugs-4-10-5`). |
| MOD-I496 | CI | Review of landing 15: the first-parent commit check (MOD-I454) left a pull request's commits and a topic merged with a merge commit unread. No commit passed that way, since this process has no pull requests on the fork and replays topics. | **Done** (landing 17): the pull request range is the base to the head, and a merged-in commit by this fork's committer fails the check. `check-commit-messages.test.sh` has seven rows |
| MOD-I497 | CI | In uPortal-start's four jobs that build uPortal, the mirror step ran `plan/.github/scripts/central-mirror.sh` after the uPortal checkout had emptied the workspace, and failed with exit code 127 (run 47556776905). The first fix left the path unquoted for the shell, and the workflow lint failed (SC2086). | **Done** (landing 17, uPortal-start `5547b869d7` and `d8fb58cb4a`): the jobs copy the mirror's files to the runner's temporary directory first, and `central-mirror-steps.test.sh` checks the order |
| MOD-I498 | CI | The mirror's init script doesn't change the repositories of a script plugin applied with `apply from:` that has its own `buildscript` block. uPortal-start's `gradle/tasks/perf.gradle` and `docker.gradle` still resolve from Maven Central, and a job failed on a 429 with the mirror on (run 47565494507). uPortal has no such script. | **Done** in landing 19 for Gradle 9: the init script puts those calls through the mirror. Below Gradle 9 it warns and leaves the build as it was |
| MOD-I508 | Caching | uPortal code called Ehcache 2 in 32 main files (P4-3 plan, section 1.4), which ties it to a provider that Spring 6 and Hibernate 6 drop. | S3 on `refactor/cache-api`: the callers use Spring's `Cache` and `CacheManager`. Per-entry expiry and statistics go through two small uPortal interfaces backed by Ehcache 2. Freeze store 335 to 152. |
| MOD-I509 | Caching | The Ehcache freeze check (MOD-D43) failed only when a rule grew in total, so a range that removed uses could add a new one anywhere. It doesn't see Spring XML, JSPs or classes outside `org.apereo.portal`. | `31f062480`: an entry added outside the adapter classes fails. XML, JSPs and other packages are still not checked. A follow-up could scan the XML contexts for Ehcache class names. |
| MOD-I510 | Web components | The header search lost its 5.17 look when the Search portlet became `<up-search-launcher>` (uPortal `743adbaf9`, uPortal-start `e1f63ac71`). It was 24px tall with 10px text and a "Search" text button, capped at 24rem and near the top of the header, where 5.17 shows a 34px field with 14px text and an icon button across its column, 48px down. The LOG has no row about that change. The visual snapshots found it. **Fixed** (`fix(search)`): the launcher sets the 5.17 sizes as Bootstrap tokens a skin can override, the button shows only its icon in the 5.17 colors, and the skin's offset applies to the launcher. Tests in `up-search.browser.test.ts` fail before the fix |
| MOD-I511 | Web components | Respondr sets `html { font-size: 10px }`, and Bootstrap 6's tokens are rem. Every web component renders at 62.5 % of Bootstrap 6's size in the portal. The component tests run on a 16px root and don't see it. **Open**, for a decision between dropping the reset and scaling the components' tokens |
| MOD-I512 | Caching | Step S2 of the P4-3 plan. The default query regions of both units had their Hibernate 4 names (HHH90001007), and `mergeViewCacheClearer` excluded the timestamps regions by those names. Of the regions in use, 12 had no `ehcache.xml` entry (HHH90001006) and didn't replicate: the portlet lifecycle entries and their collection, `ProfileSelection` and its natural id, `PortletList` with its items, item entity and query region, and two aggregation entities with their natural ids. The plan counted 14: the three PAGS natural-id regions aren't built, and `PortletList.items` was missed | **Fixed** in `-l2-regions`: renamed, twelve entries added with the defaultCache's size and expiry and the replication of their neighbours, `HibernateCacheRegionsTest`, and `missing_cache_strategy=fail` in every test JVM. Production keeps `create-warn` |
| MOD-I513 | Caching | A named query region is built at the first query that uses it. A missing entry doesn't show at startup, and with `fail` it fails the query | `HibernateCacheRegionsTest` asks for the query region of every entity that a DAO with cached queries selects from. UPGRADING-6.0 tells sites to sign in before they read the log |
| MOD-I514 | Caching | `AggrEvents.default-update-timestamps-region` replicated new keys only (`replicateUpdates=false`). Hibernate writes a table's change time as an update after the first write, so other nodes kept serving cached aggregation queries after later changes. The query regions for quarters, terms and the group and interval settings never expire. After an import of those settings on one node, the other nodes used the old ones until they restarted. Raised by the test audit | **Fixed** in `feat/l2-regions`: every put and update replicated by copy. `AggregationTimestampsReplicationTest` fails with the old setting and with replication by removal. UPGRADING-6.0 tells sites with their own file |
| MOD-I515 | Caching | `PortalDb`'s `default-update-timestamps-region` isn't replicated, by design. Entity regions are invalidated across nodes, so changed rows are seen everywhere, but a cached query result on another node misses added rows and keeps deleted ones until its region expires: 6 h for portlet definitions and types, fragments, permission owners and ratings (a newly published portlet missing from another node's registry and marketplace), 30 min for local accounts and portlet entities, and idle expiries of 60 s to 1 h for messages, stylesheet descriptors and user preferences. Worked out from the configuration and code, not seen in a portal | **Fixed** in landing 31, with MOD-I426. |
| MOD-I516 | Performance | Once an aggregation pass has run, each render of the guest welcome page runs 10 statements, where the budget is 4: the Portal Activity portlet reads the login, concurrent user and search aggregations with uncached queries (`JpaBaseAggregationDao`). Measured on the tip `f3c9d7873` with `tests/query-budget/run.sh`. A new database gave 7 and 4. After an aggregation pass it gave 12 and 10, and the warm ten were the portlet's reads of `UP_LOGIN_EVENT_AGGR` (6), `UP_CONCURRENT_USER_AGGR` (3) and `UP_SEARCH_REQ_AGGR` (1). The "Query budgets" job measures a new portal, before any aggregation, and passes | Open. Options: cache the portlet's report, or let the budget job wait for one aggregation pass so it measures this state |
| MOD-I517 | Web components | Security | A request with the session id that a sign-in had just replaced got a new guest session and a cookie, and the browser kept the cookie that arrived last. So a refused sign-in lost its message, and a correct one ended as a guest. A page request with the old id was sent to `/Login`, which ended the new session. Fixed in uPortal on `fix/sign-in-session-race`: the sign-in records the replaced id for 10 seconds in each server's memory, and a filter answers such requests with 409 and no cookie. Enough with Tomcat's own session store, which needs sticky sessions. With Spring Session in Redis the list would have to be in Redis too (not done). The same code is in upstream master. |
| MOD-I518 | Web components | Security | The first request after a sign-in gets another new session id with the data kept. Only the redirect has the id from `/Login`, so no request is lost today. The code that changes the id wasn't looked for (`notes/sign-in-session-race.md`, "Not covered"). |
| MOD-I519 | Caching | The uPortal cache invalidation channel (P4-3 option (d), MOD-D56) exists as `uPortal-utils-cache`, with a Caffeine `CacheManager` and a Hibernate region factory, not yet used by the portal. Its tests prove G1 to G4, G7 and G8 on two and three JGroups nodes in one JVM, and the decision marker over it. | Open, for S6b (`notes/cache-invalidation-channel.md`). |
| MOD-I520 | Caching | Hibernate's timestamps regions can't use a removal-only mode: a removed timestamp counts as no change, so a cached query result on another node looks current. The channel's `COPY` mode copies every put. `HibernateRegionClusterTest` shows the stale query with a `LOCAL` timestamps region, as `PortalDb` has today, and the fresh one with `COPY`. | Open, for the region list (S4) and S6b, with the fix for Ehcache on `feat/l2-regions`. |
| MOD-I521 | Copy tool | The copy tool's code page check failed on an Oracle source whose text column is also its primary key (`UP_SEQUENCE.SEQUENCE_NAME`), with a SQL Server target. It selected the column twice and ordered by its name, which Oracle refuses (ORA-00960). Found by G-migrate oracle-xe-21 to sqlserver-2025, job 145724690106. **Fixed** (`fix(db-migrate)`): the scan orders by the key columns' positions. `TargetCodePageChecksTest` fails before the fix. Oracle proof waits for the next nightly run | `notes/code-page-scan-order.md` |
| MOD-I522 | Copy tool | Fixed: a copied id within allocationSize of the largest long made the generator floor wrap around, and the positioner reported the generator as positioned. It now fails that generator with the max id. Found by `GeneratorPositionerRunProperties` | `notes/copy-tool-values.md` |
| MOD-I523 | Copy tool | Fixed: the verification normalized a string with an unpaired surrogate to the same bytes as `?`, so a UTF-8 target's `?` verified. Such strings now normalize to their UTF-16 units after a 0xFF byte. The plan also warns with the row key before the copy, when the source stores UTF-16 and the target doesn't | `notes/copy-tool-values.md` |
| MOD-I524 | Copy tool | Tests: `ValueCodec` and `GeneratorPositioner` mutants. PIT on the copy tool core killed 496 of 758 mutants before and 644 of 804 after (80 %). Both classes have one equivalent survivor left | `notes/copy-tool-values.md` |
| MOD-I525 | Copy tool | Open: `GeneratorPositioner.java:142` casts a sequence's increment to `int` when the catalog has no allocationSize. An increment above 2,147,483,647 would wrap. It was there before `test/copy-tool-values` | `notes/copy-tool-values.md` |
| MOD-I526 | CI | `check-placeholders.sh` also catches an upper-case placeholder that ends in `_PLACEHOLDER`, `_RESULT`, `_RESULTS`, `_SHA`, `_TODO`, `_TBD` or `_FIXME`. A note was reviewed with `RUNS_RESULT` still in it | `notes/copy-tool-values.md` |
| MOD-I527 | Copy tool | `TimeDigitsIT` writes times at each server's full precision through `ValueCodec`, `time(7)` on SQL Server, which gets the nine-digit text of `LocalTime.toString()`. It passes on PostgreSQL, MariaDB, MySQL, SQL Server and Oracle | `notes/copy-tool-values.md` |
| MOD-I528 | Tests | `RDBMDistributedLayoutStoreCharacterizationTest` pins what `RDBMDistributedLayoutStore` reads, saves, imports and exports on each vendor, with the portal's own layout files and a 5.17 export (`notes/dlm-layout-store.md`). Coverage of `RDBMDistributedLayoutStore` went from 0 to 652 of 934 lines. 23 of 24 seeded faults are caught. The other is dead code. | `notes/dlm-layout-store.md` |
| MOD-I529 | Layout | A layout node whose portlet was deleted was dropped at the next save together with every node after it in the same folder, as in 5.17 and upstream `master`. **Fixed** on `fix/layout-data-loss` (`549bdcb3a`): only the deleted portlet's node is dropped. Test `deletedPortletKeepsItsFollowingSiblingsOnSave`. | `notes/layout-data-loss.md` |
| MOD-I530 | Import/export | The layout export left out the portlet preferences of the user's own portlets, and the import of that file then deleted them, as in 5.17 and upstream `master`. **Fixed** on `fix/layout-data-loss` (`0c8d06647`): the node ids are removed after the preferences are matched. Test `portletPreferencesThroughExportAndImport`. | `notes/layout-data-loss.md` |
| MOD-I531 | Layout | When a fragment is removed or stops applying to a user, the next read saves the user's layout without the delete and position directives for that fragment. The tab order goes with them. Pinned in `fragmentThatWasRemoved`. Open: is it intended? | **Fixed** in landing 41 (decision of the owner, 2026-12-24): the changes stay as long as their node is in a fragment. Somebody who leaves a group and joins it again gets them back. Reset My Layout clears them. (`notes/keep-changes-to-hidden-fragments.md`) |
| MOD-I532 | Layout | When one user has several sessions, each saves its own copy of the user's layout, so a later save from one session replaces an earlier session's edit, as in 5.17 (owner decision 2026-12-05: keep it). Pinned in `laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit`. Open, by decision. | `notes/layout-rename-missing-node.md` |
| MOD-I533 | API | A layout action on a node another session's save removed answered 500, most with a stack trace (`renameTab`, `moveElement`, `addPortlet` and others). **Fixed** on `fix/layout-rename-missing-node`: 400 with the body `updateAttributes` used for an unknown node, and the layout is left as it is. | `notes/layout-rename-missing-node.md` |
| MOD-I534 | UI | A layout action that fails shows the user nothing: `modern-layout-preferences-persistence.js` writes its message into a `.layout-persistence-error-message` element that no template has, and the page keeps the change until it is reloaded. **Fixed** in landing 29. | `notes/layout-rename-missing-node.md`, `notes/layout-action-errors.md` |
| MOD-I535 | API | A layout action that fails part way leaves its first edits in the session's layout, which the session's next save writes: `changeColumns` with several deleted columns, and a move to an empty tab, which adds a column first. **Fixed** in landing 29. | `notes/layout-rename-missing-node.md`, `notes/layout-action-errors.md` |
| MOD-I536 | Spring | The readiness survey counted 13 `HandlerInterceptorAdapter` uses. There were 4 of Spring's class. The other 2 extend uPortal's copied Portlet MVC adapter. | **Fixed** (P5-b): the 4 declare `HandlerInterceptor`. An ArchUnit rule blocks new uses. |
| MOD-I537 | Spring | `CommonsMultipartResolver` is gone in Spring 6. commons-fileupload also came in through Cernunnos. | **Fixed** (P5-a): `StandardServletMultipartResolver` with `<multipart-config>` keeping the 100000-byte limit. commons-fileupload excluded in every configuration. |
| MOD-I538 | Spring | json-lib-ext-spring's `JsonView` (abandoned, `javax` only) rendered the layout API's JSON. json-lib writes null bean properties as `""`, `0`, `false` or `[]`. A plain Jackson view changed 25 replay exchanges of the portlet registry. | **Fixed** (P5-c): `JsonLibCompatibleJsonView` keeps json-lib's null defaults and caching headers, checked against json-lib's recorded output and by the replay. |
| MOD-I539 | Build | uPortal called HttpClient 4 directly in 9 classes, and the Soffit `IHeaderProvider` API returned its `Header`. | **Fixed** (P5-d): HttpClient 5 and HttpCore 5. HttpClient 4 stays in the WAR for person-directory, held at 4.5.14 by a constraint. |
| MOD-I540 | Build | portlet-ws-util was called unused, but `servicesContext.xml` built 7 beans from it. None had a user. Spring-WS and the CAS Ehcache ticket storage jar had none either. | **Fixed** (P5-h): the beans and the three dependencies removed. |
| MOD-I541 | Resource server | The 14 resource-server 1.5.3 classes uPortal used are copied into uPortal. 7 are in `org.apereo.portal.utils.web.resource` (uPortal-utils-core), and `check-copy.sh` checks them against the sources jars. The `skin.xml` model is generated from `skin-configuration-v1.2.xsd` in uPortal-io-jaxb with the same members. `CopiedResourceServerClassesTest` compares each with the original. The aggregation system property keeps its old name. | `notes/resource-server-copy.md` |
| MOD-I542 | Resource server | resource-server-api was what put the JAXB runtime `jaxb-impl` 2.3.3 in the WAR. Without it person-directory's 2.2.7 wins, so uPortal-utils-core now declares 2.3.3. | `notes/resource-server-copy.md` |
| MOD-I543 | Resource server | The resource-server page cache is removed. The build writes `.gz` copies of the aggregated files and the compiled skin CSS, and `web.xml` turns on the default servlet's `precompressed`. In an embedded Tomcat 9 the responses are the same size and as fast as with the page cache. The aggregated files now send `public, max-age=31536000`, a weak ETag and `Vary: accept-encoding` instead of the page cache's `max-age=0`. Other scripts and stylesheets keep `max-age=0`. Unconfirmed in a running portal. | `notes/resource-server-copy.md` |
| MOD-I544 | Resource server | The rs taglib, resource-server-core, ehcache-web 2.0.4 and esbuild-java-bundle leave the WAR. The WAR keeps commons-compress 1.28.0, which uPortal now declares. | `notes/resource-server-copy.md` |
| MOD-I545 | Resource server | Tomcat's `precompressed` sends `<file>.gz` whenever it exists, without comparing it with `<file>`, and with `<file>`'s ETag and Last-Modified. A skin file compiled or edited over one of uPortal's must have its `.gz` rewritten or deleted. uPortal's build deletes a `.gz` without its file, and uPortal-start's overlay rewrites the `.gz` of each file it compiles or copies. | `notes/resource-server-copy.md` |
| MOD-I546 | Tests | The tests of the portlet output cache run again (ignored since 2017). `PortletCacheControlServiceImplTest` goes through the service and checks who gets cached output and until when, and that purging removes it. Only its fixture knows Ehcache. Closes rank 5 of `notes/plan-audit.md`. | Done |
| MOD-I547 | Tests | Each ignored test of the cluster lock runs again. The abandoned-lock tests move the last update back in the database instead of sleeping. Closes rank 10 of `notes/plan-audit.md`. | Done |
| MOD-I548 | Tests | The empty tests of the definition preference checks now go through Spring MVC and check who may read and write definition and entity preferences. Closes rank 8 of `notes/plan-audit.md`. | Done |
| MOD-I549 | Locking | **Bug.** When servers found the same abandoned cluster lock one after the other, the second unlocked the already unlocked mutex again and `getLock` threw `IllegalStateException`, so that server skipped its run with a warning. The lock still had one holder. Found by the revived lock tests on MariaDB (run 47539743006). | **Fixed** on `test/revive-ignored-tests`: `unlockAbandonedLock` checks that the mutex is still locked; `anAbandonedLockIsUnlockedOnce` |
| MOD-I550 | Tests | The lock tests' shared context used a 100 ms abandoned-lock age, below the whole seconds of MySQL and MariaDB lock times, so concurrent lock tests saw fresh locks as abandoned. | **Fixed**: 60 s, the production default |
| MOD-I551 | Cache | In production no portlet output entry gets a per-entry time to live, because the caches have none to compare with. `CacheEntryExpiry` (landing 18) keeps that rule. For P4-3 to decide whether Caffeine keeps it. | Open |
| MOD-I552 | Web components | On the Respondr skin (`html { font-size: 10px }`), every web component renders its Bootstrap 6 rem sizes at 62.5 percent. A rem in a shadow root resolves against the page's root. Buttons and inputs have 10 px text and are 24.5 px tall, small buttons 8.75 px text and 20.1 px (5.17 portlets had 14 px and 34 px). The browser tests run on a 16 px root and didn't see it. | **Fixed** in landing 20 with the factor 1.4 (MOD-D63, `notes/web-component-rem-scale.md`). |
| MOD-I558 | CI | A topic push ran uPortal's DB integration and copy tool, about 25 runner minutes, which the staging branch of its landing runs again in full. With about 70 runs waiting for runners, topic runs held back staging runs. | Following MOD-D64, they run on staging, the integration branch, `master`, pull requests, the schedule and manually, which removes the SQL Server 2025 cell from topic pushes (MOD-D60). The guide gives the dispatch commands for a topic |
| MOD-I559 | CI | A push cancelled a run started manually on the same branch, and a newer push to a staging branch waited for the older run instead of cancelling it. | Runs are grouped by workflow, ref and event. On topic and staging branches a newer push cancels the older push run, while a running integration run is never cancelled |
| MOD-I560 | CI | `land-push.sh` rebased commits whose base was already the integration tip (MOD-I483), and a change to `.github/` landed without actionlint or the table tests run on the landed tree. | It rebases only when needed and refuses a merge of the integration branch (MOD-D32). For a change to `.github/` it runs `check-workflows.sh`, which fails with the install command when actionlint 1.7.12 is missing |
| MOD-I564 | Cache | A missing file on a path with a one-year lifetime (`/**/*.aggr.min.js`, `/**/*.aggr.min.css`, `/webcomponents/assets/**`, `/rs/**`) answers 404 with `Cache-Control: public, max-age=31536000`, as in 5.17. `PathBasedCacheExpirationFilter` sets its headers before Tomcat looks for the file. During a rolling deploy behind a CDN, an old server's 404 for a new aggregated file name could be kept for a year. Found in the review of the replay entries for a missing script. | **Fixed** in landing 27: the filter sets the headers when the answer is sent, and only for a status below 400 |
| MOD-I565 | UI | On a phone, the links in a maximized portlet's content and in the footer are underlined (uPortal, Apereo, Welcome, Academics, LMS, Campus, Powered by uPortal), which 5.17 didn't do. Seen in the visual run 47577150697 on landing 20. The cause wasn't looked for. The 4 px shift of the tab labels (about 0.05 % of the pixels) can't be measured because a passing test doesn't keep its images (uPortal-start `notes/nightly-failures.md`, "Not done"). | **Open:** waits for an owner decision on the underlines. Until then the phone baseline of that page keeps its 5.17 image and its test fails |
| MOD-I566 | Layout | A user who adds a tab in two browser sessions at once sometimes gets HTTP 500 from `addTab`: a `NullPointerException` at `HandlerUtils.createOrMovePLFOwnedNode` (line 184), where the layout's root folder has no copy in the user's own layout. Seen once in uPortal-start's Integration run 47579094202 on landing 20 (migration from PostgreSQL 15 to MariaDB 12.3) and once in about 70 local rounds on HSQLDB. A build from before landing 20 failed the same way once in 414 local rounds, so landing 20 didn't add it. The portal log shows the exception before any SQL runs. In the local failure both sessions signed in within 15 ms and built the layout at the same moment | **Done:** all sessions of a user share the merged layout document from the layout cache, and two that added a node at once could drop one from its folder's child list. `DistributedLayoutManager` now locks that document in `addNode`, `moveNode` and `deleteNode`. A stress run failed 2 times in 400 rounds before and 0 times after, and upstream master failed the same way |
| MOD-I567 | Cache | A re-import of a portlet deleted its lifecycle rows and inserted them again with new ids, even when nothing changed. A server that still had the old ids in its `lifecycleEntries` collection cache, and no longer had the entries, then couldn't load the portlet definition, and `/api/portlet/{fname}.json` answered 403 with nothing logged. 5.17 does the same. The cluster check of a network split failed on it in 2 of 3 runs (landings 20 and 22) | **Done:** `ExternalPortletDefinitionUnmarshaller` leaves the entries alone when the document's lifecycle equals the portlet's (state, date and user). The new tests fail without it |
| MOD-I568 | Cache | A re-import that changes a portlet's lifecycle, or a state change in the Portlet Manager that cancels later entries, still deletes lifecycle rows. During a network split a server can miss the removal of its `lifecycleEntries` collection entry. It then can't load the portlet definition and answers 403 with nothing logged, until the entry expires after 600 seconds or the servers merge. Found in the review of MOD-I567 | **Fixed** in landing 28: the server evicts the collection, logs one warning and reads it once more. It does this for a portlet's lifecycle only. (`notes/missing-lifecycle-row.md`) |
| MOD-I569 | Layout | Rendering reads the shared layout document without the lock of MOD-I566, so a render can see another session's change in progress. 5.17 does the same | **Fixed** in landing 27: a render reads the document's events under the lock and then works from that list. Test `aRenderDoesNotSeeAnotherSessionsLaterChange` |
| MOD-I570 | Layout | `updateNode` and the attribute setters change the shared layout document without the lock of MOD-I566. `getElementById` reads the document's id map, which `addNode` writes inside the lock, so readers outside it can still race that map: `updateNode`, `getParentId`, `getPreviousSiblingId`, `getChildIds`, and the `canAddNode` and `canMoveNode` checks. Found in the review of MOD-I566 | **Fixed** in landing 27. Test `readsAndUpdatesWaitWhileAnotherSessionHoldsTheSharedLayout` |
| MOD-I571 | CI | `land-push.sh` runs `.github/scripts/check-workflows.sh` when a landing changes `.github/`. uPortal-start has no such script, so the landing script stopped there on the landing of 20 to 23. The coordinator ran by hand what uPortal-start's `Workflow lint` runs (actionlint 1.7.12 and its nine script tests, all passed), then `staged.sh landing` and the push | **Done:** uPortal-start has a `check-workflows.sh` that runs actionlint and every script test, and its `Workflow lint` calls it for the tests |
| MOD-I572 | Build | Upstream `master` merged at `45f199c305`, one commit since `f7f0ad4664`: `RemoteCookieCheckFilter` no longer throws a `NullPointerException` when a request has no User-Agent header (pull request 3045) | **Done** in landing 27. The next sync starts from `45f199c305` |
| MOD-I573 | Layout | `LayoutRESTController` and `PortletMarketplaceController` merge into the session's PLF through `userLayoutStore.getUserLayout`, and may save it, without the layout manager's monitor. Older than landing 27, and found in its review | **Open** |
| MOD-I574 | Layout | `addNode`, `moveNode`, `deleteNode` and `setUserPreference` change the session's PLF without the layout manager's monitor, which only `updateNode` takes. A forced reload in the same session during `addNode` gave a `NullPointerException` in `HandlerUtils.getPLFNode`, called from `DistributedLayoutManager.addNode`. Older than landing 27, and found in its review | **Open.** Since landing 29, two layout actions of one session no longer overlap. A render that loads the layout again during an action still can. (`notes/layout-action-errors.md`) |
| MOD-I575 | Spring | Spring 6 removed `@Required`. 26 classes relied on it to stop the portal when a bean definition left a property out. | **Fixed:** 16 classes check their properties at startup, one takes its property in the constructor and 9 don't need a check. An ArchUnit rule blocks new uses. (`notes/spring-6-removed-apis.md`) |
| MOD-I576 | Spring | Spring 6 removed the `Assert` methods without a message. uPortal had 20 such calls in 13 files. | **Fixed:** each has a message. An ArchUnit rule blocks new uses. (`notes/spring-6-removed-apis.md`) |
| MOD-I577 | Portlets | Pluto's 3 `ServletOutputStream` subclasses lacked `isReady` and `setWriteListener`, so a call to either ended in an `AbstractMethodError`. | **Fixed:** the modules compile against Servlet 3.1, and the streams have both methods. (`notes/spring-6-removed-apis.md`) |
| MOD-I578 | Portlets | `HttpServletPortletResponseWrapper` guarded `setContentLength` but not Servlet 3.1's `setContentLengthLong`. A servlet that a portlet included could set the length of the whole page. | **Fixed:** both go through the same check. (`notes/spring-6-removed-apis.md`) |
| MOD-I579 | Build | The `xjc` task ran the jaxb2-basics Ant task inside Gradle's JVM, set a system property there, and didn't declare the XJC classpath as an input. | **Fixed:** XJC runs in its own JVM. The generated classes are the same. (`notes/spring-6-removed-apis.md`) |
| MOD-I580 | Web components | On a computer in dark mode, the web components had dark inputs on Respondr's light pages, such as the search box. The build turned Bootstrap's `light-dark()` into variables that follow the system's setting. | **Fixed** ("fix(webcomponents): follow the page's color scheme, not the system's"): the CSS target is the first browsers with `light-dark()`. (`notes/web-component-dark-mode.md`) |
| MOD-I581 | Statistics | No report opened, because of `commandName`. The chart data answered 503, because of `java.time` dates in the report form. | **Fixed** in landing 28. Regressions of 6.0 only. (`notes/admin-portlet-regressions.md`) |
| MOD-I582 | Translator | It couldn't save a translation, and didn't say so. | **Fixed** in landing 28. Upstream has it since 5.17.3. (`notes/admin-portlet-regressions.md`) |
| MOD-I583 | Marketplace | It couldn't save a rating, and searched categories only. A title with an apostrophe couldn't be rated either. | **Fixed** in landing 28. Upstream has the first two since 5.17.3, and the third since 4.1.0. (`notes/admin-portlet-regressions.md`) |
| MOD-I584 | User Administration | The empty form of a new user stored an account with a blank name. | **Fixed** in landing 28. Upstream has it since 3.3.0-M1. (`notes/admin-portlet-regressions.md`) |
| MOD-I585 | Fragment Administration | "Go" without a choice signed an administrator in as a new user called NONE. | **Fixed** in landing 28. Upstream has it since 3.3.0-M1. (`notes/admin-portlet-regressions.md`) |
| MOD-I586 | Skins | Dynamic skins compile LESS, and uPortal's skins are SCSS since 5.17.3. | **Open**, for the owner. The options are SCSS, CSS custom properties or removal. (`notes/admin-portlet-regressions.md`) |
| MOD-I587 | Respondr | Pages still use classes and attributes that Bootstrap 5 dropped, such as `hidden`, `glyphicon` and `data-slide`. | **Open.** The note lists them. (`notes/admin-portlet-regressions.md`) |
| MOD-I588 | Tests | `InvalidationClusterTest` looked for the second entry of a tag as soon as the first was gone on the other node, which removes them one by one. It failed so in CI run 51225571823. The other node had applied every removal | **Fixed** in landing 28: the test waits for a later removal. In 40,000 rounds the old check failed 5,843 times and the new one never |
| MOD-I589 | JDK 21 | P4-2: the portal and its CI jobs run on JDK 21, with uPortal compiled for `--release 21` (ADR 0002 and 0003) | **Done** in landing 29. (`notes/portal-on-jdk-21.md`) |
| MOD-I590 | JDK 25 | The imports of CalendarPortlet and NewsReaderPortlet fail on JDK 25. `js-engine-1.1-jdk14.jar` registers a Rhino engine without Rhino, and `ScriptEngineManager` no longer skips it | **Open**, for P6. (`notes/portal-on-jdk-21.md`) |
| MOD-I591 | Spring | `TransactionManagerCachingTransactionInterceptor`, a class of uPortal, looked up the transaction managers and cached them | **Fixed** in landing 29, since Spring caches them. With 4 threads a lookup takes about 16 ns, and took about 310 ns. (`notes/spring-6-runtime-breaks.md`) |
| MOD-I592 | Spring | Spring 6.2 matches the type arguments of injection points, and the aggregation DAOs didn't match | **Fixed** in landing 29. `GenericInjectionPointsTest` fails on a new mismatch. (`notes/spring-6-runtime-breaks.md`) |
| MOD-I593 | Logging | Since Spring 6, `getMessage()` of a Spring exception leaves out the cause, and some log lines printed only the message | **Fixed** in landing 29: they add the root cause or the stack trace. Answers of the PAGS API have a fixed text. (`notes/spring-6-runtime-breaks.md`) |
| MOD-I594 | Build | Cernunnos brought JavaMail 1.4.1 | **Fixed** in landing 29. The `exclude` lines keep their `javax` names after the switch. (`notes/spring-6-runtime-breaks.md`) |
| MOD-I595 | Portlets | A flow that was opened after an attribute swap failed, because the user in the session wasn't serializable | **Fixed** in landing 29. (`notes/spring-6-runtime-breaks.md`) |
| MOD-I596 | Groups | After a change of a group's members, the portal showed a member's old groups for some minutes. Portlet Administration seemed not to store a category | **Fixed** in landing 29. Upstream has it since 4.3.0, and in a second cache since 5.15.0. (`notes/portlet-admin-categories.md`) |
| MOD-I597 | Groups, cluster | The group store's caches of parent groups didn't send removals to the other nodes | **Fixed** in landing 29. A read on another node during a change can still store old groups. (`notes/portlet-admin-categories.md`) |
| MOD-I598 | API | Some paths of `/api` that end in a variable give XML, through XStream, when the value ends in `.xml`. No client of it is known. XStream has to stay as long as they do | **Done** in landing 40 (owner, 2026-12-24). `/api` answers in JSON only, and XStream, MXParser and XmlPull are gone. |
| MOD-I599 | Build | `spring-ldap-core-tiger`, `webjars-locator-core` and uPortal-tenants' `javax.mail` were declared and unused | **Done** in landing 29. (`notes/jakarta-library-bumps.md`) |
| MOD-I600 | Build | dom4j was 1.6.1 (P5-i) | **Done** in landing 29: 2.2.0, with the old artifact excluded. (`notes/jakarta-library-bumps.md`) |
| MOD-I601 | Portlets | Web components replaced Favorites, Popular Portlets, Reset My Layout, Self-Edit Account, Session Timeout, User Locale and Background Preference | **Done** in landing 29: the seven portlets and three flows are deleted. (`notes/remove-converted-portlets.md`) |
| MOD-I602 | Portlets | The `update-password` flow has no caller and creates a class that doesn't exist | **Open.** Delete it with `portlets.account.selfedit`. (`notes/remove-converted-portlets.md`) |
| MOD-I603 | API | `FavoritesService`, `FavoritesEditController` and `UserLocaleHelper` change the layout outside the action lock of `UpdatePreferencesServlet`, and a failing action can drop their unsaved change | **Open.** (`notes/layout-action-errors.md`) |
| MOD-I604 | API | `updateAttributes` writes its structure attributes before the layout's save, and a failed save doesn't take them back | **Open.** (`notes/layout-action-errors.md`) |
| MOD-I605 | UI | `window.up.notify` shows a message for five seconds without a `role`, so a screen reader doesn't read it | **Open.** (`notes/layout-action-errors.md`) |
| MOD-I606 | Permissions | The permission editor left out a person when the group had another one with the same name | **Fixed** in landing 30. (`notes/admin-shared-pickers.md`) |
| MOD-I607 | Permissions | "View Permissions" of a group was always empty, and the permission lists left out every direct permission of a person or group | **Fixed** in landing 30, in the REST API too. (`notes/admin-shared-pickers.md`) |
| MOD-I608 | Permissions | The list of the permissions on a target answered 500 when a deleted group still had one on it | **Fixed** in landing 30. (`notes/admin-shared-pickers.md`) |
| MOD-I609 | Permissions | The name of a target in the permission lists depended on the start of the portal. A group could appear as its key, such as `local.35` | **Fixed** in landing 30. (`notes/admin-shared-pickers.md`) |
| MOD-I610 | Permissions | A portlet category got the type of a group | **Fixed** in landing 30. (`notes/admin-shared-pickers.md`) |
| MOD-I611 | Permissions | The breadcrumbs of the old permission editor are action URLs in plain links, and answer 404 | **Open.** The Permissions Administration page replaces it. (`notes/admin-groups-manager.md`) |
| MOD-I612 | Portlets | ADR 0012 and MOD-D18 plan a data upgrade for converted portlets. Admin pages don't need one, because the portlet's name stays | **Proposed**, for the owner. (`notes/admin-pages-foundation.md`) |
| MOD-I613 | Portlets | ADR 0012 lists SQL Query as an admin page, but it shows data to end users in tabs | **Proposed**, for the owner: a web component, with an admin page for its configuration. (`notes/admin-pages-tools.md`) |
| MOD-I614 | Portlets | ADR 0012 leaves open whether Snooper is dropped | **Proposed**, for the owner: drop it. (`notes/admin-pages-tools.md`) |
| MOD-I615 | Layout | The login form is wider than its box at 320 pixels in local runs with another Chromium | **Fixed** in landing 39, with MOD-I712. |
| MOD-I616 | Tests | `:uPortal-webapp:test` was up to date after a change to a JSP, `web.xml` or another module's sources, which its tests read | **Fixed** in landing 30. (`notes/declare-test-inputs.md`) |
| MOD-I617 | Build | After an SCSS edit without `clean`, the `.gz` copy of the skin's CSS is from the build before | **Fixed** in landing 31. The files are compressed from the CSS of the same build. (`notes/declare-test-inputs.md`) |
| MOD-I618 | Build | uPortal-start's `perf.gradle` still uses jasypt for its test accounts | **Fixed** in landing 52: `perf.gradle` no longer uses jasypt. (`notes/crypto-refresh.md`) |
| MOD-I619 | Skins | With "Dynamic Skins" on, the page has no skin, because the portlet compiles LESS and the skin is SCSS | **Open**, for the owner: keep the feature or drop it. (uPortal-start `notes/admin-portlet-specs.md`) |
| MOD-I620 | Tenants | The tenant templates refer to a group and a portlet that the quickstart lacks, and adding a tenant stops. Removing one leaves fragments and groups behind | **Open**, for the Tenant Manager page. (uPortal-start `notes/admin-portlet-specs.md`) |
| MOD-I621 | Permissions, Directory | "Show me" without a choice does nothing, and its answer isn't filtered. A search with `*` finds nobody | **Open.** (uPortal-start `notes/admin-portlet-specs.md`) |
| MOD-I622 | Admin UI | The entity picker takes several groups where one is asked for. It fails without a choice, and a click on a stored choice does not remove it | **Fixed** for the admin pages in landing 30. Open in the portlets that still use the old one. (uPortal-start `notes/admin-portlet-specs.md`) |
| MOD-I623 | API | A portlet that has a rating can't be deleted through the API, which answers 500 | **Fixed** in landing 31. The delete removes the ratings, categories and permissions of the portlet too. (`notes/category-of-portlet-being-imported.md`) |
| MOD-I624 | Accessibility | "Configure" of a portlet in a region couldn't be reached with a keyboard | **Fixed** in landing 31, in place of the open row in `config-window-focus.md`. The released 5.17.9 has the same markup and script. (`notes/configure-link-keyboard.md`) |
| MOD-I625 | Accessibility | The X of windows and messages couldn't be seen, and on a phone the window with a portlet's settings was wider than the screen | **Fixed** in landing 31. (`notes/configure-link-keyboard.md`) |
| MOD-I626 | Layout | A portlet parameter without a value made the save of a layout and the portlet lists fail | **Fixed** in landing 31. (`notes/portlet-parameter-without-value.md`) |
| MOD-I627 | Layout | A value stored for a parameter of a user's own portlet is never read. No page of uPortal sets one | Won't fix. Storing these values could stop later. (`notes/portlet-parameter-without-value.md`) |
| MOD-I628 | Fragment Administration | "Go" without a choice signed an administrator in as a new user called NONE | **Fixed** in landing 31 by the page, which accepts only the owners in its list. (`notes/admin-pages-fragments.md`) |
| MOD-I629 | Attribute Swapper | An update left values of the update before it on the signed-in person | **Fixed** in landing 31 by the page. (`notes/admin-pages-fragments.md`) |
| MOD-I630 | Admin pages | A channel that isn't maximized shows only a link, which isn't enough for the Exit button | **Fixed** in landing 31 with `AdminPageChannel`. The owner confirms the design. (`notes/admin-pages-fragments.md`) |
| MOD-I631 | Portlets | A parameter that an administrator cleared in Portlet Administration kept its value. The code of December 2010, for uPortal 4.0, has the fault already | **Fixed** in landing 31 ("fix(portlets): remove a parameter that an administrator clears"). (`notes/admin-portlet-administration.md`) |
| MOD-I632 | Portlets | A portlet planned for 00:30 was published at 12:30, and one for 12:30 a day later | **Fixed** in landing 31 ("fix(portlets): keep noon and midnight in publishing dates"). (`notes/admin-portlet-administration.md`) |
| MOD-I633 | Portlets | An approved portlet with a planned publication and expiration lost both at the next save. The old form had the fault too | **Fixed** in landing 31 ("fix(portlets): keep a planned publication with an expiration"). (`notes/admin-portlet-administration.md`) |
| MOD-I634 | Portlets | A new portlet with a planned maintenance had no lifecycle state. Saving a published one after its maintenance should have started failed | **Fixed** in landing 31 ("fix(portlets): give a portlet with planned maintenance its state"). (`notes/admin-portlet-administration.md`) |
| MOD-I635 | Portlets | A maintenance could not be planned in a browser east of UTC, because the stored offset has no place for a minus | **Fixed** in landing 31 by the page, which stores UTC. (`notes/admin-portlet-administration.md`) |
| MOD-I636 | API, Portlets | One portlet without a lifecycle state made `/api/portlets.json` and the admin list answer 500. It couldn't be saved or removed, and the planned maintenance of the portlets after it didn't start or end | **Fixed** in landing 31 ("fix(api): list a portlet that has no lifecycle state" and "fix(portlets): save and remove a portlet without a lifecycle state"). (`notes/admin-portlet-administration.md`) |
| MOD-I637 | Portlets | Saving a portlet unchanged stored the first choice of each list without a value, and added parameters with their defaults. It also dropped empty preference values | **Fixed** in landing 31 by the page and "fix(portlets): change only what the form of a portlet changed". (`notes/admin-portlet-administration.md`) |
| MOD-I638 | Portlets | Types such as App Launcher hid the preferences that an administrator had added, and dropped them at the next save. A text area that a type describes was never saved | **Fixed** in landing 31 by the page. (`notes/admin-portlet-administration.md`) |
| MOD-I639 | User Administration | The section "Custom Attributes" of the form never stored a change | **Fixed** in landing 31 by leaving it out. The page offers the attributes in `accountEditAttributes`. (`notes/admin-user-administration.md`) |
| MOD-I640 | User Administration | After "Create a User" the flow failed until the cached lookup expired (MOD-I57) | **Fixed** in landing 31 for the page, which goes back to its start with a message. The cached lookup itself is open. (`notes/admin-user-administration.md`) |
| MOD-I641 | Admin pages | The person lookup had a link without text for an account without a first and a last name | **Fixed** in landing 31. `PickersTest` fails without it. (`notes/admin-user-administration.md`) |
| MOD-I642 | Groups | A reader of the portlet registry removed the category of a portlet that was being imported | **Fixed** in landing 31. 5.17 has the same code. (`notes/category-of-portlet-being-imported.md`) |
| MOD-I643 | API | A delete of a portlet through `/api/entity` left its category and permissions, and failed for a portlet with a rating | **Fixed** in landing 31. (`notes/category-of-portlet-being-imported.md`) |
| MOD-I644 | Accessibility | The window with a portlet's settings lost the focus, and Cancel in the skin's settings did nothing | **Fixed** in landing 31. 5.17.9 has both faults, so the fix can go upstream. (`notes/config-window-focus.md`) |
| MOD-I645 | Portlets | The settings of Google Analytics can't work in the window, because their script doesn't run there | **Open.** Read from the code. (`notes/config-window-focus.md`) |
| MOD-I646 | uPortal-start | A skin file that a site deleted stayed in `uPortal.war` until a clean build | **Fixed** in landing 31: the work folder is emptied first. (`notes/declare-test-inputs.md`) |
| MOD-I647 | Security | A change of a group's members, or a deleted group, reached the cached permission answers only when they expired | **Fixed** in landing 31. The group service sends one event for each change, after the commit and the evictions, and the permission answers are refreshed on every node. (`notes/group-changes-refresh-decisions.md`) |
| MOD-I648 | Groups | A changed PAGS definition reaches memberships when `pagsGroup`, `membership` and `parentGroups` expired one after the other (300 s each), and the permission answers after that | **Open.** Empty the three caches of the PAGS store and `parentGroups` after the commit, on every node, then publish `GroupMembersChangedEvent`. (`notes/group-changes-refresh-decisions.md`) |
| MOD-I649 | Groups | A group that is deleted and imported again under the same name made a search in the REST API answer 500 for up to 300 s, because the cache of searches had the old key. Since the cache was added in 2019 (4e61dbc299, first released in 5.8.1) | **Fixed** in landing 31. The cache is cleared when a group is saved, imported or deleted, on every node. (`notes/group-changes-refresh-decisions.md`) |
| MOD-I650 | API | `DELETE /api/entity/user/{name}` answers 204, but the user isn't removed. A signed-in user's session goes on. A name without a user gets the same answer. `UserImporterExporter.deleteData` only returns null. It has done so since the class was written in 2011 (c88f1854f1, first released in 4.0). The import/export portlet used `delete-user.crn` before. The other importers do not have this fault. Portlets, portlet types, stylesheets and event aggregation settings are really removed. For permission owners the call throws `UnsupportedOperationException` (since 2011, 431ca535c8). A key that doesn't exist also gets 204 for portlets, portlet types and stylesheets. The removal of a tenant calls it for `{fname}-lo` and for the user in `adminContactUsername`, so a call that really removed the user would also remove a person who may have rights elsewhere in the portal. | **Fixed** in landing 52: the call removes the user and ends the open sessions. An unknown name gets 404. The delete of a permission owner gets 400. (`notes/delete-user-api.md`) |
| MOD-I651 | Portlets | Reading all portlets failed with `EntityNotFoundException` when one was deleted during the read, or on another server. Portlet Administration answered 500 | **Fixed** in landing 31. 5.17 has it too. (`notes/list-portlets-while-one-is-deleted.md`) |
| MOD-I652 | Layout | After a reset of a fragment owner's layout, the next sign-in of a subscriber loses the changes to that fragment | **Fixed** in landing 33 (`notes/sign-in-without-a-fragment.md`) |
| MOD-I653 | Data | After the import of a profile file, a user without a layout got error 500 at sign-in | **Fixed** in landing 31. A layout id without a layout counts as none. (`notes/profile-import-without-layout.md`) |
| MOD-I654 | Data | An exported layout lacks the style preferences of every profile but `default` | **Open.** The file needs a profile name on its attribute elements. (`notes/profile-import-without-layout.md`) |
| MOD-I655 | Caching | A removal whose key the filter refuses empties the cache on the other servers | **Fixed** in landing 31. (`notes/cache-provider-caffeine.md`) |
| MOD-I656 | Caching | After a change on one server, the others didn't use the cached queries of that table for 60 s | **Fixed** in landing 31. (`notes/cache-provider-caffeine.md`) |
| MOD-I657 | Caching | A lock that a late removal took away leaves the old row on another server until its `ttl` | **Fixed** in landing 31. (`notes/cache-provider-caffeine.md`) |
| MOD-I658 | Persistence | A string in `@Type` gives the Hibernate type of some entity fields. Hibernate 6 no longer has that | **Open**, before Hibernate 6. (`notes/user-types-without-jadira.md`) |
| MOD-I659 | Caching | A cached query with a converter in its key broke the replication of other caches. `DateDimensionImpl.Query` had this fault | **Fixed** in landing 31. (`notes/user-types-without-jadira.md`) |
| MOD-I660 | Build | `commons-math3` is declared in a module that others depend on, and belongs in the modules that use it | **Open.** (`notes/user-types-without-jadira.md`) |
| MOD-I661 | Tests | uPortal-start's workflows recorded a pass for a commit whose Mac job was cancelled, because the step that records it didn't look at the other jobs | **Fixed** in landing 31, in both repositories. A pass is recorded only when every job passed. |
| MOD-I662 | Layout | The Customize panel can't reduce a tab's columns since 5.17.3: three to two or one is refused, and two to one keeps the second column at a width of 0 | **Fixed** in landing 31. (`notes/gallery-fewer-columns.md`) |
| MOD-I663 | Layout | A fragment's portlet that the user moved to another column was gone at the next sign-in after the user removed the column it came from, since 2.5 | **Fixed** in landing 31. (`notes/layout-keep-moved-fragment-portlet.md`) |
| MOD-I664 | Layout | A fragment's portlet that the user moved to a column of their own returns to its original column after the user removes their own column | **Open.** (`notes/layout-keep-moved-fragment-portlet.md`) |
| MOD-I665 | Layout | A fragment's portlet that was moved out of a removed column doesn't come back after a sign-in without the permission to see it | **Open.** (`notes/gallery-fewer-columns.md`) |
| MOD-I666 | Portlets | The time zone in the Calendar's settings can't be saved, because `editCalendars.jsp` in CalendarPortlet 2.7.4 escapes the form's URL twice. 5.17.9 has it too | **Open.** (`notes/gallery-fewer-columns.md`) |
| MOD-I667 | Import and export | The export of a portlet definition leaves out its translations, so an import into another portal loses them, since 4.0 | **Open.** It needs an optional element in the schema, the exporter and the importer. (`notes/admin-pages-translator.md`) |
| MOD-I668 | Translator | A message in the database can be changed on the page and not deleted | **Open.** `IMessageDao.deleteMessage` exists. (`notes/admin-pages-translator.md`) |
| MOD-I669 | Tenants | When administrators add the same tenant at the same moment, it can be stored with the contact of one of them and have the contact of another in its administrators group. An update of the tenant repairs it | **Open.** `TenantService.createTenant` could check and create under a lock. A cluster needs a lock in the database. |
| MOD-I670 | Admin pages | On MariaDB, a user name in another case in the address of a person's page finds two results and answers 500 | **Open.** 404 would fit. |
| MOD-I671 | Portlets | Portal Activity's "now" box takes the latest five-minute count of each group. These can be from different intervals: a group had 30 users beside a total of 6, and `portal-activity.spec.ts` failed (job 158617540718). It is an old fault, also in 5.17 | **Fixed** in landing 33: one interval counts for all groups. The number still drops when an interval begins. The last complete interval would be steadier, but up to six minutes older. |
| MOD-I672 | REST | `/api/v1/dlm/layout.json` and `/layout.json` have answered 500 with the default data since 5.0. The descriptor `DLMMobileColumns` went with the mobile theme in 2017 | **Fixed** on `fix/layout-json-v1-r2`. They use the descriptor of v4-3. Upstream has the same fault. |
| MOD-I673 | Layout | An owner without a readable layout kept the fragment's audience from signing in. | **Fixed**. The fragment is left out |
| MOD-I674 | Data | An export of a user with changes to a missing fragment has ids in place of paths. Its import fails or loses changes. | Open. The export logs a warning |
| MOD-I675 | Data | The portal can't delete a fragment's definition: `DELETE /api/entity/fragment-definition/...` answers 500, because that type lacks an `IDataDeleter`. | Open. Another audience has the same effect |
| MOD-I676 | Layout | After a user resets the own layout, a second open session that saves brings back the old one. Found by reading. | Open. Older than this change |
| MOD-I677 | Layout | After a reset, a new node of the owner can get a user's change to an old node with the same id. | Open |
| MOD-I678 | Data | The exporter's cache of layouts never expires. `GET /api/entity/layout/<user>` gives an old file after a change: `admin` was exported, got a new tab and was exported again, with the same text. | Open |
| MOD-I679 | Data | A full export skips all later types when one object of a type fails. | Open |
| MOD-I680 | REST | The errors of `/api/v4-3/pags` and the answer of `/api/ajax-success` had single quotes, so they weren't JSON. An error text with a quote in it broke them further. | **Fixed** in landing 34 |
| MOD-I681 | REST | `layout.json` (v4-3) didn't escape the name of a portlet's parameter, so a quote in it made the document unreadable. | **Fixed** in landing 34 |
| MOD-I682 | Data | The export of a profile failed when its theme had a stylesheet parameter, such as a chosen skin. A full export then skipped all later types (MOD-I679). | **Fixed** in landing 34 |
| MOD-I683 | REST | Requests with unknown or unreadable input, or without the right, answered 500. | **Fixed** in landing 35. They answer 400, 401, 403 or 404. |
| MOD-I684 | Layout | A deleted group in the audience of a fragment kept people from signing in. | **Fixed** in landing 35. Changes to the fragment stay while the group isn't found. Until then, users with such changes can't change their layout. |
| MOD-I685 | Groups | When Grouper, or the source of a person's attributes (PAGS, SmartLDAP), doesn't answer, the portal takes it as "not a member" and caches that for up to 300 seconds. The user's changes to a fragment for that group are then deleted at the next sign-in. | **Fixed** in landing 40. While a source fails, the portal doesn't save a smaller layout or cache the answer. (`notes/keep-layout-while-source-fails.md`) Since landing 41, people can change their layout during that time, because the portal keeps the hidden changes (MOD-I531). |
| MOD-I686 | REST | `GET /api/portletList?type=manage` answers 500 for every role, as in 5.17. | Open |
| MOD-I687 | CI | G-index reported `UP_PORTLET_PREF` without a usable index, although `IDX_UPP_PREFS_ID` exists. PostgreSQL read the whole index for a merge join, and the audit accepts only a lookup. | **Fixed** in uPortal-start's landing 34. The audit asks again without hash and merge joins. |
| MOD-I688 | Build | uPortal-start's scan for removed APIs knew only `javax` names. After the switch to `jakarta` it would have passed uPortal's WAR without checking it. | **Fixed** in landing 36. It reads `jakarta` names with the same rules. |
| MOD-I689 | Build | uPortal-start's build could run out of heap. Gradle's default is 512 MB, and the scan for removed APIs runs in parallel with the WARs. | **Fixed** in landing 36. `gradle.properties.example` sets 1 GB. |
| MOD-I690 | Docker | Every task failed in uPortal-start's image for the import and export tools, because the image lacked `gradle.properties.example`. | **Fixed** in landing 36. No CI job builds the images. |
| MOD-I691 | Database | On Spring 6, uPortal wouldn't start on an empty SQL Server database. Spring no longer reads that database's error codes unless `sql-error-codes.xml` is on the class path. | **Fixed** in landing 36, before the switch. |
| MOD-I692 | Build | uPortal-start's scan for removed APIs kept the name of every member of a WAR, more than 120 MB for uPortal's. | **Fixed** in landing 37. It keeps only the names that its rules have, and needs 32 MB. The build still needs its heap of 1 GB: with G1 it has up to 459 MB in use after a collection. |
| MOD-I693 | Portlets | With sessions in Redis, Forgot Password failed when the form was submitted (`NotSerializableException`). The flow put the request into the flash scope, which stays in the session. Local login, update password and Snooper did the same. 5.17.9 has the fault too. | **Fixed** in landing 37. The flows use the request scope. |
| MOD-I694 | Theme | A user who may not use the Portlet Marketplace got error 500 on every page after the sign-in. The theme's rating dialog belongs to that portlet. 5.17.9 has the fault too. | **Fixed** in landing 37. The theme leaves out the dialog for such a user. Any other link to a portlet that the user may not use becomes `#`. |
| MOD-I695 | CI | The job "Commit messages" failed on every topic that merged the integration branch. | **Fixed** in landing 37, in both repositories. The check leaves out commits that the integration branch has. |
| MOD-I696 | Caching | It was open whether the Caffeine region factory works with `hibernate-core-jakarta` 5.6.15 in a running portal. | **Closed** in landing 38. It does. Six sign-ins gave hits in 79 of the 181 caches. |
| MOD-I697 | Build | On `jakarta`, FindSecBugs 1.14.0 finds nothing for `REQUESTDISPATCHER_FILE_DISCLOSURE` and `TRUST_BOUNDARY_VIOLATION`. It finds less for `HTTP_RESPONSE_SPLITTING`, `XSS_SERVLET` and every rule that follows data from a request. | **Fixed** in landing 39. `config/spotbugs/jakarta` has `jakarta` copies of its files. 15 of 16 seeded faults are found again, as on `javax`. |
| MOD-I698 | Import and export | Importing a stylesheet descriptor that exists already replaces the description of each property with its default value (`StylesheetDescriptorImpl` line 320). 5.17.9 has the fault too. | **Fixed** in landing 39. |
| MOD-I699 | Caching | With sessions in Redis, the portal never heard that a session ended, so the cached private output of its portlets stayed until it expired. Older than the switch. | **Fixed** in landing 38, with `HttpSessionEventPublisher` as a bean in `RedisSessionConfig`. |
| MOD-I700 | uPortal-start | Tomcat 10.1's own `web.xml` sets UTF-8 as the default charset. On Tomcat 9, a JSP or servlet without a charset of its own said ISO-8859-1. | Kept in landing 38. UPGRADING-6.0 describes it, and the HTTP replay expects it. |
| MOD-I701 | Web | A HEAD of `/api/session.json` said gzip on 5.17 although the GET didn't. With Servlet 6, HEAD answers with the headers of the GET. | Kept in landing 38. The HTTP replay expects it. |
| MOD-I702 | uPortal-start | Some browser tests waited for pictures from other hosts, and failed when such a host didn't answer (Integration 51500136383 and 51500641860). | **Fixed** in landings 38 and 39. The tests replace these pictures. A few tests, such as those of the web proxy, need a page or script of another host and still wait for it. |
| MOD-I703 | Import and export | An export wrote a placeholder for a deleted portlet, and the import then refused the user's whole layout. After two deleted portlets in a row, a user's change could go to the wrong portlet. | **Fixed** in landing 39. UPGRADING-6.0 says which changes an import drops. |
| MOD-I704 | Import and export | `dataExport` stopped at a user with preferences in a portlet outside the layout. An import in the browser deleted those preferences, and an export in the browser could write them to another portlet of the user. | **Fixed** in landing 39, in `RDBMDistributedLayoutStore`. |
| MOD-I705 | Import and export | When one item failed, `JaxbPortalDataHandlerService.exportAllDataOfType` finished its type and didn't export the types after it. | **Fixed** in landing 39. It exports all types and throws at the end. |
| MOD-I706 | Sessions | With sessions in Redis, an attribute that a portlet set while the session was being saved could be lost. | **Fixed** in landing 39. |
| MOD-I707 | Sessions | With sessions in Redis, a user whose session never times out (`MAX_INACTIVE` -1) was signed out after five minutes without a request. The portal got "session ended" at each request (Spring Session 3.5.7). | **Fixed** in landing 39. Such a session is stored for a year from its last request. |
| MOD-I708 | Sign-in | A user without person attributes couldn't sign in, because the event of the sign-in failed. | **Fixed** in landing 39. |
| MOD-I709 | REST API | The ratings of a portlet, in the REST API and in the marketplace portlet, could be read and stored for a portlet that the user may not see. The REST API answered 500 for one that doesn't exist. 5.17 does the same. | **Fixed** in landing 39. The REST API answers 404, and 400 for a rating that isn't a number. |
| MOD-I710 | Groups | The number of SQL statements of a sign-in changed with each start of the portal, from 61 to 71 for admin. `EntityIdentifier.hashCode` used the hash of a `Class`, so a search went through a group's members in another order. | **Fixed** in landing 39. It uses the name of the type. |
| MOD-I711 | REST API | `/api/v6-0/popular-portlets` listed portlets that nobody added in the period, with the count 0. | **Fixed** in landing 39. |
| MOD-I712 | Login page | With a wide system font, the two text fields of the login form were 13 pixels wider than their column on a small screen. | **Fixed** in landing 39. |
| MOD-I713 | Build | Guava 32.0.0-android uses `sun.misc.Unsafe`, which JDK 24 and later warn about. | **Fixed** in landing 39, with 33.8.0-jre. |
| MOD-I714 | uPortal-start | classgraph 4.8.173 in resource-server 1.0.48 uses `Unsafe::invokeCleaner`, so Tomcat's start prints a warning on JDK 24 and later. Version 4.8.180 doesn't use it. | Open until a resource-server with it is released. |
| MOD-I715 | Build | FindSecBugs 1.14.0 knows `HttpGet` of HttpClient 3 and 4 only, so `HTTP_PARAMETER_POLLUTION` finds nothing in code that uses HttpClient 5. The baseline entry for `SoffitConnectorController.invokeService` no longer matches. | Open. A file with the HttpClient 5 name, as in `config/spotbugs/jakarta`, should fix it, but nobody has tried that. |
| MOD-I716 | Permissions | If two groups contain each other, `AnyUnblockedGrantPermissionPolicy` can refuse a permission that the user has, until its cache is emptied. It skips a group that is already on the way, and stores a "no" for the groups in between. The portal refuses to save such a ring, so only a change in the database makes one. It never allows too much. The code is the same in uPortal 5. | Open, low. Possible fix: don't store a "no" if a group was skipped on the way. |
| MOD-I717 | uPortal-start | `./gradlew dockerBuildImages` failed since Gradle 9, because the image tasks used each other's output without an order. | **Fixed** in landing 39. A new workflow builds the three images and starts them. |
| MOD-I718 | Layout | An export of a user gave the layout of the first export again, for as long as the portal ran, even after the user had changed it. | **Fixed** in landing 40. |
| MOD-I719 | Sign-in | A browser that opened several tabs of the portal at once could end on an empty page at `/api/cookiecheck`, or on the page of another tab. | **Fixed** in landing 40. The address is in the query string now. |
| MOD-I720 | Sign-in | With `decryptCredentialToPassword`, the first user who signed in through CAS after a start had no `password` attribute. | **Fixed** in landing 40. |
| MOD-I721 | Sign-in | LDAP and CAS had no time limit. While a server accepted connections and never answered, sign-ins waited as long. | **Fixed** in landing 40. LDAP: 3 seconds to connect and 5 for an answer. CAS: 5 and 10. All are properties. |
| MOD-I722 | Persondir | While a directory was silent, each request asked it again, so users who need nothing from it were slowed down as well. A sign-in took 24 seconds with four idle connections. | **Fixed** in landing 40. The portal leaves the source out for 10 seconds after a failure, also with an anonymous login. The same sign-in takes 9 seconds. (`notes/skip-unreachable-source.md`) |
| MOD-I723 | Groups | `SmartLdapGroupStore` threw a `NullPointerException` if its first tree of groups couldn't be built. | **Fixed** in landing 40. |
| MOD-I724 | Docs | The LDAP page named settings that the portal doesn't read, and its example stopped the portal's start. The page of 5.17 has the same text. | **Fixed** in landing 40. |
| MOD-I725 | Portlets | On MySQL, a portlet that was just published didn't exist for up to half a second, because MySQL rounds the time up. | **Fixed** in landing 40. |
| MOD-I726 | Admin pages | After a refused form, only Chromium moved the focus to the wrong field. Firefox and Safari ignore `autofocus` in a shadow root. | **Fixed** in landing 40. |
| MOD-I727 | Skin | Cancel in the settings of the Dynamic Respondr Skin portlet was sent twice. | **Fixed** in landing 40. |
| MOD-I728 | Gallery | A click on Customize was lost if it came before the page had set up the panel. | **Fixed** in landing 40. |
| MOD-I729 | Import | On MariaDB, MySQL and SQL Server, a file for the group `students` changed the group `Students`. Seen on 5.17.9 with MariaDB 10.11. | **Fixed** in landing 40. Such a file is refused. |
| MOD-I730 | Import | The import took the files of a directory in the order of the file system, so the same data got other ids on another server. | **Fixed** in landing 40. The files of each type are sorted. |
| MOD-I731 | Users | A user in a group with a text id couldn't be deleted. For a group with the id `007` the membership stayed. If a user had the name of a group's id, deleting the user took that group out of its parents. | **Fixed** in landing 40. |
| MOD-I732 | Layout | A layout without its root folder is reset at the sign-in. The reset deleted the user first, with the local account, the permissions and the local memberships, and the first sign-in failed. 5.17.9 does the same. | **Fixed** in landing 40. Only the layout is reset. |
| MOD-I733 | Sessions | With sessions in Redis, a portlet lost its mode, window state and parameters between two pages, so nobody could edit a bookmark. 5.17 has the same code. | **Fixed** in landing 40. |
| MOD-I734 | Sessions | With sessions in Redis, the attributes from CAS were gone after the sign-in, and so were those from the Attribute Swapper. The settings form of the SQL portlet couldn't be stored. | **Fixed** in landing 40. |
| MOD-I735 | Statistics | `/api/analytics` answered 500 on PostgreSQL. 5.17.9 does the same. | **Fixed** in landing 40. |
| MOD-I736 | Statistics | If several users opened the first personal tab of a portal at once, all pages but one failed. | **Fixed** in landing 40. |
| MOD-I737 | Statistics | Visits to tabs with the same name in two fragments could count for one of them. 5.17.9 does the same. | **Fixed** in landing 40 for new visits, and statistics that are already stored stay as they are. |
| MOD-I738 | Statistics | Rows of minutes and hours were never closed, because a query had two dates swapped, so they kept their working data. | **Fixed** in landing 40. UPGRADING says how to close older rows. (`notes/unclosed-aggregations.md`) |
| MOD-I739 | Statistics | On PostgreSQL, the purge of raw events leaves their large objects in the database. 5.17.9 does the same. | **Done** in landing 56: 6.0 has no large objects for events, so nothing is left behind. |
| MOD-I740 | Statistics | A group can't be in the configurations of two aggregators, because the unique key is on the group alone. 5.17.9 has the same key. | **Fixed** in landing 56: the unique keys on the group are gone. A test checks it. (`notes/schema-6-0-plan.md`) |
| MOD-I741 | Statistics | Web components don't have portlet executions, so the reports of portlet use don't list them. | Documented in UPGRADING. |
| MOD-I742 | Sign-in | If a group had only a `DENY` of `MAX_INACTIVE`, its members got error 500 at the sign-in. Of two grants, an unlimited one counted only if it was read last. | **Fixed** in landing 40. |
| MOD-I743 | Permissions | `/api/permissionAssignments` answered 500 once a group with permissions had been deleted. | **Fixed** in landing 40. |
| MOD-I744 | REST API | `/api/people` answered 500 for a user name that is an e-mail address. | **Fixed** in landing 40. |
| MOD-I745 | I18n | `MessageImpl.equals` was false for each other message. Nothing in uPortal compares two of them. | **Fixed** in landing 40. |
| MOD-I746 | Soffit | A soffit with only `@SoffitApplication` didn't start. | **Fixed** in landing 40. |
| MOD-I747 | uPortal-start | A user whose first two views of Bookmarks ran at once got two rows of settings, and the portlet failed at every later view. 5.17.9 does the same. | **Fixed** in landing 40. uPortal-start replaces the portlet's class for its settings. |
| MOD-I748 | uPortal-start | The CAS server for development asked for the password again at each application, because single sign-on was off. | **Fixed** in landing 40. |
| MOD-I749 | Persistence | A second import of a PAGS group failed on Hibernate 6.6, because the generated `hashCode` of a test group read its tests too early. | **Fixed** in landing 40. (`notes/hibernate-66.md`) |
| MOD-I750 | REST API | Once, a `GET` of a background preference answered 500, because its row wasn't found at the second lookup. Seen in 1 of about 950 requests, and not reproduced. The `NullPointerException` comes from `PortletEntityPreferencesAPIImpl.loadTargetPortletPreferences`, where the portlet entity is null. | Open, low. |
| MOD-I751 | Portlet Administration | A portlet couldn't be edited (500) when a group with a permission on it was deleted, or when the group's source, such as Grouper, didn't answer. 5.17.9 does this too. The form now leaves the group out, and a save keeps its permissions. | **Fixed** in landing 40. |
| MOD-I752 | REST API | `DELETE /api/entity/portlet-definition/<fname>` answers 500 for a portlet with a permission of a deleted group, because it exports the portlet first. Removing the portlet in Portlet Administration works. | **Fixed** in landing 41: the delete no longer looks up the groups, and the export leaves out a permission of a deleted local or PAGS group and logs a warning. |
| MOD-I753 | Layout | Two of a user's own tabs swapped places at every sign-in, and one of them was to the left of a locked tab of a fragment. It happened when that fragment became the user's soon after they had moved a tab. 5.17.9 has the same code. | **Fixed** in landing 40. |
| MOD-I754 | Layout | A layout file can contain two places for one portlet of a fragment. After an import, the portlet could go back to the older place when the user had moved it. | **Fixed** in landing 40. |
| MOD-I755 | Layout | Kept changes to a fragment that a user can't see (MOD-I531) have no end date. They stay until the user resets the layout or the fragment is deleted. | Open, later (owner, 2026-12-24): support a retention period. |
| MOD-I756 | Portlets | A portlet that set a new preference to null and then to a value, before it stored its preferences, lost the first character of the value. 5.17.9 has the same code. | **Fixed** in landing 40. It does not repair values that were already stored that way. |
| MOD-I757 | Layout | Reset My Layout and User Administration reset the `default` profile only. For a user who signs in with another profile, the reset reported success, but the layout stayed as it was. The profiles share one layout. | **Fixed** in landing 40: both reset all profiles. |
| MOD-I758 | Users | A deleted user's ratings, profile choice, portlet lists and the permissions on the user were not deleted. | **Fixed** in landing 40. A name such as `local.14` can also be the key of a group. The portal keeps the permissions on it and logs a warning. |
| MOD-I759 | Marketplace | The job that averages the ratings only updates portlets that have a rating. When the last rating of a portlet is deleted with its user, the portlet keeps the old average and count. | **Fixed** in landing 41. The job clears both values of such a portlet, and writes only the portlets whose values are out of date. |
| MOD-I760 | Layout | After a tab was renamed, `layout.json` had the old name until the next sign-in, although the page showed the new one. By the code, a rename back to the old name in the same session wasn't stored either, because the portal compared it with the old name in the session's layout. | **Fixed** in landing 40. |
| MOD-I761 | Groups | If SmartLDAP's first tree of groups couldn't be built, each look-up of a group built it again. While the directory didn't answer, each sign-in waited for several timeouts. | **Fixed** in landing 40: after a failure the store waits 10 seconds before the next try (`groupsTreeFailurePauseSeconds`), and a request doesn't wait for it. |
| MOD-I762 | Layout | The owner of a fragment without an audience got an error for each saved change, although it was stored. An import of the owner's layout failed. 5.17.9 has the same code. | **Fixed** in landing 41. |
| MOD-I763 | Layout | One fragment that couldn't be loaded kept all users from renaming tabs of the fragments after it. 5.17.9 has the same code. | **Fixed** in landing 41. (`notes/fragment-switched-off-or-broken.md`) |
| MOD-I764 | Sign-in | A browser without a session cookie that signs in through the address `/Login?userName=…` has its password checked twice, before and after the cookie check. With PBKDF2 each check takes about 0.2 s. 5.17 has the same order of filters. CAS isn't affected. | Open, low. |
| MOD-I765 | Emergency alert | The portlet (NotificationPortlet, `jquery.notice.js`) sends a synchronous request while a page loads. Firefox drops a key that is pressed meanwhile. The Firefox run of landing 40 lost an Enter key in the search box that way. | Open, low. The fix belongs in NotificationPortlet. The browser test waits. |
| MOD-I766 | Person attributes | When the cached attributes of a person expire, each portlet of a page that needs them reads the directory at the same moment. One read would be enough. Seen in a load test with 200 users. | Open, low. A Caffeine loading cache, or a lock per person, would share the read. |
| MOD-I767 | Export | `dataExport` stopped with a NullPointerException at the permission set of a deleted group, and at the set of a user who isn't on the list of exported users. | **Fixed** in landing 42: the export writes a warning and no file for such a set. A group from Grouper or another outside source can be missing while that source is away. The export still stops there, and the message has the key of the group. |
| MOD-I768 | Export | `export-group_membership.crn` still marks a group that it skips with a `cancel` attribute, which nothing reads. | Open, low. |
| MOD-I769 | Sessions | With sessions in Redis, a user who saved a portlet's settings saw the old ones until the next sign-in, and a second save in the same session removed what the first one had stored. | **Fixed** in landing 42: the portal sets the session attribute again when it removes an entry. |
| MOD-I770 | Sessions | With sessions in Redis, a change to the layout can answer 500 while another page of the same user loads. In a test with 20 new tabs and three page loads in the background, 8 of the 20 requests failed. Tomcat's own sessions had no failures. | **Fixed** in landing 42: a change keeps the layout that it starts with. None of the 20 requests failed after that. |
| MOD-I771 | Sessions | With sessions in Redis, a guest who chose a language got one page in it. The choice is lost with the next page, as in 5.17. | **Fixed** in landing 42: the choice has a session attribute of its own. |
| MOD-I772 | Sign-in | A sign-out in one tab can cut off a page that is loading in another tab, if the browser already has the first part. A portlet then fails, and the portal can't start a session for the error portlet any more. MOD-I553 covers only the time before that. | **Fixed** in landing 42: the page goes out without the portlets that weren't ready. In a test, 53 of 183 pages were cut off before the fix. After it, all 363 were whole. Such a page is missing from the statistics. |
| MOD-I773 | Sign-in | A sign-out while a page is made fills `portal.log` with error lines: 770 in a test with 363 sign-outs. Most are from the theme's XSLT, where building a portlet address fails without the session. The user sees a complete page or the home page. | Open, and left as it is. Quieter logs would need a check in the theme stage and one in each of two portlet workers. |
| MOD-I774 | Import/Export | The Export link had no address if the form was filled in before the page's script ran. The emergency alert delays that script with a blocking request. The import and export spec failed once in Firefox for this reason. | **Fixed** in landing 42: the script also reads the form when it starts. |
| MOD-I775 | Layout | A change of the favorites that failed half way showed on the user's pages, and the next change saved it. | **Fixed** in landing 42: what isn't saved when a change ends is dropped. |
| MOD-I776 | Sessions | With sessions in Redis, two layout changes that one browser sends within about 50 ms don't wait for each other. Both are answered as saved and only one is kept. In 50 rounds without a gap, one was lost each time. With 100 ms or more, none of 40 was lost. | Open. The limit is in UPGRADING-6.0. A lock per session would help on one server only. |
| MOD-I777 | Layout | A sign-in in a second browser can read the layout just before a change is saved and cache it just after. Both browsers then show the layout without the change until the cache drops it. The change is in the database. This comes from reading the code. | Open. It is as old as the cache, and rarer since landing 42. |
| MOD-I778 | Groups | A search for groups from files read the name as a regular expression. Names with a plus sign failed, and a period matched every character. In the group picker, only the exact case matched. | **Fixed** in landing 43: the name is plain text, and the picker ignores the case. |
| MOD-I779 | Groups | SmartLDAP takes a person's groups from `memberOf`. Many directories don't have that attribute, so people there were in none of their groups. | **Fixed** in landing 43: with `ldap.smartLdap.personGroupsFrom=members` it uses the members that each group lists. The default stays `memberOf`. |
| MOD-I780 | Groups | SmartLDAP missed a group when `memberOf` spelled its DN with other case or spaces than the group's entry. A `memberOf` value for a group outside the search logged an error at each look-up. | **Fixed** in landing 43: spelling doesn't matter, and such values are left out. |
| MOD-I781 | Groups | SmartLDAP needed a copy of `groupsContext.xml` in the overlay. | **Fixed** in landing 43: the settings are `ldap.smartLdap.*` in `uPortal.properties`. |
| MOD-I782 | Groups | A directory with a size limit gave SmartLDAP a part of the groups, and no message said so: 1,000 of 2,002 in a test. In Active Directory a group with more than 1,500 members was empty. | **Fixed** in landing 43: it reads in pages and ranges. If the directory still holds back a part, the groups from before stay. |
| MOD-I783 | Groups | Sites with the older LDAP group store had no steps for moving their groups. | **Fixed** in landing 43: `docs/MOVE-LDAP-GROUPS.md`, rehearsed from 5.17.9 to 6.0 with OpenLDAP. Denials move together with memberships. The move isn't rehearsed with Active Directory. |
| MOD-I784 | Groups | With `resolveMemberGroups`, SmartLDAP took a connection for each member of a group and never gave it back. The pool ran empty. This is so since 5.4.0. | **Fixed** in landing 43. |
| MOD-I785 | Groups | The sample configuration used `distinguishedName` as the key of a group. OpenLDAP doesn't have that attribute, so SmartLDAP couldn't read its groups. | **Fixed** in landing 43: without the attribute, the DN of the entry is the key. |
| MOD-I786 | API | With personalization on, a GET to `/api` whose answer was text but not JSON came back empty, such as the XML export under `/api/entity`. JSON from Spring's message converters isn't personalized, although the docs said so. | **Fixed** in landing 43: such answers are sent as they are. The docs now say that only the layout JSON is personalized. |
| MOD-I787 | Security | The `sec.anti.click.jacking.*` settings have no effect, because Spring Security sends `X-Frame-Options: DENY` after them. It also sends `Strict-Transport-Security` for a year on HTTPS with `sec.hsts.enabled=false`. 5.17 has the same defaults. | The headers stay. The comments and the setup guide are corrected in landing 43. |
| MOD-I788 | Security | With `sec.hsts.maxage.seconds=0` the header began with "null" and browsers ignored it. A site had no way to withdraw the header. | **Fixed** in landing 43. |
| MOD-I789 | Portlets | Each portlet has 20 times its timeout for its first six executions after a start, one more than the setting says. A portlet that is stuck from the start holds up a page for 100 s with a timeout of 5 s. | The first timeout now ends the extra time of that portlet, and 5 means 5. Requests that arrive together, before the first timeout, still wait the full time. In a test with 1 CPU and 40 users at once, the slowest portlet needed 2.6 times its timeout. The default is now 5 times the timeout (MOD-D71). |
| MOD-I790 | Portlets | With `worker.threadPool.queueSize` above 0, a portlet that times out while it waits for a thread isn't canceled. It runs after its request has ended. The default is 0. | Open. |
| MOD-I791 | Portlets | An `Error` in the portal's own worker code skips the clean-up of the thread. A portlet can't cause it on Tomcat. | Fixed. The clean-up runs after an `Error` too. |
| MOD-I792 | Groups | While Grouper accepts connections and doesn't answer, people can't sign in. The portal waits up to 90 s for each group of a person, one after the other. The next sign-in waits as long again. A sign-in took more than 400 s, and 0.6 s without Grouper. | **Fixed** in landing 44. After a failure the portal leaves Grouper out for 30 s. |
| MOD-I793 | Import/Export | Since `b8bc294c6`, the test groups in an exported PAGS file were in another order after each start. Sites that keep their exports in version control saw changes where there were none. | **Fixed** in landing 43: the order is the one of 5.17, also for the tests and the member groups. A test group that is there twice with the same tests is exported twice, and in 5.17 once. |
| MOD-I794 | Groups | If the service of the older LDAP store is left in `compositeGroupServices.xml`, every page and `/api` answers 500. The log grows by about 110 KB with each page. | **Kept**: a missing group can mean a missing denial. The log has the class, the service and the name of the migration guide. |
| MOD-I795 | Import/Export | On 6.0, a file with a SmartLDAP group couldn't be imported by the DN that an export writes. A membership couldn't be imported by the `cn` either. | **Fixed** in landing 43: both work, also with files from 5.17.9. If several groups have the `cn`, the import stops and lists them. |
| MOD-I796 | Groups | With `resolveMemberGroups`, SmartLDAP didn't read a member group whose DN was spelled in another way than `resolveDn`. | **Fixed** in landing 43. |
| MOD-I797 | Sessions | With sessions in Redis, the portal didn't start if the server refuses the command `CONFIG`, as many hosted services do. 5.17 has the same. | **Fixed** in landing 45: with `org.apereo.portal.session.redis.skipconfigcommand=true` it doesn't send the command. Without the property, the error says what to do. The README of `uPortal-session` has a table of services. |
| MOD-I798 | Person attributes | `impersonating` was cached with the user's other attributes for up to 900 s, whoever asked first. A user's own session could get `true` left from an impersonated one, and an impersonated session could lack it. | **Fixed** in landing 45: it is read for each request, after the cached part. Group answers are still cached per user. |
| MOD-I799 | Groups | No test showed that a Grouper group gives its members a tab, or what people see while Grouper hangs. | **Added** in landing 45: a nightly test in `uportal-start` (`tests/grouper`) with a small program in place of Grouper. It says nothing about a real Grouper server. |
| MOD-I800 | Sign-in | No test followed a link to a tab through CAS, or signed in while the portal can't check tickets at CAS. | **Added** in landing 45, in the CAS job. If CAS hangs, people get an error page after 10 s, stay signed out, and guests still get the front page. If CAS answers with an error, the page comes at once. |
| MOD-I801 | Sign-in | The read timeout for CAS counts from one byte to the next. A CAS server that sent a byte every 3 s held a sign-in for 120 s, until it stopped. | Open. It takes a broken CAS server or proxy. |
| MOD-I802 | Groups | No test changed an LDAP directory while the portal runs, or took it away from SmartLDAP. | **Added** in landing 45: two nightly tests against OpenLDAP. Both pass without a change to the portal. |
| MOD-I803 | CI | The staging record of the Integration workflow didn't wait for the job "SmartLDAP groups", so a tree could count as passed when that job had failed. | **Fixed** in landing 45. |
| MOD-I804 | Tomcat | On Tomcat 11, a request parameter that can't be decoded was logged as an error of the portal with a stack trace, and `layout.json` answered 500. | **Fixed** in landing 46: `RequestParametersFilter` reads the parameters first, and Tomcat answers 400, or 413 for an upload over the limit. Tomcat 10.1 dropped such parameters. |
| MOD-I805 | Tomcat | The response wrappers of Spring Session 3.5, Spring Security 6.5 and Spring Web 6.2 override only `sendRedirect(String)`. A call of the forms that Servlet 6.1 added goes past them. | **Open.** Spring Session 4.2.0 and Spring Security 7.2.1 have the same gap. uPortal calls only the old form, and new code does the same. |
| MOD-I806 | Layout | The first save of a layout gave its ID only to the profile that saved. Another profile of the user showed the default layout, and its first save replaced the layout of the user. uPortal 5 does this too. | **Fixed** in landing 47. Existing users are repaired at their next sign-in. `docs/UPGRADING-6.0.md` has a query for users who reset their layout. |
| MOD-I807 | Groups | When a person is removed from a Grouper group, an open session could still open the group's portlet by its address for 182 to 363 s in two runs with the default caches. | **Kept**: the caches decide this. After a new sign-in of the person it ends at once, in older sessions too. A nightly test in uPortal-start shows that it ends. |
| MOD-I808 | Tomcat | On Tomcat 11, the page for a 500 lost its charset. When a controller throws, Spring clears the content type, and the charset goes with it since Servlet 6.1. The comparison with 5.17 (HTTP replay) found it. | **Fixed** in landing 46: `web.xml` gives `.html` files the type `text/html;charset=UTF-8`. The comparison no longer counts the order of the attributes of a cookie, nor how a cookie is deleted. An empty 403 of the permission groups API has no content type now. |
| MOD-I809 | Persistence | A cached query could store rows with columns missing if its session had read the entity before. A local account then came back without some of its attributes, and an account form that was saved removed them. The query for the portlets of a user had the same fault. | **Fixed** in landing 47 with `hibernate.query_cache_layout=auto`. uPortal 5 isn't affected. |
| MOD-I810 | Accounts | An attribute with several values couldn't be removed from a local account. | **Fixed** in landing 47. |
| MOD-I811 | Import and export | The export wrote Grouper groups by a name that the import didn't find, so a portlet or permission set of such a group couldn't be imported again. | **Fixed** in landing 47: the export writes the key where the name doesn't lead back to the group. uPortal 5 can't import permission sets and memberships with a key. |
| MOD-I812 | Sign-in | No test signed in while an LDAP directory hangs, is slow or cuts the connection, or through an encrypted connection. | **Added** in landing 47. If the directory hangs, the sign-in is refused after the wait. If it is slow, the sign-in works. Certificates that are expired, unknown or for another host are refused, and `portal.log` has the reason. The portal has no setting for StartTLS. |
| MOD-I813 | Groups | No test used SmartLDAP groups in the admin pages, or with many people. | **Added** in landing 47, with 50,000 people and 2,102 groups. All of 300 sign-ins, 30 at a time, worked, and the slowest took 3.7 s. The page of a group with 40,000 people takes more than 85 s if `displayPersonMembers` is on. It is off by default. |
| MOD-I814 | Build | `./gradlew tomcatStop tomcatStart` in uPortal-start didn't start Tomcat again. | **Fixed** in landing 47. |
| MOD-I815 | Layout | Reading a layout attribute that a node doesn't have added an unsaved node to the user's preferences. With `hibernate.cache.query_cache_layout=auto`, the next page of that session ended with an error 500. The first staging run of landing 47 found it. | **Fixed** in landing 47. |
| MOD-I816 | Import and export | On Windows, the permissions of a group with a colon in its key, such as a Grouper group, couldn't be exported. | **Fixed** in landing 47. |
| MOD-I817 | Test | The G-index job did not report that every fourth sign-in of its workload failed. | **Fixed** in landing 47: the limit holds for each step of a visit. |
| MOD-I818 | Persistence | A cached collection could keep an element that another request had just removed. After a portlet parameter was deleted, the list of all portlets failed until the cache entry expired, up to 6 hours later. The full browser suite showed it once. | **Fixed** in landing 47: the 18 cached collections with `NONSTRICT_READ_WRITE` use `READ_WRITE`, and `CachedCollectionRaceTest` runs the race for each cached collection. See `notes/cache-races.md` for the cases that are left. |
| MOD-I819 | Persistence | A portal cookie with portlet cookies could be read from the cache only, so the cookies of portlets were lost for a returning browser after a restart. | **Fixed** in landing 47: a new portal cookie starts with version 0. |
| MOD-I820 | PAGS | The group "Desktop Device Access" of uPortal-start had the phones and not the desktop browsers, because two classes each turned the answer around. | **Fixed** in landing 48, in 6.0 only. UPGRADING says how a site finds where it uses the group. |
| MOD-I821 | Groups | Guests share one member object. When their groups weren't in the cache, each request waited for the one before it and then asked every source again. While a directory accepted connections but didn't answer, the last of 50 guests waited 160 s for the front page. | **Fixed** in landing 48: a request that waited takes the answer from the cache. The last of 50 guests waits 8 s. |
| MOD-I822 | Import and export | The import of a user kept the attributes that the file didn't have, so the import of an export didn't restore the account. | **Fixed** in landing 48: the import replaces all attributes of the user. |
| MOD-I823 | Groups | To find the PAGS groups of a person, the store read all definitions and then each of them once more by its name. | **Fixed** in landing 48. |
| MOD-I824 | Persistence | Hibernate loaded 4 entities or collections at a time. A people search with about 1,250 hits ran 1,880 statements. | **Fixed** in landing 48: 16 at a time, 473 statements. |
| MOD-I825 | Permissions | With groups nested deep, the permission editor listed the members of a group once for each place of the group. One person below 20 levels made 786,432 rows. | **Fixed** in landing 48: only the first place lists the members, 192 rows. `/api/permissionAssignmentMap` and `/api/updatePermission` have a new field `membersAbove`. |
| MOD-I826 | Groups | With `personGroupsFrom=members` and a `personFilter`, every sign-in waited for the time limit of SmartLDAP's search for the person while the directory hung. | **Fixed** in landing 48: the search pauses for 10 s for people found in the last 24 hours, and they keep their groups. `ldap.smartLdap.personFailurePauseSeconds` sets the time. |
| MOD-I827 | Persistence | The groups of a member, the attributes of a local account and the layout nodes of a user were read without an index. | **Fixed** in landing 48 (MOD-D73). |
| MOD-I828 | Permissions | Each permission check ran in a read-only transaction, and its commit visited every entity that the request had loaded. A list of 1,693 portlets spent most of its first call in these commits. | **Fixed** in landing 48: the check runs without a transaction. |
| MOD-I829 | Groups and permissions | A group page read the name of each member with four statements or more, and the two lists of permissions read each target and each holder alone: 40,009, 19,556 and 45,055 statements for 10,000 rows. | **Fixed** in landing 48: the lists say what they are about to ask for, and the database sources read 500 together. The holders still need one statement each, 10,249 in all. |
| MOD-I830 | Layout | The cache region for layout nodes was smaller than the one for their attributes, so a cached query for a user's preferences read nodes one at a time. | **Fixed** in landing 48. |
| MOD-I831 | Groups | The group store kept the groups of a person for a while, and a sign-in didn't clear them, so a change in the database could show only later. | **Fixed** in landing 48. |
| MOD-I832 | Groups | With 21,500 groups, the first page of a student took about 20 s, because the portal read all groups below each audience. | **Fixed** in landing 48: it reads the groups above the person, and the page takes less than 2 s. UPGRADING lists the answers that change for groups from Grouper, from files and in a database that ignores case. |
| MOD-I833 | Tenants | Adding a tenant failed with the data of uPortal-start. The files for a new tenant asked for a group and portlets that the data doesn't have, and CI never added a tenant. | **Fixed** in landing 48: the files need only `data/base`, and a test checks the names. CI now adds a tenant. |
| MOD-I834 | Sign-in | On MariaDB, MySQL and SQL Server, a user who typed the name of a local account in another case was sent back to the sign-in page, although the password was right. The database finds the account, and then two sources named the person differently. uPortal 5.17 has the same fault. | **Fixed** in landing 48 for the local sign-in: the session has the name of the account. Open: with `REMOTE_USER` in another case the sign-in still fails, and a sign-in through CAS in another case has no test. |
| MOD-I835 | Data upgrade | The copy tool copied each table on one connection. A large campus waited 830 s of an 887 s copy for `UP_PORTLET_EXEC_AGGR`. | **Fixed** in landing 49: tables above 250,000 rows are copied and verified in key ranges. 395 s on 4 cores (`notes/db-migrate-downtime.md`). |
| MOD-I836 | Data upgrade | `--clear-target` failed on a PostgreSQL target that held a copy of many raw events ("out of shared memory"), because it unlinked every large object in one transaction. It is also what the tool advised after a failed copy. | **Fixed** in landing 49. `CopyFaultIT` fails before the fix. |
| MOD-I837 | Data upgrade | `--clear-target` deleted `UP_PERSON_DIR` at 9.8 ms per row on PostgreSQL, because `UP_PERSON_ATTR` had no index on its foreign key. | **Fixed** in landing 49: one TRUNCATE. 6.0 has the index since landing 48 (MOD-D73). |
| MOD-I838 | Tenants | The link in the mail to a new tenant's contact didn't work. | **Fixed** in landing 49, with a test in each repository. |
| MOD-I839 | Tenants | Tenant Manager's report said that the mail to a new tenant's contact was sent, also when the mail server was down. | **Fixed** in landing 49: the report says that the mail couldn't be sent, and the log has the fname of the tenant. |
| MOD-I840 | Tests | No test sent the portal's mail to a mail server. | **Fixed** in landing 49: tests send both mails to GreenMail and follow their links, in uPortal's JVM tests and in the HSQLDB Playwright job. |
| MOD-I841 | Sign-in | Sign-in with `REMOTE_USER` had no end-to-end test, and few unit tests. | **Fixed** in landing 49: unit tests in `uPortal-security-authn`, and an end-to-end leg in uPortal-start with Shibboleth's identity provider and service provider in containers (`docs/shibboleth-tests.md`). |
| MOD-I842 | Sign-in | Attributes that the web server sends over AJP were read as ISO-8859-1, so a name such as "Zoë" was garbled. | **Fixed** in landing 49: request attributes in `requestAttributeMapping` are read as UTF-8. A value that isn't valid UTF-8 stays as it is. |
| MOD-I843 | Docs | The guide to `REMOTE_USER` didn't describe a setup with Shibboleth. | **Fixed** in landing 49: `REMOTE_USER.md` describes it, and `UPGRADING-6.0.md` has the change to UTF-8. |
| MOD-I844 | Data upgrade | A failed copy had to start over. | **Built** in landing 49: `--resume`. |
| MOD-I845 | Data upgrade | Raw events kept the portal off for hours, although 6.0 doesn't read the old ones. | **Built** in landing 49: `--raw-events recent`, then `older` while 6.0 runs. |
| MOD-I846 | Data upgrade | The copy tool's closed connection pool could leave a connection open until the process ended, because Spring's data source reports a login timeout of 0. On SQL Server the tests then failed to drop their databases ("currently in use"). | **Fixed** in landing 49. `DataSourcesTest` fails before the fix. |
| MOD-I847 | Data upgrade | Nothing told the copy tool that a copy had finished, so a repeated command could replace what people had changed in 6.0. | **Built** in landing 49: one table of the tool's own, `UP_DB_MIGRATE`, agreed by the owner. The second raw events run takes its date from it. |
| MOD-I848 | Sessions | With sessions in Redis, a user could still lose a saved portlet setting (MOD-I769), when another portlet of the page saved, too, before the first save ended. The entries of all portlets were in one session attribute, and the slower request wrote back the old ones. | **Fixed** in landing 49: each entry has an attribute of its own. |
| MOD-I849 | Sessions | With sessions in Redis, a layout change could delete every tab added since the sign-in, if another page of the user loaded while the change began. The new layout manager then kept the layout that the session had from the sign-in (compare MOD-I777). | **Fixed** in landing 49: the manager drops that copy first. |
| MOD-I850 | Sessions | After a restart of Redis, the portal wasn't told any more when a session ended, until the portal restarted. Redis forgets `notify-keyspace-events`, which the portal set only at its start. | **Fixed** in landing 49: the portal checks it every 30 seconds. |
| MOD-I851 | Sessions | The mode and window state of all portlets are in one session attribute. When requests overlap and each changes the window of another portlet, one of the changes can be lost. This comes from reading the code. | Open |
| MOD-I852 | Sessions | When two pages show a portlet for the first time and the user saves its settings before the slower page ends, that page can still store the empty entry of MOD-I769. This comes from reading the code. | Open |
| MOD-I853 | Error pages | Without Redis, a guest waits about 8 seconds and gets Tomcat's plain error page. A signed-in user gets the portal's error page after 2 seconds. | Open |
| MOD-I854 | Sessions | With sessions in a Redis cluster, the portal heard only of ended sessions whose key was on one of the nodes (27 of 60 in a test with three masters). For the others it kept cached pages and portlet sessions. | **Fixed** in landing 49: the portal listens to each master. |
| MOD-I855 | Sessions | With sessions in a Redis cluster, the portal didn't notice when a replica took over from a failed master, and requests that needed that node ended in a timeout. | **Fixed** in landing 49: it reads the nodes of the cluster again every 30 seconds, and at once when a node redirects a command or can't be reached. |
| MOD-I856 | Tests | No test ran the portal with sessions in a real Redis or Valkey server. | **Fixed** in landing 49: uPortal-start runs specs with Valkey 9.2.2 on each push, and all session specs with Valkey 9.2.2 and Redis 7.2.17 nightly (`docs/redis-sessions.md`). |
| MOD-I857 | Groups | A sign-in cleared only part of what the portal had cached about the person. | **Fixed** in landing 49: a sign-in clears the cached attributes, groups and permissions of the person. A site's listener that clears a source of attributes needs an order below -1. |
| MOD-I858 | Groups | A page with a long list of people read up to 500 of them again for each person that it listed, while many others signed in. 1,500 people took 55 s at 50 sign-ins per second. | **Fixed** in landing 49: the list takes less than 1 s, because the next read after a sign-in has 10 people and the number then doubles up to 500. |
| MOD-I859 | Portlets | The caches of the portlet definitions had room for 1,000 entries. With 1,310 more portlets than the quickstart data has, each request for the portlet registry ran 271 statements. | **Fixed** in landing 49: the caches have room for 5,000 portlets, and the request doesn't run a statement. They take less than 23 MB of heap when full. |
| MOD-I860 | Data upgrade | Most of the time to copy into PostgreSQL went into a foreign key check for each row and into single INSERTs. | **Fixed** in landing 50 (`perf(db-migrate)`): the keys are checked once after the copy, and rows arrive with COPY. The verification compares doubles by their bits. 189 s instead of 481 s for the campus without raw events (`notes/db-migrate-downtime.md`). |
| MOD-I861 | Build | `dataInit` on a deployed checkout assembled, transformed and deployed WARs that hadn't changed. | **Fixed** in landing 58: 74 s before, 41 s with the next two rows (`notes/first-setup.md`). |
| MOD-I862 | Build | Each of the up to 8 JVMs of `dataInit` spent more than half of its CPU time on the second JIT compiler and ended before it paid. uPortal's also joined the cluster whose table it drops. | **Fixed** in landing 58. `dataImport` and `dataExport` are as before. |
| MOD-I863 | Start | Tomcat read about 390,000 classes at each start to look for servlet annotations and found none. | **Fixed** in landing 58, in uPortal-start: 34.5 s to the first page before, 29.3 s after. `jarScanCheck` keeps the list right. A site that has its own `catalina.properties` keeps the slower start until it takes the list. |
| MOD-I864 | Stop | On SIGTERM, running requests were cut after 2 s without an answer. The shell script of the demo image didn't pass the signal on. | **Fixed** in landing 58, in uPortal-start: they have up to 20 s, and new connections are refused at once. A stop with idle connections can take 20 s. |
| MOD-I865 | Security | The number of iterations of a password hash was fixed. | **Fixed** in landing 52: a setting, from 600,000 up. (`notes/crypto-refresh.md`) |
| MOD-I866 | Security | uPortal 5.17 can't read the hashes of 6.0, so a site can't go back without new passwords. | **Fixed** for 5.17 and its CAS server on the branch `fix/read-newer-password-hashes`. (`notes/crypto-refresh.md`) |
| MOD-I867 | Soffit | The tokens for soffits had the format of jasypt. | **Fixed** in landing 52: AES-256-GCM. A soffit with an older renderer needs a new build or the setting `uportal5`. (`notes/crypto-refresh.md`) |
| MOD-I868 | Sessions | The connection to Redis had no setting for TLS or a user name. | **Fixed** in landing 52. (`notes/crypto-refresh.md`) |
| MOD-I869 | Mail | The portal couldn't use STARTTLS or sign in to a mail server. | **Fixed** in landing 52. (`notes/crypto-refresh.md`) |
| MOD-I870 | Configuration | Secrets couldn't come from files, and `ENC(...)` had only the format of jasypt. | **Fixed** in landing 52. (`notes/crypto-refresh.md`) |
| MOD-I871 | Docs | No page said what TLS a portal has on Java 21 and 25. | **Added** in landing 52. (`notes/crypto-refresh.md`) |
| MOD-I872 | Tenants | The removal of a tenant has an entry for the contact. | **Fixed** in landing 52: the entry for the contact is gone. (`notes/delete-user-api.md`) |
| MOD-I873 | Import/Export | The Delete page doesn't ask before it deletes, doesn't show the answer, and its form can't be clicked. | **Fixed** in landing 52. (`notes/delete-user-api.md`) |
| MOD-I874 | Users | `removePortalUID` failed for a local account whose owner never signed in. | **Fixed** in landing 52. (`notes/delete-user-api.md`) |
| MOD-I875 | Tools | A data tool that ran for more than two minutes ran the portal's scheduled tasks, which delete and count events, also in 5.17. | **Fixed** in landing 52: the tools start the portal's context without them. (`notes/export-import-round-trip.md`) |
| MOD-I876 | Import and export | A group or profile without a description got the word `null`. | **Fixed** in landing 52. (`notes/export-import-round-trip.md`) |
| MOD-I877 | Import and export | The import of a group with 100,000 members takes 11 minutes, because each new member copies the whole set. | Open, low. `EntityGroupImpl.primAddMember`. (`notes/export-import-round-trip.md`) |
| MOD-I878 | Tests | No test compared a database with the import of its export. | **Done**: `tests/db/round-trip.sh`, in the workflow Migration equivalence. (`notes/export-import-round-trip.md`) |
| MOD-I879 | Build | The SpotBugs baseline had entries for code that is gone, and some that small changes make unnecessary. | **Done** in landing 52: 18 fewer entries. (`notes/spotbugs-hygiene.md`) |
| MOD-I880 | Search | Portlet searches that ran in parallel could return nothing, because all requests shared one Lucene query parser. 5.17 has it too | **Fixed** in landing 52. (`notes/portlet-search.md`) |
| MOD-I881 | Search | A search such as `TCP/IP`, or with an open quote, returned no portlets. 5.17 has it too | **Fixed** in landing 52. (`notes/portlet-search.md`) |
| MOD-I882 | Search | A deleted portlet was never removed from the search files, and its match hid every lower one. 5.17 has it too | **Fixed** in landing 52. (`notes/portlet-search.md`) |
| MOD-I883 | Search | A search whose last word has a hyphen, such as `e-mail`, finds nothing until a space follows it. 5.17 has it too | **Open.** (`notes/portlet-search.md`) |
| MOD-I884 | Gallery | A portlet dragged from the Customize panel onto the page wasn't added, and "Add to my Layout" did nothing. 5.17 has it too | **Fixed** in landing 52. (`notes/customize-panel.md`) |
| MOD-I885 | Gallery | A search or category in the Customize panel was empty after paging. 5.17 has it too | **Fixed** in landing 52. (`notes/customize-panel.md`) |
| MOD-I886 | Gallery | The Customize panel was English for everyone and used `/uPortal` as a fixed path. 5.17 has it too | **Fixed** in landing 52. (`notes/customize-panel.md`) |
| MOD-I887 | Tests | The theme's scripts had no unit test | **Started** in landing 52 with Vitest. (`notes/customize-panel.md`) |
| MOD-I888 | Gallery | The arrows of the Customize panel have no accessible name | **Open.** (`notes/customize-panel.md`) |
| MOD-I889 | UI | The entity selector has a fixed `/uPortal` path for PAGS groups | **Open.** (`notes/customize-panel.md`) |
| MOD-I890 | Soffit | No test had a soffit in a running portal. | **Done** in landing 52: one smoke test in uPortal-start's Integration workflow. |
| MOD-I891 | Layout | A page saves the user's layout when the merge with the fragments drops something, such as the position of a new tab. It saved what it had read before, so a tab that was saved meanwhile was lost, now and then with sessions in Redis or Valkey. | **Fixed** in landing 52 (`fix(layout)`): the page saves only if the stored layout is still the one that it read. Otherwise it reads and merges once more. `RDBMDistributedLayoutStoreCharacterizationTest` saves a tab at that moment. |
| MOD-I892 | Rendering | With sessions in Redis, a deleted portlet made another portlet with the same temporary id fail | **Fixed** in landing 52. (`notes/portlet-search.md`) |
| MOD-I893 | Layout | A layout load took a database connection and then waited for a second, so as many loads at once as the pool has connections failed after five seconds | **Fixed** in landing 52. (`notes/portlet-search.md`) |
| MOD-I894 | Spring | uPortal ran on Spring Framework 6.2, whose open-source support ended on 2026-06-30. | **Fixed** in landing 53 with Spring Framework 7.1.1 and Spring Security 7.2.1, in place of ADR 0002's 7.0, because 7.1 has support until 2027-12-31. (`notes/spring-7.md`) |
| MOD-I895 | API | On Spring 7 the short JSON of `/health-check` isn't compressed any more, because Spring MVC ignores the flush of a converter. The body is the same. | **Intended.** The HTTP replay lists it since landing 53. (`notes/spring-7.md`) |
| MOD-I896 | Persistence | Spring 7.1 supports Hibernate 7.1 to 7.4, and uPortal runs on 6.6. A call of a method that is new in JPA 3.2 compiles and fails at runtime. | **Done** in landing 55 with Hibernate 7.4.18. (`notes/hibernate-7.md`) |
| MOD-I897 | Security | Spring Security 7 redirects to `/login` with a relative address. Version 6.5 sent the scheme and the host too. | **Kept** in landing 53: it leads to the same page. `SecurityFilterChainTest` checks it. (`notes/spring-7.md`) |
| MOD-I898 | Security | An ID token of the portal ends with the session it was issued in. | **Done** in landing 54. The claim `sid` has the id of the sign-in, and the portal sends the ids of ended ones to the other servers of the cluster. Empty All Caches keeps the regions with `keep-on-clear-all`. (`docs/UPGRADING-6.0.md`) |
| MOD-I899 | Security | A bearer token signs a user in for its request only. The answer to an API request doesn't set a session cookie. | **Done** in landing 54. (`docs/UPGRADING-6.0.md`) |
| MOD-I900 | Layout | A first sign-in kept one connection and waited for others. With a pool of 10, none of 60 people who came at once could sign in. | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I901 | Layout | A node added while a new layout loaded for the first time could get an id that is handed out again. | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I902 | Rendering | A portlet deleted between two lookups of one request caused a NullPointerException. | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I903 | Skin | Every page waited for a font from Google that nothing used, and told Google about the visit. | **Fixed** in landing 57. (`notes/connection-holding.md`) |
| MOD-I904 | Persistence | On Hibernate 7, uPortal's dialect of MySQL doesn't work for MariaDB: a query failed there. | **Fixed** in landing 55: MariaDB has a dialect of its own, which takes the version of the server. (`notes/hibernate-7.md`) |
| MOD-I905 | i18n | Hibernate 7 can't read a stored locale with a short variant. | **Fixed** in landing 55 with a converter. (`notes/hibernate-7.md`) |
| MOD-I906 | Persistence | On Hibernate 7, an entity found by a cached natural id could be changed in a read-only transaction. | **Fixed** in landing 55: `BaseJpaDao` passes the mode. `NaturalIdReadOnlyTest` checks it. (`notes/hibernate-7.md`) |
| MOD-I907 | Persistence | Oracle's driver sends a string in chunks of 32,768 characters. A character outside of the Basic Multilingual Plane that lay across the end of a chunk was stored as two U+FFFD. | **Fixed** in landing 56 for events and portlet preferences: the dialect sends such text as a Clob. (`notes/schema-6-0-plan.md`) |
| MOD-I908 | Caching | Servers that started together each formed a cluster of their own, for 53 s in the median and up to 104 s. | **Fixed** in landing 58 with `AnnouncingJdbcPing`: 7 to 8 s. (`notes/scaling-setup.md`) |
| MOD-I909 | Operations | `/health-check` answered 200 without a database, so users were sent to servers that don't work. | **Fixed** in landing 58: `/health-check/ready` and `/health-check/live`. (`notes/scaling-setup.md`) |
| MOD-I910 | Performance | The first users of a new server waited 8 s for the sign-in under load. | **Fixed** in landing 58: a warm-up before `ready`. (`notes/scaling-setup.md`) |
| MOD-I911 | Operations | A load balancer with sticky sessions sent users to a server that was shutting down (24 requests with 502). | **Fixed** in landing 58: a stop file, and a hook in the examples. (`notes/scaling-setup.md`) |
| MOD-I912 | Performance | An AOT cache of Java 25 makes a start 8 % shorter. | **Won't do** now. (`notes/scaling-setup.md`) |
| MOD-I913 | Build | Demo and test databases ran `dataInit` each time (44 to 61 s). | **Fixed** in landing 58: `etc/db/dump.sh` loads a dump in 1 to 20 s, if it fits the data. (`notes/scaling-setup.md`) |
| MOD-I914 | Build | The same 28 MB esbuild jar is in seven webapps. | Open. (`notes/scaling-setup.md`) |
| MOD-I915 | uPortal-start | The portal image ran as root on a whole JDK, and its heap was limited to 512 MB. | **Fixed** in landing 58. It has a JRE 25 and runs as any user, also with a read-only root file system. The heap gets half of the container's memory. (uPortal-start `notes/container-images.md`) |
| MOD-I916 | uPortal-start | The demo image had no workflow that publishes it. | **Done** in landing 58: a workflow publishes it at the tag of a release, for amd64 and arm64. No release has used it yet. (uPortal-start `docs/developer/publish-demo-image.md`) |
| MOD-I917 | Persistence | After a portlet was published again while another request loaded it, its deletion could answer 500. The cache kept the old version of a preference row. | **Fixed** within one server: `PortletPreferenceImpl` uses `READ_WRITE`. (`notes/cache-races.md`) |
| MOD-I918 | Persistence | A page that loaded a portlet, a layout node, an account attribute or a PAGS group during a change could cache its old version, and the next change failed. A portlet cookie could keep its old value. | **Fixed** within one server: these eight entities use `READ_WRITE`. (`notes/cache-races.md`) |
| MOD-I919 | DB harness | uPortal-start's `5.17` baselines came from `master` as 5.17.10-SNAPSHOT with Hibernate 4.3.11, not from 5.17.9 (MOD-I72). They hid 34 indexes that duplicate another one and 11 `tinyint(1)` booleans that 5.17.9 has on MySQL and MariaDB, so the upgrade guide didn't name them. G-migrate and Migration equivalence use the real 5.17.9 and weren't affected. | **Fixed** in landing 60: baselines of 5.17.9 (run 52425107712) for the seven older servers, and none for the newer ones. The workflow `DB upgrade harness` is gone. Its API specs need 6.0. |
| MOD-I920 | Persistence | Since Hibernate 7.4 (landing 55), cached data without a version stayed out of the cache after a change: with `hibernate.cache.use_minimal_puts`, a load doesn't replace the lock that the change left until it is evicted or expires. In a nightly G-index run (52578637565) the statistics read the names of the people who signed in 7,684 times, 6.8 million rows. | **Fixed:** the setting is off, and Hibernate 7.4 then runs the same statements as 6.6 did. `LoginAggregationCacheTest` fails when it is on. (`docs/developer/internals/caching.md`) |
| MOD-I921 | Portlet administration | `PortletAdministrationHelper.getPortletApplications` sorted the portlet container's own lists, which all requests share. When two administrators opened the list of portlets for a new portlet together, one could get a 500 with a `ConcurrentModificationException`. | **Fixed:** it sorts copies. (`PortletAdministrationHelperTest`) |

## Open questions

| ID | Question | Status / proposed answer |
| --- | --- | --- |
| MOD-Q1 | Keep an external Tomcat, move to Spring Boot, or move to Jetty 12? | **Proposed:** keep an external Tomcat 11 for 6.0. Spring Boot 4 can come in *inside* the WAR (`SpringBootServletInitializer`, `@ImportResource` for the XML contexts, the Boot BOM), but Boot cannot host the portlet WARs, and embedded Tomcat with extra webapps is undocumented. Jetty 12.1 does support cross-context dispatch from ee11 into ee8 webapps (since 12.0.8). However, a context/classloader bug was only fixed on 2026-09-30, and Pluto passes container objects between contexts, which would need a javax↔jakarta adapter. Treat Jetty as a time-boxed spike, not the plan. |
| MOD-Q2 | Kotlin DSL / version catalog / convention plugins? | **Proposed:** order is Gradle 9 in Groovy → a `build-logic` included build with convention plugins plus `gradle/libs.versions.toml` (Renovate supports it) → configuration cache (Gradle 9's preferred mode) → Kotlin DSL file by file, last. Kotlin DSL has been the default since 8.2, but Groovy is not deprecated. There is no OpenRewrite recipe for Groovy→Kotlin. |
| MOD-Q3 | Local SSO in uPortal-start? | **Decided by MOD-D40:** local login by default, CAS 8 opt-in with `authMode=cas`. java-cas-client 4.x comes with P6/P7. |
| MOD-Q4 | Schema management after hbm2ddl? (**Superseded by MOD-D11** for the 5.17 → 6.0 path, while Flyway vs Liquibase is still open for changes *after* 6.0) | **Decided (project owner, 2026-10-11): use Flyway.** The owner prefers Apache-2.0 licensing. Flyway's open-source core is Apache-2.0, while Liquibase 5.0 moved to the FSL. Fresh installs get the schema from Hibernate 7 `SchemaManager`. Schema changes after 6.0 are Flyway versioned migrations, one SQL file per vendor, run on all vendors in CI. |
| MOD-Q5 | Portlets: transform or port the WARs, or replace them with web components / Soffit? | **Proposed:** follow Sakai's approach and keep Pluto in-tree on `jakarta.servlet`, with the `javax.portlet` 2.0 API rebuilt against `jakarta.servlet`. Fork Spring Portlet MVC for the 37 built-in portlets. Use build-time conversion of the bundled portlet WARs only *until they are replaced*. Over time, move content portlets to web components (Vue 2 is EOL, so Lit or Vue 3) and Soffit. The prototype will verify that the converted WARs run. |
| MOD-Q6 | Propose 6.0 as an RFC in `uPortal-Project/community` Discussions before opening the large PRs? | **Superseded by MOD-D36:** the decisions are ADRs, indexed in [`docs/developer/adr/README.md`](../adr/README.md). |
| MOD-Q7 | What scale defines "high traffic" for G-index (users, concurrent sessions, events per day, retention)? | **Answered:** large campus. About 100k users, 5k concurrent sessions, 5M raw events/day, 30 days of raw events kept, 2 years of aggregations. |
| MOD-Q8 | Can an adopter share anonymised production query statistics (`pg_stat_statements` or MySQL performance_schema digests)? | Asked |
| MOD-Q9 | Which open-source alternatives exist for the portlet container, Spring Portlet MVC and Web Flow's portlet support, and what could replace the uPortal parts that need them? | **Answered by MOD-D18 and MOD-D19** (ADR 0011, ADR 0012). Research: only Liferay maintains alternatives. Plutonium (Jakarta Portlet 4.0 container) and PortletMVC4Spring, which includes a `webflow` module, are both Apache-2.0. But they are milestones hosted outside Maven Central, and they have one maintainer. They target Spring 6.2 only and need Portlet 3/4 with `jakarta.portlet`, so every portlet would have to be rebuilt. Sakai maintains a copy of Pluto in its own tree. A community mirror (`sustain/portals-pluto-jakarta`, Dec 2025) shows little activity. Servlet-mode Spring Web Flow 4.0.x is maintained for Spring 7, and the flow XML can be reused. Plan, as decided in MOD-D18 and MOD-D19: the vendored Portlet MVC + Web Flow portlet integration classes (P3-1) stay only through the Spring 5.3 step (P4), with PortletMVC4Spring 5.3.4 as the reference for adapting them, and are deleted before the Jakarta switch (P6). 6.0 doesn't contain them. During P4 and P5 the 37 built-in portlets and 26 admin flows are replaced, each by Spring MVC + Thymeleaf pages or by REST + web components, and the `tests/ux/admin` specs check the same behaviour. Content moves to a native web-component channel, and Soffit becomes a pipeline component. Pluto stays as the container for the bundled portlet WARs and adopters' portlets until 7.0. The reference conversions are Groups Manager (Thymeleaf) and Favorites (web component). An earlier version of this answer kept the vendored classes in 6.0 and replaced the portlets in 6.x. ADR 0012 lists that as a rejected option. |
| MOD-Q10 | Should 6.0 offer Valkey/Redis as a cache provider, alongside local and embedded-cluster caching? | **Proposed:** yes, behind the JCache abstraction from P3-3 / P4-3. The supported profiles are (a) single node with Caffeine or Ehcache 3; (b) embedded cluster with Infinispan + JGroups invalidation, closest to today's Ehcache 2 + JGroups; (c) external Valkey/Redis through Redisson's JCache and Hibernate L2 support, with a local near-cache for hot regions (layout, permissions, groups, XSLT). Today Redis is used only for optional Spring Session storage (uPortal-session, Jedis), so (c) lets clustered sites run one Valkey for both sessions and caches. Before committing to (c): spike Redisson against Hibernate 7.4 (unverified, MOD-D12 research gap), Spring Session 4.x with Lettuce against Valkey 8, and latency against the 184 regions. CI runs a Valkey service container. **Refinement:** the interface is **Spring's Cache abstraction** (`@Cacheable`/`@CacheEvict`/`@CachePut`, `@Cacheable(sync=true)` in place of `SelfPopulatingCache`, and programmatic `CacheManager`/`Cache` for the rest), not raw JCache. Spring 4.3 already includes `CaffeineCacheManager` and `JCacheCacheManager`, so P3-3 can land before any Spring upgrade. Provider profiles map to Spring cache managers (Caffeine for local, JCache→Infinispan for embedded cluster, and Spring Data Redis `RedisCacheManager` or Redisson for Valkey). Hibernate L2 stays on Hibernate's own SPI (`hibernate-jcache`, or Infinispan's region factory) and shares the same underlying provider, so clustered profiles invalidate entities across nodes too. Spring's abstraction doesn't cover the following, so they need redesign. Ehcache 2 search-API uses become DB queries or indexes, the 29 `SpringCacheEventListenerFactory` listeners become explicit evictions or application events, and per-cache TTL and size limits move to provider config generated from one region list. |
| MOD-Q11 | How should background and scheduled jobs work in 6.0? | **Closed** in landing 40. Scheduled tasks run on Spring's `ThreadPoolTaskScheduler`, each with its own start delay. The tasks that one node runs at a time still use `IClusterLockService`. |
