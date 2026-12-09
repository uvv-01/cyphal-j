# Cyphal-J 0.1.0 — Release Package, Verification Summary & Deployment Checklists

- **Coordinates:** `io.github.uvv-01:cyphal-j:0.1.0`
- **Packaging:** `jar` (+ `-sources.jar`, `-javadoc.jar`, `-dsdl-generator.zip`)
- **License:** Apache License, Version 2.0 (`LICENSE`, `THIRD_PARTY_NOTICES.md`)
- **Baseline Provenance Commit:** `e01339082ce7b6a41637b2ea494725590a6ecc8b` on branch `research/step-3.9-virtual-can` *(followed by the `0.1.0` documentation, release metadata, and Central Publishing configuration commits on the same branch)*
- **Status:** Release-prepared & locally signed (`AUD-04` PASS locally; **untagged** and **not yet uploaded/published** to Maven Central)

See [`CHANGELOG.md`](../../CHANGELOG.md) for the chronological changelog entry and [`research/audit/phase-5.5-final-release-readiness.md`](../../research/audit/phase-5.5-final-release-readiness.md) for the independent Phase 5.5 audit closure table.

---

## 1. Release Notes (`0.1.0`)

Cyphal-J `0.1.0` is the first public-candidate release of a pure Java 8 Cyphal/CAN v1.0 transport core paired with a deterministic build-time PyDSDL-to-Java code generator:

- **Zero-dependency Java 8 core (`java.base` only):** Implements 29-bit Cyphal/CAN ID coding (`CyphalCanId`), incremental CRC-16/CCITT-FALSE (`Crc16CcittFalse`), modulo-32 Transfer-ID tracking (`TransferIdCounter`), single- and multi-frame Classic CAN (8 B MTU) & CAN FD (64 B MTU with DLC zero padding) framing/reassembly (`CanTransferCodec`), and a caller-polled shared endpoint (`CyphalMessageNode`) for messages, anonymous single-frame broadcasts, and unicast service RPC.
- **Stabilized Public API:** Fluent immutable configuration via `CyphalMessageNodeLimits.builder()` / `toBuilder()`, preserved deprecated positional constructors for compatibility, unified `getReceptionTimestampNanos()` (preserving `@Deprecated getReceiveTimestampNanos()`), explicit `ServiceCall` polling documentation, and atomic `DsdlBitCodec.write` capacity checks.
- **Build-time DSDL Generator (`tools/dsdl-java-generator`):** Generates zero-allocation-serialization Java 8 types from Cyphal `.dsdl` definitions via either the Maven `:dsdl-generator` ZIP classifier (Path A) or `pip` PEP 621 packaging (`cyphal-j-dsdl-gen`, Path B).
- **Standalone Consumer Example (`examples/external-consumer/`):** Independent Maven project demonstrating custom `acme` DSDL schemas, Java 8 code generation without cloning Cyphal-J internals, and `InMemoryCanBus` pub/sub + service RPC tests.

---

## 2. Installation & Maven Dependency

### Maven Central (Post-Maintainer Publish)

> [!NOTE]
> `io.github.uvv-01:cyphal-j:0.1.0` is **not yet published to Maven Central** (see Section 8, `AUD-04`). Until published, install to your local `~/.m2` repository from source first.

```xml
<dependency>
    <groupId>io.github.uvv-01</groupId>
    <artifactId>cyphal-j</artifactId>
    <version>0.1.0</version>
</dependency>
```

### Installing Locally from Source (Pre-Central Publish)

Requires **JDK 17+** (for the build toolchain; outputs Java 8 classfiles) and Maven wrapper / **Maven 3.9.6+**:

```bash
./mvnw --batch-mode --no-transfer-progress install -DskipTests
```

For full Maven configuration, complete `pom.xml` integration, and consumer Java usage, see [`docs/development/EXTERNAL-CONSUMER.md`](../development/EXTERNAL-CONSUMER.md) and [`examples/external-consumer/`](../../examples/external-consumer/).

