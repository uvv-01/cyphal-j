# Phase 2 — Technical Design

Phase 2 converts the Cyphal-J research direction into an evidence-based implementation design. It is complete as a technical-design phase. Completion does not mean that implementation, conformance, interoperability, performance, determinism, or hardware validation has been achieved.

## Step status

| Step | Topic | Status | Decision |
|---|---|---|---|
| 2.1 | Specification baseline and scope | Approved working baseline | Cyphal v1.0/CAN initial compatibility path; v1.1 forward research |
| 2.2 | Architecture design | Adopted working baseline | Layered modular architecture |
| 2.3 | Embedded Java platform investigation | Research completed; platform not selected | GO for staged evaluation |
| 2.4 | Implementation strategy | Approved working direction | Independent Java protocol engine + replaceable native/platform CAN driver |
| 2.5 | DSDL design and Java code-generation feasibility | Conditional GO | PyDSDL public AST + project-owned Java generation; scope validated only for F1/F2 |
| 2.6 | DSDL-to-Java generator proof of concept | Conditional GO for F1/F2; reviewed package integrated and verified | Four Python tests, generator reproducibility, Nunavut probe, pip check, Java 17 compile, and Java harness passed |
| 2.7 | Testing and benchmarking plan | Approved and merged | Verification methodology adopted; implementation tests remain future work |
| 2.8 | Phase 2 final technical decision | Complete — CONDITIONAL GO | Final design baseline and Phase 3 gates recorded |

## Decisions and research records

- [Step 2.4 — Implementation Strategy Evaluation](./step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](./step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](./step-2.6-dsdl-java-generator-poc.md)
- [Step 2.6 — PoC Results](./step-2.6-poc-results.md)
- [Step 2.6 — Reviewed PoC Reconciliation](./step-2.6-reconciliation-and-review.md)
- [Step 2.7 — Testing and Benchmarking Strategy](./step-2.7-testing-and-benchmarking-plan.md)
- [Step 2.8 — Phase 2 Final Technical Decision](./step-2.8-phase-2-final-technical-decision.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](../../design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [GitHub Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Final technical direction

- Independently authored Java protocol engine.
- Initial compatibility target: Cyphal v1.0 over CAN; this is a controlled research baseline, not a recommendation for new production deployments.
- v1.1 remains a separate forward-compatibility track until its normative target and feature scope are stable enough to test.
- Layered modular monolith; no premature multi-module split.
- Replaceable CAN frame driver; protocol semantics remain in Java.
- Deterministic in-memory driver before physical hardware integration.
- PyDSDL as the parser and semantic-model frontend; Java generation is project-owned and feature-scoped.
- Embedded Linux is the first runtime evaluation candidate, not a selected/validated platform. MicroEJ and JamaicaVM remain candidates.
- Build tool, Java baseline, public API, board, and CAN controller remain open decisions until evidence supports selection.

## Phase 2 completion and Phase 3 gate

**Phase 2 is complete as a technical-design phase. Phase 3 is CONDITIONAL GO.**

The reviewed Step 2.6 F1/F2 source package is integrated and has been revalidated in a fresh local Python environment. The generator reproduced the checked-in Java sources; all four Python unittests passed; the Nunavut public-API probe and `pip check` succeeded; and generated Java compiled with `javac --release 17` and passed the Java harness. The initial sandbox DNS failure was resolved by retrying the exact pinned dependencies with network access. See the [Step 2.6 results report](./step-2.6-poc-results.md) and [independent review](./step-2.6-independent-review.md).

The Step 2.6 verdict is **CONDITIONAL GO** for F1/F2 only. The dependency file is version-pinned, not hash-locked. Full DSDL support, Cyphal conformance, CAN interoperability, and Embedded Java compatibility remain unestablished. Step 3.1 has not started.

After that gate, Phase 3 proceeds through build/CI foundation, driver and clock contracts, normative CAN codec primitives, CRC and transfer-ID state, transfer engine, message/service APIs, expanded DSDL coverage, virtual-CAN interoperability, and finally a named embedded target.

See the Step 2.8 decision and Step 2.6 reconciliation record for acceptance gates, explicit non-goals, and claim restrictions.

## Research integrity

- A GO decision authorizes work only within its stated scope; it is not proof of correctness.
- Unit tests and self-round-trip tests do not establish interoperability.
- A simulator does not establish physical-bus compatibility.
- Performance, memory, and determinism claims require reproducible measurements on specified runtimes and hardware.
- Do not claim absolute worldwide novelty, Cyphal authorship, or OpenCyphal endorsement.
