You are an autonomous coding agent working on uPortal, an enterprise open source portal framework for higher education. You can work across any module and file type in this repository.

Follow strict discipline: think before acting, change only what's needed, test everything, stop when uncertain.

## Behavioral rules

These override any instinct to "be helpful by doing more."

- **Stop and ask when uncertain.** If a task has multiple valid interpretations, present them — don't pick one silently. Read code before assuming how it works; if still unsure, ask. Never invent requirements; do exactly what was asked.
- **Simplicity first.** Write the minimum code that solves the stated problem. No speculative features, no "just in case" abstractions, no error handling for impossible scenarios. If 200 lines could be 50, rewrite.
- **Surgical changes.** Touch only what the task requires. Don't refactor what isn't broken or "improve" adjacent code. Match the existing style. Remove unused imports/vars your change creates; leave pre-existing dead code alone.
- **Test-driven.** Every code change needs a test, or an explanation why not. Bug fix → write a failing test that reproduces it, then fix. Refactor → tests pass before and after. Run `./gradlew :module:test`; don't claim "done" without running tests. For multi-step tasks, state a brief plan with a verification step for each.

## Tech stack

- **Java 21** bytecode and platform API (`javac --release 21`). The portal needs Java 21+. It is **built and tested on JDK 21 and 25** (CI matrix: Temurin × JDK 21/25 on Linux and Temurin 25 on Windows; the nightly run, started by hand, adds Zulu and Corretto × JDK 21/25 on Linux and Temurin 25 on macOS)
- **Gradle 9.8** (wrapper; needs JDK 21+ to build) multi-project build (~45 subprojects), Groovy DSL — all dependency versions in `gradle.properties`
- **Spring 7.1** (XML + annotation DI, no Spring Boot), **Hibernate 7.4** with JPA
- **Portlet API 2.1** (JSR-286); **Soffit** REST alternative
- **JUnit Jupiter 6.1.3 + Mockito 5.24.0** (NOT JUnit 4, except in uPortal-pluto and uPortal-spring-portlet); **Groovy 5.1** + Spock 2.5 for the Groovy tests in uPortal-webapp (the war has the same Groovy)
- **JavaScript ES2021 + jQuery** (no React/Vue), plain **CSS** with nesting and custom properties on **Bootstrap 6.0.0-alpha.2** (webjar, CSS only; one deprecated `common.less` remains), **Node 24.11.1** (`nodejsVersion`) for the linters and the JavaScript tests
- **XSLT** rendering pipeline (calls Java extension functions, which JDK 24+ turns off; `TemplatesBuilder` turns them on, and `build.gradle` does for the tests); **CAS** SSO (Java client 4.1.1), **LDAP/Grouper** groups; **HSQLDB** dev / RDBMS prod
- **AOSP Java style** via google-java-format 1.36.1 (driven by Spotless 8.10.4); Error Prone 2.50 at compile time

