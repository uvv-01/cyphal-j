# Third-Party Notices and License Inventory

This file records the third-party components identified in the Cyphal-J build and DSDL proof-of-concept configuration as of 2026-12-01. It is an inventory aid, not a substitute for each component's license text or a complete software bill of materials.

## Java build and test tooling

| Component | Version | Scope | License | Distribution note |
|---|---:|---|---|---|
| JUnit Jupiter | 5.14.3 | Maven test scope | Eclipse Public License 2.0 | Test dependency; not intended in the Cyphal-J runtime JAR |
| Apache Maven Clean Plugin | 3.5.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Resources Plugin | 3.5.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Compiler Plugin | 3.16.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Surefire Plugin | 3.6.1 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven JAR Plugin | 3.5.1 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Enforcer Plugin | 3.6.3 | Build plugin | Apache-2.0 | Build-time only |

| Apache Maven Wrapper scripts and bootstrap JAR | 3.3.4 | Build-time bootstrap | Apache-2.0 | Upstream Apache scripts; wrapper JAR downloaded on first use and checksum-verified |
| Apache Maven distribution | 3.9.16 | Build-time tool | Apache-2.0 | Downloaded by wrapper; not part of the Cyphal-J runtime artifact |

Maven plugins and the wrapper have their own transitive dependencies. Their licenses govern the tools and their distributions; they are not automatically runtime dependencies of the Cyphal-J artifact. Recheck plugin and wrapper dependency metadata before redistributing build-tool bundles.

## DSDL proof-of-concept toolchain

| Component | Version | Scope | License | Distribution note |
|---|---:|---|---|---|
| PyDSDL | 1.25.0 | Build-time parser/model | MIT | Not a Java runtime dependency |
| Nunavut | 3.1.1 | Build-time generator/tooling experiment | MIT | Not a Java runtime dependency |
| Jinja2 | 3.1.6 | Build-time template engine | BSD-3-Clause | Not a Java runtime dependency |
| MarkupSafe | 3.0.4 | Build-time template dependency | BSD-3-Clause | Not a Java runtime dependency |

Nunavut's own distribution documents its bundled Jinja2 and MarkupSafe components and their BSD 3-clause licensing. Cyphal-J does not vendor those upstream projects in this repository.

## Protocol and specification materials

- The Cyphal Specification is published under Creative Commons Attribution 4.0 International (CC BY 4.0). This repository's Apache-2.0 project license does not relicense the specification.
- Third-party regulated DSDL namespaces and vendor-specific data types may carry separate licensing and attribution terms. Review the exact source repository and license before adding or redistributing them.
- The Cyphal and OpenCyphal names and marks are not granted under the Cyphal-J project license.

## Maintenance rules

1. Re-run a dependency/license inventory whenever Maven or Python dependencies change.
2. Inspect transitive dependencies, not just direct dependencies.
3. Keep test/build-only dependencies separate from runtime dependencies.
4. Do not copy third-party source, templates, specification text, DSDL definitions or generated output into the repository without recording provenance and license.
5. Add or update NOTICE material when a redistributed component's terms require it or when the project intentionally adopts a NOTICE file.
6. Verify the exact license file and release tag for the exact dependency version being used before a public release.

Last reviewed: 2026-12-01.
