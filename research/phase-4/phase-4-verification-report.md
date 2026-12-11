# Phase 4 â€” Independent Verification and Conformance Report

- **Repository:** `/home/cyphal/projects/cyphal-j`
- **Branch:** `research/step-3.9-virtual-can`
- **Software-Side Phase 4 Verdict:** **COMPLETE** (within Ubuntu `24.04` `x86_64` VM, OpenJDK 8/17, `InMemoryCanBus`, and Linux `vcan0` scope)
- **Physical Embedded & Hardware Status (Step 3.10 / Gate D):** **DEFERRED â€” NOT TESTED** (Blocked: no physical CAN transceiver, embedded target board, or embedded JVM SDK available)

## 1. Verification Scope

Phase 4 performs **independent software verification** against Cyphal v1.0 specification rules, **`OpenCyphal/libcanard` v4.0.0** (`d362f195c074f37056dfe5aef33e4558da3cd53a`), and **`PyDSDL 1.25.0`** rather than relying solely on self-authored unit assertions. It covers Classic CAN and CAN FD framing over `vcan0`, CAN identifier validation, Transfer-ID modulo-32 wraparound, multi-frame preemption/ordering, DSDL constants, simultaneous minor-version disambiguation, DSDL evolution/zero-extension, resource limits, adversarial malformed inputs, and Java 8/17 compatibility within the Ubuntu `x86_64` VM.

## 2. Authoritative Normative References & Independent Oracles

1. **Cyphal v1.0 Specification (Â§3 DSDL, Â§4.1â€“Â§4.2.4 Cyphal/CAN Transport)** â€” normatively implemented and mapped in [`CYPHAL-V1-TRACEABILITY-MATRIX.md`](../../docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md).
2. **`OpenCyphal/libcanard` v4.0.0** (`d362f195c074f37056dfe5aef33e4558da3cd53a`, `CANARD_CYPHAL_SPECIFICATION_VERSION_MAJOR == 1, MINOR == 0`) â€” offline wire oracle ([`gen_libcanard_vectors.c`](../../tests/conformance/c/gen_libcanard_vectors.c)), live Classic CAN `vcan0` peer ([`conformance_peer.c`](../../tests/conformance/c/conformance_peer.c)), and live CAN FD `vcan0` peer ([`canfd_peer.c`](../../tests/conformance/c/canfd_peer.c)).
3. **`PyDSDL 1.25.0`** (`/home/cyphal/tools/dsdl-venv`) â€” independent DSDL semantic parser, constant evaluator, versioning validator, and bit-length/alignment oracle ([`dsdl-conformance-audit.md`](dsdl-conformance-audit.md)).

## 3. Environment and Reproducible Commands

- **Host / Guest OS:** Ubuntu `24.04.5 LTS`, kernel `7.0.0-44-generic` (`x86_64`), virtual CAN `vcan0` (`mtu 2060`, `CAN_RAW_FD_FRAMES` supported)
- **Build Toolchain:** Maven Wrapper `3.3.4` (`Maven 3.9.16`), OpenJDK `17.0.21.1+2-1-24.04.1-Ubuntu` (`javac --release 8` classfile v52)
- **Verified Additional Runtimes:** BellSoft Liberica JDK `1.8.0_514-b05` & `17.0.21.1+5-LTS` (`linux-amd64-lite`)
- **Commands:**
  - `./mvnw --batch-mode --no-transfer-progress clean verify`
  - `./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python`
  - `jdeps --print-module-deps target/cyphal-j-0.1.0-SNAPSHOT.jar`
  - `(cd tools/dsdl-java-poc && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)`
  - `(cd tools/dsdl-java-generator && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)`
  - `./tests/conformance/run_phase4_conformance.sh` (Classic CAN `vcan0`)
  - `./tests/conformance/run_phase4_canfd_conformance.sh` (CAN FD `vcan0`)
  - `./tests/interoperability/libcanard-v4/run_interop.sh all` (Step 3.9 Classic CAN regression)

## 4. Phase 4 Conformance Results Matrix

