# Changelog

All notable changes to Cyphal-J are documented in this file.

## [0.2.0] - 2026-12-19

### Fixed
- Preserved trimmed anonymous CAN FD payload bounds returned by `CyphalMessageNode.validateRxPayload(...)` inside `CyphalMessageNode` so single-frame CAN FD anonymous payloads retain their exact validated byte slice without extra transport padding.

### Changed
- Eliminated avoidable per-call snapshot allocations on idle `CyphalMessageNode.poll()` / `pollAvailable()` paths while preserving lock discipline, listener execution outside `receiveLock`, and transfer ordering semantics.
- Optimized CAN FD DLC length calculation (`CanTransferCodec`) to avoid allocation on hot framing paths.
- Maintained full source and binary public API compatibility with `0.1.0`, Java 8 (`--release 8`, classfile major `52`), and strict `java.base`-only runtime dependencies.
- Updated `THIRD_PARTY_NOTICES.md`, `README.md`, testing documentation, traceability matrix, and `examples/external-consumer/pom.xml` for `0.2.0`; removed hardcoded local host paths from Phase 5 benchmark scripts.

### Added
- Expanded unit, cross-oracle vector, and DSDL integration suites (`124` default JUnit tests / `129` with `-Pdsdl-codegen`, `13` `dsdl-java-generator` + `11` `dsdl-java-poc` Python unit tests, `24` `libcanard`/spec CAN vectors, `29` canonical + `14` negative `PyCyphal v1.27.1` CAN vectors, and `23` `pydsdl`/`Nunavut` DSDL parity wire vectors).
- Expanded live Linux `vcan0` interoperability suite (`50` bidirectional scenarios: `6` `libcanard v4.0.0` Step 3.9, `11` Phase 4 Classic CAN `p4_case_01a..07`, `15` Phase 4 CAN FD `p4_fd_case_01..10b`, and `18` `PyCyphal v1.27.1` Classic/FD `pyc_cl_01..12` + `pyc_fd_01..06`).
- Added JMH throughput/GC/latency and JFR benchmark suites (`io.github.cyphalj.bench.*`) and reproducible ARM64 QEMU user-mode execution validation on BellSoft Liberica JRE 8 and JDK 17 MinimalVM (`java.base`-only).

### Verification Scope & Explicit Deferrals
- Verified locally on Linux `x86_64` (OpenJDK `17.0.21.1+5-LTS`, OpenJDK `1.8.0_514-b05`, Python `3.12`/`pydsdl 1.25.0`, SocketCAN `vcan0` against pinned `OpenCyphal/libcanard v4.0.0` and `PyCyphal v1.27.1`) and under `qemu-aarch64-static` (`8.2.2`) ARM64 user-mode emulation (BellSoft Liberica JRE 8 and JDK 17 MinimalVM).
- **Deferred / Not Tested:** Physical CAN/CAN-FD controllers & transceivers, physical ARM64/MCU target boards, native JNI/SNI `CanDriver` implementations, MicroEJ/JamaicaVM execution, and hard real-time WCET guarantees.

## [0.1.0] - 2026-12-08

### Added
- Cyphal/CAN v1.0 core transport engine (`io.github.cyphalj.transport.can`):
  - `CyphalCanId` 29-bit extended identifier encoder/decoder (messages, anonymous messages, unicast service requests/responses).
  - `Crc16CcittFalse` incremental CRC-16/CCITT-FALSE and `TransferIdCounter` modulo-32 generator.
  - `CanTransferCodec` single-frame and multi-frame framing/reassembly supporting Classic CAN (8B MTU) and CAN FD (64B MTU with DLC zero padding).
  - `CyphalMessageNode` shared caller-polled endpoint for pub/sub, unicast service RPC (`callService` / `registerService`), and anonymous single-frame messages (`CyphalMessageNode.anonymous`).
  - `CyphalMessageNodeLimits.builder()` / `toBuilder()` fluent immutable limit configuration and `CyphalMessageNodeStatistics` observability.
  - `CanDriver` non-blocking frame I/O contract and `InMemoryCanBus` / `InMemoryCanDriver` desktop simulator.
- Build-time PyDSDL-to-Java 8 code generator (`tools/dsdl-java-generator` & `:dsdl-generator` ZIP archive + `cyphal-j-dsdl-gen` PEP 621 CLI) targeting `DsdlBitCodec`:
  - Supports primitives, `void` padding, constants, fixed/variable arrays, nested `@sealed`/`@extent` composites, `@union`, services, `_cj_` collision safety, zero-slice deserialization, and `--version-naming {stable,versioned}`.
- Standalone external Maven consumer example (`examples/external-consumer/`) verified against isolated Maven local repositories on JDK 17 and JDK 8.
- Maven release packaging (`main.jar`, `-sources.jar`, `-javadoc.jar`, `-dsdl-generator.zip`), `META-INF/{LICENSE,THIRD_PARTY_NOTICES.md}`, reproducible `project.build.outputTimestamp`, `-Prelease` GPG hook, and release documentation (`docs/release/RELEASE-0.1.0.md`).
- API stabilization: `CyphalMessageNodeLimits.Builder`, unified `getReceptionTimestampNanos()` (preserving `@Deprecated getReceiveTimestampNanos()`), atomic `DsdlBitCodec.write` capacity validation, `ServiceCall` polling documentation, and clean `-Xdoclint:all` Javadocs.

### Verification Scope & Explicit Deferrals
- Verified locally on Linux `x86_64` (OpenJDK 17, Liberica JDK 8/17, Python `3.12`/`pydsdl 1.25.0`, SocketCAN `vcan0` vs pinned `OpenCyphal/libcanard v4.0.0`, clean two-clone reproducibility) and hosted GitHub Actions CI (`JDK 8/17/21`, Ubuntu & Windows, `examples/external-consumer`).
- **Deferred / Not Tested:** Physical CAN/CAN-FD transceivers & bus (`Step 3.10` / `Gate D`), embedded MCU/Linux targets, native JNI/SNI `CanDriver` implementations, Embedded JVM SDKs (MicroEJ, JamaicaVM, Liberica MinimalVM ARM/RISC-V), hardware WCET, and hosted CI `vcan` runners.

## [0.1.0-rc.1] - 2026-12-07
- Internal release candidate promoted to `0.1.0` following Phase 5.5 verification.
