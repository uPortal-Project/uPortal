# Architecture decision records

An architecture decision record (ADR) describes one decision that shapes uPortal: the problem,
the options that were compared, the option chosen, and what follows from it. uPortal writes ADRs
in the [MADR](https://adr.github.io/madr/) 4.0.0 format, one Markdown file per decision, so the
reasons for a change are kept in the repository next to the code that makes it.

An ADR goes in the pull request with the code for its decision, or in a pull request of its own when
the decision comes first. The maintainers can then accept or reject each decision separately.

## Adding an ADR

1. Copy [`adr-template.md`](adr-template.md) to `NNNN-title-with-dashes.md`, where `NNNN` is the
   next free number, padded to four digits. Numbers are never reused.
2. Fill in the sections. Delete the optional sections you don't need, and keep the YAML front
   matter at the top: `status`, `date`, `decision-makers`, `consulted` and `informed`.
3. Set `status: proposed` and `date` to the day of the decision.
4. Add a row for it to the index below.
5. Run `.github/scripts/vale.sh docs docs/developer/adr` and `npx remark -f docs/developer/adr`.
   Neither should report a finding.

Keep the ADR self-contained. Summarize the evidence (versions, measurements, test results) in the
ADR itself, and link to upstream documentation for the rest.

The front matter ends with a blank line before the closing `---`. This repository's remark
configuration doesn't parse front matter, and without the blank line remark reads the last
metadata line as a heading.

## Status values

| Status | Meaning |
| --- | --- |
| `proposed` | Written and open for review. Nothing is final yet. |
| `accepted` | The uPortal community agreed to it. Code follows it. |
| `rejected` | Reviewed and turned down. The file stays as a record. |
| `deprecated` | No longer applies, and nothing replaces it. |
| `superseded by ADR-NNNN` | A later ADR replaces it and links back to this one. |

Change an accepted ADR only to fix mistakes or update its status. A new decision gets a new ADR
that supersedes the old one.

## ADRs for uPortal 6.0

ADRs 0002 to 0018 record the decisions for uPortal 6.0. They start as `proposed` because the uPortal
community hasn't reviewed them. The code follows them already. Where a decision changed while it was
carried out, or a part of it is still open, the ADR says so.

## Index

| Number | Title | Status | Date |
| --- | --- | --- | --- |
| [0001](0001-record-architecture-decisions-with-madr.md) | Record architecture decisions with MADR | proposed | 2026-10-11 |
| [0002](0002-target-java-25-and-jakarta-ee-11-in-steps.md) | Target Java 25 and Jakarta EE 11 in 6.0, reached in tested steps | proposed | 2026-10-10 |
| [0003](0003-build-with-gradle-9-before-raising-the-bytecode-level.md) | Build with Gradle 9 before raising the bytecode level | proposed | 2026-10-10 |
| [0004](0004-deploy-uportal-as-a-war-on-an-external-tomcat-11.md) | Deploy uPortal as a WAR on an external Tomcat 11 | proposed | 2026-10-10 |
| [0005](0005-prefer-spring-approaches-and-spring-cache-api.md) | Prefer the Spring approach for every migration, and cache through Spring's Cache API | proposed | 2026-10-10 |
| [0006](0006-upgrade-hibernate-in-steps-with-the-schema-frozen.md) | Upgrade Hibernate in steps with the 5.17 schema frozen | proposed | 2026-10-10 |
| [0007](0007-replace-joda-time-with-java-time.md) | Replace Joda-Time with java.time | proposed | 2026-10-10 |
| [0008](0008-move-to-an-improved-6-0-schema-with-a-copy-tool.md) | Move to an improved 6.0 schema with a cross-vendor copy tool | proposed | 2026-10-10 |
| [0009](0009-run-on-current-database-servers-with-a-measured-index-set.md) | Run 6.0 on current database servers, with an index set measured under load | proposed | 2026-10-10 |
| [0010](0010-compare-each-step-with-5-17-on-each-database.md) | Compare each step with 5.17's output, on each supported database | proposed | 2026-10-10 |
| [0011](0011-keep-portlet-mvc-and-pluto-in-uportal-and-transform-portlet-wars.md) | Keep Spring Portlet MVC and Pluto in uPortal's source, and transform portlet WARs for Jakarta | proposed | 2026-10-10 |
| [0012](0012-replace-built-in-portlets-before-the-jakarta-switch.md) | Replace uPortal's built-in portlets with web components or Thymeleaf pages before the Jakarta switch | proposed | 2026-10-10 |
| [0013](0013-build-web-components-with-lit-vite-plus-vitest-and-xstate.md) | Build web components with Lit, Vite+ and Vitest, and model their state with XState | proposed | 2026-10-10 |
| [0014](0014-keep-bootstrap-and-target-bootstrap-6.md) | Keep Bootstrap as the theme framework and target Bootstrap 6 | proposed | 2026-10-10 |
| [0015](0015-draw-charts-with-apache-echarts.md) | Draw statistics charts with Apache ECharts | proposed | 2026-10-10 |
| [0016](0016-default-to-local-login-with-cas-as-an-option.md) | Make uPortal's local login the uPortal-start default, with CAS as an option | proposed | 2026-10-10 |
| [0017](0017-require-static-analysis-in-ci.md) | Require static analysis in CI, with a SpotBugs baseline and NullAway on null-marked code | proposed | 2026-10-10 |
| [0018](0018-check-commit-messages-and-prose-in-ci.md) | Check commit messages and 6.0 docs in CI, and keep history linear | proposed | 2026-10-10 |
| [0019](0019-read-user-attributes-with-uportals-own-interface.md) | Read user attributes with uPortal's own interface | proposed | 2026-12-31 |
