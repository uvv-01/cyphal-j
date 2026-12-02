# Step 3.6 — Message Publication and Subscription

## Status

**Implementation verified locally in the isolated `implementation/step-3.6-message-pub-sub` checkout. Hosted CI, final integration, and merge have not been verified.** This record does not claim full Cyphal conformance or external interoperability.

## Objective and scope

Provide the first application-facing message API over the Cyphal/CAN v1.0 transfer codec and frame driver. The API accepts serialized bytes. DSDL serialization, services, hardware-specific drivers, and later protocol features remain outside scope.

## Design decisions

- `CyphalMessageNode` owns outgoing Transfer-ID counters, one per subject-ID. Counters start at zero and advance modulo 32. A valid publication attempt consumes its ID even if local frame submission fails; gaps are allowed so partially accepted transfers are not retried under a reused ID.
- `MessagePublishResult` describes local driver acceptance only. It never implies remote delivery.
- Receive session identity is `(source node-ID, subject-ID)`. Incomplete transfer slots are additionally keyed by priority so separate CAN priorities can be interleaved. Each individual transfer must keep the exact CAN-ID and format, TID, ordering, toggle sequence, and valid CRC.
- The receiver keeps the most recently accepted TID and timestamp per bounded session. Repeating that TID within the configured timeout is suppressed, independent of priority. A transfer after more than the timeout without another successfully received transfer is accepted irrespective of TID. A different TID is accepted, including gaps and modulo-32 wraparound; no ungrounded modulo-distance stale rule is invented. A continuation without an active assembly is discarded.
- Anonymous messages are supported only as single-frame messages; they do not have per-source receive deduplication state.
- Callbacks execute synchronously on the poll caller after internal state locks are released. Runtime callback exceptions are isolated and counted. Closing a listener applies to future dispatch snapshots. The publisher serializes calls into the generic driver so driver thread safety is not assumed.
- Receive memory is bounded. Defaults: 128 sessions, 128 in-flight assemblies, 256 frames per transfer, 16,384 reassembled payload bytes (including transport padding), a 2-second Transfer-ID timeout, and a 2-second maximum incomplete-transfer age. At limits, least-recent session or oldest incomplete transfer is evicted, with counters exposed to the caller.
- The driver remains caller-owned. Its queue behavior and local `CanSendResult` semantics are preserved. There is no application dispatch queue.

## Implementation

- `CyphalMessageNode` composes the existing `CyphalCanId`, `CanTransferCodec`, `TransferIdCounter`, and `CanDriver` APIs.
- `CyphalMessage` exposes subject, source (or `-1` for anonymous), priority, Transfer-ID, receive timestamp, anonymous status, and a defensive payload copy.
- `CyphalMessageNodeLimits` makes timeout and resource limits explicit and injectable.
- `CyphalMessageNodeStatistics` exposes malformed, duplicate, timeout, eviction, resource-limit, callback-failure, ignored-frame, dispatch, and current-state counters.
- `MessagePublishResult` reports the number of frames accepted and any local failure.

## Tests

Deterministic tests use an in-memory test driver and an injected clock. They cover metadata and Transfer-ID behavior, partial/closed driver failures, CAN FD padding bounds, single/multi-frame delivery, multiple subjects, interleaved sessions and priorities, malformed ordering and CRC, duplicate suppression and timeout recovery, gaps in Transfer-IDs, late frames after timeout, bounded resource eviction, callback exceptions/threading, listener removal, anonymous single-frame delivery, and defensive payload copying. Existing codec and driver tests remain in the suite.

## Verification

Run in the isolated branch checkout on 2026-12-02. Environment: Windows 11 (10.0.26300.0), Maven Wrapper 3.9.16, Oracle JDK/Javac 26.0.2; the project compiler target is Java release 8.

- `javac --release 8 -d <temporary-output> src\main\java\io\github\cyphalj\transport\can\*.java` — passed before the final receive-state refinements; the final Maven build below recompiled all production sources with `<release>8</release>`.
- `.\mvnw.cmd -q -Dtest=CyphalMessageNodeTest test` — passed, 15 tests, 0 failures, 0 errors.
- `.\mvnw.cmd verify` — passed: 53 tests, 0 failures, 0 errors, 0 skipped; Maven enforcer, production/test compilation at Java release 8, and JAR packaging succeeded.
- The first full test run executed 50 tests and had two failures in test expectations; those were corrected (fake driver failure enum and interleaved completion order). One initial `verify` attempt was blocked by sandbox access to the Maven cache and succeeded on retry with network/cache access. The Maven Wrapper initially could not fetch its pinned distribution due DNS; the subsequent network-enabled run succeeded. Hosted CI was not run.

Build evidence is local only. No hardware, external-node interoperability, performance, or complete conformance test has been performed.

## Normative references

- Cyphal Specification v1.0 (2025-05-16), sections 4.1.1.7 and 4.1.4 (per-session cyclic TID allocation; receive uniqueness and timeout): <https://specification.opencyphal.org/Cyphal_Specification.pdf>
- Cyphal Specification v1.0, section 4.2.2 (CAN tail, segmentation, ordered frame transmission, and CRC): <https://specification.opencyphal.org/Cyphal_Specification.pdf>
- Existing implementation notes: [CAN driver](../../docs/development/CAN-DRIVER.md), [CAN identifiers](../../docs/development/CYPHAL-CAN-IDENTIFIERS.md), [CRC and Transfer-ID](../../docs/development/CYPHAL-CAN-CRC-TRANSFER-ID.md), and [transfer framing](../../docs/development/CYPHAL-CAN-TRANSFER-FRAMING.md).

## Remaining verification

- [x] Review the final complete local diff.
- [x] Run the full repository suite after final edits; 53 tests passed.
- [ ] Hosted CI checks.
- [ ] Integrate the reviewed change through the project workflow. Do not merge this step directly to `main` without review.
