# Contributing to Cyphal-J

Thank you for considering a contribution to Cyphal-J.

Cyphal-J is an independently authored Java 8 (`java.base`-only) implementation and evaluation library for **Cyphal/CAN v1.0** with a build-time PyDSDL-to-Java code generator. Its transport core, DSDL generator, and `vcan0` interoperability harness are implemented and verified in JVM/VM test environments; physical CAN hardware drivers, embedded board targets, and Embedded JVM execution remain deferred.

## License and contributions

Original project-owned material is licensed under Apache License 2.0; see [LICENSE](LICENSE). By intentionally submitting a contribution for inclusion, you agree that the contribution is offered under Apache-2.0 as described in Section 5, unless a separate written agreement applies. Only submit material you have the right to contribute. Do not submit copied third-party code or generated material without recording its provenance and license. Third-party specifications, DSDL definitions, dependencies and trademarks are not relicensed by this project license. This guidance is not a substitute for legal advice.

## Before starting

1. Read the project [README](README.md) for current implemented scope, deferred capabilities, and limitations.
2. Read the architecture decisions in `design/decisions/`, especially `ADR-008`, `ADR-009`, and `ADR-010`.
3. Read [the architecture overview](docs/architecture/overview.md) and [Documentation Index](docs/README.md).
4. Check existing issues and pull requests before starting overlapping work.
5. For protocol changes, identify the exact Cyphal specification section and version being implemented. Do not infer normative behavior from another implementation alone.

For substantial changes, open or discuss an issue first so the intended behavior, scope and acceptance tests can be agreed before implementation.

## Development environment

Required:
- JDK 17+ (`maven-enforcer-plugin` enforces `[17,)` for Maven execution; OpenJDK 17 or 21 recommended).
- Java 8 (`--release 8`) source and `java.base`-only API compatibility for portable production code.
- Repository Maven Wrapper (`./mvnw` on Unix-like systems or `.\mvnw.cmd` in Windows PowerShell), which pins Maven 3.9.16.
- Python `>= 3.9` with `tools/dsdl-java-generator/requirements.lock` (`pydsdl==1.25.0`, `Jinja2==3.1.6`) when running `-Pdsdl-codegen` or DSDL generator tests.
- Git.

Compilation on JDK 17 or 21 with `--release 8` verifies source/API level and classfile major version `52`, but does not by itself prove execution on an Embedded Java VM or physical hardware.

See [Building & Packaging Guide](docs/development/BUILDING.md).

## Branch and pull-request workflow

- Create a focused branch from the current integration branch.
- Use a descriptive branch name, for example `feature/can-id-codec`, `fix/transfer-timeout`, or `docs/build-guide`.
- Keep changes scoped to one concern where practical.
- Open a pull request and explain the motivation, design, test evidence, compatibility impact and any unresolved limitations.
- Do not force-push or rewrite shared history.
- Do not commit directly to a protected integration branch.
- Wait for the required CI checks and address review feedback before merging.

## Implementation expectations

- Preserve Java 8 language and `java.base`-only API compatibility in portable production code (`src/main/java/`).
- Keep protocol semantics in Java and platform-specific CAN frame I/O behind the `CanDriver` boundary.
- Do not add JNI, MicroEJ SNI, operating-system or vendor-specific dependencies to the portable protocol core.
- Prefer explicit, small interfaces and bounded data structures; avoid unnecessary allocation in transfer-processing paths.
- Do not introduce public API surface without a demonstrated use case.
- Keep build-time DSDL tooling separate from runtime Java dependencies.
- Do not silently change Cyphal v1.0 wire assumptions. Keep any future v1.1 or experimental extensions cleanly isolated.

## Tests and evidence

Every behavior change should include tests appropriate to its scope:

- Unit tests for codecs, validation, state machines and edge cases.
- Component tests for interactions between transfer logic and `CanDriver`.
- Integration tests for composed `CyphalMessageNode` pub/sub and service flows.
- Specification-derived vectors with a traceable source and exact specification version (`src/test/resources/spec-vectors/`).
- Independent interoperability tests when claiming wire compatibility with another implementation.

Do not use self-generated round trips as the sole evidence of interoperability. Clearly label project-authored fixtures, normative vectors, independent-peer captures and hardware traces.

Run before opening a pull request:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify
./mvnw --batch-mode --no-transfer-progress clean verify -Pdsdl-codegen -Ddsdl.python=python3
(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)
```

GitHub Actions (`.github/workflows/java-ci.yml`) executes:
- Default verification, `-Pdsdl-codegen`, `jdeps` (`java.base`), and Java 8 major-version `52` bytecode checks on JDK 17 and JDK 21 (`ubuntu-latest`);
- Full JUnit + DSDL integration execution inside a Temurin JDK 8 runtime;
- Windows Maven Wrapper verification (`windows-latest`);
- Python DSDL generator & PoC tests on Ubuntu (including `pip install` / `cyphal-j-dsdl-gen` CLI) and Windows;
- Standalone `examples/external-consumer/` verification on JDK 17 and JDK 8.

If a local check (such as Linux `vcan0` interoperability against `libcanard`) cannot run in your environment, state that clearly in your pull request rather than reporting it as passing.

## Documentation

Update documentation when a change affects:
- public APIs or user-visible behavior;
- protocol version or transport scope;
- build prerequisites or commands;
- generated DSDL support;
- runtime/platform support;
- memory, timing, determinism, performance or interoperability claims.

Record durable architecture decisions as ADRs under `design/decisions/`. Keep detailed research logs and audit records under `research/`.

## Generated files and local artifacts

- Do not commit Maven `target/` output, compiled classes, local virtual environments, IDE state or temporary logs.
- Do not manually edit generated DSDL sources; update the generator/templates in `tools/dsdl-java-generator/` and regenerate.
- Preserve historical reference artifacts under `tools/dsdl-java-poc/` and `research/` unless a deliberate cleanup is approved.
- Do not add generated files to production source trees without a documented reason and reproducible process.

## Security and responsible engineering

- Never commit credentials, tokens, private keys, passphrases, personal data or machine-specific secrets.
- Do not add dependencies without checking maintenance, license, transitive dependencies and footprint implications.
- Do not claim protocol conformance, real-time determinism, bounded memory, hardware support or independent interoperability without reproducible evidence.
- Do not imply Cyphal specification ownership or OpenCyphal endorsement.

## Authorship and repository metadata

Use your own Git identity. Do not add automated-agent, bot, collaborator or co-author attribution unless the actual human contributors and project policy explicitly require it. Commit and pull-request metadata must accurately represent the work performed.

## Current scope boundaries

At version `0.1.0`:
- Cyphal/CAN v1.0 transport framing, pub/sub, service RPC, and the build-time PyDSDL-to-Java generator are implemented and verified in JVM/VM and Linux `vcan0` test environments;
- Physical CAN/CAN-FD controller hardware adapters, embedded board validation, Embedded JVM execution (MicroEJ, JamaicaVM, Liberica MinimalVM), and hardware WCET remain deferred and unverified;
- Official releases, tags, and Maven Central publication are maintainer-controlled actions (`docs/release/RELEASE-0.1.0.md`);
- Original project-owned material is licensed under Apache-2.0; third-party notices are recorded in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
