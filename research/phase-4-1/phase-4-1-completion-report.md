# Phase 4.1 — Protocol Correctness, Resource Safety & DSDL Generator Stabilization Report

- **Repository:** `/home/cyphal/projects/cyphal-j`
- **Branch:** `research/step-3.9-virtual-can`
- **Starting HEAD:** `510ed1ad5aa9f69a7a46b6e6797e164d7c87f907`
- **Code/Docs/CI HEAD prior to report commit:** `829b40e8501104ba3a4ed3d7cb38d3769f75ad38`
- **Untracked audit reports preserved untouched:**
  - `research/audit/cyphal-j-independent-technical-audit.md`
  - `research/audit/critical-findings-verification.md`
- **Phase 4.1 Software Verdict:** **COMPLETE** (within Ubuntu `24.04` `x86_64` VM, OpenJDK 17, BellSoft Liberica JDK 8/17, `InMemoryCanBus`, and Linux `vcan0` software scope)
- **Physical Embedded & CAN Hardware Evaluation:** **DEFERRED — NOT TESTED**

---

## 1. Executive Summary of Audit Findings & Resolutions

All confirmed **P1** findings and targeted **P2** findings from `research/audit/cyphal-j-independent-technical-audit.md` and `research/audit/critical-findings-verification.md` were implemented, regression-tested, and verified end-to-end without weakening existing protocol checks, breaking Java 8 `--release 8` (classfile v52), or introducing runtime dependencies beyond `java.base`.

