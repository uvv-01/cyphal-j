# Step 3.9 — Virtual-CAN Independent Interoperability

**Author:** Yuvraj Singh  
**Status:** Research/design baseline; implementation and interoperability are NOT yet verified  
**Base:** Cyphal v1.0 over Classic CAN, 29-bit extended identifiers

## 1. Decision

Use **OpenCyphal/libcanard v4.0.0** as the independent peer. Pin the immutable upstream commit:

`d362f195c074f37056dfe5aef33e4558da3cd53a`

The v4.0.0 header explicitly declares `CANARD_CYPHAL_SPECIFICATION_VERSION_MAJOR 1` and `MINOR 0`. Do not use current libcanard v5 for this milestone: its current header declares Cyphal 1.1. The OpenCyphal project also states that applications requiring older Cyphal v1.0 should use libcanard v4.

PyCyphal is not selected as the first peer because this step needs an explicitly verified v1.0 path, while the available upstream guidance points to libcanard v4 directly.

## 2. Repository facts and boundaries

The current Cyphal-J `main` already contains:
- `CanDriver`, `CanFrame`, and bounded in-memory driver abstractions;
- Cyphal/CAN v1.0 CAN-ID and transfer framing/CRC code;
- message pub/sub and service request/response nodes;
- no production SocketCAN `CanDriver` implementation.

Relevant existing files:
- `src/main/java/io/github/cyphalj/transport/can/CanDriver.java`
- `src/main/java/io/github/cyphalj/transport/can/CanFrame.java`
- `src/main/java/io/github/cyphalj/transport/can/CyphalCanId.java`
- `src/main/java/io/github/cyphalj/transport/can/CanTransferCodec.java`
- `src/main/java/io/github/cyphalj/transport/can/CyphalMessageNode.java`
- `docs/development/TESTING.md`

Do not change protocol semantics merely to make the peer test pass. Do not reuse Cyphal-J's codec inside the independent peer. Do not count two Cyphal-J nodes or an in-memory round trip as independent interoperability.

## 3. Test topology and implementation approach

Target environment: Linux with SocketCAN `vcan` (first attempt: the project's existing WSL Ubuntu environment; verify kernel/module permissions before assuming it works).

Use one virtual CAN interface and two independent processes:
1. Cyphal-J Java test node using a test-only SocketCAN bridge/adapter implementing the existing `CanDriver` contract.
2. A small C peer built from the pinned libcanard v4.0.0 source, with its own SocketCAN I/O.

Prefer a minimal test-only native bridge over introducing a permanent production driver or a new runtime dependency in this milestone. Before choosing JNI, JNA, or a subprocess bridge, inspect the existing build and prove the smallest maintainable option. Keep all native/test code under a clearly named interoperability test directory; do not leak it into the Java runtime artifact.

Use Classic CAN only (`MTU=8`), extended 29-bit identifiers, explicit node IDs, fixed subject/service IDs, deterministic payload bytes, and recorded transfer-ID values. Use a small DSDL-independent serialized byte payload for the transport test; both implementations must exchange the exact same bytes. DSDL serialization is not part of this transport interoperability test.

## 4. Required test cases

Minimum acceptance:
- **A — Peer → Java:** libcanard v4 publishes a single-frame message; Cyphal-J receives the exact subject-ID, source node-ID, transfer-ID, and payload.
- **B — Java → peer:** Cyphal-J publishes a single-frame message; libcanard v4 receives the exact metadata and payload.
- **C — Peer → Java multi-frame:** libcanard sends a payload requiring multiple Classic CAN frames; Java reassembles and validates it.
- **D — Java → peer multi-frame:** Java sends a multi-frame payload; libcanard reassembles and validates it.

Also exercise at least one v1.0 service request/response in both directions only if the pinned libcanard v4 API and test harness can support it without adding unrelated presentation-layer code. If not, record it as deferred rather than weakening the four mandatory message cases.

## 5. Evidence to retain

Store reproducible scripts/configuration and raw evidence under `tests/interoperability/libcanard-v4/` (or a better existing test-resource location if repository conventions justify it):
- exact libcanard tag and commit SHA;
- compiler, Java, OS/kernel, and tool versions;
- vcan creation/configuration commands and interface MTU;
- build/run script with non-interactive exit status;
- raw CAN frame traces for all four mandatory cases (CAN ID, DLC/data bytes, direction, timestamp if available);
- application-level expected/actual metadata and payload assertions;
- cleanup instructions and failure logs.

A trace must show actual frames crossing the virtual CAN interface; application logs alone are insufficient. Keep timestamps diagnostic only, not performance/WCET evidence.

## 6. Environment preflight and fallback

Before implementation, verify:
- Linux kernel exposes SocketCAN and the `vcan` module;
- `iproute2`, `can-utils`, C compiler, CMake (if needed), Java 8-compatible project build, and Python (only if selected bridge requires it) are available;
- user can create and bring up a `vcan` interface.

If WSL cannot provide a working `vcan` interface, stop and report the exact blocker. Use a native Linux VM/host as the documented fallback; do not silently replace SocketCAN with an in-memory bus.

## 7. Scope exclusions

No physical CAN hardware, CAN FD, Cyphal v1.1, PyCyphal integration, production SocketCAN adapter, embedded runtime, performance claims, or broad refactor. No changes to the existing protocol implementation unless a reproducible interoperability failure identifies a specific defect and the fix is independently justified.

## 8. Verification and verdict rules

Step 3.9 passes only when all four mandatory cases A–D pass against the pinned libcanard v4.0.0 peer, traces are retained, and a clean documented setup reproduces them. A failed or unavailable environment is **BLOCKED**, not PASS. A test that only compares locally generated vectors is not interoperability.

After implementation, run:
```sh
./mvnw --batch-mode --no-transfer-progress clean verify
```
and the dedicated interoperability script from a clean checkout. Confirm Java 8 compatibility remains intact.

## References

- [libcanard v4.0.0 source tag](https://github.com/OpenCyphal/libcanard/tree/v4.0.0)
- [Pinned libcanard v4.0.0 commit](https://github.com/OpenCyphal/libcanard/commit/d362f195c074f37056dfe5aef33e4558da3cd53a)
- [libcanard current project/version guidance](https://github.com/OpenCyphal/libcanard)
- [OpenCyphal guidance: v1.0 users should use libcanard v4](https://opencyphal.org/)
- [Linux SocketCAN and vcan documentation](https://www.kernel.org/doc/html/latest/networking/can.html)
- Phase 2 acceptance gate: `research/phase-2/step-2.8-phase-2-final-technical-decision.md`, §8 Gate C and §9.
