# Cyphal-J DSDL-to-Java generator PoC

**Author:** Yuvraj Singh

**Status:** F1–F9 proof of concept (Step 3.8 F1–F8 plus F9 `bool` expansion slice); not a full general-purpose DSDL compiler or production transport stack.

This experiment uses the public PyDSDL AST and Jinja2 to parse project-owned DSDL fixtures and generate deterministic, Java 8-compatible source files. PyDSDL remains responsible for DSDL parsing and semantic validation.

## Scope (F1–F9)

- **F1 — `FixedPrimitives.1.0.dsdl`:** fixed-width `uint8`, `int16`, and `uint32` fields.
- **F2 — `NonAligned.1.0.dsdl`:** `uint3`, `int5`, `uint12`, and `int16` fields exercising non-byte-aligned bit ordering and byte crossings.
- **F3 — `FixedArrays.1.0.dsdl`:** fixed-length arrays (`T[N]`) of 1-bit-aligned signed and unsigned primitive integer elements up to 32 bits (`uint1[5]`, `uint3[3]`, `int5[3]`, `uint12[2]`, `int16[2]`, `uint32[2]`, `int32[1]`, plus trailing scalar `uint8`).
- **F4 — `VariableArrays.1.0.dsdl`:** bounded variable-length arrays (`T[<=N]`) with Cyphal v1.0 implicit unsigned length prefixes (`8`/`16`/`32`/`64`-bit per `length_field_type`), private `long[]` storage, defensive-copy accessors, and dynamic `serializedSize()`.
- **F5 — `NestedLeaf.1.0.dsdl` / `NestedComposite.1.0.dsdl`:** nested `@sealed` composite structures with 8-bit composite alignment padding, multiple nested fields (fixed and variable size), and null validation.
- **F6 — `TaggedUnion.1.0.dsdl`:** `@union` tagged unions with implicit tag encoding (`TAG_BIT_LENGTH`), typed `Variant` enum, validating factory methods (`of<Variant>(...)`), safe accessors throwing `IllegalStateException` on unselected variants, invalid tag rejection, and single-alternative serialization.
- **F7 — `DelimitedPayload.1.0.dsdl` / `DelimitedHolder.1.0.dsdl`:** `@extent` delimited composites exposing `EXTENT_BYTES`, omitting the 32-bit delimiter header for top-level serialization/deserialization while emitting and validating the 32-bit unsigned byte-length delimiter header with bounded decoding when nested.
- **F8 — `ServiceEcho.1.0.dsdl`:** `@service` definitions generating distinct `<Service>Request` and `<Service>Response` classes (`ServiceEchoRequest.java`, `ServiceEchoResponse.java`) supporting nested types, variable arrays, and `@extent` sections without altering the Step 3.7 CAN service transport.
- **F9 — `BooleanTypes.1.0.dsdl`:** Cyphal `bool` (`pydsdl.BooleanType`) scalar, fixed `bool[N]`, and bounded variable `bool[<=N]` fields mapped to Java `boolean` and defensive-copied `boolean[]` (1-bit LSB encoding, compiled with `--release 8` to class version `52`).
- Shared helper: [BitCodec.java](src/main/java/poc/BitCodec.java).
- Templates: [structure.java.j2](templates/structure.java.j2) and [union.java.j2](templates/union.java.j2).
- Generated sources: [generated/java/poc/](generated/java/poc/).
- PyDSDL-derived reference vectors: [reference-vectors.json](reference-vectors.json).

Explicitly excluded and rejected (`ValueError`): floating-point types, >32-bit integers, arrays of composite/non-integer elements, capacity exceeding Java array bounds (`2^31 - 1`), padding (`void`) fields, and non-Java/colliding identifiers.

## Environment

Tested with Python 3.11.4, Nunavut 3.1.1, PyDSDL 1.25.0, Jinja2 3.1.6, and JDK/javac 26.0.2 (automated test compiles generated Java with `javac --release 8` and verifies class-file major version `52`).

## Setup and commands

From this directory in PowerShell:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.lock
.\.venv\Scripts\python.exe generate.py
.\.venv\Scripts\python.exe -m unittest discover -s tests -p "test_*.py" -v
.\.venv\Scripts\python.exe experiments\nunavut_public_api_probe.py
```

The test suite verifies deterministic regeneration matching checked-in files, PyDSDL reference vectors across F1–F9, boundary/truncation/delimiter/tag/length-prefix edge cases, explicit rejection of unsupported DSDL constructs, compilation, and end-to-end Java execution via [PocVerification.java](tests/java/PocVerification.java).

## Generation choice

The generator uses **direct PyDSDL AST + Jinja2** via PyDSDL's public `read_namespace`, `serialize`, and `deserialize` APIs. Nunavut 3.1.1 remains in the environment for API comparison via [nunavut_public_api_probe.py](experiments/nunavut_public_api_probe.py) and is not imported by `generate.py` or generated Java at runtime.

## Known limitations

- Only `@sealed` structures, `@union` unions, `@extent` delimited composites, `@service` definitions, Cyphal `bool` (`bool`, `bool[N]`, `bool[<=N]`), signed/unsigned integers up to 32 bits, fixed-length integer arrays, bounded variable-length integer arrays, and nested composite fields are mapped.
- Floating-point types, >32-bit integers, arrays of composite elements, padding (`void`) fields, name mangling, and Maven build lifecycle codegen integration remain outside this PoC.
- Java decoding follows Cyphal v1.0 implicit zero-extension semantics for short payloads and ignores excess trailing data at top-level or container boundaries while rejecting out-of-range array lengths, invalid union tags, and malformed nested delimiter headers.
- This experiment establishes PoC generator correctness against PyDSDL and does not modify or benchmark the Cyphal/CAN transport or physical hardware.
