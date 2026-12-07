# Contributing to Cyphal-J

Thank you for considering a contribution to Cyphal-J.

Cyphal-J is an independently authored Java implementation and evaluation project. Its Cyphal/CAN v1.0 protocol core and build-time PyDSDL-to-Java generator are implemented and verified in JVM/VM and Linux `vcan0` test environments; physical CAN hardware and embedded runtime adapters remain deferred.

## License and contributions

Original project-owned material is licensed under Apache License 2.0; see [LICENSE](LICENSE). By intentionally submitting a contribution for inclusion, you agree that the contribution is offered under Apache-2.0 as described in Section 5, unless a separate written agreement applies. Only submit material you have the right to contribute. Do not submit copied third-party code or generated material without recording its provenance and license. Third-party specifications, DSDL definitions, dependencies and trademarks are not relicensed by this project license. This guidance is not a substitute for legal advice.

## Before starting

1. Read the project [README](README.md) for scope and current limitations.
2. Read the architecture decisions in `design/decisions/`, especially ADR-008, ADR-009 and ADR-010.
3. Read [the architecture overview](docs/architecture/overview.md).
4. Check existing issues and pull requests before starting overlapping work.
5. For protocol changes, identify the exact Cyphal specification section and version being implemented. Do not infer normative behavior from another implementation alone.

For substantial changes, open or discuss an issue first so the intended behavior, scope and acceptance tests can be agreed before implementation.

## Development environment

Required:
- JDK 17 or JDK 21 for building and running the current test suite.
- Java 8 source/API compatibility for portable production code.
- Use the repository's Maven Wrapper (`./mvnw` on Unix-like systems or `.\mvnw.cmd` in Windows PowerShell), which pins Maven 3.9.16 and verifies the downloaded Maven distribution and wrapper JAR.
- Git.

The build runs on a newer JDK but compiles with Maven `release=8`. A successful build on JDK 17 or 21 does not prove execution on a Java 8 runtime or on an Embedded Java VM.

See [Building and running tests](docs/development/BUILDING.md).

## Branch and pull-request workflow

- Create a focused branch from the current project integration branch.
- Use a descriptive branch name, for example `feature/can-id-codec`, `fix/transfer-timeout`, or `docs/build-guide`.
- Keep changes scoped to one concern where practical.
- Open a pull request and explain the motivation, design, test evidence, compatibility impact and any unresolved limitations.
- Do not force-push or rewrite shared history.
- Do not commit directly to the protected/default integration branch.
- Wait for the required CI checks and address review feedback before merging.

## Implementation expectations

- Preserve Java 8 language and standard-library API compatibility in portable production code.
- Keep protocol semantics in Java and platform-specific CAN frame I/O behind the driver boundary.
- Do not add JNI, MicroEJ SNI, operating-system or vendor-specific dependencies to the portable protocol core.
- Prefer explicit, small interfaces and bounded data structures. Avoid unnecessary allocation in transfer-processing paths.
- Do not introduce public API surface without a demonstrated use case.
- Keep build-time DSDL tooling separate from runtime Java dependencies.
- Do not treat the F1/F2 DSDL PoC as complete DSDL support.
- Do not silently change protocol-version assumptions. Isolate v1.0 compatibility behavior from v1.1 forward-compatibility work.

## Tests and evidence

Every behavior change should include tests appropriate to its scope:

- Unit tests for codecs, validation, state machines and edge cases.
- Component tests for interactions between transfer logic and drivers.
- Integration tests for composed nodes and message/service flows.
- Specification-derived vectors with a traceable source and exact specification version.
- Independent interoperability tests when claiming compatibility with another implementation.

Do not use self-generated round trips as the sole evidence of interoperability. Clearly label project-authored fixtures, normative vectors, independent-peer captures and hardware traces.

Run before opening a pull request:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify
```

The GitHub Actions workflow verifies the Maven build on JDK 17 and 21, exercises the Windows Maven Wrapper, and checks DSDL generator reproducibility and PoC tests on both Ubuntu and Windows. If a test cannot be run locally, state that clearly in the pull request and do not report it as passing.

## Documentation

Update documentation when a change affects:
- public APIs or user-visible behavior;
- protocol version or transport scope;
- build prerequisites or commands;
- generated DSDL support;
- runtime/platform support;
- memory, timing, determinism, performance or interoperability claims.

Record durable architecture decisions as ADRs under `design/decisions/`. Keep research evidence and experimental findings under `research/`.

## Generated files and local artifacts

- Do not commit Maven `target/` output, compiled classes, local virtual environments, IDE state or temporary logs.
- Do not manually edit generated sources. Change the generator/template and regenerate them.
- Preserve the existing `tools/dsdl-java-poc/` experiment until a deliberate migration is reviewed.
- Do not add generated files to production source trees without a documented reason and reproducible process.

## Security and responsible engineering

- Never commit credentials, tokens, private keys, personal data or machine-specific secrets.
- Do not add dependencies without checking maintenance, license, transitive dependencies and embedded footprint implications.
- Do not claim protocol conformance, real-time determinism, bounded memory, hardware support or independent interoperability without reproducible evidence.
- Do not imply Cyphal specification ownership or OpenCyphal endorsement.

## Authorship and repository metadata

Use your own Git identity. Do not add automated-agent, bot, collaborator or co-author attribution unless the actual human contributors and project policy explicitly require it. Commit and pull-request metadata must accurately represent the work performed.

## Current project limitations

At this stage:
- no production Cyphal protocol implementation is complete;
- no final hardware board or Embedded Java runtime is selected;
- no full DSDL generator is available;
- original project-owned material is licensed under Apache-2.0; third-party material remains separately licensed;
- no release or publication is authorized by these contribution instructions.

These limitations should be reflected accurately in issues, pull requests and documentation.