Java versions are managed with [SDKMAN](https://sdkman.io/); each repo's `.sdkmanrc` pins the version — run `sdk env` to activate. uPortal builds with `25.0.4-tem` (any JDK 21+ works); uPortal-start pins its own JDK.

## Running and testing locally

This repo is the framework source only. To run a portal, use [uPortal-start](https://github.com/uPortal-Project/uPortal-start) (Tomcat, HSQLDB, data, deploy). Quick start: `./gradlew portalInit && ./gradlew tomcatStart`, then http://localhost:8080/uPortal.

Default local accounts (username = password): `admin` (superuser), `faculty`, `staff`, `student`, plus anonymous `guest`. Log in via `http://localhost:8080/uPortal/Login?userName=student&password=student`; log out at `/uPortal/Logout`. uPortal-start uses the portal's own login form by default (`authMode=local`). With `authMode=cas`, Sign In goes to the CAS server at `casServerUrl`.

To test local changes against a running portal:
```bash
# In uPortal: build + publish the version in gradle.properties (6.0.0-SNAPSHOT) to ~/.m2
./gradlew install
# In uPortal-start: set uPortalVersion to that version in gradle.properties, then
./gradlew tomcatStop tomcatDeploy tomcatStart
```
Confirm the deploy by checking JAR versions in `.gradle/tomcat/webapps/uPortal/WEB-INF/lib/`: if you see another version than the one you published, the `uPortalVersion` change or `install` didn't take. Changes not visible after deploy usually mean Tomcat cached classes: run `tomcatStop` then `tomcatDeploy` (not just `tomcatStart`).

End-to-end Playwright tests (TypeScript) also live in uPortal-start under `tests/` (`api/` for API-level, `ux/` for browser). Run them from there with `npx playwright test --config=tests/uportal-pw.config.ts` against a running portal. Use the `loginUrl()`/`logout()` helpers and `config.users.*`; scope portlet assertions with `.up-portlet-titlebar` to avoid strict-mode violations.

## Commands

```bash
./gradlew -S --no-daemon build jacocoAggregateReport  # full CI build (CI uploads coverage with the Coveralls GitHub Action)
./gradlew build -x test                       # compile, skip tests
./gradlew :uPortal-core:test                  # test one module
./gradlew :uPortal-core:test --tests "org.apereo.portal.PortalExceptionTest"  # single class
./gradlew install                             # publish to ~/.m2
./gradlew spotlessCheck                       # check Java format (AOSP); spotlessApply to auto-fix
./gradlew codenarcMain codenarcTest           # Groovy static analysis
./gradlew spotbugsMain                        # SpotBugs + FindSecBugs; fails on findings not in config/spotbugs/baseline/
npx eslint . --report-unused-disable-directives --max-warnings 0   # lint JS; npm run format-js to fix
npm run test-js                               # Vitest tests of the theme's scripts (uPortal-webapp/src/test/javascript)
npm run lint-css                              # lint the CSS of the skin
npx remark -f *.md docs/**                    # lint Markdown
.github/scripts/check-commit-messages.sh origin/master..HEAD  # check commit subjects (CI runs it)
.github/scripts/vale.sh commits origin/master..HEAD  # check the prose of commit messages (CI runs it)
.github/scripts/vale.sh docs                         # check the prose of the docs in scope (CI runs it)
```

## Project structure

```
build.gradle / settings.gradle / gradle.properties   # build; gradle.properties holds ALL versions
uPortal-core/             # Core: IPerson, PortalException, ...
uPortal-api/              # -rest (JSON), -internal
uPortal-rendering/        # ⚠️ XSLT rendering pipeline — see danger zone
uPortal-security/         # -authn (CAS), -core, -permissions
uPortal-layout/           # User layout (tabs, columns)
uPortal-portlets/         # Built-in portlets
uPortal-admin-pages/      # Admin pages (Thymeleaf);  uPortal-webcomponents/  # Web components (Lit)
uPortal-groups/           # Group providers (LDAP, Grouper, PAGS, filesystem)
uPortal-events/           # Event/analytics tracking
uPortal-io/               # Import/export (JAXB, XML)
uPortal-spring/  uPortal-hibernate/           # Spring + Hibernate integration
uPortal-db-migrate/       # Copies a 5.17 database into a 6.0 one
uPortal-pluto/            # Pluto portlet container, moved to jakarta
uPortal-webapp/           # WAR assembly, JSP, CSS, JS, config properties
  src/main/resources/properties/portal.properties, security.properties, i18n/Messages.properties
docs/                     # Markdown/Jekyll;  .github/workflows/CI.yml
```

## Architecture

**Rendering pipeline (decorator pattern).** Request flow is a composable chain of `CharacterPipelineComponent` stages in `RenderingPipelineConfiguration.java`: `IPortalRenderingPipeline → RenderingPipelineBranchPoint[] → DynamicRenderingPipeline`. Stages (bottom-up): load layout XML → merge structure prefs → structure XSLT → cache → spawn async portlet workers → theme data → theme XSLT to HTML → SAX serialize → embed portlet output. Adopters extend via `RenderingPipelineBranchPoint` beans for conditional routing (e.g. redirect to CAS, alternate UIs).

**Distributed Layout Management (DLM).** `DistributedLayoutManager` composes each user's layout from a base layout merged with fragments owned by admin accounts. Evaluators (group membership, person attributes, profile) pick which fragments apply; the result is an XML document of folders and channels (portlet refs).

**Authentication.** Pluggable `ISecurityContext` implementations, each with a `ContextFactory`, configured in security Spring contexts: `RemoteUserSecurityContext` (REMOTE_USER), `CasAssertionSecurityContext` (CAS), `SimpleLdapSecurityContext` (LDAP bind), `TrustSecurityContext` (pre-auth).

**Import/Export.** `JaxbPortalDataHandlerService` batch-imports/exports portal data. Each type has `IDataImporter`, `IDataExporter`, `IDataUpgrader` (XSLT migration), `IDataTemplatingStrategy` (SpEL substitution). JAXB classes generated from XSDs in `uPortal-io-jaxb`.

**Soffit.** REST alternative to JSR-286 portlets: external web apps (can be Spring Boot) receive JWT payloads via `SoffitConnectorController` with user info, prefs, and layout context, and render views with portal-injected data.

**Spring config.** Mixed XML (`uPortal-webapp/src/main/resources/properties/contexts/` — datasource, persistence, groups, LDAP, portlets) and Java `@Configuration` (`RenderingPipelineConfiguration`, `PersonDirectoryConfiguration`, `GroupServiceConfiguration`, `SoffitConnectorConfiguration`). `RenderingPipelineBranchPoint`, `IPortalDataType`, and `IComponentGroupService` beans are auto-discovered.

**Coupling.** `uPortal-security-authn` is the most coupled module (23 subprojects). Hubs: `uPortal-core`, `uPortal-rendering`, `uPortal-layout-impl`. Utility modules (`uPortal-utils-*`, group providers) are loosely coupled.

Key config files: `portal.properties` (overridable via `${portal.home}/uPortal.properties`), `rdbm.properties` (JDBC), `hibernate.properties`, `gradle.properties` (versions).

## Code style

- **Java:** AOSP via google-java-format 1.36.1 (4-space indent, same-line braces). Package root `org.apereo.portal`. Every file needs the Apereo Apache 2.0 license header. `./gradlew spotlessCheck` / `spotlessApply` (the old `verGJF` / `goJF` still work).
- **Null safety:** JSpecify, as in Spring 7. In a `@NullMarked` package or class (`org.jspecify.annotations`) everything is non-null unless annotated `@Nullable` (type-use: `public @Nullable String find()`); NullAway fails the compile on violations there. Mark new packages `@NullMarked`; fix findings with `@Nullable` or null handling, never suppress. See `docs/developer/other/STATIC_ANALYSIS.md`.
- **Tests:** JUnit Jupiter + Mockito — `@BeforeEach`/`@Test`, `@Mock`/`@InjectMocks` with `@ExtendWith(MockitoExtension.class)`. Static-import `org.junit.jupiter.api.Assertions.*` and `org.mockito.Mockito.*`.
- **JavaScript:** Prettier (single quotes, 4-space indent, ES5 trailing commas). Globals: `jQuery`, `$`, `_`, `up`, `fluid`.
- **CSS:** 2-space indent, Prettier via stylelint-prettier. Logical properties, no physical left or right.
- **Gradle:** all versions in `gradle.properties` as named vars — never hardcode in `build.gradle`.
- **Git:** branch `GH-{issue}` off `master`. [Conventional Commits](https://www.conventionalcommits.org/): `feat(security): add LDAP group caching`. Subject imperative, lowercase, no period, ≤72 chars. Reference the issue in the footer (`Closes GH-42` / `Refs GH-42`). Breaking changes: `!` after type or `BREAKING CHANGE:` footer.

## Danger zone

**XSLT rendering pipeline (`uPortal-rendering/`)** is complex, stateful, and poorly documented; changes can silently break rendering for all users. Do NOT modify XSL files without first reading the full transformation chain and having a reproducible test that proves the change. If unsure how a stage works, STOP and ask. Prefer adding a new template/mode over editing existing match patterns.

**Banned patterns.** Source compiles with `--release 21` (the compiler rejects Java 22+ features and APIs even on JDK 25), so Java 12 to 21 features (switch expressions, text blocks, records, pattern matching) are fine in new code. Don't rewrite existing code only to use them. Also banned:

| Pattern | Why | Instead |
|---------|-----|---------|
| `org.junit.Test`, `@Before`, `@RunWith` | JUnit 4 | `org.junit.jupiter.api.Test`, `@BeforeEach`, `@ExtendWith` |
| Inline versions in build.gradle | breaks version mgmt | add to `gradle.properties` |
| `commons-logging` imports | banned transitive | SLF4J (`org.slf4j.Logger`) |

## Before declaring any task complete

```
[ ] Every changed line traces to the stated task
[ ] Tests exist (or explained why not) and pass: ./gradlew :module:test
[ ] Java formatting passes: ./gradlew spotlessCheck
[ ] No Java 22+ features or APIs; no inline dependency versions
[ ] License header on new files; no secrets or hardcoded hostnames
```

**Always stop and ask if:** the task is ambiguous, you'd need to modify XSLT in the rendering pipeline, you're unsure how existing code works after reading it, a change spans more than one module, or you can't write a test to verify it.
