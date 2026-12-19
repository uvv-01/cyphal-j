# Step 3.9 Virtual-CAN Interoperability (`libcanard` v4.0.0)

- **Branch:** `research/step-3.9-virtual-can`
- **Protocol baseline:** Cyphal v1.0 over Classic CAN (`MTU=8`, 29-bit extended identifiers)
- **Independent peer:** `OpenCyphal/libcanard` tag `v4.0.0`, commit `d362f195c074f37056dfe5aef33e4558da3cd53a` (`CANARD_CYPHAL_SPECIFICATION_VERSION_MAJOR 1`, `MINOR 0`)

## Integration Architecture

- **Cyphal-J process:** Runs unmodified `CyphalMessageNode` (`localNodeId = 42`, `CanFrame.Format.CLASSIC`) over a test-only `SocketCanDriver` (`implements CanDriver`, Java 8 compatible) backed by a minimal standalone C helper (`c/socketcan_bridge.c`) bound to Linux `vcan0` via `PF_CAN`/`SOCK_RAW`/`CAN_RAW`.
- **Independent peer process:** Standalone C11 peer (`c/libcanard_peer.c`, `node_id = 17`) compiled directly against pinned `libcanard v4.0.0` (`canard.c`, `canard.h`, `cavl2.h`) opening its own independent `AF_CAN` raw socket on `vcan0`.
- **Why subprocess stdio bridge instead of JNI/JNA:** Keeps the production JAR (`src/main/`, `pom.xml`) free of native bindings, `<jni.h>` headers, or extra dependencies, preserves unmodified `CanDriver` semantics, and guarantees real kernel SocketCAN loopback frames between two independent OS processes.

## Verified Environment & Tools

- **VM / OS:** VirtualBox `7.2.22r175245`, Ubuntu `24.04.5 LTS` (`4` vCPUs, `6144 MB` RAM, `40 GB` dynamic VDI, NAT)
- **Kernel:** `7.0.0-44-generic #44~24.04.1-Ubuntu SMP PREEMPT_DYNAMIC x86_64` (`CONFIG_CAN_VCAN=m`; `vcan`, `can_dev`, `can_raw`, `can` loaded)
- **Compiler & JDK:** `gcc 13.3.0`, OpenJDK `17.0.21.1` (compiling harness with `javac --release 8`), Apache Maven Wrapper (`./mvnw` -> `3.9.16`)
- **CAN utilities:** `iproute2-6.1.0`, `can-utils` (`2023.03-1`: `candump`, `cansend`)

## Setup & Execution

```bash
# 1. Create virtual CAN interface (if not already present)
sudo modprobe can
sudo modprobe can_raw
sudo modprobe vcan
sudo ip link add dev vcan0 type vcan
sudo ip link set up vcan0

# 2. Run all cases (A-F), message cases only (messages), service cases only (services), or one case (A..F)
./tests/interoperability/libcanard-v4/run_interop.sh all
./tests/interoperability/libcanard-v4/run_interop.sh services
```

## Cases & Retained Evidence

All cases use `vcan0`, Classic CAN (`MTU=8`), extended 29-bit CAN IDs, Java node `42` (`0x2A`), and `libcanard` node `17` (`0x11`). Cases A–D use Subject-ID `1234` (`0x04D2`); Cases E–F use Service-ID `234` (`0x0EA`).

| Case | Direction | Transfer Kind & Framing | Priority / TID | Payload / CAN IDs (hex) | Result | Trace File |
|---|---|---|---|---|---|---|
| A | `libcanard` -> Java | Message single-frame (`1` frame) | Prio `2`, TID `0` | `1122334455` (`5` B) | PASS | `traces/case_a.candump` |
| B | Java -> `libcanard` | Message single-frame (`1` frame) | Prio `3`, TID `0` | `A1B2C3D4E5F607` (`7` B) | PASS | `traces/case_b.candump` |
| C | `libcanard` -> Java | Message multi-frame (`3` frames + CRC) | Prio `4`, TID `3` | `0102030405060708090A0B0C0D0E0F10111213` (`19` B) | PASS | `traces/case_c.candump` |
| D | Java -> `libcanard` | Message multi-frame (`4` frames + CRC) | Prio `5`, TID `0` | `101112131415161718191A1B1C1D1E1F20212223` (`20` B) | PASS | `traces/case_d.candump` |
| E | Java client -> `libcanard` server | Service req/resp (`2` + `2` frames + CRC) | Prio `3`, TID `0` (echoed) | Req `112233445566778899AA` (`0F3A88AA`), Resp `CAFEBABE0102030405060708` (`0E3A9511`) | PASS | `traces/case_e.candump` |
| F | `libcanard` client -> Java server | Service req/resp (`2` + `2` frames + CRC) | Prio `4`, TID `5` (echoed) | Req `A0B1C2D3E4F5061728` (`133A9511`), Resp `0D1E2F3A4B5C6D7E8F90A1` (`123A88AA`) | PASS | `traces/case_f.candump` |

Per-case logs (`results/case_{a,b,c,d,e,f}.log`) and `candump -L vcan0` captures (`traces/case_{a,b,c,d,e,f}.candump`) are stored alongside the harness.

## Cleanup

```bash
rm -rf tests/interoperability/libcanard-v4/build
sudo ip link delete vcan0
```

## Scope Boundary

Passing Cases A–F establishes Classic CAN (`MTU=8`) single-frame/multi-frame message pub/sub and v1.0 service request/response wire interoperability between unmodified `CyphalMessageNode` and pinned `libcanard v4.0.0` over Linux `vcan0`. It does not verify CAN FD, full Cyphal conformance, physical CAN hardware, or real-time/embedded JVM performance.

## Phase 4 Extended Conformance & Transfer-ID Policy Note

Additional Classic CAN (`p4_case_01a..07`, `11` cases) and CAN FD (`p4_fd_case_01..10b`, `15` cases) suites against pinned `libcanard v4.0.0` live in [`../../conformance/README.md`](../../conformance/README.md). In particular, `p4_case_07` directly compares Cyphal-J's intentional half-modulo window (`1..15` forward accepted, `16..31` stale within `transferIdTimeoutNanos`) against `libcanard`'s single-interface `rxComputeTransferIDDifference(expected, rx) > 1` rule over live `vcan0`.
