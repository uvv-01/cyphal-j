# Phase 4 DSDL Conformance Audit & Feature Classification

## 1. Independent Oracle Verification (`PyDSDL 1.25.0`)

Verified build-time generator [`tools/dsdl-java-generator/generate.py`](../../tools/dsdl-java-generator/generate.py) and runtime [`DsdlBitCodec`](../../src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java) against `PyDSDL 1.25.0` (`pydsdl.read_namespace`) and `--release 8` bytecode compilation:

- [`test_generator.py`](../../tools/dsdl-java-generator/tests/test_generator.py) (`4` tests): PyDSDL reference byte vectors (`float16/32/64`, `uint1..64`, `int2..64`, booleans, void padding, variable/fixed arrays, nested composites, `@union`, services), deterministic regeneration, Java 8 `--release 8` execution (`major version: 52`), Java identifier mangling + collision rejection, union padding rejection.
- [`test_conformance_audit.py`](../../tools/dsdl-java-generator/tests/test_conformance_audit.py) (`2` tests) + [`DsdlConformanceVerification.java`](../../tools/dsdl-java-generator/tests/java/DsdlConformanceVerification.java): empty `@sealed` (`0` bytes) and `@extent` delimited composites, nested multi-segment DSDL packages (`subns.node`), Cyphal Â§3.7.4 implicit zero-extension on short payloads, Cyphal Â§3.7.4 delimited forward version evolution (`+4` extension bytes inside nested delimited field skipped before parent tail fields), `@union` containing empty/delimited/boolean-array variants, malformed length/tag/delimiter rejection, compatible minor versions, and `uint65` rejection.
- [`test_constants_and_versions.py`](../../tools/dsdl-java-generator/tests/test_constants_and_versions.py) (`2` tests) + [`ConstantsAndVersionsVerification.java`](../../tools/dsdl-java-generator/tests/java/ConstantsAndVersionsVerification.java): Cyphal `uavcan.node.Health.1.0`, `Mode.1.0`, and `Heartbeat.1.0` constants + exact Â§4.2.3 serialized frame bytes (`00 00 00 00 00 01 A1`), `bool` / `uint8` ASCII char (`'A'`, `'\n'`) / `uint64` max (`0xFFFFFFFFFFFFFFFFL`) / `int64` `Long.MIN_VALUE`..`Long.MAX_VALUE` / `float16` / `float32` / `float64` boundary constants, `@union` constants, simultaneous `Foo.1.0` + `Foo.1.1`, cross-references (`Wrapper_1_0` -> `Foo_1_0`, `Wrapper_1_1` -> `Foo_1_1`, `MixedConsumer` -> both, `Svc_1_0`/`Svc_1_1`), constant/field/built-in collision rejection, non-scalar constant rejection, and genuine versioned class-name collision rejection (`Foo_1_0` vs `Foo.1.0/1.1`).
- End-to-end transport integration ([`DsdlTransportIntegrationTest`](../../src/dsdl-integration-test/java/io/github/cyphalj/dsdl/DsdlTransportIntegrationTest.java) via `-Pdsdl-codegen` and live `vcan0` [`Phase4ConformanceRunner`](../../tests/conformance/java/io/github/cyphalj/interop/Phase4ConformanceRunner.java) `p4_case_05`): DSDL-generated requests/responses, unions, and evolved delimited payloads exchanged over `CyphalMessageNode` and against pinned `libcanard v4.0.0` C peer (independently packing/unpacking little-endian unaligned DSDL bits).

## 2. Java Naming and Simultaneous Version Disambiguation Rule

- **Single-version types:** When a DSDL `full_name` (`namespace.ShortName`) appears with only one `(major, minor)` version in the generation invocation, the generated class keeps the simple unversioned name `<package>.<TypeName>` (preserving backward compatibility with existing single-version consumers and tests).
- **Simultaneous multiple versions (`Foo.1.0`, `Foo.1.1`, or `Foo.1.0`, `Foo.2.0`):** `_collect_versions(...)` collects all transitive `(major, minor)` versions across parsed namespaces and service requests/responses before emitting code. Any `full_name` with more than one version deterministically appends `_<major>_<minor>` (`Foo_1_0`, `Foo_1_1`, `Svc_1_0Request`, `Svc_1_0Response`), updates every field/reference across nested types and services consistently, and throws `ValueError` if any resulting Java `(package, class)` collides with another type name.

## 3. Classification of DSDL v1.0 Features

