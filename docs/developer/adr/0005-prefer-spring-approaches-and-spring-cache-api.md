---
status: proposed
date: 2026-10-10
decision-makers: Christian Murphy
consulted: none yet
informed: none yet

---

# Prefer the Spring approach for every migration, and cache through Spring's Cache API

## Context and Problem Statement

uPortal is a Spring application, but many of its libraries are older than the Spring features
that now do the same jobs. Several of them stop working on the 6.0 platform (ADR 0002):

* Ehcache 2 is used directly in 58 files (`Element`, `SelfPopulatingCache` and the search API),
  with 184 cache regions and JGroups replication. Spring 6 dropped its Ehcache 2 support, and
  Hibernate 6 dropped `hibernate-ehcache`.
* Joda-Time is imported in 86 files, and Spring 6 dropped its Joda-Time formatting.
* REST calls from web components authenticate with custom JWT code on jjwt (10 files).
* JSON views use json-lib (`net.sf.json`, 3 files) through json-lib-ext-spring, last released in
  2008.
* Passwords are hashed with jasypt, which has been unmaintained since 2019.

These counts are from the start of the 6.0 work. When something has to be replaced, which
replacement should uPortal pick? And which API should caching use?

## Decision Drivers

* Fewer libraries outside the Spring ecosystem to keep current.
* Replacements that Spring keeps compatible across its own major versions.
* Clustered portals must keep cache invalidation across nodes.
* Adopters see breaking changes only where they gain something from them.

## Considered Options

* Prefer the Spring approach wherever one exists, and cache through Spring's Cache API
* Choose a replacement library case by case, and cache through the JCache API (JSR-107)
* Keep each existing library until it blocks an upgrade

## Decision Outcome

Chosen option: "Prefer the Spring approach wherever one exists, and cache through Spring's Cache
API", because it gives one consistent rule and the smallest set of outside libraries.

| Area | uPortal 5.17 | Spring approach |
| --- | --- | --- |
| Caching | Ehcache 2 API in 58 files, spring-modules-cache | Spring's Cache API (`@Cacheable`, `@CacheEvict`, `CacheManager`) |
| Sessions | Spring Session 1.3 with Redis (Jedis) | Spring Session 4.x with Lettuce, which also works with Valkey |
| Built-in portlets | Spring Portlet MVC and Web Flow's portlet integration | Spring MVC controllers with Thymeleaf, and `@RestController` with Jackson (ADR 0012) |
| REST authentication for web components | jjwt | Spring Security OAuth2 Resource Server (JWT). uPortal keeps issuing the tokens. |
| CAS client | cas-client filters wired by hand (8 files) | `spring-security-cas`, evaluated and not taken (see below) |
| HTTP clients | `RestTemplate` (9 files) on HttpClient 4 | `RestClient` on the JDK or HttpClient 5 request factory |
| Password hashing | jasypt | Spring Security's `DelegatingPasswordEncoder`, rehashing on login |
| Dates | Joda-Time (86 files) | `java.time` with Spring's JSR-310 formatting (ADR 0007) |
| JSON views | json-lib (3 files) | Spring MVC's Jackson message converters |
| Scheduling | `task:scheduled`, `@Scheduled`, a custom cluster lock | `@Scheduled` and `TaskScheduler`, and Spring Integration's `JdbcLockRegistry` if it proves simpler than the custom lock |
| Retry | none, or written by hand | Spring Framework 7's `@Retryable` |
| Database copy (ADR 0008) | none in 5.17 | Spring Batch and Spring JDBC in a Spring Boot command-line tool |
| Configuration | 113 XML contexts | `@Configuration` classes for new code. XML is converted when a context is touched. |
| Observability | custom JMX statistics (3 files) | Micrometer through Spring's observation API |

Where no Spring option exists, or where the Spring option would break adopters without a benefit,
uPortal keeps its existing choice. The portlet container for third-party portlets, Pluto, and
the XSLT rendering pipeline are such cases (ADR 0011).

`spring-security-cas` was evaluated and not taken. It uses the same cas-client library and would
replace three filter declarations. The copying of attributes, the proxy tickets and ClearPass would
stay uPortal's own code. The gain is small, and sites that configure the filters would have to change.

