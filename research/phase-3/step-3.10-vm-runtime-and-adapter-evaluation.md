# Step 3.10 — Pre-Hardware VM Runtime Evaluation and Deferred SocketCAN Adapter Design

- **Baseline branch:** `research/step-3.9-virtual-can`
- **Baseline commit:** `2f60270d3d2e07d3bb58249c6f65c4bfa425f7a8`
- **Software-side runtime evaluation:** PASS (within the stated `x86_64`/Linux VM scope)
- **Physical embedded evaluation:** BLOCKED (no named embedded target or physical CAN hardware available)
- **Step 3.10:** NOT COMPLETE

## 1. Scope and Gate Determination

Per [Step 2.8 Phase 2 Final Technical Decision](../phase-2/step-2.8-phase-2-final-technical-decision.md):
- **§1 Condition 4:** Keep hardware/runtime selection open until the available target and its CAN capabilities are verified.
- **§6.2 Execution sequence:** `(1) desktop JDK + simulator -> (2) identify available embedded Linux target (CPU, OS, CAN controller/interface, runtime) -> (3) evaluate Liberica JDK Embedded on that named target -> (4) add SocketCAN adapter if target is Linux + SocketCAN`.
- **§8 Gate D (Embedded execution):** Requires a named board, CPU, runtime, OS, CAN controller, and driver, plus repeatable memory and timing measurements on target. Desktop or VM results must not be presented as embedded results.

Per [ADR-012](../../design/decisions/ADR-012-can-frame-driver-contract.md) and [CAN Driver Contract](../../docs/development/CAN-DRIVER.md):
- `CanDriver` and `CanSendResult` (`SENT`, `DRIVER_CLOSED`, `UNSUPPORTED_FRAME`) intentionally omit transmit-queue saturation, bus-off/interface-down errors, timestamp clock-domain metadata, acceptance filters, and callback threading guarantees until a concrete physical adapter justifies refining the contract.
- Per [ADR-009](../../design/decisions/ADR-009-java-compatibility-baseline.md) and [ADR-010](../../design/decisions/ADR-010-single-module-maven-repository-structure.md), `pom.xml` targets Java 8 (`--release 8`) with zero runtime dependencies in a single-module JAR. Standard Java SE 8 has no native `PF_CAN`/`AF_CAN` SocketCAN API.

**Decision:** Do not force a speculative production SocketCAN JNI/JNA dependency or unverified `CanSendResult` API change into `src/` or `pom.xml` before target selection. Instead, record verifiable runtime findings in the Ubuntu VM and define the concrete SocketCAN adapter design and test plan below.

## 2. VM Runtime Evaluation Evidence (`x86_64` Linux)

- **Host VM environment:** Ubuntu `24.04.5 LTS`, kernel `7.0.0-44-generic` (`x86_64`), virtual CAN interface `vcan0` (`mtu 2060`), baseline build JDK OpenJDK `17.0.21.1` (`/usr/bin/java`).
- **Maven regression & bytecode inspection (`./mvnw --batch-mode --no-transfer-progress clean verify`):**
  - Compiled `19` main source files and `9` test source files with `javac [debug release 8]`.
  - Surefire results: `Tests run: 80, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, includes `build.JavaCompatibilityTest`).
  - All `48` compiled production classes in `target/classes` have class-file major version `52` (Java 8).
  - `jdeps --print-module-deps target/cyphal-j-0.1.0-SNAPSHOT.jar` reports `java.base` only.

### 2.1 Candidate 1: BellSoft Liberica JDK `8u514+5` Lite (`linux-amd64-lite`)
- **Source:** `https://github.com/bell-sw/Liberica/releases/download/8u514%2B5/bellsoft-jdk8u514%2B5-linux-amd64-lite.tar.gz`
- **Verified SHA-256:** `ec90fd884273538695fd2501106b0035a71c10e8b9b93c6a4080dc69a5cfcaa3` (`sha256sum -c` OK)
- **License:** GPLv2 with OpenJDK Assembly & Classpath Exceptions (per CycloneDX metadata `license_url: https://download.bell-sw.com/license/jdk8-licenses.json`)
- **Extracted footprint / VM config:** `144M`; `jre/lib/amd64/jvm.cfg` contains `-server KNOWN`, `-client ALIASED_TO -server`.
- **Smoke execution (`RuntimeSmokeTest` compiled with `--release 8` exercising `CyphalMessageNode` pub/sub and service request/response over `InMemoryCanBus`):**
  - Output: `java.version=1.8.0_514 class.version=52.0 os.arch=amd64 vm.name=OpenJDK 64-Bit Server VM vendor=BellSoft`
  - Result: `CYPHALJ_RUNTIME_SMOKE_PASS msg_tid=0 svc_tid=0`
