# Cyphal-J Architecture Overview

## Research and implementation boundary

Cyphal-J is an independently authored Java implementation and evaluation project. The initial implementation target is Cyphal/CAN with a controlled v1.0 compatibility baseline. Cyphal v1.1 is tracked separately as forward-compatibility research.

This document records the Cyphal-J architecture and distinguishes verified pure-Java protocol and build-time DSDL layers from deferred physical hardware and embedded runtime integration.

## Logical architecture

```text
Application
    |
Public Cyphal-J API
    |
Node lifecycle / orchestration
    |
Message and service layer
    |
Version-aware protocol processing
    |-- v1.0 compatibility path (messages and services over CAN)
    |-- v1.1 forward-compatibility path (separate)
    |
Transfer engine
    |
Cyphal/CAN transport mapping & session engine (implemented)
    |
Transport-neutral CAN frame driver contract (implemented)
    |-- deterministic in-memory driver (implemented)
    |-- platform-specific physical CAN adapter (deferred)
            |
         native / OS interface (where required)
            |
         CAN controller and hardware
```

## Responsibility boundaries

- **Public API:** stable user-facing contracts; keep it small until real use cases validate it.
- **Node lifecycle:** node identity/configuration, start/stop and composition.
- **Message/service layer:** `CyphalMessageNode` is the shared CAN endpoint for publish/subscribe and request/response. It owns the single driver polling loop so the two APIs do not compete for frames.
- **Protocol processing:** Cyphal semantics and version-specific rules.
- **Transfer engine:** framing, transfer state, reassembly and validation.
- **CAN transport:** Cyphal/CAN v1.0 message and service identifier mapping is implemented in Step 3.3; transfer framing is implemented in Step 3.5; message publication/subscription is integrated by Step 3.6; service request/response is implemented in Step 3.7 on the same polling endpoint.
- **Driver contract:** frame-level send/receive, capabilities and error reporting; implemented in Step 3.2.
- **Identifier mapping:** message/service CAN ID encoding/decoding, including reserved-bit semantics; implemented in Step 3.3.
- **In-memory driver:** deterministic synchronous frame fan-out and bounded receive queues; implemented for software tests only.
- **Service sessions:** outgoing request counters are scoped by (server node-ID, service-ID); incoming requests are deduplicated and ordered per client/service session; responses are matched by server/service/Transfer-ID with no response-order restriction and temporary multi-frame response reassembly slots are cleaned up immediately after completion/failure.
- **Node shutdown:** `CyphalMessageNode` implements `AutoCloseable` with an idempotent `close()` that fails pending calls with `IllegalStateException`, clears receive/assembly buffers, disables subsequent `poll()` and new submissions/registrations, and leaves the caller-owned `CanDriver` lifecycle to the caller.
- **Platform adapter:** native or OS-specific CAN frame I/O, timestamps, filters and hardware errors; future work.

The portable Java protocol engine owns protocol semantics. Native code, if needed, owns only platform-specific frame I/O and related hardware integration.

## Dependency direction

Application-facing layers depend on protocol abstractions. Protocol code depends on transport/driver contracts, not on a concrete OS or native implementation. Concrete platform adapters implement the driver contract from outside the protocol core.

The initial build is a single Maven module. Logical package boundaries are enforced through design, code review and tests; they are not separate Maven artifacts.

## DSDL

PyDSDL is the planned parser/model frontend. Java generation is build-time tooling. Generated Java types must follow the Java 8 source/API baseline and must not require Python at runtime.

The build-time generator in `tools/dsdl-java-generator/` (packaged as `:dsdl-generator` zip) targets `io.github.cyphalj.dsdl.DsdlBitCodec` using `pydsdl 1.25.0` and `Jinja2 3.1.6`. Historical Step 2.6 PoC experiments remain archived under `tools/dsdl-java-poc/`.

## Execution and resource design

The in-memory path uses bounded queues and serialized bus operations to make software tests repeatable. This is not a model of CAN arbitration or hardware timing. Threading, scheduling, memory budgets and embedded runtime integration remain explicit design/measurement tasks. Do not assume that a JVM implementation is real-time deterministic merely because it is Java.

## Compatibility and platform status

- Portable core baseline: Java 8 source/API/bytecode.
- Build/test JDK: 17 or 21.
- Embedded Linux is the first runtime evaluation candidate.
- No board, MCU, CAN controller, final runtime or physical adapter is selected.
- MicroEJ and JamaicaVM require separate compatibility investigations before support can be claimed.

## Architecture decision records

See:
- ADR-008 — Java protocol engine with replaceable native CAN driver.
- ADR-009 — Java compatibility baseline.
- ADR-010 — single-module Maven repository structure.
- ADR-012 — transport-neutral CAN frame driver contract.

Changes to these boundaries should be discussed and recorded in an ADR when they materially affect portability, protocol ownership, public APIs, or runtime integration.

## Step 3.7 service processing

The service API is exposed by the existing `CyphalMessageNode`, preserving one `poll()` owner per driver and keeping message subscribers operational alongside service clients and handlers. Requests and responses carry opaque serialized bytes. The endpoint reuses `CanTransferCodec` for framing and CRC; it does not serialize DSDL types.

Service response matching uses the exact server node-ID, service-ID, and echoed Transfer-ID. Responses are independent pending transactions and may complete out of request order; the receiver therefore does not apply message sequence ordering to responses. Request receive sessions retain ordering and duplicate state (with `reorderedTransfers` remaining message-only, while held/stale service requests are tracked via `bufferedTransfers` and `serviceStaleRequests`). Pending calls, service receive sessions, shared in-flight/buffered assemblies (with unified oldest-assembly eviction across messages and services), per-transfer frames, and payload sizes have explicit configured limits.

See the [service request/response guide](../development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md), [ADR-016](../../design/decisions/ADR-016-service-request-response.md), and [Step 3.7 report](../../research/phase-3/step-3.7-service-request-response.md). This is an initial service implementation, not a claim of full Cyphal conformance, hardware validation, or external-node interoperability.
