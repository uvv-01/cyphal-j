# Step 2.8 — Phase 2 Final Technical Decision

**Project:** Cyphal-J  
**Phase:** 2 — Technical Design  
**Decision status:** Final design baseline; Phase 3 entry remains conditional on the gates below  
**Decision date:** 1 December 2026  
**Decision owner / intended project author:** Yuvraj Singh

---

## 1. Executive decision

Phase 2 has established a coherent engineering direction for Cyphal-J. The project will pursue an independently authored Java protocol engine, initially targeting Cyphal/CAN, with a replaceable CAN frame driver and build-time DSDL-to-Java generation.

**Final recommendation: CONDITIONAL GO to Phase 3.**

**Phase 2 is complete as a technical-design phase.** This does not mean that every feasibility experiment has passed or that implementation may make conformance claims. Phase 3 may begin with repository/build foundations, reconciliation of the Step 2.6 PoC, and isolated protocol primitives. Full transfer-engine and API implementation must observe the entry gates below.

Conditions:
1. Reconcile the Step 2.6 local PoC source, fixtures, tests, dependency pins, and results into a reviewable repository revision.
2. Reproduce the reported F1/F2 results from a clean checkout and record the exact environment and commands.
3. Freeze the applicable Cyphal v1.0/CAN normative requirement traceability before implementing corresponding protocol behavior.
4. Keep hardware/runtime selection open until the available target and its CAN capabilities are verified.

No full DSDL support, Cyphal conformance, interoperability, bounded-memory guarantee, hard real-time behavior, embedded compatibility, or production readiness is claimed.

## 2. Phase 2 consolidation

| Step | Subject | Final status | What the evidence supports |
|---|---|---|---|
| 2.1 | Specification baseline and scope | Approved working baseline | Cyphal v1.0/CAN is the stable published initial compatibility target; v1.1 is tracked separately |
| 2.2 | Architecture | Adopted working baseline | Layered modular architecture with replaceable CAN driver |
| 2.3 | Embedded Java platforms | Research completed; no platform selected | Embedded Linux, MicroEJ, and JamaicaVM remain candidates requiring target-specific validation |
| 2.4 | Implementation strategy | Approved working direction | Independent Java protocol engine plus native/platform CAN frame adapter |
| 2.5 | DSDL design | Conditional GO | Use existing DSDL parser/model tooling; do not write a new parser; Java generation remains scoped to proven features |
| 2.6 | DSDL Java generator PoC | Conditional GO for F1/F2; repository reconciliation pending | Codex reports local tests and Java verification passed; these results are not yet reproducible from the current GitHub default branch |
| 2.7 | Testing and benchmarking | Approved plan; merged | Verification methodology is defined, not yet executed against a complete protocol implementation |
| 2.8 | Final technical decision | Complete — CONDITIONAL GO | Consolidated design and Phase 3 entry gates recorded here |

### Evidence classification

This project distinguishes:
- Research finding: supported by examined specifications, documentation, source code, or public repositories.
- Design decision: direction selected by the project; not a measurement.
- Reported local result: execution reported by the project owner/Codex but not yet reproduced from the repository.
- Verified repository result: source and test artifacts are present and a clean-checkout run has been recorded.
- Interoperability/hardware result: evidence from an independent peer or named physical target.

The Step 2.6 F1/F2 report currently belongs to the reported local result category. It must not be described as a verified repository result until the reconciliation gate is passed.

## 3. Protocol version and transport decision

### 3.1 Initial implementation target

Implement **Cyphal v1.0 over Cyphal/CAN** as the first controlled compatibility milestone.

Reasons:
- The v1.0 specification is a published normative baseline dated 16 May 2025.
- The initial requirements can be traced to stable clauses and test vectors.
- Existing independent implementations provide a practical basis for comparison.
- It matches the prior Phase 2 scope and avoids expanding the first implementation into evolving semantics before the basic transport is proven.

This is a research and compatibility sequencing decision. It is not a recommendation to select v1.0 for a new production deployment.

### 3.2 v1.1 strategy

Cyphal v1.1 remains a forward-compatibility research track, not part of the first implementation acceptance claim.

Public material examined includes an early-preview RFC and the evolving OpenCyphal-Garage Cy implementation. The v1.1 direction introduces material session/application behavior changes, including named topics, discovery, optional reliable delivery, and revised request/response behavior. The v1.1 CAN implementation describes a compatibility path for legacy v1.0 subject-based networks through pinned topics, but that does not mean all v1.0 discovery or service semantics are identical in v1.1.

