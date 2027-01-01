# Evidence for a security, privacy or accessibility review

This page is for the security, privacy and compliance staff of a university that runs uPortal, or
plans to. It says what evidence the project has, what the software covers, and what the university
has to show itself.

uPortal is open source software. The project doesn't run a portal for you, holds no
data of your users, and doesn't answer a questionnaire in your name. These pages give facts with
a source, so that you can answer your own auditors. They don't say that uPortal or your portal
complies with a law or a standard.

## What is here

| Page | What it gives you |
| --- | --- |
| [Topics](topics.md) | Facts and proof for nine topics, and the parts of NIST SP 800-171, the GLBA Safeguards Rule, FERPA, GDPR, SOC 2, HECVAT and WCAG that ask about them |
| [Personal data](personal-data.md) | Each table, cookie, cache and log with personal data, how long it stays, how to export and delete it, and what goes to other systems |
| [Secure setup](secure-setup.md) | The settings to check before production, with their defaults |

The [accessibility report of 2017](../VPAT-2.0.odt) is for uPortal 5.0 and WCAG 2.0. Don't use it
for uPortal 6. A newer report, a security policy and a list of components (SBOM) for each release don't
exist yet. These pages are proposals for the maintainers. None of them is in force:

* [A new accessibility report](vpat-plan.md)
* [A security policy](security-policy-proposal.md)
* [A list of components with each release](sbom-proposal.md)

## Who shows what

| Area | uPortal project | University |
| --- | --- | --- |
| Source code, tests, release notes | Yes | Your own changes, overlays and portlets |
| Sign-in | The code that accepts your sign-on service | The sign-on service, multi-factor sign-in, the life of an account |
| Permissions | The permission system and its tests | Who has which right, and your regular review of it |
| Encryption | The settings that exist | Certificates, TLS, encryption of the database, disks and backups |
| Logs | What the portal writes | Where logs go, who reads them, how long you keep them |
| Personal data | What is stored and where | Your purpose, legal basis, retention times and answers to requests |
| Vulnerabilities | Scans of the code and updates of libraries | Installing releases, scanning and testing your own servers |
| Backup and recovery | Which data to back up | The backup, the restore test and the recovery plan |
| Accessibility | Tests of the standard theme and pages | Your skin, your content and your portlets |

## Match a page to your release

1. Find your version in `WEB-INF/lib/uPortal-core-<version>.jar`, or in `/uPortal/api/session.json`
   when you are signed in.
2. Read these pages at the tag of that release. The pages on the main branch describe the next one.
3. Open the CI run of the tagged commit under Actions in the repository. GitHub deletes logs and
   files of old runs, so save what you need.
4. If you have an overlay, compare its files with the release. A replaced `web.xml`,
   `securityContext.xml` or `logback.xml` can change the facts here.

## How sure each fact is

The topics page marks each fact with one of these states.

| State | Meaning |
| --- | --- |
| Tested | Seen in a running portal, or checked by a test that CI runs |
| Read | Read in the code or a configuration file |
| Not verified | Nobody has checked it yet |
| To be checked | A test is planned |

The first version was checked in December 2026 on the code of 6.0 before its release, on HSQLDB,
with uPortal-start and its demo users. Paths that start with `uPortal-start` are in the
uPortal-start repository. All other paths are in this one.