| Verification Area | Independent Method & Evidence | Verdict | Notes / Limitations |
| --- | --- | --- | --- |
| CAN ID construction & reserved bits (`Â§4.1.1`) | 24-vector `libcanard v4.0.0` oracle [`IndependentSpecVectorConformanceTest`](../../src/test/java/io/github/cyphalj/transport/can/IndependentSpecVectorConformanceTest.java) + `CyphalCanIdTest` | **PASS** | Bit-23/bit-7/priority/service `src==dst` verified vs `canard.c`. `CyphalCanId` acts as bit codec while `CyphalMessageNode` enforces `src!=dst` per Â§4.1.1.5. |
| Classic CAN framing & CRC-16 (`Â§4.2.1â€“4.2.2`) | Frame-for-frame byte equality across `0B..256B` vs `libcanard` TX/RX (`cyphal-v1-can-vectors.tsv` + `p4_case_01a/01b`) | **PASS** | CRC-16/CCITT-FALSE matches big-endian `libcanard` wire encoding across every Classic CAN boundary. |
| CAN FD framing, DLC padding & live `vcan0` interop (`Â§4.2.1`) | Separate live `vcan0` suite [`run_phase4_canfd_conformance.sh`](../../tests/conformance/run_phase4_canfd_conformance.sh) (`p4_fd_case_01..04`: `10/45/63/73/150 B` messages + `100/80 B` & `90/70 B` services vs `libcanard` `CANARD_MTU_CAN_FD = 64`) + `CanTransferCodecTest` | **PASS** *(VM `vcan0`)* | Separate from Classic CAN tests; `candump -L` confirms legal CAN FD DLCs (`12/16/20/32/48/64`). Physical CAN FD transceiver arbitration/BRS electrical timing remains **DEFERRED â€” NOT TESTED**. |
| Multi-frame sequencing & priority preemption (`Â§4.2.4`) | Live `vcan0` interleaved `prio=1` inside `prio=6` (`p4_case_04`), `CyphalMessageNodeTest` | **PASS** | Preserves concurrent assemblies and delivers strictly in `firstFrameNanos` initiation order (`tid0(prio6),tid1(prio1)`). |
| Transfer-ID increment & modulo-32 wraparound (`Â§4.2.4`) | Live 35-transfer `0..31..0..2` rollover both directions on `vcan0` (`p4_case_02a/02b`), plus 75-transfer node stress | **PASS** | Zero dropped or duplicate misclassifications across modulo-32 boundaries. |
| Message, anonymous broadcast & service RPC | Live `vcan0` anonymous TX/RX (`p4_case_03a/03b`), Classic Cases Aâ€“F & `p4_case_05`, CAN FD `p4_fd_case_03/04` | **PASS** | Anonymous TX uses `CyphalCanId.message(..., true)` + driver (node facade focuses on configured node IDs). |
| Malformed & adversarial frames (`Â§4.1.1.7`, `Â§4.2.1.2`) | 10 `SPEC-REJ-*` vectors (`IndependentSpecVectorConformanceTest`) + live `vcan0` injector (`p4_case_06`) | **PASS** | Native `socketcan_bridge.c` filters 11-bit standard frames at bridge; extended malformed frames pass through and are rejected cleanly inside `CyphalMessageNode`. |
| DSDL constants, minor versions & evolution vs `PyDSDL 1.25.0` | `test_generator.py` (`4`), `test_conformance_audit.py` (`2`), `test_constants_and_versions.py` (`2`), `DsdlTransportIntegrationTest` (`3`), `p4_case_05` | **PASS** *(documented scope)* | Full scope including `uavcan.node.Heartbeat` constants & `_<major>_<minor>` multi-versioning PASS; `uint8[] -> long[]` ergonomics & buffer pooling tracked as `PARTIAL` / Future Work in [`dsdl-conformance-audit.md`](dsdl-conformance-audit.md). |
| Resource limits, LRU eviction & concurrency | `CyphalNormativeAndStressTest` (`9` deterministic tests, `0` `Thread.sleep()`) + `p4_case_06` | **PASS** | Bounded sessions/pending calls recover after deterministic clock expiration and close/reopen cycles. |
| Java 8 compatibility & zero runtime deps | `--release 8` (`major version: 52`), `JavaCompatibilityTest`, `jdeps` (`java.base` only), Liberica JDK 8/17 VM checks | **PASS** | Pure `java.base` JAR executes identically on JDK 8 (`1.8.0_514-b05`) and JDK 17 (`17.0.21.1+5-LTS`) on `x86_64` Linux. |
| Physical CAN hardware & embedded target (Step 3.10 / Gate D) | Physical board, transceiver, bus arbitration, Embedded JVM SDK, JNI/SNI binding, target WCET | **DEFERRED â€” NOT TESTED** | Blocked pending physical hardware & target SDK provisioning. |

