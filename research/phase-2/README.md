# Phase 2 — Technical Design

Phase 2 converts the Cyphal-J research direction into an evidence-based, implementable design. Decisions remain provisional where explicitly marked; no protocol conformance, performance, determinism, or hardware validation is implied by a design approval.

## Step status

| Step | Topic | Status | Decision |
|---|---|---|---|
| 2.1 | Specification baseline and technical scope | Approved working baseline | Two-track v1.0 compatibility / v1.1 forward research |
| 2.2 | Architecture design | Adopted working baseline | Layered modular architecture |
| 2.3 | Embedded Java platform investigation | Research completed; platform not selected | GO for further evaluation |
| 2.4 | Implementation strategy | Approved working direction | Independent Java protocol engine + replaceable native CAN driver |
| 2.5 | DSDL design and Java code-generation feasibility | Local research/validation report requires reconciliation with repository | CONDITIONAL GO |
| 2.6 | DSDL-to-Java generator proof of concept | Codex reports local F1/F2 PoC validation; changes/results not yet reconciled to this branch | CONDITIONAL GO for F1/F2 only |
| 2.7 | Testing and benchmarking plan | Proposed plan committed to review branch; pending project-owner approval | GO recommendation |
| 2.8 | Phase 2 final technical decision | Pending | — |

## Decisions and research records

- [Step 2.4 — Implementation Strategy Evaluation](./step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](./step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](./step-2.6-dsdl-java-generator-poc.md)
- [Step 2.7 — Testing and Benchmarking Strategy](./step-2.7-testing-and-benchmarking-plan.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](../../design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [GitHub Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Current working direction

Cyphal-J will implement Cyphal protocol processing independently in Java. Platform-specific native code may provide CAN frame I/O, but it must not become the protocol engine. PyDSDL is the parser and semantic-analysis frontend. The generator PoC and the protocol engine remain separate workstreams: a narrow DSDL generation success is not evidence of transport conformance.

The initial protocol test baseline is Cyphal v1.0 over CAN. Cyphal v1.1 remains a separate forward-compatibility research track. The exact normative requirements must be mapped to tests before conformance claims are made.

## Step 2.6 evidence reconciliation

A Codex execution report supplied by the project owner states that the local F1/F2 generator tests, independent vectors, reproducibility checks, Java compilation, and Java verification passed in a pinned Python/JDK environment. The report also states that the changes remain uncommitted locally. The current GitHub default-branch Step 2.6 record still describes execution as pending, and the new results report/source changes have not yet been reconciled into this review branch.

Accordingly, this Phase 2 index records the Codex results as **reported local evidence**, not independently re-executed or published repository evidence. The precise scope is F1/F2 only; it does not establish full DSDL support, Cyphal conformance, interoperability, or Embedded Java compatibility.

## Research integrity

- A GO decision is permission to investigate or proceed within the stated scope, not proof of implementation correctness.
- All compatibility claims require independent interoperability evidence.
- All performance, memory, and determinism claims require reproducible measurements on specified runtimes and hardware.
- The Cyphal protocol and specification are not authored or owned by this project.
