# Cyphal-J

An independently authored Java 8 (`java.base`-only) implementation and evaluation library for the **Cyphal/CAN v1.0** communication protocol, accompanied by a build-time PyDSDL-to-Java code generator.

- **Current Version:** `0.1.0` *(Release package prepared — awaiting maintainer tag & publication)*
- **Maven Coordinates:** `io.github.uvv-01:cyphal-j:0.1.0` *(groupId matches the repository owner namespace `uvv-01`; Java public packages use `io.github.cyphalj.*`)*
- **Java Runtime Baseline:** Java 8+ bytecode (major v52), zero runtime dependencies outside `java.base` (`--release 8`, verified on JDK 8/17/21 CI and BellSoft Liberica JDK 8/17)

## Project & Verification Status

Cyphal-J is verified across pure-Java Cyphal/CAN v1.0 framing/CRC/ID codecs, a deterministic in-memory CAN bus (`InMemoryCanBus`), bidirectional Linux `vcan0` interoperability against pinned OpenCyphal `libcanard v4.0.0` (Classic CAN and CAN FD), and build-time DSDL-to-Java code generation.

**Explicitly Deferred / Not Tested:** Physical CAN 2.0B or CAN FD controller/transceiver hardware, embedded MCU/Linux board execution, native JNI/SNI hardware `CanDriver` implementations, Embedded JVM runtimes (MicroEJ / JamaicaVM / Liberica MinimalVM ARM/RISC-V), and on-target WCET analysis remain **deferred and unvalidated**. Passing desktop or `vcan0` checks does not prove physical hardware or real-time behavior.

## Quick Start (External Consumer)

Declare `io.github.uvv-01:cyphal-j` in Maven (to test locally from source, run `./mvnw install` first; a complete standalone consumer project is provided at [`examples/external-consumer/`](examples/external-consumer/) and documented in [External Consumer Guide](docs/development/EXTERNAL-CONSUMER.md)):

```xml
<dependency>
    <groupId>io.github.uvv-01</groupId>
    <artifactId>cyphal-j</artifactId>
    <version>0.1.0</version>
</dependency>
```

Minimal two-node pub/sub + service example over `InMemoryCanBus` (single-threaded polling loop):

```java
InMemoryCanBus bus = new InMemoryCanBus();
CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
try (InMemoryCanDriver driverA = bus.createDriver(caps, 64, false);
     InMemoryCanDriver driverB = bus.createDriver(caps, 64, false)) {
    driverA.open();
    driverB.open();

    CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
            .maximumTransferPayloadBytes(4096)
            .build();

    try (CyphalMessageNode nodeA = new CyphalMessageNode(driverA, 10, CanFrame.Format.CLASSIC, System::nanoTime, limits);
         CyphalMessageNode nodeB = new CyphalMessageNode(driverB, 20, CanFrame.Format.CLASSIC, System::nanoTime, limits)) {
        nodeB.subscribe(1000, msg -> {
            byte[] payload = msg.getPayload();
            long rxNanos = msg.getReceptionTimestampNanos();
        });
        nodeB.registerService(50, req -> new byte[] {42});

        nodeA.publishMessage(1000, 3, new byte[] {1, 2, 3});
        nodeB.pollAvailable();

        ServiceCall call = nodeA.callService(20, 50, 2, new byte[] {7}, 1_000_000_000L);
        while (!call.getResponse().isDone()) {
            nodeB.pollAvailable();
            nodeA.pollAvailable();
        }
        ServiceResponse response = call.getResponse().get();
    }
}
```

## Implemented Scope & Limitations

- **CAN Framing & Identifiers (`io.github.cyphalj.transport.can`):**
  - 29-bit extended Cyphal/CAN v1.0 identifier codec (`CyphalCanId`), incremental CRC-16/CCITT-FALSE (`Crc16CcittFalse`), modulo-32 `TransferIdCounter`, and `CanTransferCodec` for Classic CAN (`MTU 8`) and CAN FD (`MTU 64`, legal DLC zero-padding).
  - Transport-neutral non-blocking `CanDriver` SPI and deterministic desktop `InMemoryCanBus` / `InMemoryCanDriver`.
- **Shared Endpoint (`CyphalMessageNode`):**
  - Assigned-ID (`0..127`) message pub/sub and unicast service request/response RPC (`callService`, `registerService`) sharing one caller-polled event loop (no hidden background threads).
  - Anonymous single-frame message endpoints (`CyphalMessageNode.anonymous(...)` and `publishAnonymousMessage(...)`) enforcing Cyphal v1.0 §4.2.1.1 single-frame rules (`<= 7B` Classic CAN, `<= 63B` CAN FD).
  - Immutable builder configuration (`CyphalMessageNodeLimits.builder()`) bounding RX/TX sessions, in-flight assemblies, frames per transfer, logical payload bytes, and timeouts.
- **Build-Time DSDL Code Generator (`tools/dsdl-java-generator/` & Maven `:dsdl-generator` zip):**
  - Generates zero-dependency Java 8 (`DsdlBitCodec` + `java.base`) classes from DSDL schemas via `pydsdl 1.25.0` and `Jinja2 3.1.6`.
  - Supports `bool`, `uint1..64`, `int2..64`, `float16/32/64`, `void1..64`, scalar constants, fixed/variable arrays, nested `@sealed`/`@extent` composites, `@union`, services, `_cj_`-isolated locals, `serializeTo`, zero-slice `deserialize(src, off, len)`, and `--version-naming {stable,versioned}`.
- **Known Scope Exclusions:**
  - Strict `[minimum, maximum]` constructor checks throw `IllegalArgumentException`; `truncated`/`saturated` cast modes are **not** implemented.
  - Small unsigned integer arrays (`uint8[]`, `uint16[]`, etc.) map to `long[]` for source API compatibility.
  - No physical CAN driver ships in the library; consumers targeting real CAN buses must implement `CanDriver`.

## Build & Documentation

```bash
./mvnw --batch-mode --no-transfer-progress clean verify
./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=python3
(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)
```

Key guides and reports:
- [Installation & External Consumer Guide](docs/development/EXTERNAL-CONSUMER.md)
- [Building & Packaging Guide](docs/development/BUILDING.md)
- [Architecture Overview](docs/architecture/overview.md)
- [Message Pub/Sub Guide](docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md)
- [Service Request/Response Guide](docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md)
- [Build-Time DSDL Generator Guide](tools/dsdl-java-generator/README.md)
- [Cyphal v1.0 Traceability Matrix](docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md)
- [Embedded Java Compatibility Assessment](research/phase-5/embedded-java-compatibility-assessment.md)
- [Release 0.1.0 Package & Checklists](docs/release/RELEASE-0.1.0.md)
- [Contributing](CONTRIBUTING.md) | [Changelog](CHANGELOG.md) | [License](LICENSE) | [Third-Party Notices](THIRD_PARTY_NOTICES.md)

## Research Integrity & Author

Claims of protocol conformance, interoperability, bounded memory, and platform support apply strictly to verified desktop/VM, `InMemoryCanBus`, and Linux `vcan0` checks. Cyphal and its specification are not authored or owned by this project.

Author: Yuvraj Singh

## License

Original Cyphal-J project materials are licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
