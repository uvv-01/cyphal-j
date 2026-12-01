# Cyphal-J

An independently authored Java implementation and evaluation project for the Cyphal communication protocol, with a focus on Embedded Java environments.

## Research objective

Investigate whether a modular Java protocol implementation can provide interoperable Cyphal communication in Embedded Java environments while meeting practical memory, execution, and hardware-integration requirements.

This repository is in the transition from technical design to controlled implementation. It does not yet claim a complete implementation, protocol conformance, hardware interoperability, deterministic timing, or production readiness.

## Current technical direction

- Independently authored Java protocol engine.
- Initial transport: Cyphal/CAN, with a controlled Cyphal v1.0 compatibility baseline.
- Cyphal v1.1 tracked separately as a forward-compatibility research direction.
- Replaceable CAN driver boundary; native code may provide platform-specific frame I/O, not protocol processing.
- Deterministic desktop/in-memory driver for repeatable tests.
- PyDSDL as DSDL parser/model frontend; Java code generation limited to verified feature scope.
- Embedded Linux is the first runtime evaluation candidate; no board or runtime has yet been selected.

## Research status

[Phase 2 — Technical Design](research/phase-2/README.md) is complete as a design phase, with a **CONDITIONAL GO** decision for Phase 3.

Key records:
- [Step 2.4 — Implementation Strategy](research/phase-2/step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](research/phase-2/step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](research/phase-2/step-2.6-dsdl-java-generator-poc.md)
- [Step 2.6 — PoC Results](research/phase-2/step-2.6-poc-results.md)
- [Step 2.6 — Reviewed PoC Reconciliation](research/phase-2/step-2.6-reconciliation-and-review.md)
- [Step 2.7 — Testing and Benchmarking Strategy](research/phase-2/step-2.7-testing-and-benchmarking-plan.md)
- [Step 2.8 — Phase 2 Final Technical Decision](research/phase-2/step-2.8-phase-2-final-technical-decision.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Next implementation gate

The reviewed Step 2.6 F1/F2 source package is integrated under `tools/dsdl-java-poc/`. A fresh isolated run passed generator reproducibility, all four Python unittests, the Nunavut public-API probe, `pip check`, `javac --release 17`, and the Java verification harness. The initial package-index DNS failure was resolved by retrying the exact pinned install with network access. This is a **CONDITIONAL GO** for the bounded F1/F2 PoC only; it does not establish complete DSDL support, Cyphal conformance, CAN interoperability, or Embedded Java compatibility. Step 3.1 has not started. See the [Step 2.6 results](research/phase-2/step-2.6-poc-results.md).

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project; this repository does not imply OpenCyphal endorsement.

## Author

Yuvraj Singh