| Fix | Priority | Defect Summary | Resolution & Key Modified Symbols | Commit SHA |
| --- | --- | --- | --- | --- |
| **Fix 1** | P1 | Stray/malformed non-start continuation frames (`wrong TID`, `wrong toggle`, `wrong CAN ID/format`) called `discardAssembly(...)` / dropped active service assemblies | Preserved healthy message and service multi-frame assemblies in `CyphalMessageNode.acceptFrame` and `acceptServiceFrame`; incremented `malformedFrames`/`serviceMalformedFrames` without destroying active state unless timeout/limit/fatal tail error occurs | `a15b57f9766d0d928230fe6fef16a180913fe432` |
| **Fix 2** | P1 | Requests for unregistered services and unmatched responses allocated `ServiceRxSession`s, evicting legitimate sessions (`maximumReceiveSessions`) and breaking duplicate suppression | Checked `serviceHandlers.containsKey` (for `REQUEST`) and `pendingCalls.containsKey` (for `RESPONSE`) in `CyphalMessageNode.acceptServiceFrame` before allocating or touching `serviceRxSessions`; validated protocol framing cleanly and cleared service request RX sessions on `ServiceSubscription.close()` | `0d8e0357e86790a0695772014a015ff8af7dc162` |
| **Fix 3** | P1 | `txSessions` grew unboundedly past limits, `serviceTxSessions` permanently returned `CAPACITY_EXHAUSTED` after 128 endpoints once idle, and `close()` left TX maps uncleared | Converted `txSessions` and `serviceTxSessions` to bounded LRU maps with `lastUsedNanos`/`hasUsed`/`activeUses`; added `CyphalMessageNodeLimits.getMaximumMessageTxSessions()` (9-arg constructor); pruned idle entries past `transferIdTimeoutNanos` with zero pending calls (`pruneIdleTxSessionsLocked`, `pruneIdleServiceTxSessionsLocked`); touched `ServiceTxSession` on response arrival; cleared TX maps on `close()` | `03dc6b762ec08578cf27054d36602faaad815a3f` |
| **Fix 4** | P1 | TX self-decoded frames via `CanTransferCodec.decode(frames)` and rejected valid CAN FD payloads (`maximumTransferPayloadBytes == logicalPayload.length`) due to wire DLC zero-padding | Added `CanTransferCodec.frameCount` & `maximumEncodedPayloadLength`; removed all 3 TX `CanTransferCodec.decode(frames)` self-decodes in `publishMessage`, `encodeValidatedRequestFrames`, and `dispatchServiceRequest`; added `CyphalMessageNode.validateRxPayload` enforcing logical bounds while accepting conforming CAN FD trailing `0x00` padding and dropping non-zero excess | `c1797369b7036e93dfcec4f4a4395168f36d0421` |
| **Fix 5** | P1 | DSDL fields named `source`, `bitOffset`, etc. collided with template parameters and local variables | Isolated all generated parameters and local variables in `structure.java.j2` and `union.java.j2` with `_cj_` prefixes (`_cj_source`, `_cj_destination`, `_cj_bitOffset`, `_cj_val_*`, etc.) and mangled DSDL names starting with `_cj_` in `generate.py` | `a3ec86d854f969ad1f0ba0d1533d153ee874bb89` |
| **Fix 6** | P1 | Adding `Foo.1.1.dsdl` renamed existing `Foo.java` to `Foo_1_0.java` | Implemented `--version-naming {stable,versioned}` (`stable` default retains `<Name>` for lowest `(major, minor)` anchor and suffixes newer versions `<Name>_<M>_<m>`); enforced sorted root/type traversal and duplicate-definition rejection in `generate.py` | `d801b421b0a82a46aa7a54599494f45ac4938f70` |
| **Fix 7** | P1 | Public `CyphalMessageNode` lacked anonymous publication; `p4_case_03b` bypassed node API via raw `SocketCanDriver` | Added `CyphalMessageNode.anonymous(...)`, `isAnonymous()`, `getLocalNodeId()`, and `publishAnonymousMessage(...)` (enforcing single-frame limits `<=7B` Classic / `<=63B` FD, Transfer-ID `0`, pseudo-ID `[0,127]`, and blocking service RPC/register on anonymous nodes); updated `Phase4ConformanceRunner.runAnonTx` to publish through `CyphalMessageNode.anonymous` | `66ac29637f22089b249b5689c2a473272932be46` |
| **Fix 8** | P2 | Nested composite arrays emitted $O(N^2)$ `Arrays.copyOfRange` tail slices on deserialization and allocated intermediate `byte[]` on serialization | Added bounded `DsdlBitCodec.read(source, sourceEndByte, ...)` overloads; added zero-slice `serializeTo(byte[], int)` and `deserialize(byte[], int, int)` across `structure.java.j2` and `union.java.j2`; preserved `long[]` field signatures for source compatibility | `06bc3f478dfc488f53ea003d9bca5e4ab5fcc512` |
| **Fix 9** | P2 | Stale/inaccurate docs (`readBoolean`, automatic saturation cast mode, `Step 3.7` / `CAN FD excluded` claims) | Updated root `README.md`, `tools/dsdl-java-generator/README.md`, `docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md`, `CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md`, `CYPHAL-V1-TRACEABILITY-MATRIX.md`, plus Phase 4.1 addenda in Phase 4 reports (historical text preserved) | `cab7f5a8547e347c2c06f42f455f5817453b023b` |
| **Fix 10** | P1 | CI only checked `main` pushes and `tools/dsdl-java-poc`; `vcan0` scripts dirtied committed evidence directories | Expanded `.github/workflows/java-ci.yml` (`research/**`, `phase-*`, `feature/**`, `-Pdsdl-codegen`, `tools/dsdl-java-generator` suites, classfile v52 check, `jdeps`, Liberica/Temurin JDK 8 forked test run via `-Djvm`); added `.github/workflows/vcan-interop.yml` (`workflow_dispatch`, explicit Azure kernel `vcan.ko` caveat); updated `run_interop.sh`, `run_phase4_conformance.sh`, and `run_phase4_canfd_conformance.sh` to write to `build/` by default unless `--update-evidence` is passed; updated `docs/development/TESTING.md` | `829b40e8501104ba3a4ed3d7cb38d3769f75ad38` |

---

## 2. Detailed Defect-to-Regression Mapping

### Fix 1 — Malformed Continuation / Reassembly Preservation
- **Previous behavior:** Mismatched continuation frames (`!start` with wrong CAN ID, format, TID, or toggle) invoked `discardAssembly` on `RxSession` and removed `ServiceAssembly` on `ServiceRxSession`, allowing single stray frames to abort valid transfers.
- **Expected behavior:** Mismatched continuation frames increment `malformedFrames` (and `serviceMalformedFrames`) and return without destroying active assemblies; timeouts, frame/raw-byte limits, and valid new SOT frames still clean up or supersede state cleanly.
- **Regression tests:** `CyphalMessageNodeTest` (Cases A–F regression methods), `CyphalServiceRequestResponseTest#serviceRequestAndResponseAssembliesSurviveStrayWrongTidAndToggleFrames`, plus updated assertions in `incompleteServiceTransferExpiresOnEmptyPollAndMalformedCrcIsRejected` and `multiFrameResponseDoesNotLeaveZombieReceiveSessionAndValidatesCrcAndToggle`.

