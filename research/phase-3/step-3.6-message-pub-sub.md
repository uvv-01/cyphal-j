# Step 3.6 — Message Publication and Subscription

## Status

**Integrated into `main` through PR #21. The equal-timestamp receive-ordering correction was integrated through follow-up PR #22; hosted CI for the follow-up passed.** The original implementation checks and the later follow-up checks are recorded separately in their PR histories. This record does not claim full Cyphal conformance or external interoperability.

## Objective and scope

Provide the first application-facing message API over the Cyphal/CAN v1.0 transfer codec and frame driver. The API accepts serialized bytes. DSDL serialization, services, hardware-specific drivers, and later protocol features remain outside scope.

## Design decisions

- `CyphalMessageNode` owns outgoing Transfer-ID counters, one per subject-ID. Counters start at zero and advance modulo 32. A valid publication attempt consumes its ID even if local frame submission fails; gaps are allowed so partially accepted transfers are not retried under a reused ID.
- `MessagePublishResult` describes local driver acceptance only. It never implies remote delivery.
- Receive session identity is `(source node-ID, subject-ID)`. Incomplete transfer slots are additionally keyed by priority so separate CAN priorities can be interleaved. Each individual transfer must keep the exact CAN-ID and format, TID, ordering, toggle sequence, and valid CRC.
- The receiver orders transfers per `(source node-ID, subject-ID)` session using the Cyphal modulo-32 Transfer-ID sequence. When a later TID completes while a lower forward TID is already assembling or buffered in that session, it is retained until the earlier transfer completes or its incomplete-transfer timeout expires. A gap with no observed earlier assembly is accepted as packet loss; a later-arriving TID behind the accepted value is stale. Forward distance uses modulo-32 arithmetic, with the half-range (16) treated as ambiguous/stale. After more than the configured transfer-ID timeout between accepted transfers, the next transfer establishes a new baseline regardless of TID. Repeated current or buffered TIDs are suppressed. Buffered completions share the bounded global receive-transfer capacity with incomplete assemblies.
- Anonymous messages are supported only as single-frame messages; they do not have per-source receive deduplication state.
- Callbacks execute synchronously on the poll caller after internal state locks are released. Runtime callback exceptions are isolated and counted. Closing a listener applies to future dispatch snapshots. The publisher serializes calls into the generic driver so driver thread safety is not assumed.
- Receive memory is bounded. Defaults: 128 sessions, 128 in-flight assemblies, 256 frames per transfer, 16,384 reassembled payload bytes (including transport padding), a 2-second Transfer-ID timeout, and a 2-second maximum incomplete-transfer age. At limits, least-recent session or oldest incomplete transfer is evicted, with counters exposed to the caller.
- The driver remains caller-owned. Its queue behavior and local `CanSendResult` semantics are preserved. There is no application dispatch queue.

## Implementation

- `CyphalMessageNode` composes the existing `CyphalCanId`, `CanTransferCodec`, `TransferIdCounter`, and `CanDriver` APIs.
- `CyphalMessage` exposes subject, source (or `-1` for anonymous), priority, Transfer-ID, receive timestamp, anonymous status, and a defensive payload copy.
- `CyphalMessageNodeLimits` makes timeout and resource limits explicit and injectable.
- `CyphalMessageNodeStatistics` exposes malformed, duplicate, stale, reordered, timeout, eviction, resource-limit, callback-failure, ignored-frame, dispatch, and current-state counters, including currently buffered completions.
- `MessagePublishResult` reports the number of frames accepted and any local failure.

## Tests

Deterministic tests use an in-memory test driver and an injected clock. They cover metadata and Transfer-ID behavior, partial/closed driver failures, CAN FD padding bounds, single/multi-frame delivery, multiple subjects, interleaved sessions and priorities, later-priority completion before an earlier transfer, release after incomplete-transfer timeout, independent source sessions, malformed ordering and CRC, duplicate suppression and timeout recovery, missing-ID gaps, modulo-32 wraparound and stale suppression, late frames after timeout, bounded resource eviction, callback exceptions/threading, listener removal, anonymous single-frame delivery, and defensive payload copying. Existing codec and driver tests remain in the suite.

## Transfer ordering review correction

Cyphal Specification v1.0 §4.1.4 defines the transfer reception timestamp as the earliest frame timestamp, requires received transfers to form an ordered sequence, and defines the Transfer-ID timeout as allowing a new transfer after a sufficiently long separation regardless of its ID. Sections 4.2.1.1 and 4.2.2 explain that priority participates in CAN arbitration while all frames in one transfer retain the same CAN-ID; different-priority transfers in one message session can therefore be interleaved. Transfer-IDs are cyclic modulo 32 (§4.1.1.7 and §4.2 table 4.1), so numeric sorting is invalid.

