# Phase 3 Runtime & Toolchain Compatibility Report

## 1. Compatibility Baseline Verification (`ADR-009`, `ADR-010`)

- **Maven Compiler Target:** `<maven.compiler.release>8</maven.compiler.release>` in [`pom.xml`](../../pom.xml) (built with JDK 17+ toolchain enforced via `maven-enforcer-plugin`).
- **Bytecode Verification:**
  - `build.JavaCompatibilityTest#testClassesAreCompiledForJava8` asserts every production classfile under `target/classes/` has major version `<= 52` (Java 8).
  - Generated DSDL classes and integration tests compiled under `-Pdsdl-codegen` (`ConfigureTelemetryRequest`, `ConfigureTelemetryResponse`, `TelemetryBatch`, `TelemetrySample`, `DsdlTransportIntegrationTest`) were verified with `javap -verbose` at `major version: 52`.
- **Runtime Dependency Footprint:** `jdeps --print-module-deps target/cyphal-j-0.1.0-SNAPSHOT.jar` returns **`java.base`** only.
  - JUnit 5 and JMH `1.37` remain isolated to `<scope>test</scope>`.
  - Default `./mvnw clean verify` builds and executes all unit and stress tests without Python, PyDSDL, or Jinja2 installed.

## 2. Verified Linux `x86_64` Runtime Executions (Ubuntu 24.04 VM)

| Runtime Distribution | Exact Version | Host Arch / OS | SHA-256 Verified | Executed Checks | Outcome |
| --- | --- | --- | --- | --- | --- |
| Ubuntu OpenJDK 17 | `17.0.21.1+2-1-24.04.1-Ubuntu` | `x86_64` Linux `7.0.0-44-generic` | System package | `./mvnw clean verify`, `-Pdsdl-codegen`, `jdeps`, JMH `1.37`, `vcan0` Cases Aâ€“F | PASS (VM scope) |
| BellSoft Liberica JDK 8 Lite | `1.8.0_514-b05` (HotSpot `25.514-b05`) | `linux-amd64-lite` | `ec90fd884273538695fd2501106b0035a71c10e8b9b93c6a4080dc69a5cfcaa3` | Step 3.10 smoke test + 5,000-transfer `--heap-check` against latest `target/classes` | PASS (VM scope; `retainedDeltaBytes=-470000`, `pending=0`) |
| BellSoft Liberica JDK 17 Lite | `17.0.21.1+5-LTS` | `linux-amd64-lite` | `fc3336f354d26d8ebd28f19a945cf3e0139a32087b313e5384620e2da4a9178c` | Step 3.10 smoke test + 5,000-transfer `--heap-check` against latest `target/classes` | PASS (VM scope; `retainedDeltaBytes=-55064`, `pending=0`) |

## 3. Target Runtimes Remaining Blocked (No Physical Hardware / Vendor SDK)

1. **Embedded Linux ARM/RISC-V Target (`Liberica JDK Embedded` / MinimalVM):** Requires a named physical target board/SoC, Linux kernel with CAN driver, physical transceiver, and target-arch JDK/MinimalVM `jmods` image. Both evaluated `linux-amd64-lite` distributions alias `-minimal` to `-server` and omit `jmods/`.
2. **MicroEJ:** **BLOCKED** â€” requires vendor VEE Port / BSP / SDK licensing for a named MCU target and Java 7 / SNI evaluation rather than `x86_64` Java 8 HotSpot.
3. **JamaicaVM (aicas):** **BLOCKED** â€” requires vendor-issued timed evaluation binary and license bound to the selected target OS/CPU.

Detailed runtime footprint notes and the deferred JNI SocketCAN adapter design are recorded in [`step-3.10-vm-runtime-and-adapter-evaluation.md`](step-3.10-vm-runtime-and-adapter-evaluation.md).
