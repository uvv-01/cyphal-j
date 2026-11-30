# Phase 2 — Technical Design

Phase 2 converts the Cyphal-J research direction into an evidence-based, implementable design. Decisions remain provisional where explicitly marked; no protocol conformance, performance, determinism, or hardware validation is implied by a design approval.

## Step status

| Step | Topic | Status | Decision |
|---|---|---|---|
| 2.1 | Specification baseline and technical scope | Approved working baseline | Two-track v1.0 compatibility / v1.1 forward research |
| 2.2 | Architecture design | Adopted working baseline | Layered modular architecture |
| 2.3 | Embedded Java platform investigation | Research completed; platform not selected | GO for further evaluation |
| 2.4 | Implementation strategy | Approved working direction | Independent Java protocol engine + replaceable native CAN driver |
| 2.5 | DSDL design and Java code-generation feasibility | Research completed; executable validation pending | CONDITIONAL GO for custom Java generation |
| 2.6 | DSDL-to-Java generator proof of concept | Research and PoC plan recorded; execution pending | CONDITIONAL GO |
| 2.7 | Testing and benchmarking plan | Pending | — |
| 2.8 | Phase 2 final technical decision | Pending | — |

## Decisions and research records

- [Step 2.4 — Implementation Strategy Evaluation](./step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](./step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](./step-2.6-dsdl-java-generator-poc.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](../../design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [GitHub Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Current working direction

Cyphal-J will implement Cyphal protocol processing independently in Java. Platform-specific native code may provide CAN frame I/O, but it must not become the protocol engine. DSDL parsing and semantic analysis will reuse PyDSDL. Java generation will use Nunavut only if a clean, maintainable extension route is demonstrated; otherwise, a direct PyDSDL AST + Jinja2 generator will be evaluated without reimplementing the DSDL parser.

## Current execution environment limitation

The research container has Python 3.13.5 and JDK 21, but does not have Python 3.11, Nunavut, or PyDSDL installed. Network access is disabled in this container, so the pinned toolchain could not be installed here. This is an execution blocker, not a PoC failure. No generated Java, compilation, or serialization tests have been claimed.

## Research integrity

- A GO decision is permission to investigate or proceed within the stated scope, not proof of implementation correctness.
- All compatibility claims require independent interoperability evidence.
- All performance, memory, and determinism claims require reproducible measurements on specified runtimes and hardware.
- The Cyphal protocol and specification are not authored or owned by this project.
