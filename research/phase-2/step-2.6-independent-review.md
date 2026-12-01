# Cyphal-J — Independent Step 2.6 Review

**Review author:** Prepared for Yuvraj Singh
**Review date:** 1 December 2026
**Reviewed input:** `cyphal-j-step-2.6-review.zip`
**Scope:** F1/F2 DSDL-to-Java generator PoC, Java bit codec, generated classes, Nunavut API probe, test harnesses, dependency files, and alignment with the repository's Phase 2 design records.

## 1. Executive decision

**Decision: CONDITIONAL GO — the bounded F1/F2 DSDL-to-Java feasibility PoC is technically credible after the review corrections in the accompanying reviewed source package.**

The submitted work demonstrates a sensible small pipeline:

```text
DSDL fixtures
    -> PyDSDL parser / semantic AST
    -> Cyphal-J-owned AST mapping
    -> Jinja2 Java templates
    -> generated Java value types
    -> shared Java bit codec
```

It does not demonstrate a complete DSDL compiler, Cyphal protocol stack, CAN transport, Embedded Java runtime compatibility, hardware interoperability, performance, memory bounds, or real-time behavior.

The initial Java implementation had one important specification mismatch: it rejected truncated serialized input. Cyphal v1.0 specifies implicit zero extension of missing trailing bits for deserialization. The review package corrects the Java decoder and tests this behavior. A second generator hardening correction excludes DSDL constants from serialized fields and explicitly limits this PoC to integer fields with one-bit alignment.

The patched Java sources independently compile with `javac --release 17` and the Java harness passes in this review environment. The Python/PyDSDL test suite could not be rerun here because PyDSDL is not installed in the review environment and network installation is unavailable. Therefore, the submitted original Python test results remain attributed to the supplied run record, not represented as independently rerun after the review edits.

## 2. What was inspected

The ZIP contains 17 files:
- F1 and F2 DSDL fixtures.
- `generate.py` and the Jinja2 structure template.
- Two generated Java classes and `BitCodec.java`.
- Python `unittest` harness and Java verification harness.
- PyDSDL reference-vector JSON.
- Nunavut public-API probe and its small template.
- README, requirements input, version-pinned requirements file, `.gitignore`.
- Original Step 2.6 PoC results report.

The supplied archive did **not** contain the Phase 2 index, Step 2.5 design, Step 2.6 background design, Step 2.4 strategy record, ADR-008, root README, or the earlier Step 2.2–2.3 documents. Those records were checked separately in the connected `uvv-01/cyphal-j` repository.

## 3. Findings and corrections

### 3.1 DSDL serialization and bit packing

The F1 and F2 fixtures contain only fixed-width signed and unsigned integer fields:
- F1: `uint8`, `int16`, `uint32` — 56 bits / 7 bytes.
- F2: `uint3`, `int5`, `uint12`, `int16` — 36 bits / 5 bytes after final byte padding.

I independently recomputed both supplied byte vectors using a separate bit-accumulation calculation:

| Fixture | Values | Independently recomputed bytes |
|---|---|---|
| F1 | `5, -1234, 0x12345678` | `05 2e fb 78 56 34 12` |
| F2 | `5, -3, 0xabc, -12345` | `ed bc 7a fc 0c` |

Both match the submitted vectors. The Java implementation uses least-significant-bit-first packing and sign-extends signed integer reads. For the supported widths (up to 32 bits), the `long` representation safely holds all unsigned values and intermediate bit patterns.

### 3.2 Important correction: truncated input

The original generated classes threw an exception when the source byte array was shorter than the generated serialized size. That is safe as an application-level exact-length policy, but it is not the Cyphal v1.0 DSDL deserialization rule.

