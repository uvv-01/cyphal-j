# Step 3.3 — Cyphal/CAN v1.0 Identifier Encoder and Decoder

## Objective and normative basis

Implement the 29-bit extended CAN identifier mapping for Cyphal/CAN v1.0 message and service transfers, layered above Step 3.2. Normative reference: Cyphal Specification v1.0 (2025-05-16), section 4.2.1, tables 4.2 and 4.3, and section 4.2.1.2: https://specification.opencyphal.org/Cyphal_Specification.pdf.

## Implementation

Added CyphalCanId under io.github.cyphalj.transport.can:
- Message identifiers with priority, subject-ID, source node-ID or anonymous pseudo-ID.
- Service identifiers with priority, service-ID, destination/source node-IDs and request/response role.
- 29-bit integer encoding and decoding.
- Extended-frame-only decoding.
- Field-range validation.
- Correct reserved-bit behavior: message bits 22 and 21 are set on transmit and ignored on receive; message bits 23 and 7 and service bit 23 are rejected when nonzero.
- Anonymous source pseudo-ID is retained; pseudo-ID generation is outside this identifier mapping component.
- No concrete-driver dependency and no transfer payload/CRC/Transfer-ID behavior.

## Specification-derived vectors

- 0x1072342A — message, priority 4, subject 0x1234, source 42.
- 0x01612345 — anonymous message, priority 0, subject 0x123, pseudo-ID 0x45.
- 0x0B55550A — service request, priority 2, service 0x155, destination 42, source 10.
- 0x1E7FFFFF — service response, priority 7, service 511, destination 127, source 127.

The first four values are hand-calculated from the normative field positions. The tests also decode all four CAN identifiers shown in the normative section 4.2.3 examples (pages 61–62): 0x107D552A, 0x11133775, 0x136B957B, and 0x126BBDAA. These are independent reference fixtures for decoding; separate implementation interoperability is still required. Round-trip tests alone are not conformance evidence.

## Scope exclusions

Anonymous pseudo-ID generation, anonymous transfer restrictions, node-ID allocation policy, CAN filters, transfer metadata, CRC, tail byte, segmentation/reassembly, and physical CAN behavior remain outside this step.

## Acceptance status

- [x] Message and service layouts implemented.
- [x] Reserved-bit transmit/receive behavior implemented.
- [x] Anonymous source pseudo-ID preserved.
- [x] Field validation and extended-frame requirement implemented.
- [x] Unit tests added.
- [x] Hosted CI passed: run 46724183590, all five jobs successful (Linux JDK 17, Linux JDK 21, Windows Maven Wrapper, Linux DSDL reproducibility/tests, Windows DSDL reproducibility/tests).
- [x] PR #17 reviewed and merged into main on 2026-12-01; merge commit `8f3f2af39405cc38aec6c5e1c7e848a0b2850877`.

The tests establish the identifier field mapping and decode of normative examples. They do not establish full CAN transfer conformance or independent physical interoperability.
