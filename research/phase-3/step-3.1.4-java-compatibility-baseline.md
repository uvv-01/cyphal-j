# Step 3.1.4 — Java Compatibility Baseline

**Project:** Cyphal-J  
**Decision:** Java 8 minimum for the portable core  
**Status:** Decision recorded; implementation verification pending  
**Verdict:** CONDITIONAL GO

## Objective

Choose a minimum Java language, API and bytecode baseline that balances reusable JVM portability with Embedded Java constraints, without pretending that all embedded runtimes support the same Java profile.

## Evidence reviewed

- Existing Step 2.6 generator PoC currently documents compilation with `javac --release 17`; this does not prove Java 8 compatibility.
- The MicroEJ runtime guide documents a constrained runtime profile and Java Language Specification version 7 limitations. SDK 6 lambda support is described with version/architecture prerequisites; it is not evidence that the full Java SE 8 API or arbitrary Java 8 bytecode is supported.
- BellSoft lists Liberica JDK for Embedded builds for Java 8 and newer Java release families, with actual OS/CPU availability depending on the build.
- JamaicaVM product material describes supported embedded operating systems and Java capabilities, but the exact bytecode/API release for a particular target configuration needs vendor confirmation.
- The project has not selected a runtime, board, CPU, operating system or CAN controller.

Official documentation reviewed:
- MicroEJ runtime: https://docs.microej.com/en/latest/ApplicationDeveloperGuide/runtime.html
- MicroEJ SDK 6 installation: https://docs.microej.com/en/latest/SDK6UserGuide/install.html
- Liberica JDK for Embedded: https://bell-sw.com/libericajdk-for-embedded/
- JamaicaVM: https://www.aicas.com/products-services/jamaicavm/
- Java SE 8 compatibility guide: https://www.oracle.com/java/technologies/javase/8-compatibility-guide.html
- Maven Compiler Plugin: https://maven.apache.org/plugins/maven-compiler-plugin/

## Decision

Adopt Java 8 as the minimum Java SE source/API and class-file compatibility baseline for the portable Cyphal-J core.

- Compile portable production and generated sources with Maven Compiler Plugin `release=8`.
- Java 8 class-file major version is 52.
- Use JDK 17 or newer for development/CI; initially test on JDK 17 and 21.
- Keep core APIs conservative and avoid Java 9+ APIs/features, Java modules, records, sealed classes, pattern matching and `var`.
- Keep runtime-specific native bridges and OS APIs in adapters.
- Build-time Python/PyDSDL/Jinja2 dependencies must not enter the Java runtime.
- Apply the same Java 8 source/API baseline to generated DSDL classes.

## Runtime compatibility matrix

| Candidate | Java 8 core baseline assessment | Evidence / condition |
|---|---|---|
| Liberica JDK Embedded | Plausible GO candidate | Java 8 embedded builds are listed; validate exact architecture, OS package and CAN path on chosen hardware. |
| JamaicaVM | Conditional | Confirm supported class-file level, API profile and exact runtime/OS configuration with vendor. |
| MicroEJ | Not covered by this baseline | Current runtime documentation describes Java 7 language/runtime limitations and a restricted API profile. Requires a separate SDK/Architecture-specific compatibility spike. |

Java 8 is selected as a pragmatic portable-core floor, not as a claim that every target supports it. If MicroEJ becomes the chosen target, do not silently lower or fork the core. First test its compiler/linker and API profile against a named SDK/Architecture version and make a separate architecture decision.

## Verification still required

1. Recompile the Step 2.6 generated classes and helper using `javac --release 8`.
2. Verify generated class files have major version 52.
3. Execute on an actual Java 8 runtime where available; distinguish execution proof from compile-time API compatibility.
4. Add Maven configuration with explicit `release=8`.
5. Test on JDK 17 and 21.
6. Run separate MicroEJ and JamaicaVM compatibility spikes if either runtime is selected.

The assistant environment currently has OpenJDK 21.0.12.1 and javac 21.0.12. Maven is not installed. No project build or PoC Java 8 test was executed in this step. This is a decision/documentation step only.

## Non-claims

This decision establishes no embedded runtime compatibility, board support, CAN driver support, protocol conformance, memory bound, determinism, performance or real-time behavior.

## Outcome

Java 8 is the adopted portable-core working baseline. Runtime-specific compatibility remains gated by actual toolchain and target testing. Step 3.1.4 is complete as a decision step; implementation of the baseline belongs to the later Maven foundation work in Step 3.1.
