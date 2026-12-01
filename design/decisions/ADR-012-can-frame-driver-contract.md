# ADR-012: Transport-Neutral CAN Frame Driver Contract

- **Status:** Accepted — implemented in Step 3.2 and merged through PR #15
- **Date:** 2 December 2026
- **Decision owner:** Project author
- **Related:** ADR-008, Step 3.2

## Context

The Java protocol engine needs a hardware-independent boundary for sending and receiving CAN frames. The boundary must support deterministic tests while allowing future SocketCAN, JNI, MicroEJ SNI or other runtime-specific adapters. It must not absorb Cyphal protocol semantics.

## Decision

Introduce a Java 8-compatible `CanDriver` interface and immutable `CanFrame` representation in `io.github.cyphalj.transport.can`. The interface exposes explicit lifecycle, non-blocking send, non-blocking polling and capability declaration. The initial in-memory implementation uses a shared synchronous bus and bounded per-driver receive queues.

The frame value supports standard/extended identifiers, Classic CAN and CAN FD frame formats, immutable payloads and optional timestamps. Classic payload lengths are 0–8 bytes; CAN FD uses the legal payload lengths 0–8, 12, 16, 20, 24, 32, 48 or 64 bytes.

## Behavioral choices

- Driver sends are non-blocking.
- Loopback is explicit per endpoint.
- In-memory bus delivery is synchronous and ordered by endpoint registration.
- Receive queue overflow drops the newest arriving frame at that receiver; older queued frames are preserved and a counter is incremented.
- A receiver that lacks the relevant frame-format or identifier capability rejects and counts the frame.
- Closing unregisters the endpoint and clears pending frames.
- All in-memory bus and endpoint state is serialized on the bus monitor.

## Consequences

The simulator is suitable for repeatable frame-level component tests. It does not model arbitration, bit timing, physical ACK, retransmission, error frames, bus-off, hardware filters, controller FIFOs, interrupt latency or electrical faults. It is not evidence of physical CAN behavior or real-time performance.

The interface intentionally does not yet define callback threading, blocking receive, hardware filter configuration, transmit-queue saturation, bus-off recovery or platform-specific I/O exceptions. These will be refined when a concrete adapter is designed; avoid speculative API surface.

## Revisit triggers

Revisit this contract before implementing a physical adapter if the target requires distinct send queue/backpressure outcomes, timestamp clock-domain metadata, acceptance filters, error-state reporting, CAN FD bitrate switching or a different receive concurrency model.
