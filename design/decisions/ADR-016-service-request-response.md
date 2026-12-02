# ADR-016: Service Request/Response on the Shared CAN Node

- **Status:** Accepted for Step 3.7 implementation; subject to review
- **Date:** 2026-12-02
- **Decision owner:** Yuvraj Singh

## Context

Step 3.6 introduced `CyphalMessageNode`, which owns a driver polling loop, message receive state, and synchronous polling-thread callbacks. Service request/response must use the same driver without a second endpoint competing for its frames. Cyphal/CAN v1.0 distinguishes service request and response CAN-ID roles, uses unicast routing, and requires a response to echo the request Transfer-ID. Service responses may be returned out of request order, so their Transfer-ID timeout is zero (§4.1.4.2).

## Decision

Add the service client and server API to the existing `CyphalMessageNode` and classify message and service frames in its single poll path. Reuse `CyphalCanId` and `CanTransferCodec`; do not create a second CAN framing implementation.

Outgoing request counters are independent per `(server node-ID, service-ID)`. A client pending entry is keyed by `(server node-ID, service-ID, Transfer-ID)` and remains unique until response, timeout, or cancellation. The request is considered locally submitted only when all frames are accepted by the driver. A partial submission consumes its Transfer-ID and retires its pending entry.

Server request receive state is keyed by client/service. Requests use ordered transfer reception, duplicate suppression, and the configured Transfer-ID timeout; bounded held transfers wait for an earlier observed incomplete assembly. Service responses bypass this ordering state and match the exact outstanding transaction, which allows valid out-of-order responses.

Handlers and response completion run synchronously on the polling thread. Handler exceptions, invalid handler responses, and unknown services are counted and suppress transmission; this milestone does not define an application-level error-response encoding. Reentrant polling is suppressed.

`CyphalMessageNode` implements `AutoCloseable` with an idempotent `close()` lifecycle while leaving the caller-owned `CanDriver` open/closed by the caller. Closing the node fails all pending service calls with `IllegalStateException`, clears pending calls and incomplete/held receive state (releasing `inFlightTransfers` and `bufferedTransfers`), makes subsequent `poll()` calls return `false`, and causes subsequent submission/registration calls (`publishMessage`, `callService`, `registerService`, `subscribe`) to throw `IllegalStateException`.

Resource limits bound outgoing service sessions, pending calls, message and service receive sessions (`maximumReceiveSessions` per table, reported together by `getActiveReceiveSessions()`), shared in-flight/buffered transfers (with unified oldest-assembly eviction across messages and services), frames per transfer, and payload bytes. `reorderedTransfers` remains message-only in this step; service-held and service-stale transfers are tracked via `bufferedTransfers` and `serviceStaleRequests`.

## Consequences

- Existing message APIs remain available and share the receive loop with services.
- No executor or extra thread is introduced.
- Applications must poll the node to receive responses and expire pending calls.
- Service payloads remain opaque serialized bytes; DSDL processing is out of scope.
- This is an initial implementation, not evidence of full Cyphal conformance or physical interoperability.

## References

- [Cyphal Specification v1.0, 2025-05-16](https://specification.opencyphal.org/Cyphal_Specification.pdf), §§4.1.1.4–4.1.1.7, 4.1.4.2, 4.2.1.
- [Service request/response guide](../../docs/development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md).
- [Step 3.7 implementation report](../../research/phase-3/step-3.7-service-request-response.md).
