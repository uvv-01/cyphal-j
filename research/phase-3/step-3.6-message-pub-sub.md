# Step 3.6 — Message Publication and Subscription

## Objective

Provide the first application-facing message API over the completed Cyphal/CAN transfer codec, without introducing service calls or a physical CAN adapter.

## Current baseline

- `CanDriver` exposes non-blocking frame send and poll operations.
- `CanTransferCodec` encodes serialized payloads into CAN frames and decodes a complete ordered frame list.
- `CyphalCanId` constructs and parses message identifiers.
- `TransferIdCounter` provides Transfer-ID values.

This step must not silently assume that a frame poll is a complete transfer. A multi-frame receive path needs explicit state and bounded resource behavior.

## Proposed boundary

Implement a minimal message-only node/session layer that:
1. Accepts an already serialized payload, message subject-ID, source node-ID, priority, and transfer-ID policy for publication.
2. Constructs the message CAN identifier, frames the transfer, and sends frames through `CanDriver`.
3. Subscribes by subject-ID and dispatches only fully reassembled, CRC-valid message payloads.
4. Keeps DSDL serialization/deserialization outside the transport API.
5. Does not implement request/response services, dynamic DSDL, hardware-specific drivers, or reliability guarantees beyond the defined receive/session policy.

## Required design decisions before implementation

- **Transfer-ID ownership:** define whether the publisher allocates monotonically per subject or requires an explicit Transfer-ID; ensure no accidental sharing across subjects.
- **Receive assembly:** define state key, frame ordering, timeout, duplicate handling, and memory/frame limits. Reject malformed transfers without poisoning unrelated sessions.
- **Dispatch:** define listener registration/removal, callback execution/threading, and exception isolation.
- **Backpressure:** define what happens when the driver receive queue or application dispatch queue is full; do not silently drop without observable accounting.
- **Scope of message metadata:** expose source node-ID, subject-ID, priority, Transfer-ID, and payload, while keeping raw CAN frames internal unless a debugging API is separately justified.

## Acceptance criteria

- [ ] API and state ownership are documented and reviewed before implementation.
- [ ] Publisher tests verify identifier construction, Transfer-ID progression, framing, and driver send outcomes.
- [ ] Subscriber tests cover single-frame and multi-frame delivery, interleaved sessions, malformed frames, timeout, duplicate/stale Transfer-ID, and bounded resource behavior.
- [ ] Callback behavior and queue/backpressure semantics have deterministic tests.
- [ ] Hosted CI passes on supported JDKs and platforms.
- [ ] Diff review and merge into `main`.

## Non-claims

Passing unit tests does not establish complete Cyphal conformance, interoperability with another implementation, real-time determinism, or hardware validation. Those require separate evidence.