- **Interpretation:** Verifies actual Java 8 runtime execution of Cyphal-J's class-file v52 artifact (`ADR-009` execution check) on Linux `x86_64`; it is **not** an embedded ARM/RISC-V target or MinimalVM result.

### 2.2 Candidate 2: BellSoft Liberica JDK `17.0.21.1+5` Lite (`linux-amd64-lite`)
- **Source:** `https://github.com/bell-sw/Liberica/releases/download/17.0.21.1%2B5/bellsoft-jdk17.0.21.1%2B5-linux-amd64-lite.tar.gz`
- **Verified SHA-256:** `fc3336f354d26d8ebd28f19a945cf3e0139a32087b313e5384620e2da4a9178c` (`sha256sum -c` OK)
- **License:** GPLv2 with OpenJDK Assembly & Classpath Exceptions (`https://download.bell-sw.com/license/jdk17-licenses.json`)
- **Extracted footprint / VM config:** `93M`; although CycloneDX build metadata lists `--with-jvm-variants=server,client,minimal`, the `linux-amd64-lite` runtime has `lib/jvm.cfg` aliasing `-client` and `-minimal` to `-server` (only `lib/server/` is present), and omits `jmods/` (`jlink --vm=minimal --add-modules java.base` fails without an external module path).
- **Smoke execution (`RuntimeSmokeTest`):**
  - Output: `java.version=17.0.21.1 class.version=61.0 os.arch=amd64 vm.name=OpenJDK 64-Bit Server VM vendor=BellSoft`
  - Result: `CYPHALJ_RUNTIME_SMOKE_PASS msg_tid=0 svc_tid=0`