### Fix 2 — RX Session Resource Safety
- **Previous behavior:** Requests for unregistered `serviceId`s allocated `ServiceRxSession` entries before handler lookup, evicting active sessions for registered services and breaking duplicate suppression.
- **Expected behavior:** Requests to unregistered `serviceId`s and responses with no matching `pendingCalls` entry are frame-validated and counted (`serviceUnknownRequests`, `serviceUnmatchedResponses`, `serviceMalformedFrames`, `ignoredFrames`) without touching `serviceRxSessions`. Closing a `ServiceSubscription` releases its request RX session state.
- **Regression tests:** `CyphalServiceRequestResponseTest#unknownServiceFloodDoesNotAllocateOrEvictRegisteredServiceSessions`, `registeredServiceSessionExhaustionExpirationAndCloseStayBounded`. *(Existing `incompleteServiceTransferExpiresOnEmptyPollAndMalformedCrcIsRejected` was updated to register `SERVICE` so it tests registered-service assembly cleanup cleanly.)*

### Fix 3 — TX Session Lifecycle & Capacity
- **Previous behavior:** `txSessions` was unbounded (`LinkedHashMap` never pruned/capped); `serviceTxSessions` locked up permanently once `128` `(server, service)` targets had been called even when idle past `transferIdTimeoutNanos`; `close()` did not clear either map.
- **Expected behavior:** Both `txSessions` (bounded by `maximumMessageTxSessions`) and `serviceTxSessions` (bounded by `maximumServiceSessions`) track activity timestamps and active call counts, never evict entries with `< transferIdTimeoutNanos` age or active pending calls, prune idle expired sessions during `poll()` and capacity pressure, reject non-expired message TX exhaustion (`IllegalStateException`) rather than corrupting active TIDs, and clear cleanly on `close()`.
- **Regression tests:** `CyphalMessageNodeTest#messageTxSessionsAreBoundedPrunedOnIdleTimeoutPreservedWithinTimeoutAndClearedOnClose`, `CyphalServiceRequestResponseTest#serviceTxSessionsPruneAfterIdleTimeoutPreserveActiveAndWorkPast128Endpoints`.

### Fix 4 — CAN FD Logical Payload Validation & TX Self-Decode Removal
- **Previous behavior:** TX methods (`publishMessage`, `encodeValidatedRequestFrames`, `dispatchServiceRequest`) re-decoded their own encoded frames (`CanTransferCodec.decode`) and rejected `logicalLength == maximumTransferPayloadBytes` whenever CAN FD DLC padding rounded wire bytes above `maximumTransferPayloadBytes`.
- **Expected behavior:** TX checks `payload.length <= maximumTransferPayloadBytes` and `CanTransferCodec.frameCount(format, payload.length) <= maximumFramesPerTransfer` directly (zero TX self-decode); RX accepts valid CAN FD trailing `0x00` DLC padding up to `CanTransferCodec.maximumEncodedPayloadLength` and trims to logical limit, while dropping Classic CAN excess or CAN FD non-zero excess padding (`resourceLimitDrops++`).
- **Regression tests:** `CanTransferCodecTest#frameCountAndMaxEncodedPayloadLengthMatchEncodeForBoundaries`, `CyphalMessageNodeTest#canFdLogicalPayloadBoundariesAcceptExactLimitRejectAboveAndRejectNonZeroPadding` (all 13 boundaries `{9, 10, 11, 12, 13, 45, 46, 47, 48, 62, 63, 64, 70}`, `±1B`, Classic CAN, non-zero single/multi-frame FD padding), `CyphalServiceRequestResponseTest#canFdServiceRequestAndResponseExactBoundariesAndNonZeroPadding`. *(Updated old tests in `CyphalMessageNodeTest` and `CyphalServiceRequestResponseTest` that previously asserted the buggy rejection at `60B` with limit `60`.)*

### Fix 5 — DSDL Field-Name Collisions
- **Previous behavior:** Template parameters (`source`, `destination`) and local variables (`bitOffset`, `bitLength`, field-named `deserialize` locals) collided with valid DSDL fields.
- **Expected behavior:** Template parameters/locals use `_cj_` prefixes exclusively (`_cj_source`, `_cj_destination`, `_cj_val_*`, etc.) while keeping public Java field names unmangled (`msg.source`, `msg.bitOffset`, `msg.offset`, `msg.length`, `msg.value`, `msg.result`, `msg.buffer`).
- **Regression tests:** `tools/dsdl-java-generator/tests/test_field_collisions.py` (`javac --release 8` compile + JVM round-trip across structs and unions).