Therefore:
- Do not implement v1.1 features in the v1.0 code path.
- Do not build a speculative generic abstraction for every evolving v1.1 feature now.
- Keep version-sensitive CAN identifier and transfer/session processing behind narrow internal boundaries where a real divergence exists.
- Reassess v1.1 when its normative specification and implementation guidance are sufficiently stable for a traceable implementation target.
- Before claiming v1.1 support, pin the normative revision, define the supported feature subset, and add independent interoperability tests.

### 3.3 Transport scope

Initial transport: **Cyphal/CAN**.

- Start with Classic CAN 2.0B extended frames for the first deterministic development and test path.
- Design the frame model so CAN FD can be supported without assuming every driver/runtime has it.
- Do not claim CAN FD support until frame length, DLC mapping, MTU configuration, controller, driver, and independent peer behavior are tested.
- Defer UDP, serial, redundant transport, and other media.

Classic CAN first is a development sequencing choice, not a statement that it is the preferred Cyphal CAN physical transport. The v1.0 specification identifies CAN FD as the primary transport.

## 4. Architecture decision

### 4.1 Selected architecture

Adopt a **layered modular monolith** initially. Do not split into multiple deployable modules or services without evidence that separate modules improve portability, testing, or maintenance.

    Application
        |
    Cyphal-J public API (provisional)
        |
    Node / lifecycle facade
        |
    Message and v1.0 service facade
        |
    Cyphal v1.0 transfer/session processing
        |
    Cyphal/CAN v1.0 framing and CAN-ID codec
        |
    Replaceable CAN driver interface
        |-------------------------------|
    Deterministic simulator        Platform adapter
                                        |
                                  OS / runtime native API
                                        |
                                  CAN controller / bus

DSDL-generated types are a separate build-time input to the application/API layer; they are not a transport layer.

### 4.2 Java/native responsibility boundary

**Java owns:**
- Cyphal node-facing API and protocol lifecycle.
- CAN identifier construction, parsing, and normative validation.
- Transfer framing and reassembly.
- Tail-byte sequencing and transfer-ID state.
- CRC and padding behavior.
- Message publish/subscribe processing.
- v1.0 service request/response behavior.
- Protocol timeouts, errors, and bounded resource policies.
- DSDL-generated type integration and serialization support.

**The platform adapter owns:**
- CAN device/interface open, configuration, and close.
- Sending and receiving CAN frames.
- Platform-specific frame and error translation.
- Timestamp reporting when available.
- Optional hardware acceptance filters.
- Native resource lifecycle and OS-specific behavior.

The adapter must not implement or silently alter Cyphal transfer semantics. JNI must not be assumed on every Embedded Java runtime; a runtime-specific mechanism such as MicroEJ SNI may be needed.

### 4.3 Driver contract requirements

Before any physical adapter is implemented, specify:
- 29-bit extended identifier representation.
- Data length and payload ownership/copy semantics.
- Send result and back-pressure behavior.
- Receive ordering and timestamp semantics.
- Threading and callback contract.
- Queue capacity and overflow policy.
- Open/close and error recovery.
- Classic CAN/CAN FD capability reporting.
- Maximum accepted frame length.
- Shutdown behavior and resource cleanup.

A deterministic in-memory driver is the first adapter. It must obey the same contract as a future physical driver.

## 5. DSDL and Java generation decision

### 5.1 Tooling direction

Do not implement a new DSDL parser or runtime DSDL interpreter.

Use PyDSDL as the parser and semantic-model source. The current narrow PoC direction uses a Python build-time generator and Jinja2 templates to emit Java source. Keep Python, PyDSDL, and template tooling out of the generated Java runtime.

Nunavut remains a candidate if its public programmatic generation APIs provide a clean, maintainable Java target integration. Custom template overrides alone do not prove that a new target language is registered. Do not maintain a broad Nunavut fork or monkey-patch its internals merely to force Java generation.

### 5.2 Scope of proven work

The reported PoC covers F1/F2 only:
- F1: fixed-width primitive fields.
- F2: non-byte-aligned field layout.

F3–F8 from the Step 2.6 fixture plan remain future work: fixed arrays, variable arrays, nested composites, unions, delimited composites/extents, and service definitions.

Do not advertise the generator as a general DSDL-to-Java compiler. Maintain a feature-support matrix and reject unsupported types clearly.

### 5.3 Mandatory Step 2.6 reconciliation