Cyphal v1.0 section 3.7.1.4 specifies implicit zero extension: for deserialization, the serialized representation is treated as if it ended with an infinite sequence of zero bits. Section 3.7.1.3 also specifies ignoring excessive unused data/padding during deserialization. See the [Cyphal v1.0 specification, DSDL serialization rules](https://specification.opencyphal.org/Cyphal_Specification.pdf).

The reviewed package therefore:
- removes the generated fixed-length rejection;
- makes `BitCodec.read()` return zero for source bits beyond the provided array;
- tests a partially truncated F1 value;
- tests a partially truncated, non-byte-aligned F2 value;
- tests an empty input as an all-zero representation;
- tests that excess trailing bytes do not change the decoded fields.

If an application needs strict message-length validation, that policy belongs in a higher layer with knowledge of the transport-reported payload length; it must not be silently confused with the DSDL decoder's zero-extension behavior.

### 3.3 Generator field mapping hardening

The submitted generator iterated `dsdl_type.attributes` and treated every item as a serialized field. PyDSDL distinguishes field attributes from constants; constants are not serialized fields. The reviewed generator now filters to `pydsdl.Field` before mapping fields. It also rejects integer fields whose alignment requirement is not one bit, making the current concatenated-bit-offset assumption explicit.

Padding fields, non-integer types, arrays, nested types, unions, delimited types, services, and integer widths above 32 bits remain unsupported and should fail clearly rather than be emitted incorrectly.

### 3.4 Java bit codec and generated classes

Reviewed positively:
- signed values are emitted using their low-width two's-complement representation;
- signed reads perform sign extension;
- 32-bit unsigned values are represented safely in Java `long`;
- output capacity is checked before writing;
- only the encoded portion of a caller-provided output buffer is cleared/written;
- the output buffer's trailing bytes are preserved;
- the generated classes validate constructor ranges;
- Java source is simple, dependency-free, and uses no reflection.

Remaining limitations:
- no Java equality/hash implementation or richer value-object API (not required for this PoC);
- no explicit malformed-value representation because all supported fields are primitive fixed-width integers;
- no test matrix for every possible field width and offset;
- no generated-source cleanup strategy for stale classes after fixture removal;
- no formal public Java API decision.

### 3.5 Test quality

The submitted test design is useful: it checks deterministic generation, PyDSDL serialization/deserialization, Java compilation, Java byte vectors, range checks, non-byte-aligned fields, and buffer capacity.

Important distinction: the JSON vectors were described as independent, but the supplied report says they were produced by PyDSDL. PyDSDL is independent of the Java generator and is a useful oracle, but it is not a second independent implementation of the protocol. The review independently recomputed the two vectors and obtained the same bytes. Future fixtures should add normative examples or a second implementation where available.

The original four Python tests were not rerun in this review environment because `pydsdl` is not installed and package-network access is unavailable. After the review changes, I independently compiled the patched Java sources with `javac --release 17` and ran `poc.PocVerification`; result:

```text
Java PoC verification passed.
```

This is a verified Java-side result only. It is not a fresh run of the Python generator or the Nunavut probe.

### 3.6 Nunavut investigation

The submitted probe is a meaningful experiment. It distinguishes:
- the built-in Nunavut target loader, which does not provide a Java target in the tested configuration;
- custom template directories, which do not by themselves register a new target;
- a programmatic route using a custom `Language`, `LanguageContext`, and `AbstractGenerator`.

The probe is appropriately kept separate from the selected generator. For the very small F1/F2 scope, direct PyDSDL AST + Jinja2 is simpler. The probe does not constitute a reusable Nunavut Java backend, a packaged plugin, or proof that all Nunavut integration requirements are solved.

### 3.7 Dependency reproducibility

`requirements.in` and `requirements.lock` pin four package versions, but the lock file is not hash-locked and does not record the complete interpreter/platform resolution. It should be described as a version-pinned dependency list, not a fully reproducible supply-chain lock. A later CI step should use a deliberate lock-generation workflow with transitive dependencies and hashes, and record the Python version.

## 4. Repository documentation reconciliation

The connected repository's main branch already contains:
- `research/phase-2/README.md`
- `research/phase-2/step-2.4-implementation-strategy.md`
- `research/phase-2/step-2.5-dsdl-design.md`
- `research/phase-2/step-2.6-dsdl-java-generator-poc.md`
- `design/decisions/ADR-008-java-protocol-engine-native-can-driver.md`
- the root `README.md`

Therefore, the original PoC results statement that these documents were absent from the repository is inaccurate for the inspected GitHub main branch and should be removed or rewritten to say that they were not present in the particular local working copy used by the original run.

The repository's Phase 2 index still describes Step 2.6 as “source/API investigation and PoC plan completed; execution pending.” That status is now stale relative to the supplied PoC and this review. The index should be updated after the reviewed source files and report are committed.

The Step 2.4 score table also contains arithmetic errors. Recomputing the published weights and scores gives:
- Strategy A: **3.90/5**, not 3.95/5.
- Strategy B: **3.05/5**, not 3.00/5.
- Strategy C: **4.70/5**, not 4.65/5.

Strategy C remains the winner, so the decision does not change; the numbers should be corrected in a separate documentation update.

The Step 2.5 research record contains the staged fixture plan F1–F8 and correctly treats F1/F2 as the first PoC slice. Its earlier acceptance wording that truncated input should be rejected must be amended to match the normative implicit-zero-extension rule.

## 5. What this PoC actually proves

**Demonstrated within the submitted scope**
- PyDSDL can parse the two project-owned DSDL fixtures in the reported local environment.
- A small Java generator can map the tested integer-only subset into Java source.
- The submitted vectors match an independent bit-level recomputation.
- The reviewed Java serializer/deserializer passes the available Java harness.
- The Nunavut custom public-generator route is a viable experiment, though not selected for this small PoC.

**Not demonstrated**
- Full DSDL language support.
- All integer widths or all DSDL field forms.
- Boolean, floating-point, arrays, nested composites, unions, delimited types, services, or padding-field generation.
- Complete Cyphal v1.0 conformance.
- Cyphal/CAN transfer processing or CAN hardware integration.
- Interoperability with PyCyphal, LibCANard, or a physical node.
- Execution on MicroEJ, JamaicaVM, Liberica Embedded, or a constrained MCU.
- Bounded heap use, throughput, latency, determinism, or real-time suitability.

## 6. Updated Step 2.6 acceptance status

| Acceptance item | Review status |
|---|---|
| Pinned PyDSDL/Jinja2/Nunavut toolchain used in original run | Reported by supplied run record; not rerun here |
| F1/F2 fixtures parsed | Reported by supplied run record |
| Java generation and deterministic output | Reported by supplied run record; generator now has a small review hardening change pending a fresh regeneration run |
| Java compiles with Java 17 target | Independently verified after review patch |
| F1/F2 byte vectors | Independently recomputed and match |
| Signed/unsigned boundaries | Java harness passes |
| Non-byte-aligned fields | Java harness passes |
| Truncated-input semantics | Corrected to implicit zero extension; Java harness passes |
| Excess trailing input | Java harness passes |
| Nunavut public API route | Reported by supplied run record; source probe inspected, not rerun here |
| Fully reproducible clean install | Not yet established; lock is not hash-locked |
| Full DSDL support | Explicitly out of scope |
| Cyphal interoperability / hardware / embedded runtime | Not tested; explicitly out of scope |

**Step 2.6 outcome:** The bounded F1/F2 feasibility objective is met at a CONDITIONAL GO level, subject to one clean local regeneration and full Python test run against the reviewed files. This is sufficient to proceed to Step 2.7 planning; it is not sufficient to begin claiming a complete generator or Cyphal implementation.

## 7. Recommended next work

1. On the project machine, install from `requirements.lock`, run `generate.py`, and run the four Python unit tests against the reviewed generator changes.
2. Run the Nunavut public API probe once more in the same clean environment.
3. Correct the Step 2.5 truncated-input acceptance criterion and the inaccurate “files absent” statement in the results report.
4. Update the Phase 2 index to mark Step 2.6 PoC executed and independently reviewed, with the clean Python rerun as the remaining reproducibility check.
5. Correct the Step 2.4 weighted-score arithmetic.
6. Start Step 2.7: protocol requirement traceability, test layers, independent interoperability strategy, and benchmark methodology.

Do not expand F1/F2 into F3–F8 until the Step 2.7 test strategy and the Java type/serialization design have been agreed.

## 8. References

- [Cyphal v1.0 specification — alignment, padding, and DSDL serialization](https://specification.opencyphal.org/Cyphal_Specification.pdf)
- [PyDSDL 1.25.0 documentation](https://pydsdl.readthedocs.io/en/stable/)
- [PyDSDL type model and field-offset API](https://pydsdl.readthedocs.io/en/stable/pages/pydsdl.html)
- [Nunavut](https://github.com/OpenCyphal/nunavut)
