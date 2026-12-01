# ADR-010 — Single-Module Maven Repository Structure

- **Status:** Accepted for Phase 3 foundation
- **Date:** 1 December 2026
- **Decision owner:** Yuvraj Singh
- **Related decisions:** ADR-008 (Java protocol engine and replaceable CAN driver), ADR-009 (Java 8 compatibility baseline)

## Context

Cyphal-J is moving from design records and a bounded DSDL proof of concept toward a maintainable Java library. Maven has been selected. The repository currently contains research/design documentation and the Step 2.6 generator PoC under `tools/dsdl-java-poc/`; it does not yet contain a Maven project or production Java implementation.

The structure must keep protocol semantics independent from platform-specific CAN I/O, support deterministic tests, preserve the DSDL generator as build-time tooling, and avoid premature module fragmentation.

## Decision

Adopt the conventional **single-module Maven library layout** for the first implementation. Keep the root repository as the Maven project root. Do not create a multi-module reactor yet.

The package root is intentionally provisional and will be fixed with the Maven coordinates/package naming decision in the next foundation work. The directory categories below are architectural boundaries, not a claim that all packages or files already exist.

## Target repository layout

```text
cyphal-j/
├── pom.xml
├── README.md
├── .gitignore
├── .mvn/
│   ├── maven.config                 # only if stable project-wide options are needed
│   └── jvm.config                   # only if a justified JVM option is required
├── .github/
│   └── workflows/
│       ├── build.yml                # added in the CI step
│       └── ...                      # further workflows only when justified
├── src/
│   ├── main/
│   │   ├── java/<package-root>/
│   │   │   ├── api/                 # stable public entry points and value types
│   │   │   ├── node/                # node lifecycle and orchestration
│   │   │   ├── transfer/            # transfer state, framing, reassembly
│   │   │   ├── transport/can/       # Cyphal/CAN identifiers and CAN transfer rules
│   │   │   ├── driver/              # CAN frame driver contract and capabilities
│   │   │   ├── dsdl/                # runtime-facing serialization/type contracts only
│   │   │   └── internal/            # non-public implementation details
│   │   └── resources/               # only packaged runtime resources; no test fixtures
│   └── test/
│       ├── java/<package-root>/
│       │   ├── unit/
│       │   ├── component/
│       │   └── integration/
│       └── resources/
│           ├── spec-vectors/
│           ├── dsdl-fixtures/
│           └── interoperability/
├── tools/
│   ├── dsdl-java-poc/               # retain reviewed historical F1/F2 experiment
│   └── dsdl-java-generator/         # future maintained build-time generator, after expansion
├── docs/
│   ├── architecture/
│   ├── user-guide/
│   └── development/
├── design/
│   └── decisions/
└── research/
    ├── phase-2/
    └── phase-3/
```

Maven's generated output belongs under `target/` and must not be committed. This includes compiled classes, reports, generated DSDL Java sources, temporary build outputs and packaged artifacts.

## Package responsibilities and dependency direction

The initial source package boundaries are logical packages in one artifact:

- `api`: minimal user-facing contracts; depends on public value types, not platform implementations.
- `node`: node lifecycle and composition; depends inward on transfer and driver abstractions.
- `transfer`: transfer framing/reassembly and protocol state; no OS or native dependencies.
- `transport.can`: CAN-specific protocol mapping; depends on transport-neutral frame/driver contracts.
- `driver`: frame-level contract and deterministic in-memory implementation. Physical adapters remain optional and isolated.
- `dsdl`: only the runtime-facing serialization/type contracts needed by the core. The Python parser/generator is not a Java runtime package.
- `internal`: implementation details not promised as public API.

The exact class placement will be refined when the driver contract and protocol primitives are implemented. Avoid public API proliferation before tests and real use cases justify it.

## Testing layout

- Unit tests exercise pure codecs, state machines and validation.
- Component tests exercise transfer engine and driver interactions with deterministic in-memory fixtures.
- Integration tests exercise composed nodes and message/service behavior.
- Specification vectors and DSDL fixtures live under `src/test/resources`, not production resources.
- Independent implementation interoperability captures and hardware traces must be clearly identified by provenance and remain separate from self-generated round-trip fixtures.
- Tests must distinguish specification-derived vectors, independent-peer results, and project-authored fixtures.

## DSDL generator placement

Keep the existing F1/F2 PoC at `tools/dsdl-java-poc/` as a historical, independently runnable experiment until the expanded generator work establishes its supported feature matrix and clean reproducibility.

The future maintained generator may live under `tools/dsdl-java-generator/`. It is a build-time developer tool, not a runtime library dependency. Generated application DSDL types should be emitted to Maven's `target/generated-sources/dsdl/` and registered as generated source roots during the build. Do not check generated build output into Git unless a later distribution decision establishes a specific reason.

The exact Python invocation/integration mechanism, generator artifact versioning, and publication/distribution model are deferred to the DSDL expansion step.

## Why not multiple Maven modules now?

The project currently has one protocol implementation, no proven second independently releasable artifact, and no production platform adapter. Splitting into core, transport, generator, and platform modules now would add dependency/version/build complexity before their boundaries are validated.

Revisit multi-module structure only when one or more concrete triggers occur:
- a platform adapter has distinct dependencies or release cadence;
- a generator becomes a separately versioned/distributed tool;
- optional transports need independent dependency isolation;
- module boundaries materially improve embedded footprint, test isolation or portability.

## Repository hygiene

- Keep `research/`, `design/` and `docs/` separate: evidence/decisions, architecture records, and user/developer guidance respectively.
- Do not commit `target/`, IDE state, local virtual environments, generated temporary files, device logs containing secrets, or machine-specific configuration.
- Keep test vectors and fixtures traceable to their source and license.
- Do not add a license file until the explicit license review/decision step.
- Do not create empty source packages merely to make the tree look complete; add directories when the first real source or test is introduced.
- Preserve the Step 2.6 PoC in its existing location until migration is deliberate and tested.

## Consequences

**Positive:** familiar Maven conventions; one straightforward library artifact; clear separation of protocol, driver and test concerns; future embedded adapters remain isolated; no premature module overhead.

**Trade-offs:** logical package boundaries are enforced by code review and tests rather than Maven module boundaries. A future module split may require package/API cleanup.

## Revisit triggers

Revisit this ADR if the Java compatibility decision changes, a selected Embedded Java runtime requires a different source layout, or independent modules become necessary for dependency isolation or release management.
