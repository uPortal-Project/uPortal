# Spring Framework 7.1 and Spring Security 7.2

Branch `build/spring-7` in uPortal and uPortal-start, from `feat/uportal-6` at `6a0b416977` (uPortal)
and `a570f5e5b` (uPortal-start). Hibernate stays on 6.6.59 here and moves to 7.4 in a step of its own.

Sources, read on 2026-12-26: the release notes of Spring Framework
[7.0](https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes) and
[7.1](https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.1-Release-Notes),
Spring Security's [preparation guide](https://docs.spring.io/spring-security/reference/6.5/migration-7/)
and [migration guide](https://docs.spring.io/spring-security/reference/7.0/migration/), the notes of
the other Spring projects below, and the sources of the releases where the notes say nothing.

## Versions

| Library | Before | After |
| --- | --- | --- |
| Spring Framework | 6.2.19 | 7.1.1 |
| Spring Security | 6.5.11 | 7.2.1 |
| Spring Session | 3.5.7 | 4.2.0 |
| Spring Data Redis | 3.5.13 | 4.2.1 |
| Lettuce | 6.6.0 | 7.8.0 |
| Spring LDAP | 3.3.8 | 4.2.1 |
| Spring Web Flow | 3.0.2 | 4.0.3 |
| Micrometer | 1.15.12 | 1.18.1 |
| Jakarta Persistence API | 3.1.0 | 3.2.0 |

This is the set that Spring Boot 4.2.1 tests together, plus Web Flow, which Boot doesn't manage. All
are Apache-2.0 releases of the libraries uPortal has already (the persistence API is EPL-2.0 or
EDL-1.0, as before).

ADR 0002 says Spring 7.0. This step takes 7.1, because open-source support for 7.0 and for Spring
Security 7.1 ends on 2027-07-31, and for 7.1 and Spring Security 7.2 on 2027-12-31. Spring Security
7.0 ends on 2026-12-31. Support for Spring 6.2 ended on 2026-06-30.

## What blocks

Nothing found so far. Each library that was in doubt:

| Library | Result |
| --- | --- |
| Spring Web Flow | 4.0.3 is built on Spring 7.0.12. It compiles and its tests in uPortal pass on 7.1.1 |
| Spring Portlet MVC | uPortal's own copy compiles without a change |
| Pluto | the copy in uPortal uses only `spring-core`, `spring-beans`, `spring-context` and `spring-web`, and compiles without a change |
| CAS client | 4.1.1 has no Spring dependency in the part uPortal uses. Spring Security 7.2 is built against the same version |
| Ehcache | gone already. The caches are Caffeine behind Spring's cache API |
| Spring Session with Redis | 4.2.0 |
| person-directory, Cernunnos | run on Spring 7.1 in the earlier spike (`jakarta-library-spikes.md`) |
| Thymeleaf | `thymeleaf-spring6` 3.1.7 is what Spring Boot 4.2 pairs with Spring 7. There is no `spring7` module |
| Hibernate 6.6 | outside of what Spring 7.1 supports (7.1 to 7.4). It works with the change to the entity manager factory below. The Hibernate 7.4 step ends this |

## What Spring 7 removed or changed, and uPortal

| Change | uPortal |
| --- | --- |
| `javax.annotation` and `javax.inject` | not used since the Jakarta step |
| `spring-jcl` is gone, `commons-logging` 1.3 is back | the build leaves out `commons-logging`, and `jcl-over-slf4j` answers for it, as before |
| Suffix and trailing slash matching | not used. `TrailingSlashConfiguration` (`UrlHandlerFilter`) keeps the addresses under `/api` that end in a slash (owner's decision), and `TrailingSlashConfigurationTest` guards it |
| `AntPathMatcher` and `UrlPathHelper` for request mapping are deprecated | the servlets have used `PathPattern` since 6.0. The classes themselves stay, and three uPortal classes call them directly |
| `HandlerMappingIntrospector` is gone (7.1) | not used |
| `HttpHeaders` is no `Map` | the copy of Portlet MVC has a case for it already |
| Jackson 3 is the default | Jackson 3 isn't in the WAR, and Spring falls back to Jackson 2. See "Later" |
| JAXB converters are not registered for servers (7.1) | no controller returns a JAXB class |
| `ListenableFuture`, `Theme`, OkHttp 3, `orm.hibernate5`, webjars-locator | not used |
| JSR-305 to JSpecify | uPortal uses JSpecify. NullAway finds nothing new. SpotBugs found 3 places that Spring's annotations say can be null, in 2 classes |
| On Java 24 and later Spring reads classes with the JDK's own class reader, which gives an interface the superclass `Object` and takes an anonymous class for an independent one | the portal's beans are the same. Its 29 component scans, with their filters by annotation, by type and by name, find the same classes with both readers on JDK 25. A test that scans for every class now also gets a JSP tag it can't load, and skips it |
| Spring MVC no longer passes on the flush of a message converter | Tomcat now sees the whole length of a short JSON answer and doesn't compress it below 1024 bytes. The HTTP replay shows this for `/health-check` only, with the same body. It is listed as intended |
| Forms bind at most 5 levels deep (400 above that) | no uPortal form is that deep. Portlet forms have a limit of 100 |
| SpEL stops after 10,000 operations | uPortal's expressions are single property reads and short templates |
| JUnit 4 support is deprecated | 66 test classes. See "Later" |
| `<mvc:annotation-driven>` is deprecated, without a plan to remove it | 4 contexts. See "Later" |
| `RestTemplate` is deprecated, to be removed in 8.0 | the TinCan provider. See "Later" |

## What Spring Security 7 removed or changed, and uPortal

| Change | uPortal |
| --- | --- |
| Schemas older than 7 are refused | the contexts use the schema without a version |
| `request-matcher` has no `mvc` or `ant`, and the default is `path` | not set. The one pattern is `**`, which matches every request |
| `use-authorization-manager`, `security-context-explicit-save` and the other settings from the 6.x preparation | still there, and now the defaults |
| `AccessDecisionManager` and `global-method-security` moved to `spring-security-access` | not used since the preparation for version 6 |
| `MvcRequestMatcher`, `AntPathRequestMatcher` | not used. The CSRF rule has regular expressions |
| An empty password never matches | see below |
| The redirect to `/login` has a relative address (`favorRelativeUris` of `LoginUrlAuthenticationEntryPoint` is now on) | taken over. It leads to the same page and doesn't depend on what the portal knows of a proxy in front of it. `SecurityFilterChainTest` checks it |
| `AbstractPreAuthenticatedProcessingFilter` can merge authorities of an earlier sign-in | off unless `mfaEnabled` is set, and uPortal doesn't set it |
| `X-XSS-Protection` | stays `1; mode=block` (owner's decision). `securityContext.xml` sets it |
| Serialized sessions | sessions in Redis or on Tomcat's disk from before the upgrade are lost, as at each major version |

`sendRedirect` with a status or a buffer flag (Servlet 6.1) still goes past the response wrappers of
Spring Session 4.2.0 and Spring Security 7.2.1, which override `sendRedirect(String)` only. MOD-I805
isn't solved by this step, and uPortal's code keeps to the old form.

## Empty passwords

The portal's password service puts Spring Security's `DelegatingPasswordEncoder` in front of its own
encoder for the hashes of uPortal 5 (`(MD5)` and `(SHA256)`). In version 7 the delegating encoder
returns false for an empty password before it asks any encoder. An account whose hash was made from an
empty password could sign in with 6.5, and can't with 7. The portal now has this rule itself, for
both kinds of hash. uPortal's forms never stored such a hash. All other passwords and formats work as
before: `StoredPasswordHashesTest` checks hashes that jasypt made.

## Until Hibernate 7.4

The code compiles against Jakarta Persistence 3.2, and Hibernate 6.6 has the methods of 3.1. A call of a
method that is new in 3.2 compiles and fails at runtime with an `AbstractMethodError`. No code of
uPortal makes such a call, and new code must not before Hibernate 7.4:

* `EntityManager`: `find` with a `FindOption` or an entity graph, `lock` with a `LockOption`, `refresh`
  with a `RefreshOption`, `runWithConnection`, `callWithConnection`, and `createQuery` with a
  `TypedQueryReference` or a `CriteriaSelect`
* `EntityManagerFactory`: `runInTransaction`, `callInTransaction`, `getTransactionType`,
  `getNamedQueries` and `getNamedEntityGraphs`
* `setTimeout(Integer)` of `EntityTransaction` and `TypedQuery`
* `CriteriaBuilder`: `extract`, the set operations such as `union`, `asc` and `desc` with `Nulls`, and
  `and`, `or` and `concat` with a list

## Steps

Clean-ups that pass on Spring 6.2:

1. Refuse an empty password in the portal.
2. Give the entity manager factory the interface of Jakarta Persistence only. Hibernate 6.6's
   `SessionFactory` and Jakarta Persistence 3.2 both have `getSchemaManager`, with different
   types, so no proxy can have both interfaces.
3. Replace the deprecated `PropertyPlaceholderConfigurer` in a test.
4. Take `UserLayoutHelperImpl` off `JdbcDaoSupport`, which 7.1 marks for removal.
5. Read the principal once in `SoffitApiAuthenticationManager` (SpotBugs on 7.2).

Then the switch, in one commit, because the versions depend on each other: `gradle.properties`,
commons-pool2 on the compile classpath of the SmartLDAP module, the check of the WAR's Spring jars and
the upgrade guide. `DigestPasswordEncoder` extends the base class that Spring Security 7 has for
encoders, which answers for null and empty passwords.

## Evidence

* All JVM tests on Spring 7.1.1 with JDK 21, on a local machine: 5219 tests, none failed. That run was
  before the last change to `DigestPasswordEncoder` and `SoffitApiAuthenticationManager`. The tests and
  SpotBugs of their modules passed again after it.
* uPortal CI on JDK 21 and 25: run 51908018068 passed on `4eeb66078`. The run before it (51902954383)
  failed on JDK 25, in the one test that scans for every class (see the table above).
* Database integration (uPortal): run 51903022421 passed on `fdc6c2773`.
* uPortal-start CI: run 51908374053 passed on `dee0136d3`.
* HTTP replay against 5.17: run 51908421243 passed on `dee0136d3` with uPortal `4eeb66078`. The run
  before it (51903024426) found the health check's missing gzip and nothing else in 2387 requests.
* Integration, the nightly set, on `ec01782cc` with uPortal `fdc6c2773`: run 51903026702 passed at the
  second attempt. In the first, 68 jobs passed and one failed on a flaky test. It passed when it ran
  again.
* Without clean-up 2, every test that starts an entity manager factory fails on 7.1.1.
* The empty password tests fail without clean-up 1.

## Later

* Jackson 3, with the stored JSON unchanged (MOD-I31). Spring 7.1.1 still finds Jackson 2 by itself.
  The notes of 7.0 planned to remove it in 7.2, so this comes before that upgrade.
* `@EnableWebMvc` or `WebMvcConfigurer` classes in place of `<mvc:annotation-driven>`.
* `RestClient` in the TinCan provider. With Jackson 3 done too, uPortal uses nothing that Spring 7.1
  marks for removal.
* The JUnit 4 runner, with the move of the tests to JUnit 5 or later.

## Proposed LOG rows

* `MOD-I?` (versions): the step takes Spring Framework 7.1.1 and Spring Security 7.2.1 in place of
  ADR 0002's 7.0, for the longer open-source support. The ADR says so now.
* `MOD-I?` (replay): the portal's Spring MVC ignores a converter's flush, so Tomcat sends
  the health check's short answer without gzip. This is intended. `spring-7-health-check-content-encoding` and
  `spring-7-health-check-vary` in the replay's list need this row's number in `log`.
* `MOD-I?` (persistence): the Hibernate 7.4 step has to follow, because Spring 7.1 doesn't support 6.6.
* `MOD-I31` (Jackson 3) comes before Spring 7.2. `MOD-I805` is unchanged.
