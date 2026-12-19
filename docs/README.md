# Cyphal-J Documentation Index

This index organizes Cyphal-J's user, architecture, build, and research documentation.

## Getting Started & Usage
- [Project README](../README.md) — Overview, implemented scope, architecture, Quick Start, and compatibility summary
- [External Consumer & Installation Guide](development/EXTERNAL-CONSUMER.md) — Consuming `io.github.uvv-01:cyphal-j:0.2.0` and generating custom DSDL Java classes from an independent Maven project ([`examples/external-consumer/`](../examples/external-consumer/))
- [Build-Time DSDL Generator Guide](../tools/dsdl-java-generator/README.md) — CLI flags (`--dsdl`, `--lookup`, `--version-naming`), supported DSDL subset, and Python dependency lock (`requirements.lock`)

## Architecture & Design Decisions
- [Architecture Overview](architecture/overview.md) — Runtime layers, build-time DSDL boundary, and resource ownership
- [Architecture Decision Records](../design/decisions/) — Design rationale (`ADR-008` through `ADR-016`)

## Protocol & Developer Guides
- [CAN Driver Contract (`CanDriver`)](development/CAN-DRIVER.md) — Non-blocking frame I/O interface and capabilities
- [Cyphal/CAN Identifiers (`CyphalCanId`)](development/CYPHAL-CAN-IDENTIFIERS.md) — 29-bit extended identifier layout and reserved-bit rules
- [CRC & Transfer-ID (`Crc16CcittFalse`, `TransferIdCounter`)](development/CYPHAL-CAN-CRC-TRANSFER-ID.md) — Modulo-32 sequence arithmetic and CRC-16/CCITT-FALSE
- [Transfer Framing (`CanTransferCodec`)](development/CYPHAL-CAN-TRANSFER-FRAMING.md) — Classic CAN and CAN FD segmentation, reassembly, and DLC padding
- [Message Pub/Sub (`CyphalMessageNode`)](development/CYPHAL-CAN-MESSAGE-PUB-SUB.md) — Subscriptions, anonymous single-frame TX/RX, priority preemption, and session limits
- [Service Request/Response (`CyphalMessageNode`, `ServiceCall`)](development/CYPHAL-CAN-SERVICE-REQUEST-RESPONSE.md) — Unicast RPC, handler registration, polling semantics, and idle session pruning
- [Cyphal v1.0 Traceability Matrix](development/CYPHAL-V1-TRACEABILITY-MATRIX.md) — Mapping from Cyphal v1.0 rules to classes and automated tests

## Build, Verification & Release
- [Building & Packaging Guide](development/BUILDING.md) — Toolchains, Maven profiles, reproducibility scope, and local release staging
- [Testing Guide](development/TESTING.md) — Unit/integration suites, Java 8 runtime verification, Python tests, and Linux `vcan0` harnesses
- [Release 0.2.0 Package & Verification Summary](release/RELEASE-0.2.0.md) — `0.2.0` release notes, artifact SHA-256 checksums, and verification status (superseding [`RELEASE-0.1.0.md`](release/RELEASE-0.1.0.md))
- [Contributing Guide](../CONTRIBUTING.md) & [Changelog](../CHANGELOG.md)

## Research & Audit Records (Historical / Verification Evidence)
- [Research Records](../research/) — Phase reports, `vcan0` interop captures, and [Embedded Java Compatibility Assessment](../research/phase-5/embedded-java-compatibility-assessment.md)
- [Audit & Signing Reports](../research/audit/) — Technical audits, critical-finding verification, Phase 5.5 closure, and `AUD-04` Sonatype/GPG reports
