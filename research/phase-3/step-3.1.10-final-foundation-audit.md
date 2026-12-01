# Step 3.1.10 — Phase 3.1 Final Foundation Audit

**Project:** Cyphal-J  
**Status:** Audit performed; final hosted verification and integration into main pending  
**Verdict:** CONDITIONAL GO pending all CI jobs and merge of the consolidated foundation PR

## Audit scope

This audit reviews the complete Phase 3.1 foundation from Java compatibility and repository structure through Maven/CI, development documentation, licensing, Maven Wrapper and cross-platform DSDL generator reproducibility. It does not audit or validate a production Cyphal protocol implementation because production protocol code has not started.

## 1. Java compatibility and project structure

- Portable Java source/API and bytecode baseline: Java 8 (`maven.compiler.release=8`).
- Build/test runtime: JDK 17 or JDK 21.
- Maven Enforcer requires JDK 17+ and Maven 3.9.6+.
- Project is a single-module Maven JAR project with provisional coordinates.
- JUnit Jupiter is test-scoped.
- Java compatibility test checks class-file major version 52.

**Finding:** Configuration is internally consistent. It does not establish execution on an actual Java 8 runtime, MicroEJ, JamaicaVM or embedded hardware.

## 2. Build and dependency boundaries

- Root POM declares Java release 8 and Apache-2.0 project license metadata.
- Maven plugins and test dependencies are pinned.
- DSDL Python tooling is isolated under `tools/dsdl-java-poc/` and is not a Java runtime dependency.
- No DSDL generation is wired into the Maven lifecycle yet; this remains a separate build-time research tool.

**Finding:** The current build foundation is appropriately small. Dependency/license inventory is point-in-time and must be refreshed when dependencies change.

## 3. Maven Wrapper and integrity

- Apache Maven Wrapper scripts 3.3.4.
- Maven distribution 3.9.16.
- Maven distribution SHA-256 pinned.
- Wrapper bootstrap JAR SHA-256 pinned.
- No wrapper JAR binary committed; first use downloads it from Maven Central and verifies its checksum.
- Unix script is executable (Git mode 100755); Windows launcher is a normal command script.
- Linux CI uses `./mvnw`; Windows CI uses `.\mvnw.cmd`.

**Finding:** Build-tool versions and download integrity are pinned. First use still requires network access.

## 4. Cross-platform line endings and DSDL PoC

The earlier Windows clean-checkout test exposed CRLF/LF-only differences in generated Java. The repository now defines explicit attributes:
- Java and generated Java: LF.
- Python, DSDL, Jinja templates, YAML and shell: LF.
- Windows command scripts: CRLF.

CI now performs:
- pinned Python dependency installation on Ubuntu and Windows;
- DSDL generator execution;
- byte-for-byte Git diff check of generated Java;
- all four existing Python PoC tests on both operating systems.

**Finding:** The new Linux and Windows DSDL generator jobs have passed on the current PR head. This directly exercises the previously failing line-ending scenario and closes the Step 3.1.2 reproducibility condition.

## 5. CI coverage

Current workflow contains five jobs:
1. Maven Wrapper clean verification on Ubuntu/JDK 17.
2. Maven Wrapper clean verification on Ubuntu/JDK 21.
3. Maven Wrapper clean verification on Windows/JDK 17.
4. DSDL generator reproducibility and PoC tests on Ubuntu/Python 3.11.
5. DSDL generator reproducibility and PoC tests on Windows/Python 3.11.

GitHub Actions run 46717073453 completed successfully from a clean PR checkout. All five jobs passed: Ubuntu/JDK 17 Maven Wrapper, Ubuntu/JDK 21 Maven Wrapper, Windows/JDK 17 Maven Wrapper, Ubuntu DSDL generator/tests, and Windows DSDL generator/tests.

## 6. Documentation and governance

- README describes scope, Java compatibility, build and current limitations.
- BUILDING guide distinguishes Unix and Windows launchers.
- TESTING guide defines unit/component/integration/specification/interoperability/hardware evidence expectations.
- CONTRIBUTING guide requires wrapper use, provenance and test evidence.
- Architecture overview preserves the Java protocol/native CAN I/O boundary.
- ADR-009 records Java compatibility.
- ADR-010 records single-module Maven structure.
- ADR-011 records Apache-2.0 for original project-owned material.
- Third-party notices distinguish project license from the Cyphal Specification, DSDL definitions, dependencies and trademarks.

**Finding:** Documentation is substantially aligned with implementation. Apache-2.0 is a project decision, not legal advice, patent clearance, trademark clearance or relicensing of third-party materials.

## 7. Repository integration

The Phase 3.1 work was developed as stacked branches. The earlier PRs #6–#8 were merged into predecessor task branches, not directly into main. PR #12 consolidates Steps 3.1.4–3.1.9 for review and integration into main. It must not be treated as merged until GitHub confirms it.

## 8. Explicit remaining limitations

- No production CAN driver abstraction or protocol engine yet.
- No Cyphal CAN-ID encoder/decoder, CRC/Transfer-ID engine or transfer engine yet.
- No message or service API.
- DSDL PoC supports only the documented fixed-width integer subset (F1/F2).
- No actual Java 8 runtime execution.
- No MicroEJ/JamaicaVM execution.
- No board, controller or CAN hardware selected.
- No independent interoperability test.
- No measured memory, latency, throughput, determinism or power results.
- No research-paper experimental results yet.

These are Phase 3.2 onward and later evaluation work, not blockers to closing the foundation step.

## 9. Final acceptance gate

Phase 3.1 may be declared complete only when:
1. All five jobs in GitHub Actions run 46717073453 pass.
2. PR #12 was reviewed and merged into main as merge commit `7fb38c8c424e1630a54bb4a397ebf64042573555`.
3. The main branch was inspected and confirmed to contain the Java baseline, Maven structure, tests/CI, documentation, Apache-2.0 license, wrapper and line-ending rules.
4. No generated build outputs, wrapper binary or unrelated changes were included in the foundation PR.

## Verdict

**GO — Phase 3.1 is complete.** All five hosted CI jobs passed on PR #12, the PR was merged into main, and the resulting main tree was checked for the Maven project, license, wrapper, CI workflow and final audit record. No production protocol implementation or embedded conformance claim is made.
