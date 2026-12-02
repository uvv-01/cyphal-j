# Cyphal-J DSDL-to-Java generator PoC

**Author:** Yuvraj Singh

**Status:** F1/F2/F3 proof of concept; not a complete DSDL implementation or Cyphal stack.

This experiment uses the public PyDSDL AST and Jinja2 to parse project-owned DSDL fixtures and generate Java source. PyDSDL remains responsible for parsing and semantic validation. The prototype does not implement a DSDL parser.

## Scope

- **F1 — `FixedPrimitives.1.0.dsdl`:** fixed-width `uint8`, `int16`, and `uint32` fields.
- **F2 — `NonAligned.1.0.dsdl`:** `uint3`, `int5`, `uint12`, and `int16` fields to exercise bit ordering and byte crossings.
- **F3 — `FixedArrays.1.0.dsdl`:** fixed-length arrays of 1-bit-aligned signed and unsigned primitive integer elements up to 32 bits (`uint1[5]`, `uint3[3]`, `int5[3]`, `uint12[2]`, `int16[2]`, `uint32[2]`, `int32[1]`, plus trailing scalar `uint8`).
- Generated Java represents scalar integer values as `long` and fixed-length integer arrays as `private final long[]` with defensive-copying `<field>()` accessor methods. Constructors defensively copy array arguments and validate non-nullity, exact fixed array length, and per-element signed/unsigned bounds `[min, max]`. `serialize()` validates destination capacity and serializes elements sequentially LSB-first with no variable-length prefix and no inter-element byte padding.
- Shared helper: [BitCodec.java](src/main/java/poc/BitCodec.java).
- Generated sources: [FixedPrimitives.java](generated/java/poc/FixedPrimitives.java), [NonAligned.java](generated/java/poc/NonAligned.java), and [FixedArrays.java](generated/java/poc/FixedArrays.java).
- PyDSDL-derived reference vectors: [reference-vectors.json](reference-vectors.json).

This is only the bounded integer and fixed-length integer-array subset above. It explicitly rejects variable-length arrays, arrays of booleans, floats, >32-bit integers, nested arrays, or nested composites, padding (`void`) fields, unions, delimited (`@extent`) types, services, and non-Java identifiers. It does not claim general DSDL support.

## Environment

The environment used for the recorded result was Python 3.11.4, Nunavut 3.1.1, PyDSDL 1.25.0, Jinja2 3.1.6, and JDK/javac 26.0.2. Generated Java was compiled with `javac --release 17`.

## Setup and commands

From this directory in PowerShell:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.lock
.\.venv\Scripts\python.exe generate.py
.\.venv\Scripts\python.exe -m unittest discover -s tests -p "test_*.py" -v
.\.venv\Scripts\python.exe experiments\nunavut_public_api_probe.py
```

The test suite checks generated output reproducibility, compares representative and boundary F1/F2/F3 vectors against PyDSDL `serialize`/`deserialize`, verifies explicit rejection of unsupported array/DSDL constructs, compiles the generated Java with `javac --release 17`, and executes Java checks for field ordering, array length and element bounds, defensive copying, signed/unsigned bounds, non-byte-aligned fields and arrays, byte crossings, truncated input, and insufficient output capacity.

## Generation choice

The selected generator is **direct PyDSDL AST + Jinja2**. It is the smaller and clearer pipeline for this PoC. It uses PyDSDL public `read_namespace`, `serialize`, and `deserialize` APIs.

Nunavut 3.1.1 was also investigated. Its built-in `LanguageContextBuilder` target list in this environment is `c`, `cpp`, `py`, `js`, and `html`; asking the builder for `java` raises `UnsupportedLanguageError`, and `LanguageClassLoader.load_language_class("java")` raises `ModuleNotFoundError`. Running `nnvg --target-language java --templates-dir templates ...` likewise fails because no `nunavut.lang.java` module exists. A custom Jinja `templates_dir` supplies templates to an already selected target and does not register Java.

A separate [public API probe](experiments/nunavut_public_api_probe.py) demonstrates that a custom Java target can still be routed through Nunavut without monkey-patching or editing the installed package: construct a `Language` subclass and `LanguageContext`, parse a `Namespace`, subclass `AbstractGenerator`, and call `generate_all_from_namespace_with_generators`. That route works but needs additional target/context/generator scaffolding; it is unnecessary for this limited PoC. Nunavut is included in the pinned environment for this comparison, not imported by `generate.py`.

## Known limitations

- Only fixed-width signed and unsigned integers up to 32 bits and fixed-length arrays (`T[N]`, `N >= 1`) of those integer elements are mapped.
- Variable-length arrays, booleans, floating-point types, >32-bit integers, nested composites, unions, delimited types, padding (`void`) fields, and service DSDL generation remain unsupported.
- Java namespace, class, and field names are accepted only when already valid Java identifiers; name mangling is not implemented.
- Java decoding follows Cyphal v1.0 implicit zero-extension semantics for missing trailing bits and ignores excessive trailing data. The Java harness tests both behaviours. This is a DSDL serialization rule, not an application-level validation policy; applications that require exact-length records must enforce that separately.
- This experiment establishes no protocol interoperability, hardware support, memory profile, runtime performance, or real-time behavior.

See [Step 2.6 PoC results](../../research/phase-2/step-2.6-poc-results.md) and [Step 3.8 F3 record](../../research/phase-3/step-3.8-dsdl-f3-fixed-arrays.md).
