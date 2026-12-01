# Cyphal/CAN CRC and Transfer-ID Utilities

## Normative basis

Cyphal Specification v1.0 (2025-05-16):
- Section 4.1.1.7, Transfer-ID: one counter per outgoing session specifier; cyclic transports wrap at their transport-defined modulo; initial cyclic counter value is zero. Service responses copy the request Transfer-ID.
- Section 4.2, Table 4.1: Cyphal/CAN uses cyclic Transfer-ID modulo 32.
- Section 4.2.2.4: multi-frame CAN transfers append CRC-16/CCITT-FALSE after payload and trailing zero padding, in big-endian byte order. Single-frame transfers do not carry transfer CRC.
- Appendix A.1: CRC-16/CCITT-FALSE parameters and the published check value.

Normative document: https://specification.opencyphal.org/Cyphal_Specification.pdf.

## CRC-16/CCITT-FALSE

Crc16CcittFalse is an incremental CRC calculator:
- Width: 16 bits.
- Polynomial: 0x1021.
- Initial value: 0xFFFF.
- Input/output reflection: none.
- Final XOR: none.
- Published check: ASCII 123456789 -> 0x29B1.
- Wire order for Cyphal/CAN transfer CRC: most-significant byte first.

The calculator supports byte-at-a-time and byte-range updates, one-shot calculation, reset, unsigned value and big-endian output. Instances are mutable and not thread-safe. Use one instance per calculation. The later transfer engine must include the complete serialized payload and any trailing zero padding in the CRC input. CRC is only used for multi-frame Cyphal/CAN transfers, not single-frame transfers.

## Transfer-ID counter

TransferIdCounter represents one outgoing session's counter. Each distinct message or service-request session must own its own instance. A newly created counter starts at zero. next() returns the current value and advances modulo 32. peek() observes the next value without advancing.

Service responses do not allocate a new ID: they copy the Transfer-ID from the corresponding request. This class intentionally does not allocate response IDs.

difference(a, b) returns the number of modulo-32 increments needed to reach a from b, including wraparound. All externally supplied Transfer-ID values are validated in the range 0..31.

The counter synchronizes its operations for safe concurrent allocation. The owner must still ensure that separate sessions do not accidentally share a counter and that a counter remains alive for the duration of its session/network connection.

## Scope boundary

This step supplies the CRC algorithm and outgoing modulo-32 Transfer-ID allocation. It does not implement CAN tail-byte packing, frame segmentation/reassembly, CRC placement in multi-frame data fields, receive-side deduplication, Transfer-ID timeout policy, service pending-request collision avoidance, or the transfer engine. Those belong to later transport steps.
