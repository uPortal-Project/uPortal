# uPortal-pluto: Apache Pluto 2.1.0-M3 in uPortal's tree

uPortal runs portlets in [Apache Pluto](https://portals.apache.org/pluto/)
2.1.0-M3, a JSR-286 (Portlet 2.0) container, and compiles against the Java
Portlet API 2.1.0. Apache Portals moved to the Attic in 2025. There will be no
Pluto release for Jakarta EE, so uPortal keeps the source of the Pluto artifacts
it uses here, moved to `jakarta.servlet`.
[ADR 0011](../docs/developer/adr/0011-keep-portlet-mvc-and-pluto-in-uportal-and-transform-portlet-wars.md)
has the reasons.

## What is here

| Module | Imported from (Maven Central) | Goes into |
| --- | --- | --- |
| `uPortal-pluto-portlet-api` | `org.apache.portals:portlet-api_2.1.0_spec:1.0` | Tomcat `shared/lib` |
| `uPortal-pluto-container-api` | `org.apache.portals.pluto:pluto-container-api:2.1.0-M3` | Tomcat `shared/lib` |
| `uPortal-pluto-container-driver-api` | `org.apache.portals.pluto:pluto-container-driver-api:2.1.0-M3` | Tomcat `shared/lib` |
| `uPortal-pluto-taglib` | `org.apache.portals.pluto:pluto-taglib:2.1.0-M3` | Tomcat `shared/lib` |
| `uPortal-pluto-container` | `org.apache.portals.pluto:pluto-container:2.1.0-M3` | uPortal's `WEB-INF/lib` |
| `uPortal-pluto-portal-driver` | `org.apache.portals.pluto:pluto-portal-driver:2.1.0-M3` | uPortal's `WEB-INF/lib` |

These are all the Pluto artifacts uPortal and uPortal-start use, apart from
`pluto-util` (uPortal-start's build only, to rewrite portlet `web.xml` files)
and the `pluto-testsuite` WAR.

## Provenance

Each module started as the contents of the artifact's official `-sources` jar:
`.java` files and `package.html` in `src/main/java`, everything else (including
the upstream `META-INF/LICENSE` and `META-INF/NOTICE`) in `src/main/resources`.
Left out: `META-INF/MANIFEST.MF` and `META-INF/DEPENDENCIES`, which Maven
generated, and the portlet API's `META-INF/NOTICE.vm`, a Maven template.
`.gitattributes` stores the files byte for byte (the portlet API sources have
CRLF line endings).

| `-sources` jar | SHA-1 | SHA-256 |
| --- | --- | --- |
| `portlet-api_2.1.0_spec-1.0-sources.jar` | `889fe77cb728c3b78939d52d9214e7b04c49daac` | `139b4e6d1cb944553a06dca2119566f13cd2dcc09282bce54ce9041a2b451d1b` |
| `pluto-container-api-2.1.0-M3-sources.jar` | `75bc9540f4a689122e0c1d9fd45b4128d4b04324` | `b5d91c25c0bab73f428fec172dd9dff74b40659828ba9358c9fa53b96e0508c9` |
| `pluto-container-driver-api-2.1.0-M3-sources.jar` | `8bc24be42ba27dc0e5ead1220b8a941c25389c2d` | `521de17a87268750e8bff2b3c3135a8a2cb7e06f194eb8504f4ded4e880105a2` |
| `pluto-container-2.1.0-M3-sources.jar` | `dfee63bcc1375394a7f2e4afde24728ad0cc5109` | `94a6c6768e6537e845e5403922763cff359f3454d36e61b4075b5e953e1d8301` |
| `pluto-portal-driver-2.1.0-M3-sources.jar` | `e04c8342ee148dbf6088d33f272a47d6fb9397e0` | `fa921c32fa1ae7ef06691ed01f4aab400f03c5717986badf444ba48bc6a08986` |
| `pluto-taglib-2.1.0-M3-sources.jar` | `88f2a60d99b3c20e1402d9a632f77b0c112f4eb6` | `7ec3161dc7f1b5699ef97b9ac00e46c1f13e5d4d6229bca96717c20783ad09a7` |

The SHA-1 values match the `.sha1` files on repo1.maven.org. The jars'
PGP signatures verify against the
[Apache Pluto KEYS](https://archive.apache.org/dist/portals/pluto/KEYS)
(Eric Dalquist for Pluto, David Sean Taylor for the portlet API), except
`pluto-portal-driver-2.1.0-M3-sources.jar`, which Central has no signature for
(its binary jar's signature verifies).

The tests in `src/test/java/org/apache/pluto` of the container and the portal
driver come from Pluto's source release on Maven Central,
`org.apache.portals.pluto:pluto:2.1.0-M3` (`source-release.zip`), because the
`-sources` jars have no tests. Its SHA-1 is
`2bf71a47e21905c3acfbc5edf3827b910edb228d` and its SHA-256
`21f8605a265e2558d1efe295b513ffc3de77b6293fbc86ebaf345458971f834f`. Its PGP
signature verifies too. The other four modules have no tests upstream.
`PortletRequestImplTest` is left out: its only real test is switched off
upstream. Tests in `org.apereo.portal.pluto`, and
`PortletServletRegistrationTest`, are uPortal's own. The imported tests were
JUnit 3 and 4, and run on JUnit Jupiter now.

[`expected-import.diff`](expected-import.diff) has every difference between
those files and `src/main/java` and `src/main/resources` of the six modules and
the imported tests, so it lists uPortal's changes. It doesn't cover the build
files and uPortal's own tests. `./verify-import.sh` downloads the six jars and
the source release again, checks their SHA-256, and compares the differences
with that file. The workflow `Vendored sources` runs it
when this module changes. It fails with status 1 when the differences aren't the
recorded ones. A failed download gives 2, a wrong checksum 3 and a `diff` that
isn't GNU diff 4, and then nothing was compared. `--print` shows the
differences, and `--update` records them.

## How it is built

* **Dependencies:** each module declares the dependencies, scopes and
  exclusions of its upstream POM (`provided` → `compileOnly`, `compile` →
  `api`), with uPortal's version where uPortal has one (Spring, SLF4J,
  Commons IO, JSP API, JAXB) and a version of its own otherwise
  (`plutoJstlApiVersion`, `plutoJstlVersion` and `plutoStaxVersion` in
  `gradle.properties`).
* **Jakarta:** upstream uses `javax.servlet`, `javax.xml.bind` and JSTL 1.1.
  This copy uses the Jakarta releases of these APIs. `javax.portlet` keeps
  its name. CC/PP support is gone, because its API has no Jakarta release:
  the request attribute `javax.portlet.ccpp` is always null. Methods that
  Servlet 6 removed are gone from the request and response wrappers.
* **Servlet 6.1:** the code compiles against the Servlet API that the rest of
  uPortal uses (`servletApiDependency`). Upstream used 2.4. The three
  `ServletOutputStream` subclasses have `isReady` (always true) and
  `setWriteListener` (throws `IllegalStateException`), which Servlet 3.1 added:
  a portlet's output stream has no non-blocking mode.
  `HttpServletPortletResponseWrapper` guards `setContentLengthLong`, also from
  Servlet 3.1, as it does `setContentLength`. The new forms of `sendRedirect`
  and `setCharacterEncoding` in Servlet 6.1 follow the rules of the older ones.
* **Resource filtering:** Pluto's Maven build filled in the placeholders of
  the portal driver's `pluto-configuration.properties` (container name and
  version, Portlet spec version), which `PortletContext.getServerInfo()`,
  `getMajorVersion()` and `getMinorVersion()` report. The `-sources` jar keeps
  the placeholders, so `processResources` fills in Pluto's values
  (`PlutoContainerInfoTest` checks them). Maven also gave two XML resources a
  final newline, which doesn't matter.
* **Java 8:** it compiles with `--release 8`. The code predates JDK 9, which
  changed `NamespaceContext.getPrefixes` to return `Iterator<String>`, so it
  doesn't compile against the Java 11 API. Upstream's jars have Java 5 bytecode.
* **Static analysis:** Spotless and Error Prone (with NullAway) skip these
  modules. The code keeps its upstream formatting and stays diffable. SpotBugs
  runs with one baseline per module in `config/spotbugs/baseline/`, as for the
  rest of uPortal, so changes can't add findings.
* **Bugs of Pluto fixed here:** the ones that `MOD-I350` in the
  [change register](../docs/developer/change-register.md) names, and the
  attribute `cacheability` of `<portlet:resourceURL>`. Pluto's tag had only a
  misspelled setter for it, so a JSP that used it didn't compile. It takes
  `FULL`, `PORTLET` and `PAGE`, or the values of these constants of
  `ResourceURL`.
* **Bugs of Pluto that stay:** two tests show what Pluto does, which isn't
  what it should do. For a servlet that is unavailable for good, the portlet's
  `UnavailableException` has -1 seconds, and `isPermanent()` is false
  (`PortletInvokerServiceTest`). A portlet that says it is unavailable for some
  seconds is destroyed and stays out of service
  (`PortletServletRegistrationTest`).
* **Published as** `org.jasig.portal:uPortal-pluto-*` with uPortal's version.
  uPortal's own POMs depend on these instead of the Apache artifacts.

## Changing this code

Changes follow these rules:

1. Change the code only for what uPortal needs: `jakarta.servlet`, and bug or
   security fixes. Make each change its own commit, and say in it that it
   changes imported Pluto code.
2. Keep the `org.apache.pluto` and `javax.portlet` package names. Portlet
   WARs and uPortal-start's `shared/lib` rely on them.
3. Keep the Apache license headers. The Apache License 2.0 (section 4(b))
   requires a prominent notice in each modified file that it was
   changed. So a changed file has the comment
   `Changed by uPortal (see uPortal-pluto/README.md)` below the header.
   `verify-import.sh` fails for a changed file without it.
4. Keep the upstream formatting, so `expected-import.diff` has only the
   real changes.
5. Run `./verify-import.sh --update`, and commit `expected-import.diff` with
   the change.
