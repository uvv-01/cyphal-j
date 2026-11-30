# Step 2.5 — DSDL Design and Java Code-Generation Feasibility

**Project:** Cyphal-J  
**Research stage:** Phase 2 — Technical Design  
**Status:** Research decision — CONDITIONAL GO  
**Date:** 30 November 2026  
**Depends on:** Approved Step 2.4 implementation strategy  
**Intended project author:** Yuvraj Singh

## 1. Executive decision

**Recommended direction: use PyDSDL and Nunavut as the DSDL parsing/model and template-generation foundation, and investigate a custom Java target implemented through Nunavut's template and language-extension mechanisms. Do not write a new DSDL parser or compiler at this stage.**

Nunavut is explicitly designed as a DSDL source-to-source generator. It exposes the PyDSDL abstract syntax tree to Jinja2 templates and documents custom template directories, template overrides, support templates, and language-specific integration. Its currently documented built-in language support does not include Java. Therefore, Java output is technically plausible but is not an existing supported target that can simply be switched on.

This earns **CONDITIONAL GO** because the documented extension architecture is promising, but the Java target has not yet been implemented or validated. The next proof must show that a pinned Nunavut/PyDSDL toolchain can generate compilable Java for representative DSDL types and that the resulting serializer/deserializer matches independent reference vectors.

This step does not authorize a full DSDL compiler, a general-purpose Java runtime parser, or claims of complete DSDL support.

## 2. What DSDL contributes to Cyphal-J

DSDL (Data Structure Description Language) defines strongly typed message and service data structures. A message type describes a publish-subscribe payload. A service type contains separate request and response types.

DSDL is more than a list of Java fields. The compiler must understand the data model, type dependencies, field ordering, bounds, alignment, type evolution and serialization rules. The serialization representation is defined by the Cyphal specification, not by Java's in-memory object layout.

Important design properties from the Cyphal v1.0 specification:

- Serialized data has statically bounded size; variable-size fields have designer-defined maximum limits.
- The format is bit-oriented. Within a byte, bits are processed least-significant-bit first; multi-byte numeric values use least-significant-byte-first ordering.
- Primitive fields can have widths that are not multiples of eight, so a serializer cannot assume every field starts at a byte boundary.
- Fixed-length arrays serialize as repeated elements without a variable-length prefix.
- Variable-length arrays include an implicit length field before their elements.
- Tagged unions include an implicit tag before the selected alternative.
- Delimited composite types use a 32-bit delimiter header when nested inside another serialized object; top-level handling differs.
- Extent and sealing affect the maximum serialized representation and forward-compatible evolution behavior.
- Deserializers must correctly handle the specified treatment of unused trailing data and padding.

The exact rules and corner cases must be taken from the pinned normative specification and converted into tests. This summary is not a substitute for the specification.

## 3. Toolchain investigation

### 3.1 PyDSDL

PyDSDL parses DSDL definitions and produces the structured type model used by Nunavut. Cyphal-J should consume that model rather than independently reimplementing the DSDL grammar and semantic analysis.

Potential responsibilities:
- Parse DSDL namespaces and definitions.
- Resolve referenced types and dependencies.
- Validate definitions and semantic constraints.
- Expose primitive, array, composite, union and service type information to generation templates.

The Python toolchain would run during development/build-time generation. The generated Java code should not require Python or Nunavut at runtime.

### 3.2 Nunavut

Nunavut describes itself as a DSDL source-to-source compiler/transpiler. It uses PyDSDL and Jinja2 templates to generate source code and other artifacts from the DSDL type model.

The documentation confirms:
- Custom template directories can be supplied.
- Custom templates can override built-in templates.
- Separate support templates can be supplied.
- Templates can inspect the PyDSDL type model.
- The generator can emit per-type files and index/namespace files.
- The generator has a language context and extension points, but a new target language may require glue/integration code beyond writing templates.

The documented built-in target languages currently include C and experimental C++; Python support is also documented in the project/tooling ecosystem. Java is not listed as a built-in supported target. We must not describe Nunavut as already supporting Java.

### 3.3 Custom Java target feasibility

