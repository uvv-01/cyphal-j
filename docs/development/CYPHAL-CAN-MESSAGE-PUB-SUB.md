# Cyphal/CAN Message Publication and Subscription

## Scope

`CyphalMessageNode` provides the shared Cyphal/CAN v1.0 message and unicast service endpoint over an injected `CanDriver` (supporting both Classic CAN 8B MTU and CAN FD 64B MTU). Callers pass an already serialized payload; build-time DSDL classes remain separate. Physical hardware drivers, reliability guarantees, and protocol versions beyond v1.0 are outside this transport engine.

## Publication

`publishMessage(subjectId, priority, payload)` (on node-ID-assigned endpoints in `[0, 127]`) builds a message CAN-ID, validates `maximumTransferPayloadBytes` and frame count via `CanTransferCodec.frameCount`, encodes single- or multi-frame transfers, and submits frames under transmit locking. Anonymous single-frame broadcast is exposed via `CyphalMessageNode.anonymous(...)` and `publishAnonymousMessage(...)` (single-frame only: `<= 7` B Classic CAN / `<= 63` B CAN FD, Transfer-ID `0`, auto-derived or explicit pseudo-ID).

The caller opens and closes the driver; the node does not own its lifecycle. The node owns one `TransferIdCounter` per subject-ID. Each starts at zero and advances modulo 32. A counter value is reserved when a valid transfer is about to be sent, including when the driver accepts only some frames or rejects the first frame. This allows gaps after local failures and avoids reusing an ID when some transfer frames may already have entered the driver queue. Invalid API arguments and transfers exceeding the configured frame bound fail before consuming an ID.

`MessagePublishResult.isFullyAcceptedByDriver()` means the local driver accepted every frame. It does not report remote delivery, bus transmission completion, acknowledgement, or subscriber dispatch. A partial result reports the number of frames accepted and the first `CanSendResult` failure. The publisher reserves Transfer-IDs under a per-subject lock and serializes `CanDriver.send` calls under one transmission lock, so it does not require concurrent-send support from a driver. Transfers for the same subject cannot interleave their frame submissions.

## Receive sessions and ordering

The receiver polls one frame at a time. A message session is keyed by `(source node-ID, subject-ID)`. Within a session, one incomplete assembly per priority is allowed so CAN priority arbitration can interleave transfers that have different CAN identifiers. Every frame in an individual multi-frame transfer must retain the original CAN identifier and format, Transfer-ID, and expected alternating toggle bit. Non-final frames must fill the transport MTU. Complete transfers are validated by `CanTransferCodec`, including the multi-frame CRC, before callbacks run.

The receiver dispatches successful transfers in the modulo-32 Transfer-ID sequence. If a later transfer completes while an earlier Transfer-ID assembly is already in progress for that session, the completed transfer is held until the earlier assembly completes or expires. A missing transfer with no observed in-flight assembly is treated as a gap: a forward Transfer-ID is accepted and the gap is not buffered indefinitely. A later-arriving ID behind the accepted ID is suppressed as stale. Forward cyclic distance is computed as `(candidate - previous) & 31`; distances 1 through 15 are forward, while 16 through 31 are treated as stale within `transferIdTimeoutNanos`. This half-modulo rule is an intentional Cyphal/CAN v1.0 implementation policy supporting bounded concurrent multi-priority reassembly and total ordering (`§4.1.4`), rather than mirroring `libcanard v4.0.0`'s single-interface `rxComputeTransferIDDifference(expected, rx) > 1` rule or `PyCyphal v1.27.1`'s `compute_transfer_id_forward_distance(rx, expected) > 1` rule (both of which accept any non-previous TID within timeout on a single interface). Trade-off: on high-rate lossy buses that drop 16 to 31 consecutive transfers within one timeout period, `CyphalMessageNode` will treat those later transfers as stale until `transferIdTimeoutNanos` expires (or the sequence wraps into `1..15`); applications exposed to extreme burst loss can tune `transferIdTimeoutNanos` via `CyphalMessageNodeLimits.builder()`. After more than the configured transfer-ID timeout since the last accepted transfer, the next transfer establishes a new baseline regardless of its ID. Duplicate IDs are suppressed, including IDs already held in the bounded reorder buffer. Stray/malformed continuation frames (wrong CAN ID, format, Transfer-ID, or toggle) are rejected and counted without destroying active healthy multi-frame reassemblies; late continuation frames without a live assembly are discarded. Anonymous messages are accepted only as valid single-frame transfers and do not use receive-session deduplication.

