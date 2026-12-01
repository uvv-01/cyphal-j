# Cyphal-J DSDL-to-Java generator PoC

**Author:** Yuvraj Singh

**Status:** Initial F1/F2 proof of concept; not a complete DSDL implementation or Cyphal stack.

This experiment uses the public PyDSDL AST and Jinja2 to parse two project-owned DSDL fixtures and generate Java source. PyDSDL remains responsible for parsing and semantic validation. The prototype does not implement a DSDL parser.

## Scope

- **F1 — `FixedPrimitives.1.0.dsdl`:** fixed-width `uint8`, `int16`, and `uint32` fields.
- **F2 — `NonAligned.1.0.dsdl`:** `uint3`, `int5`, `uint12`, and `int16` fields to exercise bit ordering and byte crossings.
- Generated Java represents these integer values as `long`, validates constructor ranges, and serializes/deserializes LSB-first bit fields.
- Shared helper: [BitCodec.java](src/main/java/poc/BitCodec.java).
- Generated sources: [FixedPrimitives.java](generated/java/poc/FixedPrimitives.java) and [NonAligned.java](generated/java/poc/NonAligned.java).
- PyDSDL-derived reference vectors: [reference-vectors.json](reference-vectors.json).

This is only the integer-only subset above. It does not support booleans, floating-point values, arrays, nested composites, unions, services, variable-length types, runtime parsing, or full DSDL code generation.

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

The test suite checks generated output reproducibility, compares representative vectors against PyDSDL `serialize`/`deserialize`, compiles the generated Java with `javac --release 17`, and executes Java checks for field ordering, signed/unsigned bounds, non-byte-aligned fields, byte crossings, truncated input, and insufficient output capacity.

## Generation choice

The selected generator is **direct PyDSDL AST + Jinja2**. It is the smaller and clearer pipeline for this two-fixture PoC. It uses PyDSDL public `read_namespace`, `serialize`, and `deserialize` APIs.

Nunavut 3.1.1 was also investigated. Its built-in `LanguageContextBuilder` target list in this environment is `c`, `cpp`, `py`, `js`, and `html`; asking the builder for `java` raises `UnsupportedLanguageError`, and `LanguageClassLoader.load_language_class("java")` raises `ModuleNotFoundError`. Running `nnvg --target-language java --templates-dir templates ...` likewise fails because no `nunavut.lang.java` module exists. A custom Jinja `templates_dir` supplies templates to an already selected target and does not register Java.

A separate [public API probe](experiments/nunavut_public_api_probe.py) demonstrates that a custom Java target can still be routed through Nunavut without monkey-patching or editing the installed package: construct a `Language` subclass and `LanguageContext`, parse a `Namespace`, subclass `AbstractGenerator`, and call `generate_all_from_namespace_with_generators`. That route works but needs additional target/context/generator scaffolding; it is unnecessary for this limited PoC. Nunavut is included in the pinned environment for this comparison, not imported by `generate.py`.

## Known limitations

- Only fixed-width signed and unsigned integers up to 32 bits are mapped.
- Java namespace, class, and field names are accepted only when already valid Java identifiers; name mangling is not implemented.
- Java decoding follows Cyphal v1.0 implicit zero-extension semantics for missing trailing bits and ignores excessive trailing data. The Java harness tests both behaviours. This is a DSDL serialization rule, not an application-level validation policy; applications that require exact-length records must enforce that separately.
- This experiment establishes no protocol interoperability, hardware support, memory profile, runtime performance, or real-time behavior.

See [Step 2.6 PoC results](../../research/phase-2/step-2.6-poc-results.md).
