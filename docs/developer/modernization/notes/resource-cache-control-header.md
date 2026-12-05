# Cache-Control on portlet resource responses

Branch `fix/resource-cache-control-header` in uPortal, made from `feat/uportal-6` at `f3c9d7873`.
Found while reviving the ignored tests on `test/revive-ignored-tests`. The owner chose to fix it in
the open (2026-12-05).

## Cause

`PortletCachingHeaderUtils.setCachingHeaders` set the scope (`public` or `private`) and the
`max-age` of a portlet resource response under the header name `CacheControl`. HTTP clients and
proxies read only `Cache-Control`. The same method sets `Expires` and `Last-Modified` correctly, so
a resource response with an expiration time went out with a future `Expires` and no
`Cache-Control`. A resource the portlet marked private wasn't marked private for shared caches.

The headers are written for resource requests only: by `HeaderSettingCacheControl` when a portlet
sets an expiration time or a scope during `serveResource`, and again when a cached resource is
replayed or answered with 304. Render output goes into the page, which the portal sends with
`Cache-Control: no-cache`. The code is the same in v5.17.9 and upstream `master`.

`HeaderSettingCacheControlTest` was ignored since the move to Gradle in 2017 ("Breaks on move to
Gradle") and asserted the wrong name.

## Change

`PortletCachingHeaderUtils` now names the header `Cache-Control` in all its calls. The test runs again
and checks the right name.

## Evidence

* `HeaderSettingCacheControlTest` on the code before the change: 3 of 6 tests fail with Mockito's
  "Argument(s) are different" for `setHeader("Cache-Control", ...)`. After it, 6 of 6 pass. JDK 21
  and 25.

## Open

* Resource responses with an expiration time now carry a `Cache-Control` header, a change in
  what the portal sends. Under guide section 2 this needs a replay run and entries in
  `tests/replay/intended-differences.json` in uPortal-start, on a branch with the same name. This
  session can't push to uPortal-start.
* From the uPortal code only, only the GoogleAnalytics configuration resources in this
  repository set these headers (`expiration-cache` -1). The bundled portlet WARs in
  uPortal-start aren't checked.

## Proposed LOG rows

| ID | Area | Entry | Status |
| --- | --- | --- | --- |
| MOD-I? | Cache | **Bug.** Portlet resource responses with an expiration time sent their scope and max-age under the header name `CacheControl`, which clients don't read, with a future `Expires` and no `Cache-Control`. A private resource wasn't marked private for shared caches. In every 5.x release, including v5.17.9. Found when `HeaderSettingCacheControlTest`, which asserted the wrong name, was revived. | **Fixed** on `fix/resource-cache-control-header`. Replay entries in uPortal-start still to add |
