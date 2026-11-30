# Step 2.7 — Testing and Benchmarking Strategy

**Project:** Cyphal-J  
**Phase:** 2 — Technical Design  
**Status:** Proposed evaluation baseline — pending project-owner review  
**Protocol baseline:** Cyphal v1.0 over Cyphal/CAN  
**Forward-compatibility track:** Cyphal v1.1 is kept separate  
**Decision owner:** Yuvraj Singh

---

## 1. Executive summary

Step 2.7 defines how Cyphal-J will be verified and evaluated before the full protocol implementation begins. It establishes a test strategy, interoperability method, benchmark methodology, evidence requirements, and acceptance gates.

The plan is designed around five distinct questions:

1. **Correctness:** Does each implemented component behave according to its requirements?
2. **Protocol conformance:** Does the implementation follow the applicable normative Cyphal v1.0 and Cyphal/CAN rules?
3. **Interoperability:** Can an independent implementation exchange valid transfers with Cyphal-J in both directions?
4. **Efficiency:** What are the measured latency, throughput, allocation, memory, and CPU costs?
5. **Embedded feasibility:** Can the implementation run through a real embedded Java runtime and CAN driver on a named target?

These questions require different evidence. A unit-test pass is not proof of protocol conformance. A self-round-trip is not independent interoperability. A desktop JVM result is not an Embedded Java result. Low average latency is not a hard real-time guarantee.

**Recommendation:** GO to adopt this plan as the proposed evaluation baseline, subject to review and approval. This is not a claim that the full Cyphal-J implementation exists or is conformant.

## 2. Relationship to earlier Phase 2 decisions

This plan follows the current working direction established in Step 2.4 and ADR-008:

- Protocol processing is independently implemented in Java.
- The initial transport is Cyphal/CAN.
- Platform-specific native code may provide CAN frame I/O through a replaceable driver boundary.
- A deterministic in-memory driver is used for early tests.
- Existing C and Python implementations are independent references and interoperability peers, not the primary protocol engine.

Step 2.6 demonstrated a narrow DSDL-to-Java generator PoC for two fixtures (F1/F2), according to its local validation report. That PoC is not a complete DSDL implementation or Cyphal transport stack. Step 2.7 therefore separates generator-level tests from later transport, protocol, hardware, and performance tests.

The initial implementation and acceptance baseline is Cyphal v1.0 over CAN as a controlled compatibility and research baseline. This choice does not recommend v1.0 for new production deployments: OpenCyphal's current guidance identifies v1.0 as the older direction and does not recommend it for new designs. Cyphal v1.1 research remains a separate forward-compatibility track. Step 2.8 must explicitly decide whether the project remains a v1.0 compatibility implementation, pivots to v1.1, or adopts a staged dual-version strategy. Do not combine v1.0 and v1.1 semantics into one unqualified conformance claim.

## 3. Scope and exclusions

### 3.1 In scope

- DSDL generated types and serialization/deserialization.
- Cyphal v1.0 transfer model and Cyphal/CAN.
- CAN 2.0B 29-bit identifier construction, parsing, and validation.
- Tail-byte fields: start-of-transfer, end-of-transfer, toggle, and transfer-ID.
- Single-frame and multi-frame transfer handling.
- Transfer CRC and final-frame padding.
- Transfer-ID state, timeout, duplicate detection, and reassembly behavior.
- Message broadcast and unicast service request/response semantics where specified by Cyphal/CAN.
- Driver abstraction, back-pressure, bounded queues, and error handling.
- Independent implementation interoperability.
- Reproducible performance and memory measurements.
- Embedded Linux evaluation followed by candidate MCU-oriented Java runtimes.

### 3.2 Exclusions from the initial baseline

- Claiming complete DSDL feature coverage before the corresponding features are implemented and tested.
- Cyphal/UDP, serial, transport redundancy, or other transports.
- Full Cyphal v1.1 implementation.
- Safety certification, formal verification, or hard real-time certification.
- Hardware compatibility claims without exact board, controller, transceiver, runtime, driver, and configuration details.
- Performance comparisons across different hardware or workloads presented as if they were controlled experiments.

## 4. Normative requirements and traceability

The Cyphal v1.0 specification is the normative source. Tests must be mapped to exact specification sections and, where practical, to requirement identifiers in a project traceability table.

