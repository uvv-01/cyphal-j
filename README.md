# Cyphal-J

An independently authored Java implementation and evaluation project for the Cyphal communication protocol, with a focus on Embedded Java environments.

## Research objective

Investigate whether a modular Java protocol implementation can provide interoperable Cyphal communication in Embedded Java environments while meeting practical memory, execution, and hardware-integration requirements.

This repository is in controlled implementation. It does not yet claim a complete implementation, protocol conformance, hardware interoperability, deterministic timing, or production readiness.

## Current implementation

- Phase 3.1 project foundation and Step 3.2 CAN frame driver abstraction are complete.
- Step 3.3 implements Cyphal/CAN v1.0 29-bit message and service CAN identifier mapping.
- The identifier component handles specified reserved-bit transmit/receive rules and preserves anonymous message pseudo-IDs.
- Transfer-ID, tail byte, CRC, segmentation/reassembly, node behavior, independent interoperability and physical CAN adapters are not yet implemented.

See the [Cyphal/CAN identifier guide](docs/development/CYPHAL-CAN-IDENTIFIERS.md), [Step 3.3 report](research/phase-3/step-3.3-can-identifier-encoder-decoder.md), and [ADR-013](design/decisions/ADR-013-cyphal-can-identifier-mapping.md).

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project; this repository does not imply OpenCyphal endorsement.

## Author

Yuvraj Singh

## License

Original Cyphal-J project materials are licensed under the Apache License 2.0. See LICENSE and THIRD_PARTY_NOTICES.md. Third-party specifications, data-type definitions, dependencies, and trademarks remain subject to their own terms.