For caching, uPortal code calls Spring's Cache API: `CacheManager` and `Cache`, or `@Cacheable`. The
first version of this decision made the provider a matter of configuration, with Infinispan for a
cluster. That changed: every portal uses Caffeine, and uPortal has an invalidation channel of its own
for a cluster.

* `InvalidatingCacheManager` in `uPortal-utils-cache` has one Caffeine cache for each line of
  `properties/cache-regions.properties`.
* `InvalidationChannel` sends removals and clears to the other nodes, through the database by default
  or over JGroups. Values stay on their node, except in the few regions with `cluster=copy`, such as
  Hibernate's timestamps.
* `InvalidatingRegionFactory` gives Hibernate's second-level cache the same regions, so a clustered
  portal also invalidates entities across nodes.

Infinispan was rejected for two reasons. Its JCache `removeAll()` removes only the keys of the local
node in invalidation mode, and Spring's `JCacheCache.clear()` calls it. Its asynchronous
invalidations have no order. A permission change could then leave old answers on other nodes. A
Valkey or Redis cache provider isn't part of 6.0.

### Consequences

* Good, because Spring 4.3 already has the Cache API, so the callers could move before any Spring
  upgrade and before the namespace switch.
* Good, because one rule settles many small choices without a separate debate for each.
* Bad, because Spring's Cache API doesn't cover Ehcache 2's search API, its 29 cache event
  listeners or per-cache size and expiry settings. Entries are removed by tag in place of a search,
  and `cache-regions.properties` has the limits.
* Bad, because uPortal maintains the invalidation channel itself.
* Bad, because adopters who changed `ehcache.xml` move their changes to properties.

### Confirmation

`MigrationFreezeRulesTest` in uPortal-webapp fails on any use of Ehcache 2. Hibernate stops the portal
at startup when a cache region is missing. `tests/cluster/cluster.sh` in uPortal-start checks on two
nodes that an edit on one is visible on the other.

The state of the table's other rows:

| Area | uPortal 6.0 |
| --- | --- |
| Sessions, dates, JSON views, database copy | Done as the table says |
| Built-in portlets | Partly done (ADR 0012) |
| Password hashing | Done with Spring Security's `PasswordEncoder` and PBKDF2. A sign-in replaces an older hash |
| REST authentication | jjwt still makes and checks the tokens |
| HTTP clients | One class still uses `RestTemplate`. The Soffit connector uses HttpClient 5 |
| Scheduling | `@Scheduled` and `task:scheduled` on `ThreadPoolTaskScheduler`. The cluster lock is still uPortal's own |
| Retry, observability | Not started |
| Configuration | Mostly XML, with `@Configuration` for new code |

## Pros and Cons of the Options

### Prefer the Spring approach wherever one exists, and cache through Spring's Cache API

* Good, because Spring keeps these features working across its versions, and uPortal moves
  with Spring anyway.
* Good, because Spring's Cache API works with every provider, so the provider could change without
  a change to its callers.
* Bad, because a Spring option isn't always better, as `spring-security-cas` shows. Each one needs an
  evaluation.

### Choose a replacement library case by case, and cache through the JCache API (JSR-107)

* Good, because each choice can pick the best library for its job.
* Good, because JCache is a standard with several providers.
* Bad, because uPortal would call a second caching API next to Spring's, and Spring 4.3 already
  covers JCache through `JCacheCacheManager`.
* Bad, because every replacement needs its own discussion.

### Keep each existing library until it blocks an upgrade

* Good, because it changes the least now.
* Bad, because Ehcache 2, Joda-Time formatting and Web Flow's portlet integration block the
  Spring 6 step anyway, and jasypt and json-lib are unmaintained.

## More Information

* Ehcache 3 was no candidate for a cluster. It has no JGroups replication and clusters only through
  a Terracotta server.
* A Valkey or Redis cache provider would need a test with Hibernate 7.4, and of the latency for the
  portal's cache regions, before it is offered.
* [Spring Framework cache abstraction](https://docs.spring.io/spring-framework/reference/integration/cache.html),
  [Ehcache 3 clustered caches](https://github.com/ehcache/ehcache3/blob/master/docs/src/docs/asciidoc/user/clustered-cache.adoc)
