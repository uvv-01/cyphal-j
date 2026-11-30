# Step 2.6 — DSDL Java Generator Proof of Concept

**Project:** Cyphal-J  
**Research stage:** Phase 2 — Technical Design  
**Status:** PoC preparation and API inspection completed; executable PoC pending  
**Date:** 30 November 2026  
**Intended project author:** Yuvraj Singh

## 1. Purpose

Step 2.5 proposed evaluating PyDSDL and Nunavut for build-time Java generation. This step converts that proposal into an executable, acceptance-tested experiment.

This record distinguishes completed research from work not yet run:

- Completed: current release and source/API inspection, dependency requirements, extension risks, proposed fixtures, and acceptance criteria.
- Not yet executed: installing the toolchain, registering a Java target, generating Java, compiling it, and comparing serialized bytes with independent vectors.

No generated Java class, passing test, or working Java target is claimed here. The first experiment is desktop/build-time work and does not require a CAN adapter or embedded board.

## 2. Current toolchain findings

### Nunavut

The current stable release identified on 30 November 2026 is **3.1.1**, published 11 November 2026. Its project metadata declares Python >=3.11 and PyDSDL >=1.25.0.

Nunavut exposes the PyDSDL AST to Jinja2 templates. Its documented built-in targets are C, C++, Python, and HTML; Java is not a built-in target.

Inspection of the 3.1.1 source found:
- LanguageContextBuilder creates a language context.
- LanguageClassLoader imports a language module under nunavut.lang.<language>.
- The language module may provide a concrete Language class; otherwise Nunavut uses a generic language object.
- Language configuration is loaded from packaged language configuration resources.
- Programmatic generation entry points include generate_all_for_language(), generate_all_from_namespace(), and generate_all_from_namespace_with_generators().
- The CLI exposes custom template and support-template directory options.

**Important implication:** providing a templates directory alone does not register a new Java target. A working Java target needs a valid language context and compatible generator/support setup. The exact clean extension route must be demonstrated against the pinned release.

Source files inspected:
- src/nunavut/lang/__init__.py
- src/nunavut/lang/_language.py
- src/nunavut/lang/_config.py
- src/nunavut/_generators.py
- pyproject.toml

### PyDSDL

Nunavut 3.1.1 requires pydsdl >=1.25.0. PyPI lists PyDSDL 1.25.0, released 28 July 2026. PyDSDL parses DSDL namespaces and produces a semantically analyzed AST.

### Candidate PoC toolchain

| Component | Candidate | Reason |
|---|---|---|
| Python | 3.11.x | Meets Nunavut's declared minimum |
| Nunavut | 3.1.1 | Current stable release identified on 30 Nov 2026 |
| PyDSDL | 1.25.0 | Current stable release identified; satisfies Nunavut dependency |
| Java compiler | JDK 17 initially | Conservative baseline for compiling generated source; not the final Embedded Java runtime decision |

These are PoC pins, not permanent project-wide choices. Record the exact Python patch version, transitive dependencies, JDK distribution/version, and platform when the experiment is actually run. Generate a lock file only after resolving the environment; do not invent one.

## 3. Critical extension feasibility question

The PoC must answer:

> Can Cyphal-J add Java generation to Nunavut 3.1.1 through a clean, maintainable integration using public APIs, without patching Nunavut internals or relying on fragile import tricks?

Test these routes in order.

### Route A — Nunavut language integration

Investigate whether an external Java language support module can be made discoverable by Nunavut's language loader through a supported, maintainable mechanism. It must provide the target-language metadata, a Language implementation where required, templates, and support generation.

Acceptance requires clean setup and no monkey-patching or edits to the installed Nunavut package.

### Route B — Public programmatic generation API

If Route A is not a supported extension mechanism, investigate Nunavut's public programmatic APIs with a custom language object and generator classes. Confirm that the required classes and entry points are public and stable enough for a separately maintained integration.

Do not rely on private methods or undocumented internal module layout without recording that as a blocker.

### Route C — Direct PyDSDL AST + Jinja2

If Nunavut cannot be extended cleanly, evaluate a small separate generator consuming PyDSDL's public AST and using Jinja2. This is a fallback, not the preferred first choice. It must not reimplement DSDL parsing, type resolution, or semantic validation.

### Explicit NO-GO condition

If the only viable Nunavut integration requires monkey-patching, modifying the installed package, or maintaining a broad fork, reject that route as the generator foundation. Evaluate Route C instead.

## 4. Proposed PoC layout

