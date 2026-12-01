# Step 3.3 — Cyphal/CAN v1.0 Identifier Encoder and Decoder

## Objective and normative basis

Implement the 29-bit extended CAN identifier mapping for Cyphal/CAN v1.0 message and service transfers, layered above Step 3.2. Normative reference: Cyphal Specification v1.0 (2025-05-16), section 4.2.1, tables 4.2 and 4.3, and section 4.2.1.1: https://specification.opencyphal.org/Cyphal_Specification.pdf.

## Implementation

Added CyphalCanId under io.github.cyphalj.transport.can:
- Message identifiers with priority, subject-ID, source node-ID or anonymous pseudo-ID.
- Service identifiers with priority, service-ID, destination/source node-IDs and request/response role.
- 29-bit integer encoding and decoding.
- Extended-frame-only decoding.
- Field-range validation.
- Correct reserved-bit behavior: message bits 22 and 21 are set on transmit and ignored on receive; message bits 23 and 7 and service bit 23 are rejected when nonzero.
- No dependency on a concrete driver and no transfer payload/CRC/Transfer-ID behavior.

## Tests

Seven JUnit tests cover message and anonymous-message vectors, service request/response vectors, reserved-bit handling, field boundaries, standard-frame rejection, and all eight priorities.

Hand-derived vectors:
- 0x1072342A — message, priority 4, subject 0x1234, source 42.
- 0x00612345 — anonymous message, priority 0, subject 0x123, pseudo-ID 0x45.
- 0x0A55450A — service request, priority 2, service 0x155, destination 42, source 10.
- 0x1E7FFFFF — service response, priority 7, service 511, destination 127, source 127.

These vectors verify field placement and reserved-bit semantics; encode/decode round trips alone do not establish independent conformance.

## Scope exclusions

Anonymous pseudo-ID generation, anonymous transfer restrictions, node-ID allocation policy, CAN filters, transfer metadata, CRC, tail byte, segmentation/reassembly, and physical CAN behavior remain outside this step.

## Acceptance status

Implementation and unit tests are included. Hosted CI, independent diff review, and merge remain required before final GO.
