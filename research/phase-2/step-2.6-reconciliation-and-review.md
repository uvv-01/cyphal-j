# Step 2.6 — Reviewed PoC Reconciliation Record

**Project author:** Yuvraj Singh  
**Review date:** 1 December 2026  
**Scope:** F1/F2 integer-only DSDL-to-Java generator proof of concept  
**Status:** Reviewed source package integrated; fresh Python/PyDSDL and Java-side verification completed.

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

### Clean local integration run

The reviewed archive contained 18 files: 16 PoC files and two reports. They were extracted at their intended paths. The results report now records the local validation; trailing spaces in the independent review and one extra blank line at the end of the Python test file were normalized for `git diff --check`. No generated Java or executable test logic was rewritten. The PoC virtual environment is excluded by `tools/dsdl-java-poc/.gitignore`.

The fresh environment used Windows 10.0.26300.9974, Python 3.11.4, pip 23.1.2, and Java/Javac 26.0.2 targeting Java release 17. Installed package versions were Jinja2 3.1.6, MarkupSafe 3.0.4, Nunavut 3.1.1, and PyDSDL 1.25.0. The generator emitted both expected Java files and their SHA-256 hashes were unchanged across regeneration. All four Python unittests passed. The Nunavut public-API probe generated two temporary files. `pip check` reported no broken requirements. `javac --release 17` exited 0, and `poc.PocVerification` printed `Java PoC verification passed.` Full commands and outputs are in the [Step 2.6 results report](./step-2.6-poc-results.md).

### Checks independently reproduced in this review session

- Reviewed archive contents and inspected the implementation and tests.
- Compiled the reviewed Java sources using OpenJDK 21 with `javac --release 17`.
- Ran `poc.PocVerification`; actual output: `Java PoC verification passed.`
- Python syntax compilation passed for `generate.py`, `nunavut_public_api_probe.py`, and `test_poc.py`.

### Earlier environment limitation

The first sandboxed install attempt failed because package-index DNS access was unavailable. Retrying the same command with network access installed the exact pinned versions; no substitutions were made. The Python generator/tests and Nunavut probe then completed successfully.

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

The reviewed source package has been imported into `tools/dsdl-java-poc/`, preserving all 16 PoC files; the two accompanying reports bring the archive total to 18 files. Do not hand-recreate generated Java or silently alter reviewed source.

The archive and this review record should be committed under Yuvraj Singh's existing Git identity only. Inspect all diffs and commit metadata. Do not add AI, bot, collaborator, or co-author attribution. Do not force-push or rewrite history.

## 7. Final decision

**CONDITIONAL GO for the reviewed F1/F2 DSDL-to-Java feasibility PoC.**

The fresh Python/PyDSDL generation and test run and Java verification are complete. Step 2.6 source integration is reconciled for the narrow F1/F2 scope. Step 3.1 has not started.

This is not a GO for full DSDL support or for Cyphal protocol implementation correctness.
