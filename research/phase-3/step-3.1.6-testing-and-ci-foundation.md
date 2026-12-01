# Step 3.1.6 — Automated Testing and CI Foundation

**Project:** Cyphal-J  
**Status:** Merged; GitHub Actions passed on JDK 17 and JDK 21  
**Verdict:** CONDITIONAL GO

## Objective

Turn the approved single-module Maven layout and Java 8 baseline into a repeatable build/test entry point and an automated CI gate, without adding protocol implementation prematurely.

## Changes made

### 1. Root Maven project

Added `pom.xml` with provisional coordinates:

- Group: `io.github.uvv-01`
- Artifact: `cyphal-j`
- Version: `0.1.0-SNAPSHOT`
- Packaging: `jar`

The project compiles source and test code with `maven.compiler.release=8`. This is deliberately different from the build JDK: Maven requires JDK 17 or newer, while emitted application/test classes target Java 8 APIs and bytecode.

Pinned build plugins:
- Maven Clean Plugin 3.5.0
- Maven Resources Plugin 3.5.0
- Maven Compiler Plugin 3.16.0
- Maven Surefire Plugin 3.6.1
- Maven JAR Plugin 3.5.1
- Maven Enforcer Plugin 3.6.3

The Enforcer rules require Maven 3.9.6+ and JDK 17+. Plugin versions were checked against Apache Maven's current plugin documentation/catalogue. The Surefire integration is configured for JUnit Platform and disables module-path execution for this classpath-based initial project.

### 2. Test framework

Added JUnit Jupiter 5.14.3 as a test-scoped dependency. JUnit 5 requires Java 8 or newer at runtime, so it is compatible with the selected test execution JDKs and the Java 8 source/API target.

### 3. Java compatibility guard

Added `src/test/java/build/JavaCompatibilityTest.java`. It reads its own compiled class file and asserts:
- class-file magic is valid;
- major version equals 52 (Java 8).

The Maven Compiler Plugin's explicit `release=8` also constrains compilation to the Java 8 platform API surface. When production sources are added, they will be compiled under the same setting.

### 4. GitHub Actions

Added `.github/workflows/java-ci.yml`:
- JDK matrix: 17 and 21.
- Maven dependency caching.
- Executes `mvn --batch-mode --no-transfer-progress clean verify`.
- Uploads Surefire reports if a job fails.
- Pull-request trigger and pushes to `main`.
- Read-only repository contents permission and concurrency cancellation.

### 5. Repository hygiene

Added root `.gitignore` rules for Maven `target/`, compiled/package outputs, IDE metadata, Python virtual environments and caches, and OS metadata.

Updated the root README to distinguish the completed design decisions from the newly configured but not-yet-verified build foundation.

## Verification performed in this step

- Inspected the Step 3.1.5 structure decision and current repository files before adding the build.
- Checked Maven plugin versions against current Apache Maven plugin documentation/catalogue.
- Checked JUnit 5.14.3 documentation, which states Java 8 or newer is required at runtime.
- Reviewed the generated POM, CI workflow, compatibility test and ignore rules after writing them to the repository.
- No local Maven executable is available in the assistant execution environment; therefore `mvn clean verify` was not run locally.
- GitHub Actions run 46699859788 completed successfully. Both matrix jobs (JDK 17 and JDK 21) completed their `mvn --batch-mode --no-transfer-progress clean verify` step with success. The failure-report upload steps were correctly skipped. This is hosted CI evidence for the current build/test foundation.

## Important limitations

- Maven coordinates are provisional; the Java package root and eventual publication coordinates should be confirmed before a public release.
- The compatibility guard currently verifies the test class's bytecode. Maven `release=8` applies to all production/test compilation, but production compatibility will only be exercised once production source code exists.
- CI tests build mechanics and the bytecode guard; there is not yet a production library, protocol implementation, or meaningful protocol unit test suite.
- No Java 8 runtime execution is demonstrated. This step checks Java 8 compilation target while executing tests on JDK 17 and 21.
- No wrapper is included yet. The CI uses the Maven installation available on the GitHub-hosted runner; Maven Wrapper can be added after selecting and verifying a pinned Maven distribution and wrapper checksums.
- No code formatting, static analysis, coverage threshold, release, deployment or publishing workflow is added. These should be introduced when the source and test base justify them.
- No hardware, embedded runtime, CAN driver, protocol conformance or interoperability claims are made.

## Commands for local reproduction

From the repository root, with Maven 3.9.6+ and JDK 17 or 21:

```sh
mvn --version
java -version
mvn --batch-mode --no-transfer-progress clean verify
```

To inspect class-file major version manually:

```sh
javap -verbose target/test-classes/build/JavaCompatibilityTest.class
```

The output should report major version 52.

## Next gate

After CI passes on both JDK versions, Step 3.1.7 can establish development/contribution documentation and the supported local workflow. If either CI job fails, fix that before proceeding.

## Verdict

**GO — Step 3.1.6 implementation and CI gate verified.**

The Maven/test/CI configuration is merged, and the first hosted verification passed on both JDK 17 and JDK 21. This does not prove Java 8 runtime execution, Embedded Java compatibility, or Cyphal protocol behavior.
