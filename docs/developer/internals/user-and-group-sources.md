# User and group sources that fail

How the portal goes on when LDAP, Grouper or another source of attributes or groups doesn't answer,
for maintainers of these sources and of code that uses their answers. What a site sees and can set
is in the upgrade guide:
[attributes](../../UPGRADING-6.0.md#a-directory-that-doesnt-answer-is-given-up),
[SmartLDAP](../../UPGRADING-6.0.md#smartldap-groups-from-an-ldap-directory),
[Grouper](../../UPGRADING-6.0.md#grouper) and [stored
layouts](../../UPGRADING-6.0.md#users-keep-their-changes-while-a-source-of-groups-or-attributes-is-down).

## Notes and pauses

A request never fails because a source does. It goes on without the attributes or groups, and two
classes in `uPortal-utils-core` limit the damage:

* **`SourceFailures`** notes that an answer lacks a source. An empty answer can't be told from "this
  person has no groups" otherwise, and the portal would remove the person's changes to a fragment or
  cache a wrong "no". A caller that stores something asks inside a `SourceFailures.Recorder`, and
  stores only if it is empty.
* **`SourceGate`** keeps the portal from waiting for the same dead source again and again. After a
  failure to reach the source, nobody asks it for a while. Then one caller tries, and the others go
  on without the source until that caller has an answer. A caller that is skipped gets the same
  result and the same note as after a failure.

`RDBMDistributedLayoutStore` keeps the stored layout while there is a note. `AuthorizationImpl`
doesn't cache such a decision. `SourceAwareCache` puts such an answer into a second cache,
`<name>.incomplete`. There it stays for 60 seconds and comes back with its note.

| Source | Guarded by | Setting | Default |
| --- | --- | --- | --- |
| Person attributes | a `SourceGate` for each source, in `FailureNotingMergingPersonAttributeDao` | `org.apereo.portal.persondir.pauseAfterFailureSeconds` | 10 s |
| Grouper | one `SourceGate` in `GrouperEntityGroupStore` | `uportal.grouper.failurePauseSeconds`, in `grouper.client.properties` | 30 s |
| SmartLDAP, the tree of groups | a pause of its own in `SmartLdapGroupStore` | `ldap.smartLdap.groupsTreeFailurePauseSeconds` | 10 s |
| SmartLDAP, the search for a person's DN | a `SourceGate` in `SmartLdapGroupStore` | `ldap.smartLdap.personFailurePauseSeconds` | 10 s |

`0` turns each of these off. The pauses don't grow, because a longer pause would keep people without
their groups after the source is back. Each server of a cluster finds out for itself.

## What starts a pause

Only a timeout, a refused or closed connection and the like start a pause. An error about one entry
is an answer. A full connection pool says nothing about the source. A timeout doesn't count either
if the source answered somebody else meanwhile: then only that one query was slow.

* For a directory, `SourceGate` looks for exceptions such as `javax.naming.CommunicationException`.
* With an anonymous login, Java doesn't contact the directory before the pool's test of a new
  connection. A silent directory then shows up as commons-pool's `NoSuchElementException` with the
  text "Unable to validate object". `SourceGate` compares that text, so check it when commons-pool
  is upgraded.
* `grouperClient` judges a call by its `X-Grouper` headers. A 502, 503 or 504, or an HTML page, from
  a proxy arrives as a `GcWebServiceError` without a result of Grouper. For that reason the store
  passes its own test to `SourceGate`. By that test Grouper answered only if the error holds a
  `WsResponseBean` with result metadata. "No such group" is an answer.
* For attributes, only a question about one person counts. A search for people can be slow by
  itself.

## Person attributes

The portlets of a page render in parallel and need the same person. In `CachingPersonAttributeDao`
one caller reads, and the others with the same question wait for its answer or its failure, at most
10 seconds.

The LDAP pool in `ldapContext.xml` is set up for an outage:

* `pool.maxActive` sets `maxTotal`. With `maxTotalPerKey`, commons-pool 2.13.1 ignores the wait
  limit while another caller opens a connection.
* The pool tests its idle connections one after the other, and each test of a silent directory takes
  the whole read timeout. `SilentDirectoryValidator` waits for one of them and gives up the others
  without a test for 10 seconds. It always tests a new connection, because a firewall can drop the
  idle ones while the directory is fine.

Measured with 200 users who opened a page about every 8 seconds, on 4 cores with HSQLDB, while the
directory was silent for 170 seconds. The caches of attributes and groups were cut to 90 seconds, so
that every user needed the directory:

| | Median | 95th percentile | Errors |
| --- | --- | --- | --- |
| Timeouts alone | 0.30 s | 16.3 s | 301 |
| With everything but the pause | 0.22 s | 3.0 s | 0 |
| With the pause | 0.22 s | 0.26 s | 0 |

## Grouper

The portal asks Grouper once for each group while it walks through a person's groups. Without the
pause, each of these calls waits its full timeout. Every read of `GrouperEntityGroupStore` goes
through `runGrouper`, which asks the `SourceGate`. During a pause `contains` throws, as it does when
a call fails. The other reads answer empty. `update`, `updateMembers` and `delete` are never
skipped.

`grouperClient.webService.httpSocketTimeoutMillis` limits the wait for a host that accepts the
connection and says nothing. `grouperClient` doesn't set a timeout for the connection itself. A host
that swallows the attempt is given up only by the operating system, after minutes on Linux, and no
portal setting lowers that.

Measured with a person in several groups and a server that accepts connections and never answers,
with Grouper's own answer cache off:

| Socket timeout | First page without the pause | First page with it | Next sign-in with it |
| --- | --- | --- | --- |
| 5 s | 154 s | 10 s | 1 s |
| 10 s | over 550 s | 14 s | 1 s |
| 90 s | over 550 s | 93 s | 1 s |

## SmartLDAP

`SmartLdapGroupStore` reads all groups from the directory into one tree, on first use and again
every `ldap.smartLdap.groupsTreeRefreshIntervalSeconds`. It has its own pause because it guards one
build in the background, where `SourceGate` guards calls.

* One build runs at a time. Callers that arrive during the first build wait for that one, so after a
  restart they all have their groups, or share one timeout.
* After a failed first build nobody waits again. When the pause is over, the next request starts a
  build in the background.
* The pause follows any failed build while there is no tree, so a wrong filter isn't tried on each
  request either. After a failed refresh the old tree stays, and the next try comes after the refresh
  interval.
* With a refresh interval of `0` the first tree is still built, and a failure is still tried again.
* The wait is outside the lock of the store, because the worker needs that lock to store its result.

With a silent directory and a read timeout of 700 ms, five sign-ins cause one build. When each
lookup without a tree started a build, they caused five, about 10 seconds together.

The search for a person's DN (`ldap.smartLdap.personGroupsFrom=members`) is guarded apart from the
tree. During its pause, a person whose DN was found before keeps it. Somebody who isn't known yet
still waits for the search.

## Add a source

A source of attributes needs nothing special if it is an `IPersonAttributeDao` bean: the merging DAO
gives it a `SourceGate`. It must have a timeout, and it must throw when it fails. If it returns an
empty result in place of the error, nobody can tell. Don't wrap several sources in Person
Directory's own `MergingPersonAttributeDaoImpl`, which hides their failures.

A group store or another source uses `SourceGate` itself:

```java
try (SourceGate.Question question = gate.ask()) {
    if (question == null) {
        SourceFailures.repeat(Collections.singleton(NAME)); // left out now
        return empty;
    }
    try {
        final Result result = call();
        question.answered();
        return result;
    } catch (RuntimeException e) {
        if (question.failed(e)) {
            SourceFailures.repeat(Collections.singleton(NAME)); // the gate logged it
        } else {
            SourceFailures.add(NAME, e);
        }
        return empty;
    }
}
```

Close the question in every case, or `SourceGate` waits forever for the one caller after a pause. If
the library reports an outage with exceptions of its own, pass a test to the longer constructor of
`SourceGate`.

## Limits

* The first request after each pause waits for the timeout. If the LDAP pool has an idle connection,
  it waits twice, 8 to 10 seconds with the default timeouts: once for the idle connection and once
  for a new one.
* If one person's query is slow and nobody else asks the source in that time, the source is left out
  for everybody for one pause.
* A `ContextSource` of a site's own without a read timeout waits without end.
* A request keeps its database connection while its portlets wait for a source, because
  `OpenEntityManagerInViewFilter` holds the `EntityManager`. The pause limits how many requests do
  so at once.

## Tests

`SourceGate`, the Grouper store and the SmartLDAP store take a clock, so a test of a pause doesn't
wait.

| Test | What it checks |
| --- | --- |
| `SourceGateTest`, `SourceFailuresTest` | The pause, what counts as an outage, and the notes |
| `CachingPersonAttributeDaoTest` | One question for each person at a time |
| `SilentDirectoryValidatorTest` | The tests of idle and new connections |
| `GrouperEntityGroupStorePauseTest`, `GrouperEntityGroupStoreFailureTest` | Grouper's pause, and the notes after a failure |
| `SmartLdapPauseAfterFailureTest`, `SmartLdapGroupStoreFailureTest` | The builds of the tree, and the notes after a failure |
