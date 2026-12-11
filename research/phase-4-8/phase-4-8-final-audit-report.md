# Phase 4.8 — Final Independent Audit & Release-Readiness Review

- **Repository:** `/home/cyphal/projects/cyphal-j`
- **Branch:** `research/step-3.9-virtual-can`
- **Verified Pre-Publish Audit HEAD:** `de3ce849481c6fe3c11a7b96fa5f6fe4b7317c69` (matched Phase 4.1 completion report claim of HEAD `de3ce84...` at `research/step-3.9-virtual-can`)
- **Published Audit Commit:** `44e7d5aec3c4dcc9d4d0fe52eba7efe163e51ad5` (`docs: add Phase 4.8 final independent audit report`, fast-forward push `38918d9..44e7d5a` to `origin/research/step-3.9-virtual-can`)
- **Commit Range Audited (Phase 4.1 remediation over `510ed1a`):** `510ed1ad5aa9f69a7a46b6e6797e164d7c87f907..de3ce849481c6fe3c11a7b96fa5f6fe4b7317c69` (`11` commits) + Phase 4.8 closeout doc commit(s)
- **Hosted Java CI Run (Verified on `44e7d5a`):** [`Java CI #47882083576`](https://github.com/uvv-01/cyphal-j/actions/runs/47882083576) — **PASS (`6/6` jobs green)**
- **Working Tree:** Untracked prior baseline audit reports `research/audit/cyphal-j-independent-technical-audit.md` (`Dec 4`, `63,189 B`) and `research/audit/critical-findings-verification.md` (`Dec 4`, `44,875 B`) preserved untouched; zero modified tracked files
- **Final Phase 4 Verdict (Software / VM / JDK 8, 17, 21 / PyDSDL / Local `vcan0` Scope):** **COMPLETE — PASS**
- **Physical CAN / CAN-FD Hardware, Embedded JVM, & Hardware Timing (Step 3.10 / Gate D):** **DEFERRED — NOT TESTED**

---

## 1. Repository State Verification

Direct inspection on `HEAD = de3ce849481c6fe3c11a7b96fa5f6fe4b7317c69` confirmed:
1. Branch is `research/step-3.9-virtual-can`, `28` commits ahead of `origin/research/step-3.9-virtual-can`.
2. Commit `de3ce849481c6fe3c11a7b96fa5f6fe4b7317c69` modified **only** `research/phase-4-1/phase-4-1-completion-report.md` (`1 file changed, 112 insertions(+)`).
3. All `11` Phase 4.1 commits (`a15b57f` through `de3ce84`) exist sequentially on top of `510ed1a` (`510ed1ad5aa9f69a7a46b6e6797e164d7c87f907`), with zero history rewrites or uncommitted edits to `src/`, `tools/`, `tests/`, or `.github/`.
4. Both baseline audit files (`research/audit/cyphal-j-independent-technical-audit.md` and `research/audit/critical-findings-verification.md`) remain intact.

---

## 2. Independent Closure Table for All Prior Findings

Sources audited: [`critical-findings-verification.md`](../audit/critical-findings-verification.md) (`F-01`–`F-13`) and [`cyphal-j-independent-technical-audit.md`](../audit/cyphal-j-independent-technical-audit.md) (§3.2, §8.2, §13–§15).

| Finding | Severity | Prior Claim Summary | Fix Commit / Status | Verified Regression Test(s) | Observed Evidence | Closure Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| **F-01** | P1 Bug | Unregistered service RX requests polluted `serviceRxSessions`, evicting active duplicate suppression | `0d8e035` (`acceptServiceFrame` checks `serviceHandlers`/`pendingCalls` before session allocation; `ServiceSubscription.close()` cleans request sessions) | `CyphalServiceRequestResponseTest#unknownServiceFloodDoesNotAllocateOrEvictRegisteredServiceSessions`, `#registeredServiceSessionExhaustionExpirationAndCloseStayBounded` | `107/107` Maven `-Pdsdl-codegen` on JDK 17 & Liberica JDK 8 at `de3ce84` | **CLOSED — VERIFIED FIX** |
| **F-02** | P1 Bug | DSDL fields `source`, `bitOffset`, etc. collided with template parameters & locals (`javac` failure) | `a3ec86d` (`structure.java.j2` & `union.java.j2` isolate internals with `_cj_`; `generate.py` mangles `_cj_` prefixes) | `tools/dsdl-java-generator/tests/test_field_collisions.py` (tests `source`, `bitOffset`, `destination`, `offset`, `length`, `value`, `result`, `buffer`, `class`, `switch`, `default`, `_cj_source`) | Compiled `--release 8` & executed (`12/12` Python generator tests `OK` at `de3ce84`) | **CLOSED — VERIFIED FIX** |
| **F-03** | P1 Bug | Mismatched continuation frames (`!start`, wrong TID/toggle/ID) aborted healthy active RX assemblies | `a15b57f` (`acceptFrame` & `acceptServiceFrame` ignore mismatched continuation frames without discarding assembly) | `CyphalMessageNodeTest#strayWrongTidAndWrongToggleContinuationsPreserveActiveMultiFrameAssembly` (Cases A–F), `CyphalServiceRequestResponseTest#serviceRequestAndResponseAssembliesSurviveStrayWrongTidAndToggleFrames` | `104/104` default Maven & `107/107` `-Pdsdl-codegen` (JDK 8 & 17) at `de3ce84` | **CLOSED — VERIFIED FIX** |
| **F-04** | P1 Perf | Every TX publish/request/response called `CanTransferCodec.decode(frames)` self-decode + CRC-16 | `c179736` (`CanTransferCodec.frameCount`; removed `CanTransferCodec.decode` from `publishMessage`, `encodeValidatedRequestFrames`, `dispatchServiceRequest`) | `CanTransferCodecTest#frameCountAndMaxEncodedPayloadLengthMatchEncodeForBoundaries` | Verified `CyphalMessageNode.java` contains zero TX `CanTransferCodec.decode` calls (`7` RX-only sites) | **CLOSED — VERIFIED FIX** |
| **F-05a** | P1 Perf | Quadratic `Arrays.copyOfRange` tail slicing on nested composites; intermediate TX `byte[]` allocs | `06bc3f4` (`DsdlBitCodec.read(source, sourceEndByte, ...)`; `serializeTo` & `deserialize(byte[], int, int)` in templates) | `tools/dsdl-java-generator/tests/test_allocation_and_zero_slice.py` | Verified zero `Arrays.copyOfRange` in nested deserialization, delimited truncation isolation, & `serAllocBytesPerOp=0` on 128-element `Batch` (`1028 B`) at `de3ce84` | **CLOSED — VERIFIED FIX** |
| **F-05b** | P1 Bug | Adding `.1.1` minor version silently renamed existing `Foo.1.0` (`Foo` -> `Foo_1_0`) | `d801b42` (`--version-naming {stable,versioned}`; `stable` default anchors lowest version to `<Name>`, sorted traversal, duplicate rejection) | `tools/dsdl-java-generator/tests/test_stable_multi_version_naming.py`, `test_constants_and_versions.py`, `test_conformance_audit.py` | Byte-identical `AuditSample` source verified with/without `.1.1` and across reversed input roots (`12/12` `OK` at `de3ce84`) | **CLOSED — VERIFIED FIX** |
| **F-05c** | P1 Design | `uint8[]` and small integer arrays widen to `long[]` (`8x` RAM bloat) | Kept intentionally (`06bc3f4`, `tools/dsdl-java-generator/README.md`) to avoid breaking existing generated-code callers | `DsdlTransportIntegrationTest`, `GeneratorVerification` | Preserves Java source API compatibility (`long[]`); byte-narrowing remains explicit future trade-off | **CLOSED — DESIGN LIMITATION** |
| **F-06** | P1 Resource | `txSessions` unbounded; `serviceTxSessions` 128-entry global cap stalled permanently once idle; `close()` skipped TX maps | `03dc6b7` (LRU bounded maps, `maximumMessageTxSessions`, idle timeout pruning, response touch, cleared on `close()`) | `CyphalMessageNodeTest#messageTxSessionsAreBoundedPrunedOnIdleTimeoutPreservedWithinTimeoutAndClearedOnClose`, `CyphalServiceRequestResponseTest#serviceTxSessionsPruneAfterIdleTimeoutPreserveActiveAndWorkPast128Endpoints` | Bounded `txSessions` & `serviceTxSessions` turnover `>200` endpoints verified at `de3ce84` *(note: Stress test covers general concurrency separately)* | **CLOSED — VERIFIED FIX** |
| **F-07** | P1 Spec/Bound | CAN FD DLC padding caused `maximumTransferPayloadBytes == logical.length` rejections & dropped service responses | `c179736` (logical length + `frameCount` on TX; `validateRxPayload` tolerates legal zero-valued FD DLC padding on RX, drops non-zero excess) | `CyphalMessageNodeTest#canFdLogicalPayloadBoundariesAcceptExactLimitRejectAboveAndRejectNonZeroPadding`, `CyphalServiceRequestResponseTest#canFdServiceRequestAndResponseExactBoundariesAndNonZeroPadding` | Exact limits `{9,10,11,12,13,45,46,47,48,62,63,64,70}`, `±1 B`, Classic CAN, & non-zero padding pass at `de3ce84`; CAN FD `vcan0` `4/4` PASS at `829b40e` | **CLOSED — VERIFIED FIX** |
| **F-08** | P1 API/Test | No `CyphalMessageNode` anonymous TX API; `p4_case_03b` bypassed node via raw `SocketCanDriver` | `66ac296` (`CyphalMessageNode.anonymous(...)`, `isAnonymous()`, `getLocalNodeId()`, `publishAnonymousMessage(...)`; `Phase4ConformanceRunner.runAnonTx` updated) | `CyphalMessageNodeTest#anonymousNodeAndAnonymousMessagePublicationEnforceNormativeRules`, `Phase4ConformanceRunner` `p4_case_03b` | Unit checks pass at `de3ce84`; live `vcan0` `p4_case_03b` (`JAVA_P4_ANON_TX_OK` / `LC_ANON_RX_OK`) PASS at `66ac296` & `829b40e` | **CLOSED — VERIFIED FIX** |
| **F-09** | P1 Docs | Stale root `README.md` (`Step 3.7`); wrong `DsdlBitCodec.readBoolean`, saturation cast mode, CAN FD excluded claims | `cab7f5a` (`README.md`, `tools/dsdl-java-generator/README.md`, `CYPHAL-CAN-*.md`, `CYPHAL-V1-TRACEABILITY-MATRIX.md`, Phase 4 addenda) | Manual line-by-line audit on `HEAD` | Contradictions resolved; minor nit: `CanTransferCodec.java:111–120` Javadoc omits single-frame FD zero-padding note | **CLOSED — DOC FIXES VERIFIED** |
| **F-10** | P1 CI/Hygiene | Hosted CI skipped `-Pdsdl-codegen`, expanded generator, JDK 8, and branch pushes; `vcan0` scripts dirtied tracked evidence | `829b40e` (`.github/workflows/java-ci.yml`, `vcan-interop.yml`, `--update-evidence` / `build/` defaults in `run_*.sh`, `TESTING.md`) | Local `-Djvm` JDK 8 check (`107/107`), clean `git status` after script runs, and hosted [`Java CI #47882083576`](https://github.com/uvv-01/cyphal-j/actions/runs/47882083576) (`6/6` jobs PASS on `44e7d5a`) | Hosted Java/DSDL/Windows/JDK 8 CI verified PASS; `vcan-interop.yml` remains manual-only (`workflow_dispatch`, unexecuted on hosted runners) | **CLOSED — VERIFIED *(JAVA CI GREEN; VCAN MANUAL-ONLY)*** |
| **F-11** | P1 Spec/Design | RX dropped oversized padded transfers instead of Cyphal implicit truncation to extent | Refined in `c179736`: `validateRxPayload` trims valid zero-valued FD DLC padding cleanly; non-zero excess beyond `maximumTransferPayloadBytes` still drops | `CyphalMessageNodeTest#canFdLogicalPayloadBoundaries...` | Intentional RX memory bound at transport (`resourceLimitDrops++`), paired with DSDL-level extent/zero-extension tolerance | **CLOSED — REFINED DESIGN LIMITATION** |
| **F-12** | N/A | Audit Pass 5 Claim C ("top-level `@extent` omits `EXTENT_BYTES`") | No code change required | Verified in `critical-findings-verification.md` & `test_conformance_audit.py` | Empirical check proved PyDSDL wraps `@extent` types in `DelimitedType` | **FALSE POSITIVE (CONFIRMED)** |
| **F-13** | Hardware | Physical CAN/CAN-FD transceivers & bus, native JNI/SNI `CanDriver`, `ADR-012` hardware errors, MinimalVM/MicroEJ/JamaicaVM, WCET | Explicit deferral retained in `README.md`, `TESTING.md`, `CYPHAL-V1-TRACEABILITY-MATRIX.md`, `phase-4-1-completion-report.md` | None in VM | Blocked on physical embedded hardware and target JVM provisioning | **DEFERRED — HARDWARE** |

*(Additional non-blocking residual observations from §8.2/§15 of the baseline audit: `DsdlBitCodec.write` (`L10-30`) still relies on JVM array-bounds checking rather than upfront offset+width validation; full `OpenCyphal/public_regulated_data_types` repository smoke-build and multi-frame CAN FD offline vectors in `cyphal-v1-can-vectors.tsv` were not added.)*

---

## 3. CI Workflow Audit (Local vs Hosted GitHub Actions)

Inspected `.github/workflows/java-ci.yml` (`177` lines) and `.github/workflows/vcan-interop.yml` (`74` lines) directly on `HEAD`:
1. **`java-ci.yml` (`push` triggers `main`, `'research/**'`, `'phase-*'`, `'feature/**'`, `pull_request`, `workflow_dispatch`):**
   - `verify` (`ubuntu-latest`, Temurin JDK `17` & `21`): runs default `./mvnw clean verify`, checks `jdeps --print-module-deps` (`java.base`), runs `./mvnw test -Pdsdl-codegen -Ddsdl.python=python`, and checks bytecode major version `52` across `target/classes` & `target/test-classes`.
   - `java8-runtime` (`ubuntu-latest`): installs Temurin JDK `8` (`id: jdk8`) + JDK `17`, runs full `-Pdsdl-codegen` JUnit suite inside the JDK `8` JVM via `-Djvm="${{ steps.jdk8.outputs.path }}/bin/java"`. *(Valid Maven Surefire mechanism, confirmed locally on Liberica JDK 8 at `de3ce84`.)*
   - `dsdl-generator` (`ubuntu-latest` & `windows-latest`): checks `tools/dsdl-java-poc` reproducibility (`git diff --exit-code`) + `unittest`, and runs `tools/dsdl-java-generator` (`unittest discover -s tests -p "test_*.py" -v`).
   - `maven-wrapper-windows` (`windows-latest`): runs `.\mvnw.cmd clean verify`.
2. **`vcan-interop.yml` (`workflow_dispatch`, manual only):**
   - Checks out pinned `OpenCyphal/libcanard` `d362f195c074f37056dfe5aef33e4558da3cd53a`, attempts `sudo modprobe vcan` (with `linux-modules-extra-$(uname -r)` fallback), creates/tears down `vcan0`, and runs `run_interop.sh all`, `run_phase4_conformance.sh`, `run_phase4_canfd_conformance.sh`.
3. **Hosted Execution Results (`44e7d5aec3c4dcc9d4d0fe52eba7efe163e51ad5`):**
   - **Hosted `Java CI` (`push` to `research/step-3.9-virtual-can`):** Run [`47882083576`](https://github.com/uvv-01/cyphal-j/actions/runs/47882083576) completed with **`success` (`6/6` jobs green)**:
     - `Verify + DSDL Codegen (JDK 17)` (`104` default + `jdeps: java.base` + `107` `-Pdsdl-codegen` + classfile v52) — **PASS**
     - `Verify + DSDL Codegen (JDK 21)` (`104` default + `jdeps: java.base` + `107` `-Pdsdl-codegen` + classfile v52) — **PASS**
     - `Java 8 Runtime Execution` (`107/107` JUnit + DSDL integration inside Temurin JDK 8 JVM) — **PASS**
     - `DSDL Generators (ubuntu-latest)` (PoC `11/11` `OK` + expanded generator `12/12` `OK`) — **PASS**
     - `DSDL Generators (windows-latest)` (PoC `11/11` `OK` + expanded generator `12/12` `OK`) — **PASS**
     - `Maven Wrapper (Windows)` (`104/104` via `.\mvnw.cmd clean verify`) — **PASS**
   - **Hosted `vcan-interop.yml` Limitation:** `.github/workflows/vcan-interop.yml` is `workflow_dispatch`-only (not yet on default branch `main`, and zero hosted runs exist); standard GitHub-hosted Azure Linux kernels frequently omit `vcan`. Hosted virtual-CAN execution is therefore **NOT RUN / NOT CLAIMED**; virtual-CAN evidence comes from the Ubuntu `24.04` VM runs on `vcan0`.

---

## 4. Verification Evidence Ledger (Current `HEAD = de3ce84` vs `829b40e`)

Note: Commit `de3ce84` added only `research/phase-4-1/phase-4-1-completion-report.md` on top of `829b40e` (`git diff --stat 829b40e..de3ce84` verified: `1 file changed`). All Java, Python, bytecode, dependency, and JDK 8 checks were re-executed directly on `HEAD = de3ce849481c6fe3c11a7b96fa5f6fe4b7317c69`; `vcan0`, JDK 17 runtime, and JMH checks were run on identical code/scripts at parent commit `829b40e8501104ba3a4ed3d7cb38d3769f75ad38`.

| Check | Exact Command / Scope | Verified At Commit | Observed Result | Status |
| --- | --- | --- | --- | --- |
| Default Maven build & suite | `./mvnw --batch-mode --no-transfer-progress clean verify` | `de3ce84` *(rerun)* | `Tests run: 104, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `47.757 s`) | **PASS** |
| DSDL codegen profile build & suite | `./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=/home/cyphal/tools/dsdl-venv/bin/python` | `de3ce84` *(rerun)* | `Tests run: 107, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `48.848 s`) | **PASS** |
| Production module dependencies | `jdeps --print-module-deps target/cyphal-j-0.1.0-SNAPSHOT.jar` | `de3ce84` *(rerun)* | `java.base` | **PASS** |
| Java 8 bytecode header check | Python `struct` check across `target/classes` (`49`), `telemetry` (`8`), `target/test-classes` (`56`) | `de3ce84` *(rerun)* | All `majors=[52]` | **PASS** |
| Liberica JDK 8 full `-Pdsdl-codegen` suite | `./mvnw -B -ntp test -Pdsdl-codegen ... -Djvm=/home/cyphal/tools/runtimes/jdk8u514-lite/bin/java` (`1.8.0_514-b05`) | `de3ce84` *(rerun)* | `Tests run: 107, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`) | **PASS** |
| Python DSDL Generator tests | `(cd tools/dsdl-java-generator && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)` | `de3ce84` *(rerun)* | `Ran 12 tests in 62.438s`, `OK` (`ZERO_SLICE_OK wireBytes=1028 serAllocBytesPerOp=0 deserAllocBytesPerOp=19552`) | **PASS** |
| Python DSDL PoC tests | `(cd tools/dsdl-java-poc && /home/cyphal/tools/dsdl-venv/bin/python -m unittest discover -s tests -p "test_*.py" -v)` | `de3ce84` *(rerun)* | `Ran 11 tests in 42.983s`, `OK` | **PASS** |
| Liberica JDK 17 full `-Pdsdl-codegen` suite | `./mvnw -B -ntp test -Pdsdl-codegen ... -Djvm=/home/cyphal/tools/runtimes/jdk-17.0.21.1-lite/bin/java` | `829b40e` *(identical code)* | `Tests run: 107, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`) | **PASS** |
| Phase 4 Classic CAN `vcan0` (`libcanard v4.0.0`) | `./tests/conformance/run_phase4_conformance.sh` | `829b40e` *(identical code/scripts)* | `9/9` cases (`p4_case_01a`..`06`, incl. `p4_case_03b` anonymous node API): `PASS` | **PASS** |
| Phase 4 CAN FD `vcan0` (`libcanard v4.0.0`) | `./tests/conformance/run_phase4_canfd_conformance.sh` | `829b40e` *(identical code/scripts)* | `4/4` cases (`p4_fd_case_01`..`04`): `PASS` | **PASS** |
| Step 3.9 `vcan0` (`libcanard v4.0.0`) | `./tests/interoperability/libcanard-v4/run_interop.sh all` | `829b40e` *(identical code/scripts)* | `6/6` cases (`A`..`F`): `PASS` | **PASS** |
| JMH heap/GC smoke check | `java -Xms256m -Xmx256m -XX:+UseG1GC ... CyphalJmhBenchmark.canTransferCodecMultiFrame64B` | `829b40e` *(identical code)* | `152,331.731 ops/s`, `gc.alloc.rate.norm: 1944.004 B/op` | **PASS** |
| Hosted GitHub Actions `Java CI` (`6/6` jobs) | Push to `research/step-3.9-virtual-can` -> [`47882083576`](https://github.com/uvv-01/cyphal-j/actions/runs/47882083576) | `44e7d5a` | `6/6` green (`JDK 17`, `JDK 21`, `JDK 8`, `DSDL Ubuntu/Windows`, `Maven Windows`) | **PASS** |
| Hosted `vcan-interop.yml` | `.github/workflows/vcan-interop.yml` (`workflow_dispatch`) | N/A | **Not executed** (manual-only; hosted Azure runners often lack `vcan`) | **NOT RUN** |
| Multi-fork JMH campaign / `public_regulated_data_types` | Full benchmark & external upstream DSDL tree | N/A | Outside Phase 4.1 bounded scope | **NOT RUN** |
| Physical CAN/CAN-FD & Embedded Targets | Step 3.10 / Gate D (`EMB-01` / `EMB-02`) | N/A | No CAN transceiver, embedded MCU/Linux board, native JNI/SNI driver, or Embedded JVM SDK | **DEFERRED — HARDWARE** |

---

## 5. Documentation & Scope Consistency Audit

Inspected `README.md`, `tools/dsdl-java-generator/README.md`, `docs/development/TESTING.md`, `docs/development/CYPHAL-V1-TRACEABILITY-MATRIX.md`, `docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md`, `docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md`, `research/phase-4/phase-4-verification-report.md`, `research/phase-4/dsdl-conformance-audit.md`, and `research/phase-4-1/phase-4-1-completion-report.md`:
- Removed contradictions confirmed fixed: `README.md` accurately states current implementation + deferred hardware; `tools/dsdl-java-generator/README.md` accurately documents `DsdlBitCodec.read`/`write`, marks truncated/saturated cast modes as **Not implemented**, documents `--version-naming {stable,versioned}` and `_cj_` collision safety, and marks CAN FD supported in transport.
- Traceability matrix & Phase 4 addenda cleanly separate software/`vcan0` verification from physical hardware/embedded gates (`DEFERRED — NOT TESTED`) without erasing historical audit notes.
- Only remaining minor documentation nit: `CanTransferCodec.java:111–120` Javadoc specifies multi-frame trailing zero padding without noting single-frame CAN FD zero padding before node-level `validateRxPayload`.

---

## 6. Final Audit Verdict & Release Readiness

- **Phase 4 Final Disposition:** **COMPLETE** *(for the verified software, Linux/Windows VM, JDK `8`/`17`/`21` `--release 8` / `java.base`-only runtime, PyDSDL `1.25.0`, hosted `Java CI`, and local Linux `vcan0` vs `libcanard v4.0.0` interoperability scope)*.
- **Basis for Closure:** Every confirmed P1 defect and targeted P2 defect is fixed with regression tests, documentation matches implementation, all non-destructive local verification suites pass cleanly on `de3ce84`/`829b40e`, branch `research/step-3.9-virtual-can` is published on `origin`, and hosted GitHub Actions [`Java CI #47882083576`](https://github.com/uvv-01/cyphal-j/actions/runs/47882083576) is **green across all `6/6` jobs**.
- **Explicitly Deferred (Not Claimed Complete):**
  - Physical CAN 2.0B / CAN FD transceiver hardware & real bus evaluation (`Step 3.10` / `Gate D`) — **DEFERRED — NOT TESTED**
  - Embedded board execution, Embedded JVM targets (MinimalVM / MicroEJ / JamaicaVM), native JNI/SNI `CanDriver`, and hardware timing / WCET — **DEFERRED — NOT TESTED**
  - Hosted GitHub Actions `vcan-interop.yml` execution (manual `workflow_dispatch`-only; not executed on GitHub-hosted runners) — **NOT RUN IN HOSTED CI**
- **Next Action / PR Readiness:** Branch `research/step-3.9-virtual-can` is published and verified ready for human review/PR without merging automatically. *(Optional future cleanup: update `CanTransferCodec.java:111–120` Javadoc for single-frame FD zero-padding.)*
