# Testing a change

This page is for anyone who changes uPortal's code. It says which tests a change needs, how to run
them on another database or in another time zone, and which traps make a test pass without testing
anything. [CI jobs](../other/CI_JOBS.md) says what runs in CI.

## What to run

| Change | Tests |
| --- | --- |
| Any Java code | `./gradlew :<module>:test`, `./gradlew spotlessCheck` and `./gradlew :<module>:spotbugsMain`. `build` and `check` leave SpotBugs out |
| Entities, queries, SQL or the schema | The golden tests below, then the workflow `DB integration`, then the `Integration` and `G-index` workflows of uPortal-start |
| The copy tool | [Testing the database copy tool](../other/DB_COPY_TOOL_TESTING.md) |
| Markup, JSON, headers or status codes | [The HTTP replay](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/http-replay.md) of uPortal-start. List each difference you want in `tests/replay/intended-differences.json` |
| A web component | `./gradlew :uPortal-webcomponents:vpTest`, see [Web components](../web-components/README.md) |
| The theme's scripts | `npm run lint-js` and `npm run test-js` |
| A cache | `ClusterCacheInvalidationTest`, see [Caching](caching.md) |

Don't stop at the tests on each database when you change persistence. They once passed while the
query that loads a layout was broken. A running portal showed it.

The tests are JUnit Jupiter with Mockito. A few modules still have JUnit 4 tests, which run with the
Vintage engine. Write new tests with Jupiter. A bug fix starts with a test that fails because of
the bug.

## Golden tests

These tests of `uPortal-webapp` compare what the portal stores or answers with files in
`src/test/resources/golden`. They find changes that a library upgrade makes without an error, such
as a date without its time or another order.

| Test | Compares |
| --- | --- |
| `EntityRoundTripGoldenTest` | Each entity with edge values, stored and read back, in three time zones |
| `DaoQueryGoldenTest` | The answers of the DAOs of the portal's database |
| `AggregationGoldenTest` | The statistics of a fixed stream of events that crosses a change to daylight saving and the end of a year |
| `EffectiveMappingGoldenTest` | The caches and id generators that Hibernate builds from the annotations |
| `JsonAnswersGoldenTest` | JSON answers of the REST API |
| `RDBMDistributedLayoutStoreCharacterizationTest` | Layouts, their rows and their exports |

`GoldenFiles` does the comparison. A failed test prints the lines that differ and writes the whole
output to `build/golden-actual`. After a change you want, record the files again on HSQLDB and read
the diff before you commit it:

```bash
./gradlew :uPortal-webapp:test --tests 'org.apereo.portal.*Golden*' -Duportal.golden.record=true
```

The pattern doesn't match the layout test, so run that one by its name. Recording on another
database is refused. Where a database differs for a good reason, the difference is code with a
comment, in `VendorDifferences` or `QueryVendorDifferences`.

## Another database

The tests use HSQLDB in memory. To use another server, give them an empty database that you can
throw away:

```bash
./gradlew :uPortal-webapp:test \
  -Duportal.test.db.driver=org.postgresql.Driver \
  -Duportal.test.db.url=jdbc:postgresql://localhost:5432/uportal \
  -Duportal.test.db.username=uportal -Duportal.test.db.password=uportal
```

`db-integration.yml` has the image, driver and URL for each supported server.

## Another time zone

Set the environment variable `TZ`:

```bash
TZ=Australia/Sydney ./gradlew :uPortal-events:test
```

`build.gradle` makes `TZ` an input of each test task. The tests run again when it changes. Two other
ways look right and aren't:

* `./gradlew -Duser.timezone=...` sets the zone of Gradle. The tests run in the default zone and
  pass.
* `JAVA_TOOL_OPTIONS=-Duser.timezone=...` reaches the tests, but Gradle doesn't see the change. Add
  `--rerun` to this run and to the next one without it.

