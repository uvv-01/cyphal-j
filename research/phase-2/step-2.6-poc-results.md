# Phase 2 — Step 2.6: DSDL-to-Java generator PoC results

**Author:** Yuvraj Singh

**Status:** Initial F1/F2 PoC completed; broader Cyphal feasibility remains open

**Recommendation:** **CONDITIONAL GO** for the bounded DSDL generator direction and remaining Phase 2 evaluation. This is not a GO for a complete Cyphal implementation.

## Background inspected

The requested `research/phase-2/step-2.5-dsdl-design.md`, `research/phase-2/step-2.6-dsdl-java-generator-poc.md`, and `design/decisions/ADR-008-java-protocol-engine-native-can-driver.md` were absent from the repository. They were not overwritten or reconstructed as if they existed. The available `README.md` and [Phase 2 plan](README.md) were inspected. The working tree already contained documentation changes before this task; those changes were preserved.

## Architecture chosen

The implemented PoC uses **direct PyDSDL parsing and AST + Jinja2 templates**. PyDSDL handles namespace parsing and semantic validation; the project generator maps the supported AST subset into template inputs and emits Java. It does not parse DSDL syntax itself.

Nunavut 3.1.1 was evaluated as well. The built-in `LanguageContextBuilder` target names were `c`, `cpp`, `py`, `js`, and `html`. `set_target_language("java").create()` raised `UnsupportedLanguageError: language java is not a supported language`; `LanguageClassLoader.load_language_class("java")` raised `ModuleNotFoundError: No module named 'nunavut.lang.java'`. A template directory alone does not register a new language target.

The CLI check `nnvg --target-language java --templates-dir tools/dsdl-java-poc/templates --outdir <temporary-output> tools/dsdl-java-poc/dsdl/poc` also failed: the loader could not import `nunavut.lang.java`, and the CLI reported `UnsupportedLanguageError`. The public custom-generator probe described above then exercised the alternative public extension path successfully.

Nunavut's public extension route was demonstrated without monkey-patching, installed-source edits, private APIs, or import tricks: instantiate a custom `Language` subclass and `LanguageContext`, construct a `Namespace`, subclass the exported `AbstractGenerator`, and use the public `generate_all_from_namespace_with_generators` function. The working probe generated two Java probe files. This route is technically viable but adds integration scaffolding for the same custom generation logic. Direct PyDSDL + Jinja2 was selected as the simpler maintainable option for F1/F2.

| Criterion | Nunavut custom generator route | Selected direct PyDSDL + Jinja2 |
|---|---|---|
| Maintainability | Public extension points work, but require custom Language/Context/Generator plumbing | Small explicit AST-to-template pipeline |
| Public API use | Demonstrated with exported APIs; builder/loader cannot directly resolve Java | Public PyDSDL namespace and serdes functions |
| Generated Java | Requires custom generator and Java template regardless | Direct control of Java source templates |
| Dependency complexity | Nunavut brings the same PyDSDL/Jinja foundation plus integration wrapper | Generator itself needs PyDSDL and Jinja2 only |
| Type coverage | Determined by custom mapping | Same explicit F1/F2 mapping |
| Testability | Possible through custom public generator | Direct parse, vectors, deterministic render, javac execution |
| Deterministic output | Achievable with custom settings | Verified by repeated generation and byte-identical output |

Nunavut remains in this PoC's pinned requirements because the API integration experiment is part of the recorded investigation; the chosen `generate.py` does not import Nunavut.

## Successfully implemented

- Project-owned F1 and F2 DSDL fixtures parsed by PyDSDL.
- Deterministic Java generation through [generate.py](../../tools/dsdl-java-poc/generate.py) and [Jinja2 template](../../tools/dsdl-java-poc/templates/structure.java.j2).
- Shared Java bit-packing helper and generated classes.
- Independent PyDSDL reference vectors in [reference-vectors.json](../../tools/dsdl-java-poc/reference-vectors.json).
- A reproducible public-API Nunavut integration probe at [nunavut_public_api_probe.py](../../tools/dsdl-java-poc/experiments/nunavut_public_api_probe.py).
- Java validation harness at [PocVerification.java](../../tools/dsdl-java-poc/tests/java/PocVerification.java).

## Successfully tested

- F1 and F2 parsing, exact vector serialization and deserialization through PyDSDL.
- Java field order and LSB-first bit order against those fixed vectors.
- Signed and unsigned limits, including a 32-bit unsigned maximum.
- Non-byte-aligned `uint3`/`int5` fields, and 12-/16-bit values crossing byte boundaries.
- Java rejection of undersized output buffers. (The original strict truncated-input behavior was superseded by the independent review addendum below.)
- Repeated generation produces byte-identical sources that match the checked-in generated files.
- Generated Java compiles with `javac --release 17` and the Java verification harness passes.
- Nunavut public custom-generator route generated two probe Java files in a temporary directory.