Create these directories only when executable PoC code is ready to be committed:

~~~
tools/
  dsdl-java-poc/
    README.md
    requirements.in
    requirements.lock
    generator/
    templates/
      StructureType.j2
      UnionType.j2
      DelimitedType.j2
      ServiceType.j2
    support-templates/
    dsdl/
      cyphal_j/
    expected/
    generated/
    tests/
~~~

Generated output must be clearly marked and reproducible. Do not create empty placeholders just to make the tree look complete.

## 5. Minimal DSDL fixture matrix

Use a small project-owned test namespace, separate from the regulated uavcan namespace.

| Fixture | Feature | Required evidence |
|---|---|---|
| F1 | Fixed-width primitive fields | Generated Java compiles; exact bytes match reference |
| F2 | Non-byte-aligned fields | Bit ordering and byte-crossing fields match reference |
| F3 | Fixed-size primitive array | Correct order and serialized length |
| F4 | Bounded variable-length array | Correct encoded length, capacity, invalid-length rejection |
| F5 | Nested composite | Correct nested serialization |
| F6 | Tagged union | Correct tag, selected alternative, invalid-tag handling |
| F7 | Delimited composite / extent | Correct delimiter and nested/top-level handling |
| F8 | Service request and response | Correct generation of both constituent types |

Start with F1 and F2 only. Add later fixtures incrementally. Verify exact DSDL syntax and expected wire representation against the pinned Cyphal v1.0 specification and PyDSDL behavior before committing fixtures.

## 6. Java generation constraints

Generated Java must compile as plain Java source and must not require Python or Nunavut at runtime.

Initial requirements:
- Deterministic mapping from DSDL names to Java class and field names.
- Explicit mappings for signed, unsigned, floating-point, boolean, and void/padding fields.
- Support for non-byte-aligned fields.
- Explicit bounded handling for variable-length arrays.
- No reflection-based runtime schema interpretation.
- Avoid boxed collections in serialization hot paths unless justified by measurement.
- Shared bit-level read/write support in a small runtime helper.
- Explicit output capacity and input bounds checks.
- Defined malformed-input and decoding error behavior.
- Reproducible generation from DSDL, tool versions, templates, and options.

Do not stabilize the public Cyphal-J serialization API based on this PoC alone.

## 7. Verification plan

Round-trip tests are necessary but insufficient because an encoder and decoder can share the same defect.

For each fixture:
1. Parse DSDL with the pinned toolchain.
2. Generate Java without manual edits.
3. Compile generated source with the selected JDK.
4. Serialize known values and compare exact bytes against independent reference vectors.
5. Deserialize reference bytes and verify field values.
6. Test round trips.
7. Test truncation, insufficient output capacity, invalid array lengths, invalid union tags, and delimiter boundaries where applicable.
8. Regenerate and compare output to verify deterministic generation.
9. Record allocation behavior and maximum buffer use.

Expected bytes must come from normative examples or an independent trusted implementation, never from the Java implementation under test.

## 8. First local environment commands

Run from the repository root on a machine with Python 3.11 and a JDK installed.

~~~
python3.11 -m venv .venv
~~~

Activate:
- Linux/macOS: source .venv/bin/activate
- Windows PowerShell: .venv\Scripts\Activate.ps1

Install candidate toolchain:

~~~
python -m pip install --upgrade pip
python -m pip install "nunavut==3.1.1" "pydsdl==1.25.0"
nnvg --version
python -m pip show nunavut pydsdl
java -version
javac -version
~~~

Capture resolved versions only after installation succeeds:

~~~
python -m pip freeze > tools/dsdl-java-poc/requirements.lock
~~~

This freeze file records resolved versions but is not a hash-locked supply-chain lock. A hash-locked requirements file can be added once the resolver workflow is selected.

Do not run generation until clean target-language registration has been demonstrated. The ordinary custom-templates option alone is not proof that Java is registered as a target.

## 9. Acceptance criteria

The generator PoC receives **GO** only if:
- The pinned environment installs successfully.
- Java target integration works in a clean environment through a maintainable interface.
- F1 and F2 parse and generate without manual edits.
- Generated Java compiles.
- Exact serialized bytes match independent vectors.
- Deserialization of reference bytes yields expected values.
- Invalid/truncated input is rejected safely.
- Repeated generation is deterministic.
- Python and Nunavut are not runtime dependencies of generated Java.
- Tested buffer and array bounds are explicit.

If integration is maintainable but serialization is incomplete, retain CONDITIONAL GO and isolate the defect. If no clean integration route exists, reject that route and evaluate the direct PyDSDL generator fallback.

