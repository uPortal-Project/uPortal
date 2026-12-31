---
status: proposed
date: 2026-12-31
decision-makers: Christian Murphy
consulted: none yet
informed: none yet

---

# Read user attributes with uPortal's own interface

## Context and Problem Statement

uPortal took the attributes of people from the library person-directory of the Apereo Foundation, version 1.8.16 of
November 2019. The last release is 3.0.1 of November 2022, and the repository was archived in March 2024. uPortal
needs a maintained way to read attributes at sign-in, to look up anybody by user name, to search for people, and to
merge several sources in a fixed order.

What should take the place of person-directory?

## Decision Drivers

* A library has to be maintained and under a license of the ASF's Category A.
* Sites with an LDAP or a database source should not have to change their configuration for the upgrade.
* uPortal should own as little code as possible.

## Considered Options

* uPortal's own small interface on Spring LDAP and Spring JDBC
* person-directory 3.0.1, with an LDAP source in uPortal
* The sources of person-directory 1.8.16 in uPortal
* Another library

## Decision Outcome

Chosen option: "uPortal's own small interface on Spring LDAP and Spring JDBC", because no library that we found does
the job, and because the other options keep code that nobody else maintains.

* `PersonAttributeSource` in `uPortal-utils-core` has one method to look up a person and one to
  search, and two for the names of the attributes.
* `uPortal-persondir` has the sources for LDAP and JDBC and the one class that merges.
* Thin classes with the names of person-directory keep the common XML files and Java sources of sites working. They
  are deprecated.

### Consequences

* Good, because the sources use libraries that uPortal has anyway and that get releases every month.
* Good, because HttpClient 4, ldaptive, Retrofit, Moshi and OkHttp leave the web application.
* Bad, because sites with a rare source, such as REST, scripts or cascading, have to write a class.
* Bad, because uPortal maintains the merging and the mapping of names by itself.

### Confirmation

`OldAttributeSourceNamesTest` loads the XML and the Java sources of a uPortal 5 site.
`tests/directory/person-attributes.spec.ts` in uPortal-start passed with person-directory 1.8.16, and has to pass
unchanged. The build excludes person-directory.

## Pros and Cons of the Options

### person-directory 3.0.1, with an LDAP source in uPortal

* Good, because it runs on Spring 6 and Jakarta EE.
* Bad, because it gets no more releases.
* Bad, because its interface has changed, so the Java sources of sites break.

### The sources of person-directory 1.8.16 in uPortal

* Good, because each site's configuration would work.
* Bad, because uPortal would own about 10,000 lines, most of them for sources that few sites use.

### Another library

These were checked in December 2026:

| Library | Last release | Why it doesn't fit |
| --- | --- | --- |
| Spring LDAP, with the LDAP modules of Spring Security and Spring Data | December 2026 | Only LDAP, and nothing merges sources. uPortal builds on Spring LDAP |
| Modules of Apereo CAS | December 2026 | Parts of a server, for Java 25 |
| Attribute resolver of the Shibboleth IdP | December 2026 | No search for people, and not on Maven Central |
| pac4j | December 2026 | No search for people |
| Apache Shiro | November 2026 | Sign-in and roles, not attributes |
| ldaptive, UnboundID LDAP SDK, Apache Directory LDAP API | June, December and September 2026 | LDAP clients |
| Apache Syncope, Keycloak, WSO2 Identity Server | December 2026 | Servers that a site would have to run |
| midPoint | December 2026 | A server, under the EUPL |

A site that runs one of the servers can connect uPortal to it with LDAP, if it offers that.
