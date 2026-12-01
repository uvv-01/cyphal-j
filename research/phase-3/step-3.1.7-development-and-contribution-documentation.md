# Step 3.1.7 — Development and Contribution Documentation

**Project:** Cyphal-J  
**Status:** Documentation created, reviewed, and CI-verified on JDK 17 and JDK 21  
**Verdict:** GO

## Objective

Provide a usable, honest development workflow and document the architecture and contribution expectations before production protocol implementation begins.

## Repository inspection and prerequisite reconciliation

Before writing this step, the current PR state was checked:

- PR #5 (Step 2.6 PoC reconciliation): merged.
- PR #6 (Step 3.1.4 Java baseline): merged.
- PR #7 (Step 3.1.5 repository structure): merged.
- PR #8 (Step 3.1.6 Maven/CI foundation): merged.

The Step 3.1.6 GitHub Actions run 46699859788 was checked directly. Both matrix jobs completed successfully:
- Verify (JDK 17): success.
- Verify (JDK 21): success.

Each job completed `mvn --batch-mode --no-transfer-progress clean verify`. The report for Step 3.1.6 and root README were corrected to reflect the actual successful CI result rather than their earlier pending status.

## Files added

### 1. `CONTRIBUTING.md`

Documents:
- project scope and limitations;
- prerequisite reading and issue-first workflow for substantial changes;
- JDK 17/21 build requirements and Java 8 production compatibility;
- branch and pull-request expectations;
- Java/native separation and DSDL generator boundaries;
- testing and evidence standards;
- documentation update requirements;
- generated file and secret hygiene;
- research integrity and non-claims.

### 2. `docs/development/BUILDING.md`

Documents:
- required JDK, Maven and Git versions;
- toolchain verification commands;
- clone/build commands for Unix-like shells and Windows PowerShell;
- Maven lifecycle commands;
- manual Java 8 class-file inspection;
- CI behavior and current limitations.

### 3. `docs/development/TESTING.md`

Documents:
- unit, component, integration, specification-vector, independent interoperability and hardware test layers;
- provenance requirements for normative vectors and external-peer evidence;
- Maven test commands and report locations;
- test organization and current coverage boundary.

### 4. `docs/architecture/overview.md`

Documents:
- logical architecture and dependency direction;
- Java protocol engine/native frame-I/O boundary;
- version and transport scope;
- DSDL build-time generation boundary;
- execution/resource considerations;
- current runtime/hardware unknowns and links to ADRs.

### 5. README updates

The root README now:
- records that the initial JDK 17/21 CI run passed;
- links to the build, testing, architecture and contribution documents;
- preserves the limitation that passing build CI does not establish protocol correctness or embedded runtime support.

### 6. Step 3.1.6 verification record corrected

Updated `research/phase-3/step-3.1.6-testing-and-ci-foundation.md` to record the successful CI run and GO verdict. This avoids leaving a stale claim that hosted verification is still pending.

## Review performed

- Step 3.1.7 GitHub Actions run 46713083968 completed successfully on JDK 17 and JDK 21. Both ran the full Maven `clean verify` command. This verifies the docs-only change against the existing build; it does not add protocol tests.

- Inspected the actual repository branch and prior merged PR states.
- Checked the JDK 17 and JDK 21 CI job conclusions.
- Read back the new documentation files from the GitHub branch after creation.
- Reviewed the README and Step 3.1.6 report updates.
- Ensured the guides distinguish Java 8 bytecode targeting from Java 8 runtime execution.
- Ensured documentation does not claim a production protocol implementation, complete DSDL support, hardware validation, interoperability, determinism, or real-time guarantees.

## What this step does not do

- Does not add protocol source code or public Java API.
- Does not add a license or claim a selected license.
- At the time Step 3.1.7 was completed, Maven Wrapper had not yet been added. It is introduced in Step 3.1.9. Formatting/static-analysis tools and release publishing remain out of scope.
- Does not verify the build on an actual Java 8 runtime.
- Does not establish MicroEJ or JamaicaVM compatibility.
- Does not establish Cyphal conformance, CAN interoperability or hardware support.

## Remaining Phase 3 foundation work

- Step 3.1.8: license selection and repository licensing, only after reviewing dependencies, desired reuse model and author intent.
- Step 3.1.9: Maven Wrapper and reproducible pinned build-tool distribution, including wrapper checksum verification.
- Step 3.1.10: final foundation review, clean-checkout reproduction, repository hygiene and readiness gate.
- Then Step 3.2: CAN frame driver abstraction and deterministic in-memory driver.

These are proposed remaining substeps in the foundation work plan; no production protocol implementation has started.

## Verdict

**GO — Step 3.1.7 complete.**

The project now has practical development, build, testing, contribution and architecture documentation. The preceding Maven CI foundation has also been confirmed green on both supported CI JDKs. This is documentation/foundation readiness only; the protocol implementation still lies ahead.