A custom Java target appears feasible in principle. A robust implementation likely needs more than a handful of Jinja files:
1. Target-language registration or a small generation driver using the documented Python API.
2. Java type-mapping and naming rules.
3. Templates for supported PyDSDL composite/type categories.
4. Generated support classes for bit-level serialization and deserialization.
5. Namespace and dependency output.
6. Stable generator options and deterministic output.
7. A pinned and tested Python/Nunavut/PyDSDL environment.

Before coding this integration, inspect the exact installed/released Nunavut API and version. Documentation pages can describe a newer prerelease API than the version selected for the project. Pin a known toolchain version and test against that version; do not build against moving documentation alone.

## 4. Recommended generation pipeline

```text
DSDL source definitions
        |
        v
PyDSDL parser and semantic model
        |
        v
Nunavut generator / Java target integration
        |
        +---- Java type templates
        +---- Java serialization support
        +---- Java deserialization support
        +---- namespace / metadata output
        |
        v
Generated Java source
        |
        v
Java compiler and generated-code tests
        |
        v
Cyphal-J API and protocol engine
```

Key boundary:
- PyDSDL/Nunavut are build-time developer tools.
- Generated Java types and small support classes are runtime artifacts.
- The protocol engine consumes generated types through a stable internal serialization contract.
- No runtime DSDL parser is planned.

Generated code should be reproducible from the DSDL source, generator version, template version and explicit options. CI should be able to regenerate and detect unexpected diffs.

## 5. Java representation strategy

The generator should favor predictable storage and avoid unnecessary allocation, while keeping the generated API usable.

### 5.1 Primitive types

| DSDL category | Initial Java representation | Important constraint |
|---|---|---|
| Boolean | `boolean` | Validate and serialize using the DSDL bit representation |
| Signed integer up to 32 bits | `int` or narrower where API clarity justifies it | Validate the declared bit-width range |
| Unsigned integer up to 32 bits | `int` as raw bits or a wider Java type | Provide explicit unsigned/range helpers; do not silently treat all values as signed |
| Signed/unsigned 64-bit | `long` raw 64-bit representation with explicit unsigned helpers where needed | Java has no primitive unsigned 64-bit type |
| Float16 | Explicit 16-bit representation, likely `short` raw bits plus conversion helpers | Do not assume Java has a native half-precision primitive |
| Float32 | `float` | Preserve specified IEEE-754 bit behavior |
| Float64 | `double` | Preserve specified IEEE-754 bit behavior |
| Void/padding | No application field | Serializer must still honor the specified bit layout |

These are candidate mappings, not a finalized public API. Exact integer range checks, casts and NaN handling must follow the specification.

### 5.2 Fixed-length arrays

Candidate representation:
- Primitive arrays for primitive element types.
- Fixed-size generated storage for nested composite elements.
- Explicit element-count validation where the Java type system cannot express the DSDL length.

Avoid representing every field as a generic boxed collection. That would add object overhead and unpredictable allocation.

### 5.3 Variable-length arrays

DSDL provides a compile-time maximum capacity. The Java representation should preserve that bound.

Candidate options:
- A fixed-capacity backing array plus a current logical length.
- A reusable bounded container with explicit capacity and length.
- A caller-provided or reusable buffer for serialized bytes.

Do not silently grow a collection beyond the DSDL maximum. Define what happens when a caller sets an invalid length or deserialization receives an invalid encoded length: fail with a defined decoding/validation error, without corrupting state or allocating without limit.

### 5.4 Composite types and unions

- Generate one Java type per DSDL type.
- Represent nested types using generated classes.
- Represent tagged unions with an explicit discriminator and a representation of the selected alternative.
- Validate the discriminator before accessing or serializing an alternative.
- Avoid allocating every possible union alternative if a bounded reusable representation is practical.

The best union representation depends on the generator prototype and target runtime constraints.

## 6. Serialization and deserialization design

The serializer must implement DSDL wire encoding. It must never serialize Java object memory directly.

### 6.1 Bit-level cursor