### 3.1 Supported and Verified (Current Scope)
- Boolean (`bool`), unsigned integers (`uint1..uint64`), signed integers (`int2..int64`), IEEE-754 floats (`float16`, `float32`, `float64`) including subnormal/`-0.0`/`NaN`/`Inf` round-trips
- Non-byte-aligned / cross-byte bit fields (`DsdlBitCodec`) and `void1..void64` padding in structures
- DSDL `Constant` declarations (`bool`, `int`/`uint` 1â€“64b including `uint8` ASCII char literals converted by PyDSDL, `float16`/`32`/`64` literals) emitted as Java `public static final` members in both structures and unions, with strict collision & type validation
- Simultaneous compatible minor/major versions (`Foo_1_0`, `Foo_1_1`) preserving version identity and cross-references cleanly without breaking single-version names
- Fixed (`T[N]`) and variable (`T[<=N]`) arrays of primitives, booleans, and nested `@sealed`/`@extent` composites
- Empty composites (`@sealed` and `@extent`), delimited 32-bit length headers with Â§3.7.4 forward-evolution skipping, and Â§3.7.4 implicit zero-extension on short payloads
- `@union` composites (8/16/32-bit tags) with immutable typed static factory constructors and tag-range validation
- Service request/response composite generation (`<Name>Request`, `<Name>Response`)
- Nested namespaces (`uavcan/node/...`), Java keyword / `Object` member mangling, and fail-fast collision rejection
- Pure Java 8 (`--release 8`, `java.base` only) generated classes with zero runtime Python/PyDSDL/Jinja2 dependency

### 3.2 Required for Current Project Scope
- Bit-accurate Classic CAN & CAN FD transport integration for messages, services, regulated `uavcan.node.Heartbeat`-class types with constants, and compatible minor versions: **PASS** (`-Pdsdl-codegen`, `DsdlTransportIntegrationTest`, `test_constants_and_versions.py`, `p4_case_05`).

### 3.3 Important Future Work (Remaining Limitations â€” Explicitly Tracked)
1. **Ergonomic `uint8[...]` / UTF-8 `byte[]` accessors:** Variable/fixed `uint8[]` arrays map uniformly to `long[]`, requiring explicit masking to/from `byte[]`.
2. **In-place / zero-allocation buffer reuse:** Current `serialize()` / nested array slicing allocates per nested composite (`~1.2â€“3.4 KB/op` observed in Phase 3 JMH node runs); worth optimizing if an embedded RTSJ/MCU target restricts allocation rates.
3. **Runtime saturation/truncation constructor helpers:** Java constructors strictly validate `[min, max]` and throw `IllegalArgumentException` rather than clamping (`saturated`) or masking (`truncated`) out-of-range caller values at TX time.

### 3.4 Explicitly Out of Scope
- Runtime DSDL schema loading or interpretation on target JVM (excluded by `ADR-010`).
- Non-scalar DSDL constant types (`InvalidTypeError` in Cyphal DSDL / PyDSDL) or `> 64`-bit integer / `float128` primitives.
- `void` padding inside `@union` definitions (rejected by Cyphal DSDL / `pydsdl`).
- Legacy Cyphal/UAVCAN v0 (`canard` v0) or Cyphal v1.1 transport semantics.
## Phase 4.1 Update — Generator Stabilization & Zero-Slice Serialization

Following the independent technical audit, the DSDL generator (`tools/dsdl-java-generator/`) was stabilized without breaking existing single-version APIs:
1. **Internal identifier isolation (Fix 5):** Generated method parameters (`_cj_source`, `_cj_destination`, `_cj_byteOffset`, `_cj_byteLength`) and local variables (`_cj_*`) no longer share unprefixed names with DSDL fields such as `source`, `bitOffset`, `destination`, `offset`, `length`, `value`, `result`, and `buffer` (`test_field_collisions.py`).
2. **Stable multi-version naming (Fix 6):** `--version-naming stable` (default) retains `<Type>` for the lowest `(major, minor)` version so adding `1.1` alongside `1.0` does not rename existing `1.0` classes; `--version-naming versioned` explicitly generates `<Type>_<major>_<minor>` for all versions (`test_stable_multi_version_naming.py`).
3. **Zero-slice nested ser/deser (Fix 8):** Generated types emit `serializeTo(byte[], int)` and `deserialize(byte[], int, int)` using bounded `DsdlBitCodec.read(source, sourceEndByte, ...)`, eliminating intermediate `serialize()` buffers and $O(N^2)$ `Arrays.copyOfRange` tail slicing while keeping `long[]` field signatures intact for API compatibility (`test_allocation_and_zero_slice.py`).
4. **Documentation accuracy (Fix 9):** Corrected `tools/dsdl-java-generator/README.md` to reflect actual `DsdlBitCodec.read`/`write` boolean encoding, strict `[min, max]` validation (no automatic saturation cast-mode), and active CAN FD transport support.
