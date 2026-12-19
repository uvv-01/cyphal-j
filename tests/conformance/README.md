# Phase 4 SocketCAN (`vcan0`) Conformance Harnesses

Covers Classic CAN (`run_phase4_conformance.sh`, `11` cases `p4_case_01a..07`) and CAN FD (`run_phase4_canfd_conformance.sh`, `15` cases `p4_fd_case_01..10b`) against pinned `OpenCyphal/libcanard v4.0.0` (`d362f195c074f37056dfe5aef33e4558da3cd53a`).

## Clean-Checkout Prerequisites

1. **Java build toolchain:** JDK 17+ (`./mvnw`), OpenJDK runtime target Java 8 (`--release 8`).
2. **GCC & SocketCAN utilities:** `gcc`, `iproute2` (`ip`), `can-utils` (`candump`).
3. **Virtual CAN interface (`vcan0` with FD MTU):**
   ```bash
   sudo modprobe can can_raw vcan
   sudo ip link add dev vcan0 type vcan
   sudo ip link set dev vcan0 mtu 72   # >= 72 required for CAN FD
   sudo ip link set up vcan0
   ```
4. **Pinned `libcanard v4.0.0`:** Cloned at `../libcanard` (or `LIBCANARD_DIR=...`) checked out at `d362f195c074f37056dfe5aef33e4558da3cd53a`.
5. **Python DSDL environment (needed by `run_phase4_conformance.sh`):**
   ```bash
   python3 -m venv .venv
   .venv/bin/python -m pip install -r tools/dsdl-java-generator/requirements.lock
   ./tests/conformance/run_phase4_conformance.sh
   ```
   Or supply `DSDL_PYTHON=/path/to/venv/bin/python`. Both scripts fail with actionable setup messages if tools or dependencies are missing and never mutate user Python environments automatically.

## Case Coverage Summary

- **Classic CAN (`p4_case_01a..07`, 11 cases):** Boundary payloads (`0, 7, 8, 12, 63` B), 35-transfer rollover, anonymous TX/RX, multi-priority and cross-subject preemption (`p4_case_04`/`04b`), DSDL unaligned service RPC (`p4_case_05`), malformed frame isolation (`p4_case_06`), and side-by-side Transfer-ID half-modulo comparison (`p4_case_07`: `Cyphal-J` `[0, 15, 0, 16, 31, 31, 0]` vs `libcanard` `[0, 15, 0, 16, 31, 16, 31, 31, 0]`).
- **CAN FD (`p4_fd_case_01..10b`, 15 cases):** Single/multi-frame FD messages (`10, 45, 63, 73, 150` B), FD service RPC (`100/80` & `90/70` B), 63-byte anonymous CAN FD bidirectional TX/RX (`p4_fd_case_05a/05b`), bidirectional CAN FD adversarial injection + non-zero trailing pad rejection (`p4_fd_case_06/06b`), FD rollover (`p4_fd_case_07a/07b`), FD preemption (`p4_fd_case_08a/08b`), FD half-modulo TID comparison (`p4_fd_case_09`), and FD edge-length boundaries (`p4_fd_case_10a/10b`).
- **Not expressible over SocketCAN raw `canfd_frame` / `libcanard`:** Non-standard DLC lengths (`9..11, 13..15`, etc.) are rejected structurally in `CanFrameTest` (`JUnit`), and intentional policy-divergent burst gaps (`16..31` within timeout) are validated separately via `p4_case_07` and unit tests.