`uPortal-db-migrate` always tests in America/New_York. [Dates and times](java-time.md) says what to
test.

## Old APIs

`MigrationFreezeRulesTest` (ArchUnit) refuses APIs that uPortal has left, such as Joda-Time, Ehcache
2 and the Criteria API of Hibernate. The uses of Hibernate's `Session` outside the persistence code
that remain are listed in `src/test/resources/archunit_store`. A new use fails the test. When you
remove one, the test fails until you make the list smaller:

```bash
./gradlew :uPortal-webapp:test --tests '*MigrationFreezeRulesTest' \
  -Darchunit.freeze.store.default.allowStoreUpdate=true
```

`check-freeze-store.py` fails in CI when the list grows.

## Sign-in through CAS

| Test | Covers |
| --- | --- |
| `CasAssertionSecurityContextTest` | The user that CAS names, the attributes, the encrypted password and proxy tickets |
| `RDBMUserIdentityStoreNewUserTest` | A new user who signs in several times at once. The browser test doesn't notice a missing lock, and this one does |
| `PortalSignInSessionTest` | A sign-in gets a new session, and a failed one leaves nobody signed in |
| `tests/ux/auth/cas-sign-in.spec.ts` in uPortal-start | The whole way in a browser: links into the portal (with special characters, or after the session expired) and refused tickets |
| `tests/cas-away` in uPortal-start | A CAS server that doesn't answer, or answers wrongly |

[Choosing how users sign
in](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/authentication.md) says how to
run a portal with CAS. There is no test of single sign-out with
CAS, because uPortal doesn't offer it.

## Mail

uPortal sends two mails, both with a link to set a password: for a forgotten password, and to the
contact of a new tenant. `PasswordLinkMailTest` sends both to GreenMail, a mail server that runs in
the JVM of the test, and opens the links. `tests/mail` in uPortal-start does the same in a browser,
up to the sign-in with the new password.

GreenMail was chosen because it runs in the JVM and also as one jar with an HTTP API. Mailpit can't
run in the JVM, and Apache James needs far more setup. The dependency brings
`org.eclipse.angus:jakarta.mail`, which has the same classes as `angus-mail` and `jakarta.mail-api`,
so `uPortal-webapp/build.gradle` excludes it. Keep that when you update GreenMail.

## Checks that must fail

Some checks prove that a fault is found: the copy tool refuses a plan, or a specification fails
while CAS is stopped. Such a check has to name the reason it expects: a message, a line of a report
or an exit code that nothing else uses. A check that takes any failure also passes when it crashes.
One did in every run, because git ignored its test files and the script stopped with "no such file".

`HsqldbFailClosedTest` and `CopyFaultIT` compare the `ERROR` line of each refusal. For Playwright,
`check-expected-failure.py` in uPortal-start reads the report and looks for one test by its title
and for its error. Mutation testing with PIT is the exception, since there any failure counts.

Try each new check the same way. Break the code on purpose, see the check fail for that reason, and
undo the change.

## Traps

* **A test that passes only on a retry** has a bug, or the portal has, such as a race. In CI,
  `failOnFlakyTests` of uPortal-start fails the run. Find the cause, and don't add a retry or a
  skip. Frequent causes are a slow first sign-in after the start, and two specs that sign in as the
  same user.
* **Apostrophes in messages** are written twice (`''`), because `mvcContext.xml` sets
  `alwaysUseMessageFormat`.
* **Keys in message bundles** may be there once only. Java keeps the last one without a word.
  `translations.unit.test.ts` in `uPortal-webcomponents` checks every bundle.
* **`Vary: accept-encoding`** is missing from small answers. Tomcat adds it only to a body that it
  may compress, from `compressionMinSize` on (1024 bytes in uPortal-start).
* **Memory**: the tests of `uPortal-webapp` don't close their Spring contexts, which take over 400
  MB. `maxHeapSize` in its `build.gradle` is 1 GB for that reason.
