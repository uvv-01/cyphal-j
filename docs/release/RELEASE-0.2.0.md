# Cyphal-J 0.2.0 — Release Package, Verification Summary & Provenance

- **Coordinates:** `io.github.uvv-01:cyphal-j:0.2.0`
- **Packaging:** `jar` (+ `-sources.jar`, `-javadoc.jar`, `-dsdl-generator.zip`)
- **License:** Apache License, Version 2.0 (`LICENSE`, `THIRD_PARTY_NOTICES.md`)
- **Release Tag:** `v0.2.0` (annotated local Git tag created after verification; external push and Maven Central publication deferred)
- **Prior Published Release:** `0.1.0` (`v0.1.0` at `006aa17f2ccb3913b88796a64378bc4fde373331`, published on Maven Central; see [`RELEASE-0.1.0.md`](RELEASE-0.1.0.md))

See [`CHANGELOG.md`](../../CHANGELOG.md) for the chronological release notes.

---

## 1. Release Summary (`0.2.0`)

Cyphal-J `0.2.0` consolidates all post-`0.1.0` correctness, allocation-reduction, cross-oracle conformance, benchmarking, and ARM64 QEMU validation work onto one unified, backward-compatible Java 8 baseline:

- **Anonymous CAN FD Payload Bound Fix (`CyphalMessageNode`):** Preserves the validated byte slice returned by `CyphalMessageNode.validateRxPayload(...)` when dispatching single-frame anonymous CAN FD transfers under bounded `maximumTransferPayloadBytes`.
- **Polling & Framing Allocation Optimization (Phase 5.3):** Eliminates avoidable per-call listener snapshot allocations on idle `CyphalMessageNode.poll()` / `pollAvailable()` paths while maintaining existing lock semantics and listener execution outside `receiveLock`; optimizes CAN FD DLC calculation (`CanTransferCodec`) without heap allocation.
- **Public API & Runtime Compatibility:** Zero breaking changes relative to `0.1.0`; targets Java 8 (`--release 8`, classfile major version `52`) with strict `java.base`-only runtime dependencies (`51` classes in `cyphal-j-0.2.0.jar`).
- **Build-Time DSDL Generator (`0.2.0`):** `tools/dsdl-java-generator` (`pyproject.toml` `0.2.0`) packaged as both `cyphal-j-0.2.0-dsdl-generator.zip` (Path A) and `cyphal-j-dsdl-gen` PEP 621 CLI (Path B); validated alongside updated [`examples/external-consumer/`](../../examples/external-consumer/).
- **Notices & Documentation:** Updated [`THIRD_PARTY_NOTICES.md`](../../THIRD_PARTY_NOTICES.md) (including pinned PyCyphal/NumPy/Nunavut/`python-can` external test tooling inventory), [`README.md`](../../README.md), [`TESTING.md`](../development/TESTING.md), [`CYPHAL-V1-TRACEABILITY-MATRIX.md`](../development/CYPHAL-V1-TRACEABILITY-MATRIX.md), and portable benchmark scripts under `tests/conformance/`.

---

## 2. Explicit Scope Boundaries & Deferrals

- **Verified Environment Scope:** Linux `x86_64` (`OpenJDK 17.0.21.1+5-LTS`, `OpenJDK 1.8.0_514-b05`, Python `3.12`/`pydsdl 1.25.0`, SocketCAN `vcan0` against pinned `libcanard v4.0.0` and `PyCyphal v1.27.1`) and ARM64 QEMU user-mode emulation (`qemu-aarch64-static 8.2.2` running `BellSoft Liberica JRE 8` ARM64 and `JDK 17 MinimalVM` `java.base`-only over `InMemoryCanBus`).
- **Deferred / Not Tested:** Physical CAN 2.0B / CAN FD hardware and transceivers, physical ARM64 or MCU boards, native JNI/FFI SocketCAN or RTOS drivers in core JAR, `MicroEJ`/`JamaicaVM` execution, hardware WCET/real-time determinism, and external Maven Central / GitHub publication of `0.2.0`.

---

## 3. Verification Matrix (`0.2.0` Unified Candidate)

