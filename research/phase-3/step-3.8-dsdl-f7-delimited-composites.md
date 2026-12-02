# Step 3.8 F7: Delimited Composites and Extent in DSDL PoC

**Author:** Yuvraj Singh

**Date:** 2026-12-02

**Status:** Implemented and verified in the standalone DSDL-to-Java PoC (Step 3.8 increment F7)

## Goal

Extend `tools/dsdl-java-poc/` to support `@extent` delimited composite types (`pydsdl.DelimitedType`), accurately distinguishing top-level transport serialization (no 32-bit delimiter header) from nested delimited serialization (32-bit unsigned byte-length delimiter header + bounded decoding), while preserving F1–F6 generated classes unchanged.

## PyDSDL AST Findings (`pydsdl 1.25.0`)

- `pydsdl.DelimitedType` wraps an `inner_type` (`StructureType` or `UnionType`) with `delimiter_header_type` (`uint32`) and `extent` in bits (`@extent N`).
- At the top level (`pydsdl.serialize` / `deserialize`), NO 32-bit delimiter header is emitted or consumed.
- When nested inside another composite, a 32-bit little-endian unsigned byte-length header precedes the serialized inner payload, `deserialize` rejects headers exceeding remaining input bytes (`DelimiterHeaderError`), and decoding creates a bounded slice of `delim_len` bytes before advancing past the declared delimiter length.

## Design & Java Representation

- Fixtures: [DelimitedPayload.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/DelimitedPayload.1.0.dsdl) (`uint8 code`, `uint16[<=2] samples`, `@extent 128`) and [DelimitedHolder.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/DelimitedHolder.1.0.dsdl) (`uint3 head`, `DelimitedPayload.1.0 payload`, `uint4 tail`).
- Delimited classes expose `EXTENT_BYTES` alongside top-level payload sizes (`MIN_SERIALIZED_SIZE` / `MAX_SERIALIZED_SIZE` / `serializedSize()` or `SERIALIZED_SIZE`) and omit the 32-bit header on top-level `serialize()`/`deserialize()`.
- Enclosing composites write the 32-bit delimiter header before nested delimited fields, verify `Long.compareUnsigned(delimLen, remainingBytes) <= 0` on `deserialize()`, decode from a bounded `Arrays.copyOfRange` slice, and advance `bitOffset` by the declared delimiter length (`MIN_SERIALIZED_SIZE = 6`, `MAX_SERIALIZED_SIZE = 22` matching `DelimitedHolder.bit_length_set`).

## Verification

- `generate.py`: preserved F1–F6 generated classes unchanged (`git diff --exit-code`) and generated `DelimitedPayload.java` and `DelimitedHolder.java`.
- `unittest` (`tests/test_poc.py`): 10/10 tests passed, covering top-level vs nested vectors, max-size payloads, short/zero delimiters, extra bytes inside delimiter header, malformed delimiter length checks, and excess trailing bytes.
- `javac --release 8` compiled all generated classes and passed `poc.PocVerification`.
