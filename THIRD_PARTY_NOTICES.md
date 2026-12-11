# Third-Party Notices and License Inventory

This file records the third-party components identified in the Cyphal-J build, test/benchmark, and DSDL tooling configurations. It is an inventory aid, not a substitute for each component's license text or a full SBOM.

## Java runtime dependencies

Cyphal-J (`io.github.uvv-01:cyphal-j`) has **zero external Java runtime dependencies** and requires only the standard Java 8 `java.base` module (verified with `jdeps --print-module-deps`).

## Java build, test, and benchmark tooling (not shipped in runtime JAR)

| Component | Version | Scope | License | Distribution note |
|---|---:|---|---|---|
| JUnit Jupiter | 5.14.3 | Maven `test` scope | Eclipse Public License 2.0 (EPL-2.0) | Test framework only; excluded from runtime JAR |
| OpenJDK JMH (`jmh-core`, `jmh-generator-annprocess`) | 1.37 | Maven `test` scope | GNU GPL v2 with Classpath Exception | Microbenchmark harness only; excluded from runtime JAR |
| Apache Maven Clean Plugin | 3.5.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Resources Plugin | 3.5.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Compiler Plugin | 3.16.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Surefire Plugin | 3.6.1 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven JAR Plugin | 3.5.1 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Source Plugin | 3.3.1 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Javadoc Plugin | 3.11.2 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Assembly Plugin | 3.7.0 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Install Plugin | 3.1.4 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven Enforcer Plugin | 3.6.3 | Build plugin | Apache-2.0 | Build-time only |
| Apache Maven GPG Plugin | 3.2.7 | `release` profile plugin | Apache-2.0 | Build-time only |
| Codehaus `exec-maven-plugin` | 3.5.0 | Optional `dsdl-codegen` profile | Apache-2.0 | Build-time only |
| Codehaus `build-helper-maven-plugin` | 3.6.0 | Optional `dsdl-codegen` profile | Apache-2.0 | Build-time only |
| Apache Maven Wrapper & distribution | 3.3.4 / 3.9.16 | Build-time bootstrap | Apache-2.0 | Downloaded checksum-verified; not in runtime JAR |

## Build-time DSDL code-generation toolchain (not required at Java runtime)

| Component | Version | Scope | License | Distribution note |
|---|---:|---|---|---|
| PyDSDL | 1.25.0 | Build-time DSDL parser/model | MIT | Listed in `requirements.lock`; not bundled or needed at runtime |
| Jinja2 | 3.1.6 | Build-time codegen templates | BSD-3-Clause | Listed in `requirements.lock`; not bundled or needed at runtime |
| MarkupSafe | 3.0.4 | Jinja2 transitive dependency | BSD-3-Clause | Listed in `requirements.lock`; not bundled or needed at runtime |
| Nunavut | 3.1.1 | Pinned toolchain lock (`tools/dsdl-java-poc` probe) | MIT | Not bundled and not required by `cyphal-j` runtime |

## Interoperability test peer (external test dependency only)

| Component | Version / Pin | Scope | License | Distribution note |
|---|---|---|---|---|
| OpenCyphal `libcanard` | v4.0.0 (`d362f195c074f37056dfe5aef33e4558da3cd53a`) | Local `vcan0` / optional CI interop peer | MIT | Not bundled in `cyphal-j`; checked out externally during C/Java `vcan0` tests |

## Protocol and specification materials

- The Cyphal Specification is published under Creative Commons Attribution 4.0 International (CC BY 4.0). This project's Apache-2.0 license does not relicense the specification.
- Third-party regulated DSDL namespaces and vendor-specific DSDL definitions remain subject to their own licenses and attribution terms.
- The Cyphal and OpenCyphal names and marks are not granted under the Cyphal-J project license.

Last reviewed: 2026-12-07.
