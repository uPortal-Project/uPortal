# Copy the resource-server classes into uPortal, drop the page cache

Topic branch `refactor/resource-server-copy` in uPortal, from `feat/uportal-6` at `f3c9d78`, and
its replay `refactor/resource-server-copy-r2` onto `268d797` (landing 18, see "Replay onto landing
18"). It
follows "Brief for the resource-server copy" in `notes/jakarta-library-spikes.md` on branch
`docs/jakarta-library-spikes`. The owner chose this copy on 2026-12-05 ("Copy the 15 classes in,
drop the page cache, serve pre-compressed files"). Changes a site would notice wait for the owner's
look before they are merged. Everything stays on `javax`.

## Report

* **Status:** the review of `58f7322` is answered (section "Review of 58f7322"), and the reviewer
  found `5731a8e` ready to land. Landing 18 made the branch stale, so `-r2` replays it on
  `268d797`. Its resolution waits for a re-review. The uPortal-start side is 2 patches, which the
  coordinator applied (section "uPortal-start patches"). The checks in a running portal and the
  replay run are the coordinator's.
* **Replay:** `refactor/resource-server-copy-r2` has the same 6 commits on `268d797`, with the
  resolution described in "Replay onto landing 18". The commit hashes below are the first
  branch's.
* **Commits:**
  1. `7563984` `refactor(utils): copy the resource-server classes into uportal`, a pure move.
  2. `40cf4af` `perf(webapp): serve pre-compressed skin files without the page cache`, the behavior change.
  3. `d253179` `docs(modernization): add the resource-server copy note and upgrade text`.
  4. `58f7322` `fix(webapp): give a year only to skin files named by their content`, after the
     coordinator asked whether a year is safe (see "Is a year safe?").
  5. `fix(webapp): answer the review of the resource-server copy`.
  6. `docs(modernization): add the uportal-start patches for the copy`.
* **Runs:** see "CI runs" below.
* **Local tests:** the full suites of uPortal-utils-core, uPortal-io-jaxb, uPortal-web,
  uPortal-rendering and uPortal-webapp pass on JDK 21. `spotbugsMain` passes on those modules and
  `spotlessCheck` passes. The commit message and Vale checks pass, and so do `vale.sh docs` and
  remark on the changed docs.
* **Added beyond the brief:**
  * A year only for scripts and stylesheets whose names follow their content. The map of the
    integration branch also gave one to `*.min.*` and `/rs/**`, which the page cache hid (commit 4).
  * The `.gz` copies also cover the compiled skin CSS (`defaultSkin.css`, 512 KB, and
    `defaultSkin-rtl.css`). The Dynamic Respondr Skin portlet links it on every page, so the page
    cache was compressing it too. The aggregated files alone are 130 KB of JavaScript and 545
    bytes of CSS.
  * Entries for `/**/*.js` and `/**/*.css` with max-age 0 at the end of the expires filter's map.
    Without them, `defaultSkin.css` would lose the `max-age=0` that the page cache gave it.
    Browsers would then cache it by their own rules and could show an old skin after an upgrade.
  * `jaxb-impl` 2.3.3 declared in uPortal-utils-core. resource-server-api brought it, and
    without it the WAR would get person-directory's 2.2.7.
  * The system property that turns aggregation off keeps its old name (commit 1).
  * An embedded Tomcat test of the real `web.xml` servlet declaration
    (`PrecompressedSkinFilesTest`), with `tomcat-embed-core` 9.0.124 as a test dependency.
* **Open:**
  * The headers of a real portal, before and after, and the HTTP replay. I can't reach
    uPortal-start. The steps for the coordinator are below.
  * The new package isn't `@NullMarked`. That needs changes to the copied code, so it would be a
    later commit.
  * A skin that the Dynamic Respondr Skin portlet compiles at run time doesn't get a `.gz`. UPGRADING-6.0
    says what a site can do. uPortal-start's overlay writes one for the skins it compiles (patch 1).
  * The uPortal-start patches aren't built in uPortal-start itself yet. Their first CI run will
    show it.
* **Processes:** none left running. Worktrees `/home/user/wt/rs-tip` (the tip, for the dependency
  comparison), `/home/user/wt/ups` (the handoff files) and `/home/user/wt/ups-patch` (the scratch
  repository the patches came from) can be removed.

## What uPortal used

uPortal used 14 classes of `resource-server-api` and `-utils` 1.5.3, as the spike found (it counted
`package-info` too, so 15). Copied:

| 1.5.3 | uPortal |
| --- | --- |
| `org.jasig.resourceserver.aggr.ResourcesDao`, `ResourcesDaoImpl`, `AggregationException` | `org.apereo.portal.utils.web.resource` in uPortal-utils-core |
| `org.jasig.resourceserver.utils.aggr.ResourcesElementsProvider`, `ResourcesElementsProviderImpl`, `ResourcesElementsProviderUtils` | the same package |
| `org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter` | the same package |
| `org.jasig.resourceserver.aggr.om.*` (7 classes and `package-info`) | `org.apereo.portal.utils.web.resource.om`, generated in uPortal-io-jaxb |

Not copied: the page cache filters (removed, below), uPortal's own `AggregationAwareFilterBean`
stays, `CacheExpirationFilter` and the three JSP tags (unused).

## Commit 1: the move

* `resource-server-copy/copy.py` makes the 7 classes from the 1.5.3 sources jars.
  `resource-server-copy/check-copy.sh` runs it on freshly downloaded jars and diffs the result with
  the committed files. It prints "The copies match resource-server 1.5.3." on this branch. With a
  seeded edit (`+ "x"` on `ResourcesDaoImpl` line 194) it prints the diff and exits 1.
* The copy changes only the package, the imports, the license header layout (an older second
  Jasig header in `ResourcesElementsProviderImpl` goes) and the formatting. These lines differ in
  substance:
  * commons-lang's `StringUtils` becomes commons-lang3's. Only `isNotBlank` is used, and it is the
    same.
  * `AGGREGATED_THEME_PARAMETER` was `ResourcesElementsProvider.class.getPackage().getName() +
    ".aggregated_theme"`. A rename would have changed the system property that sites set to turn
    aggregation off, and the old page cache filter would have read a different property than the
    copy in the commit between. It is now the literal old name.
* `RESOURCES_ELEMENTS_PROVIDER`, the servlet context attribute, is still built from the class
  name, so it changes. Until commit 2, the old filter for the page cache doesn't find the copied
  provider. It makes its own (resource-server's fallback) and logs a warning at startup. Nothing in
  uPortal reads the attribute by its old name.
* The model is generated from `skin-configuration-v1.2.xsd`, the schema that `skin.xml` names in
  `schemaLocation`. I downloaded it from `https://source.jasig.org/schemas/resource-server/skin-configuration/skin-configuration-v1.2.xsd`.
  This session can read only this repository on GitHub, and I couldn't open the 1.5.3 tag. I
  checked the XSD against the 1.5.3 classes:
  * `javap -p` of the generated classes and of the 1.5.3 classes gives the same members. The
    only difference is the `$values()` method that newer javac adds to enums.
  * Their code differs only in `@Override` annotations and in `JAXBEqualsStrategy.INSTANCE` where
    1.5.3 calls `getInstance()`, which returns that same object in jaxb2-basics-runtime 1.11.1.
* The model is generated in a second XJC run in the existing `xjc` task. uPortal's
  `bindings.xjb` sets global bindings (`xjc:simple`, `serializable`) that would rename the
  properties (`getParameter()` to `getParameters()`), so the skin schema can't share that run. Ant's
  `XJC2Task` didn't find the jaxb2-basics plugins for the `-X` arguments ("unrecognized parameter
  -XtoString"). The task runs `XJCFacade` in a forked JVM with the same classpath.
* `CopiedResourceServerClassesTest` (uPortal-webapp, which has the skin files) runs each copy next
  to the original: the DAO on uPortal's `skin.xml` and `common_skin.xml` in each scope, the XML
  it writes, `equals` and `hashCode`, the provider's HTML and XML fragments with and without
  aggregation (with an aggregated skin file that has a parameter, a media attribute, a conditional
  comment and a resource path), and the expires filter's headers on 6 paths. The originals are a
  test dependency only.
* `ResourcesElementsXsltcHelperTest` (the MOD-I408 fix) passes unchanged. Only its imports
  changed.
* SpotBugs findings in the copied and generated code went into the module baselines with
  `spotbugsBaseline`, as for Pluto: 9 entries for uPortal-utils-core, 5 `EQ_UNUSUAL` for the
  generated `equals` methods in a new `uPortal-io-jaxb.xml`.
* The WAR's runtime classpath, compared with the tip's (`dependencies --configuration
  runtimeClasspath`, versions included): after commit 2 it lacks resource-server-api, -core and
  -utils, ehcache-web 2.0.4 and esbuild-java-bundle-original 1.5.2. On the first base
  commons-compress was 1.27.1 (uPortal's `commonsCompressVersion`) instead of 1.28.0, and point 8
  of the review says what changed. Everything else is the same.

## Commit 2: no page cache

### The page cache on the integration branch

`cacheContext.xml` wrapped `ConfigurablePageCachingFilter` in uPortal's `AggregationAwareFilterBean`,
and `web.xml` mapped it to `*.js` and `*.css` ahead of `CacheExpiresFilter`. It ran only with
aggregation on, which is the default. It kept whole gzipped responses in memory and sent them again
with its own headers.

The files a page loads from uPortal itself, from a build of this branch:

| File | Size | `.gz` |
| --- | --- | --- |
| `media/skins/respondr/<hash>.aggr.min.js` | 130,606 | 29,027 |
| `media/skins/common/css/<hash>.aggr.min.css` | 545 | 272 |
| `media/skins/respondr/defaultSkin.css` (linked by the Dynamic Respondr Skin portlet) | 512,520 | 60,962 |
| `media/skins/respondr/defaultSkin-rtl.css` (in a right-to-left locale) | 511,758 | 60,779 |

The rest of the aggregated skin (jQuery, Bootstrap and the other libraries) comes from the
resource-server webapp, which has its own filters.

### The change

* `compressSkinFiles` in `uPortal-webapp/build.gradle` writes `<file>.gz` beside each
  `*.aggr.min.js`, `*.aggr.min.css` and `media/skins/respondr/*.css` with `GZIPOutputStream`, after
  `aggregateRespondrSkins` (which runs after the right-to-left CSS). Its inputs and outputs are
  declared. The aggregation task doesn't declare outputs and runs in every build, rewriting the files
  with new dates. `compressSkinFiles` then stays up to date, because the content is the same.
* `web.xml` declares the servlet named `default` again, with Tomcat's settings and
  `precompressed=true`. Tomcat merges it over the one in its `conf/web.xml` and keeps that file's
  mapping to `/`. I chose `web.xml` over uPortal-start's `conf/web.xml`, as the spike suggested:
  the setting is then in the same repository as the build step that writes the files.
* The `pageCachingFilter` bean, its filter and mapping, and the two `ehcache.xml` entries are gone.
  `CacheConfigurationCoverageTest` passes.
* The expires filter gives a year only to `*.aggr.min.*` and `/webcomponents/assets/**`, whose
  names change with their content, and max-age 0 to every other script and stylesheet (commit 4,
  below "Is a year safe?").
* The `rs` taglib line goes from `include.jsp`.

### Evidence

**Is a year safe?** Yes, for the files that get it, and only for those:

* `*.aggr.min.js` and `*.aggr.min.css`: their names change with their content.
  `ResourcesAggregatorImpl.aggregateList` in resource-server-core 1.5.3 names each aggregated file
  `Base64.encodeBase64URLSafeString(md5(<minified content>)) + ".aggr.min.js"` (or `.css`), and
  writes that name into `skin.aggr.xml`. The provider builds the page's `<script>` and `<link>`
  URLs from `skin.aggr.xml`. Built twice with no change, the names stayed
  `3iJdR-gE6ePvLSsltM6NVA.aggr.min.js` and `mp3Kp4JRCyTgbpnrH0Seyg.aggr.min.css`. One added line in
  `modern-util.js` gave `vi7m21owvhDzga-x6-T0Cw.aggr.min.js`. A rule added to
  `modern-portlet-list.css` gave `vsviGvGBSHEo9rS9wOf8bA.aggr.min.css`, and `red` changed to `blue`
  in it gave `pcQjKnYQpBPfCfNpu7oy3Q.aggr.min.css`. Reverting gave the first names back. A change to
  white space only kept the name, because the name follows the minified content.
* `/webcomponents/assets/**` have names of the form `[name]-[hash]` (`uPortal-webcomponents/vite.config.ts`).
* Library files under `/webjars` keep their names across versions (`webjars/jstree/dist/jstree.min.js`).
  The map on the integration branch gives `/**/*.min.js`, `/**/*.min.css` and `/rs/**` a year, and
  only the page cache's `max-age=0` hid that. The branch now orders the map so that every script
  and stylesheet other than the two above gets max-age 0, before the `/rs/**` entry. The `*.min.*`
  entries are gone. Images and fonts keep the values they had, since the page cache never handled
  them. `filesWithFixedNamesAreCheckedOnEachUse` fails on the map of commit 2
  (`expected:<public, max-age=[]0> but was:<public, max-age=[3153600]0>` for `jstree.min.js`) and
  passes on the fix.
* Aggregation off (`org.jasig.resourceserver.utils.aggr.aggregated_theme=false`): nothing changes.
  The expires filter and the page cache both act only with aggregation on, so neither sets
  `Cache-Control` then, before or after.
* Respondr skins a site builds itself have fixed names (`media/skins/respondr/<skin>.css`). They
  get max-age 0, as behind the page cache.

So "after" is: a year for the content-named files, `public, max-age=0` for every other script and
stylesheet.

`PrecompressedSkinFilesTest` (uPortal-webapp) serves this build's skin directory from an embedded
Tomcat 9.0.124 with a cut-down `conf/web.xml`, the `default` servlet declaration taken from
uPortal's `web.xml`, and the expires filter with the map taken from `cacheContext.xml`. It checks
that each `.gz` exists and unzips to its file, that a client that accepts gzip gets the `.gz`
bytes with `Content-Encoding: gzip` and `Vary: accept-encoding`, that a client with
`Accept-Encoding: identity` gets the plain file, that an aggregated file says
`public, max-age=31536000`, and that `defaultSkin.css` says `public, max-age=0` and answers 304 to
its ETag. With `precompressed` set to `false` in `web.xml` (not committed), two of its tests fail:
the `.gz` check (it found a stale date, since removed from the check) and the gzip one
(`expected:<gzip> but was:<null>`).

The harness in `resource-server-copy/harness/` measures before and after in the same embedded
Tomcat 9.0.124, with connector compression on. "before" is the integration branch: the 1.5.3 page
cache, then the 1.5.3 expires filter, configured as `cacheContext.xml` and `ehcache.xml` configure
them there. "after" is this branch: the copied expires filter and the `default` servlet from this
branch's `web.xml`. The files are this build's. Second request of each pair, local loopback, JDK
21:

| File, client | before | after |
| --- | --- | --- |
| aggregated JS, gzip | 29,027 bytes gzip; `Cache-Control: max-age=0`; `Expires` = now; `ETag: "<cache time ms>"`; `Last-Modified` = cache time | 29,027 bytes gzip; `public, max-age=31536000`; `Expires` + 1 year; `ETag: W/"130606-<file ms>"`; `Last-Modified` = file date; `Vary: accept-encoding` |
| aggregated JS, identity | 130,606 bytes; headers as above | 130,606 bytes; headers as above |
| aggregated CSS, gzip | 272 bytes gzip; as the JS | 272 bytes gzip; as the JS |
| `defaultSkin.css`, gzip | 60,962 bytes gzip; `max-age=0`; `Expires` = now; strong ETag | 60,962 bytes gzip; `public, max-age=0`; `Expires` = now; weak ETag; `Vary: accept-encoding` |
| `defaultSkin.css`, identity | 512,520 bytes | 512,520 bytes |

Every conditional request with the ETag and the date answered 304. The page cache's gzip and the
`.gz` file have the same size, since both use Java's default deflate level. Requests per second,
gzip, the last of 3 rounds, 1 thread and 8 threads:

| File | before | after |
| --- | --- | --- |
| `defaultSkin.css` | 3,134 / 13,019 | 3,132 / 13,260 |
| aggregated JS | 4,895 / 16,454 | 5,381 / 16,416 |

With `precompressed=false` (seeded, not committed), "after" sends `defaultSkin.css` as 512,520
bytes and the JS as 130,606 bytes to a client that accepts gzip, as the spike found for files over
48 KB.

## For the coordinator: checks in a running portal

uPortal-start builds the uPortal branch with the same name. Please push an empty-diff
uPortal-start branch `refactor/resource-server-copy` (or run these locally), and send me the output.

1. On the integration tip (uPortal-start `feat/uportal-6`), after `portalInit` and `tomcatStart`
   on JDK 11:

   ```sh
   base=http://localhost:8080
   curl -s "$base/uPortal/f/welcome" | grep -oE '/uPortal/media/skins/[^"]+\.(css|js)' | sort -u > /tmp/skin-urls
   cat /tmp/skin-urls
   for u in $(cat /tmp/skin-urls); do
     for enc in gzip identity; do
       curl -s -o /dev/null -H "Accept-Encoding: $enc" "$base$u"
       echo "== $u $enc"
       curl -s -o /tmp/body -D - -H "Accept-Encoding: $enc" "$base$u" | tr -d '\r' \
         | grep -iE '^(HTTP|cache-control|expires|etag|last-modified|vary|content-encoding|content-length|transfer-encoding)'
       wc -c < /tmp/body
     done
   done
   u=$(grep aggr.min.js /tmp/skin-urls | head -1)
   time (for i in $(seq 500); do curl -s -o /dev/null -H 'Accept-Encoding: gzip' "$base$u"; done)
   ```

   Also send the `compression`, `useSendfile` and `sendfileSize` settings of the HTTP connector in
   `.gradle/tomcat/conf/server.xml`, and the `default` servlet in `.gradle/tomcat/conf/web.xml`.
2. The same on `refactor/resource-server-copy` after `tomcatStop`, `tomcatDeploy`, `tomcatStart`.
   Check in `.gradle/tomcat/webapps/uPortal/` that the `.gz` files are there and that
   `WEB-INF/lib` has no `resource-server-*.jar`.
3. The HTTP replay: run `tests/replay` against 5.17 on the integration tip first and look at what
   it records for the aggregated files and `defaultSkin.css`. If 5.17 and the tip show the
   one-year `Cache-Control` already, another filter is at work, and the harness result needs a
   second look. Tell me before registering anything.

### Differences for the replay to register

The 5.17 fixtures fetch 5 scripts and stylesheets from uPortal itself, and no aggregated file and
no web component module. 5.17 sent the same headers for all 5: `Cache-Control: max-age=0`, gzip, a
strong 13-digit ETag, and no `Vary` (the page cache's answers). `Expires` and `Last-Modified` are
masked as dates, and an ETag is compared by strength and length only.

`0002-test-replay-...patch` adds 9 entries, 3 headers for each of 3 URL groups, each limited to
status 200, all `visible`, with the UPGRADING-6.0 heading "The resource-server classes are part of
uPortal, and the page cache is gone":

| URL group | `Cache-Control` | `Vary` | `ETag` |
| --- | --- | --- | --- |
| `/uPortal/media/skins/respondr/*.css` (`defaultSkin.css`) | `max-age=0` to `public, max-age=0` | none to `accept-encoding` | `"{hash:13}"` to `W/"{hash:<n>}"` |
| `/uPortal/webjars/*` (`jstree.min.js`) | the same | the same | the same |
| `/uPortal/scripts/*.js` (`portal-analytics.js`, `session-timeout.js`) | the same | the same | the same |

`Content-Encoding` stays gzip: from the `.gz` for the first two groups, and from the connector's
compression for the small scripts. A one-year `Cache-Control` on any of these paths matches no
entry and fails the replay. `/uPortal/scripts/search/autosuggestHandler.js` is gone with the
Search portlet (its status already differs). The entries leave it out. Checked with the
replay's own `loadRegistry` against this branch's UPGRADING-6.0: no problems, and each expected
difference matches exactly one entry.

### Before and after, for the owner

With aggregation on (the default), for the scripts and stylesheets that uPortal serves itself:

| | 5.17 and the integration branch | This branch |
| --- | --- | --- |
| Who answers | the page cache, from memory | Tomcat, from the file or its `.gz` |
| Aggregated skin files (names change with their content) | checked again on every page view (`max-age=0`) | kept for a year (`public, max-age=31536000`) |
| Web component modules (names change with their content) | checked again on every page view | kept for a year |
| `defaultSkin.css`, jstree, uPortal's scripts, other library files | checked again on every page view (`max-age=0`) | the same, written `public, max-age=0` |
| Compression for a browser that accepts gzip | yes | yes, from the `.gz` written at build time (or on the fly for files under 48 KB) |
| Compression for a client that doesn't accept gzip | the plain file | the plain file |
| `Vary: accept-encoding` | not sent | sent (not on a 304) |
| ETag | strong, the time the page cache stored the response | weak, the file's length and date |
| Last-Modified | the time the page cache stored the response | the file's date |
| Speed (embedded Tomcat 9, 8 threads) | about 13,000 requests a second for `defaultSkin.css` | about the same |

With aggregation off, nothing changes in `Cache-Control`. A file with a `.gz` now goes out
compressed with `Vary: accept-encoding`, where it went out plain.

## uPortal-start patches

`.claude/modernization/handoff/resource-server-copy/` holds 2 patches, written against uPortal-start
`feat/uportal-6` at `56c8c36c99` (from the files on the reference branch
`refactor/resource-server-copy-handoff`). `git am` applies them to a copy of those files.

1. `fix(skin): write the gz of skin files the overlay compiles or replaces`
   * `buildSrc`: `PrecompressedFiles` rewrites the `.gz` of each script and stylesheet in a
     directory and deletes orphans, writes a `.gz` for each overlay file that replaces an upstream
     file with a `.gz`, and lists the `.gz` entries of a WAR that don't unzip to their file or
     have none. `PrecompressedFilesTest` (JUnit 5, in `:buildSrc:test`, which CI runs) seeds a
     stale and an orphan copy. Its 4 tests pass here, run with the JUnit console launcher. With
     the content comparison removed, `findsAStaleAndAnOrphanCopy` fails (`expected: <2> but was:
     <1>`).
   * `overlays/uPortal/build.gradle`: `precompressSkinFiles` runs after the skins are compiled and
     before `war` and `skinDeployFiles`. `precompressReplacedFiles` writes its `.gz` files into a
     directory that the WAR reads before the upstream WAR (`WarOverlayPlugin` keeps the first copy
     of a path). `verifyPrecompressedFiles` checks `uPortal.war`, and `check` and `tomcatDeploy`
     depend on it. In a minimal Gradle 9.8 project with the configuration cache on, an overlay file
     replacing `jstree.min.js` got a new `.gz` in the WAR and the check passed. Without the
     rewritten copy the check failed with "webjars/jstree/dist/jstree.min.js.gz: doesn't unzip to
     webjars/jstree/dist/jstree.min.js". I couldn't build uPortal-start itself here.
2. `test(replay): register the headers of skin files without the page cache`: the 9 entries above.

## Review of 58f7322

The review by session `01R6xxMosMGptuNL4rHpVsAC` found 2 must-fix, 2 should-fix and 4 small points.
Commit 5 answers the uPortal side. The uPortal-start side is a patch set under
`.claude/modernization/handoff/resource-server-copy/`, for the coordinator to apply.

1. **Stale `.gz`** (must-fix). Tomcat 9.0.124 sends `<file>.gz` whenever it exists and takes the
   ETag and Last-Modified from `<file>`. uPortal-start's overlay unpacks uPortal's WAR, `.gz` files
   included, and compiles a site's skins over `<skin>.css`. A site's own `defaultSkin.scss` would
   then send uPortal's `defaultSkin.css.gz` to gzip browsers. Fixed in the uPortal-start patch: one
   step after the skins are compiled and copied rewrites the `.gz` of each `.css` and `.js` the
   overlay compiles or replaces, and deletes a `.gz` whose file is gone or newer, with a check
   that fails on a `.gz` that is older than its file or doesn't unzip to it. In uPortal,
   `compressSkinFiles` deletes a `.gz` whose file is gone (`buildLeavesNoGzipCopyWithoutItsFile`
   fails on a seeded orphan and passes after the build), and UPGRADING-6.0 says a replaced file
   needs its `.gz` rewritten or deleted.
2. **Replay** (must-fix). The intended-differences entries are in the uPortal-start patch set.
3. **Site skins without a `.gz`** (should-fix). The same uPortal-start step writes them. UPGRADING no
   longer says a skin of your own gets one from uPortal's build.
   The replay fixtures showed that pages load `/uPortal/webjars/jstree/dist/jstree.min.js`
   (142 KB) from uPortal itself, since `common_skin.xml` marks it `resource="true"`. The page cache
   compressed it too. `compressSkinFiles` now also writes a `.gz` for each local `resource="true"`
   entry of `skin.aggr.xml` that exists in the skin directory.
4. **Aggregation off** (should-fix). A file with a `.gz` now goes out compressed with
   `Vary: accept-encoding` with aggregation off too. Before, the page cache did nothing then and
   `defaultSkin.css` went out plain (512 KB). UPGRADING says so.
5. **304 without `Vary`.** Tomcat's 304 answer doesn't repeat `Vary`. RFC 9110 says a 304 should
   send the `Vary` a 200 would. Caches keep the `Vary` of the stored 200 response, so this costs
   nothing in practice. UPGRADING mentions it.
6. **License headers** on the copy and check scripts and on the harness files.
7. **NOTICE** lists the copied resource-server code as source code in uPortal, and no longer lists
   the API and Utilities jars.
8. **commons-compress.** The WAR had 1.28.0 only because resource-server-core asked for it.
   On the branch's first base uPortal declared 1.27.1 (`commonsCompressVersion`), so a constraint
   in uPortal-webapp kept 1.28.0 in the WAR. Landing 18 raised `commonsCompressVersion` to 1.28.0,
   so the replay onto it (`-r2`) drops the constraint and its property: the WAR gets 1.28.0 from
   uPortal-io-core. The runtime classpath now differs from the tip's only by the jars that left.

## Replay onto landing 18

Landing 18 brought `refactor/cache-api`, and the first branch no longer applied. The replay
(`refactor/resource-server-copy-r2`, on `268d797`) keeps both topics' intent. It changes these:

* **Commit 1.** `CachingResourceLoaderImpl`, `RenderingPipelineConfiguration` and
  `CachingResourceLoaderImplTest` conflicted on imports only. cache-api replaced the Ehcache
  imports with `CacheLookup` and Spring's `Cache`. This topic replaced the
  `org.jasig.resourceserver` imports with the copied classes. The resolution keeps cache-api's
  imports and code and swaps each `org.jasig.resourceserver` import for the copied class.
* **Commit 2.** cache-api added `cluster-cache-modes.txt`, which `ClusterCacheInvalidationTest`
  checks against every cache in `ehcache.xml`. It listed
  `ConfigurablePageCachingFilter.PAGE_CACHE` as `local`, so the 3 tests of that class failed once
  the cache was gone. Commit 2 now also removes that line. The commit message says so, and no longer
  says that commons-compress drops to 1.27.1.
* **Commit 3.** `UPGRADING-6.0.md` conflicted because both topics add a section after the same
  one. Both sections stay: "Portlet WARs are transformed from javax to jakarta" first, then this
  topic's.
* **Commit 5.** Landing 18 raised `commonsCompressVersion` to 1.28.0. The constraint that kept
  1.28.0 in the WAR and its property `commonsCompressWarVersion` are no longer needed, so the
  replay drops them. Point 8 of the review, the commit message and the proposed LOG row say so.
* **uPortal-start.** The coordinator applied the 2 patches unchanged with `git am -3` on
  `86a35f05c8`, as `refactor/resource-server-copy-r2` at `ff36873752`.

On the replay, the tests of uPortal-utils-core, uPortal-io-jaxb, uPortal-web, uPortal-rendering and
uPortal-webapp pass, `spotlessCheck` and `spotbugsMain` pass, `check-copy.sh` finds the copies equal
to resource-server 1.5.3, and the commit message and Vale checks pass.

## Where other topics touch this one

* `refactor/cache-api` (landed in 18) moves the Ehcache callers. The page cache filter took the Ehcache 2
  `cacheManager` bean in `cacheContext.xml`. That use is gone here, so their list can drop it. The
  freeze store count for Ehcache 2 doesn't change (335 to 335), because the filter's use was in
  XML only.
* `feat/l2-regions` edits `ehcache.xml` and `ehcache-no-jgroups.xml`. This branch removes only the
  `ConfigurablePageCachingFilter.PAGE_CACHE` entry and its comment from each, between the
  `PortletEntityImpl.idParseCache` and `CachingResourceLoader` entries. A merge conflict there means
  keeping both edits.

## How to repeat

* Maven Central answers 429 here. All builds used Google's mirror through an init script outside
  the repository (agent guide, section 8).
* The copy check: `docs/developer/modernization/notes/resource-server-copy/check-copy.sh` from the
  repository root.
* The harness: `./gradlew :uPortal-webapp:war`, then `harness/prepare-webroot.sh`, then
  `../../../../../gradlew -p harness run` (`-Pmode=after` for one mode). It reads the `default`
  servlet from `uPortal-webapp/src/main/webapp/WEB-INF/web.xml` and needs the compiled classes of
  uPortal-utils-core and uPortal-io-jaxb.

## CI runs

On the first branch's head `5731a8e`:

* uPortal CI 47543718542 failed in the JDK 25 job on 4 uPortal-events time zone tests, as on
  every branch that day. That is MOD-I450, fixed by landing 14.
* uPortal DB integration 47543718548 failed before its tests, on a 429 from Maven Central.
* uPortal DB copy tool 47543718474 passed.
* uPortal-start CI 47543782810 passed. Its Integration and HTTP replay runs were still queued when
  landing 18 made the branch stale.

The runs of the `-r2` branches in both repositories are the coordinator's.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I541 | The 14 resource-server 1.5.3 classes uPortal used are copied into uPortal. 7 are in `org.apereo.portal.utils.web.resource` (uPortal-utils-core), and `check-copy.sh` checks them against the sources jars. The `skin.xml` model is generated from `skin-configuration-v1.2.xsd` in uPortal-io-jaxb with the same members. `CopiedResourceServerClassesTest` compares each with the original. The aggregation system property keeps its old name. |
| MOD-I542 | resource-server-api was what put the JAXB runtime `jaxb-impl` 2.3.3 in the WAR. Without it person-directory's 2.2.7 wins, so uPortal-utils-core now declares 2.3.3. |
| MOD-I543 | The resource-server page cache is removed. The build writes `.gz` copies of the aggregated files and the compiled skin CSS, and `web.xml` turns on the default servlet's `precompressed`. In an embedded Tomcat 9 the responses are the same size and as fast as with the page cache. The aggregated files now send `public, max-age=31536000`, a weak ETag and `Vary: accept-encoding` instead of the page cache's `max-age=0`. Other scripts and stylesheets keep `max-age=0`. Unconfirmed in a running portal. |
| MOD-I544 | The rs taglib, resource-server-core, ehcache-web 2.0.4 and esbuild-java-bundle leave the WAR. The WAR keeps commons-compress 1.28.0, which uPortal now declares. |
| MOD-I545 | Tomcat's `precompressed` sends `<file>.gz` whenever it exists, without comparing it with `<file>`, and with `<file>`'s ETag and Last-Modified. A skin file compiled or edited over one of uPortal's must have its `.gz` rewritten or deleted. uPortal's build deletes a `.gz` without its file, and uPortal-start's overlay rewrites the `.gz` of each file it compiles or copies. |
