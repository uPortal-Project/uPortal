# Portlet search that returned nothing

Branches: `fix/portlet-search-2` in uPortal, `fix/portlet-search` in uPortal-start. 5.17 has the
same faults.

## Causes and changes

| Fault | Cause | Change |
| --- | --- | --- |
| A search at the same moment as another one returned nothing | `PortletsSearchStrategy` kept one Lucene query parser for all requests, and a parser keeps the state of the query it reads | Each search makes its own parser |
| `TCP/IP` or an open quote returned nothing | They are errors in Lucene's query syntax | A search that doesn't parse looks for its words |
| A deleted portlet hid every match below it | The search failed on a match without a portlet | The search skips such a match |
| A deleted portlet was never removed from Lucene's files | `PortalSearchIndexer` only added and updated | Each update removes the entries whose portlet is gone |

With sessions in Redis or Valkey, two more faults showed in the nightly jobs of landing 52:

| Fault | Cause | Change |
| --- | --- | --- |
| After a portlet was deleted, a search could return nothing | A portlet outside of the user's layout gets a temporary id. With Redis these ids start again with each request, and the session still had the deleted portlet under the same id | `PortletEntityRegistryImpl` drops what the session has for a portlet that is gone |
| Of 200 searches at once, some got a 500 | Loading a layout took one database connection and then waited for a second. With Redis every request loads the layout, and the loads took the whole pool | `RDBMUserLayoutStore` takes one connection at a time |

The second can happen without Redis too, when many people sign in at the same moment.

### Choices

* The query syntax still works, such as `"campus lunch"` in quotes or `title:lunch`. Escaping every
  search would have been simpler, and would have taken that away.
* The words are looked up in lower case, because `AND`, `OR` and `NOT` are operators in upper case.
  A portlet with any of the words is a match, as for a plain search with several words.
* A search for punctuation alone, such as `"`, finds nothing.
* When the portlets can't be read from the database, the indexer keeps every entry.

## Evidence

* `PortletsSearchStrategyTest` searches files that `PortalSearchIndexer` wrote. The first of its
  tests runs 500 searches in each of eight threads. That one, the one for queries that don't parse
  and the one for a deleted portlet failed before their fixes.
* `PortalSearchIndexerTest` failed before the indexer removed anything.
* `tests/api/portlet-search.spec.ts` in uPortal-start does the same against a real portal: ten
  rounds of 20 searches at once, queries outside the syntax, and a portlet that is published, found
  and deleted. All three failed on 6a0b416977 and pass with the branch. The last one waits for the
  portal's own update of the search files, which takes up to about three minutes after a start.
* `PortletEntityRegistryImplTest` and two tests in `RDBMUserLayoutStoreConcurrencyTest` failed
  before the changes for Redis. With sessions in Redis and a pool of 20 connections, 200 searches at
  once passed four times in a row. Before, 212 requests for a connection failed in two rounds.

## Would it apply to 5.17 (657741e9b)

| Commit | Applies |
| --- | --- |
| `fix(search): give each portlet search a query parser of its own` | After a fix to the imports (`javax` there) |
| `fix(search): find portlets when the search isn't in the query syntax` | Yes, on top of the first |
| `fix(search): skip a match whose portlet was deleted` | Yes, on top of the first two |
| `fix(search): remove deleted portlets from the search index` | After a fix to the imports |

They were cherry-picked in a scratch worktree and not compiled there. Nobody has tried the changes
for Redis on 5.17.

## Left

* The last word of a search is a prefix, and Lucene doesn't split a prefix into words. A search for
  `e-mail` parses, and looks for words that start with `e-mail`. No word does, since the hyphen
  splits it when the portlet is indexed. With a space at the end it finds the portlet.
* The 50 best matches are taken before the portlets that a user can't browse are left out, so a user
  can get fewer.

## Proposed LOG rows

| Row | Area | Text | Status |
| --- | --- | --- | --- |
| MOD-I880 | Search | Portlet searches that ran in parallel could return nothing, because all requests shared one Lucene query parser. 5.17 has it too | **Fixed** on `fix/portlet-search-2`. (`notes/portlet-search.md`) |
| MOD-I881 | Search | A search such as `TCP/IP`, or with an open quote, returned no portlets. 5.17 has it too | **Fixed** on `fix/portlet-search-2`. (`notes/portlet-search.md`) |
| MOD-I882 | Search | A deleted portlet was never removed from the search files, and its match hid every lower one. 5.17 has it too | **Fixed** on `fix/portlet-search-2`. (`notes/portlet-search.md`) |
| MOD-I883 | Search | A search whose last word has a hyphen, such as `e-mail`, finds nothing until a space follows it. 5.17 has it too | **Open.** (`notes/portlet-search.md`) |
| MOD-I892 | Rendering | With sessions in Redis, a deleted portlet made another portlet with the same temporary id fail | **Fixed** on `fix/portlet-search-2`. (`notes/portlet-search.md`) |
| MOD-I893 | Layout | A layout load took a database connection and then waited for a second, so as many loads at once as the pool has connections failed after five seconds | **Fixed** on `fix/portlet-search-2`. (`notes/portlet-search.md`) |
