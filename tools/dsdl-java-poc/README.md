# Cyphal-J DSDL-to-Java generator PoC

**Author:** Yuvraj Singh

**Status:** F1/F2/F3/F4 proof of concept; not a complete DSDL implementation or Cyphal stack.

This experiment uses the public PyDSDL AST and Jinja2 to parse project-owned DSDL fixtures and generate Java source. PyDSDL remains responsible for parsing and semantic validation. The prototype does not implement a DSDL parser.

## Scope

- **F1 — `FixedPrimitives.1.0.dsdl`:** fixed-width `uint8`, `int16`, and `uint32` fields.
- **F2 — `NonAligned.1.0.dsdl`:** `uint3`, `int5`, `uint12`, and `int16` fields to exercise bit ordering and byte crossings.
- **F3 — `FixedArrays.1.0.dsdl`:** fixed-length arrays of 1-bit-aligned signed and unsigned primitive integer elements up to 32 bits (`uint1[5]`, `uint3[3]`, `int5[3]`, `uint12[2]`, `int16[2]`, `uint32[2]`, `int32[1]`, plus trailing scalar `uint8`).
- **F4 — `VariableArrays.1.0.dsdl`:** bounded variable-length arrays of 1-bit-aligned signed and unsigned primitive integer elements up to 32 bits (`int5[<=4]`, `uint12[<=3]`, `uint32[<=2]`, `int32[<=1]`, `uint1[<=256]`, framed by `uint3 head` and `uint4 tail`).
- Generated Java represents scalar integer values as `long` and both fixed- and variable-length integer arrays as `private final long[]` with defensive-copying `<field>()` accessor methods. Fixed-size types expose `SERIALIZED_SIZE`, while types with variable-length arrays expose `MIN_SERIALIZED_SIZE`, `MAX_SERIALIZED_SIZE`, and `serializedSize()`.
- Variable-length arrays serialize and deserialize using Cyphal v1.0 implicit unsigned length prefixes (`8`, `16`, `32`, or `64` bits per PyDSDL `length_field_type`), followed sequentially by `length` elements LSB-first with no inter-element byte padding. Constructors enforce non-nullity, `0 <= length <= capacity`, and per-element `[min, max]` bounds; `deserialize()` additionally rejects encoded lengths exceeding capacity (`IllegalArgumentException`).
- Shared helper: [BitCodec.java](src/main/java/poc/BitCodec.java).
- Generated sources: [FixedPrimitives.java](generated/java/poc/FixedPrimitives.java), [NonAligned.java](generated/java/poc/NonAligned.java), [FixedArrays.java](generated/java/poc/FixedArrays.java), and [VariableArrays.java](generated/java/poc/VariableArrays.java).
- PyDSDL-derived reference vectors: [reference-vectors.json](reference-vectors.json).

This is only the bounded integer and fixed/bounded-variable integer-array subset above. It explicitly rejects arrays of booleans, floats, >32-bit integers, nested arrays, or nested composites, capacities exceeding Java array limits (`2^31 - 1`), padding (`void`) fields, unions, delimited (`@extent`) types, services, and non-Java identifiers. It does not claim general DSDL support.

## Environment

The environment used for the recorded result was Python 3.11.4, Nunavut 3.1.1, PyDSDL 1.25.0, Jinja2 3.1.6, and JDK/javac 26.0.2. Generated Java was compiled with `javac --release 17` and verified against `javac --release 8`.

## Setup and commands

From this directory in PowerShell:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.lock
.\.venv\Scripts\python.exe generate.py
.\.venv\Scripts\python.exe -m unittest discover -s tests -p "test_*.py" -v
.\.venv\Scripts\python.exe experiments\nunavut_public_api_probe.py
```

The test suite checks generated output reproducibility, compares representative and boundary F1/F2/F3/F4 vectors against PyDSDL `serialize`/`deserialize`, checks 8/16/32-bit implicit unsigned length prefixes, verifies explicit rejection of unsupported array/DSDL constructs, compiles the generated Java with `javac --release 17`, and executes Java checks for field ordering, array length and element bounds, defensive copying, signed/unsigned bounds, non-byte-aligned fields and arrays, byte crossings, encoded length > capacity rejection, truncated input, excess trailing data, and insufficient output capacity.

## Generation choice

The selected generator is **direct PyDSDL AST + Jinja2**. It is the smaller and clearer pipeline for this PoC. It uses PyDSDL public `read_namespace`, `serialize`, and `deserialize` APIs.

Nunavut 3.1.1 was also investigated. Its built-in `LanguageContextBuilder` target list in this environment is `c`, `cpp`, `py`, `js`, and `html`; asking the builder for `java` raises `UnsupportedLanguageError`, and `LanguageClassLoader.load_language_class("java")` raises `ModuleNotFoundError`. Running `nnvg --target-language java --templates-dir templates ...` likewise fails because no `nunavut.lang.java` module exists. A custom Jinja `templates_dir` supplies templates to an already selected target and does not register Java.

A separate [public API probe](experiments/nunavut_public_api_probe.py) demonstrates that a custom Java target can still be routed through Nunavut without monkey-patching or editing the installed package: construct a `Language` subclass and `LanguageContext`, parse a `Namespace`, subclass `AbstractGenerator`, and call `generate_all_from_namespace_with_generators`. That route works but needs additional target/context/generator scaffolding; it is unnecessary for this limited PoC. Nunavut is included in the pinned environment for this comparison, not imported by `generate.py`.

## Known limitations

- Only fixed-width signed and unsigned integers up to 32 bits, fixed-length arrays (`T[N]`, `N >= 1`), and bounded variable-length arrays (`T[<=N]`, `1 <= N <= 2^31 - 1`) of those integer elements are mapped.
- Booleans, floating-point types, >32-bit integers, nested composites, unions, delimited types, padding (`void`) fields, and service DSDL generation remain unsupported.
- Java namespace, class, and field names are accepted only when already valid Java identifiers; name mangling is not implemented.
- Java decoding follows Cyphal v1.0 implicit zero-extension semantics for missing trailing bits and ignores excessive trailing data, while rejecting encoded variable-array lengths exceeding capacity. The Java harness tests these behaviours. This is a DSDL serialization rule, not an application-level validation policy; applications that require exact-length records must enforce that separately.
- This experiment establishes no protocol interoperability, hardware support, memory profile, runtime performance, or real-time behavior.
