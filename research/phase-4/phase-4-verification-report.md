# Phase 4 â€” Independent Verification and Conformance Report

- **Repository:** `/home/cyphal/projects/cyphal-j`
- **Branch:** `research/step-3.9-virtual-can`
- **Baseline Before Phase 4:** `dfe1d26` (Phase 3 Software-Side Completion)
- **Physical Embedded & Hardware Status:** **DEFERRED â€” NOT TESTED** (No physical CAN transceiver, embedded target board, or embedded JVM SDK available)

## 1. Verification Scope

Phase 4 performs **independent software verification** against external Cyphal v1.0 specification rules, **`OpenCyphal/libcanard` v4.0.0** (`d362f195c074f37056dfe5aef33e4558da3cd53a`), and **`PyDSDL 1.25.0`** rather than relying solely on self-authored unit assertions. It covers protocol framing, CAN identifier validation, Transfer-ID wraparound, multi-frame preemption/ordering, DSDL serialization/deserialization/evolution, resource limits, adversarial malformed inputs, and Java 8/17 compatibility within the Ubuntu `x86_64` VM.

## 2. Authoritative Normative References & Independent Oracles

1. **Cyphal v1.0 Specification (Â§3 DSDL, Â§4.1â€“Â§4.2.4 Cyphal/CAN Transport)** â€” normatively implemented and mapped in [`CYPHAL-V1-TRACEABILITY-MATRIX.md`](../../docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md).
2. **`OpenCyphal/libcanard` v4.0.0** (`d362f195c074f37056dfe5aef33e4558da3cd53a`, `CANARD_CYPHAL_SPECIFICATION_VERSION_MAJOR == 1, MINOR == 0`) â€” used both as an offline wire vector oracle ([`gen_libcanard_vectors.c`](../../tests/conformance/c/gen_libcanard_vectors.c)) and as the live C network peer over Linux `vcan0` ([`conformance_peer.c`](../../tests/conformance/c/conformance_peer.c)).
3. **`PyDSDL 1.25.0`** (`/home/cyphal/tools/dsdl-venv`) â€” used as the independent DSDL semantic parser and bit-length/alignment oracle ([`dsdl-conformance-audit.md`](dsdl-conformance-audit.md)).

## 3. Environment and Reproducible Commands

- **Host / Guest OS:** Ubuntu `24.04.5 LTS`, kernel `7.0.0-44-generic` (`x86_64`), virtual CAN `vcan0` (`mtu 2060`)
- **Build Toolchain:** Maven Wrapper `3.3.4` (`Maven 3.9.16`), OpenJDK `17.0.21.1+2-1-24.04.1-Ubuntu` (`javac --release 8` producing classfile v52)
- **Additional Verified Runtimes:** BellSoft Liberica JDK `1.8.0_514-b05` & `17.0.21.1+5-LTS` (`linux-amd64-lite`, SHA-256 verified)
- **Pure-Java Conformance + Regression:** `./mvnw --batch-mode --no-transfer-progress clean verify`
- **Maven Build-Time DSDL Codegen:** `./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python`
- **DSDL Generator & Audit Suite:** `(cd tools/dsdl-java-generator && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)`
- **DSDL PoC Regression Suite:** `(cd tools/dsdl-java-poc && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)`
- **Phase 4 `vcan0` Independent Peer Suite:** `./tests/conformance/run_phase4_conformance.sh`
- **Phase 3 `vcan0` Interop Regression (Non-Destructive):** `./tests/interoperability/libcanard-v4/run_interop.sh all`

## 4. Phase 4 Conformance Results Matrix

