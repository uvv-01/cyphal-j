# Cyphal-J Architecture Overview

## Research and implementation boundary

Cyphal-J is an independently authored Java implementation and evaluation project. The initial implementation target is Cyphal/CAN with a controlled v1.0 compatibility baseline. Cyphal v1.1 is tracked separately as forward-compatibility research.

The project is not yet a complete protocol implementation. This document records the intended boundaries, not a claim that every component already exists.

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
    |-- v1.0 compatibility path
    |-- v1.1 forward-compatibility path (separate)
    |
Transfer engine
    |
Cyphal/CAN transport mapping
    |
Transport-neutral CAN frame driver contract
    |-- deterministic in-memory driver
    |-- platform-specific CAN adapter (future)
            |
         native / OS interface (where required)
            |
         CAN controller and hardware
```

## Responsibility boundaries

- **Public API:** stable user-facing contracts; keep it small until real use cases validate it.
- **Node lifecycle:** node identity/configuration, start/stop and composition.
- **Message/service layer:** publish/subscribe and request/response abstractions.
- **Protocol processing:** Cyphal semantics and version-specific rules.
- **Transfer engine:** framing, transfer state, reassembly and validation.
- **CAN transport:** CAN identifier and Cyphal/CAN transfer mapping.
- **Driver contract:** frame-level send/receive, capabilities and error reporting. It must not implement Cyphal protocol semantics.
- **Platform adapter:** native or OS-specific CAN frame I/O, timestamps, filters and hardware errors. It remains optional and outside the portable core.

The portable Java protocol engine owns protocol semantics. Native code, if needed, owns only platform-specific frame I/O and related hardware integration.

## Dependency direction

Application-facing layers depend on protocol abstractions. Protocol code depends on transport/driver contracts, not on a concrete OS or native implementation. Concrete platform adapters implement the driver contract from outside the protocol core.

The initial build is a single Maven module. Logical package boundaries are enforced through design, code review and tests; they are not separate Maven artifacts.

## DSDL

PyDSDL is the planned parser/model frontend. Java generation is build-time tooling. Generated Java types must follow the Java 8 source/API baseline and must not require Python at runtime.

The existing F1/F2 DSDL PoC is a bounded experiment, not the production generator and not complete DSDL support.

## Execution and resource design

The initial desktop/in-memory path should be deterministic and easy to test. Threading, scheduling, queue bounds, memory budgets and embedded runtime integration remain explicit design/measurement tasks. Do not assume that a JVM implementation is real-time deterministic merely because it is Java.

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

Changes to these boundaries should be discussed and recorded in an ADR when they materially affect portability, protocol ownership, public APIs, or runtime integration.
