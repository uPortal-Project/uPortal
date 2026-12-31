# Portlet search

How the search finds portlets, for maintainers who change the index or the query. The REST API and
the other kinds of results are in [Search is a web
component](../../UPGRADING-6.0.md#search-is-a-web-component-and-the-search-portlet-is-gone).

## The index

`PortalSearchIndexer` (`uPortal-index`) writes each portlet definition to Lucene files: the fname,
name, title, description, the `keywords` parameter and the content (`SearchField` has the list). The
files are in `/WEB-INF/index`, or where `org.apereo.portal.index.relativePath` points. When that has
no real path on the disk, `IndexConfiguration` gives Lucene a directory in memory, and the indexer
does nothing.

The indexer runs at startup, again after two minutes, and then about every minute
(`org.apereo.portal.index.portalSearchIndexer.updateIndexPeriod`, in milliseconds, in
`schedulerContext.xml`). So a new portlet can take a few minutes to show in the search. Each run
also removes the entries whose portlet is gone. If the portlets can't be read from the database,
every entry stays.

Each server has its own files. They can be deleted while the portal is stopped, and the next start
writes them again. Lucene can't open an index in a format that `lucene-core` no longer writes, not
even to replace it. This can happen with a minor version too. The indexer then deletes the index and
writes it again in the same run (MOD-I1030). Other files in the directory stay. An index that is
damaged isn't replaced.

**To index the content of another portlet**, declare a bean of the type `ISearchContentExtractor`.
The bean in `IndexConfiguration` is the example. It reads the HTML in the preference `content` of
Simple Content portlets.

## The query

`PortletsSearchStrategy` (`uPortal-api-rest`) searches the files for `/api/v5-0/portal/search` and
`/api/v6-0/search`.

* **Each search makes its own `MultiFieldQueryParser`.** A Lucene parser keeps the state of the
  query that it reads. With a shared parser, searches at the same moment return nothing.
* **Lucene's query syntax works**, such as `"campus lunch"` in quotes or `title:lunch`. Escaping
  every search was rejected, because it takes this away.
* **A text outside of the syntax is searched for its words**, such as `TCP/IP` or an open quote. The
  words are in lower case, because `AND`, `OR` and `NOT` are operators in upper case. A portlet with
  any of the words matches. Punctuation alone finds nothing.
* **The last word is a prefix**, unless a space follows it, because the user may still be typing.
* **A match whose portlet was deleted** since the last run of the indexer is left out.
* **A search can have about 1,000 words.** Lucene counts each word once for each field, so
  `PortletsSearchStrategy` raises Lucene's limit by the number of fields. A longer search finds
  nothing.
* **A user sees only the portlets that they may browse.** `PortletRegistryUtil.buildPortletUrl`
  returns null for the others.

## Limits

* A last word with a hyphen, such as `e-mail`, finds nothing until a space follows. The index splits
  the word at the hyphen, and Lucene doesn't split a prefix.
* The 50 best matches are taken before the portlets that the user may not browse are left out. A
  user can get fewer results than there are.

## Tests

* `PortletsSearchStrategyTest` searches files that `PortalSearchIndexer` wrote. One of its tests
  runs 500 searches in each of eight threads.
* `PortalSearchIndexerTest` covers the removal of entries, and the replacement of an index that
  uPortal wrote with Lucene 8 (`lucene-8-index` in the test resources).
* `tests/api/portlet-search.spec.ts` in uPortal-start runs parallel searches against a real portal,
  and publishes, finds and deletes a portlet. It waits for the next run of the indexer, up to about
  three minutes after a start.
