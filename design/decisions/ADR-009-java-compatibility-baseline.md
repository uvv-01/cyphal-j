# ADR-009 — Java Compatibility Baseline

- **Status:** Accepted as the Phase 3 working baseline; runtime-specific validation remains open
- **Date:** 1 December 2026
- **Decision owner:** Yuvraj Singh
- **Related project:** Cyphal-J

## Context

Cyphal-J is intended to be a reusable Java protocol library with an Embedded Java evaluation path. The project has not selected a final runtime or board. Candidate environments differ materially:

- Liberica JDK for Embedded offers OpenJDK-based embedded builds for Java 8, 11, 17, 21 and 25, with architecture and package availability depending on the particular build.
- JamaicaVM advertises support for standard Java APIs and embedded Linux, QNX and VxWorks configurations, with custom combinations available. The exact supported Java release, bytecode level, API profile and target configuration must be confirmed with the vendor for any selected target.
- MicroEJ's current runtime documentation describes Java Language Specification version 7 with limitations. Its SDK 6 documentation separately describes Java lambda support subject to SDK 6 and Architecture 8.0.0 or higher. Its runtime uses a constrained embedded API profile rather than the complete Java SE API. The SDK's host JDK requirement is not the same thing as the language/bytecode/API level supported by the device runtime.

The existing DSDL PoC was compiled with `javac --release 17`. That proves the recorded Java 17 compilation path only; it does not prove Java 8 compatibility or compatibility with any Embedded Java runtime.

## Decision

Adopt **Java 8 as the minimum Java SE source/API and class-file compatibility baseline for the portable Cyphal-J core**, subject to the verification gates below.

- Compile the portable core against Java 8 APIs and emit Java 8-compatible class files (class-file major version 52).
- Use the Maven Compiler Plugin's `release` setting rather than independently setting `source` and `target`. With a JDK 9+ compiler, `--release 8` constrains language features, class-file target and the documented Java 8 platform API surface.
- The normal development/CI JDK baseline should be JDK 17 or newer LTS, with CI coverage on JDK 17 and 21 initially. The runtime minimum and build JDK minimum are deliberately different.
- Keep the protocol core conservative: avoid optional Java SE APIs that are not needed for Cyphal, reflection-heavy mechanisms, dynamic class loading, and assumptions about desktop/server facilities. Prefer small, explicit interfaces and bounded data structures.
- Generated Java types must obey the same Java 8 source/API baseline. The build-time Python/PyDSDL/Jinja2 generator remains a development tool and must not become a runtime dependency.
- Do not use Java 9+ modules, records, sealed classes, pattern matching, `var`, or later APIs in the portable core.
- Keep runtime/platform-specific code behind adapters. Do not contaminate the protocol core with JNI, MicroEJ SNI, OS, or vendor-specific APIs.

## Why Java 8

Java 8 is the compromise between broad JVM portability and avoiding the substantial constraints of a Java 7-only source baseline. It supports the language and library features needed for a conventional reusable library while remaining available in embedded OpenJDK distributions. Java 8 class files are not executable on a Java 7 runtime; therefore this decision intentionally does not claim compatibility with every MicroEJ configuration.

Java 17 or 21 as the minimum runtime would unnecessarily exclude older embedded OpenJDK deployments and increase the barrier to evaluation. Conversely, Java 7 would constrain the public API and implementation style significantly and would not provide the ordinary Java SE 8 API baseline. We do not select Java 25 simply because it is a current LTS release: the embedded target matrix is more important than newest-language adoption.

## Runtime compatibility consequences

### Liberica JDK for Embedded

Java 8 is within BellSoft's listed embedded build families. This makes it a plausible first compatibility target, but not a guarantee for every CPU/OS combination. The actual architecture, OS image, JDK package, CAN API and driver must be verified on the selected hardware.

### JamaicaVM

Java 8 is a conservative JVM-era baseline, but the current public product pages do not establish the exact supported bytecode/API release for every JamaicaVM target configuration. Confirm the exact JamaicaVM version, supported class-file version, Java API set, compiler/toolchain and native CAN integration with a vendor-supported evaluation before making a compatibility claim.

### MicroEJ

MicroEJ is **not covered by the Java 8 compatibility claim** in this ADR. Its documented Java 7 language/runtime profile and constrained APIs create a real compatibility gap. SDK 6 lambda support does not, by itself, establish that arbitrary Java 8 class files or the full Java SE 8 API can be used.

If MicroEJ remains a target, conduct a separate compatibility spike against a named SDK and Architecture version. Determine whether the portable core can be compiled/linked by SOAR, which Java 8 bytecode constructs and APIs are accepted, and whether a separately maintained restricted source set or adapter is needed. Do not fork the protocol semantics or weaken the main core baseline without evidence and a new decision record.

## Required implementation rules

1. The root Maven build must set the compiler release explicitly to 8; never rely on Maven/compiler defaults.
2. Add a compatibility test that compiles all portable production and generated sources against Java 8 APIs using a JDK 9+ compiler and verifies class-file major version 52.
3. Run the test suite on JDK 17 and 21. Where feasible, add an actual Java 8 runtime execution job; if unavailable, record that compilation compatibility is not runtime execution proof.
4. Keep test-only tooling separate where it requires a newer Java version. Document any such requirement.
5. Add API compatibility checks before publishing releases so later changes do not silently raise the minimum runtime.
6. Test generated DSDL sources at the same release level as handwritten core sources.
7. For each Embedded Java runtime, maintain a matrix of runtime version, OS, CPU, class-file support, API profile, threading model, memory behavior, native bridge and test evidence.

## Verification gates and limitations

This ADR is a design decision, not a completed compatibility test. Before declaring the baseline implemented:

- Recompile the Step 2.6 generated Java and helper against `--release 8`; the earlier `--release 17` result is insufficient.
- Execute the resulting classes on an actual Java 8 runtime, or explicitly record why only compile-time API compatibility has been verified.
- Confirm that the planned Maven Compiler Plugin version supports the chosen JDK and `release` configuration.
- Ensure no Java 9+ APIs or language features enter the portable core.
- Perform separate MicroEJ and JamaicaVM compatibility spikes if either is selected for evaluation.

No runtime, board, CAN controller, or Embedded Java vendor is selected by this ADR. No conformance, determinism, memory bound, performance, or hardware support is claimed.

## Consequences

**Positive:** a clear and testable minimum runtime; a familiar Java SE baseline; generated and handwritten code share one compatibility target; the build can run on newer LTS JDKs without silently raising the emitted class-file/API level.

**Trade-off:** Java 8 excludes Java 7-only runtimes from direct compatibility. MicroEJ remains an unresolved candidate and requires a dedicated spike. JamaicaVM compatibility still requires configuration-specific confirmation.

## References

- MicroEJ Runtime: https://docs.microej.com/en/latest/ApplicationDeveloperGuide/runtime.html
- MicroEJ SDK 6 installation requirements: https://docs.microej.com/en/latest/SDK6UserGuide/install.html
- JamaicaVM product/platform information: https://www.aicas.com/products-services/jamaicavm/
- Liberica JDK for Embedded: https://bell-sw.com/libericajdk-for-embedded/
- Oracle Java SE 8 compatibility guide: https://www.oracle.com/java/technologies/javase/8-compatibility-guide.html
- Apache Maven Compiler Plugin: https://maven.apache.org/plugins/maven-compiler-plugin/
- Maven Compiler Plugin `--release` guidance: https://maven.apache.org/plugins/maven-compiler-plugin-4.x/examples/set-compiler-release.html
