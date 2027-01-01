# Topics of a review, with facts and proof

Each topic has the facts, the proof, the state and who is responsible. The
[start page](README.md#how-sure-each-fact-is) explains the states. The last part lists what NIST SP
800-171, the GLBA Safeguards Rule, FERPA, GDPR, SOC 2, HECVAT and WCAG ask about each topic.

Short names in the proof column:

* `CI.yml` and `db-integration.yml` are workflows of this repository, under `.github/workflows`.
* `integration.yml` is a workflow of uPortal-start.
* `resources` is `uPortal-webapp/src/main/resources/properties`.

## Sign-in

| Fact | Proof | State |
| --- | --- | --- |
| uPortal accepts CAS, `REMOTE_USER` from a web server (used for SAML), LDAP and local accounts | [Authentication](../implement/authentication/README.md), `resources/security.properties` | Read. CAS and local sign-in are tested by `integration.yml` |
| Local passwords are stored with PBKDF2, HMAC-SHA-256, 600,000 iterations and a salt of 16 bytes. An older hash is replaced at the next sign-in | `StoredPasswordHashesTest`, `PasswordHashUpgradeTest` | Tested |
| A sign-in starts a new session with a new id | uPortal-start `tests/ux/smoke/sign-in-race.spec.ts` | Tested |
| A link to reset a password works for one hour. Known and unknown user names get the same answer | uPortal-start `tests/ux/smoke/forgot-password.spec.ts` and `reset-password.spec.ts` | Tested |
| A session ends after 30 minutes without use. An administrator can set another time for a group | Tomcat's `conf/web.xml`, `ClassicMaxInactiveStrategy` | Tested for the default, read for the group |
| uPortal has no multi-factor sign-in of its own. It comes from your sign-on service | `resources/security.properties` | Read |

**Responsible:** the university, for the sign-on service, multi-factor sign-in, password rules and limits on
attempts. The project, for the code that takes over the user.

## Access control

| Fact | Proof | State |
| --- | --- | --- |
| Rights are given to users or groups, for an activity and a target. Everything else is refused | `AnyUnblockedGrantPermissionPolicyTargetTest`, `AuthorizationImplCacheTest` | Tested |
| A changed right applies at once on the server that changed it, and on the others when the message arrives | `PermissionDecisionCacheRaceTest`, uPortal-start `tests/cluster` | Tested |
| Permissions Administration shows who has a right | uPortal-start `tests/ux/admin/permissions-manager.spec.ts` | Tested |
| `dataExport` writes all rights and group memberships as XML files, for a regular review | [Personal data](personal-data.md#give-a-user-their-data) | Read |
| An administrator with the permission `IMPERSONATE` can sign in as another user | `IdentitySwapperManagerImplTest` | Tested |
| A request that changes data needs a token against cross-site requests | `PortalCsrfSecurityRequestMatcherTest`, uPortal-start `tests/api/csrf.spec.ts` | Tested |

**Responsible:** the university, for who gets which right and for the review. The project, for the check itself.

## Encryption in transit and at rest

| Fact | Proof | State |
| --- | --- | --- |
| uPortal-start's Tomcat listens on plain HTTP. TLS comes from a proxy or a connector that you add | uPortal-start `etc/tomcat/conf/server.xml` | Read |
| The `Secure` flag of cookies and the HSTS header are off by default | [Secure setup](secure-setup.md#https-and-cookies) | Tested for cookies, read for HSTS |
| uPortal doesn't encrypt what it writes to the database, apart from the hash of local passwords | The entity classes in [Personal data](personal-data.md) | Read |
| Settings in property files can be encrypted | `PortalPropertySourcesPlaceholderConfigurer` | Read |
| Tokens for soffits are signed and encrypted. The ID token is signed | `IdTokenFactoryTest`, `JwtEncryptor` | ID token tested, encryption read |

**Responsible:** the university, for TLS, certificates, keys, and encryption of the database, disks and backups.

## Logging

| Fact | Proof | State |
| --- | --- | --- |
| Sign-ins and sign-outs are stored as events with the user name and the time, for about an hour, and then counted | [Personal data](personal-data.md#events-and-statistics) | Tested |
| `portal.log` has a line for a successful sign-in with a local account | `SimpleSecurityContext` | Tested |
| `portal.log` has a line when an administrator changes or deletes a local account | `UserAccountHelper` | Tested |
| `portal.log` has a line when an administrator signs in as another user and when they return, and when they change their own attributes with Attribute Swapper | `PortalPreAuthenticatedProcessingFilter`, `AttributeSwapper` | Tested |
| uPortal has no separate record of permission changes | `PermissionAssignments` | Tested |
| Tomcat's access log has the address, time, page and answer of each request | uPortal-start `etc/tomcat/conf/server.xml` | Tested |
| uPortal doesn't protect, collect or delete log files. It starts a new file each day | `uPortal-webapp/src/main/resources/logback.xml` | Read |

**Responsible:** the university, for collecting, protecting, reading and keeping logs. The project, for what is
written.

## Personal data

| Fact | Proof | State |
| --- | --- | --- |
| Each place with personal data is listed, with its time and setting | [Personal data](personal-data.md) | Tested or read, as the page says |
| The address of a user isn't stored in events by default | `org.apereo.portal.events.LoginEvent.captureUserIpAddresses` is `false` | Tested |
| A user's account, layout and profile can be exported | [Personal data](personal-data.md#give-a-user-their-data) | Tested |
| Deleting everything about a user takes more than one step | [Personal data](personal-data.md#delete-a-user) | Tested |

**Responsible:** the university, for the purpose and legal basis, retention, answers to requests, and contracts with
receivers of data. The project, for an exact list.

## Changes and releases

| Fact | Proof | State |
| --- | --- | --- |
| Each push to `master` and each pull request runs the unit tests on Linux with Java 21 and 25, and on Windows with Java 25 | `CI.yml`, [CI jobs](../developer/other/CI_JOBS.md) | Tested |
| SpotBugs with FindSecBugs fails CI on a new finding. Older findings are in a list in the repository | [Static analysis](../developer/other/STATIC_ANALYSIS.md), `config/spotbugs/baseline` | Tested |
| Browser tests run against a complete portal | `integration.yml` | Tested |
| Decisions and their reasons are written down | [Decision records](../developer/adr/README.md) | Read |
| Release files on Maven Central are signed with PGP | `build.gradle`, [release steps](../developer/other/RELEASE.md) | Read |
| What changes for a site is described | [Upgrading to 6.0](../UPGRADING-6.0.md) | Read |

**Responsible:** the project, for uPortal. The university, for its overlay, its tests and the approval of a new version.

## Vulnerabilities

| Fact | Proof | State |
| --- | --- | --- |
| Renovate proposes updates of libraries | `renovate.json` | Read |
| CI sends the list of libraries to GitHub, which can compare it with known vulnerabilities | `CI.yml`, job `Submit dependency graph` | Read |
| Workflow files are checked by zizmor | `.github/workflows/workflow-lint.yml` | Read |
| There is no security policy yet | No `SECURITY.md` in the repository | Read |
| There is no list of components (SBOM) with a release yet | [Release steps](../developer/other/RELEASE.md) | Read |
| No independent penetration test of uPortal 6 is known to this page | | Not verified |

**Responsible:** the project, for updates and fixes in uPortal. The university installs them, updates the operating
system, Java, Tomcat and the database, and runs its own scans and penetration tests.

## Backup and recovery

| Fact | Proof | State |
| --- | --- | --- |
| Data to back up: the database, `portal.home` with the settings, and your overlay | [Secure setup](secure-setup.md) | Read |
| uPortal has no backup function. `dataExport` isn't one, because it leaves out ratings, lists, events and portlet tables | [Personal data](personal-data.md#give-a-user-their-data) | Tested |
| Copying a 5.17 database into a new server is tested, with a check of every table | uPortal-start `integration.yml`, jobs `G-migrate`, and `.github/workflows/db-migrate.yml` | Read |
| With two servers, a change on one shows on the other, and jobs go on when one of them is killed | uPortal-start `tests/cluster`, `docs/cluster-tests.md` | Read |
| `/uPortal/health-check` answers when the portal works | uPortal-start `docker/Dockerfile` | Tested |

**Responsible:** the university. It makes the backups and tests a restore. It also sets the time to recover.

## Accessibility

| Fact | Proof | State |
| --- | --- | --- |
| axe-core checks 32 pages against its rules for WCAG 2.1 A and AA, in the nightly set of `integration.yml` | uPortal-start `tests/a11y/key-pages.a11y.ts` | Tested |
| Known violations on those pages are in a list. All are in a content menu and the Calendar portlet | uPortal-start `tests/a11y/baseline.ts` | Tested |
| Each web component is checked against the axe-core rules for WCAG 2.2 A and AA | `uPortal-webcomponents/src/test-support/axe.ts` | Read |
| The only report is of 2017, for uPortal 5.0 and WCAG 2.0 | [VPAT 2.0](../VPAT-2.0.odt) | Read |

**Responsible:** the project, for the standard theme and pages. The university, for its skin, content and portlets.

## Framework references

The numbers below come from the published text, read in December 2026. They show where a topic comes
up. Whether your portal meets a rule is for you and your auditors to decide.

* **NIST SP 800-171** is [revision 3](https://csrc.nist.gov/pubs/sp/800/171/r3/final) of May 2024. Revision 2
  was not read for this page and has other numbers. Check which one your contract or guidance asks for.
* **GLBA** is the Safeguards Rule, [16 CFR 314.4](https://www.ecfr.gov/current/title-16/chapter-I/subchapter-C/part-314/section-314.4), as
  published in December 2026.
* **FERPA** is [34 CFR part 99](https://www.ecfr.gov/current/title-34/subtitle-A/part-99), as published in
  December 2026.
* **GDPR** is [Regulation (EU) 2016/679](https://eur-lex.europa.eu/eli/reg/2016/679/oj). Only the
  titles of the articles were checked, in search results of EUR-Lex.

| Topic | NIST SP 800-171 r3 | GLBA 314.4 | FERPA | GDPR | SOC 2 | HECVAT 4 |
| --- | --- | --- | --- | --- | --- | --- |
| Sign-in | 03.01.08, 03.01.11, 03.05.01, 03.05.03, 03.05.07, 03.05.12 | (c)(1)(i), (c)(5) | 99.31(a)(1)(ii) | Article 32 | Not verified | Not verified |
| Access control | 03.01.01, 03.01.02, 03.01.05 | (c)(1) | 99.31(a)(1)(ii) | Articles 25, 32 | Not verified | Not verified |
| Encryption | 03.08.09, 03.13.08, 03.13.10, 03.13.11 | (c)(3) | | Article 32 | Not verified | Not verified |
| Logging | 03.03.01, 03.03.02, 03.03.03, 03.03.05, 03.03.08 | (c)(8) | 99.32 | Articles 32, 33 | Not verified | Not verified |
| Personal data | 03.08.03 | (c)(6) | 99.10, 99.20, 99.30, 99.31 | Articles 15, 16, 17, 20, 28, 30, 35 | Not verified | Not verified |
| Changes and releases | 03.04.02, 03.04.03, 03.04.04, 03.16.01 | (c)(4), (c)(7) | | Article 25 | Not verified | Not verified |
| Vulnerabilities | 03.04.10, 03.11.02, 03.14.01, 03.16.02, 03.17.03 | (d)(2) | | Article 32 | Not verified | Not verified |
| Backup and recovery | 03.08.09 | (h) | | Article 32 | Not verified | Not verified |
| Accessibility | | | | | Not verified | Not verified |

FERPA 99.32 is about a record of requests and disclosures. uPortal has no function that keeps such a
record. What it does store is in [Personal data](personal-data.md).

**WCAG** covers accessibility only. The page tests use the rules for WCAG 2.1, and
the component tests those for [WCAG 2.2](https://www.w3.org/TR/WCAG22/).

**SOC 2** uses the [2017 Trust Services Criteria](https://www.aicpa-cima.com/resources/download/2017-trust-services-criteria-with-revised-points-of-focus-2022)
of the AICPA. A free account is needed to read them, so their numbers are not verified and not listed here. By
category, all topics but accessibility touch Security. Backup and recovery touches Availability. Encryption touches
Confidentiality, and personal data touches Privacy. A SOC 2 report is about an organization that
runs a service. The uPortal project doesn't run one.

**HECVAT** is a workbook of [EDUCAUSE](https://www.educause.edu/higher-education-community-vendor-assessment-toolkit).
Version 4 couldn't be read for this page, so its question numbers are not verified and not listed. Get the
workbook from EDUCAUSE and use the nine topics to find the facts for an answer. It has questions
about accessibility, which ask among other things for a recent VPAT.
