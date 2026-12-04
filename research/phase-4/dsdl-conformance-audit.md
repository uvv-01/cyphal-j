# Phase 4 DSDL Conformance Audit & Feature Classification

## 1. Independent Oracle Verification (`PyDSDL 1.25.0`)

Verified build-time generator [`tools/dsdl-java-generator/generate.py`](../../tools/dsdl-java-generator/generate.py) and runtime [`DsdlBitCodec`](../../src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java) against `PyDSDL 1.25.0` (`pydsdl.read_namespace`) and `--release 8` bytecode compilation:

- [`test_generator.py`](../../tools/dsdl-java-generator/tests/test_generator.py) (`4` tests): PyDSDL reference byte vectors (`float16/32/64`, `uint1..64`, `int2..64`, booleans, void padding, variable/fixed arrays, nested composites, `@union`, services), deterministic regeneration, Java 8 `--release 8` execution (`major version: 52`), Java identifier mangling + collision rejection, union padding rejection.
- [`test_conformance_audit.py`](../../tools/dsdl-java-generator/tests/test_conformance_audit.py) (`2` tests) + [`DsdlConformanceVerification.java`](../../tools/dsdl-java-generator/tests/java/DsdlConformanceVerification.java): empty `@sealed` (`0` bytes) and `@extent` delimited composites, nested multi-segment DSDL packages (`subns.node`), Cyphal Â§3.7.4 implicit zero-extension on short payloads, Cyphal Â§3.7.4 delimited forward version evolution (`+4` extension bytes inside nested delimited field skipped before parent tail fields), `@union` containing empty/delimited/boolean-array variants, malformed length/tag/delimiter rejection, multi-version collision rejection, and `uint65` rejection.
- End-to-end transport integration ([`DsdlTransportIntegrationTest`](../../src/dsdl-integration-test/java/io/github/cyphalj/dsdl/DsdlTransportIntegrationTest.java) via `-Pdsdl-codegen` and live `vcan0` [`Phase4ConformanceRunner`](../../tests/conformance/java/io/github/cyphalj/interop/Phase4ConformanceRunner.java) `p4_case_05`): DSDL-generated requests/responses, unions, and evolved delimited payloads exchanged over `CyphalMessageNode` and against pinned `libcanard v4.0.0` C peer (independently packing/unpacking little-endian unaligned DSDL bits).

## 2. Classification of DSDL v1.0 Features

### 2.1 Supported and Verified (Current Scope)
- Boolean (`bool`), unsigned integers (`uint1..uint64`), signed integers (`int2..int64`), IEEE-754 floats (`float16`, `float32`, `float64`) including subnormal/`-0.0`/`NaN`/`Inf` round-trips
- Non-byte-aligned / cross-byte bit fields (`DsdlBitCodec`) and `void1..void64` padding in structures
- Fixed (`T[N]`) and variable (`T[<=N]`) arrays of primitives, booleans, and nested `@sealed`/`@extent` composites
- Empty composites (`@sealed` and `@extent`), delimited 32-bit length headers with Â§3.7.4 forward-evolution skipping, and Â§3.7.4 implicit zero-extension on short payloads
- `@union` composites (8/16/32-bit tags) with immutable typed static factory constructors and tag-range validation
- Service request/response composite generation (`<Name>Request`, `<Name>Response`)
- Nested namespaces (`ns/sub/...`), Java keyword / `Object` member mangling, and fail-fast collision rejection
- Pure Java 8 (`--release 8`, `java.base` only) generated classes with zero runtime Python/PyDSDL/Jinja2 dependency

### 2.2 Required for Current Project Scope
- Bit-accurate Classic CAN Cyphal v1.0 transport framing integration for application/test messages and service requests/responses: **SATISFIED** (`-Pdsdl-codegen`, `DsdlTransportIntegrationTest`, `p4_case_05`).

### 2.3 Important Future Work (Not Yet Supported â€” Explicitly Tracked)
1. **DSDL Constant emission (`uint8 FOO = 42`):** `generate.py` currently skips `pydsdl.Constant` attributes (wire serialization is unaffected, but Cyphal regulated schemas such as `uavcan.node.Heartbeat.1.0` rely on symbolic constants such as `HEALTH_NOMINAL`).
2. **Simultaneous minor/major DSDL versions (`Foo.1.0` and `Foo.1.1`):** Currently rejected explicitly with `ValueError` because generated Java class names omit `_1_0` / `_1_1` version suffixes.
3. **Ergonomic `uint8[...]` / UTF-8 `byte[]` accessors:** Variable/fixed `uint8[]` arrays currently map uniformly to `long[]`, requiring explicit masking to/from `byte[]`.
4. **In-place / zero-allocation buffer reuse:** Current `serialize()` / nested array slicing allocates per nested composite (`~1.2â€“3.4 KB/op` observed in Phase 3 JMH node runs), safe for HotSpot but worth reviewing if an RTSJ/MCU target restricts heap churn.
5. **Runtime saturation/truncation constructor helpers:** Java constructors strictly validate `[min, max]` and throw `IllegalArgumentException` rather than clamping (`saturated`) or masking (`truncated`) out-of-range caller values at TX time.

### 2.4 Explicitly Out of Scope
- Runtime DSDL schema loading or interpretation on target JVM (excluded by `ADR-010`).
- Primitive integer widths `> 64` bits or `float128`.
- `void` padding inside `@union` definitions (rejected by Cyphal DSDL / `pydsdl`).
- Legacy Cyphal/UAVCAN v0 (`canard` v0) or experimental Cyphal v1.1 transport semantics.