## Partially tested and observations

- PyDSDL served as the serializer/deserializer oracle for valid values. The original observation of partial values on truncated input was not a sufficient basis for choosing Java's strict-length policy. The independent review checked the normative Cyphal v1.0 rule and corrected Java decoding to use implicit zero extension.
- The project uses fixed test vectors generated by PyDSDL; no standard Cyphal DSDL example vector for these project-owned types exists to compare against.
- The Nunavut target-registration behavior was inspected and the custom public generator route executed, but no full Nunavut Java backend or reusable language plugin was implemented.

## Environment and exact test commands

- OS: Microsoft Windows 10.0.26300.
- Python: 3.11.4. Python 3.13 launch was attempted first but Windows Application Control blocked `python3.13.exe`; Python 3.11.4 was used, which satisfies Nunavut 3.1.1's declared Python >=3.11 requirement.
- Nunavut: 3.1.1.
- PyDSDL: 1.25.0.
- Jinja2: 3.1.6; MarkupSafe: 3.0.4.
- Virtual-environment installer tools: pip 23.1.2; setuptools 65.5.0. They are environment bootstrap packages and are not included in the project dependency lock.
- Java runtime and compiler: JDK 26.0.2 (`java` and `javac`).
- Git: 2.51.0.windows.1.
- The isolated environment was created at `tools/dsdl-java-poc/.venv`. The global environment already had Jinja2 and pytest, but did not have Nunavut or PyDSDL.
- The first normal pip attempt could not resolve the package index (`getaddrinfo failed`, then `ERROR: Could not find a version that satisfies the requirement nunavut==3.1.1 (from versions: none)`). Retrying the same pinned install with network access succeeded; no versions were substituted.
- A pytest invocation was tried and failed because pytest was not installed in the isolated environment (`No module named pytest`). No pytest dependency was added; the suite uses the Python standard library `unittest`.

Commands run successfully from repository root:

```powershell
python -m venv tools\dsdl-java-poc\.venv
.\tools\dsdl-java-poc\.venv\Scripts\python.exe -m pip install --disable-pip-version-check nunavut==3.1.1 pydsdl==1.25.0 Jinja2
.\tools\dsdl-java-poc\.venv\Scripts\python.exe -m pip install --disable-pip-version-check -r tools\dsdl-java-poc\requirements.lock
.\tools\dsdl-java-poc\.venv\Scripts\python.exe tools\dsdl-java-poc\generate.py
.\tools\dsdl-java-poc\.venv\Scripts\python.exe tools\dsdl-java-poc\experiments\nunavut_public_api_probe.py
.\tools\dsdl-java-poc\.venv\Scripts\python.exe -m unittest discover -s tools\dsdl-java-poc\tests -p "test_*.py" -v
.\tools\dsdl-java-poc\.venv\Scripts\python.exe -m pip check
.\tools\dsdl-java-poc\.venv\Scripts\python.exe -m py_compile tools\dsdl-java-poc\generate.py tools\dsdl-java-poc\experiments\nunavut_public_api_probe.py tools\dsdl-java-poc\tests\test_poc.py
```

The unittest Java test invokes `javac --release 17` with the generated sources, `BitCodec.java`, and `PocVerification.java`, then runs `poc.PocVerification`. Result: **4 tests passed**; Java verification printed `Java PoC verification passed.`

The exact resolved project dependency versions are recorded in [requirements.lock](../../tools/dsdl-java-poc/requirements.lock).

## Reference byte vectors

Values below were serialized by PyDSDL 1.25.0 and then independently asserted by the Java harness:

| Fixture | Representative values | Bytes (hex) |
|---|---|---|
| F1 `FixedPrimitives` | `unsigned_value=5`, `signed_value=-1234`, `wide_value=0x12345678` | `05 2e fb 78 56 34 12` |
| F2 `NonAligned` | `mode=5`, `delta=-3`, `sample=0xabc`, `signed_sample=-12345` | `ed bc 7a fc 0c` |

## Exact generated Java example

The generated class declares:

```java
public final class NonAligned {
    public static final int SERIALIZED_SIZE = 5;
    public final long mode;
    public final long delta;
    public final long sample;
    public final long signed_sample;

    public byte[] serialize() {
        return serialize(new byte[SERIALIZED_SIZE]);
    }
}
```

The complete checked-in output is [NonAligned.java](../../tools/dsdl-java-poc/generated/java/poc/NonAligned.java); generation is automated and the output was not manually edited.

## Not implemented

