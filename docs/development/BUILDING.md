# Building Cyphal-J

This guide describes the current build foundation. It will evolve as production code, the DSDL generator and embedded adapters are added.

## Requirements

| Tool | Required version | Purpose |
|---|---|---|
| JDK | 17 or 21 | Runs Maven and the current test suite |
| Java compatibility target | 8 | Portable production/test source and bytecode baseline |
| Apache Maven Wrapper | 3.3.4 | Bootstraps the pinned Maven distribution |
| Apache Maven distribution | 3.9.16 | Build and dependency management |
| Git | Current supported version | Checkout and branch workflow |

The Maven Enforcer Plugin rejects Maven versions below 3.9.6 and build JDKs below 17. The wrapper pins Maven 3.9.16 and verifies the Maven distribution and wrapper JAR checksums before use. The Maven Compiler Plugin uses `release=8`; do not confuse the build JDK with the Java compatibility target.

## Verify the toolchain

On Unix-like shells:

```sh
java -version
javac -version
./mvnw --version
git --version
```

On Windows PowerShell, use `.\mvnw.cmd --version`.

The Java command should report JDK 17 or 21; the wrapper should report Maven 3.9.16.

## Clone and build

On Unix-like shells:

```sh
git clone https://github.com/uvv-01/cyphal-j.git
cd cyphal-j
./mvnw --batch-mode --no-transfer-progress clean verify
```

On Windows PowerShell:

```powershell
git clone https://github.com/uvv-01/cyphal-j.git
Set-Location cyphal-j
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
```

If working from a feature branch, check out that branch after cloning.

## Useful Maven commands

Use `./mvnw` on Unix-like shells and `.\mvnw.cmd` in Windows PowerShell.

| Unix-like command | Purpose |
|---|---|
| `./mvnw clean` | Remove generated build output |
| `./mvnw test` | Compile and run tests |
| `./mvnw package` | Create the JAR after compilation/tests |
| `./mvnw verify` | Run the full configured verification lifecycle |
| `./mvnw --batch-mode --no-transfer-progress clean verify` | CI-equivalent clean verification command |

Build output is written under `target/` and is ignored by Git.

## Java 8 bytecode check

The build contains a JUnit guard that reads its compiled class file and checks class-file major version 52, the Java 8 class-file level.

For manual inspection after a successful test run:

```sh
javap -verbose target/test-classes/build/JavaCompatibilityTest.class
```

Look for:

```text
major version: 52
```

This check demonstrates the configured class-file target for the test class. The compiler's `release=8` setting applies to all Maven-compiled source sets. It does not prove execution on a Java 8 runtime or on MicroEJ/JamaicaVM.

## CI

GitHub Actions runs the Maven Wrapper build on JDK 17 and JDK 21 on Ubuntu, and separately exercises the Windows wrapper. It also runs the DSDL PoC generator and byte-for-byte generated-source check on Ubuntu and Windows with Python 3.11. All jobs must pass before a change is considered fully CI-verified.

Do not describe a local build as successful unless you ran it. If local Maven is unavailable, use the repository wrapper; if network access is unavailable on first use, the pinned Maven distribution and wrapper JAR cannot be downloaded.

## Current limitations

- The repository has a build/test foundation but not yet a production Cyphal protocol implementation.
- The current compatibility test is a build guard, not a protocol test.
- The DSDL F1/F2 proof of concept remains under `tools/dsdl-java-poc/`; it is not yet wired into the Maven lifecycle.
- The wrapper requires network access on first use to download its checksum-pinned Maven distribution and wrapper JAR. Subsequent runs use the local Maven cache.
- No Java 8 runtime execution, embedded runtime execution or hardware test is implied by CI success.
