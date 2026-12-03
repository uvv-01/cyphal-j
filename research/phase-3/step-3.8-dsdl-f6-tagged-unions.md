# Step 3.8 F6: Tagged Unions in DSDL PoC

**Author:** Yuvraj Singh

**Date:** 2026-12-02

**Status:** Implemented and verified in the standalone DSDL-to-Java PoC (Step 3.8 increment F6)

## Goal

Extend `tools/dsdl-java-poc/` to support `@union` `@sealed` tagged union types (`TaggedUnion.1.0.dsdl`), mapping the implicit union tag, typed active-variant accessors, invalid-tag validation, and single-alternative serialization while leaving F1–F5 generated classes untouched.

## PyDSDL AST Findings (`pydsdl 1.25.0`)

- `pydsdl.UnionType` exposes `tag_field_type` (`truncated uint8` / `uint16`), `fields`, and `bit_length_set` covering the minimum and maximum padded bit lengths across all alternatives.
- Serialization emits ONLY the unsigned tag followed sequentially by the active alternative (with 8-bit alignment before nested composite alternatives and 8-bit tail padding). Deserialization rejects tags outside `[0, fields.length - 1]`.

## Design & Java Representation

- Fixture: [TaggedUnion.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/TaggedUnion.1.0.dsdl) with 5 alternatives (`uint5 small_bits`, `int16 signed_word`, `uint32 wide_value`, `uint4[<=4] var_nibbles`, `NestedLeaf.1.0 nested_leaf`).
- Template ([union.java.j2](../../tools/dsdl-java-poc/templates/union.java.j2)): generates `Variant` enum, private typed storage, validating factory methods (`ofSmallBits`, etc.), `variant()`, `tag()`, `is<Variant>()`, type-safe accessors throwing `IllegalStateException` on unselected variants, defensive array copying, and dynamic `serializedSize()`.
- Generator ([generate.py](../../tools/dsdl-java-poc/generate.py)): supports `pydsdl.UnionType`, rejects union method/PascalCase/enum collisions and padding fields in unions, and validates union `bit_length_set` bounds.

## Verification

- `generate.py`: preserved F1–F5 files unchanged (`git diff --exit-code`) and generated `TaggedUnion.java`.
- `unittest` (`tests/test_poc.py`): 9/9 tests passed, verifying all 5 union variants against PyDSDL min/max/boundary/truncated/invalid-tag vectors and rejecting invalid union constructs.
- `javac --release 8` compiled all generated classes and executed `poc.PocVerification` cleanly.
