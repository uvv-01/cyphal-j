# Cyphal-J Architecture Overview

## Research and implementation boundary

Cyphal-J is an independently authored Java implementation and evaluation project targeting the **Cyphal/CAN v1.0** communication protocol. Cyphal v1.1 wire behavior, multi-bus redundancy, and physical CAN hardware drivers are outside the current implementation.

This document describes the implemented pure-Java protocol core and build-time DSDL tooling, and separates them from deferred physical hardware and embedded runtime integration.

## Logical architecture

```mermaid
flowchart TD
    subgraph BuildTime["Build-Time Tooling (Python >= 3.9, Excluded from Java Runtime)"]
        SCHEMAS["DSDL Definitions (.dsdl)"] --> GEN["tools/dsdl-java-generator/generate.py (pydsdl + Jinja2)"]
        GEN --> GENERATED["Generated Java 8 DSDL Classes"]
    end

    subgraph Runtime["Runtime Java 8 Core (java.base Only)"]
        APP["Application"] --> GENERATED
        APP --> NODE["CyphalMessageNode (Subscriptions, Anonymous TX/RX, Service RPC, poll loop)"]
        GENERATED --> BIT["DsdlBitCodec"]
        NODE --> LIMITS["CyphalMessageNodeLimits & CyphalMessageNodeStatistics"]
        NODE --> ENGINE["CanTransferCodec, CyphalCanId, Crc16CcittFalse, TransferIdCounter"]
        ENGINE --> DRIVER["CanDriver SPI (CanFrame, CanDriverCapabilities, CanSendResult)"]
    end

    DRIVER --> MEM["InMemoryCanDriver / InMemoryCanBus (Software Simulation)"]
    DRIVER -.-> HW["Platform / Hardware CanDriver (Deferred External Adapter)"]
```

## Responsibility boundaries

- **Public API:** Small immutable value objects, configuration builders (`CyphalMessageNodeLimits.builder()`), and explicit polling/result contracts (`MessagePublishResult`, `ServiceCall`, `CyphalMessageNodeStatistics`).
- **Node lifecycle (`CyphalMessageNode`):** Implements `AutoCloseable` with an idempotent `close()` that fails pending calls with `IllegalStateException`, clears receive/assembly buffers, disables subsequent `poll()` and new submissions/registrations, and leaves `CanDriver` open/close ownership to the caller.
- **Message and service layer:** `CyphalMessageNode` is the single shared Cyphal/CAN v1.0 endpoint for publish/subscribe messages, anonymous single-frame broadcasts (`CyphalMessageNode.anonymous(...)`), and unicast service request/response RPC (`callService`, `registerService`). One `poll()` / `pollAvailable()` owner serves both messages and services so neither competes for incoming frames.
- **Transfer engine (`CanTransferCodec`, `Crc16CcittFalse`, `TransferIdCounter`):** Single-frame (`0..7` B Classic CAN, `<= 63` B CAN FD) and multi-frame segmentation/reassembly, toggle/SOT/EOT tail-byte framing, CRC-16/CCITT-FALSE verification, modulo-32 sequence tracking, and legal CAN FD DLC zero-padding.
- **Identifier mapping (`CyphalCanId`):** 29-bit extended Cyphal/CAN v1.0 message, anonymous message, and service CAN-ID encoding/decoding, including transmit-`1` / receive-ignore bits `22..21` and rejection of invalid reserved bits or 11-bit standard frames.
- **Driver contract (`CanDriver`):** Frame-level non-blocking `send(CanFrame)` and `poll()`, immutable `CanDriverCapabilities`, and `CanSendResult` outcomes.
- **In-memory driver (`InMemoryCanBus`, `InMemoryCanDriver`):** Deterministic synchronous frame fan-out and bounded receive queues for software testing.
- **Service sessions:** Outgoing request counters are scoped by `(server node-ID, service-ID)` and idle service TX sessions past `transferIdTimeoutNanos` are pruned; incoming registered-service requests are deduplicated and ordered per `(client node-ID, service-ID)` session while unregistered-service requests are framed/counted without evicting registered sessions; responses are matched by exact `(server node-ID, service-ID, Transfer-ID)` with immediate slot cleanup on completion or failure.
- **Platform adapter (deferred):** Physical OS/SocketCAN, JNI/SNI, or controller-specific `CanDriver` implementations live outside the portable core JAR and remain deferred future work.

The portable Java protocol engine owns protocol semantics. Platform adapters, when implemented, own only hardware/OS frame I/O and related native integration.

## Dependency direction

Application-facing layers depend on protocol abstractions. Protocol code depends only on `CanDriver` and `java.base`, not on any concrete OS, JNI, or vendor implementation. Concrete platform adapters implement `CanDriver` externally.

The repository builds a single runtime Maven artifact (`io.github.uvv-01:cyphal-j`), keeping package boundaries clear by design, static checks (`jdeps`), and test suites rather than splitting into multiple runtime JARs.

## Build-time DSDL tooling

The build-time generator in `tools/dsdl-java-generator/` (also packaged as `:dsdl-generator` ZIP and installable via `pyproject.toml` as `cyphal-j-dsdl-gen`) uses `pydsdl 1.25.0` and `Jinja2 3.1.6` to generate standalone Java 8 source files targeting `io.github.cyphalj.dsdl.DsdlBitCodec`. Generated Java classes require no Python or PyDSDL at runtime. Earlier prototype work in `tools/dsdl-java-poc/` is retained for historical reference.

## Execution and resource design

The in-memory bus uses bounded queues and serialized delivery to make software tests deterministic; it does not model physical CAN bus arbitration or hardware latency. `CyphalMessageNode` spawns zero background threads and delegates polling cadence to the caller. On-target scheduling, JVM GC/memory budgets, and WCET on real embedded boards remain explicit future measurement tasks.

## Compatibility and platform status

- **Portable core baseline:** Java 8 source, API, and bytecode (`--release 8`, major version `52`, `java.base` only).
- **Build toolchain:** JDK 17+ (`maven-enforcer-plugin` enforces JDK `[17,)`), tested across OpenJDK/Liberica JDK 8, JDK 17, and GitHub Actions JDK 21.
- **Virtual-CAN verification:** Classic CAN and CAN FD interoperability verified locally on Ubuntu 24.04 `vcan0` against pinned `OpenCyphal/libcanard v4.0.0`.
- **Deferred targets:** No physical CAN transceiver/board, native driver, or Embedded JVM (MicroEJ, JamaicaVM, Liberica MinimalVM) has been executed; see the [Embedded Java Compatibility Assessment](../../research/phase-5/embedded-java-compatibility-assessment.md).

## Architecture decision records

See [`design/decisions/`](../../design/decisions/) (`ADR-008` through `ADR-016`), including:
- `ADR-008` — Java protocol engine with replaceable native CAN driver
- `ADR-009` — Java compatibility baseline
- `ADR-010` — Single-module Maven repository structure
- `ADR-012` — Transport-neutral CAN frame driver contract
- `ADR-015` & `ADR-016` — Cyphal/CAN transfer framing and service request/response semantics

Changes affecting portability, protocol ownership, public APIs, or runtime integration should be recorded in an ADR. For historical development reports, see [`research/`](../../research/) and the [Service Request/Response Guide](../development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md).
