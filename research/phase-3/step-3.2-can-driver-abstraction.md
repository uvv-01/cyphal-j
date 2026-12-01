# Step 3.2 — CAN Frame Driver Abstraction and In-Memory Driver

**Project:** Cyphal-J  
**Status:** Implementation submitted for review; CI and merge gate pending  
**Scope:** Transport-neutral CAN frame I/O contract and deterministic in-memory implementation  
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

The PR CI workflow is the execution evidence. Required checks:
1. Maven clean verify on JDK 17 and 21.
2. Java 8 class-file compatibility guard.
3. Existing DSDL reproducibility and tests on Linux and Windows.
4. Review of the final diff and test results.

This step is accepted only if all required CI jobs pass and the implementation is integrated into main. The current source submission does not by itself establish that CI has passed.

## 7. Next step

Step 3.3 implements the Cyphal/CAN v1.0 29-bit CAN identifier encoder/decoder, with normative traceability and specification-derived boundary tests. It must use this driver abstraction without placing Cyphal semantics into the driver.