- Full DSDL support, parsing beyond PyDSDL, or a custom DSDL compiler.
- Boolean, floating-point, array, nested, union, service, variable-length, or delimiter-header code generation.
- Cyphal node, transport, CAN driver, v1.0 or v1.1 protocol implementation.
- Hardware testing, interoperability testing, runtime performance/memory measurement, or real-time guarantees.
- Step 2.7 testing/benchmark plan or Step 2.8 final technical decision.

## Blocked and remaining work

- The original PoC working-copy inspection did not contain the Step 2.5 design, Step 2.6 background brief, or ADR-008. Those files were confirmed to exist on the inspected GitHub main branch; the discrepancy is documented in the independent review.
- Python 3.13 could not be launched due to Windows Application Control; the successful run used Python 3.11.4.
- Step 2.4 is already approved as the working strategy and Step 2.5 research is complete with executable validation incorporated into this PoC. The clean regeneration and test run against the reviewed files is recorded in Section 15. Steps 2.7 and 2.8 remain future Phase 2 work.

The result supports a **CONDITIONAL GO** for further investigation. It does not establish complete DSDL support, Cyphal interoperability, target feasibility, protocol compliance, or overall project completion.


---

## Independent review addendum — 1 December 2026

The submitted F1/F2 source package was independently reviewed. The full review, including scope, findings, verified Java test result, repository reconciliation, and remaining actions, is recorded in [step-2.6-independent-review.md](step-2.6-independent-review.md).

Two implementation corrections were made in the reviewed source package:

1. DSDL deserialization now implements Cyphal v1.0 implicit zero extension for missing trailing bits and ignores excessive trailing input, rather than rejecting short arrays. This follows Cyphal v1.0 sections 3.7.1.3–3.7.1.4.
2. The generator now excludes non-field attributes such as constants and explicitly rejects integer fields whose alignment requirement is not one bit.

The Java sources after these corrections compiled using `javac --release 17`, and `poc.PocVerification` printed `Java PoC verification passed.` The Python/PyDSDL generator tests were not rerun in the independent review environment because PyDSDL was not installed and package-network access was unavailable. At that review stage, a clean local regeneration and Python test run remained required; it was completed in the subsequent local validation recorded below.

The two supplied byte vectors were independently recomputed and matched:
- F1: `05 2e fb 78 56 34 12`
- F2: `ed bc 7a fc 0c`

The original statement that Step 2.5, Step 2.6 design, and ADR-008 were absent from the repository is not correct for the inspected GitHub main branch; those records exist there. The original local working-copy state may have differed.

**Updated outcome: CONDITIONAL GO for the bounded F1/F2 generator PoC.** Step 2.6 may proceed to Step 2.7 planning, but the project must not claim full DSDL support, Cyphal conformance, interoperability, Embedded Java execution, hardware support, bounded memory, or real-time performance.

## 15. Clean local integration and validation — 1 December 2026

### Imported archive and comparison

Source archive: `cyphal-j-step-2.6-reviewed.zip`. It contains 18 files: 16 files under `tools/dsdl-java-poc/` and the independent review and PoC results reports under `research/phase-2/`. All 18 extracted files matched the archive byte-for-byte by SHA-256 immediately after extraction. This validation addendum was added to this report after that comparison; no other extracted file was changed by the documentation update or test run.

The reviewed sources were inspected directly:
- `BitCodec.read()` treats source bits beyond the supplied input as zero; generated deserializers read only their declared fields, so excessive trailing bytes are ignored.
- The generator selects `pydsdl.Field` attributes and skips constants.
- The generator rejects integer fields whose alignment requirement is not one bit.

### Environment and dependencies

- OS: Microsoft Windows 10.0.26300.9974.
- Python: 3.11.4.
- pip: 23.1.2.
- Java and javac: 26.0.2; Java sources were compiled for release 17.
- Git: 2.51.0.windows.1.
- Installed project packages: Jinja2 3.1.6, MarkupSafe 3.0.4, Nunavut 3.1.1, PyDSDL 1.25.0.

`requirements.lock` is a version-pinned requirements list. It pins these four package versions but contains no artifact hashes and does not pin Python or platform-specific wheel artifacts; it is not a hash-locked dependency file.

A new isolated environment was created at `tools/dsdl-java-poc/.venv` with:

```powershell
python -m venv tools\dsdl-java-poc\.venv
```

The first sandboxed installation attempt failed because DNS access to the package index was unavailable:

```
ERROR: Could not find a version that satisfies the requirement Jinja2==3.1.6 (from versions: none)
ERROR: No matching distribution found for Jinja2==3.1.6
```

The same command was retried with package-index network access and succeeded without substituting versions:

```powershell
tools\dsdl-java-poc\.venv\Scripts\python.exe -m pip install --disable-pip-version-check -r tools\dsdl-java-poc\requirements.lock
```

Output: `Successfully installed Jinja2-3.1.6 MarkupSafe-3.0.4 nunavut-3.1.1 pydsdl-1.25.0`.

### Commands and results

From the repository root:

```powershell
tools\dsdl-java-poc\.venv\Scripts\python.exe tools\dsdl-java-poc\generate.py
tools\dsdl-java-poc\.venv\Scripts\python.exe -m unittest discover -s tools\dsdl-java-poc\tests -p 'test_*.py' -v
tools\dsdl-java-poc\.venv\Scripts\python.exe tools\dsdl-java-poc\experiments\nunavut_public_api_probe.py
tools\dsdl-java-poc\.venv\Scripts\python.exe -m pip check
$build = Join-Path $env:TEMP ('cyphal-j-step26-reviewed-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $build | Out-Null
javac --release 17 -d $build tools\dsdl-java-poc\src\main\java\poc\BitCodec.java tools\dsdl-java-poc\generated\java\poc\FixedPrimitives.java tools\dsdl-java-poc\generated\java\poc\NonAligned.java tools\dsdl-java-poc\tests\java\PocVerification.java
java -cp $build poc.PocVerification
```

Observed results:

- Generator exited successfully and emitted the F1 and F2 generated Java paths.
- Both generated Java files had unchanged SHA-256 values before and after generation. The unittest `test_generator_is_reproducible_and_matches_checked_in_sources` also passed.
- Python suite: `Ran 4 tests in 1.141s`; `OK`. The four cases were vector agreement, reproducibility, Java compilation/verification, and explicit supported-type mapping.
- Nunavut probe exited successfully. It reported built-in targets `c, cpp, py, js, html`, reported that Java is not a built-in target, and generated two temporary Java probe files through its public generator hook.
- `pip check`: `No broken requirements found.`
- `javac --release 17`: exit code 0.
- Java verification harness: `Java PoC verification passed.`; exit code 0.

No versions were substituted. The one failed dependency-install attempt was resolved by retrying the same pinned install with network access. No other requested validation failed.

**Step 2.6 source integration verdict: CONDITIONAL GO** for the reviewed F1/F2 PoC only. This does not establish complete DSDL support, Cyphal protocol implementation or conformance, interoperability, or Embedded Java compatibility.

## 16. Verification on the PR branch worktree — 1 December 2026

The reviewed archive's 18 paths were extracted into the existing PR #5 branch worktree. The results report was updated with the run record below. To satisfy `git diff --check`, trailing Markdown spaces in the independent review and one extra blank line at the end of the Python test file were normalized; no Java or executable test logic was changed. The generated Java files remained byte-identical through regeneration.

Using the fresh isolated Python 3.11.4 environment at `C:\Users\ADMIN\OneDrive\Documents\ChatGPT\cyphal-j\tools\dsdl-java-poc\.venv`, created from the exact four package pins, the checks were rerun with the PR worktree as the source directory. The environment is outside the PR worktree; the reviewed source under test is inside it.

```powershell
$python = 'C:\Users\ADMIN\OneDrive\Documents\ChatGPT\cyphal-j\tools\dsdl-java-poc\.venv\Scripts\python.exe'
Push-Location $PR_WORKTREE
& $python tools\dsdl-java-poc\generate.py
& $python -m unittest discover -s tools\dsdl-java-poc\tests -p 'test_*.py' -v
& $python tools\dsdl-java-poc\experiments\nunavut_public_api_probe.py
& $python -m pip check
javac --release 17 -d $build tools\dsdl-java-poc\src\main\java\poc\BitCodec.java tools\dsdl-java-poc\generated\java\poc\FixedPrimitives.java tools\dsdl-java-poc\generated\java\poc\NonAligned.java tools\dsdl-java-poc\tests\java\PocVerification.java
java -cp $build poc.PocVerification
Pop-Location
```

Results from this branch-source rerun:

- Generator exited successfully; both generated outputs matched their pre-generation SHA-256 values.
- Final Python unittest output after whitespace normalization: `Ran 4 tests in 0.804s`, `OK`; each of the four tests reported `ok`.
- Nunavut probe exited successfully, listed built-in targets `c, cpp, py, js, html`, and generated two temporary Java probe files using the public extension hook. Its Java built-in target lookup reports the expected unsupported-target/module messages.
- `pip check`: `No broken requirements found.`
- `javac --release 17`: exit code 0.
- Java harness: `Java PoC verification passed.`; exit code 0.

The initial network-restricted dependency install failure and successful retry with network access are recorded in Section 15. No versions were substituted. No requested validation failed on the PR branch worktree.