The correction retains a successfully reassembled later transfer only when the same session has an observed earlier forward TID assembly/pending transfer. It dispatches contiguous modulo successors after the preceding transfer completes. If the preceding assembly expires, the incomplete-transfer timeout removes that blocker and releases the next held transfer, preserving progress without indefinite buffering. A gap with no observed earlier assembly is treated as loss and accepted immediately; a subsequently arriving backward TID is discarded as stale. The cyclic comparison uses a half-range window: deltas 1–15 are forward; 16–31 are treated as behind/ambiguous until timeout recovery resets the baseline. This is an explicit bounded ordering policy, not a claim that the specification mandates this exact algorithm.

The current libcanard source provides concurrent receive slots per priority and documents priority preemption in its receive state machine. Its transmit API also cautions that bus-observed ordering is only guaranteed when later messages are not assigned higher priority. That confirms the need for deterministic receive-side treatment of observed in-flight predecessors, but does not prescribe this Java API's reorder policy. A PyCyphal source/API search did not yield an ordering algorithm relied upon for this correction; the policy here is derived from the v1.0 requirements and the bounded CAN receive-session model. References: [Cyphal Specification v1.0](https://specification.opencyphal.org/Cyphal_Specification.pdf), [OpenCyphal libcanard source](https://github.com/OpenCyphal/libcanard/blob/master/libcanard/canard.c), and [OpenCyphal discussion of receive timeout edge cases](https://forum.opencyphal.org/t/amendment-to-the-transfer-reception-state-machine-implementations/1870).

## Verification

Run in the isolated branch checkout on 2026-12-02. Environment: Windows 11 (10.0.26300.0), Maven Wrapper 3.9.16, Oracle JDK/Javac 26.0.2; the project compiler target is Java release 8.

- `javac --release 8 -d <temporary-output> src\main\java\io\github\cyphalj\transport\can\*.java` — passed before the final receive-state refinements; the final Maven build below recompiled all production sources with `<release>8</release>`.
- `.\mvnw.cmd -q -Dtest=CyphalMessageNodeTest test` — passed after the ordering correction, 19 tests, 0 failures, 0 errors.
- `.\mvnw.cmd verify` — passed after the ordering correction: 57 tests, 0 failures, 0 errors, 0 skipped; Maven enforcer, production/test compilation at Java release 8, and JAR packaging succeeded.
- The first full test run executed 50 tests and had two failures in test expectations; those were corrected (fake driver failure enum and interleaved completion order). One initial `verify` attempt was blocked by sandbox access to the Maven cache and succeeded on retry with network/cache access. The Maven Wrapper initially could not fetch its pinned distribution due DNS; the subsequent network-enabled run succeeded. GitHub Actions on head `a2edcc388a03aa4b92c31519703bd779cf836856` completed successfully: Maven Wrapper (Windows), Verify (JDK 17), Verify (JDK 21), and DSDL generator reproducibility on Windows and Ubuntu.

Build evidence is local only. No hardware, external-node interoperability, performance, or complete conformance test has been performed.

## Normative references

- Cyphal Specification v1.0 (2025-05-16), sections 4.1.1.7 and 4.1.4 (per-session cyclic TID allocation; receive uniqueness and timeout): <https://specification.opencyphal.org/Cyphal_Specification.pdf>
- Cyphal Specification v1.0, section 4.2.2 (CAN tail, segmentation, ordered frame transmission, and CRC): <https://specification.opencyphal.org/Cyphal_Specification.pdf>
- Existing implementation notes: [CAN driver](../../docs/development/CAN-DRIVER.md), [CAN identifiers](../../docs/development/CYPHAL-CAN-IDENTIFIERS.md), [CRC and Transfer-ID](../../docs/development/CYPHAL-CAN-CRC-TRANSFER-ID.md), and [transfer framing](../../docs/development/CYPHAL-CAN-TRANSFER-FRAMING.md).

## Remaining verification

- [x] Review the final complete local diff.
- [x] Run the full repository suite after final edits; 57 tests passed.
- [x] Hosted CI checks passed on head `a2edcc388a03aa4b92c31519703bd779cf836856`.
- [ ] Integrate the reviewed change through the project workflow. Do not merge this step directly to `main` without review.