Before the generator is treated as a project dependency:
1. Add the actual generator source, templates, support code, fixtures, expected vectors, tests, and dependency pins to GitHub.
2. Include a results report with exact commands, tool versions, Java compiler version, and test output.
3. Run the suite from a clean checkout in a documented environment.
4. Verify deterministic regeneration and byte-for-byte expected vectors.
5. Confirm generated Java has no Python/Nunavut runtime dependency.
6. Document precisely which malformed/truncated input behaviors are covered.

If the clean-checkout run fails, fix the PoC and keep the status conditional. Do not bypass a failure by changing expected vectors without normative/reference review.

## 6. Embedded Java and runtime decision

### 6.1 No runtime or board is selected yet

Phase 2 research supports further evaluation of three candidates:

| Candidate | Intended evaluation role | Current decision |
|---|---|---|
| Liberica JDK Embedded on Linux | First practical embedded-Linux execution target | Preferred first candidate, subject to a named available board and verified package/architecture |
| MicroEJ | MCU-oriented Java runtime and native integration evaluation | Candidate; requires a suitable VEE port, BSP, CAN driver, and SNI integration |
| JamaicaVM | Real-time/embedded Java evaluation | Candidate; target OS/CPU and CAN native integration must be confirmed |

No target board, CAN controller, transceiver, BSP, VEE port, JamaicaVM license, or physical hardware access is confirmed by this decision.

### 6.2 Execution sequence

1. Develop and test on a desktop JDK with the same driver abstraction and simulator.
2. Identify an actually available embedded Linux target and confirm its CPU architecture, OS, CAN controller/interface, and runtime availability.
3. Evaluate Liberica JDK Embedded or a compatible supported JDK build on that named target.
4. Add a SocketCAN adapter if the target is Linux and SocketCAN is available.
5. Evaluate MicroEJ and JamaicaVM only when the specific board/runtime access and native driver path are established.

The JDK 17 compilation used by the reported PoC is a proof-of-concept compiler baseline only. It does not freeze the public library's minimum Java version or prove compatibility with any Embedded Java runtime.

## 7. Build, API, and repository decisions

The following are deliberately **not frozen** because the current repository evidence does not justify a choice:
- Maven versus Gradle.
- Final Java source/bytecode baseline.
- Public API signatures and package naming.
- Multi-module versus single-module build.
- Threaded versus event-loop public execution model.
- Final memory allocator/buffer-pool API.
- Supported CAN FD profiles.
- Physical hardware target.

Phase 3 must compare the simplest maintainable build options and choose one with a short recorded rationale. The first public API should remain small and provisional until transfer and DSDL integration tests demonstrate the necessary abstractions.

Repository requirements for Phase 3:
- Add an appropriate license after confirming the intended licensing decision.
- Add .gitignore, reproducible build instructions, and CI for the chosen toolchain.
- Keep generated files reproducible and clearly identified.
- Include tests and documentation with each implementation milestone.
- Preserve the existing author identity and repository history; no force-push or history rewrite.

## 8. Verification and acceptance decision

Adopt the Step 2.7 test plan as the verification baseline.

### Gate A — DSDL PoC reproducibility
- F1/F2 source, fixtures, dependencies, tests, and independent expected vectors are in the repository.
- Clean-checkout generation and tests pass.
- Output is deterministic.
- Scope and limitations are explicit.

### Gate B — protocol core correctness
- Each implemented normative requirement maps to tests.
- CAN-ID, tail byte, transfer-ID, CRC, frame sequencing, padding, timeout, and error cases are covered.
- Tests use deterministic clocks and an in-memory driver.
- No unexplained normative-vector mismatch remains.

### Gate C — independent interoperability
- At least one independent implementation is pinned by release/commit.
- Cyphal-J-to-peer and peer-to-Cyphal-J tests pass.
- Captured frame traces and test configurations are retained.
- Do not assume a current PyCyphal API is suitable for v1.0 without checking the pinned release; LibCANard is another candidate, with its v1.0 API path verified explicitly.

### Gate D — embedded execution
- A named board, CPU, runtime, OS, CAN controller, and driver are documented.
- The application executes and communicates through the adapter.
- Memory and timing measurements are repeatable.
- Desktop results are not presented as embedded results.

### Claims policy
- Unit tests do not establish full conformance.
- Self-round-trip tests do not establish interoperability.
- A simulator does not establish physical-bus compatibility.
- Maximum observed latency is not WCET.
- Low allocation on a desktop JVM does not establish bounded memory on an MCU runtime.

## 9. Phase 3 implementation sequence

