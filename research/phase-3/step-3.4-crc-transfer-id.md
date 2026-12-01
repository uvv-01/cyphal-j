# Step 3.4 — CRC-16/CCITT-FALSE and Transfer-ID Management

## Objective

Implement the Cyphal/CAN v1.0 transfer CRC primitive and per-session outgoing cyclic Transfer-ID allocation required by the later CAN transfer engine.

## Normative basis

Cyphal Specification v1.0 (2025-05-16):
- Section 4.1.1.7: session-scoped outgoing counters, zero initial value for cyclic counters, wraparound, service response ID copied from request.
- Section 4.2 and Table 4.1: Cyphal/CAN Transfer-ID modulo 32.
- Section 4.2.2.4: CRC only for multi-frame transfers, computed over serialized payload plus trailing padding and appended big-endian.
- Appendix A.1: CRC-16/CCITT-FALSE parameters and check value 0x29B1 for ASCII 123456789.

## Implementation

- Crc16CcittFalse: incremental and one-shot CRC calculation, validated range updates, reset, unsigned value and big-endian byte extraction.
- TransferIdCounter: one synchronized modulo-32 counter per outgoing session, initialized to zero; next/peek; cyclic difference and value validation.
- Service responses copy the request Transfer-ID and do not consume this counter.

## Tests

CRC tests cover the published 0x29B1 check vector, empty input, incremental equivalence, big-endian bytes, range calculation, reset and invalid ranges.
Transfer-ID tests cover initial value, full modulo wrap, independent counters, cyclic difference including wraparound, invalid values and concurrent allocation.

## Scope exclusions

CAN tail-byte encoding, single/multi-frame payload decomposition, padding selection, CRC placement/reassembly, receive-side duplicate suppression and Transfer-ID timeout policy remain outside Step 3.4.

## Acceptance

- [x] Normative algorithm and semantics researched.
- [x] Implementation and unit tests added.
- [x] Hosted CI passed: run 46726567071; all five jobs successful (Linux JDK 17, Linux JDK 21, Windows Maven Wrapper, Linux DSDL reproducibility/tests, Windows DSDL reproducibility/tests).
- [x] PR #18 reviewed and merged into main on 2026-12-02; merge commit `d84cafd1df02096694557c8ceec6baeb6ceac8b6`.

The JDK 17/21 test jobs execute the Maven test suite. The CI evidence validates these utilities and existing project tests on the hosted toolchains; it does not establish physical CAN interoperability or complete Cyphal/CAN transfer conformance.