| Check | Toolchain / Oracle | Result Summary |
| --- | --- | --- |
| `./mvnw -B -ntp clean install` (isolated `/tmp/m2-v020`) | OpenJDK `17.0.21.1` + `--release 8` | **PASS** — `124/124` default JUnit tests (`0` failures/errors/skipped), `jdeps = java.base`, `51` classfiles all major version `52`, `0` Javadoc errors (`-Xdoclint:all`), `META-INF/{LICENSE,THIRD_PARTY_NOTICES.md}` verified |
| `./mvnw -B -ntp clean verify -Pdsdl-codegen` | OpenJDK `17.0.21.1` + `pydsdl 1.25.0` | **PASS** — `129/129` JUnit tests (includes `DsdlCrossLanguageParityIntegrationTest` & `DsdlTransportIntegrationTest`) |
| `./mvnw -B -ntp test -Pdsdl-codegen -Djvm=...` | OpenJDK `1.8.0_514-b05` | **PASS** — `129/129` JUnit tests executing directly on Java 8 JVM |
| `examples/external-consumer/` (`mvn clean test` & `exec:java`) | Isolated `/tmp/m2-v020`, OpenJDK 17 & `1.8.0_514` | **PASS** — `ExternalConsumerTest` `1/1` on JDK 17 & JDK 8; `EXTERNAL_CONSUMER_OK`; Path A ZIP vs repo generator `diff -ru` byte-identical |
| Python DSDL generator & PoC (`unittest`) | Python `3.12` + `pydsdl 1.25.0` | **PASS** — `dsdl-java-generator` `13/13` OK; `dsdl-java-poc` `11/11` OK |
| Dual Linux `vcan0` interoperability (`run-1` & `run-2`) | Pinned `libcanard v4.0.0` (`d362f195`) + `PyCyphal v1.27.1` | **PASS** — `50/50` scenarios passed in both independent runs (`100/100`: `6` Step 3.9 + `11` Classic `p4_case_01a..07` + `15` FD `p4_fd_case_01..10b` + `18` PyCyphal `pyc_cl_01..12` & `pyc_fd_01..06`); `212` evidence SHA-256 sums archived |
| ARM64 QEMU user-mode execution (`0.2.0` JAR & DSDL ZIP) | `qemu-aarch64-static 8.2.2`, `Liberica JRE 8` & `JDK 17 MinimalVM` (`java.base`-only) | **PASS** — `8/8` standalone validation areas (including trimmed anonymous CAN FD) at default & `-Xmx16m` on both runtimes; `129/129` JUnit tests on JRE 8 (`56,712 ms`; MinimalVM JUnit launcher fails as expected on `java.logging`); `-Xmx16m`/`-Xmx32m` `13,000`-transfer stress passed with `0` drops and `0` workload Full GCs |

---

## 4. Artifact Inventory & SHA-256 Checksums (`0.2.0`)

Reproducible packaging verified with `<project.build.outputTimestamp>2026-12-19T00:00:00Z</project.build.outputTimestamp>` on Ubuntu `24.04` `x86_64` / OpenJDK `17.0.21.1`:

| Artifact | Size (bytes) | SHA-256 |
| --- | ---: | --- |
| `cyphal-j-0.2.0.pom` | `11985` | `1b8e70f7f85287444ba859782fc47f1284471209ee4c26af7e8a4988e13c2721` |
| `cyphal-j-0.2.0.jar` | `92155` | `53ffba24b952c8b1af42c7974cead938bd3b595fde00e1549ce2d13c0c8f47c1` |
| `cyphal-j-0.2.0-sources.jar` | `52808` | `7ad12508e37d727c4ad275f3af8c904d25a38b07f1a8a43b2e8a04f8f4305aa6` |
| `cyphal-j-0.2.0-javadoc.jar` | `244931` | `c558715cf6d9aa3069cfc09c0ddcb7a169626fc0c6bb4cea8f236a53fccce02b` |
| `cyphal-j-0.2.0-dsdl-generator.zip` | `22951` | `c563aa06795fbad2116b3b1dcec7e9467f5cb2988f5cb941ed2db78f2d72d476` |

`cyphal-j-0.2.0-dsdl-generator.zip` contains: `LICENSE`, `THIRD_PARTY_NOTICES.md`, `README.md`, `__init__.py`, `generate.py`, `pyproject.toml`, `requirements.in`, `requirements.lock`, `templates/structure.java.j2`, and `templates/union.java.j2`.