### Fix 6 — Stable DSDL Multi-Version Naming
- **Previous behavior:** Generating `Foo.1.0` produced `Foo`, but adding `Foo.1.1` renamed `Foo` to `Foo_1_0`.
- **Expected behavior & trade-off:** `--version-naming stable` (default) anchors the lowest `(major, minor)` version per `full_name` to `<Name>` (`Foo`) and suffixes additional versions `<Name>_<major>_<minor>` (`Foo_1_1`), preserving 1.0 API stability when adding newer minor/major versions. Explicit `--version-naming versioned` suffixes every version (`Foo_1_0`, `Foo_1_1`) for greenfield suites that might retroactively introduce older minor versions. Root & type traversal is sorted cleanly (`(item.full_name, major, minor)`), and duplicate definitions across roots fail with `ValueError`.
- **Regression tests:** `tools/dsdl-java-generator/tests/test_stable_multi_version_naming.py`, updated `test_constants_and_versions.py` & `test_conformance_audit.py` (testing both `"stable"` and `"versioned"`).

### Fix 7 — Anonymous Publication API
- **Previous behavior:** `CyphalMessageNode` could only subscribe to anonymous messages; `Phase4ConformanceRunner.runAnonTx` bypassed the node API via raw `SocketCanDriver.send`.
- **Expected behavior:** `CyphalMessageNode.anonymous(driver, format[, clock, limits])` creates an anonymous endpoint (`localNodeId == -1`, `isAnonymous() == true`); `publishAnonymousMessage(...)` enforces Cyphal/CAN v1.0 single-frame limits (`<=7B` Classic, `<=63B` FD, Transfer-ID `0`), derives/validates 7-bit `pseudoNodeId` `[0, 127]`, works on both anonymous and assigned-ID nodes without disturbing assigned TX session counters, and blocks `publishMessage`, `callService`, and `registerService` on anonymous nodes. `Phase4ConformanceRunner.runAnonTx` now calls `CyphalMessageNode.anonymous(...)` -> `publishAnonymousMessage(...)`.
- **Regression tests:** `CyphalMessageNodeTest#anonymousNodeAndAnonymousMessagePublicationEnforceNormativeRules`, live `vcan0` `p4_case_03b` against `libcanard v4.0.0`.

### Fix 8 — DSDL Generator Zero-Slice Serialization / Deserialization
- **Previous behavior:** Nested composites allocated temporary `byte[]` via `.serialize()` and copied remaining tails repeatedly via `Arrays.copyOfRange` on deserialization.
- **Expected behavior & measurement:** `serializeTo(byte[], int)` and `deserialize(byte[], int, int)` with bounded `DsdlBitCodec.read(source, sourceEndByte, ...)` eliminate all nested `Arrays.copyOfRange` tail slices and nested temporary `byte[]` allocations while keeping `long[]` public array types intact for source compatibility.
- **Measured verification (`test_allocation_and_zero_slice.py` on Java 8 bytecode):** `Batch.1.0` (`64` sealed + `64` delimited composite array items, `wireBytes=1028`) measured **`serAllocBytesPerOp=0` bytes** into a preallocated destination buffer, verified zero `Arrays.copyOfRange` calls in generated nested deserialization, and proved delimited child truncation boundary isolation against trailing outer fields (`deserAllocBytesPerOp=19552` covers only the returned 128 POJO instances and arrays).

---

## 3. Full Verification Results (Post-Final-Code/CI Commit `829b40e8501104ba3a4ed3d7cb38d3769f75ad38`)