## 10. Risks

| Risk | Mitigation |
|---|---|
| Template directories do not register a target language | Test language loading and public generator APIs first |
| Target requires undocumented Nunavut internals | Prefer direct PyDSDL AST generation or reconsider |
| Java naming differs from DSDL naming | Specify and test deterministic mapping and keyword handling |
| Bit-level serializer has subtle defects | Use independent expected vectors, not only round trips |
| PoC covers only a subset of DSDL | Publish an exact feature matrix; do not claim full support |
| Toolchain changes | Pin versions and retain regeneration tests |
| Desktop JVM differs from Embedded Java | Treat this as generator correctness only; test embedded runtime separately |

## 11. GitHub deliverables for Step 2.6

Add these only when the corresponding work exists:
- This research/PoC record.
- A GitHub issue tracking executable PoC acceptance criteria.
- tools/dsdl-java-poc/README.md with setup and reproducibility instructions.
- Pinned Python requirements and an actually generated lock file.
- Project-owned DSDL fixtures.
- Generator source and templates.
- Generated Java output or reproducible generation instructions.
- Java runtime helper source.
- Unit tests and independent expected byte vectors.
- CI workflow to regenerate, compile, and test.
- A PoC results report containing versions, commands, environment, output, failures, and verdict.

Do not create a release, publish a Maven Central package, or claim a usable generator based on this research record.

## 12. Current verdict

**CONDITIONAL GO — proceed to the executable PoC, but do not yet commit to Nunavut as the permanent Java generator foundation.**

### Completed in this research pass
- Inspected Nunavut 3.1.1 release metadata and package requirements.
- Inspected language context and language class loading implementation.
- Confirmed the distinction between template overrides and target-language registration.
- Identified PyDSDL 1.25.0 as the current stable baseline.
- Defined integration routes, a staged fixture matrix, and independent verification criteria.

### Still outstanding
- Install and lock the toolchain in a real environment.
- Demonstrate Java target registration or a public programmatic route.
- Generate and compile F1/F2.
- Compare against independent byte vectors.
- Record test output and revise the verdict.

## 13. References

- Nunavut 3.1.1 release: https://github.com/OpenCyphal/nunavut/releases/tag/3.1.1
- Nunavut 3.1.1 project metadata: https://github.com/OpenCyphal/nunavut/blob/3.1.1/pyproject.toml
- Nunavut language context: https://github.com/OpenCyphal/nunavut/blob/3.1.1/src/nunavut/lang/__init__.py
- Nunavut language loader: https://github.com/OpenCyphal/nunavut/blob/3.1.1/src/nunavut/lang/_language.py
- Nunavut generator API: https://nunavut.readthedocs.io/en/latest/docs/api/nunavut.html
- Nunavut template guide: https://nunavut.readthedocs.io/en/latest/docs/templates.html
- PyDSDL 1.25.0: https://pypi.org/project/pydsdl/1.25.0/
- PyDSDL documentation: https://pydsdl.readthedocs.io/en/stable/
- Cyphal v1.0 specification: https://specification.opencyphal.org/Cyphal_Specification.pdf
- OpenCyphal public regulated DSDL definitions: https://github.com/OpenCyphal/public_regulated_data_types

---
**Research integrity note:** This is a PoC preparation and API-feasibility record. It is not a report of a successful executable PoC. No Java target, generated class, compiled output, passing test, protocol conformance, or Embedded Java validation is claimed.


## 14. Additional source inspection — 1 December 2026

A second source-level review refined the extension decision and corrected the initial environment assumption.

### 14.1 Nunavut language extension mechanics

The Nunavut 3.1.1 source shows that:

- `LanguageClassLoader.to_language_module_name(name)` resolves a language name to `nunavut.lang.<name>`.
- `load_language_module()` imports that module using Python's import machinery.
- Language configuration is discovered from resources packaged under Nunavut's language package.
- The CLI's custom template directories override templates for an already selected target language; they do not independently add a new target language.
- `LanguageContextBuilder` creates contexts through the built-in loader.
- The public `LanguageContext` and `Language` types are constructible, and `generate_all_for_language()` accepts custom code-generator class types.

This means there is no obvious documented external language-plugin entry point in the inspected CLI/loader path. However, the public programmatic constructors and generator hooks make a minimal custom `LanguageContext` experiment worth testing before rejecting Nunavut entirely.

