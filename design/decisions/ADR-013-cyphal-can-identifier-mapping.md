# ADR-013: Cyphal/CAN v1.0 Identifier Mapping

- Status: Accepted
- Date: 2026-12-02
- Scope: Step 3.3

## Context

Step 3.2 established a transport-neutral CAN frame and driver boundary. The next layer maps Cyphal v1.0 message and service session specifiers to the extended 29-bit CAN identifier without mixing in transfer payload framing.

## Decision

Implement the v1.0 message and service identifier layouts in an immutable CyphalCanId value type. Keep it independent of concrete CAN drivers and transfer-engine state. Provide message/service factories, integer encoding, raw identifier decoding, and a frame decoder that rejects standard 11-bit frames.

Enforce field ranges at construction. Transmit message reserved bits 22 and 21 as one. On receive, ignore those two bits. Reject nonzero message reserved bits 23 and 7, and nonzero service reserved bit 23. Preserve an anonymous message pseudo-ID as the seven-bit source field; pseudo-ID selection is outside this component.

## Consequences

The mapping can be tested independently from the driver and transfer engine. The value type does not validate the entire transfer, node allocation policy, anonymous transfer restrictions, or pseudo-ID generation. Independent interoperability testing remains required before claiming full transport conformance.
