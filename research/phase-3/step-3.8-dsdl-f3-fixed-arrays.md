# Step 3.8 — DSDL-to-Java PoC Increment F3: Fixed-Length Primitive Integer Arrays

**Author:** Yuvraj Singh
**Status:** Implemented and locally verified on `implementation/step-3.8-dsdl-f3-fixed-arrays` (uncommitted).
**Baseline:** `b8f0eefbbad26ee74c969abc794dbe1836176e7a` (`main` with merged Step 3.7).

This record documents only the bounded Step 3.8 F3 increment in `tools/dsdl-java-poc/`. It does **not** claim general DSDL support, runtime DSDL parsing, or protocol interoperability.

## Scope delivered (F3)

- **PyDSDL AST support:** [generate.py](../../tools/dsdl-java-poc/generate.py) inspects `pydsdl.FixedLengthArrayType` fields (`capacity >= 1`, `alignment_requirement == 1`) whose `element_type` is a 1-bit-aligned `SignedIntegerType` or `UnsignedIntegerType` with `bit_length <= 32`.
- **Invariant check:** Verifies that the computed total serialized size `(total_bits + 7) // 8` matches PyDSDL's composite `bit_length_set` (`min == max == serialized_size * 8`).
- **Java representation and validation:** [structure.java.j2](../../tools/dsdl-java-poc/templates/structure.java.j2) generates `private final long[] <field>` backing fields with defensive-copying `public long[] <field>()` accessors in DSDL declaration order (while scalar F1/F2 fields remain `public final long <field>` so F1/F2 generated files are byte-for-byte unchanged).
  - Constructors validate non-nullity (`Objects.requireNonNull`), exact fixed length (`!= capacity`), defensively copy via `Arrays.copyOf`, and validate every element against `[minimum, maximum]`.
  - Accessor methods (`<field>()`) return `Arrays.copyOf(...)` so callers cannot mutate internal array elements and break object invariants after construction.
  - `serialize(byte[])` validates destination capacity (`>= SERIALIZED_SIZE`) and writes each element sequentially LSB-first via `BitCodec.write`, advancing `bitOffset` by `bit_length` with no length prefix and no inter-element byte padding.
  - `deserialize(byte[])` reads each element sequentially LSB-first via `BitCodec.read` (preserving Cyphal v1.0 implicit zero-extension and ignoring excess trailing bytes) and passes the reconstructed array to the validating constructor.
- **Explicit rejections:** Variable-length arrays (`[<=N]`), arrays of booleans/floats/>32-bit integers/composites/nested arrays, `void` padding fields, `@union`, delimited (`@extent`) composites, services, non-Java identifiers, and array names colliding with `Object`/generated methods (`serialize`, `deserialize`, `toString`, etc.) raise `ValueError`.
- **Preserved F1/F2 behavior:** `FixedPrimitives.java` and `NonAligned.java` regenerate byte-for-byte identically to the F1/F2 baseline.
- **Fixture & vectors:** Added [FixedArrays.1.0.dsdl](../../tools/dsdl-java-poc/dsdl/poc/FixedArrays.1.0.dsdl) (`uint1[5]`, `uint3[3]`, `int5[3]`, `uint12[2]`, `int16[2]`, `uint32[2]`, `int32[1]`, `uint8`) -> [FixedArrays.java](../../tools/dsdl-java-poc/generated/java/poc/FixedArrays.java) (`SERIALIZED_SIZE = 24`) and PyDSDL reference vectors in [reference-vectors.json](../../tools/dsdl-java-poc/reference-vectors.json), [test_poc.py](../../tools/dsdl-java-poc/tests/test_poc.py), and [PocVerification.java](../../tools/dsdl-java-poc/tests/java/PocVerification.java).

## Verification commands and results

Environment: Windows PowerShell, Python `3.11.4` (`pydsdl 1.25.0`, `Jinja2 3.1.6`), JDK `26.0.2` (`javac --release 17` for PoC tests, `javac --release 8` via Maven for the core library).

Commands run after final edits:

```powershell
python generate.py
git diff --exit-code -- generated/java/poc/FixedPrimitives.java generated/java/poc/NonAligned.java
python -m unittest discover -s tests -p "test_*.py" -v
python experiments\nunavut_public_api_probe.py
python -m py_compile generate.py tests\test_poc.py
```

Results:

- `generate.py`: exit `0`; generated `FixedArrays.java`, `FixedPrimitives.java`, and `NonAligned.java`.
- `git diff --exit-code` on F1/F2 generated files: exit `0` (byte-for-byte unchanged).
- `unittest` (`test_poc.py`): **6 tests run, 0 failures, 0 errors** (representative and boundary PyDSDL vector checks, reproducibility & checked-in match, `javac --release 17` + `PocVerification` execution covering round-trips, length/range/null/capacity/defensive-copy/mutation failures and zero-extension, explicit type mapping, and rejection of unsupported constructs).
- `nunavut_public_api_probe.py`: exit `0`.
- `py_compile`: exit `0`.

## Remaining unsupported features

- Variable-length arrays (`[<=N]`).
- Booleans, floating-point types (`float16`, `float32`, `float64`), and >32-bit integers (`uint64`, `int64`).
- Nested composites, unions, delimited (`@extent`) types, `void` padding fields, and service request/response DSDL generation.
- Java identifier mangling and integration into the Maven `cyphal-j` core runtime.
