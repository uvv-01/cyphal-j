# Cyphal-J Build-Time DSDL-to-Java Generator

Build-time DSDL-to-Java 8 code generator targeting [`io.github.cyphalj.dsdl.DsdlBitCodec`](../../src/main/java/io/github/cyphalj/dsdl/DsdlBitCodec.java).
Generated Java sources depend only on `java.base` and compile cleanly under `--release 8` (classfile major version `52`), preserving Cyphal-J's pure-Java runtime boundary (`ADR-010`).

## Toolchain Lock

Pinned dependencies in `requirements.lock` (verified in isolated Python 3.11 and 3.12 virtual environments):

- `pydsdl==1.25.0`
- `Jinja2==3.1.6`
- `MarkupSafe==3.0.4`
- `nunavut==3.1.1` (present in the pinned toolchain lock; rendering in `generate.py` uses `Jinja2` + `pydsdl`)

## Standalone Installation & Consumer Usage (No Repo Clone Required)

External consumers can obtain the build-time generator in two ways without cloning the full `cyphal-j` repository:

1. **Path A — Maven `:dsdl-generator` archive (`maven-dependency-plugin:unpack`):**
   Unpack `io.github.uvv-01:cyphal-j:<version>:zip:dsdl-generator` into `${project.build.directory}/dsdl-generator`, install pinned dependencies (`pip install -r requirements.lock`), and invoke `generate.py` during `generate-sources`. No `setuptools` or wheel build is needed. See [External Consumer Guide](../../docs/development/EXTERNAL-CONSUMER.md).
2. **Path B — Python package installation (`pyproject.toml`, `cyphal_j_dsdl_gen`):**
   Install in an isolated Python >= 3.9 environment using `pip install <unpacked-zip-dir>` (requires PEP 517 build tooling / `setuptools>=68` at install time, which pulls pinned `pydsdl==1.25.0`, `Jinja2==3.1.6`, `MarkupSafe==3.0.4`), exposing the `cyphal-j-dsdl-gen` CLI. Verified in a clean Python 3.12 virtual environment to produce byte-identical Java sources as Path A.

Java projects depend on `io.github.uvv-01:cyphal-j` at runtime (`io.github.cyphalj.dsdl.DsdlBitCodec`); Python and PyDSDL are strictly **build-time** dependencies.

## CLI Usage

```bash
python3 generate.py --dsdl <root-dir> [--dsdl <root-dir> ...] [--lookup <lookup-root> ...] [--version-naming stable|versioned] --out <java-output-dir>
```

Each `--dsdl` directory must contain one or more DSDL root-namespace subdirectories (following `pydsdl.read_namespace` rules without nested root namespaces).

## Supported vs Rejected DSDL Features

| Feature | Status | Notes |
| --- | --- | --- |
| Booleans (`bool`) | Supported | 1-bit DSDL encoding via `DsdlBitCodec.read(..., 1, false) != 0L` and `DsdlBitCodec.write(..., 1, val ? 1L : 0L)` |
| Unsigned integers (`uint1..uint64`) | Supported | 1–64 bit LSB-first bit-level packing; `uint64` stored in `long`; arrays use `long[]` for source API compatibility |
| Signed integers (`int2..int64`) | Supported | 2–64 bit two's-complement sign extension |
| Truncated vs saturated integer cast mode | **Not implemented** | Constructors enforce strict `[minimum, maximum]` bounds via `IllegalArgumentException`; cast-mode clamping/wrapping is not applied |
| IEEE-754 floats (`float16`, `float32`, `float64`) | Supported | Round-to-nearest-even `float16` conversion in `DsdlBitCodec` |
| Void padding (`void1..void64`) in structures | Supported | Zero-filled on serialization; skipped on deserialization |
| DSDL constants (`bool`, integers, `uint8` ASCII char literals, floats) | Supported | Emitted as Java `public static final` fields (`long`, `boolean`, `float`, `double`); non-scalar constants rejected |
| Multi-version DSDL types (`Foo.1.0`, `Foo.1.1`) | Supported | `--version-naming stable` (default) preserves unversioned `<Type>` for the lowest `(major, minor)` version and suffixes newer versions as `<Type>_<major>_<minor>`; `--version-naming versioned` suffixes all versions deterministically |
| Fixed & variable arrays (`T[N]`, `T[<=N]`) | Supported | Offset/length serialization (`serializeTo`) and zero-slice bounded deserialization (`deserialize(src, off, len)`); implicit zero-extension within enclosing slice bounds |
| Nested composites (`@sealed` and `@extent` delimited) | Supported | 32-bit delimiter header written/validated on serialization/deserialization without `Arrays.copyOfRange` tail slicing |
| Unions (`@union`, `@sealed`, `@extent`) | Supported | Static factory constructors per variant + tag validation; `void` in unions rejected |
| Service request/response pairs | Supported | Emits `<Name>Request` and `<Name>Response` Java types |
| Java keyword / `_cj_` / member collisions | Supported | Appends `_` to Java keywords, reserved member methods, and `_cj_`-prefixed identifiers; generated parameters/locals use `_cj_` so DSDL field names like `source`, `bitOffset`, `destination`, `offset`, `length`, `value`, `result`, and `buffer` compile unmangled |
| Byte-aligned fast paths & string conveniences | Excluded | All fields encoded bit-accurately via `DsdlBitCodec` (`long[]` preserved for small unsigned arrays) |
| Classic CAN & CAN FD transport framing | Supported *(in transport)* | Transport layer (`CanTransferCodec` / `CyphalMessageNode`) supports both Classic CAN (8B MTU) and CAN FD (64B MTU with DLC padding) |

## Verification

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.lock
.venv/bin/python -m unittest discover -s tests -p "test_*.py" -v
```