### 2.3 Other Step 2.8 Candidates (Blockers Recorded)
- **BellSoft Liberica JDK for Embedded (MinimalVM + Device I/O / ARM targets):** Separate `liberica-jdk-for-embedded` release-notes documentation covers builds through `8u302+8` / `11.0.12+7` (targeted at ARMv6/ARMv7/ARM64 Raspberry Pi / NXP i.MX / Jetson targets with DIO API and MinimalVM). Verifying an embedded ARM/RISC-V runtime image or `jlink --vm=minimal` target runtime requires the physical embedded board (or target sysroot) and standard JDK `jmods/` from the selected target release.
- **MicroEJ:** **BLOCKED** for unauthenticated `x86_64` Java 8 VM evaluation. MicroEJ runtime documentation specifies Java 7 / constrained embedded APIs (outside ADR-009's Java 8 core baseline without a dedicated spike), and evaluation Architectures/VEE Ports + SDK evaluation licensing must be obtained from MicroEJ for a named target/BSP (`CAN` via MicroEJ SNI).
- **JamaicaVM (aicas):** **BLOCKED** for unauthenticated VM evaluation. Commercial real-time JVM requiring a vendor-issued evaluation binary and timed evaluation license tied to the selected target OS/CPU.

## 3. Concrete Deferred SocketCAN Adapter Design

When an embedded Linux target is selected per Step 2.8 §6.2, implement the production SocketCAN driver outside the protocol core (`io.github.cyphalj.transport.can.socketcan` or a dedicated driver artifact per `ADR-010`).

### 3.1 Native Integration Trade-Off
| Approach | Java 8 & `java.base` Compatibility | Runtime Dependencies | Performance & Embedded Suitability | Verdict |
|---|---|---|---|---|
| **JNI C11 shared library** | Full (`--release 8`, `java.base` only) | `libc` + Linux `linux/can.h` only (no extra JAR) | Direct `read`/`write` on `PF_CAN` fd; no IPC hop; requires native `.so` build per target arch | **Recommended for Embedded Linux target** |
| **JNA (`net.java.dev.jna`)** | Java 8 compatible | External JNA JAR + `libjnidispatch.so` | Struct marshaling overhead per CAN frame; weak fit for constrained embedded runtimes | Avoid unless cross-arch build is disallowed |
| **FFM (`java.lang.foreign`)** | Incompatible (`JDK 22+` final) | None | Rejects ADR-009 Java 8 baseline | Rejected |
| **Subprocess bridge (Step 3.9 pattern)** | Full | External bridge ELF binary | Pipe framing + stdio copy per frame; test-only harness | Keep test-only |

### 3.2 Required Contract Refinements (`ADR-012` Revisit)
Before landing the production adapter, revisit `ADR-012` to explicitly specify:
1. **`CanSendResult` backpressure and link errors:** Extend `CanSendResult` (or define documented send semantics) for non-blocking `write(fd, ...)` returning `EAGAIN`/`EWOULDBLOCK`/`ENOBUFS` (`TX_QUEUE_FULL` / retryable backpressure) and `ENETDOWN`/`ENODEV`/`ENXIO` (link down / hardware removal) rather than masking OS backpressure as silent drops or `IllegalStateException`.
2. **Socket configuration & lifecycle:**
   - Open `socket(PF_CAN, SOCK_RAW, CAN_RAW)`, bind via `ioctl(SIOCGIFINDEX)` to `struct sockaddr_can` (`AF_CAN`), disable local loopback unless explicitly configured (`CAN_RAW_LOOPBACK` / `CAN_RAW_RECV_OWN_MSGS`), and track atomic open/closed state.
   - Use either non-blocking `read(fd)` + bounded ring/queue or a dedicated `poll(fd, wakeup_pipe)` reader thread draining into a bounded FIFO (`DROP_NEWEST` on overflow, incrementing a drop counter cleanly as documented in `CanDriver`).
   - Idempotent `close()` signals `wakeup_pipe`, joins the reader thread with bounded wait, closes OS descriptors once, and clears pending RX frames.
3. **Frame mapping & validation:**
   - Classic CAN (`struct can_frame`): accept extended 29-bit frames (`CAN_EFF_FLAG` set, `CAN_RTR_FLAG | CAN_ERR_FLAG` clear, `can_dlc <= 8`), reject unsupported standard/FD frames in `send()` with `CanSendResult.UNSUPPORTED_FRAME` per capabilities.
   - Optional CAN FD (`CAN_RAW_FD_FRAMES` setsockopt): enable only when interface MTU >= 72 (`CANFD_MTU`) and `CanDriverCapabilities` advertises FD support.
4. **Timestamps:** Record clock-domain metadata if `SO_TIMESTAMPNS` is used alongside `CLOCK_MONOTONIC` timeout clocks in `CyphalMessageNode`.

### 3.3 Proposed Test Plan (After Target Selection)
1. **Virtual-CAN (`vcan0`) automated unit & integration tests (Linux CI / dev VM):**
   - Conditionally run when Linux SocketCAN `vcan0` (or configured test interface) is present; skip cleanly with explicit assumption otherwise.
   - Lifecycle: idempotent `open()` / `close()`, missing interface failure, `send()` after `close()` returns `DRIVER_CLOSED`, unsupported frame (11-bit or FD on Classic capability) returns `UNSUPPORTED_FRAME`.
   - Backpressure & errors: verify TX queue saturation (`txqueuelen=1` / flood) maps cleanly to backpressure outcome, interface `down` maps deterministically, and RX bounded-queue overflow preserves oldest frames (`DROP_NEWEST`).
   - Interoperability regression: run `CyphalMessageNode` (messages + services) over production `SocketCanDriver` against pinned `libcanard v4.0.0` (`d362f195c074f37056dfe5aef33e4558da3cd53a`) on `vcan0`.
2. **Physical Target Gate D execution:**
   - Repeat interoperability (Cyphal-J ↔ independent node over physical CAN transceiver bus with 120 Ω termination) on the named board/CPU/OS/runtime.
   - Record JVM startup time, resident set size / heap usage, sustained frame throughput, and diagnostic `poll()`/`send()` timing without extrapolating desktop measurements.

## 4. Physical Hardware Blockers Remaining
To complete Gate D and Step 3.10:
1. Named target embedded board / SoC architecture (e.g., `aarch64`, `armhf`, or `riscv64`) and Linux/RTOS kernel with CAN driver.
2. Physical CAN controller + transceiver (e.g., MCP251x/M_CAN/FlexCAN + physical 120 Ω terminated CAN bus).
3. Independent physical CAN peer (e.g., microcontroller running `libcanard v4` or dedicated CAN interface).
4. Selected and provisioned target Java runtime package for that exact target architecture and OS ABI.

## 5. Verdict
- **Software-side runtime evaluation:** PASS (within the stated `x86_64`/Linux VM scope)
- **Physical embedded evaluation:** BLOCKED
- **Step 3.10:** NOT COMPLETE
