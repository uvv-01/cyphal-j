# Step 3.1.5 — Project Directory Structure

**Project:** Cyphal-J  
**Decision:** Single-module Maven library layout at repository root  
**Status:** Structure approved and recorded; physical Maven skeleton is the next implementation step  
**Verdict:** GO for the structure decision

## 1. Existing repository inspection

Inspected the current GitHub branch and the following existing areas:

- Root README and current project status.
- `design/decisions/`, including ADR-008.
- `research/phase-2/` and `research/phase-3/`.
- `tools/dsdl-java-poc/`, including its README and current F1/F2 limitations.

The repository is currently a research/design repository with a DSDL PoC under `tools/`. It does not yet contain a root Maven POM or production `src/main/java` implementation. The existing PoC is not to be mistaken for the production library.

## 2. Layout decision

Adopt one Maven module at the repository root, using Maven's standard `src/main/java`, `src/main/resources`, `src/test/java`, and `src/test/resources` layout.

Why:
- Cyphal-J currently has one implementation artifact and no proven independently releasable subprojects.
- The protocol core must stay portable and independent of native CAN APIs.
- A single module is easier to test and evolve while package boundaries are still being validated.
- Premature splitting into core/transport/driver/generator modules would create dependency and release complexity without current evidence.

Official Maven convention: [Introduction to the Standard Directory Layout](https://maven.apache.org/guides/introduction/introduction-to-the-standard-directory-layout).

## 3. Proposed architecture-aware tree

See ADR-010 for the full tree. Main boundaries:

| Area | Responsibility |
|---|---|
| `api` | Minimal public library contracts |
| `node` | Node lifecycle/orchestration |
| `transfer` | Transfer framing, state and reassembly |
| `transport.can` | CAN identifier and CAN transfer rules |
| `driver` | CAN frame-level abstraction and simulator |
| `dsdl` | Runtime-facing serialization/type contracts |
| `internal` | Non-public implementation details |

All Java source packages remain within one Maven artifact initially. Package root and Maven coordinates remain provisional until the Maven project skeleton step.

## 4. Test and tooling placement

- Unit/component/integration tests go in `src/test/java`, organized by test responsibility.
- Specification vectors, DSDL fixtures and independent interoperability artifacts go in `src/test/resources/` under separate directories.
- Keep the current F1/F2 PoC under `tools/dsdl-java-poc/` as a historical standalone experiment.
- The future expanded generator may move to `tools/dsdl-java-generator/`; it remains build-time tooling, not a Java runtime dependency.
- Generated Java sources belong in `target/generated-sources/dsdl/`, registered with Maven during the generator step. Do not commit generated build output by default.
- Physical platform adapters should be isolated and optional; do not introduce native dependencies into the portable core.

## 5. What is deliberately not created yet

This step is an architecture/layout decision, not the Maven implementation step. Therefore it does not create:
- `pom.xml` or Maven wrapper;
- Java package files or empty source directories;
- CI workflows;
- a license file;
- physical CAN adapters or generated production sources.

Those belong to later foundation steps with their own verification. The package namespace and artifact coordinates also remain open pending the Maven skeleton decision.

## 6. Verification and evidence

- Inspected actual repository contents and existing project records through the connected GitHub repository.
- Compared the proposed layout with Apache Maven's official standard directory conventions.
- Ensured the design preserves the Java 8 baseline and the Java-protocol/native-frame-driver boundary.
- No code compilation or tests were applicable because no source/build project was created in this decision step.
- No existing files were moved or deleted.

## Verdict

**GO — Step 3.1.5 complete as a directory-structure decision.**

The root Maven project will be a single-module Java library, with standard Maven source/test locations, distinct documentation/research/tooling areas, and build-generated DSDL sources kept under `target/`. The next step must create the actual Maven skeleton and verify the Java 8 compiler configuration; it must not prematurely add protocol implementation or platform dependencies.