The initial traceability map should cover:

| Area | Specification reference | Evidence to create |
|---|---|---|
| Abstract transfer/session model | Cyphal v1.0 §4.1 | Transfer metadata and session behavior tests |
| Transfer-ID semantics | §4.1.1.7 | Increment, modulo, timeout, and session tests |
| Cyphal/CAN identifier | §4.2.1 | 29-bit ID encode/decode vectors and reserved-field tests |
| CAN data field and tail byte | §4.2.2.1–§4.2.2.2 | Tail-byte and frame-sequence tests |
| Payload decomposition and padding | §4.2.2.3 | Single/multi-frame and final padding tests |
| Transfer CRC | §4.2.2.4 | Independent CRC vectors and corruption tests |
| Driver/software considerations | §4.2.4 | Ordering, timestamp, and driver-contract tests as applicable |
| DSDL serialization | Specification §3 and relevant serialization clauses | Generated-type byte vectors and malformed-input tests |

The traceability table must be refined against the exact specification revision used by the implementation. A test must not be labelled normative merely because it appears reasonable. In particular, the CAN-ID reserved-bit tests must preserve the specification's distinct receive rules: fields that are required to be zero cause a frame to be discarded when non-zero; fields that are transmitted as one but explicitly ignored by receivers must not be treated as equivalent rejection conditions.

### Important CAN constraints to encode in tests

- Cyphal/CAN uses 29-bit extended CAN identifiers.
- The CAN tail byte contains start, end, toggle, and a modulo-32 transfer-ID.
- Classic CAN has an 8-byte transport MTU and up to 7 bytes of single-frame transfer payload because the tail byte occupies one byte.
- CAN FD supports a larger MTU, subject to controller/driver capability and CAN FD data-length granularity.
- Multi-frame transfers require correct sequencing, final padding handling, and transfer CRC validation. For Cyphal/CAN v1.0, the CRC is CRC-16/CCITT-FALSE, is computed over the entire transfer payload including any trailing zero padding, and is appended most-significant byte first; it is not used for single-frame transfers.
- Cyphal/CAN supports broadcast message transfers and unicast service transfers; service transfers are not broadcast.

These rules must be implemented from the specification, not inferred from a reference implementation alone.

## 5. Verification architecture

Use a layered test strategy so defects can be isolated before end-to-end tests.

### Tier 1 — Unit tests

Test pure functions and bounded components without hardware or external processes:

- CAN identifier encode/decode.
- CAN identifier reserved-field validation.
- Tail-byte encode/decode.
- Transfer-ID modulo-32 arithmetic.
- CRC implementation.
- Bit-level reader/writer and generated DSDL serialization.
- Payload padding calculations.
- Transfer state-machine transitions.
- Monotonic-clock and timeout calculations.
- Bounded queue and buffer behavior.

Each meaningful rule should have positive, negative, and boundary tests.

### Tier 2 — Specification and golden-vector tests

Create machine-readable vectors from normative specification examples and independently sourced references.

Each vector should include:
- Stable vector identifier.
- Protocol and transport version.
- Specification section or external source commit.
- CAN identifier.
- Frame data bytes and DLC.
- Expected decoded metadata or transfer payload.
- Expected accept/reject result and reason.

Golden vectors must be reviewed independently. Do not hand-copy expected bytes without provenance.

### Tier 3 — Component and integration tests

Use a deterministic in-memory CAN driver implementing the same interface planned for platform adapters.

Required scenarios:
- Single-frame message.
- Multi-frame message.
- Multiple concurrent sessions.
- Transfer-ID increment and wraparound.
- Missing frame and timeout.
- Duplicate frame.
- Incorrect toggle sequence.
- Incorrect source/subject/service identifiers.
- Invalid reserved fields.
- Corrupted CRC.
- Queue full and transmit back-pressure.
- Driver send/receive error.
- Node/session stop and restart.

Inject a controllable monotonic clock. Avoid tests based on arbitrary `Thread.sleep()` delays.

### Tier 4 — Independent interoperability

At least one endpoint must be an independent implementation, not Cyphal-J code or a shared helper.

