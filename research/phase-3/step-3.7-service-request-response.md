# Step 3.7 — Cyphal/CAN Service Request/Response

**Author:** Yuvraj Singh
**Status:** Implemented and locally verified on `implementation/step-3.7-service-request-response`; pending hosted review.
**Protocol baseline:** Cyphal Specification v1.0, revision 2025-05-16.

This report records implementation and local test evidence only. It does not claim full Cyphal conformance, physical CAN interoperability, hardware validation, real-time determinism, or external-node interoperability.

## Scope delivered

- Service request and response processing in the existing `CyphalMessageNode` polling path, plus `AutoCloseable` / idempotent `close()` shutdown cleanup. Message subscriptions and services therefore share one owner for `CanDriver.poll()`.
- Per `(server node-ID, service-ID)` outgoing request Transfer-ID counters (without leaking session slots on rejected/invalid calls), exact pending matching by `(server, service, Transfer-ID)`, modulo-32 wrap, collision protection, atomic cancellation, pre-submission timeout isolation, and deterministic polling-time timeout expiry.
- Service handler registration and unregistration; request validation, reassembly and CRC verification; bounded duplicate/order state for requests (purging unreleasable stale held entries as `serviceStaleRequests`); response Transfer-ID echo; deterministic no-response behavior for unknown services and handler failures.
- Reuse of existing `CyphalCanId` and `CanTransferCodec`; no second framing/CRC implementation and no DSDL serializer.
- Bounded outgoing service session counters, pending requests, message/service receive sessions (`maximumReceiveSessions` per session table), shared in-flight/buffered transfers with unified oldest-assembly eviction across messages and services, immediate cleanup of empty multi-frame response reassembly sessions, per-transfer frames, and payload bytes. Service-specific counters are exposed through `CyphalMessageNodeStatistics`, while `reorderedTransfers` remains message-only.
- Public immutable `ServiceRequest` and `ServiceResponse`, `ServiceCall` (exposing a read-only `Future<ServiceResponse>` view), and synchronous `ServiceHandler` contracts.

## API and behavior

Clients call `callService(serverNodeId, serviceId, priority, serializedRequest, timeoutNanos)`. The returned `ServiceCall` reports a local submission `Status`, Transfer-ID, frame count and accepted frame count, and exposes a `Future<ServiceResponse>`. Only complete acceptance of every frame yields `ACCEPTED`; partial submission consumes the Transfer-ID and removes pending state. `cancel()` retires local waiting but cannot recall transmitted frames.

Servers call `registerService(serviceId, handler)`. Handlers receive immutable request metadata/payload and return an already serialized response. The node echoes request Transfer-ID, sends to the request's client, and retains its priority. Unknown services, handler exceptions, null/oversized responses, and local send failures are counted and suppress response transmission. There is no application-defined wire error response in this step.

The application polls the same node used for pub/sub. Handlers and response-future completion occur synchronously on the polling thread. Reentrant `poll()` during callback dispatch returns `false`. The driver lifecycle remains caller-owned; `CyphalMessageNode.close()` is idempotent, does not close the driver, fails pending calls with `IllegalStateException`, clears receive/assembly buffers, makes subsequent `poll()` return `false`, and causes subsequent submission/registration calls to throw `IllegalStateException`.

## Protocol decisions

Cyphal Specification v1.0 §§4.1.1.4–4.1.1.7 and 4.2.1 define service unicast routing, source/destination roles, service-ID, priority, the per-session request counter, and response Transfer-ID echo. Section 4.1.4.2 requires a zero Transfer-ID timeout for responses because a nonzero value can reject valid out-of-order responses. The client consequently matches each response directly to its pending transaction and applies no message-sequence ordering to responses.

Server requests remain ordered/deduplicated per client/service receive session. An already-observed incomplete earlier request can hold a later completed request; bounded held state is released after predecessor completion or timeout. Requests arriving after the session timeout establish a new baseline. The request and response receive paths are intentionally different.

Priority is supplied by the client for the request. The server carries that priority onto its response as the implementation policy for this API; Cyphal/CAN response/request arbitration precedence at a common priority is defined by §4.2.1.1. This implementation does not model CAN arbitration in software.

See [ADR-016](../../design/decisions/ADR-016-service-request-response.md), the [service development guide](../../docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md), the [architecture overview](../../docs/architecture/overview.md), and the normative [Cyphal Specification v1.0](https://specification.opencyphal.org/Cyphal_Specification.pdf).

## Tests and verification evidence

Environment: Windows PowerShell; JDK `[17,)` enforced by `maven-enforcer-plugin` with `<maven.compiler.release>8</maven.compiler.release>`; Maven Wrapper `.\mvnw.cmd` using Maven `3.9.16`.

Commands run after final source and documentation changes:

```text
.\mvnw.cmd -Dtest=CyphalServiceRequestResponseTest test
.\mvnw.cmd '-Dtest=CyphalServiceRequestResponseTest,CyphalMessageNodeTest,CyphalCanIdTest,CanTransferCodecTest,InMemoryCanDriverTest,TransferIdCounterTest' test
.\mvnw.cmd verify
git diff --check
```

Results:

- Focused `CyphalServiceRequestResponseTest`: **22 tests run, 0 failures, 0 errors, 0 skipped**.
- Combined compatibility/regression suite (`CyphalServiceRequestResponseTest`, `CyphalMessageNodeTest`, `CyphalCanIdTest`, `CanTransferCodecTest`, `InMemoryCanDriverTest`, `TransferIdCounterTest`): **69 tests run, 0 failures, 0 errors, 0 skipped**.
- Full Maven `verify` (including `JavaCompatibilityTest` class-file major version 52 / Java 8 check, `CanFrameTest`, `Crc16CcittFalseTest`, compilation with `release 8`, and JAR packaging): **80 tests run, 0 failures, 0 errors, 0 skipped**.
- `git diff --check`: exit 0 with no whitespace errors.

The service tests cover single/multiframe classic and CAN FD request/response, request-ID allocation, wraparound (`0..31 -> 0 -> 1 -> 2`), and wrap collision, separate outgoing sessions without session-slot leaks on rejected calls, out-of-order responses, wrong server/service/TID/destination, unmatched responses, read-only `Future` view protection, message/service coexistence on both mock drivers and `InMemoryCanBus`/`InMemoryCanDriver`, partial send, closed driver, driver `RuntimeException` send cleanup, pre-submission timeout isolation, timeout boundary/expiry, cancellation and concurrent cancel/response/timeout races, request duplicate suppression (including multi-frame start), stale request suppression and stale held-transfer purge, unknown service, null/oversized/padded-oversized handler responses, handler failure isolation and recovery, request priority interleaving/order, partial assembly replacement and multi-request draining, reentrant poll, incomplete-transfer expiry, CRC/toggle rejection, multi-frame `maximumFramesPerTransfer=1` drops, unified message/service assembly eviction, immediate cleanup of multi-frame response sessions, concurrent request submission, pending/session capacity limits, and idempotent `node.close()` cleanup.

## Limitations and remaining verification

- Software-only deterministic drivers; no CAN controller, physical bus, or external node was used.
- No DSDL serialization/deserialization, application retry policy, generic RPC framework, asynchronous executor, or service error response schema.
- Handler execution blocks the polling caller; applications must avoid blocking handlers and should not wait synchronously for a response from inside a polling callback.
- Hosted CI and PR review have not yet run for this feature branch.
- Protocol interaction coverage is targeted rather than a formal conformance suite.

Step 3.7 is locally implemented and verified. Review and hosted CI remain necessary before integration.