| Verification Area | Independent Method & Evidence | Verdict | Notes / Limitations |
| --- | --- | --- | --- |
| CAN ID construction & reserved bits (`Â§4.1.1`) | 24-vector `libcanard v4.0.0` oracle [`IndependentSpecVectorConformanceTest`](../../src/test/java/io/github/cyphalj/transport/can/IndependentSpecVectorConformanceTest.java) + `CyphalCanIdTest` | **PASS** | Bit-23/bit-7/priority/service `src==dst` verified vs `canard.c`. `CyphalCanId` accepts raw `src==dst` as a bit codec while `CyphalMessageNode` enforces `src!=dst` per Â§4.1.1.5. |
| Classic CAN framing & CRC-16 (`Â§4.2.1â€“4.2.2`) | Frame-for-frame byte equality across `0B`, `1B`, `7B`, `8B`, `12B`, `13B`, `63B`, `256B` vs `libcanard` TX/RX (`cyphal-v1-can-vectors.tsv` + `p4_case_01a/01b`) | **PASS** | CRC-16/CCITT-FALSE matches big-endian `libcanard` wire encoding across every Classic CAN boundary. |
| CAN FD framing & DLC padding (`Â§4.2.1`) | `CanTransferCodecTest#fdPaddingUsesLegalLengthAndRoundTrips`, `CyphalMessageNodeTest` bound check | **PARTIAL** | Codec/padding unit-tested cleanly; no live SocketCAN/`libcanard` CAN FD wire test executed (Classic CAN baseline only). |
| Multi-frame sequencing & priority preemption (`Â§4.2.4`) | Live `vcan0` interleaved `prio=1` inside `prio=6` (`p4_case_04`), `CyphalMessageNodeTest` | **PASS** | `CyphalMessageNode` preserves concurrent assemblies and delivers strictly in `firstFrameNanos` initiation order (`tid0(prio6),tid1(prio1)`). |
| Transfer-ID increment & modulo-32 wraparound (`Â§4.2.4`) | Live 35-transfer `0..31..0..2` rollover both directions vs `libcanard` on `vcan0` (`p4_case_02a/02b`), plus 75-transfer node stress | **PASS** | Zero dropped or duplicate misclassifications across modulo-32 boundaries. |
| Message, anonymous broadcast & service RPC | Live `vcan0` anonymous TX/RX (`p4_case_03a/03b`), Cases Aâ€“F, end-to-end DSDL service RPC (`p4_case_05`) | **PASS** | Note: anonymous TX tested via `CyphalCanId.message(..., true)` + driver (node facade focuses on configured node IDs). |
| Malformed & adversarial frames (`Â§4.1.1.7`, `Â§4.2.1.2`) | 10 `SPEC-REJ-*` vectors (`IndependentSpecVectorConformanceTest`) + live `vcan0` injector (`p4_case_06`) | **PASS** | Native `socketcan_bridge.c` filters 11-bit standard frames at the test bridge; extended bit23/bit7/0-DLC/empty-MFT-EOT/bad-CRC pass through and are rejected inside `CyphalMessageNode`. |
| DSDL serialization, deserialization & evolution | [`dsdl-conformance-audit.md`](dsdl-conformance-audit.md), `test_generator.py` (`4`), `test_conformance_audit.py` (`2`), `DsdlTransportIntegrationTest` (`3`), `p4_case_05` | **PARTIAL** | All supported primitives, arrays, composites, delimited Â§3.7.4 evolution, Â§3.7.4 zero-extension, and unions PASS vs `PyDSDL 1.25.0`. `Constant` emission and simultaneous minor versions remain unimplemented (`Future Work`). |
| Resource limits, LRU eviction & concurrency | `CyphalNormativeAndStressTest` (`9` deterministic tests, `0` `Thread.sleep()`) + `p4_case_06` | **PASS** | Bounded sessions/pending calls recover after deterministic clock expiration and close/reopen cycles. |
| Java 8 compatibility & zero runtime deps | `--release 8` (`major version: 52`), `JavaCompatibilityTest`, `jdeps` (`java.base` only), Liberica JDK 8/17 VM checks | **PASS** | Pure `java.base` JAR executes identically on JDK 8 and JDK 17 (`x86_64` Linux VM). |
| Physical CAN hardware & embedded target (Step 3.10 / Gate D) | Physical board, transceiver, bus arbitration, Embedded JVM SDK, JNI/SNI binding, target WCET | **DEFERRED â€” NOT TESTED** | Blocked pending hardware availability. |

## 5. Defects Discovered and Fixes Applied

