# Cyphal/CAN v1.0 Identifier Encoding

## Normative basis

Cyphal Specification v1.0 (2025-05-16), section 4.2.1, tables 4.2 and 4.3, and section 4.2.1.2. Normative source: https://specification.opencyphal.org/Cyphal_Specification.pdf.

Cyphal/CAN uses an extended 29-bit CAN identifier. This component maps identifier fields only; it does not implement transfer payload metadata such as Transfer-ID, tail byte, CRC, segmentation, or filtering.

## Message identifier

| Field | Bits | Rule |
|---|---:|---|
| Priority | 28..26 | 0..7 |
| Service-not-message | 25 | 0 |
| Anonymous | 24 | 0 or 1 |
| Reserved | 23 | Transmit 0; discard if nonzero on receive |
| Reserved | 22..21 | Transmit 1; ignore on receive |
| Subject-ID | 20..8 | 0..8191 |
| Reserved | 7 | Transmit 0; discard if nonzero on receive |
| Source node-ID / anonymous pseudo-ID | 6..0 | 0..127 |

For anonymous messages, the source field is initialized with a pseudorandom pseudo-ID. The specification recommends deriving it from transfer payload data (section 4.2.1.2). This component preserves the supplied value but does not calculate it.

## Service identifier

| Field | Bits | Rule |
|---|---:|---|
| Priority | 28..26 | 0..7 |
| Service-not-message | 25 | 1 |
| Request-not-response | 24 | 1=request, 0=response |
| Reserved | 23 | Transmit 0; discard if nonzero on receive |
| Service-ID | 22..14 | 0..511 |
| Destination node-ID | 13..7 | 0..127 |
| Source node-ID | 6..0 | 0..127 |

## API and receive behavior

CyphalCanId.message(...) and CyphalCanId.service(...) create immutable identifier values. toCanIdentifier() returns the 29-bit integer. fromCanIdentifier(...) decodes it. fromFrame(...) additionally requires an extended CAN frame.

The decoder deliberately ignores message bits 22 and 21, even when they are zero: the specification says transmitters set them to one but receivers ignore them. It rejects nonzero message bits 23 and 7, and service bit 23.

## Verification vectors

- Message: priority 4, subject 0x1234, source 42 -> 0x1072342A.
- Anonymous message: priority 0, subject 0x0123, pseudo-ID 0x45 -> 0x01612345.
- Service request: priority 2, service 0x155, destination 42, source 10 -> 0x0B55550A.
- Service response: priority 7, service 511, destination 127, source 127 -> 0x1E7FFFFF.

The first four are hand-calculated field-layout checks. The following identifiers are copied from the normative examples in section 4.2.3 (pages 61–62) and are used as independent decode fixtures:
- 0x107D552A — Heartbeat from node 42, nominal priority.
- 0x11133775 — anonymous String message, subject 0x1337, pseudo-ID 0x75.
- 0x136B957B — service request from node 123 to node 43.
- 0x126BBDAA — corresponding service response from node 43 to node 123.

Independent implementation interoperability remains required before claiming full transport conformance.
