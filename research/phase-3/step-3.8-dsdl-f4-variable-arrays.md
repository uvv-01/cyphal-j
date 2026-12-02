# Step 3.8 F4: Bounded Variable-Length Primitive Integer Arrays in DSDL PoC

**Author:** Yuvraj Singh

**Date:** 2026-12-02

**Status:** Implemented and verified in the standalone DSDL-to-Java PoC (Step 3.8 increment F4)

## Goal

Extend `tools/dsdl-java-poc/` beyond F3 (`FixedArrays.1.0.dsdl`) to support Cyphal v1.0 bounded variable-length arrays of 1-bit-aligned signed and unsigned primitive integers up to 32 bits (`VariableArrays.1.0.dsdl`), with implicit unsigned length prefixes, defensive-copy Java accessors, and dynamic serialized sizes, while keeping F1/F2/F3 generated Java unchanged.

## PyDSDL AST Findings (`pydsdl 1.25.0`)

Inspected `VariableArrays.1.0.dsdl` (`uint3 head`, `int5[<=4] small_signed`, `uint12[<=3] crossing_unsigned`, `uint32[<=2] wide_unsigned`, `int32[<=1] single_signed_32`, `uint1[<=256] many_bits`, `uint4 tail`):

- `pydsdl.VariableLengthArrayType` exposes `capacity`, `element_type`, `length_field_type` (implicit truncated `uint8`, `uint16`, `uint32`, or `uint64` prefix whose `.bit_length` matches Cyphal v1.0 length-prefix sizing), `alignment_requirement == 1`, and `bit_length_set`.
- `pydsdl.serialize` writes each array's unsigned length prefix (LSB-first) immediately before its `length` elements packed sequentially with no inter-element byte padding, and `pydsdl.deserialize` implicitly zero-extends missing trailing bits, ignores excess trailing bytes, and raises `ArrayLengthError` (`SerDesError`) if the encoded length exceeds `capacity`.

## Design & Java Representation

- Generator ([generate.py](../../tools/dsdl-java-poc/generate.py)) maps `@sealed` structures containing primitive integer fields (`uint1..uint32`, `int2..int32`), fixed-length integer arrays (`T[N]`), and bounded variable-length integer arrays (`T[<=N]`, `1 <= N <= 2^31 - 1`), computing `min_serialized_size`, `max_serialized_size`, and reserving `"serializedSize"` alongside `Object` and existing method names.
- Template ([structure.java.j2](../../tools/dsdl-java-poc/templates/structure.java.j2)) keeps fixed-size types (`FixedPrimitives`, `NonAligned`, `FixedArrays`) identical (`SERIALIZED_SIZE`) and generates for variable-size types (`VariableArrays`):
  - `MIN_SERIALIZED_SIZE` (`7`) and `MAX_SERIALIZED_SIZE` (`58`) constants plus dynamic `serializedSize()`.
  - `private final long[]` storage with defensive-copy constructor inputs and `<field>()` accessors.
  - Bounds validation enforcing non-null arrays, `0 <= length <= capacity`, and per-element `[min, max]` ranges; `deserialize()` validates `Long.compareUnsigned(encodedLength, capacity) <= 0` before allocating and reading elements.
  - Serializes/deserializes the implicit unsigned length prefix (`8`/`16`/`32`/`64`-bit via `BitCodec`) immediately before `length` elements LSB-first.

## Scope Exclusions

Arrays of `bool`, floats, `>32`-bit integers, nested arrays/composites, capacities `> 2^31 - 1`, `void` padding, unions, delimited (`@extent`) types, services, Maven codegen integration, and CAN runtime changes remain explicitly excluded and rejected with `ValueError`.

## Verification

- `tools/dsdl-java-poc/.venv/Scripts/python.exe generate.py` regenerated F1/F2/F3 (`git diff --exit-code` unchanged) and emitted `VariableArrays.java`.
- `unittest` (`tests/test_poc.py`, 7 tests) verified determinism, reference vectors vs `pydsdl.serialize`/`deserialize`, empty/partial/full-capacity and 32-bit length-prefix vectors (`uint1[<=65536]`), explicit rejections, and `javac --release 17` execution of `poc.PocVerification`.
- `experiments/nunavut_public_api_probe.py` verified custom Nunavut hook compatibility with the F4 fixture.
- `javac --release 8` compiled `BitCodec.java`, `FixedPrimitives.java`, `NonAligned.java`, `FixedArrays.java`, `VariableArrays.java`, and `PocVerification.java` and executed `poc.PocVerification` cleanly.
- `./mvnw.cmd --batch-mode --no-transfer-progress clean verify` passed the core Java 8 Maven suite without regressions.
