# Cyphal/CAN Transfer Framing and Reassembly

## Scope and normative baseline

Cyphal Specification v1.0, section 4.2.2:
- 4.2.2.1 / Table 4.4: tail byte.
- 4.2.2.2: multi-frame toggle alternation.
- 4.2.2.3: MTU and payload decomposition/padding.
- 4.2.2.4: multi-frame CRC.
- 4.2.3: examples.

Normative source: https://specification.opencyphal.org/Cyphal_Specification.pdf.

## API

`CanTransferCodec.encode(canIdentifier, format, payload, transferId)` converts an already serialized payload into immutable CAN frames. It requires an extended 29-bit identifier and Transfer-ID 0..31. Classic CAN uses MTU 8; CAN FD uses MTU 64.

`CanTransferCodec.decode(frames)` validates and reassembles a complete ordered transfer, checks the tail fields and CRC, and returns a `Transfer`. The decoded payload excludes the multi-frame CRC but retains zero padding. DSDL deserialization must tolerate transport-added trailing zero padding.

## Tail byte

Bits 7/6/5 are start/end/toggle. Bits 4..0 carry the modulo-32 Transfer-ID. A single-frame transfer sets all three flags. A multi-frame transfer starts with SOT=1 and toggle=1; subsequent frames clear SOT, alternate toggle, and only the last frame sets EOT.

## Segmentation and CRC

The last data byte of every frame is the tail byte. The remaining data-field bytes carry the serialized transfer, padding, and (for multi-frame transfers) CRC. All non-final multi-frame frames fill the transport MTU. CRC-16/CCITT-FALSE is calculated over payload plus any trailing zero padding and appended MSB-first. Padding is selected so the final CAN FD data length is legal.

Classic CAN data lengths are byte-granular up to 8. CAN FD legal lengths are 0..8, 12, 16, 20, 24, 32, 48, 64.

## Deliberate limitations

This codec assumes the caller supplies the complete ordered frame list for one transfer. It does not implement asynchronous receive-session state, interleaving, transfer-ID timeout/deduplication, resource/time limits for incomplete transfers, or a physical CAN adapter. It is not yet a complete Cyphal node or a full conformance claim.
