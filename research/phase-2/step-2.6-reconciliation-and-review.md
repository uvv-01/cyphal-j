# Step 2.6 — Reviewed PoC Reconciliation Record

**Project author:** Yuvraj Singh  
**Review date:** 1 December 2026  
**Scope:** F1/F2 integer-only DSDL-to-Java generator proof of concept  
**Status:** Source reviewed; Java-side checks reproduced here; Python/PyDSDL clean-environment rerun blocked by unavailable package network.

## 1. Executive verdict

**CONDITIONAL GO — accept the reviewed F1/F2 PoC as a bounded feasibility prototype, not as a complete DSDL generator or Cyphal implementation.**

The reviewed source archive contains the generator, templates, F1/F2 DSDL fixtures, generated Java classes, bit codec, Python and Java test harnesses, reference vectors, dependency pins, Nunavut public-API probe, README, results report, and independent review.

The generator architecture used for this PoC is:

```text
DSDL fixtures
  -> PyDSDL public parser / semantic AST
  -> Cyphal-J-owned F1/F2 mapping
  -> Jinja2 Java templates
  -> generated Java classes + BitCodec
```

The selected route for this limited PoC is direct PyDSDL AST + Jinja2. Nunavut 3.1.1 remains an investigated alternative; it is not imported by the selected generator.

## 2. Corrections required by review

1. **DSDL deserialization semantics:** short input is implicitly zero-extended for missing trailing bits; excessive trailing data is ignored under the Cyphal v1.0 DSDL deserialization rules. The reviewed Java bit codec and generated classes implement this behavior. Applications requiring exact payload length must enforce it at a higher layer.
2. **Generator field mapping:** only PyDSDL Field attributes are serialized. Constants are excluded. Unsupported field categories and integer alignment requirements other than one bit are rejected rather than emitted incorrectly.
3. **Step 2.5 research wording:** the earlier recommendation that Nunavut Java generation was the preferred implementation path is superseded for the small PoC by direct PyDSDL AST + Jinja2, unless a future public Nunavut integration proves cleaner and materially simpler.
4. **Step 2.4 arithmetic:** the corrected weighted scores are A 3.90/5, B 3.05/5, C 4.70/5. Strategy C remains selected.

## 3. Scope actually covered

| Fixture | DSDL fields | Serialized size |
|---|---|---:|
| F1 — FixedPrimitives | uint8, int16, uint32 | 56 bits / 7 bytes |
| F2 — NonAligned | uint3, int5, uint12, int16 | 36 bits / 5 bytes including final byte padding |

Independently recomputed vectors:

| Fixture | Values | Bytes |
|---|---|---|
| F1 | 5, -1234, 0x12345678 | `05 2e fb 78 56 34 12` |
| F2 | 5, -3, 0xabc, -12345 | `ed bc 7a fc 0c` |

The prototype supports only fixed-width signed and unsigned integer fields up to 32 bits in these fixtures. It does not support full DSDL.

## 4. Verification evidence and limits

### Evidence contained in the supplied run record

The supplied Windows run report records:
- Python 3.11.4, Nunavut 3.1.1, PyDSDL 1.25.0, Jinja2 3.1.6, MarkupSafe 3.0.4, JDK 26.0.2.
- Successful dependency installation from the pinned requirements.
- Deterministic generation of two Java files.
- Four Python unittest tests passing.
- Generated Java compiled with `javac --release 17`.
- Java harness output: `Java PoC verification passed.`
- Nunavut public-API probe generated two temporary probe files.
- `pip check` passed.

These are attributed to the supplied run report until a clean checkout rerun is completed in the project repository.

### Checks independently reproduced in this review session

- Reviewed archive contents and inspected the implementation and tests.
- Compiled the reviewed Java sources using OpenJDK 21 with `javac --release 17`.
- Ran `poc.PocVerification`; actual output: `Java PoC verification passed.`
- Python syntax compilation passed for `generate.py`, `nunavut_public_api_probe.py`, and `test_poc.py`.

### Blocked check

A fresh isolated Python dependency installation was attempted in this environment. It failed because package-index DNS/network access is unavailable. PyDSDL and Nunavut are not installed here, so the Python generator/unittest suite and Nunavut probe could not be rerun. No substitute versions were used.

The supplied `requirements.lock` pins package versions but is not a hash-locked, fully reproducible supply-chain lock. Treat it as a version-pinned dependency list.

## 5. What this does not prove

- Complete DSDL language support.
- Cyphal v1.0 or v1.1 protocol conformance.
- CAN transfer processing or CAN driver correctness.
- Interoperability with PyCyphal, LibCANard, or a physical node.
- Embedded Java runtime or MCU compatibility.
- Bounded heap usage, allocation behavior, throughput, latency, determinism, or real-time suitability.
- Production readiness or OpenCyphal endorsement.

## 6. Repository reconciliation action

The reviewed source package is the authoritative corrected F1/F2 PoC input. It must be unpacked into `tools/dsdl-java-poc/` in the repository, preserving its 17 reviewed files, then verified from a clean checkout with the pinned toolchain. Do not hand-recreate generated Java or silently alter the reviewed source while importing it.

The archive and this review record should be committed under Yuvraj Singh's existing Git identity only. Inspect all diffs and commit metadata. Do not add AI, bot, collaborator, or co-author attribution. Do not force-push or rewrite history.

## 7. Final decision

**CONDITIONAL GO for the reviewed F1/F2 DSDL-to-Java feasibility PoC.**

The Java-side verification is reproduced. The Python/PyDSDL generation and test run remains pending a clean network-enabled checkout. Once that is completed and the reviewed files are committed, Step 2.6 can be marked reconciled for its narrow F1/F2 scope. Step 3.1 can then begin.

This is not a GO for full DSDL support or for Cyphal protocol implementation correctness.
