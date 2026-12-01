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

## Implementation foundation status

Phase 3 foundation work (Step 3.1) is being consolidated for integration. The approved decisions establish Java 8 as the portable-core compatibility baseline and a single-module Maven project structure. The root build uses a checksum-pinned Maven Wrapper (Maven 3.9.16), JUnit Jupiter, a class-file compatibility guard, and GitHub Actions coverage for JDK 17/21 plus Windows wrapper and Linux/Windows DSDL reproducibility checks. The hosted CI matrix has passed on the current implementation commit. This verifies the build foundation and bounded DSDL PoC, not protocol behavior or execution on a Java 8/Embedded Java runtime.

The reviewed Step 2.6 F1/F2 source package remains under `tools/dsdl-java-poc/`. Its recorded tests establish only the bounded PoC scope, not complete DSDL support, Cyphal conformance, CAN interoperability, or Embedded Java compatibility. See the [Step 2.6 results](research/phase-2/step-2.6-poc-results.md), [Step 3.1.6 report](research/phase-3/step-3.1.6-testing-and-ci-foundation.md), [building guide](docs/development/BUILDING.md), [testing guide](docs/development/TESTING.md), [contribution guidelines](CONTRIBUTING.md), and [architecture overview](docs/architecture/overview.md).

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project; this repository does not imply OpenCyphal endorsement.

## Author

Yuvraj Singh


## License

Original Cyphal-J project materials are licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [Third-Party Notices](THIRD_PARTY_NOTICES.md). Third-party specifications, data-type definitions, dependencies, and trademarks remain subject to their own terms; the project license does not relicense them.
