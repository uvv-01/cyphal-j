# Step 3.8 F5: Nested Composite Types in DSDL PoC

**Author:** Yuvraj Singh

**Date:** 2026-12-02

**Status:** Implemented and verified in the standalone DSDL-to-Java PoC (Step 3.8 increment F5)

## Goal

Extend `tools/dsdl-java-poc/` to support `@sealed` structures containing nested `@sealed` composite structure fields, exercising 8-bit composite alignment padding after non-byte-aligned fields, multiple nested fields (fixed and variable size, including F3 fixed arrays and F4 variable arrays), null validation, and byte-accurate offset tracking while preserving F1–F4 generated Java outputs byte-for-byte.

## PyDSDL AST Findings (`pydsdl 1.25.0`)

- Composite fields inside `StructureType` expose `alignment_requirement == 8` and `bit_length_set` padded to an 8-bit boundary (`pad(8, ...)`).
- Before serializing or deserializing a nested composite field, Cyphal v1.0 pads the bit cursor up to the next byte boundary (`(bitOffset + 7) & ~7`) and advances by the child's exact serialized byte length (`child.SERIALIZED_SIZE * 8` or `child.serializedSize() * 8`).

## Design & Java Representation

- Fixtures: [NestedLeaf.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/NestedLeaf.1.0.dsdl) (fixed-size `22`-bit inner structure padded to `3` bytes) and [NestedComposite.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/NestedComposite.1.0.dsdl) (`uint3 tag`, `NestedLeaf primary`, `uint4 middle`, `FixedArrays arrays`, `VariableArrays dynamic`, `uint2 tail`, `MIN_SERIALIZED_SIZE = 37`, `MAX_SERIALIZED_SIZE = 88`).
- Generator ([generate.py](../../tools/dsdl-java-poc/generate.py)) recursively validates nested `StructureType` fields, computes declaration-order min/max bit bounds with byte alignment before each composite field, and verifies exact agreement with `pydsdl.CompositeType.bit_length_set`.
- Template ([structure.java.j2](../../tools/dsdl-java-poc/templates/structure.java.j2)) represents nested composites with `public final <NestedClass> <field>`, rejects `null` inputs via `Objects.requireNonNull`, aligns `bitOffset` to byte boundaries, delegates serialization/deserialization to the nested class (`serialize()` / `deserialize()`), and keeps F1–F4 generated classes byte-for-byte unchanged.

## Verification

- `generate.py`: regenerated F1–F4 unchanged (`git diff --exit-code`) and generated `NestedLeaf.java` and `NestedComposite.java`.
- `unittest` (`tests/test_poc.py`): all 8 tests passed (including `NestedLeaf` and `NestedComposite` reference vectors, fixed-size `Holder(tag, Leaf, tail)` alignment check, and truncated/excess decoding).
- `javac --release 8` compiled `BitCodec.java`, F1–F4 generated files, `NestedLeaf.java`, `NestedComposite.java`, and `PocVerification.java` and ran `poc.PocVerification` cleanly.
