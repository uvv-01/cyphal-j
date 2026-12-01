# ADR-014: Cyphal/CAN CRC and Transfer-ID Utilities

- Status: Accepted
- Date: 2026-12-02
- Scope: Step 3.4

## Context

The identifier mapping and frame driver boundary are complete. The next protocol primitives required by the CAN transfer engine are the multi-frame transfer CRC and per-session cyclic Transfer-ID allocation.

## Decision

Implement CRC-16/CCITT-FALSE as an incremental Java utility with the v1.0 parameters and big-endian serialization helper. Implement a synchronized modulo-32 outgoing Transfer-ID counter whose instance is owned by exactly one session. Add cyclic difference and range validation helpers.

Service responses reuse the corresponding request Transfer-ID; they do not consume the outgoing message/request counter. CRC input construction and CAN transfer framing remain the responsibility of the later transfer engine.

## Consequences

These primitives are independently testable and usable by a later transfer engine. No receive-side timeout/deduplication policy or full transfer framing is implied.