Candidate peers:
- **LibCANard:** independent C Cyphal/CAN implementation. Its current v5.0.0 documentation describes support for Cyphal v1.0 and v1.1; pin the exact release/commit and verify the v1.0 13-bit subject-ID API and behavior used by the harness.
- **PyCyphal:** independent Python implementation with Cyphal/CAN support and virtual SocketCAN media. Treat it as a candidate only after confirming that the pinned release can act as a Cyphal v1.0 CAN peer for the exact test cases; do not assume current documentation/API implies v1.0 compatibility.

Test both directions:
1. Cyphal-J transmits; the reference implementation receives and validates.
2. The reference implementation transmits; Cyphal-J receives and validates.

Retain captured CAN frame traces. Record the exact peer version/commit, DSDL definitions, node IDs, subject/service IDs, priority, transfer-ID, payload, CAN backend, and runtime configuration.

For service interoperability, exercise only service semantics supported by the selected peer and the Cyphal v1.0 baseline.

### Tier 5 — Physical hardware and Embedded Java

Proceed only after virtual-CAN interoperability is stable.

Record:
- Board and CPU.
- CAN controller and transceiver.
- Firmware/BSP and native driver version.
- Java runtime vendor and exact version.
- Runtime port/VEE/VM configuration.
- OS and kernel where applicable.
- Classic CAN bitrate or CAN FD nominal/data bitrate.
- Termination and bus topology.
- Extended-ID and CAN FD support.
- Timestamp, ordering, and error-reporting capabilities.

Evaluate Embedded Linux first. MicroEJ and JamaicaVM remain separate candidates; a result on one runtime does not transfer automatically to another.

## 6. Detailed test matrix

| ID | Area | Required cases | Pass evidence |
|---|---|---|---|
| DSDL-01 | Primitive values | Supported signed/unsigned widths, zero, min/max, negative values | Bytes match independent vectors |
| DSDL-02 | Bit layout | Aligned, non-byte-aligned, cross-byte fields | Exact byte-for-byte match |
| DSDL-03 | Decode behavior | Full input, short input, trailing data, padding | Matches normative serialization rules: implicit zero extension for short payloads; validate the complete transfer CRC before discarding excessive trailing payload data |
| DSDL-04 | Range validation | Out-of-range values and invalid lengths | Defined deterministic rejection |
| DSDL-05 | Fixed arrays | Empty where legal, normal and maximum lengths | Correct size and element order |
| DSDL-06 | Variable arrays | Zero, typical, maximum, over-maximum | Correct prefix, bounds, and rejection |
| DSDL-07 | Composite/union | Nested types and union alternatives when implemented | Independent vectors and boundary tests |
| CAN-01 | CAN ID | Message/service fields, source/destination, priority | Exact 29-bit representation |
| CAN-02 | Reserved fields | Exercise each reserved CAN-ID bit independently | Reject non-zero fields that the specification requires to be zero; ignore receive-side values for fields specified as transmit-one/receive-ignore |
| CAN-03 | Tail byte | SOT/EOT/toggle/TID combinations | Exact decoding and sequence validation |
| CAN-04 | Single-frame | Empty/minimum/maximum legal payload | Correct frame and recovered transfer |
| CAN-05 | Multi-frame | Two-frame and long transfers | Correct reassembly and CRC |
| CAN-06 | Transfer-ID | Increment, modulo-32 wrap, timeout/restart | State follows specification |
| CAN-07 | Reassembly | Missing, duplicate, reordered, wrong-toggle frames | Correct accept/drop/reset behavior |
| CAN-08 | CRC | Valid vector and corrupted transfer; padding included; byte order | Multi-frame CRC-16/CCITT-FALSE covers payload plus trailing zero padding and is appended big-endian; single-frame transfer has no transfer CRC |
| CAN-09 | MTU/padding | Classic CAN and CAN FD where supported | Correct limits and final-frame DLC/padding |
| API-01 | Message API | Publish/subscribe, multiple subjects | Correct broadcast delivery and isolation |
| API-02 | Service API | Request/response, timeout, invalid peer | Correct unicast service behavior |
| DRV-01 | Driver contract | Open/close, send/receive, error, back-pressure | Defined lifecycle and failure behavior |
| RES-01 | Resource limits | Queue full, buffer exhaustion, max transfer | No unbounded growth; defined errors |
| RES-02 | Lifecycle | Start/stop/restart and driver failure | No leaked sessions or corrupted state |
| INT-01 | Interoperability | Java↔independent peer in both directions | Both directions pass; frame traces retained |
| PERF-01 | Serialization | Small, typical, non-aligned, large supported payloads | Reproducible latency and allocation data |
| PERF-02 | Transfer | Single/multi-frame end-to-end | Throughput and latency distributions |
| PERF-03 | Memory | Heap, allocation rate, retained buffers | Reproducible memory profile |
| EMB-01 | Embedded Linux | Named ARM target, JDK, SocketCAN/driver | Repeatable operation and configuration |
| EMB-02 | MCU Java | Named runtime, board, native bridge | Successful integration and measured resources |

