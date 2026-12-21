# Cyphal-J

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)

**Pure Java 8 implementation of the Cyphal/CAN v1.0 transport protocol and a build-time PyDSDL-to-Java code generator.**

- **Target Specification:** Cyphal/CAN v1.0 (Classic CAN 8-byte MTU and CAN FD 64-byte MTU)
- **Java Runtime Baseline:** Java 8+ bytecode (`--release 8`, major version `52`), depending exclusively on `java.base`
- **External Runtime Dependencies:** None
- **Artifact Coordinates:** `io.github.uvv-01:cyphal-j:0.2.0` *(source release baseline; `0.1.0` published on [Maven Central](https://central.sonatype.com/artifact/io.github.uvv-01/cyphal-j))*

---

## 1. Overview

Cyphal-J is an independently authored open-source Java library and research codebase implementing the **Cyphal/CAN v1.0** transport layer in pure Java alongside an ahead-of-time Python DSDL-to-Java compiler (`tools/dsdl-java-generator/`).

The project investigates how a strict, zero-external-dependency Java 8 core can implement Cyphal's bit-level serialization, 29-bit CAN identifier layout, multi-frame transfer segmentation and reassembly, CRC-16/CCITT-FALSE verification, and bounded Transfer-ID session tracking while isolating all OS- or hardware-specific CAN frame I/O behind a small non-blocking driver SPI (`CanDriver`).

> [!NOTE]
> **Independence Notice:** Cyphal and the Cyphal Specification are authored and published by OpenCyphal (CC BY 4.0). Cyphal-J is an independent implementation and research effort and is not endorsed by or affiliated with OpenCyphal.

---

## 2. Research Motivation and Design Principles

### Motivation
Embedded and vehicular Java applications often struggle to integrate lightweight decentralized protocols cleanly: typical Java networking stacks assume heap-heavy reflection, background executor pools, or third-party runtime dependencies that complicate embedded deployment and static verification. Cyphal-J evaluates an alternative design where:

1. **Protocol semantics remain pure, portable Java 8 (`java.base` only)** with zero reflection, dynamic proxies, or runtime code generation.
2. **All DSDL schema parsing happens at build time** (`pydsdl` + Jinja2 templates), emitting standalone `.java` classes that encode/decode fields directly via `DsdlBitCodec`.
3. **Hardware and OS CAN access stay outside the core library** behind a minimal frame-I/O interface (`CanDriver`), enabling deterministic in-memory simulation (`InMemoryCanBus`) and Linux SocketCAN `vcan0` interoperability testing without embedding JNI/native libraries inside the core JAR.
4. **Concurrency and resource bounds remain explicit**: `CyphalMessageNode` spawns no hidden background threads; callers drive frame reception via `poll()` / `pollAvailable()` and configure hard limits via `CyphalMessageNodeLimits.builder()`.

---

## 3. Architecture

Cyphal-J separates **build-time DSDL code generation** (Python tooling) from the **runtime Java 8 transport and serialization core**:

```mermaid
flowchart TD
    subgraph BuildTime["Build-Time DSDL Code Generation (Python >= 3.9, Not Needed at Runtime)"]
        DSDL["DSDL Schemas (.dsdl)"] --> GEN["generate.py / cyphal-j-dsdl-gen (pydsdl 1.25.0 + Jinja2 3.1.6)"]
        GEN --> TYPES["Generated Java 8 DSDL Classes"]
    end

    subgraph Runtime["Runtime Java 8 Library (java.base Only)"]
        APP["Application Code"] --> TYPES
        APP --> NODE["CyphalMessageNode (Pub/Sub, Anonymous TX/RX, Service RPC, Polling)"]
        TYPES --> CODEC["DsdlBitCodec (LSB-first Bit Packing & Unpacking)"]
        NODE --> LIMITS["CyphalMessageNodeLimits & CyphalMessageNodeStatistics"]
        NODE --> XFER["CanTransferCodec, CyphalCanId, Crc16CcittFalse, TransferIdCounter"]
        XFER --> DRV["CanDriver SPI (CanFrame, CanDriverCapabilities, CanSendResult)"]
    end

    DRV --> MEM["InMemoryCanDriver / InMemoryCanBus (Implemented & Tested)"]
    DRV -.-> HW["User / Platform Physical CanDriver (Deferred / External)"]
```

### Key Runtime Types (`io.github.cyphalj.*`)
- `io.github.cyphalj.dsdl.DsdlBitCodec` — Bit-level LSB-first serializer/deserializer, round-to-nearest-even IEEE-754 `float16` codec, `float32`/`float64`, and bounded offset reads/writes.
- `io.github.cyphalj.transport.can.CyphalCanId` — 29-bit extended identifier encoder/decoder for messages, anonymous single-frame messages, and unicast service requests/responses.
- `io.github.cyphalj.transport.can.Crc16CcittFalse` & `TransferIdCounter` — Transfer CRC-16 (`poly=0x1021, init=0xFFFF`) and modulo-32 sequence tracking (`difference`, `validate`).
- `io.github.cyphalj.transport.can.CanTransferCodec` — Single-frame and multi-frame encoding/decoding for Classic CAN (`MTU 8`) and CAN FD (`MTU 64` with legal DLC zero-padding).
- `io.github.cyphalj.transport.can.CyphalMessageNode` — Shared caller-polled node (`AutoCloseable`) managing subscriptions, anonymous single-frame broadcasts (`CyphalMessageNode.anonymous(...)`), unicast service calls (`ServiceCall`), registered service handlers (`ServiceHandler`), priority preemption, duplicate/stale suppression, and bounded session tables.
- `io.github.cyphalj.transport.can.CanDriver` & `InMemoryCanBus` — Frame-I/O boundary and deterministic in-memory simulation bus for software testing.

See [`docs/architecture/overview.md`](docs/architecture/overview.md) and the ADRs under [`design/decisions/`](design/decisions/) for module boundaries and design rationale.

---

## 4. Implemented Capabilities and Protocol Scope

Every status below reflects direct inspection of `src/main/java/`, `tools/dsdl-java-generator/`, `src/test/`, `tests/`, and `examples/`:

| Capability | Status | Details & Verification Basis |
| --- | --- | --- |
| **Cyphal/CAN v1.0 29-bit ID Codec (`CyphalCanId`)** | Implemented & Tested | Message (`0..8191`), anonymous message, unicast service (`0..511`), node IDs `0..127`; enforces transmit-`1`/receive-ignore reserved bits `22..21` and rejects reserved bits `23`/`7` and 11-bit standard frames. |
| **Transfer Framing (`CanTransferCodec`)** | Implemented & Tested | Single-frame (`0..7` B Classic CAN, `<= 63` B CAN FD) and multi-frame segmentation/reassembly with SOT/EOT/toggle tail bytes, modulo-32 TID, CRC-16/CCITT-FALSE, and legal CAN FD DLC zero-padding. |
| **Message Pub/Sub (`CyphalMessageNode`)** | Implemented & Tested | Per-subject TX TID counters, per-`(source, subject)` RX deduplication and priority preemption, anonymous single-frame TX/RX (`publishAnonymousMessage`), bounded reorder/assembly slots, idle session/assembly timeouts. |
| **Service Request/Response (`CyphalMessageNode`)** | Implemented & Tested | Outgoing `callService` (`ServiceCall` with non-blocking `Future<ServiceResponse>`), `registerService`, exact `(server, service, TID)` response matching, unknown-service flood isolation, idle TX session pruning past `transferIdTimeoutNanos`. |
| **In-Memory Bus & Driver (`InMemoryCanBus`)** | Implemented & Tested | Synchronous fan-out, loopback control, capability checks (`CLASSIC` / `CAN_FD`), bounded RX queue accounting. |
| **Build-Time DSDL Generator (`tools/dsdl-java-generator/`)** | Implemented & Tested | `bool`, `uint1..64`, `int2..64`, `float16/32/64`, `void1..64`, scalar constants, fixed/variable arrays (`long[]` for integer arrays), nested `@sealed`/`@extent` composites, `@union`, services, `_cj_` identifier collision safety, zero-slice `deserialize(src, off, len)`, `--version-naming {stable,versioned}`. |
| **Linux `vcan0` Interoperability (`libcanard v4.0.0` & `PyCyphal v1.27.1`)** | Verified Locally on Ubuntu VM | Bidirectional Classic CAN (`6/6` Step 3.9 + `11/11` `p4_case_01a..07` including TID half-modulo policy comparison) and CAN FD (`15/15` `p4_fd_case_01..10b` including 63 B anon, rollover, preemption & adversarial recovery) against pinned `libcanard v4.0.0`; plus `43` offline CAN vectors (`29` canonical + `14` negative/policy), `23` `pydsdl`/`Nunavut` DSDL parity vectors, and `18/18` live `vcan0` Classic/FD cases against pinned `PyCyphal v1.27.1`. |
| **Physical CAN / CAN FD Hardware & Transceivers** | Not Implemented / Deferred | Core library includes no physical controller or OS native `CanDriver`; physical CAN/CAN FD hardware driver and hardware interoperability testing are not yet implemented. |
| **Embedded MCU & Embedded JVM Execution** | Emulated ARM64 Only / Hardware Deferred | Core JAR compiles to Java 8 bytecode (`java.base` only) and runs under ARM64 QEMU user-mode emulation (`BellSoft Liberica JRE 8` and `JDK 17 MinimalVM`); physical ARM64/MCU boards, MicroEJ, and JamaicaVM remain untested/deferred. |
| **Real-Time / Hardware WCET Guarantees** | Not Implemented / Deferred | No hard real-time latency or WCET measurements exist. |
| **Redundant Transports, PnP Node-ID Allocator, Cyphal v1.1** | Not Implemented | Single-interface Cyphal/CAN v1.0 only; no multi-bus deduplication, no PnP allocator protocol service, and no Cyphal v1.1 wire path exist in code. |
| **Non-Default DSDL Cast Modes & Runtime DSDL Parser** | Not Implemented | Generated constructors enforce strict `[min, max]` validation (`IllegalArgumentException`); `saturated`/`truncated` integer cast-mode clamping/wrapping is not implemented; `>= 65`-bit integer scalars are rejected at codegen time; DSDL parsing runs only at build time. |

---

## 5. Installation and Quick Start

### Step 1: Declare Dependency in Your Project (Maven Central)

```xml
<dependency>
    <groupId>io.github.uvv-01</groupId>
    <artifactId>cyphal-j</artifactId>
    <version>0.2.0</version>
</dependency>
```

### Step 2: Optional Local Source Installation

If you want to build or test local modifications before using them from another Maven project (requires **JDK 17+** for Maven execution while compiling **Java 8** `--release 8` bytecode):

```bash
git clone https://github.com/uvv-01/cyphal-j.git
cd cyphal-j
./mvnw --batch-mode --no-transfer-progress install -DskipTests
```

### Step 3: Runnable Two-Node Quick Start (`InMemoryCanBus`)

`CyphalMessageNode` uses caller-driven polling (`poll()` / `pollAvailable()`). Always advance polling in your loop while waiting on `ServiceCall.getResponse()` because no background worker thread exists:

```java
import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.util.concurrent.TimeUnit;

public final class QuickStartExample {
    public static void main(String[] args) throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
                .incompleteTransferTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
                .maximumTransferPayloadBytes(4096)
                .build();

        try (InMemoryCanDriver driverA = bus.createDriver(caps, 64, false);
             InMemoryCanDriver driverB = bus.createDriver(caps, 64, false)) {
            driverA.open();
            driverB.open();

            try (CyphalMessageNode nodeA = new CyphalMessageNode(driverA, 10, CanFrame.Format.CLASSIC, System::nanoTime, limits);
                 CyphalMessageNode nodeB = new CyphalMessageNode(driverB, 20, CanFrame.Format.CLASSIC, System::nanoTime, limits);
                 CyphalMessageNode.Subscription sub = nodeB.subscribe(1000, msg -> {
                     System.out.println("Received subject=" + msg.getSubjectId()
                             + " from=" + msg.getSourceNodeId()
                             + " bytes=" + msg.getPayload().length
                             + " ts=" + msg.getReceptionTimestampNanos());
                 });
                 CyphalMessageNode.ServiceSubscription svc = nodeB.registerService(50, req -> {
                     byte[] body = req.getPayload();
                     return new byte[] {(byte) ((body.length > 0 ? body[0] : 0) + 1)};
                 })) {

                MessagePublishResult pub = nodeA.publishMessage(1000, 3, new byte[] {1, 2, 3});
                if (!pub.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("Publish failed: " + pub.getFailure());
                }
                nodeB.pollAvailable();

                ServiceCall call = nodeA.callService(20, 50, 2, new byte[] {41}, TimeUnit.SECONDS.toNanos(1));
                while (!call.getResponse().isDone()) {
                    nodeB.pollAvailable();
                    nodeA.pollAvailable();
                }
                ServiceResponse response = call.getResponse().get();
                System.out.println("Service reply byte[0]=" + (response.getPayload()[0] & 0xFF));
            }
        }
    }
}
```

For a complete standalone Maven consumer project using generated DSDL schemas (`acme.SensorReading` and `acme.GetScale`), see [`examples/external-consumer/`](examples/external-consumer/) and [`docs/development/EXTERNAL-CONSUMER.md`](docs/development/EXTERNAL-CONSUMER.md).

---

## 6. Build-Time DSDL Code Generation

DSDL compilation runs exclusively at build time and produces standalone Java 8 classes referencing only `DsdlBitCodec` and `java.base`:

- **Maven Archive Path (Path A):** Unpack `io.github.uvv-01:cyphal-j:0.2.0:zip:dsdl-generator` via `maven-dependency-plugin`, install `requirements.lock` (`pydsdl==1.25.0`, `Jinja2==3.1.6`), and execute `generate.py`:
  ```bash
  python3 target/dsdl-generator/generate.py --dsdl src/main/dsdl --out target/generated-sources/dsdl
  ```
- **Python CLI Path (Path B):** Install into a Python `>= 3.9` virtual environment (`setuptools>=68` required for source build) and invoke `cyphal-j-dsdl-gen`:
  ```bash
  python3 -m pip install ./tools/dsdl-java-generator
  cyphal-j-dsdl-gen --dsdl src/main/dsdl --out target/generated-sources/dsdl
  ```

Both paths generate byte-identical `.java` sources. See [`tools/dsdl-java-generator/README.md`](tools/dsdl-java-generator/README.md) for CLI options (`--lookup`, `--version-naming {stable,versioned}`) and exact type mappings.

---

## 7. Building from Source and Running Tests

| Check | Command |
| --- | --- |
| Default verify, packaging & `doclint` | `./mvnw --batch-mode --no-transfer-progress clean verify` |
| Full build with DSDL integration tests | `./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=python3` |
| Run JUnit suite directly on Java 8 JVM | `./mvnw --batch-mode --no-transfer-progress test -Pdsdl-codegen -Ddsdl.python=python3 -Djvm=/path/to/jdk8/bin/java` |
| Python DSDL generator unit tests | `(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)` |
| Python DSDL PoC reference tests | `(cd tools/dsdl-java-poc && python3 -m unittest discover -s tests -p "test_*.py" -v)` |
| Standalone consumer example | `(cd examples/external-consumer && mvn --batch-mode --no-transfer-progress clean test)` |
| Local Linux `vcan0` Classic & CAN FD interop | `./tests/interoperability/libcanard-v4/run_interop.sh all`<br>`./tests/conformance/run_phase4_conformance.sh`<br>`./tests/conformance/run_phase4_canfd_conformance.sh`<br>`./tests/interoperability/pycyphal/run_pycyphal_interop.sh` |
| Verify runtime module dependencies | `jdeps --print-module-deps target/cyphal-j-0.2.0.jar` *(reports `java.base`)* |

- **CI Coverage:** [`.github/workflows/java-ci.yml`](.github/workflows/java-ci.yml) runs default verification, `-Pdsdl-codegen`, `jdeps`, Java 8 major-version `52` verification on JDK 17 & 21, JDK 8 JVM execution, Windows Maven Wrapper verification, DSDL Python suites (Ubuntu & Windows), and `examples/external-consumer/`.
- **Virtual-CAN Workflow:** [`.github/workflows/vcan-interop.yml`](.github/workflows/vcan-interop.yml) is manual (`workflow_dispatch`) because hosted GitHub Ubuntu Azure kernels frequently omit the `vcan` kernel module; `vcan0` interoperability runs locally on Ubuntu/Linux hosts with `vcan` loaded.

See [`docs/development/BUILDING.md`](docs/development/BUILDING.md) and [`docs/development/TESTING.md`](docs/development/TESTING.md) for full details.

---

## 8. Compatibility, Runtime Boundaries, and Limitations

- **Compiled Target:** Java 8 (`--release 8`, classfile major version `52`); verified locally on OpenJDK 17 (`17.0.21.1+5-LTS`) and BellSoft Liberica JDK 8/17, and on GitHub Actions JDK 8, 17, and 21 (Ubuntu `x86_64` and Windows).
- **Runtime Dependencies:** `java.base` only (`junit-jupiter` and `jmh-*` are strictly Maven `test` scope and excluded from `cyphal-j-0.2.0.jar`).
- **Session Limits:** Default node configuration (`CyphalMessageNodeLimits.defaults()`) caps message/service RX session tables (`128`), shared in-flight/buffered transfers (`128`), frames per transfer (`256`), payload size (`16384` B), service TX sessions (`128`, idle-pruned past `2s`), message TX sessions (`128`, idle-pruned past `2s`), and pending service calls (`128`).
- **Verification Boundaries (Status Breakdown):**
  - **VERIFIED (software, Linux `vcan0`, & ARM64 QEMU):** Java 8 `CyphalCanId`, `Crc16CcittFalse`, `TransferIdCounter`, `CanTransferCodec` (Classic CAN + CAN FD DLC padding), `CyphalMessageNode` pub/sub, priority preemption, anonymous TX/RX (including trimmed CAN FD anonymous payloads), unicast service RPC, half-modulo TID boundaries, multi-node resource/eviction recovery, `DsdlBitCodec` + DSDL codegen subset (`23` `pydsdl`/`Nunavut` parity vectors), `libcanard v4.0.0` golden vectors (`24`) + live `vcan0` suites (`6` + `11` + `15`), `PyCyphal v1.27.1` CAN vectors (`29` canonical + `14` negative/policy) + `18` live `vcan0` Classic/FD suites, and ARM64 QEMU execution (`Liberica JRE 8` & `JDK 17 MinimalVM`).
  - **PARTIALLY VERIFIED:** High-rate burst loss `>=16` consecutive transfers within `transferIdTimeoutNanos` (Cyphal-J half-modulo treats `16..31` as stale until timeout, differing intentionally from single-interface `diff>1` peers like `libcanard`/`PyCyphal`); driver self-source message reception follows driver loopback configuration (filtering only illegal `src == localNodeId` service transfers per `§4.1.1.5`); GitHub Actions `vcan-interop.yml` is `workflow_dispatch`-only.
  - **UNVERIFIED (Deferred):** Physical CAN 2.0B / CAN FD controllers & transceivers, `CANFD_BRS`/`ESI` bit timing, bus-off recovery, physical ARM64/MCU hardware, `MicroEJ`, `JamaicaVM`, and hardware WCET/determinism.
  - **UNSUPPORTED (Excluded):** Cyphal v1.1 wire format, redundant CAN transport interfaces, Plug-and-Play node-ID allocation (`uavcan.pnp.*`), DSDL `truncated`/`saturated` integer cast-mode clamping/wrapping, `>=65`-bit integers, and runtime DSDL parsing.
- **Build Reproducibility Caveat:** `<project.build.outputTimestamp>` pins archive timestamps, and clean-clone builds on the same Ubuntu `x86_64` / JDK 17 toolchain match byte-for-byte; cross-OS and cross-JDK-vendor byte-for-byte identity is not claimed.

---

## 9. Repository Structure and Documentation

```text
cyphal-j/
├── pom.xml                           # Root Maven build, Java 8 target, -Pdsdl-codegen, -Prelease, Central Publishing
├── src/
│   ├── main/java/io/github/cyphalj/  # Pure Java 8 protocol & DSDL runtime core (20 files)
│   ├── main/assembly/                # Standalone :dsdl-generator ZIP assembly descriptor
│   ├── test/ & src/dsdl-integration-test/
│   └── test/resources/spec-vectors/  # Traceable Cyphal/CAN v1.0 wire vectors
├── tools/
│   ├── dsdl-java-generator/          # Build-time PyDSDL -> Java 8 generator & CLI package
│   └── dsdl-java-poc/                # Earlier PoC prototype retained for reference
├── examples/external-consumer/       # Independent Maven consumer project using custom .dsdl
├── tests/                            # Linux vcan0 conformance & interop (vs libcanard v4.0.0 & PyCyphal v1.27.1)
├── docs/                             # User guides, architecture overview, traceability matrix, release docs
├── design/decisions/                 # Architecture Decision Records (ADR-008 .. ADR-016)
└── research/                         # Technical evaluation logs, audit reports & verification evidence
```

Start with the [Documentation Index](docs/README.md):
- [Architecture Overview](docs/architecture/overview.md) & [ADRs](design/decisions/)
- [Installation & External Consumer Guide](docs/development/EXTERNAL-CONSUMER.md)
- [Building & Packaging Guide](docs/development/BUILDING.md) & [Testing Guide](docs/development/TESTING.md)
- [CAN Driver Contract](docs/development/CAN-DRIVER.md), [CAN Identifiers](docs/development/CYPHAL-CAN-IDENTIFIERS.md), [Framing](docs/development/CYPHAL-CAN-TRANSFER-FRAMING.md), [CRC & Transfer-ID](docs/development/CYPHAL-CAN-CRC-TRANSFER-ID.md)
- [Message Pub/Sub Guide](docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md) & [Service RPC Guide](docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md)
- [Cyphal v1.0 Traceability Matrix](docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md)
- [Release 0.2.0 Package & Verification Summary](docs/release/RELEASE-0.2.0.md) *(and prior [0.1.0 release record](docs/release/RELEASE-0.1.0.md))*

---

## 10. Research Publication

An accompanying technical report documenting the clean-room architecture, dual-oracle cross-language conformance against `libcanard v4.0.0` and `PyCyphal v1.27.1`, JMH/JFR runtime profiling, and ARM64 QEMU execution of Cyphal-J `v0.2.0` is published on Zenodo (`v1.1`, CC BY 4.0):

- **Report Title:** *Cyphal-J: Clean-Room Design, Dual-Oracle Cross-Language Conformance, and Runtime Evaluation of a Dependency-Free Java 8 Cyphal/CAN v1.0 Stack*
- **Zenodo Record (`v1.1`):** [https://zenodo.org/records/25463222](https://zenodo.org/records/25463222)
- **Version DOI (`v1.1`):** [`10.5281/zenodo.25463222`](https://doi.org/10.5281/zenodo.25463222)
- **Concept DOI (All Versions):** [`10.5281/zenodo.25461287`](https://doi.org/10.5281/zenodo.25461287)

*(Note: Research report version `v1.1` documents software baseline `v0.2.0`; the software release remains version `0.2.0` under Apache-2.0.)*

**Citation Example (Report `v1.1`):**

```text
Singh, Y. (2026). Cyphal-J: Clean-Room Design, Dual-Oracle Cross-Language Conformance, and Runtime Evaluation of a Dependency-Free Java 8 Cyphal/CAN v1.0 Stack (Version v1.1). Zenodo. https://doi.org/10.5281/zenodo.25463222
```

```bibtex
@techreport{singh2026cyphalj_v1_1,
  author      = {Singh, Yuvraj},
  title       = {{Cyphal-J}: Clean-Room Design, Dual-Oracle Cross-Language Conformance, and Runtime Evaluation of a Dependency-Free {Java 8} {Cyphal/CAN v1.0} Stack},
  year        = {2026},
  institution = {Zenodo},
  version     = {v1.1},
  doi         = {10.5281/zenodo.25463222},
  url         = {https://zenodo.org/records/25463222}
}
```

---

## 11. References, Contributing, and License

- **Upstream Ecosystem & References:**
  - [Cyphal Specification (OpenCyphal, CC BY 4.0)](https://opencyphal.org/specification/Cyphal_Specification.pdf)
  - [`OpenCyphal/libcanard`](https://github.com/OpenCyphal/libcanard) *(v4.0.0 pinned locally as `vcan0` interop peer)*
  - [`OpenCyphal/pydsdl`](https://github.com/OpenCyphal/pydsdl) *(build-time DSDL parser)*
  - [`OpenCyphal/nunavut`](https://github.com/OpenCyphal/nunavut) *(reference OpenCyphal DSDL transpiler)*
- **Contributing:** See [`CONTRIBUTING.md`](CONTRIBUTING.md).
- **Changelog:** See [`CHANGELOG.md`](CHANGELOG.md).
- **Author:** Yuvraj Singh
- **License:** Original Cyphal-J project materials are licensed under the **Apache License 2.0** ([`LICENSE`](LICENSE)). Third-party build, test, DSDL tooling, and specification notices are listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
