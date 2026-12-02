# Step 3.5 — Cyphal/CAN Transfer Framing and Segmentation/Reassembly

## Objective

Implement deterministic single-/multi-frame Cyphal/CAN v1.0 encoding and complete ordered-frame decoding.

## Normative references

Cyphal Specification v1.0 (2025-05-16), section 4.2.2:
- 4.2.2.1 / Table 4.4: tail byte.
- 4.2.2.2: toggle bit.
- 4.2.2.3: MTU, segmentation, and padding.
- 4.2.2.4: multi-frame CRC.
- 4.2.3: reference examples.

## Implementation

- `CanTransferCodec.encode`: validates the 29-bit ID and Transfer-ID, creates single-frame or multi-frame transfers, inserts tail bytes, applies CRC and chooses legal CAN FD final-frame padding.
- `CanTransferCodec.decode`: validates frame identity/format, SOT/EOT/toggle/Transfer-ID sequence, non-final MTU utilization, and multi-frame CRC.
- Immutable `Transfer` result; decoded payload excludes CRC but retains transport padding.

## Tests

- Normative Heartbeat frame bytes.
- Empty single-frame payload.
- Classic CAN multi-frame segmentation/reassembly.
- CAN FD legal lengths and round-trip.
- CRC corruption rejection.
- Invalid ordering/mismatched frames.
- Standard-ID and Transfer-ID input rejection.

## Scope exclusions

No asynchronous receive state, interleaving, timeout/deduplication, queue/resource policies, DSDL serialization, message/service dispatch, or physical CAN integration.

## Acceptance

- [x] Normative requirements reviewed.
- [x] Implementation and tests added.
- [ ] Hosted CI passes.
- [ ] Diff review and merge into main.