1. **Normative Defect (Fixed in `663d069`): Empty Multi-Frame End-of-Transfer Frame Acceptance**
   - **Discovery:** Cross-checking `CanTransferCodec.java` and `CyphalMessageNode.java` against `libcanard v4.0.0` (`canard.c:748-749`) revealed that a 2-frame transfer whose EOT frame had `data.length == 1` (`0` payload/CRC bytes before the tail byte) was rejected by `libcanard` (`(out->payload.size > 0) || (out->start_of_transfer && out->end_of_transfer)`), whereas Cyphal-J previously accepted it if the preceding frame happened to end with a matching 2-byte CRC-16.
   - **Fix:** Added explicit `data.length < 2` rejection for multi-frame frames in `CanTransferCodec.decode` and multi-frame continuation/end handling in `CyphalMessageNode` (both message and service RX paths).
   - **Verification:** Covered by `CanTransferCodecTest#rejectsEmptyMultiFrameEndFrameEvenWhenPrecedingBytesMatchCrc`, `CyphalNormativeAndStressTest#nodeRejectsEmptyMultiFrameEndFrameForMessagesAndServices`, `IndependentSpecVectorConformanceTest` (`SPEC-REJ-EMPTY-MFT-EOT`), and live `vcan0` injection (`p4_case_06`).

2. **Test Harness Defect Resolved During Phase 4 Run (`p4_case_04`)**
   - **Discovery:** Initial live `vcan0` preemption check (`Phase4ConformanceRunner.runPreemptRx`) failed because `CanardPrioritySlow` encodes numerical priority `6` (not `5`) and expected `prio=1` to bypass an already-initiated earlier `prio=6` transfer on the same session, whereas Cyphal-J enforces `firstFrameNanos` initiation-order delivery (`CyphalMessageNodeTest#laterPriorityTransferWaitsForEarlierTransferInSameSession`).
   - **Resolution:** Verified exact `candump` timestamps (`p4_case_04.candump`) showing both assemblies remained intact under preemption and `CyphalMessageNode` delivered `tid=0 (prio=6)` followed by `tid=1 (prio=1)`. Updated `runPreemptRx` assertion accordingly (`p4_case_04: PASS`).

## 6. Raw Evidence Paths

- **Offline Golden Vectors:** [`src/test/resources/spec-vectors/cyphal-v1-can-vectors.tsv`](../../src/test/resources/spec-vectors/cyphal-v1-can-vectors.tsv) (generator: [`gen_libcanard_vectors.c`](../../tests/conformance/c/gen_libcanard_vectors.c))
- **Live `vcan0` Logs & Traces:** `research/phase-4/evidence/p4_case_{01a,01b,02a,02b,03a,03b,04,05,06}.{log,candump}`
- **Phase 3 Benchmark Evidence:** [`research/phase-3/benchmarks/jmh-vm-results.txt`](../phase-3/benchmarks/jmh-vm-results.txt)
- **Step 3.9 Interop Traces:** `tests/interoperability/libcanard-v4/{results,traces}/case_{a..f}.{log,candump}`

## 7. Hardware-Dependent Exclusions & Remaining Phase 4 / Step 3.10 Work

The following remain **`DEFERRED â€” NOT TESTED`** until physical hardware is available:
- Physical CAN 2.0B / CAN FD transceiver and bus electrical arbitration/error-frame testing (`120 Î©` bus, physical peer MCU/interface)
- Named embedded board / SoC evaluation (ARM/RISC-V Linux or MCU)
- Embedded JVM evaluation (`Liberica JDK Embedded MinimalVM`, `MicroEJ` VEE Port + SNI, `JamaicaVM` RTSJ)
- Production native JNI/SNI `CanDriver` implementation & `ADR-012` TX-backpressure / bus-off refinement
- On-target memory footprint, interrupt/poll latency, and WCET analysis

Software-only remaining candidates for future iterations:
- Live CAN FD `vcan0` (`mtu 72`) / `libcanard` CAN FD peer conformance suite (if CAN FD transport support is promoted beyond Classic CAN)
- DSDL generator `Constant` emission (`HEALTH_NOMINAL`, etc.) and version-suffixed class generation (`Foo_1_0` / `Foo_1_1`) if multi-version `public_regulated_data_types` are required.
