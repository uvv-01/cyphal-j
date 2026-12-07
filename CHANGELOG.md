# Changelog

All notable changes to Cyphal-J are documented in this file.

## [0.1.0-rc.1] - 2026-12-07

### Added
- Cyphal/CAN v1.0 core transport engine (`io.github.cyphalj.transport.can`):
  - `CyphalCanId` 29-bit extended identifier encoder/decoder (messages, anonymous messages, unicast service requests/responses).
  - `Crc16CcittFalse` incremental CRC-16/CCITT-FALSE and `TransferIdCounter` modulo-32 generator.
  - `CanTransferCodec` single-frame and multi-frame framing/reassembly supporting Classic CAN (8B MTU) and CAN FD (64B MTU with DLC zero padding).
  - `CyphalMessageNode` shared caller-polled endpoint for pub/sub, unicast service RPC (`callService` / `registerService`), and anonymous single-frame messages (`CyphalMessageNode.anonymous`).
  - `CyphalMessageNodeLimits.builder()` fluent immutable limit configuration and `CyphalMessageNodeStatistics` observability.
  - `CanDriver` non-blocking frame I/O contract and `InMemoryCanBus` / `InMemoryCanDriver` desktop simulator.
- Build-time PyDSDL-to-Java 8 code generator (`tools/dsdl-java-generator` & `:dsdl-generator` zip archive) targeting `DsdlBitCodec`:
  - Supports primitives, `void` padding, constants, fixed/variable arrays, nested `@sealed`/`@extent` composites, `@union`, services, `_cj_` collision safety, zero-slice deserialization, and `--version-naming {stable,versioned}`.
- Maven release packaging (`main.jar`, `-sources.jar`, `-javadoc.jar`, `-dsdl-generator.zip`), `META-INF/{LICENSE,THIRD_PARTY_NOTICES.md}`, reproducible `outputTimestamp`, and `ExternalConsumer` documentation.
- Phase 5.1 API stabilization: `CyphalMessageNodeLimits.Builder`, unified `getReceptionTimestampNanos()` (preserving `@Deprecated getReceiveTimestampNanos()`), atomic `DsdlBitCodec.write` capacity validation, `ServiceCall` polling documentation, and clean `-Xdoclint:all` Javadocs.

### Verification Scope & Explicit Deferrals
- Verified locally on Linux `x86_64` (OpenJDK 17, Liberica JDK 8/17, Python `3.12`/`pydsdl 1.25.0`, SocketCAN `vcan0` vs pinned `OpenCyphal/libcanard v4.0.0`) and hosted GitHub Actions CI (`JDK 8/17/21`, Ubuntu & Windows).
- **Deferred / Not Tested:** Physical CAN/CAN-FD transceivers & bus, embedded MCU/Linux targets, native JNI/SNI `CanDriver` implementations, Embedded JVM SDKs (MicroEJ, JamaicaVM, Liberica MinimalVM ARM/RISC-V), hardware WCET, and hosted CI `vcan` runners.
