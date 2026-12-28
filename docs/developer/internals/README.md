# How parts of uPortal work

These pages are for developers who maintain or extend uPortal 6. Each one describes a part of the
system as it is, with the reasons for its design, its tests and its traps.
The [upgrade guide](../../UPGRADING-6.0.md) says what changed for sites since 5.17, the
[decision records](../adr/README.md) give the reasons of the large decisions, and the
[change register](../change-register.md) explains numbers such as `MOD-I101` in code and tests.

| Page | What it covers |
| --- | --- |
| [Caching](caching.md) | The caches, how the servers of a cluster tell each other about changes, how to add a cache |
| [Readiness of a server](readiness.md) | The checks for load balancers, the warm-up and the stop file |
| [Permission decisions](permission-decisions.md) | How a cached permission answer follows a change of permissions or groups |
| [User and group sources](user-and-group-sources.md) | What happens while a directory, Grouper or a person attribute source is down |
| [Layout saving](layout-saving.md) | What a save writes, its locks, and edits that overlap |
| [Layout fragments](layout-fragments.md) | How fragments merge into a user's layout, and what happens when one is missing |
| [Import and export](import-export.md) | Traps of the import and export of portal data |
| [Database schema](database-schema.md) | The changes of the 6.0 schema since 5.17 and their reasons, and how text is stored |
| [Copy tool](copy-tool.md) | How `uPortal-db-migrate` copies a 5.17 database and checks the result |
| [Hibernate](hibernate.md) | Dialects, mappings and queries that differ from Hibernate's defaults |
| [Dates and times](java-time.md) | How `java.time` values are stored, and time zones in the statistics |
| [Spring](spring.md) | How uPortal is wired, and traps of Spring 7 |
| [Sign-in and sessions](sign-in-and-sessions.md) | Session ids at sign-in, the CSRF token, and sessions of deleted users |
| [Passwords and encryption](passwords-and-encryption.md) | The stored formats of passwords, secrets and tokens |
| [Portlet search](portlet-search.md) | How the search finds portlets, its index and its query |
| [Theme and skins](theme-and-skins.md) | Skin files, right-to-left pages, and scripts of the theme |
| [Library upgrades](library-upgrades.md) | Why some libraries are held or replaced, and what the next upgrades need |
| [Testing](testing.md) | Which tests exist, how to run them, and how to write new ones |
