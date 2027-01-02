# uPortal-spring-portlet: Spring Portlet MVC in uPortal's tree

Spring Framework 5 removed Portlet MVC, and Spring Web Flow 2.5 removed its portlet support. Some of
uPortal's own portlets still need both, so uPortal keeps the classes that it uses here. [ADR
0011](../docs/developer/adr/0011-keep-portlet-mvc-and-pluto-in-uportal-and-transform-portlet-wars.md)
has the reasons, and [ADR
0012](../docs/developer/adr/0012-replace-built-in-portlets-before-the-jakarta-switch.md) says when
they can go.

* `src/vendored` has the copied classes.
* `src/main` has uPortal's own extensions of them.
* `src/vendoredTest` has Spring's tests of the copied classes, and `src/test` has uPortal's own.

## Provenance

The files in `src/vendored` come from the official `-sources` jars on Maven Central. All of these
projects have the Apache License 2.0 (see [NOTICE](../NOTICE)).

| Artifact | Copied | Package here |
| --- | --- | --- |
| `org.springframework:spring-webmvc-portlet:4.3.30.RELEASE` | 68 files of `org.springframework.web.portlet` | `org.apereo.portal.spring.web.portlet` |
| `org.springframework.webflow:spring-webflow:2.4.8.RELEASE` | 13 files of `org.springframework.webflow.mvc.portlet` and `.context.portlet` | `org.apereo.portal.spring.webflow.mvc.portlet` and `.context.portlet` |
| `org.springframework:spring-web:4.3.30.RELEASE` | 4 files of `org.springframework.web.bind.annotation.support`, which Spring 5 removed | `org.apereo.portal.spring.web.bind.annotation.support` |
| `org.springframework:spring-webmvc:4.3.30.RELEASE` | `org.springframework.web.servlet.ViewRendererServlet`, which Spring 5 removed | `org.apereo.portal.spring.web.servlet` |
| `com.liferay.portletmvc4spring:com.liferay.portletmvc4spring.framework:5.3.4` | `com.liferay.portletmvc4spring.context.PortletSessionScope` | `org.apereo.portal.spring.web.portlet.context` |

| `-sources` jar | SHA-1 | SHA-256 |
| --- | --- | --- |
| `spring-webmvc-portlet-4.3.30.RELEASE-sources.jar` | `254f0c52116688e423d9e3b5a7cc7d1a85e59828` | `cf60c4f4d236ecfa5297ab4eb4fdc7ede8da4fc3ec0b5d09b4bbd1cec12aa754` |
| `spring-webflow-2.4.8.RELEASE-sources.jar` | `c171fd58620fa8278da8c95ad70e3762fc85f668` | `5e7640fd8d73682fbf5182738b1ebeb1c5fc70bedafcc7500f6c2580f9a4d181` |
| `spring-web-4.3.30.RELEASE-sources.jar` | `a21abc16f7fefa5b88ad456060ea456c05012442` | `7ffa9a03dd7e16f071d9ca69e2f58801aa0223651d3b299812a8a2a2d8ac7331` |
| `spring-webmvc-4.3.30.RELEASE-sources.jar` | `432f1b8ff1bb1e69337609e444d6d2f4b12e2315` | `cc2972a716f239f604b04cb43e0e435616d05b2e7f68393f6d0a6ac1005aaa56` |
| `com.liferay.portletmvc4spring.framework-5.3.4-sources.jar` | `bec19c14469fc698c3b6991952019e411e8131d7` | `cadfdc5a47409cfd82603435f34d69441777f9045d361d29be8aa457b4311708` |

The SHA-1 values match the `.sha1` files on Maven Central. The SHA-256 values were recorded in
December 2026, after the copy was made. The PGP signatures weren't checked.

### The tests

Maven Central has no tests of Spring Framework. The files in `src/vendoredTest` come from the tag
`v4.3.30.RELEASE` of [its repository](https://github.com/spring-projects/spring-framework), which is the
commit `8e0d8f99e258cb4a2dd8bc2632c9881c51ed02bb`. Their packages are renamed too.

* 15 of the 24 test classes of `spring-webmvc-portlet` are here. The other 9 are for classes that uPortal
  doesn't run.
* The mocks of the portlet API and some beans and base classes that the tests use are here as well.
* 10 classes of `spring-webmvc-portlet` itself are here only for the tests, such as
  `StaticPortletApplicationContext`. uPortal doesn't run them.
* The changes are for `jakarta.servlet`, for APIs that Spring removed after 4.3 (themes, the scope of
  the global session, a parameter of `WebBindingInitializer`) and for `CommonsPortletMultipartResolver`,
  which isn't copied. The tests were JUnit 4, and run on JUnit Jupiter now.

### The check

[`expected-import.diff`](expected-import.diff) has every difference between the upstream files, with
their packages renamed, and `src/vendored` and `src/vendoredTest`. It leaves out the notice of a
renamed file. The first lines count the files from each source. `./verify-import.sh` downloads the
jars and the tag, checks the SHA-256 of the jars and the commit of the tag, and compares the
differences with that file. The workflow `Vendored sources` runs it when this module changes.

## Changing a copied class

1. Change it only for what uPortal needs, such as a new version of Spring or of the Servlet API, or a
   bug or security fix.
2. Keep the upstream formatting. Spotless skips `src/vendored` and `src/vendoredTest`.
3. Have the comment `Changed by uPortal (see uPortal-spring-portlet/README.md)` below the license
   header of each changed file, also of a test. A file where only the names of packages changed has it
   too. `add_notice` in `.github/scripts/vendored-source.sh` has the place in files without a header. The
   Apache License 2.0 (section 4(b)) asks for a notice, and `verify-import.sh` fails without it.
4. Run `./verify-import.sh --update` and commit `expected-import.diff` with the change.