| Check | Command | Observed Outcome | Status |
| --- | --- | --- | --- |
| **A. Default Maven** | `./mvnw --batch-mode --no-transfer-progress clean verify` | `104` tests run, `0` failures, `0` errors, `0` skipped | **PASS** |
| **B. DSDL Codegen Profile** | `./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python` | `107` tests run, `0` failures, `0` errors, `0` skipped | **PASS** |
| **C. Python DSDL PoC** | `(cd tools/dsdl-java-poc && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)` | `11` tests run in `40.155s`, `OK` | **PASS** |
| **D. Python Generator** | `(cd tools/dsdl-java-generator && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)` | `12` tests run in `85.980s`, `OK` (`ZERO_SLICE_OK wireBytes=1028 serAllocBytesPerOp=0 deserAllocBytesPerOp=19552`) | **PASS** |
| **E. Generated Bytecode** | `target/test-classes/telemetry/*.class` magic + major check | `8` classfiles, major version `[52]` only | **PASS** |
| **F. Main Bytecode** | `target/classes/**/*.class` (`49`) + `target/test-classes/**/*.class` (`56`) | All classfiles major version `[52]` only | **PASS** |
| **G. Runtime Dependencies** | `jdeps --print-module-deps target/cyphal-j-0.1.0-SNAPSHOT.jar` | `java.base` only | **PASS** |
| **H. Liberica JDK 8 Suite** | `./mvnw --batch-mode --no-transfer-progress test -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python -Djvm=/home/cyphal/tools/runtimes/jdk8u514-lite/bin/java` (`openjdk 1.8.0_514-b05`) | `107` tests run, `0` failures, `0` errors, `0` skipped | **PASS** |
| **I. Liberica JDK 17 Suite** | `./mvnw --batch-mode --no-transfer-progress test -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python -Djvm=/home/cyphal/tools/runtimes/jdk-17.0.21.1-lite/bin/java` (`openjdk 17.0.21.1`) | `107` tests run, `0` failures, `0` errors, `0` skipped | **PASS** |
| **J. Phase 4 Classic `vcan0`** | `./tests/conformance/run_phase4_conformance.sh` | `p4_case_01a`..`06` (incl. `p4_case_03b` via `CyphalMessageNode.anonymous`): ALL PASS (`build/evidence/`) | **PASS** |
| **K. Phase 4 CAN FD `vcan0`** | `./tests/conformance/run_phase4_canfd_conformance.sh` | `p4_fd_case_01`..`04`: ALL PASS (`build/canfd/evidence-canfd/`) | **PASS** |
| **L. Step 3.9 `vcan0` Interop** | `./tests/interoperability/libcanard-v4/run_interop.sh all` | `Cases A`..`F` vs pinned `libcanard` (`d362f195`): ALL PASS | **PASS** |
| **M. New Regression Suites** | Included in A, B, D, H, I, J above | Every confirmed P1 defect & P2 fix verified | **PASS** |
| **N. JMH Heap / GC Smoke** | `java -Xms256m -Xmx256m -XX:+UseG1GC ... org.openjdk.jmh.Main -f 1 -wi 1 -i 2 -prof gc CyphalJmhBenchmark.canTransferCodecMultiFrame64B` | `152,331.731 ops/s`, `gc.alloc.rate.norm: 1944.004 B/op`, zero OOM | **PASS** |
| **O. Multi-Fork Throughput** | Full multi-fork microbenchmark campaign | Deferred (smoke/GC run executed in N; not repeated multi-fork here) | **NOT RUN** |
| **Embedded Hardware / MCU** | Step 3.10 / Gate D physical CAN bus, named MCU/board, Embedded JVM SDK, native `CanDriver`, WCET | Blocked: no physical hardware or embedded JVM SDK in VM environment | **DEFERRED — HARDWARE** |

---

## 4. Remaining Scope Boundaries & Deferred Work

- **Cast-mode semantics:** Constructors enforce strict `[minimum, maximum]` bounds via `IllegalArgumentException`; automatic bit-level `truncated` wrapping and `saturated` clamping are **not** implemented.
- **Array element widening:** Small unsigned integer arrays (`uint8[]`, `uint16[]`, etc.) remain `long[]` to avoid breaking existing generated-code source compatibility.
- **Hosted CI virtual-CAN limitation:** `.github/workflows/vcan-interop.yml` uses `workflow_dispatch` because standard GitHub-hosted `ubuntu-latest` (Azure kernel) VMs frequently lack the `vcan` kernel module.
- **Physical Embedded & Hardware Evaluation:** Step 3.10 Gate D (physical CAN/CAN-FD transceivers, embedded board execution, Embedded JVM runtime SDK, JNI/SNI `CanDriver`, and WCET) remains explicitly deferred.

---

## 5. Final Verdict

**Phase 4.1 is COMPLETE** across all software-verifiable correctness, resource-safety, DSDL generator, documentation, and CI reproducibility criteria.