Rows involving not-yet-implemented DSDL features are future test obligations, not evidence of current support. For short DSDL payloads, the v1.0 implicit zero-extension rule means a receiver must not reject solely because fewer bytes than the nominal type extent arrived. For excessive trailing payload, validate the transfer CRC over the full received transfer first, then discard data beyond the expected type extent as required by the applicable DSDL/transport rules.

## 7. Test oracle and independence policy

Use several sources of expected behavior:

1. Normative Cyphal specification examples and requirements.
2. PyDSDL for DSDL-level parsing/serialization reference behavior.
3. Nunavut-generated code where an applicable supported target exists.
4. PyCyphal and LibCANard for transport-level interoperability.
5. Small hand-calculated vectors independently reviewed.

Avoid common-mode failures. The implementation under test and its oracle must not share the same serializer or helper code for the same expected result.

If two reference implementations disagree, stop and resolve the normative interpretation. Do not select whichever result matches Cyphal-J.

Every reference vector must record its source and version.

## 8. Performance and memory methodology

### 8.1 Workload definitions

Create fixed workload profiles:
- Small scalar sensor/status message.
- Typical multi-field message.
- Non-byte-aligned DSDL message.
- Payload requiring multi-frame transfer.
- Largest transfer supported by the implementation and selected MTU.
- Mixed message publish/subscribe load.
- Sustained traffic and burst traffic.

Each workload must specify exact DSDL type, payload values, transfer rate, number of operations, and frame count.

### 8.2 Metrics

Record:
- Serialization latency: median, p95, p99, maximum observed.
- Deserialization latency: median, p95, p99, maximum observed.
- End-to-end transfer latency: median, p95, p99, maximum observed.
- Throughput: transfers/second and bytes/second.
- Allocation rate: bytes/op and allocations/op where measurable.
- Peak and retained heap.
- CPU utilization.
- Queue depth, drops, timeouts, and CRC failures.
- Initialization/startup cost separately from steady-state processing.

Maximum observed latency is not worst-case execution time (WCET). A hard real-time claim requires a separate timing model, workload assumptions, and appropriate analysis.

### 8.3 Benchmark controls

Every run must record:
- CPU/board model and clock configuration.
- OS/kernel and power mode.
- Java vendor, exact runtime version, VM flags, and garbage collector.
- Java source/API target separately from the actual runtime used.
- Heap settings.
- Compiler and build-tool versions.
- Warm-up iterations and measured iterations.
- Workload, payload size, and transfer count.
- Background load and thermal/power conditions.
- CAN backend, bitrate, and CAN FD settings.
- Reference implementation version/commit.

Use multiple independent runs/forks and retain raw outputs. Separate JVM microbenchmarks from end-to-end CAN measurements. JMH is a candidate for JVM microbenchmarks; it does not replace integration tests or hardware timing measurements.

### 8.4 Fair comparisons

Compare Java against C/reference implementations only under controlled conditions using the same hardware, payload, protocol version, transport, workload, and measurement boundaries.

Report serializer-only, protocol-engine, and full end-to-end comparisons separately. Do not infer general language performance from one device/runtime.

## 9. Acceptance gates

### Gate A — DSDL generator foundation

- F1/F2 generator source, fixtures, tests, dependency pins, and expected vectors are present in the reviewed repository revision (or are reproducibly fetched as an explicit pinned artifact).
- A clean-checkout run reproduces the F1/F2 results; a prior local Codex report alone is not the acceptance evidence.
- Independent vectors match.
- Deterministic generation passes.
- Supported type scope and limitations are explicit.
- Boundary, invalid-value, and truncation semantics are documented and tested.
- No full-DSDL claim is made.

### Gate B — Protocol-core correctness

