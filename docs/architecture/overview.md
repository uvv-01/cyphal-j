# Cyphal-J Architecture Overview

## Research and implementation boundary

Cyphal-J is an independently authored Java implementation and evaluation project. The initial implementation target is Cyphal/CAN with a controlled v1.0 compatibility baseline. Cyphal v1.1 is tracked separately as forward-compatibility research.

The project is not yet a complete protocol implementation.

## Logical architecture

Application -> public API -> node/message/service layers -> transfer engine -> Cyphal/CAN mapping -> transport-neutral CAN driver -> in-memory or platform adapter.

## Responsibility boundaries

- Public API: stable user-facing contracts.
- Node lifecycle: node identity/configuration and start/stop.
- Message/service layer: publish/subscribe and request/response.
- Protocol processing: Cyphal semantics and version-specific rules.
- Transfer engine: framing, transfer state, reassembly and validation.
- CAN identifier mapping: v1.0 message/service 29-bit identifier encoding/decoding, implemented in Step 3.3.
- Driver contract: frame-level send/receive and capabilities, implemented in Step 3.2.
- Platform adapter: native or OS-specific CAN frame I/O, future work.

Protocol code depends on abstractions, not a concrete OS/native implementation. The initial build is a single Maven module.

## DSDL

PyDSDL is the planned parser/model frontend. Java generation is build-time tooling. The existing F1/F2 DSDL PoC is a bounded experiment, not complete DSDL support.

## Compatibility and platform status

- Portable core baseline: Java 8 source/API/bytecode.
- Build/test JDK: 17 or 21.
- Embedded Linux is the first runtime evaluation candidate.
- No board, MCU, CAN controller, final runtime or physical adapter is selected.

## Verification boundaries

The in-memory driver is not a model of physical CAN arbitration or timing. Identifier unit tests validate field mapping and reserved-bit rules but do not prove independent interoperability or complete Cyphal/CAN conformance.

See ADR-008 through ADR-013 for architecture decisions.
