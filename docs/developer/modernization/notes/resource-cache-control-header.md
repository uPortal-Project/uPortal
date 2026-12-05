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

The headers are written for resource requests only, by `HeaderSettingCacheControl`, which
`PortletRendererImpl.doServeResource` puts around the response's cache control. Pluto's
`MimeResponseImpl` constructor sets the expiration time and scope from the portlet descriptor on
every resource response, so each portlet with a non-zero `expiration-cache` writes them on all its
resource responses, whatever its own code does. A portlet that sets an expiration time or scope
itself writes them too, and a cached resource writes them again when it is replayed or answered
with 304. Setting the expiration time back to 0 after a non-zero value leaves the headers already
written in place (unchanged by this fix). Render output goes into the page, which the portal sends with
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
* In this repository's `portlet.xml`, ExitFragmentAdministration, FragmentAdministration,
  ImportExportPortlet, GoogleAnalytics and TenantManager have `expiration-cache` -1 (so
  `max-age=31536000`), and backgroundPreference has 300. All their resource responses change. Of
  them, only GoogleAnalytics has resource handlers (its configuration data); the others have no
  `@ResourceMapping` or resource URL. The bundled portlet WARs in uPortal-start aren't checked, and
  any of them with a non-zero `expiration-cache` changes the same way.

## Proposed LOG rows

| ID | Area | Entry | Status |
| --- | --- | --- | --- |
| MOD-I? | Cache | **Bug.** Portlet resource responses with an expiration time sent their scope and max-age under the header name `CacheControl`, which clients don't read, with a future `Expires` and no `Cache-Control`. A private resource wasn't marked private for shared caches. In every 5.x release, including v5.17.9. Found when `HeaderSettingCacheControlTest`, which asserted the wrong name, was revived. | **Fixed** on `fix/resource-cache-control-header`. Replay entries in uPortal-start still to add |