## 5. Defects Discovered and Fixes Applied

1. **Normative Defect (Fixed in `663d069`): Empty Multi-Frame End-of-Transfer Frame Acceptance**
   - **Discovery:** Auditing `CanTransferCodec.java` and `CyphalMessageNode.java` against `libcanard v4.0.0` (`canard.c:748-749`) showed `Cyphal-J` accepted a 1-byte (`data.length < 2`) multi-frame EOT frame when preceding bytes matched CRC-16, whereas `libcanard` requires `(payload.size > 0) || (SOT && EOT)`.
   - **Fix & Verification:** Added `data.length < 2` rejection on multi-frame frames in `CanTransferCodec` and `CyphalMessageNode`, verified by `CanTransferCodecTest#rejectsEmptyMultiFrameEndFrameEvenWhenPrecedingBytesMatchCrc`, `CyphalNormativeAndStressTest`, `IndependentSpecVectorConformanceTest`, and `p4_case_06`.

2. **Test Harness Defect Resolved (`p4_case_04`)**
   - Updated `Phase4ConformanceRunner.runPreemptRx` to check exact `CanardPrioritySlow` (`6`) and initiation-order delivery (`tid0(prio6),tid1(prio1)`), matching `CyphalMessageNodeTest` and `p4_case_04.candump`.

## 6. Raw Evidence Paths

- **Offline Golden Vectors:** [`src/test/resources/spec-vectors/cyphal-v1-can-vectors.tsv`](../../src/test/resources/spec-vectors/cyphal-v1-can-vectors.tsv) (generator: [`gen_libcanard_vectors.c`](../../tests/conformance/c/gen_libcanard_vectors.c))
- **Live Classic CAN `vcan0` Evidence:** `research/phase-4/evidence/p4_case_{01a,01b,02a,02b,03a,03b,04,05,06}.{log,candump}`
- **Live CAN FD `vcan0` Evidence:** `research/phase-4/evidence-canfd/p4_fd_case_{01,02,03,04}.{log,candump}`
- **Step 3.9 & 3.11 Artifacts:** `tests/interoperability/libcanard-v4/{results,traces}/case_{a..f}.{log,candump}`, [`jmh-vm-results.txt`](../phase-3/benchmarks/jmh-vm-results.txt)

## 7. Hardware-Dependent Exclusions & Acceptance Verdict

- **Software-Side Phase 4 Verdict:** **COMPLETE** â€” every software-verifiable Phase 4 acceptance criterion (independent `libcanard v4.0.0` vectors, bidirectional Classic CAN and CAN FD `vcan0` interoperability, PyDSDL constants/versioning/evolution audit, deterministic resource/stress tests, zero-dep Java 8 bytecode/runtime checks) has **PASSED** with raw reproducible evidence retained.
- **Physical Hardware / Embedded Work (`DEFERRED â€” NOT TESTED`):** Physical CAN/CAN-FD transceivers & bus arbitration, named embedded board/SoC execution, Embedded JVM (`MinimalVM` / `MicroEJ` / `JamaicaVM`), native JNI/SNI `CanDriver` + `ADR-012` hardware error contract revisions, and on-target WCET analysis remain strictly deferred until target hardware is provisioned.
## 8. Phase 4.1 Post-Audit Remediation Addendum

See [`../phase-4-1/phase-4-1-completion-report.md`](../phase-4-1/phase-4-1-completion-report.md) for the subsequent Phase 4.1 fixes applied on top of the Phase 4 baseline:
- Stray/malformed continuation frames no longer discard active healthy RX assemblies (messages and services).
- Unknown service requests and unmatched responses no longer allocate or evict persistent `serviceRxSessions`.
- Both `txSessions` and `serviceTxSessions` enforce capacity limits cleanly and prune idle sessions past `transferIdTimeoutNanos`.
- CAN FD TX removes redundant `CanTransferCodec.decode` self-decoding and validates logical payload limits across exact DLC boundaries (`9..70B` verified), while RX permits only zero-valued excess CAN FD DLC padding.
- Public `CyphalMessageNode.anonymous(...)` and `publishAnonymousMessage(...)` now drive `p4_case_03b` over `vcan0`.
- DSDL generator identifier collision safety, stable default multi-version naming, zero-slice `serializeTo`/`deserialize`, docs accuracy, and expanded CI verification.