| Milestone | Work | Exit evidence |
|---|---|---|
| 3.1 | Reconcile Step 2.6 PoC; select build tool and Java baseline; establish repository CI | Clean checkout reproduces F1/F2; build/test workflow passes |
| 3.2 | Define internal frame, clock, error, and driver contracts; implement deterministic in-memory driver | Driver contract tests, frame validation, lifecycle/back-pressure tests |
| 3.3 | Implement pure Cyphal/CAN v1.0 codec primitives | Independent CAN-ID and tail-byte vectors pass |
| 3.4 | Implement CRC and transfer-ID/session state | Independent CRC vectors, wrap/timeout/error tests pass |
| 3.5 | Implement single-frame and multi-frame transfer engine | Specification vectors and deterministic component tests pass |
| 3.6 | Implement message publish/subscribe facade | Multi-node simulated tests pass |
| 3.7 | Implement v1.0 service request/response | Request/response, timeout, destination and error tests pass |
| 3.8 | Expand DSDL generator coverage incrementally | F3 onward each has independent vectors and explicit feature status |
| 3.9 | Virtual-CAN independent interoperability | Both directions pass against a pinned peer |
| 3.10 | First embedded adapter and runtime evaluation | Successful execution on one named target, with configuration recorded |

Milestones may be reordered only when dependencies require it and the reason is documented. Do not begin hardware benchmarking before correctness and virtual interoperability are stable.

## 10. Risks and explicit non-goals

| Risk | Treatment |
|---|---|
| v1.1 evolves during implementation | Keep it out of initial conformance scope; revisit at a formal design checkpoint |
| DSDL PoC not reproducible from GitHub | Make reconciliation the first Phase 3 gate |
| Runtime/hardware unavailable | Continue simulator-based development; do not imply hardware readiness |
| Native adapter leaks protocol logic | Enforce the Java/driver responsibility boundary |
| Unbounded queues or allocation | Define capacities and failure policies before performance claims |
| Reference peers differ in version support | Pin exact versions and test the exact v1.0 API/behavior |
| Java baseline too new for MCU runtime | Keep baseline provisional until target/runtime investigation |
| Research novelty overstated | Describe the project as an independently authored implementation/evaluation; do not claim absolute worldwide first |

Explicit non-goals for the first implementation:
- Full v1.1 implementation.
- All Cyphal transports.
- Full DSDL feature coverage on day one.
- Safety certification or hard real-time certification.
- Universal hardware/runtime portability.
- Production readiness claims before field testing.

## 11. Final Phase 2 verdict

**Phase 2: COMPLETE as a technical-design phase.**  
**Phase 3: CONDITIONAL GO.**

The architecture and first implementation scope are sufficiently defined to begin controlled engineering work. The project must not skip the Step 2.6 clean-checkout reconciliation gate, and it must not claim protocol conformance before the Step 2.7 acceptance gates are met.

This is the final Phase 2 design decision, not a claim that every feasibility experiment or implementation deliverable has passed.

## 12. References and evidence

- Cyphal v1.0 Specification (16 May 2025): https://specification.opencyphal.org/Cyphal_Specification.pdf
- Cyphal v1.1 early-preview RFC (10 January 2026): https://forum.opencyphal.org/t/rfc-early-preview-of-cyphal-v1-1/2438
- OpenCyphal-Garage Cy v1.1 implementation and CAN compatibility notes: https://github.com/OpenCyphal-Garage/cy
- LibCANard, including v1.0/v1.1 support and CAN transport: https://github.com/OpenCyphal/libcanard
- MicroEJ SNI documentation: https://docs.microej.com/en/latest/VEEPortingGuide/sni.html
- MicroEJ VEE Port architecture and driver responsibilities: https://docs.microej.com/en/latest/VEEPortingGuide/introduction.html
- Liberica JDK for Embedded documentation: https://docs.bell-sw.com/liberica-jdk-for-embedded/latest/general/release-notes/
- Step 2.4 implementation strategy: ./step-2.4-implementation-strategy.md
- Step 2.5 DSDL design: ./step-2.5-dsdl-design.md
- Step 2.6 generator PoC record: ./step-2.6-dsdl-java-generator-poc.md
- Step 2.7 testing and benchmarking plan: ./step-2.7-testing-and-benchmarking-plan.md
- ADR-008: ../../design/decisions/ADR-008-java-protocol-engine-native-can-driver.md

---

**Authorship and scope note:** This document records the technical decisions made for the Cyphal-J project by its intended author, Yuvraj Singh. Cyphal, its specification, and the referenced upstream implementations remain the work of their respective authors and communities. This project does not imply OpenCyphal endorsement or affiliation.
