# ADR-008: Java Protocol Engine with Replaceable Native CAN Driver

- **Status:** Accepted as working implementation direction
- **Date:** 30 November 2026
- **Decision owners:** Project author
- **Related research:** [Phase 2, Step 2.4](../../research/phase-2/step-2.4-implementation-strategy.md)

## Context

Cyphal-J needs an implementation strategy that preserves its research objective: an independently authored Java protocol engine evaluated in Embedded Java environments. Some candidate runtimes and operating systems expose CAN hardware through native interfaces or platform drivers rather than a portable Java API.

Three approaches were evaluated:
1. Implement the protocol engine independently in Java.
2. Wrap an existing C protocol engine and expose it to Java.
3. Implement the protocol engine in Java and isolate hardware access behind a replaceable driver boundary.

## Decision

Adopt approach 3.

Cyphal-J's protocol processing remains Java. A small platform adapter may use native code, JNI, MicroEJ SNI, or another runtime-specific integration mechanism to access the CAN device. The adapter is responsible for CAN frame I/O and platform lifecycle, not Cyphal protocol semantics.

A simulator must implement the same driver contract so protocol tests can run without physical hardware.

## Consequences

### Positive
- Keeps the protocol engine independently authored in Java.
- Separates protocol correctness from hardware integration.
- Supports desktop simulation and multiple embedded adapters.
- Enables separate measurement of Java protocol processing and native driver overhead.

### Negative / trade-offs
- Each platform may require a different adapter.
- Native integration adds lifecycle, buffer ownership, concurrency, and error-handling obligations.
- The driver contract needs careful design to avoid hidden copies and timing costs.

## Constraints

- Existing implementations such as LibCANard may be used as references and independent interoperability peers.
- The primary implementation must not delegate protocol processing to a C library.
- Do not assume JNI is available or appropriate on every Embedded Java runtime.
- Do not claim conformance, determinism, bounded memory, or hardware portability until verified.
- Keep the public API and build-module layout provisional until the proof of concept and platform investigation justify stabilization.

## Revisit triggers

Revisit this decision if:
- The candidate Embedded Java runtime cannot support the required driver boundary.
- The native interface imposes unacceptable memory, latency, or lifecycle costs.
- A platform's constraints make an independent Java protocol engine infeasible.
- Step 2.6 PoC results contradict the assumptions behind this decision.

## Evidence

The decision is documented and evaluated in the linked Step 2.4 research record. It is an architectural choice, not a measured result.