A shared internal bit cursor is a strong candidate:
- Maintains a bounded byte buffer and bit offset.
- Writes/reads bits in the specified least-significant-bit-first order.
- Handles fields crossing byte boundaries.
- Handles little-endian multi-byte numeric values.
- Checks capacity and input bounds before every operation.
- Has explicit behavior for alignment and padding.
- Does not allocate a new temporary object for every field operation.

A byte-only cursor would be insufficient because valid DSDL fields can be non-byte-aligned.

### 6.2 Generated type methods

Candidate internal contract (illustrative only; not approved public API):

```java
interface DsdSerializable {
    int serializedBitLength();
    void serialize(BitWriter writer);
    void deserialize(BitReader reader);
}
```

This is a design sketch, not final source code. It may need a context object for extent, nested delimiter handling, strictness, and error reporting. Avoid exposing an unstable low-level contract publicly before the proof of concept.

### 6.3 Variable-length and delimited types

The implementation must distinguish:
- Variable-length array's implicit element count.
- Delimiter header for nested delimited composite objects.
- Top-level serialization rules for delimited types.
- Type extent versus the actual serialized length.

A serializer may need to reserve the delimiter header and fill it after serializing the nested object, or use a bounded two-pass calculation. The selected method should avoid unbounded buffering and be validated against normative examples.

### 6.4 Error model

The generated/runtime support should report defined failures for:
- Insufficient output capacity.
- Truncated input.
- Invalid array length.
- Invalid union tag.
- Invalid nested delimiter length.
- Invalid field value/range where validation is required.
- Malformed or inconsistent data.

Errors should not result in partial silent success. The API should document whether an object may be partially mutated after failed deserialization; a safer decode-into-temporary or reset-on-failure policy may be needed, balanced against allocation constraints.

## 7. Memory and Embedded Java considerations

The generator should make bounds explicit and testable.

Design requirements:
1. Every variable-length field has a known maximum capacity from its DSDL definition.
2. Serialized-size calculations are bounded and checked for integer overflow.
3. Reusable buffers should be supported.
4. Avoid per-field boxing and reflection in the serialization hot path.
5. Avoid runtime reflection-based schema interpretation.
6. Avoid hidden unbounded collection growth.
7. Make object construction and reset behavior explicit.
8. Keep generated support dependencies small and compatible with the eventual Java baseline.
9. Measure generated object size and allocation behavior on actual candidate runtimes rather than assuming desktop-JVM results apply to MCU-oriented runtimes.

A fully allocation-free API is not promised. The first goal is bounded, explainable allocation behavior.

## 8. Generator strategy options

| Option | Description | Assessment |
|---|---|---|
| A. Custom Nunavut Java target | Use PyDSDL model and Nunavut templates/glue to generate Java | **Preferred; CONDITIONAL GO** |
| B. Generate only metadata, hand-write Java types | Use parser metadata but manually author type classes/serializers | Useful for a tiny PoC; poor long-term coverage and maintenance |
| C. Write a new DSDL parser/compiler | Independently parse and generate all DSDL | **NO-GO at this stage**; duplicates substantial existing tooling and adds semantic risk |
| D. Runtime DSDL parser | Interpret DSDL definitions on the embedded target | **NO-GO for initial design**; runtime footprint and complexity are unnecessary for the intended static embedded use |

The preferred route is A, but the first prototype should be deliberately narrow. If Nunavut's current extension API cannot support a maintainable Java target without invasive modification, reassess rather than forcing a fragile fork.

## 9. Proof-of-concept acceptance criteria

The next step should build a minimal generator experiment, not the complete type system.

### Representative DSDL cases

At minimum:
1. A sealed structure with fixed-width primitive fields.
2. A non-byte-aligned field sequence.
3. A fixed-length primitive array.
4. A bounded variable-length array.
5. A nested composite type.
6. A tagged union.
7. A delimited composite type with extent.
8. A service definition with separate request and response types.

The PoC does not need to implement every DSDL language feature, but it must state exactly which cases it supports.

### Verification

For each supported case:
- Generate Java from DSDL using a pinned toolchain.
- Compile generated source with the chosen Java baseline.
- Verify serialized bytes against normative examples or trusted independent reference vectors.
- Verify deserialization of known byte sequences.
- Verify round-trip serialization/deserialization.
- Test malformed input, truncation, invalid lengths and invalid union tags.
- Test maximum-size values and boundary bit alignments.
- Verify deterministic generation: identical inputs and tool versions produce identical output.
- Record memory allocations and buffer bounds for the PoC.

