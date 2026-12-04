# Step 3.9 Consolidated Interoperability Report (`Cyphal-J` <-> `libcanard v4.0.0`)

## 1. Scope and Independent Peer

- **Cyphal-J branch:** `research/step-3.9-virtual-can`
- **Messages evidence commit:** `2f60270d3d2e07d3bb58249c6f65c4bfa425f7a8` (Cases Aâ€“D)
- **Services evidence commit:** `a66864fb1d65d28c9fb0bff95911a6bcf2ee4c65` (Cases Eâ€“F)
- **Independent C Peer:** `OpenCyphal/libcanard` v4.0.0, pinned commit `d362f195c074f37056dfe5aef33e4558da3cd53a`
- **Transport Interface:** Linux SocketCAN virtual interface `vcan0` (Classic CAN 2.0B, 8-byte MTU)
- **Harness Root:** [`tests/interoperability/libcanard-v4/`](../../tests/interoperability/libcanard-v4/README.md)

The test-only stdio C bridge ([`socketcan_bridge.c`](../../tests/interoperability/libcanard-v4/c/socketcan_bridge.c)) lives strictly under [`tests/interoperability/libcanard-v4/`](../../tests/interoperability/libcanard-v4/README.md) and does not modify `src/` or `pom.xml`.

## 2. Verified Test Matrix (Cases Aâ€“F)

| Case | Kind | Direction (`Cyphal-J` <-> `libcanard`) | Subject / Service ID | Priority | Transfer-ID | Payloads & Frame Count | CAN IDs Observed (`candump`) | Retained Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | Message (single-frame) | `libcanard` (17) -> `Cyphal-J` (42) | Subject `1234` | `2` | `0` | 5 B (`1122334455`), 1 frame | `0x0864D211` | [`case_a.log`](../../tests/interoperability/libcanard-v4/results/case_a.log), [`case_a.candump`](../../tests/interoperability/libcanard-v4/traces/case_a.candump) |
| B | Message (single-frame) | `Cyphal-J` (42) -> `libcanard` (17) | Subject `1234` | `3` | `0` | 7 B (`A1B2C3D4E5F607`), 1 frame | `0x0C64D22A` | [`case_b.log`](../../tests/interoperability/libcanard-v4/results/case_b.log), [`case_b.candump`](../../tests/interoperability/libcanard-v4/traces/case_b.candump) |
| C | Message (multi-frame + CRC-16) | `libcanard` (17) -> `Cyphal-J` (42) | Subject `1234` | `4` | `3` | 19 B (`01..13`), 3 frames | `0x1064D211` | [`case_c.log`](../../tests/interoperability/libcanard-v4/results/case_c.log), [`case_c.candump`](../../tests/interoperability/libcanard-v4/traces/case_c.candump) |
| D | Message (multi-frame + CRC-16) | `Cyphal-J` (42) -> `libcanard` (17) | Subject `1234` | `5` | `0` | 20 B (`10..23`), 4 frames | `0x1464D22A` | [`case_d.log`](../../tests/interoperability/libcanard-v4/results/case_d.log), [`case_d.candump`](../../tests/interoperability/libcanard-v4/traces/case_d.candump) |
| E | Unicast Service RPC | `Cyphal-J` client (42) -> `libcanard` server (17) | Service `234` | `3` | `0` (echoed) | Req 10 B (2f) / Resp 12 B (2f) | Req `0x0F3A88AA` / Resp `0x0E3A9511` | [`case_e.log`](../../tests/interoperability/libcanard-v4/results/case_e.log), [`case_e.candump`](../../tests/interoperability/libcanard-v4/traces/case_e.candump) |
| F | Unicast Service RPC | `libcanard` client (17) -> `Cyphal-J` server (42) | Service `234` | `4` | `5` (echoed) | Req 9 B (2f) / Resp 11 B (2f) | Req `0x133A9511` / Resp `0x123A88AA` | [`case_f.log`](../../tests/interoperability/libcanard-v4/results/case_f.log), [`case_f.candump`](../../tests/interoperability/libcanard-v4/traces/case_f.candump) |

## 3. Gate C Assessment

Per Step 2.8 Gate C:
- Independent implementation is pinned (`libcanard` v4.0.0 commit `d362f195c074f37056dfe5aef33e4558da3cd53a`).
- Both directions pass for single-frame messages, multi-frame CRC-protected messages, and multi-frame unicast request/response services with exact Transfer-ID echoing.
- Captured frame traces and runner logs are committed and reproducible via `./tests/interoperability/libcanard-v4/run_interop.sh all`.

**Non-claims:** Virtual-CAN `vcan0` runs in a VM do not test physical CAN transceiver electrical framing, bus arbitration under real error frames, CAN FD wire frames, or physical embedded timing.
