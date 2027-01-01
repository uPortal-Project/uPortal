# Proposal: a list of components with each release

Security staff need the libraries of a release, to compare them with new vulnerabilities. A
software bill of materials (SBOM) answers that in a format that tools read. uPortal doesn't publish
one yet. This page is a proposal. The build hasn't changed.

Today a university can look at the dependency graph that the CI job `Submit dependency graph` sends to
GitHub, at `gradle.properties`, and at the jars in `WEB-INF/lib`.

## Comparison of the plugins

Both plugins ran on a copy of the code of 6.0 in December 2026, on four processor cores, with the
runtime libraries only.

| | CycloneDX | SPDX |
| --- | --- | --- |
| Plugin | [`org.cyclonedx.bom`](https://plugins.gradle.org/plugin/org.cyclonedx.bom) 3.6.1 | [`org.spdx.sbom`](https://plugins.gradle.org/plugin/org.spdx.sbom) 0.13.0 |
| Format | CycloneDX 1.6, JSON and XML | SPDX 2.3, JSON |
| Scope of the run | All modules in one file | `uPortal-webapp` |
| Entries | 317, of which 70 are uPortal's own modules | 248 |
| Size of the JSON file | 665 KB, 133 KB with gzip | 266 KB |
| Time for a first run, with downloads, compiling and other work on the machine | 160 seconds | 185 seconds |
| Time for a second run | 77 seconds | Not measured |

Two CycloneDX runs gave the same content apart from the serial number and the time. Of the 247
libraries from other projects, 7 have no license in the file and 3 have no checksum.

The CycloneDX file for `uPortal-webapp` was compared with the jars in the WAR. Each jar has an entry. The
file also lists HSQLDB, which the WAR doesn't contain.

## Recommendation

Use CycloneDX. One task writes a file for the whole build, and each jar in the WAR has an entry. SPDX is a good
second format if universities request it.

```groovy
plugins {
    id 'org.cyclonedx.bom' version '3.6.1'
}

allprojects {
    tasks.withType(org.cyclonedx.gradle.CyclonedxDirectTask).configureEach {
        includeConfigs = ['runtimeClasspath']
    }
}
```

`./gradlew cyclonedxBom` writes `build/reports/cyclonedx/bom.json`.

Publish it in two places:

* **Maven Central**, next to the WAR as `uPortal-webapp-<version>-cyclonedx.json`. The release signs
  it with the other files, and Maven Central doesn't delete releases.
* **The GitHub release**, as an attached file that people find without Maven.

Run the task in the release and in CI. A CI check can fail when the file and the jars in the WAR differ. This keeps the
file right without anyone reading it.

## Gaps in the file

* The JavaScript that the web components contain. `npm sbom --omit dev --package-lock-only` in
  `uPortal-webcomponents` gave 6 packages in 7 KB. It left out XState, which the components use at
  run time, and Bootstrap, which is listed for development. That list needs a check first.
* JavaScript in the skin that was copied into the repository.
* The bundled portlets and Tomcat, which uPortal-start adds. A university that builds a portal needs a
  list of its own `webapps` folder.

## Questions for the maintainers

1. Is CycloneDX alone enough?
2. Does it go to Maven Central, to the GitHub release, or both?
3. Does uPortal-start get a task that lists everything in a finished portal?
4. Does the project also state which known vulnerabilities don't affect uPortal (VEX), and who
   writes that?
