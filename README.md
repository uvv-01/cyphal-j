# Cyphal-J

An independently authored Java implementation and evaluation project for the Cyphal communication protocol, with a focus on Embedded Java environments.

## Research objective

Investigate whether a modular Java protocol implementation can provide interoperable Cyphal communication in Embedded Java environments while meeting practical memory, execution, and hardware-integration requirements.

This repository is in the research and technical-design stage. It does not yet claim a complete implementation, protocol conformance, hardware interoperability, deterministic timing, or production readiness.

## Current technical direction

- Independently authored Java protocol engine.
- Initial transport focus: Cyphal/CAN.
- Replaceable CAN driver boundary, with native platform adapters permitted for hardware access.
- Desktop simulation through the same driver contract.
- Cyphal v1.0 as a controlled initial compatibility baseline; v1.1 tracked separately as an evolving forward-compatibility direction.
- PyDSDL and Nunavut being evaluated for build-time DSDL parsing and Java code generation.

## Research status

See [Phase 2 — Technical Design](research/phase-2/README.md) for step-by-step decisions and current status.

Key records:
- [Step 2.4 — Implementation Strategy](research/phase-2/step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](research/phase-2/step-2.5-dsdl-design.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project.

## Author

Yuvraj Singh
