# Building & Packaging Cyphal-J

## Requirements

| Tool | Required version | Purpose |
|---|---|---|
| JDK | 17 or 21 | Runs Maven (`maven-enforcer-plugin` enforces JDK >= 17) |
| Java compatibility target | 8 (`--release 8`) | Portable source/bytecode baseline (`java.base` only) |
| Apache Maven Wrapper | 3.3.4 | Bootstraps pinned Maven 3.9.16 |
| Python + DSDL lock | Python >= 3.9 (`pydsdl==1.25.0`, `Jinja2==3.1.6`) | Required only for `-Pdsdl-codegen` and `tools/dsdl-java-generator` tests |
| Git | Current | Source checkout and line-ending consistency |

## Clone and Verify

```sh
git clone https://github.com/uvv-01/cyphal-j.git
cd cyphal-j
./mvnw --batch-mode --no-transfer-progress clean verify
```

On Windows PowerShell:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
```

## Build Artifacts Produced

`./mvnw package` / `./mvnw verify` configures deterministic archive entry timestamps (`project.build.outputTimestamp`) and produces four release-candidate artifacts:
1. `target/cyphal-j-<version>.jar` — Main Java 8 runtime library (`META-INF/LICENSE`, `META-INF/THIRD_PARTY_NOTICES.md`, `java.base` only)
2. `target/cyphal-j-<version>-sources.jar` — Main Java source archive
3. `target/cyphal-j-<version>-javadoc.jar` — Verified `doclint=all` Javadoc archive
4. `target/cyphal-j-<version>-dsdl-generator.zip` — Standalone build-time DSDL-to-Java generator archive (`generate.py`, `templates/`, `requirements.lock`, `pyproject.toml`, `LICENSE`, `THIRD_PARTY_NOTICES.md`)

## Optional Profiles & Checks

| Command | Purpose |
|---|---|
| `./mvnw clean verify -Pdsdl-codegen -Ddsdl.python=python3` | Regenerates `src/test/dsdl` Java classes and runs DSDL integration tests |
| `./mvnw test -Pdsdl-codegen -Ddsdl.python=python3 -Djvm=/path/to/jdk8/bin/java` | Executes the full JUnit + DSDL test suite inside a Java 8 JVM |
| `./mvnw install` | Installs main JAR, sources JAR, Javadoc JAR, and `:dsdl-generator` zip into local Maven repository |
| `(cd tools/dsdl-java-generator && python3 -m unittest discover -s tests -p "test_*.py" -v)` | Runs Python DSDL generator tests (collisions, versioning, zero-slice, Java 8 compile/exec) |
| `jdeps --print-module-deps target/cyphal-j-<version>.jar` | Verifies runtime dependencies remain strictly `java.base` |

### Reproducibility Scope
- **Deterministic timestamps:** `<project.build.outputTimestamp>` pins ZIP/JAR entry timestamps across Maven JAR, source JAR, Javadoc (`-notimestamp`), and assembly outputs.
- **Same-toolchain clean-build reproducibility:** Verified by building two independent clean clones of the same commit on Ubuntu 24.04 x86_64 with identical JDK/Maven/Python toolchains and comparing artifact SHA-256 hashes (see `research/audit/phase-5.5-final-release-readiness.md`).
- **Cross-OS / cross-JDK caveats:** Byte-for-byte identity across different operating systems or different major/vendor JDK builds (e.g., Windows vs Ubuntu Javadoc HTML or compiler builds) is **not** claimed without matching cross-host SHA-256 measurements.

Release signing (`maven-gpg-plugin:3.2.7` in `-Prelease`) and Sonatype Central Portal staging (`central-publishing-maven-plugin:0.12.0`, `autoPublish=false`) are inactive during normal builds. To verify a signed deployment bundle locally without uploading:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify -Prelease \
  org.sonatype.central:central-publishing-maven-plugin:0.12.0:publish -DskipUpload=true
```

Publishing to Maven Central requires maintainer ownership of namespace `io.github.uvv-01` (`central` server credentials in `~/.m2/settings.xml`) and an unlocked GPG signing key.

## CI & Deferred Verification

GitHub Actions (`.github/workflows/java-ci.yml`) runs default verification, `-Pdsdl-codegen`, `jdeps`, Java 8 classfile major v52 checks, JDK 8 JVM execution, DSDL PoC/generator Python tests, and Windows wrapper verification across `ubuntu-latest` and `windows-latest`.

Linux `vcan0` interoperability against `libcanard v4.0.0` (`.github/workflows/vcan-interop.yml`) is `workflow_dispatch`-only because hosted Linux kernels may omit `vcan`. Physical CAN/CAN-FD hardware, embedded MCU boards, Embedded JVMs, and hardware WCET remain deferred and are not implied by CI success.