---

## 3. DSDL Generator Usage

External projects can run the Python >= 3.9 build-time generator via two verified paths that produce byte-identical Java sources:

### Path A — Maven `:dsdl-generator` ZIP Classifier (Recommended for Maven Builds)

Unpack `io.github.uvv-01:cyphal-j:0.1.0:zip:dsdl-generator` via `maven-dependency-plugin` (`generate-sources` phase), install its locked dependencies once, and invoke `generate.py`:

```bash
python3 -m pip install -r target/dsdl-generator/requirements.lock
python3 target/dsdl-generator/generate.py \
  --dsdl src/main/dsdl \
  --out target/generated-sources/dsdl
```

### Path B — Python PEP 621 Package (`cyphal-j-dsdl-gen` CLI)

Install from `tools/dsdl-java-generator` (or the unpacked `:dsdl-generator` directory containing `pyproject.toml`, which requires `setuptools>=68` when building from source) into a virtual environment:

```bash
python3 -m pip install ./tools/dsdl-java-generator
cyphal-j-dsdl-gen --dsdl src/main/dsdl --out target/generated-sources/dsdl
```

See [`tools/dsdl-java-generator/README.md`](../../tools/dsdl-java-generator/README.md) for `--lookup`, `--version-naming {stable,versioned}`, and supported DSDL type mapping details.

---

## 4. Compatibility Statement

| Dimension | Specification / Verified Status |
| --- | --- |
| **Target Bytecode** | Java 8 (`<maven.compiler.release>8</maven.compiler.release>`, classfile major version `52`) |
| **Runtime Module Requirement** | `java.base` only (verified with `jdeps --print-module-deps`); zero runtime external dependencies (`junit-jupiter` and `jmh-*` are strictly `test` scope) |
| **Build Toolchain** | JDK 17+ (`maven-enforcer-plugin` `[17,)`) and Maven `3.9.6+` |
| **Verified Java Runtimes** | Local OpenJDK 17 (`17.0.21.1+5-LTS`), BellSoft Liberica JDK 8 (`1.8.0_514-b05`), Liberica JDK 17; Hosted GitHub Actions JDK 8, JDK 17, JDK 21 (Ubuntu `x86_64` & Windows) |
| **DSDL Codegen Tooling (Build-Time Only)** | Python `>= 3.9`, `pydsdl==1.25.0`, `Jinja2==3.1.6` (not needed at Java runtime) |
| **Verified Transports** | `InMemoryCanBus` / `InMemoryCanDriver` (desktop/CI) and Linux SocketCAN `vcan0` interop test harness against pinned `OpenCyphal/libcanard v4.0.0` (Classic CAN & CAN FD) |

---

## 5. Known Limitations & Explicitly Deferred Scope

- **Physical CAN / CAN FD Hardware:** Not executed on physical CAN transceivers, real buses, or embedded target boards. Production hardware usage requires supplying a user-implemented `CanDriver`.
- **Native JNI / SNI Drivers:** No production native SocketCAN or RTOS `CanDriver` ships in `cyphal-j-0.1.0.jar`; the `tests/` C SocketCAN bridge is test-only harness code.
- **Embedded JVM SDKs & WCET:** MicroEJ, JamaicaVM, and Liberica MinimalVM (ARM/RISC-V) were assessed architecturally in [`research/phase-5/embedded-java-compatibility-assessment.md`](../../research/phase-5/embedded-java-compatibility-assessment.md) and remain unverified in execution; hardware worst-case execution time (WCET) is unmeasured.
- **DSDL Subset Constraints:** Unsigned/signed primitives wider than 64 bits (`uint65`+) and constructs listed as unsupported in `tools/dsdl-java-generator/README.md` are explicitly rejected at codegen time. Bounded/variable integer arrays map per the documented Java 8 codegen contract.
- **Cross-OS Reproducibility (`AUD-05`):** Artifact byte-for-byte identity is verified across two fresh clean clones on the same Linux `x86_64` / JDK `17.0.21.1` toolchain (`project.build.outputTimestamp=2026-12-07T00:00:00Z`); cross-OS or cross-JDK-vendor byte identity is not claimed.
- **Hosted CI `vcan` Runners:** `.github/workflows/vcan-interop.yml` remains manual-only (`workflow_dispatch`, unexecuted on GitHub-hosted runners); virtual-CAN verification runs on the Ubuntu 24.04 VM.

