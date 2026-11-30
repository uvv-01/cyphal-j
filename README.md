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
- PyDSDL as the DSDL parser and semantic-analysis frontend.
- Evaluate Nunavut's public programmatic generation hooks; if that integration is not clean and maintainable, use a Cyphal-J-owned Jinja2 generator over the PyDSDL AST.

## Research status

See [Phase 2 — Technical Design](research/phase-2/README.md) for step-by-step decisions and current status.

Key records:
- [Step 2.4 — Implementation Strategy](research/phase-2/step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](research/phase-2/step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](research/phase-2/step-2.6-dsdl-java-generator-poc.md)
- [Step 2.7 — Testing and Benchmarking Strategy](research/phase-2/step-2.7-testing-and-benchmarking-plan.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project.

## Author

Yuvraj Singh
