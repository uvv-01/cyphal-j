# Cyphal-J

An independently authored Java 8 (`java.base`-only) implementation and evaluation project for the **Cyphal/CAN v1.0** communication protocol, with a build-time PyDSDL-to-Java code generator.

## Research & Project Status

Cyphal-J covers the pure-Java Cyphal/CAN v1.0 protocol core, a deterministic in-memory test bus, Linux `vcan0` interoperability harnesses against pinned OpenCyphal `libcanard v4.0.0`, and build-time DSDL-to-Java code generation verified on OpenJDK 17/21 and BellSoft Liberica JDK 8/17 (`x86_64` Ubuntu 24.04).

**Hardware & embedded runtime execution remain explicitly deferred.** No physical CAN controller/transceiver, embedded development board, native JNI/SNI hardware `CanDriver`, embedded JVM runtime (MicroEJ / JamaicaVM / MinimalVM), or on-target WCET analysis has been executed.

## Implemented Scope

- **CAN Framing & Identifiers (`src/main/java/io/github/cyphalj/transport/can/`):**
  - 29-bit extended Cyphal/CAN v1.0 identifier codec (`CyphalCanId`), incremental CRC-16/CCITT-FALSE (`Crc16CcittFalse`), modulo-32 `TransferIdCounter`, and `CanTransferCodec` for Classic CAN (`MTU 8`) and CAN FD (`MTU 64`, legal DLC zero-padding).
  - Logical transfer payload limits and frame-count checks (`CanTransferCodec.frameCount`, `maximumEncodedPayloadLength`) enforced cleanly before TX/TID allocation without redundant self-decoding.
- **Shared Endpoint (`CyphalMessageNode`):**
  - Assigned-ID (`0..127`) message pub/sub and unicast service request/response RPC (`callService`, `registerService`) sharing one caller-polled event loop.
  - Anonymous single-frame message endpoints (`CyphalMessageNode.anonymous(...)` and `publishAnonymousMessage(...)`) enforcing Cyphal v1.0 §4.2.1.1 single-frame restrictions (`<= 7B` Classic CAN, `<= 63B` CAN FD) and blocking service RPC on anonymous nodes.
  - Resource bounds (`CyphalMessageNodeLimits`): bounded RX sessions with LRU eviction, protection against unregistered/unmatched service session exhaustion, malformed continuation isolation preserving active assemblies, bounded message and service TX sessions with idle pruning past `transferIdTimeoutNanos`, and deterministic cleanup on `close()`.
- **Build-Time DSDL Code Generator (`tools/dsdl-java-generator/`):**
  - Generates zero-external-dependency Java 8 (`--release 8`, major v52) classes from DSDL schemas via `pydsdl 1.25.0` + `Jinja2 3.1.6`.
  - Supports primitives (`bool`, `uint1..64`, `int2..64`, `float16/32/64`), `void` padding, constants, fixed/variable arrays, nested `@sealed`/`@extent` composites, `@union`, services, `_cj_`-isolated locals eliminating parameter/local field-name collisions, offset/length zero-slice serialization (`serializeTo`) and bounded deserialization (`deserialize(src, offset, len)`), and `--version-naming {stable,versioned}` (default `stable` preserves unversioned `<Type>` for the lowest version).
- **Explicit Exclusions / Limitations:**
  - Strict `[minimum, maximum]` constructor validation throws `IllegalArgumentException`; bit-level `truncated`/`saturated` cast-mode clamping/wrapping is **not** implemented.
  - Integer arrays (`uint8[]` etc.) map to `long[]` across generated APIs for backwards source compatibility.
  - Runtime DSDL schema loading/interpretation (`ADR-010`), Cyphal v1.1, and physical/embedded targets remain excluded/deferred.

## Verification & Documentation

```bash
./mvnw --batch-mode --no-transfer-progress clean verify
./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=python3
(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)
```

Key documents:
- [Cyphal v1.0 Traceability Matrix](docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md)
- [Message Pub/Sub Guide](docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md)
- [Service Request/Response Guide](docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md)
- [Build-Time DSDL Generator Guide](tools/dsdl-java-generator/README.md)
- [Phase 4 Verification Report](research/phase-4/phase-4-verification-report.md)
- [Phase 4 DSDL Conformance Audit](research/phase-4/dsdl-conformance-audit.md)

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support are made only where backed by reproducible tests and raw captured traces. Cyphal and its specification are not authored or owned by this project; this repository does not imply OpenCyphal endorsement.

## Author

Yuvraj Singh

## License

Original Cyphal-J project materials are licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [Third-Party Notices](THIRD_PARTY_NOTICES.md). Third-party specifications, data-type definitions, dependencies, and trademarks remain subject to their own terms; the project license does not relicense them.
