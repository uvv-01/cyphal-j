# ADR-015: Cyphal/CAN Transfer Framing Codec

- Status: Accepted
- Date: 2026-12-02
- Scope: Phase 3, Step 3.5

## Context

The CAN frame abstraction, identifier codec, CRC primitive, and Transfer-ID counter are available. The transport needs a deterministic encoder/decoder for single- and multi-frame Cyphal/CAN transfers.

## Decision

Add a pure Java codec operating on serialized payload bytes and pre-encoded 29-bit CAN identifiers. It produces immutable CanFrame instances and decodes a complete ordered list of frames. The codec owns tail-byte construction/validation, segmentation, legal CAN FD final-frame padding, CRC insertion/checking, and transfer payload reconstruction.

## Constraints

The codec does not own DSDL serialization, asynchronous receive-session state, timeout/deduplication, physical CAN I/O, or message/service dispatch. Decoded payload retains transport padding; upper-layer deserialization is responsible for trailing-zero tolerance.

## Consequences

The deterministic codec can be tested independently and later used by a session-aware transfer engine. No full transport conformance or physical interoperability is implied.
