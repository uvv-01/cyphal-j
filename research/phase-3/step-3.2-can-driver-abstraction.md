# Step 3.2 — CAN Frame Driver Abstraction and In-Memory Driver

**Project:** Cyphal-J  
**Status:** Complete, CI-verified and integrated into `main` through PR #15  
**Scope:** Transport-neutral CAN frame I/O contract and deterministic in-memory implementation
**Verdict:** GO  
**Protocol scope:** No Cyphal protocol semantics implemented in this step

## 1. Objective

Provide the lowest transport-facing boundary required by the Java protocol engine. The same contract must be implementable by a deterministic simulator and future platform adapters. The driver must move CAN frames only; it must not construct Cyphal CAN identifiers, segment transfers, calculate CRCs, manage Transfer-IDs or interpret message/service semantics.

## 2. Implemented types

Package: `io.github.cyphalj.transport.can`

- `CanFrame`: immutable frame with standard/extended identifier, Classic/FD format, payload and optional adapter timestamp. Validates 11-bit/29-bit identifier width, Classic payload maximum (8), legal CAN FD payload lengths (0–8, 12, 16, 20, 24, 32, 48 or 64), and timestamp sentinel. Copies payload on construction and access.
- `CanDriverCapabilities`: immutable declaration of extended-ID, Classic CAN and CAN FD support plus a maximum receive queue capacity.
- `CanSendResult`: explicit non-blocking send outcomes: SENT, DRIVER_CLOSED and UNSUPPORTED_FRAME.
- `CanDriver`: open/close lifecycle, status, send, non-blocking poll and capability query.
- `InMemoryCanBus`: synchronous bus fan-out shared by attached drivers.
- `InMemoryCanDriver`: bounded receive queue, optional sender loopback, counters for dropped and incompatible frames.

## 3. Behavioral contract

- `open()` and `close()` are idempotent; closing unregisters the endpoint and clears pending receive frames.
- `send()` is non-blocking and returns DRIVER_CLOSED or UNSUPPORTED_FRAME when applicable.
- Successful sends are synchronously delivered to compatible open endpoints in registration order.
- Sender loopback is configurable per endpoint and defaults only through explicit construction.
- Each endpoint has a bounded receive queue. Overflow policy is DROP_NEWEST: the bus send remains SENT; the receiver increments its dropped counter and preserves older queued frames.
- A receiver which cannot accept a frame format or identifier type rejects that frame and increments its rejected counter.
- `poll()` returns the oldest queued frame or an empty Optional.
- All in-memory state and bus fan-out are serialized under the bus monitor. The simulator is thread-safe at this boundary, but it is not a timing/arbitration model.

## 4. Explicit modeling limitations

The simulator does not model CAN arbitration, bit timing, physical ACK, error frames, retransmission, bus-off, hardware filters, controller FIFO behavior, interrupt latency or electrical faults. It does not claim real-time determinism or hardware equivalence. It is a deterministic software test double only.

The frame abstraction can represent Classic and FD payload lengths, but no physical CAN FD adapter, DLC mapping, bitrate-switch configuration or interoperability has been implemented. Initial protocol development remains Classic CAN extended frames.

## 5. Test coverage

JUnit tests cover:
- defensive payload copying;
- standard and extended identifier boundaries;
- Classic/FD payload limits;
- frame equality;
- ordered delivery between open endpoints;
- explicit loopback;
- closed-driver and unsupported-frame send results;
- bounded queue DROP_NEWEST behavior;
- incompatible receiver rejection;
- close/unregister/queue cleanup;
- capability queue-capacity validation.

## 6. Verification and acceptance

GitHub Actions run [46720640834](https://github.com/uvv-01/cyphal-j/actions/runs/46720640834) passed all five jobs on the exact PR head. Maven clean verify compiled production and test sources with `--release 8` and passed 12 tests (7 driver tests, 4 frame tests and the existing Java compatibility test), with zero failures, errors or skips. The JDK 17 and JDK 21 jobs passed; the Windows Maven Wrapper job passed; and the DSDL reproducibility/test jobs passed on both Ubuntu and Windows. PR #15 was merged into `main` as commit `df52bea26cf40031bb5d749b6aa0fc6f568511ee`.

The PR CI workflow is the execution evidence. Required checks:
1. Maven clean verify on JDK 17 and 21.
2. Java 8 class-file compatibility guard.
3. Existing DSDL reproducibility and tests on Linux and Windows.
4. Review of the final diff and test results.

All required CI jobs passed and the implementation is integrated into `main`. This verifies the Java frame model and in-memory driver only; it is not a physical CAN, Cyphal protocol, Embedded Java or real-time result.

## 7. Next step

Step 3.3 implements the Cyphal/CAN v1.0 29-bit CAN identifier encoder/decoder, with normative traceability and specification-derived boundary tests. It must use this driver abstraction without placing Cyphal semantics into the driver.