**Updated route order:**
1. Try a minimal programmatic integration using only public Nunavut classes and generator hooks.
2. Confirm it works in a clean environment without monkey-patching, private methods, package modification, or reliance on undocumented import tricks.
3. If it is awkward or fragile, move to direct PyDSDL AST + Jinja2.
4. Do not treat using the built-in `py` target with Java templates as a proper Java target merely because the output extension can be overridden. It may be useful as a throwaway diagnostic, but not as the accepted architecture unless target metadata, generation semantics, support code, and maintainability are all demonstrated.

### 14.2 PyDSDL provides useful public verification facilities

The PyDSDL 1.25.0 documentation confirms these public top-level APIs:

- `pydsdl.read_namespace()` and `pydsdl.read_files()` parse DSDL into annotated AST types.
- `pydsdl.serialize()` serializes values according to a parsed schema.
- `pydsdl.deserialize()` decodes bytes according to a parsed schema.
- Composite types expose `iterate_fields_with_offsets()`, which yields fields with bit offsets and is directly relevant to code generation.

This supports a direct generator architecture without reimplementing DSDL parsing or semantic validation:

```text
DSDL source
    |
    v
PyDSDL public parser / annotated AST
    |
    v
Cyphal-J Java generator + Jinja2
    |
    v
Generated Java types and bounded serialization helpers
```

For test oracles, PyDSDL's serializer/deserializer can provide a reference independent of the Java generator. To reduce correlated-defect risk, selected vectors should additionally be checked against normative examples or another independent implementation where practical. Round trips alone remain insufficient.

### 14.3 Experimental alternative reviewed

The OpenCyphal-Garage `llvm-dsdl` repository was identified as another DSDL compiler/code-generation experiment. Its own README explicitly labels it experimental and warns users not to rely on it to generate types; it describes Nunavut as the production-facing product. It is therefore not selected as the PoC foundation. It may be monitored as background research, but introducing its LLVM/C++ toolchain would add unnecessary complexity to this Java generator experiment.

### 14.4 Corrected local toolchain assumptions

The available research container was inspected directly:

- Python 3.13.5 is installed.
- OpenJDK/Javac 21 are installed.
- Jinja2 is installed.
- Nunavut and PyDSDL are not installed.
- Network access is disabled in this container.

Nunavut 3.1.1 metadata declares Python >=3.11 and lists Python 3.13 support. Therefore, Python 3.11 is **not** a mandatory requirement for this experiment; Python 3.13.5 is a valid candidate to try. PyDSDL 1.25.0 is distributed as a pure-Python wheel, but its exact runtime compatibility must still be verified by installation and tests.

JDK 21 can be used for the PoC compiler while targeting Java 17 bytecode/API compatibility with `javac --release 17`, provided the generated source and test harness compile under that release. This does not establish compatibility with any Embedded Java runtime.

The remaining blocker in this container is that the dependencies are absent and package-network access is disabled. A local development environment with package access is needed for executable validation.

### 14.5 Updated recommendation

**Preferred generator foundation: PyDSDL public AST + a small Cyphal-J-owned Jinja2 generator, unless the public Nunavut programmatic integration experiment proves to be clean and materially simpler.**

This recommendation is a design preference pending the executable comparison, not a final toolchain lock. PyDSDL remains the parser and semantic-analysis authority either way.

The PoC must compare the two candidate routes on:
- setup complexity and dependency count;
- use of documented/public APIs;
- ability to generate all required Java type forms;
- support for deterministic output;
- ability to share small Java serialization helpers;
- testability against PyDSDL reference serialization;
- long-term maintenance cost.

### 14.6 References added

- Nunavut 3.1.1 package metadata and supported Python classifiers: https://pypi.org/project/nunavut/3.1.1/
- Nunavut 3.1.1 language context implementation: https://github.com/OpenCyphal/nunavut/blob/3.1.1/src/nunavut/lang/__init__.py
- Nunavut 3.1.1 language loader implementation: https://github.com/OpenCyphal/nunavut/blob/3.1.1/src/nunavut/lang/_language.py
- Nunavut template guide: https://nunavut.readthedocs.io/en/latest/docs/templates.html
- PyDSDL 1.25.0 API documentation: https://pydsdl.readthedocs.io/en/stable/pages/pydsdl.html
- Experimental LLVM DSDL project and its stated limitations: https://github.com/OpenCyphal-Garage/llvm-dsdl

**Research integrity update:** This addendum improves source-level understanding and corrects the Python/JDK setup assumptions. It does not report an executable generator, compiled Java output, or passing tests.