### Self-source message loopback policy

Cyphal/CAN v1.0 (`§4.1.1.4`, `§4.1.4`) does not forbid receiving broadcast messages whose `source_node_id` equals the local node-ID (unlike unicast service transfers, where `§4.1.1.5` prohibits `src == dst` and `CyphalMessageNode` rejects self-source service frames). Matching `libcanard v4.0.0`, `CyphalMessageNode.acceptFrame()` does not filter non-anonymous messages by `localNodeId`; suppressing self-loopback is an explicit CAN driver/interface responsibility (`InMemoryCanBus(..., loopback = false)`, SocketCAN `CAN_RAW_RECV_OWN_MSGS = 0`).

Completed transfers held for ordering count against the same global receive-transfer limit as incomplete assemblies. They are released when preceding transfers complete, or when the incomplete-transfer timeout removes a blocking assembly. `poll()` also processes expiration when no frame is available, so a buffered transfer can be dispatched from the polling thread after timeout without a wall-clock sleep. `CyphalMessageNodeStatistics` reports cumulative reorder and stale-transfer counts plus the current buffered-transfer count.

The default transfer-ID timeout is 2 seconds, in line with the recommended Cyphal timeout. It and all state bounds are configurable through `CyphalMessageNodeLimits`.

## Bounds and cleanup

Default receive bounds are:

- 128 receive sessions (keyed by source and subject) and bounded `maximumMessageTxSessions` (default 128, idle entries pruned past `transferIdTimeoutNanos`; active `< timeout` TX overflow throws `IllegalStateException` instead of silently resetting Transfer-IDs);
- 128 total in-flight transfers, across all sessions and priorities;
- 256 frames per transfer;
- 16,384 logical payload bytes per transfer (`validateRxPayload` enforces logical bounds while permitting conforming CAN FD trailing zero padding up to `CanTransferCodec.maximumEncodedPayloadLength` and rejecting non-zero excess bytes);
- 2 seconds maximum age from the first frame for an incomplete transfer.

Expired incomplete transfers are removed on the next poll, including an empty poll. Completed transfer deduplication state is discarded once its timeout has elapsed. If a new session arrives at the session cap, the least recently touched session is evicted. If a new assembly arrives at the in-flight cap, the oldest incomplete assembly is evicted. The counters in `CyphalMessageNodeStatistics` make malformed frames, duplicates, stale/reordered transfers, timeouts, evictions, resource drops, callback failures, and ignored frames observable. A bounded `CanDriver` may independently drop queued receive frames according to that driver's documented policy; this API does not alter or conceal driver queue semantics.

## Dispatch and backpressure

Callbacks run synchronously on the thread calling `poll()` or `pollAvailable()`, after receive-state locks are released. Polling is serialized so concurrent poll callers cannot reorder frames before reassembly. A reentrant `poll()` made from a callback returns `false`; the active callback batch completes before more frames are consumed. Listener exceptions of type `RuntimeException` are isolated, counted, and do not prevent remaining listeners from receiving the transfer. Closing a `Subscription` removes it for subsequent transfers; a callback snapshot already made for the current transfer may still run once. The receiver has no application dispatch queue: callbacks apply backpressure to the caller's polling loop. Use `poll()` for bounded one-frame work; `pollAvailable()` drains until the driver queue is empty.

## Verification boundaries

The implementation is verified with deterministic in-memory unit/stress tests (`CyphalMessageNodeTest`, `CyphalNormativeAndStressTest`, `IndependentSpecVectorConformanceTest`) and Linux `vcan0` interoperability suites against pinned OpenCyphal `libcanard v4.0.0` and `PyCyphal v1.27.1`. These checks do not establish physical CAN controller/bus behavior, embedded JVM execution, or real-time hardware WCET.

## References

- [Cyphal Specification v1.0, sections 4.1.1.7 and 4.1.4](https://specification.opencyphal.org/Cyphal_Specification.pdf) — cyclic Transfer-ID counters, receive-session uniqueness, and timeout behavior.
- [Cyphal Specification v1.0, section 4.2.2](https://specification.opencyphal.org/Cyphal_Specification.pdf) — CAN framing, ordered frame transmission, and CRC.
- [Existing driver contract](CAN-DRIVER.md), [CAN identifiers](CYPHAL-CAN-IDENTIFIERS.md), [CRC and Transfer-ID](CYPHAL-CAN-CRC-TRANSFER-ID.md), and [transfer framing](CYPHAL-CAN-TRANSFER-FRAMING.md).