---

## 6. Verification Summary

| Suite / Check | Scope / Revision | Observed Result |
| --- | --- | --- |
| `./mvnw -B -ntp clean verify` | `0.1.0` (`b3d189b`), default profile | **PASS** — classfile v52, `jdeps = java.base`, `0` Javadoc warnings/errors, `META-INF/{LICENSE,THIRD_PARTY_NOTICES.md}` present, zero test classes in JAR |
| `./mvnw -B -ntp clean verify -Pdsdl-codegen` | `0.1.0` (`b3d189b`), OpenJDK 17, Liberica JDK 8, Liberica JDK 17 | **PASS** — `Tests run: 113, Failures: 0, Errors: 0, Skipped: 0` across all three local JDK runs |
| `examples/external-consumer/` (isolated `-Dmaven.repo.local`) | `0.1.0` (`b3d189b`), JDK 17 & Liberica JDK 8 | **PASS** — `ExternalConsumerTest` `1/1` on both JDKs; `mvn -o exec:java` printed `EXTERNAL_CONSUMER_OK` |
| Python DSDL PoC & Generator Suites (`unittest`) | `0.1.0` (`b3d189b`), Python `3.12` + `pydsdl 1.25.0` | **PASS** — `dsdl-java-poc` `11/11` tests OK; `dsdl-java-generator` `12/12` tests OK (`serAllocBytesPerOp=0`) |
| DSDL Generator Path A (ZIP) vs Path B (`pip` CLI) Parity | `0.1.0` (`b3d189b`) (`diff -ru` on `acme` schemas) | **PASS** — byte-identical outputs (`PATH_A_AND_B_MATCH_OK=0.1.0`; offline VM wheel install used `--no-build-isolation --no-deps --no-index` with system `setuptools`; live online `pip install` verified in hosted CI) |
| Cross-Clone Build Reproducibility | Two clean `git clone`s of `0.1.0` (`b3d189b`) with `./mvnw -B -ntp -o clean package -DskipTests` | **PASS** — exact byte & SHA-256 match across all 4 release artifacts |
| SocketCAN `vcan0` Step 3.9 Interop (`libcanard v4.0.0`) | `0.1.0` (`b3d189b`), Ubuntu `vcan0` | **PASS** — `Cases A–F` (`6/6`) |
| SocketCAN `vcan0` Phase 4 Classic CAN Conformance | `0.1.0` (`b3d189b`), Ubuntu `vcan0` | **PASS** — `p4_case_01a`..`p4_case_06` (`9/9`) |
| SocketCAN `vcan0` Phase 4 CAN FD Conformance | `0.1.0` (`b3d189b`), Ubuntu `vcan0` MTU `72+` | **PASS** — `p4_fd_case_01`..`p4_fd_case_04` (`4/4`) |
| Hosted GitHub Actions `Java CI` | `0.1.0-rc.1` ([Run `#47988880611`](https://github.com/uvv-01/cyphal-j/actions/runs/47988880611)) & `0.1.0` `e013390` ([Run `#47992362128`](https://github.com/uvv-01/cyphal-j/actions/runs/47992362128)) | **`7/7` jobs PASS** on both runs (JDK 8/17/21, Windows wrapper, Ubuntu + Windows DSDL + Path B CLI, External Consumer JDK 17 & 8) |
| Signed Central Bundle (`-Prelease`, `-DskipUpload=true`) | `0.1.0` working tree (`pom.xml` with `central-publishing-maven-plugin:0.12.0` + `A31D1390FDCFCA16`) | **PASS** — `central-bundle.zip` (`30` files; outer ZIP size varies slightly with GPG signing timestamps), `5/5` detached `.asc` signatures verified in an isolated public-key keyring, `20/20` checksums matched |

---

## 7. Artifact Inventory & SHA-256 Checksums (`0.1.0`)

Verified from the locally signed Central bundle (`target/central-publishing/central-bundle.zip`, `30` files total under `io/github/uvv-01/cyphal-j/0.1.0/`) on Ubuntu 24.04 x86_64 / OpenJDK `17.0.21.1+5-LTS` with GPG key `A31D1390FDCFCA16`. The outer `central-bundle.zip` staging container size varies slightly across rebuilds because GPG `.asc` signatures embed per-run signing timestamps; all five release artifacts below are byte-identical:

| Artifact | Size (bytes) | Verified SHA-256 (`central-bundle.zip`) |
| --- | --- | --- |
| `cyphal-j-0.1.0.pom` | `11985` | `718581bd24b6adc60eddbf0c1de76ad1dcdb337c6d2d670eb48dd46eae01c989` |
| `cyphal-j-0.1.0.jar` | `91416` | `4460c0743946c1db54f04f79b18d58c119029d2c8265e3f6af72dc0bb9359b39` |
| `cyphal-j-0.1.0-sources.jar` | `52101` | `9f681dc1254f84eada450fe60877d44ee4c70e718f01064cbf8329b8cc88b3de` |
| `cyphal-j-0.1.0-javadoc.jar` | `244932` | `15bfd2d22ef50eaf6795ebd37b61dd104565d7a3c4eb78e224455ebf1f52777a` |
| `cyphal-j-0.1.0-dsdl-generator.zip` | `22538` | `a6b65e2a5ea2f5df0a450e3275d51a0508abed3b9a3593ac9b0e6836271898c4` |

*(Note: each artifact above is paired in `central-bundle.zip` with its `833`-byte `.asc` GPG signature and `.md5`/`.sha1`/`.sha256`/`.sha512` checksum files; see [`research/audit/AUD-04-gpg-signing-report.md`](../../research/audit/AUD-04-gpg-signing-report.md). Cross-clone reproducibility for `-dsdl-generator.zip` depends on uniform git checkout POSIX permissions.)*

`cyphal-j-0.1.0-dsdl-generator.zip` contents (10 files): `LICENSE`, `THIRD_PARTY_NOTICES.md`, `README.md`, `__init__.py`, `generate.py`, `pyproject.toml`, `requirements.in`, `requirements.lock`, `templates/structure.java.j2`, `templates/union.java.j2`.

---

## 8. Release Checklists (Maintainer Execution Only)

### A. Git Tagging Instructions (Run Only After Final Branch Review)

```bash
git fetch origin
git checkout research/step-3.9-virtual-can # or merge to main per maintainer release policy
git tag -a v0.1.0 -m "Cyphal-J 0.1.0"
git push origin v0.1.0
```

### B. Maven Central Deployment Checklist (`AUD-04` Gate)

1. [x] Sign in to [Sonatype Central Portal](https://central.sonatype.com/) as maintainer (`uvv-01`) and verify namespace `io.github.uvv-01` (maintainer-confirmed; token `cyphal-j-release` configured in encrypted `~/.m2/settings.xml`).
2. [x] Generate/locate maintainer GPG key pair (`A31D1390FDCFCA16`), distribute public key (`keyserver.ubuntu.com` verified), and confirm local signing works:
   ```bash
   ./mvnw --batch-mode --no-transfer-progress clean verify -Prelease
   ```
3. [x] Confirm `.asc` signatures and MD5/SHA-1/SHA-256/SHA-512 checksums exist and verify for `cyphal-j-0.1.0.pom`, `cyphal-j-0.1.0.jar`, `-sources.jar`, `-javadoc.jar`, and `-dsdl-generator.zip`.
4. [x] Stage and validate local Central Portal deployment bundle (`central-publishing-maven-plugin:0.12.0` with `skipUpload=true` -> `target/central-publishing/central-bundle.zip`).
5. [ ] Commit final `pom.xml` / doc updates, set `<scm><tag>v0.1.0</tag>` if desired, run `./mvnw --batch-mode --no-transfer-progress clean deploy -Prelease` (`autoPublish=false`), inspect deployment in Central Portal **Validated** state, publish, and confirm resolution from `https://repo1.maven.org/maven2/`.
6. [ ] Update `examples/external-consumer/` / `docs/development/EXTERNAL-CONSUMER.md` if desired once Maven Central artifacts are live.

### C. GitHub Release Description (Draft)

```markdown
## Cyphal-J 0.1.0

Pure Java 8 Cyphal/CAN v1.0 protocol core (`java.base`-only, zero runtime dependencies) and deterministic build-time PyDSDL-to-Java code generator.

### Highlights
- 29-bit Cyphal/CAN ID encoding/decoding, CRC-16/CCITT-FALSE, Transfer-ID tracking, Classic CAN & CAN FD multi-frame transport (`CanTransferCodec`, `CyphalMessageNode`).
- Fluent `CyphalMessageNodeLimits.builder()`, unified `getReceptionTimestampNanos()`, zero-runtime-dependency `cyphal-j-0.1.0.jar`.
- Standalone DSDL generator distribution (`cyphal-j-0.1.0-dsdl-generator.zip` and PEP 621 `cyphal-j-dsdl-gen` CLI) plus independent Maven consumer example in `examples/external-consumer/`.
- Verified across OpenJDK/Liberica JDK 8, 17, 21 (`113/113` JUnit tests under `-Pdsdl-codegen`), Python PoC/generator suites (`11/11`, `12/12`), and Ubuntu SocketCAN `vcan0` interoperability vs `OpenCyphal/libcanard v4.0.0` (Classic CAN `6/6` + `9/9`, CAN FD `4/4`).

### Verification Scope & Deferrals
Verified for software simulation (`InMemoryCanBus`), desktop/VM JVMs, and Linux SocketCAN `vcan0`. Physical CAN/CAN-FD controllers & transceivers, native JNI/SNI `CanDriver`, embedded hardware targets, Embedded JVMs (MicroEJ, JamaicaVM, Liberica MinimalVM), and hardware WCET remain deferred.

### Artifacts & Checksums (SHA-256)
- `cyphal-j-0.1.0.pom`: `718581bd24b6adc60eddbf0c1de76ad1dcdb337c6d2d670eb48dd46eae01c989`
- `cyphal-j-0.1.0.jar`: `4460c0743946c1db54f04f79b18d58c119029d2c8265e3f6af72dc0bb9359b39`
- `cyphal-j-0.1.0-sources.jar`: `9f681dc1254f84eada450fe60877d44ee4c70e718f01064cbf8329b8cc88b3de`
- `cyphal-j-0.1.0-javadoc.jar`: `15bfd2d22ef50eaf6795ebd37b61dd104565d7a3c4eb78e224455ebf1f52777a`
- `cyphal-j-0.1.0-dsdl-generator.zip`: `a6b65e2a5ea2f5df0a450e3275d51a0508abed3b9a3593ac9b0e6836271898c4`
```

### D. Zenodo Archival Checklist (Optional Academic / Citation Archive)

1. [ ] Connect GitHub account (`uvv-01`) to [Zenodo](https://zenodo.org/) and toggle archival **ON** for `uvv-01/cyphal-j` **before** publishing GitHub release `v0.1.0`.
2. [ ] Create GitHub Release from tag `v0.1.0` attaching the 4 artifacts and SHA-256 sums (`.sha256` file if desired).
3. [ ] Verify Zenodo creates the archived snapshot, inspect metadata (title, author `Yuvraj Singh`, Apache-2.0 license, version `0.1.0`, keywords), and optionally add the resulting Zenodo DOI badge to `README.md` / `CITATION.cff` in a follow-up commit.
