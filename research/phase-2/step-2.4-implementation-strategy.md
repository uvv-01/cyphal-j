# Step 2.4 — Implementation Strategy Evaluation

**Project:** Cyphal-J  
**Decision status:** Approved working direction  
**Research stage:** Phase 2 — Technical Design  
**Decision date:** 30 November 2026  
**Decision owner / intended project author:** Yuvraj Singh  
**Repository:** [uvv-01/cyphal-j](https://github.com/uvv-01/cyphal-j)

## 1. Purpose

This decision evaluates how Cyphal-J should implement Cyphal while preserving the project's central research objective: an independently authored Java protocol implementation intended to be evaluated in Embedded Java environments.

The decision is about implementation boundaries and sequencing. It is **not** evidence that the implementation is complete, conformant, deterministic, interoperable, or suitable for a particular safety-critical deployment.

## 2. Decision

**Adopt Strategy C: an independently authored Java protocol engine behind a replaceable CAN-driver boundary.**

The Cyphal protocol logic remains Java. A platform-specific native component may be used where required to access a CAN controller, operating-system CAN stack, or Embedded Java runtime interface.

The native component is a hardware/OS adapter, not a wrapper that delegates the Cyphal protocol engine to an existing C implementation.

### Decision summary

| Area | Decision | Status |
|---|---|---|
| Core protocol engine | Implement independently in Java | Approved |
| Initial transport | CAN | Approved for initial scope |
| Hardware access | Replaceable driver interface; native adapters permitted | Approved |
| Desktop development | Driver simulator using the same interface | Approved |
| Existing C implementations | Use as references and interoperability peers | Approved |
| LibCANard JNI wrapper as primary engine | Do not use as the main research implementation | Rejected for primary path |
| DSDL generation | Evaluate existing tooling and custom Java templates in Step 2.5 | Pending |
| Runtime and board | Do not select yet | Deferred |
| Public API stability | Keep provisional until proof of concept | Deferred |
| Full implementation | Do not begin until remaining Phase 2 gates are closed | Deferred |

## 3. Strategies considered

### Strategy A — Independent Java implementation

Implement protocol processing in Java, including CAN identifier handling, transfer framing, transfer-ID state, reassembly, CRC, message/service processing, and node-facing APIs. Hardware access can still be provided by a native driver adapter.

**Strengths**
- The protocol engine is genuinely implemented in Java.
- The project controls its API, memory strategy, execution model, and internal architecture.
- The implementation can be tested independently of a particular board.
- It directly supports the project's Embedded Java research question.

**Costs and risks**
- Highest protocol implementation and verification responsibility.
- Greater risk of subtle interoperability defects unless requirements are traced to the specification and tested against independent implementations.
- More development effort than binding an existing implementation.

### Strategy B — Java wrapper around an existing C protocol implementation

Expose an existing C implementation, such as LibCANard, through JNI or a runtime-specific native interface.

**Strengths**
- Can shorten the path to an operational CAN protocol stack.
- Reuses an established implementation and its protocol work.
- Can be useful as a temporary comparison or test harness.

**Costs and risks**
- The central Cyphal protocol engine would not be an independently authored Java implementation.
- Native memory ownership, callbacks, threading, and runtime compatibility become additional integration concerns.
- It weakens the fit with the project's central research question.

**Decision:** Do not use this as the primary implementation strategy. Existing implementations remain valuable references and interoperability partners.

### Strategy C — Java protocol engine with native hardware transport

Keep protocol processing in Java and isolate hardware/OS access behind a small driver interface. Implement simulator and platform-specific adapters independently.

**Strengths**
- Preserves an independently authored Java protocol engine.
- Avoids making one hardware or operating-system interface part of the protocol core.
- Enables desktop simulation and repeatable protocol tests.
- Allows native integration to vary between Linux, MicroEJ SNI, and other Embedded Java environments.
- Supports measurement of Java-side memory and execution costs separately from driver costs.

**Costs and risks**
- Each target platform may require a different adapter.
- Native integration still needs explicit lifecycle, concurrency, buffer ownership, error and timing contracts.
- The Java/native boundary can become a source of copying and latency if poorly designed.

**Decision:** Selected as the best balance between research integrity and practical hardware integration.

## 4. Decision rationale and scoring

The following weighted scores are engineering judgement used to make the trade-offs explicit. They are **not benchmark results, measurements, or objective proof**.

| Criterion | Weight | A: Independent Java | B: C wrapper | C: Java + native driver |
|---|---:|---:|---:|---:|
| Original Java engineering | 25% | 5 | 2 | 5 |
| Embedded Java suitability | 20% | 4 | 3 | 5 |
| Maintainability | 15% | 4 | 3 | 4 |
| Hardware integration | 15% | 3 | 4 | 5 |
| Development efficiency | 10% | 2 | 5 | 4 |
| Testing and verification control | 10% | 4 | 3 | 5 |
| Runtime portability | 5% | 4 | 2 | 4 |
| **Weighted score** | **100%** | **3.95/5** | **3.00/5** | **4.65/5** |

Strategy C wins because it preserves Java ownership of protocol processing without forcing the project to write every hardware driver from scratch.

## 5. Responsibility boundary

### Java side — Cyphal-J owns

- Public node and application API.
- Node state and lifecycle at the protocol level.
- Protocol-version-specific processing.
- CAN identifier encode/decode and validation.
- Transfer framing and reassembly.
- Transfer-ID and timeout state.
- CRC calculation and validation.
- Priority and message processing.
- Initial v1.0 service request/response behavior.
- DSDL-generated type integration and serialization.
- Protocol error reporting and test instrumentation.

The exact division between transport and transfer processing must be refined against the normative specification during detailed design.

### Driver side — platform adapter owns

- Opening, configuring, and closing the CAN device/interface.
- Sending and receiving CAN frames.
- Translating platform-specific frame and error representations.
- Reporting receive timestamps where the platform exposes them.
- Applying hardware acceptance filters where supported and useful.
- Reporting bus, device, and I/O errors.
- Managing native resources and platform-specific lifecycle.

The driver must not silently perform Cyphal transfer processing or alter protocol semantics.

### Driver contract — provisional requirements

The driver API should be small and explicit. Its final Java signatures are deferred until the proof of concept.

It must define:
1. Frame representation, including extended CAN identifiers and payload length.
2. Send result and failure semantics.
3. Receive delivery semantics and timestamp availability.
4. Buffer ownership and whether data is copied or borrowed.
5. Concurrency/threading expectations.
6. Open/close lifecycle and resource cleanup.
7. Maximum supported frame payload and CAN/CAN-FD capability.
8. Backpressure and queue-overflow behavior.
9. Error reporting without crashing the protocol engine.

Do not assume that all platforms support identical CAN features. Capabilities must be discoverable or explicitly configured.

## 6. Version and transport strategy

### Initial compatibility baseline: Cyphal v1.0 over CAN

The initial protocol implementation will use a pinned, documented v1.0 compatibility baseline. This is a controlled engineering baseline, not a claim that v1.0 is the recommended direction for new deployments.

The v1.0 path must be tied to a specification traceability checklist before implementation. The checklist must cover all applicable CAN requirements, including identifier fields and reserved bits, frame tail byte, transfer framing, CRC, transfer-ID behavior, timeout rules, priority, and edge cases.

### Forward-compatibility track: Cyphal v1.1

Keep v1.1-specific semantics isolated so that evolving topic allocation/discovery and delivery behavior do not leak into the v1.0 implementation.

An important compatibility nuance must be preserved in the design: the current Cyphal v1.1 C implementation documentation describes CAN wire compatibility with v1.0 through pinned topics. For example, a v1.1 topic can be pinned to a v1.0 subject-ID. However, old v1.0 nodes do not participate in v1.1 service discovery, and the v1.1 model does not expose the same RPC model as v1.0. Therefore, wire compatibility must not be confused with identical discovery or service semantics.

The v1.1 direction is evolving. Before implementing or claiming support, re-check the current normative specification and test the exact required behavior.

## 7. Proposed logical architecture

This is a logical boundary diagram, not a finalized package or build-module layout.

```text
Application
    |
Cyphal-J public API
    |
Node manager
    |
Message / service facade
    |
Version-aware protocol layer
    |-- v1.0 compatibility path
    |-- v1.1 future path
    |
Transfer / CAN processing
    |
CAN driver interface
    |-- deterministic simulator
    |-- Linux CAN adapter
    |-- Embedded Java / MCU adapter
          |
       Native runtime or BSP interface
          |
       CAN controller / driver
```

The simulator and physical adapters must implement the same driver contract. Tests should be able to run against the simulator without requiring a physical board.

## 8. DSDL and generated types

DSDL code generation is a separate design problem and is not solved by this decision.

The working investigation path is to evaluate PyDSDL and Nunavut before considering a custom parser/compiler. Nunavut's language-generation architecture and custom-template extension points need to be examined directly. The project should avoid implementing a second DSDL parser unless the existing toolchain demonstrably cannot support the required Java target.

Proposed pipeline, subject to Step 2.5 validation:

```text
DSDL definitions
      |
PyDSDL parsing / model
      |
Nunavut generation pipeline + Java templates
      |
Generated Java types and serialization
      |
Cyphal-J protocol engine
```

Step 2.5 must determine whether this pipeline is technically viable, what support code is required, and how generated types can remain bounded and compatible with the chosen Java baseline.

## 9. Memory, execution, and real-time constraints

The architecture should support bounded and allocation-conscious operation, but no hard real-time or deterministic guarantee is made at this stage.

Design and proof-of-concept work must investigate:
- Fixed or explicitly bounded frame and transfer buffers.
- Maximum transfer sizes and reassembly limits.
- Avoiding unnecessary per-frame object creation.
- Explicit queue capacities and overflow policies.
- Predictable ownership of receive/transmit buffers.
- Avoiding unbounded work in driver callbacks.
- Threading and scheduling assumptions.
- Garbage collection behavior on each candidate runtime.
- Native-to-Java copy count and boundary-crossing overhead.

These are design targets and measurement questions, not established properties.

## 10. Verification obligations before implementation claims

The following evidence is required before making corresponding claims:

| Claim | Minimum evidence required |
|---|---|
| Protocol correctness | Requirement-to-test traceability and protocol-vector tests |
| Interoperability | Bidirectional tests with an independent implementation over a real or faithfully simulated CAN link |
| v1.0 compatibility | Tests covering applicable normative v1.0 CAN requirements |
| v1.1 compatibility | Explicitly scoped tests against a stable enough specification and independent peer |
| Embedded Java feasibility | Successful build and execution on the selected runtime/board |
| Memory boundedness | Documented bounds, stress tests, and measured allocation/peak-memory behavior |
| Performance | Reproducible benchmark methodology and raw results |
| Determinism / real-time behavior | Defined deadlines and workload plus suitable timing analysis and measurements; do not infer it from low average latency |

A simulator is necessary for repeatability but is not a substitute for hardware interoperability evidence.

## 11. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Protocol details implemented incorrectly | Build a normative traceability checklist and test vectors before coding |
| v1.1 evolves during development | Keep v1.1 isolated; record specification revision and defer unstable features |
| Native driver becomes too powerful | Restrict it to frame I/O and platform duties; keep protocol semantics in Java |
| Platform-specific assumptions spread into core | Use capability reporting and a stable driver boundary |
| Memory allocation becomes unpredictable | Set explicit bounds and measure allocation behavior on each runtime |
| DSDL generator proves difficult | Prototype the smallest representative DSDL types in Step 2.5 before committing to a generator architecture |
| Hardware access delays progress | Begin with a simulator and select hardware only after inventorying available equipment |

## 12. Work deliberately deferred

- Selecting MicroEJ, JamaicaVM, Liberica JDK, or another runtime as the final target.
- Selecting a specific board or CAN adapter.
- Choosing Maven/Gradle modules and final source package names.
- Stabilizing the public API.
- Building a full custom DSDL parser/compiler.
- Implementing UDP or other transports.
- Claiming complete protocol conformance.
- Claiming hard real-time behavior, deterministic execution, or production readiness.

## 13. Inputs to Step 2.5

Step 2.5 will investigate DSDL and Java code-generation feasibility. It must produce:

1. A concise map of the DSDL data model and serialization requirements relevant to the initial scope.
2. A technical review of PyDSDL and Nunavut architecture, including custom template extension points.
3. A comparison of generating Java classes versus hand-written serialization for a narrowly scoped proof of concept.
4. A proposed Java representation for fixed-size and variable-length fields.
5. Bounded-memory and allocation implications.
6. A small representative generated-type design or prototype specification.
7. A clear GO / CONDITIONAL GO / NO-GO decision for the Java generation pipeline.

No full parser or broad code generator should be built until this feasibility gate is passed.

## 14. References

- [Cyphal v1.0 specification](https://specification.opencyphal.org/Cyphal_Specification.pdf)
- [OpenCyphal — current project guidance and implementation overview](https://opencyphal.org/)
- [LibCANard — independent C implementation and reference material](https://github.com/OpenCyphal/libcanard)
- [Cy — Cyphal v1.1 C implementation, including pinned-topic and v1.0 CAN compatibility notes](https://github.com/OpenCyphal-Garage/cy)
- [Cyphal v1.1 early-preview RFC](https://forum.opencyphal.org/t/rfc-early-preview-of-cyphal-v1-1/2438)
- [Nunavut — DSDL code-generation toolchain](https://github.com/OpenCyphal/nunavut)
- [Nunavut language generation documentation](https://nunavut.readthedocs.io/en/latest/docs/languages.html)
- [MicroEJ SNI documentation](https://docs.microej.com/en/latest/VEEPortingGuide/sni.html)
- [JavaCAN — Linux SocketCAN Java binding candidate](https://github.com/pschichtel/JavaCAN)

## 15. Final status

**Step 2.4 is approved as the working implementation strategy.** Cyphal-J will pursue an independently authored Java protocol engine with a replaceable native CAN-driver boundary. This decision closes the strategy-selection task, but it does not close Phase 2 or authorize claims that the protocol implementation is already proven.

**Next:** Step 2.5 — DSDL Design and Java Code-Generation Feasibility.
