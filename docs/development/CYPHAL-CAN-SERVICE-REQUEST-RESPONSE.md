# Cyphal/CAN Service Request/Response

This guide describes the Cyphal/CAN v1.0 unicast service request/response API in `CyphalMessageNode` (assigned node-ID endpoints only; `CyphalMessageNode.anonymous(...)` endpoints reject `callService` and `registerService` with `IllegalStateException`). The normative baseline is [Cyphal Specification v1.0, revision 2025-05-16](https://specification.opencyphal.org/Cyphal_Specification.pdf), especially §§4.1.1.4–4.1.1.7, 4.1.4, and 4.2.1.

## One node owns polling

Create one `CyphalMessageNode` for a driver and use that object for both messages and services. It owns the single polling loop. Do not create separate message and service nodes that both poll the same driver. The driver lifecycle remains caller-owned: open and close it outside the node.

`CyphalMessageNode` implements `AutoCloseable`. Its `close()` method is idempotent and does **not** close the underlying `CanDriver`. Closing the node fails all pending `ServiceCall` futures with `IllegalStateException`, clears pending calls, incomplete receive assemblies, and held transfers (resetting `inFlightTransfers` and `bufferedTransfers` to zero), causes subsequent `poll()` calls to return `false`, and causes subsequent calls that submit or register work (`publishMessage`, `callService`, `registerService`, `subscribe`) to throw `IllegalStateException`. Existing subscription/handler registration objects remain safe to close idempotently.

```java
CyphalMessageNode node = new CyphalMessageNode(driver, localNodeId, CanFrame.Format.CLASSIC);
node.registerService(42, request -> {
    byte[] requestBytes = request.getPayload();
    return handleRequest(requestBytes); // return serialized response bytes
});

ServiceCall call = node.callService(serverNodeId, 42, 3, serializedRequest, timeoutNanos);
if (call.isFullyAcceptedByDriver()) {
    // CyphalMessageNode has no background thread; poll the same node until the future completes or times out.
    while (!call.getResponse().isDone()) {
        if (node.pollAvailable() == 0) {
            Thread.sleep(1); // or yield/wait in your application event loop
        }
    }
    ServiceResponse response = call.getResponse().get(); // throws ExecutionException(TimeoutException) on expiry
}
```

`ServiceCall.getStatus()` reports local submission: `ACCEPTED`, `DRIVER_CLOSED`, `UNSUPPORTED_FRAME`, `CAPACITY_EXHAUSTED`, or `TRANSFER_ID_IN_USE`. A fully accepted request means every frame was accepted by the local driver; it does not prove remote receipt. Partial submissions consume their Transfer-ID and remove local pending state because retrying under the same ID could collide with a partially observed transfer.

The response is exposed as a read-only Java `Future<ServiceResponse>` (`Future.cancel(...)` always returns `false`; `CompletableFuture`/`CompletionStage` mutation methods are not exposed). Polling processes response timeout cleanup, including empty polls. A pending call's timeout starts only after all request frames are accepted by the local driver so concurrent polling cannot spuriously expire a call mid-submission. The configured timeout is measured from submission using the node's monotonic clock. An arriving response at the exact timeout boundary is accepted; expiry occurs only after the configured duration has elapsed. Call `ServiceCall.cancel()` to cancel local waiting and release pending capacity atomically; this cannot retract transmitted frames.

## Server handlers

`registerService(serviceId, handler)` returns an `AutoCloseable` registration. A duplicate registration for the same service is rejected. Closing the registration prevents future handler selection; an already-selected callback may finish.

Handlers run synchronously on the polling thread. They receive an immutable `ServiceRequest` and return serialized response bytes. The response uses the request's service-ID, client destination, priority, and Transfer-ID. A thrown exception, null response, or response exceeding the configured bound is counted and suppresses the response. Unknown service requests (single-frame or multi-frame for unregistered service IDs) and unmatched responses (with no matching entry in `pendingCalls`) are validated for protocol framing and counted without allocating or evicting persistent `serviceRxSessions`, preserving duplicate suppression for registered services. Closing a `ServiceSubscription` also clears its request RX session state.

Keep handlers short and non-blocking. Reentrant `poll()` from a service handler or message callback returns `false`. Exceptions thrown by a handler are isolated from the receive loop. Futures complete on the polling thread; dependent actions attached to the future may therefore execute synchronously during polling.

## Transfer identity and matching

CAN service identifiers include priority, service-ID, request/response role, destination, and source. Requests are client-to-server; responses are server-to-client. Outgoing request Transfer-ID counters are independent per `(server node-ID, service-ID)` and cyclic modulo 32. The response copies the request Transfer-ID; it does not allocate from another counter.

The client matches a response only against `(server node-ID, service-ID, Transfer-ID)`. Multiple requests may be outstanding. Reuse of a Transfer-ID while an equivalent request remains pending is rejected. Responses may arrive out of order. Per Cyphal Specification v1.0 §4.1.4.2, the response Transfer-ID timeout is zero; the implementation uses exact pending matching and retires a request after its first matching response. Late, duplicate, wrong-server, wrong-service, and unmatched responses do not complete another request.

The server applies sequence ordering and duplicate suppression to request sessions keyed by client and service. It can hold a completed later request while an earlier observed request assembly remains incomplete; that held state is released when the earlier transfer completes or expires, and any unreleasable stale held entries are purged as `serviceStaleRequests`. A sufficiently long transfer-ID timeout permits a new baseline. Multi-frame service responses use temporary reassembly slots that are removed immediately upon completion, failure, timeout, or eviction rather than leaving idle response sessions.

## Limits and counters

`CyphalMessageNodeLimits` bounds outgoing service TX sessions (`maximumServiceSessions`, default 128; idle sessions with zero pending calls are automatically pruned past `transferIdTimeoutNanos` so endpoint churn does not permanently exhaust capacity), outgoing message TX sessions (`maximumMessageTxSessions`), pending requests (`maximumPendingServiceRequests`), message and service receive sessions (`maximumReceiveSessions` per session table), shared in-flight plus buffered transfers (`maximumInFlightTransfers`), frames per transfer, and logical payload bytes (tolerating legal zero-valued CAN FD DLC padding while dropping non-zero excess). Validation or pending-capacity rejection on an unused outgoing service target does not consume a `maximumServiceSessions` slot. Capacity exhaustion is visible in call status or node statistics; the implementation does not create unbounded queues.

`CyphalMessageNodeStatistics` includes service request/response counts, unknown requests, duplicate requests, stale requests (`getServiceStaleRequests()`), unmatched responses, timed-out calls, handler failures, send failures, malformed service frames, and pending request count. `getReorderedTransfers()` remains message-only; held service requests are visible through `getBufferedTransfers()` and stale purged service requests through `getServiceStaleRequests()`. Resource drops, evictions, and incomplete-transfer timeouts use the shared node counters.

## Scope limits

This API does not provide DSDL serialization, a generic RPC framework, background threads, application-level retries, server-side response caching, or physical CAN access. Handler failure and unknown services have no wire-level error response in the current implementation. Verified across deterministic JVM unit tests and bidirectional `vcan0` Classic CAN and CAN FD interoperability suites against pinned `libcanard v4.0.0`. Physical CAN hardware, embedded targets, and real-time WCET remain deferred.

See [ADR-016](../../design/decisions/ADR-016-service-request-response.md) and the [Step 3.7 report](../../research/phase-3/step-3.7-service-request-response.md).
