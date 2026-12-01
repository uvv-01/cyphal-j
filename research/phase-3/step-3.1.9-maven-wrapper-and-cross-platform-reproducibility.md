# Step 3.1.9 — Maven Wrapper and Cross-Platform Build Reproducibility

**Project:** Cyphal-J  
**Status:** Implemented on the Step 3.1.9 task branch; hosted CI verification pending  
**Verdict:** CONDITIONAL GO pending clean Linux/Windows CI

## Objective

Remove dependence on a developer's globally installed Maven version, pin and checksum the Maven bootstrap artifacts, and resolve the Windows CRLF/LF generated-source drift found during Step 3.1.2 clean-checkout reproduction.

## Maven Wrapper decision

- Apache Maven Wrapper scripts: 3.3.4.
- Maven distribution: Apache Maven 3.9.16.
- Distribution URL: Maven Central HTTPS.
- Distribution SHA-256: `5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce`.
- Wrapper JAR SHA-256: `4e2fbf6554bc8a4702cdfdd3bef464f423393d784ddbb037216320ce55d5e4e1`.
- Distribution type: `only-script`; no wrapper binary is committed. The bootstrap JAR is downloaded on first use and checked against its pinned SHA-256.
- The Maven distribution is also checked against its pinned SHA-256 before use.

The Maven distribution checksum was cross-checked against the published Apache Maven 3.9.16 binary archive SHA-512 and a separately published Apache project build record that pins the same distribution SHA-256. The wrapper JAR checksum was cross-checked against Apache project build records using Maven Wrapper 3.3.4. The hashes are fixed in the repository properties file and will be verified by the wrapper on a cold bootstrap.

## Files changed

- `mvnw` — upstream Apache Maven Wrapper 3.3.4 Unix shell launcher; marked executable (Git mode 100755).
- `mvnw.cmd` — upstream Apache Maven Wrapper 3.3.4 Windows launcher.
- `.mvn/wrapper/maven-wrapper.properties` — pinned Maven and wrapper versions, URLs and checksums.
- `.gitattributes` — explicit LF normalization for Java, DSDL, Python, templates, YAML, shell and properties; CRLF for Windows command scripts.
- `.github/workflows/java-ci.yml` — Maven build now uses wrapper; adds Windows wrapper verification and Linux/Windows DSDL generator reproducibility/test jobs.
- `docs/development/BUILDING.md` — wrapper-first setup and build instructions.
- `docs/development/TESTING.md` — wrapper-first test commands.
- `CONTRIBUTING.md` — requires the repository wrapper.
- `README.md` — records the pinned wrapper.
- `THIRD_PARTY_NOTICES.md` — records Apache Wrapper scripts/JAR and Maven distribution as build-time Apache-2.0 tooling.
- Step 3.1.7 report corrected to reflect wrapper addition in this later step.
- This report.

## Cross-platform generator issue from Step 3.1.2

The clean Windows checkout had a functional generator run and four passing Python tests, but raw hashes of two generated Java files differed because Git checked out CRLF while the generator writes LF. A whitespace-insensitive comparison found no source-content difference.

The fix is explicit attributes:
- All Java files, including generated Java, are checked out with LF.
- Generator Python sources, DSDL inputs and Jinja templates are LF.
- The generator already opens generated Java files with `newline="\\n"`.
- Windows command launchers are checked out as CRLF.

A new CI job runs the pinned DSDL PoC requirements, generator, byte-level Git diff check and four-test Python suite on both Ubuntu and Windows. This is intended to turn the previous one-off finding into a regression gate.

## CI verification design

- Existing Java build matrix remains JDK 17 and 21 on Ubuntu and invokes `./mvnw clean verify`.
- New Windows JDK 17 job invokes `.\mvnw.cmd clean verify`.
- New DSDL generator matrix runs on Ubuntu and Windows with Python 3.11, installs the exact lock file, runs `generate.py`, requires no diff under `generated/java`, and runs the Python tests.

## Verification status

- Confirmed the wrapper scripts and properties are present on the branch.
- Confirmed Unix launcher has Git mode 100755; Windows launcher remains a command script.
- Confirmed Maven distribution and wrapper bootstrap checksums are pinned in properties.
- Confirmed CI and local build documentation invoke the wrapper.
- Confirmed `.gitattributes` specifies LF for generated Java and the generator inputs.
- The hosted CI matrix is the decisive cold-bootstrap and cross-platform test. Do not mark the step GO until all Linux/Windows Maven and DSDL jobs pass.
- No local Maven wrapper execution is claimed in this report; assistant environment cannot run the user's local Windows environment.

## Limitations

- First wrapper execution requires network access to Maven Central.
- JDK 17+ remains required to run the Maven build because of the Enforcer rule; Java 8 remains the portable source/API target, not the required build runtime.
- Wrapper checksum pinning protects the downloaded bootstrap artifacts against unexpected content; the wrapper scripts themselves must still be reviewed when updated.
- This step does not prove Java 8 runtime execution, Embedded Java compatibility, protocol correctness, CAN interoperability, hardware support, real-time determinism or performance.

## Verdict

**CONDITIONAL GO — wrapper and reproducibility controls implemented.** Final GO depends on the full Linux/Windows CI matrix passing from a clean checkout.