- Every implemented normative requirement is linked to one or more tests.
- Unit and component suites pass.
- Error paths and state-machine transitions are covered.
- No unexplained mismatch with normative vectors remains.

### Gate C — Interoperability

- Both transmit and receive directions pass against at least one independent implementation.
- Frame traces and exact versions/configurations are retained.
- Unsupported features are explicitly excluded from the claim.

### Gate D — Embedded feasibility

- At least one named Embedded Java target/runtime executes the implementation.
- CAN driver integration is documented.
- Memory and timing measurements are reproducible.
- Observed latency is not mislabeled as WCET.

### Step 2.7 completion criterion

Step 2.7 is complete when this methodology is reviewed, internally consistent, mapped to the chosen specification baseline, and approved as the evaluation plan. It does not require the full protocol tests or benchmarks to have already been executed; those belong to subsequent implementation and evaluation work.

## 10. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Self-consistent but non-compliant implementation | Normative traceability and independent peer testing |
| Incorrect golden vectors | Provenance and independent review |
| Flaky timeout tests | Inject monotonic clock and deterministic scheduling |
| JVM warm-up/GC distorts results | Separate warm-up, steady-state, and allocation measurements |
| Average latency mistaken for determinism | Report distributions; do not claim WCET without analysis |
| Native driver leaks protocol behavior | Keep driver contract limited to frame I/O and platform responsibilities |
| CAN FD capability assumed | Verify controller, driver, MTU and DLC behavior |
| Reference version changes | Pin release/commit and DSDL definitions |
| DSDL coverage overstated | Maintain an explicit feature-support matrix |
| v1.0 and v1.1 semantics conflated | Separate version-specific requirements and test suites |

## 11. Recommended execution sequence after approval

1. Freeze the v1.0/CAN requirements traceability matrix.
2. Maintain a DSDL feature-support matrix for the generator.
3. Build deterministic unit tests for CAN ID, tail byte, CRC, and transfer-ID.
4. Implement the in-memory CAN driver and transfer-state tests.
5. Establish virtual-CAN interoperability with PyCyphal or LibCANard.
6. Implement the protocol core incrementally, requiring tests for each component.
7. Run hardware integration after virtual-CAN interoperability is stable.
8. Benchmark after correctness and interoperability gates pass.

## 12. Step 2.7 decision

**Recommendation: GO to adopt this testing and benchmarking methodology, subject to project-owner review.**

This is permission to use the plan as the evaluation baseline. It is not approval of implementation correctness, protocol conformance, performance, or Embedded Java compatibility.

The immediate next Phase 2 task is Step 2.8: consolidate the specification baseline, architecture, platform investigation, implementation strategy, DSDL PoC, and this test plan into a final technical decision. Phase 3 implementation should begin only after Step 2.8 is reviewed and accepted.

## 13. References

- [Cyphal v1.0 Specification](https://specification.opencyphal.org/Cyphal_Specification.pdf) — especially §§4.1, 4.1.1.7, 4.2.1, 4.2.2, and 4.2.4.
- [OpenCyphal LibCANard](https://github.com/OpenCyphal/libcanard) — independent C Cyphal/CAN implementation; pin v5.0.0 or an exact reviewed commit and verify the v1.0 API path before use.
- [PyCyphal documentation](https://pycyphal.readthedocs.io/en/stable/) — Python implementation and transport documentation.
- [PyCyphal CAN transport](https://pycyphal.readthedocs.io/en/stable/api/pycyphal.transport.can.html) — CAN transport API; v1.0 peer suitability must be verified for the pinned release.
- [PyCyphal SocketCAN media](https://pycyphal.readthedocs.io/en/stable/api/pycyphal.transport.can.media.socketcan.html) — virtual CAN setup for repeatable testing.
- [PyCyphal architecture](https://pycyphal.readthedocs.io/en/stable/pages/architecture.html) — tracing and virtualized transport concepts.
- [Nunavut](https://github.com/OpenCyphal/nunavut) — DSDL source-to-source generation.
- [JMH](https://github.com/openjdk/jmh) — JVM microbenchmark harness.

---

**Research integrity note:** This is a proposed test and measurement plan based on the normative Cyphal v1.0 specification and public project documentation. It is not a formal certification suite. Before implementation, each normative requirement must be mapped to its exact specification clause and a concrete test. Reference implementation versions must be pinned when the experiments are run.
