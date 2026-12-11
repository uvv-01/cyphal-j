# Cyphal-J

An independently authored Java implementation and evaluation project for the Cyphal communication protocol, with a focus on Embedded Java environments.

## Research objective

Investigate whether a modular Java protocol implementation can provide interoperable Cyphal communication in Embedded Java environments while meeting practical memory, execution, and hardware-integration requirements.

Cyphal-J 0.1.0 has been released and published to Maven Central. The tagged release is built from the dedicated `research/step-3.9-virtual-can` release branch; the default `main` branch remains the ongoing development line and may contain a newer development snapshot or work not included in 0.1.0.

The project does **not** claim complete Cyphal conformance, physical CAN hardware support, Embedded JVM compatibility, deterministic timing, or production readiness. See [the 0.1.0 release notes](docs/release/RELEASE-0.1.0.md) for the exact published artifact scope and limitations.

## Current technical direction

- Independently authored Java protocol engine.
- Initial transport: Cyphal/CAN, with a controlled Cyphal v1.0 compatibility baseline.
- Cyphal v1.1 tracked separately as a forward-compatibility research direction.
- Replaceable CAN driver boundary; native code may provide platform-specific frame I/O, not protocol processing.
- Deterministic desktop/in-memory driver for repeatable tests.
- PyDSDL as DSDL parser/model frontend; Java code generation limited to verified feature scope.
- Embedded Linux is the first runtime evaluation candidate; no board or runtime has yet been selected.

## Research status

[Phase 2 — Technical Design](research/phase-2/README.md) is complete as a design phase, with a **CONDITIONAL GO** decision for Phase 3.