Round-trip tests alone are not sufficient: a serializer and deserializer can share the same bug. Independent expected byte vectors are mandatory.

### Acceptance gate

The generator path advances only if:
- The parser accepts the test DSDL definitions.
- Generated Java compiles without manual editing.
- Supported types match independent wire-format vectors.
- Bounds and failure behavior are explicit.
- Generated code does not require Python/Nunavut at runtime.
- The extension can be maintained without an uncontrolled fork or brittle patching.

## 10. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Nunavut's current public API differs from documentation | Pin a release and verify the exact API before implementation |
| Java target requires more glue than expected | Prototype target registration and one primitive structure first |
| Incorrect bit-level encoding | Use normative examples and independent byte vectors |
| Unsigned values mishandled by Java | Define explicit unsigned helpers and range tests |
| Variable arrays allocate unpredictably | Use bounded capacity and explicit logical length |
| Nested delimiter handling is wrong | Add separate nested and top-level test cases |
| Generated output is unstable | Pin versions, sort outputs and test reproducibility |
| Generated API becomes difficult to maintain | Keep generated code minimal and put reusable logic in small support classes |
| DSDL specification evolves | Pin specification revision and record supported features/version |

## 11. Scope boundaries

In scope for the first generation experiment:
- Cyphal v1.0 DSDL definitions needed for the initial CAN baseline.
- A narrow representative set of serializable types.
- Static build-time generation.
- Generated Java types and serialization support.

Out of scope for the first experiment:
- A new DSDL grammar/parser.
- Runtime DSDL interpretation.
- Full coverage of every DSDL feature before the proof of concept.
- Automatic support for evolving v1.1-specific application semantics.
- Claiming full DSDL compliance based on a small sample.
- Premature public API stabilization.

## 12. Verdict

### Overall: CONDITIONAL GO

| Decision | Verdict |
|---|---|
| Use PyDSDL for parsing and semantic model | GO |
| Evaluate Nunavut as generation framework | GO |
| Build custom Java target/templates | CONDITIONAL GO |
| Use generated Java for runtime types | CONDITIONAL GO, pending PoC |
| Hand-write a separate parser/compiler | NO-GO |
| Runtime DSDL parser on embedded device | NO-GO for initial scope |
| Claim full DSDL feature coverage | NO-GO until exhaustive evidence exists |

**Reason:** The existing toolchain already provides the difficult foundation of DSDL parsing and a template-driven code-generation framework. A custom Java target is a credible extension path, but its actual feasibility, correctness and maintainability have not yet been demonstrated.

## 13. Next action

Step 2.6 should perform a narrow feasibility proof of concept. Before implementing the generator, pin the Nunavut/PyDSDL versions, create representative DSDL fixtures, inspect the selected release's extension API, and generate one simple Java type. Expand only after compilation and independent serialization-vector tests pass.

## 14. References

- [Cyphal v1.0 specification — DSDL and serialization](https://specification.opencyphal.org/Cyphal_Specification.pdf)
- [Nunavut source repository](https://github.com/OpenCyphal/nunavut)
- [Nunavut template language guide](https://nunavut.readthedocs.io/en/latest/docs/templates.html)
- [Nunavut language generation guide](https://nunavut.readthedocs.io/en/latest/docs/languages.html)
- [Nunavut API documentation](https://nunavut.readthedocs.io/en/latest/docs/api/nunavut.html)
- [Nunavut CLI documentation](https://nunavut.readthedocs.io/en/latest/docs/cli.html)
- [PyDSDL source repository](https://github.com/OpenCyphal/pydsdl)
- [Regulated public DSDL definitions](https://github.com/OpenCyphal/public_regulated_data_types)

---
**Research integrity note:** This document records a design recommendation based on the public documentation and specification references listed above. It does not claim that Cyphal-J already has a Java generator, complete DSDL support, verified serialization, or runtime-tested bounded memory behavior.