Key records:
- [Step 2.4 — Implementation Strategy](research/phase-2/step-2.4-implementation-strategy.md)
- [Step 2.5 — DSDL Design and Java Code-Generation Feasibility](research/phase-2/step-2.5-dsdl-design.md)
- [Step 2.6 — DSDL Java Generator Proof of Concept](research/phase-2/step-2.6-dsdl-java-generator-poc.md)
- [Step 2.6 — PoC Results](research/phase-2/step-2.6-poc-results.md)
- [Step 2.6 — Reviewed PoC Reconciliation](research/phase-2/step-2.6-reconciliation-and-review.md)
- [Step 2.7 — Testing and Benchmarking Strategy](research/phase-2/step-2.7-testing-and-benchmarking-plan.md)
- [Step 2.8 — Phase 2 Final Technical Decision](research/phase-2/step-2.8-phase-2-final-technical-decision.md)
- [ADR-008 — Java Protocol Engine with Replaceable Native CAN Driver](design/decisions/ADR-008-java-protocol-engine-native-can-driver.md)
- [Issue #2 — Executable Step 2.6 PoC](https://github.com/uvv-01/cyphal-j/issues/2)

## Implementation foundation status

Phase 3.1 (project foundation) is complete and integrated into `main` through PR #12. It establishes Java 8 as the portable-core source/API and bytecode baseline, a single-module Maven project, checksum-pinned Maven Wrapper 3.3.4/Maven 3.9.16, JUnit build checks, Apache-2.0 licensing for original project material, development documentation, and cross-platform CI. The five-job hosted matrix passed on Linux/JDK 17, Linux/JDK 21, Windows Maven Wrapper, and DSDL generator/test jobs on both Linux and Windows. This verifies the foundation and bounded DSDL PoC, not Cyphal protocol behavior, actual Java 8 runtime execution, or Embedded Java support. Step 3.2 is complete and integrated through [PR #15](https://github.com/uvv-01/cyphal-j/pull/15); all five CI jobs passed. It implements the transport-neutral CAN frame driver contract and deterministic in-memory bus/driver. See the [CAN driver contract](docs/development/CAN-DRIVER.md), [Step 3.2 implementation report](research/phase-3/step-3.2-can-driver-abstraction.md), and [CI run](https://github.com/uvv-01/cyphal-j/actions/runs/46720640834). Step 3.3 now implements Cyphal/CAN v1.0 29-bit message/service identifier encoding and decoding, including normative example decode fixtures and reserved-bit behavior. See the [identifier guide](docs/development/CYPHAL-CAN-IDENTIFIERS.md), [Step 3.3 report](research/phase-3/step-3.3-can-identifier-encoder-decoder.md), and [ADR-013](design/decisions/ADR-013-cyphal-can-identifier-mapping.md). Step 3.3 is complete and integrated through [PR #17](https://github.com/uvv-01/cyphal-j/pull/17); the five-job CI matrix passed on Linux/JDK 17, Linux/JDK 21, Windows Maven Wrapper, and DSDL generator/test jobs on both Linux and Windows. The merge commit is `8f3f2af39405cc38aec6c5e1c7e848a0b2850877`. No independent physical CAN interoperability or complete transport conformance is claimed. Step 3.4 is complete and integrated through [PR #18](https://github.com/uvv-01/cyphal-j/pull/18). It adds incremental CRC-16/CCITT-FALSE and a per-session modulo-32 outgoing Transfer-ID counter. All five hosted CI jobs passed in [run 46726567071](https://github.com/uvv-01/cyphal-j/actions/runs/46726567071); merge commit `d84cafd1df02096694557c8ceec6baeb6ceac8b6`. See [CRC and Transfer-ID guide](docs/development/CYPHAL-CAN-CRC-TRANSFER-ID.md), [Step 3.4 report](research/phase-3/step-3.4-crc-transfer-id.md), and [ADR-014](design/decisions/ADR-014-cyphal-can-crc-transfer-id.md). Step 3.5 implements Cyphal/CAN transfer framing and segmentation/reassembly. Step 3.6 message publication/subscription is integrated into `main` through PR #21; the equal-timestamp ordering correction is integrated through follow-up PR #22, and hosted CI for the follow-up passed. See the [Step 3.6 report](research/phase-3/step-3.6-message-pub-sub.md) and [message pub/sub guide](docs/development/CYPHAL-CAN-MESSAGE-PUB-SUB.md). Step 3.7 service request/response was subsequently integrated through PR #23. Step 3.8 extends the build-time DSDL generator through the recorded F3–F8 feature work (fixed and bounded variable arrays, nested composites, unions, delimited composites/extents, and service types). These implementation milestones do not establish complete DSDL coverage or full Cyphal conformance. The 0.1.0 release notes describe the separately tagged and published release.

The reviewed Step 2.6 F1/F2 source package remains under `tools/dsdl-java-poc/`. Its recorded tests establish only the bounded PoC scope, not complete DSDL support, Cyphal conformance, CAN interoperability, or Embedded Java compatibility. See the [Step 2.6 results](research/phase-2/step-2.6-poc-results.md), [Step 3.1.6 report](research/phase-3/step-3.1.6-testing-and-ci-foundation.md), [Step 3.1.9 wrapper/reproducibility report](research/phase-3/step-3.1.9-maven-wrapper-and-cross-platform-reproducibility.md), [Step 3.1.10 final foundation audit](research/phase-3/step-3.1.10-final-foundation-audit.md), [building guide](docs/development/BUILDING.md), [testing guide](docs/development/TESTING.md), [contribution guidelines](CONTRIBUTING.md), and [architecture overview](docs/architecture/overview.md).

## Published release

**Cyphal-J 0.1.0 is published on Maven Central.** Add it to a Maven project with:

```xml
<dependency>
    <groupId>io.github.uvv-01</groupId>
    <artifactId>cyphal-j</artifactId>
    <version>0.1.0</version>
</dependency>
```

- [Maven Central artifact](https://central.sonatype.com/artifact/io.github.uvv-01/cyphal-j)
- [Git tag v0.1.0](https://github.com/uvv-01/cyphal-j/tree/v0.1.0)
- [Release notes and verification scope](docs/release/RELEASE-0.1.0.md)

The default-branch POM uses `0.1.0-SNAPSHOT` for ongoing development. This is intentional and does not change the immutable published `0.1.0` artifact.

## Research integrity

Design approvals are not implementation evidence. Claims of protocol correctness, interoperability, bounded memory, performance, determinism, and platform support will be made only when supported by reproducible tests and measurements. Cyphal and its specification are not authored or owned by this project; this repository does not imply OpenCyphal endorsement.

## Author

Yuvraj Singh


## License

Original Cyphal-J project materials are licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [Third-Party Notices](THIRD_PARTY_NOTICES.md). Third-party specifications, data-type definitions, dependencies, and trademarks remain subject to their own terms; the project license does not relicense them.
