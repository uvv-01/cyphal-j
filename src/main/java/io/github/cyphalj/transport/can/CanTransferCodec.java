package io.github.cyphalj.transport.can;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Cyphal/CAN v1.0 transfer framing, segmentation, and reassembly.
 *
 * <p>This codec operates on already serialized transfer payloads and an already
 * encoded 29-bit CAN identifier. It does not perform DSDL serialization,
 * session timeout/deduplication, or driver I/O.</p>
 */
public final class CanTransferCodec {
    private static final int TAIL_START = 0x80;
    private static final int TAIL_END = 0x40;
    private static final int TAIL_TOGGLE = 0x20;
    private static final int TAIL_TRANSFER_ID_MASK = 0x1F;

    private CanTransferCodec() { }

    /**
     * Returns the exact number of Cyphal/CAN frames required to encode a logical
     * transfer payload of {@code payloadLength} bytes in {@code format}.
     *
     * @param format Classic CAN or CAN FD format (non-null)
     * @param payloadLength non-negative logical transfer payload length in bytes
     * @return frame count (&gt;= 1)
     * @throws IllegalArgumentException if {@code format} is null or {@code payloadLength} is negative
     */
    public static int frameCount(CanFrame.Format format, int payloadLength) {
        if (format == null) throw new IllegalArgumentException("format must not be null");
        if (payloadLength < 0) throw new IllegalArgumentException("payloadLength must not be negative");
        int mtu = format == CanFrame.Format.CLASSIC ? 8 : 64;
        int capacity = mtu - 1;
        if (payloadLength <= capacity) {
            return 1;
        }
        int padding = findMultiFramePadding(payloadLength, capacity, mtu, format);
        int streamLength = payloadLength + padding + 2;
        return (streamLength + capacity - 1) / capacity;
    }

    /**
     * Returns the maximum wire-decoded payload length (including CAN FD DLC zero padding)
     * that a valid transfer of up to {@code logicalPayloadBytes} may produce.
     *
     * @param format Classic CAN or CAN FD format (non-null)
     * @param logicalPayloadBytes non-negative logical payload bound in bytes
     * @return maximum conforming wire payload length in bytes
     * @throws IllegalArgumentException if {@code format} is null or {@code logicalPayloadBytes} is negative
     */
    public static int maximumEncodedPayloadLength(CanFrame.Format format, int logicalPayloadBytes) {
        if (format == null) throw new IllegalArgumentException("format must not be null");
        if (logicalPayloadBytes < 0) {
            throw new IllegalArgumentException("logicalPayloadBytes must not be negative");
        }
        if (format == CanFrame.Format.CLASSIC) {
            return logicalPayloadBytes;
        }
        int capacity = 63;
        if (logicalPayloadBytes <= capacity) {
            return nextFdLength(logicalPayloadBytes + 1) - 1;
        }
        return logicalPayloadBytes + findMultiFramePadding(logicalPayloadBytes, capacity, 64, format);
    }

    /**
     * Encodes a serialized payload as one or more Cyphal/CAN frames.
     * Classic CAN uses MTU 8; CAN FD uses MTU 64 and inserts zero padding to reach a legal DLC.
     *
     * @param canIdentifier unsigned 29-bit extended CAN identifier
     * @param format Classic CAN or CAN FD format (non-null)
     * @param payload serialized logical transfer payload bytes (non-null)
     * @param transferId modulo-32 Transfer-ID in {@code [0, 31]}
     * @return unmodifiable ordered list of encoded CAN frames (with frame timestamp {@code -1})
     * @throws IllegalArgumentException if any argument is null or out of Cyphal/CAN bounds
     */
    public static List<CanFrame> encode(int canIdentifier, CanFrame.Format format,
                                        byte[] payload, int transferId) {
        if (format == null) throw new IllegalArgumentException("format must not be null");
        if (payload == null) throw new IllegalArgumentException("payload must not be null");
        TransferIdCounter.validate(transferId);
        int mtu = format == CanFrame.Format.CLASSIC ? 8 : 64;
        if (canIdentifier < 0 || canIdentifier > 0x1FFFFFFF) {
            throw new IllegalArgumentException("Cyphal/CAN requires a 29-bit CAN identifier");
        }
        int capacity = mtu - 1;
        if (payload.length <= capacity) {
            int frameLength = format == CanFrame.Format.CLASSIC
                    ? payload.length + 1 : nextFdLength(payload.length + 1);
            byte[] data = new byte[frameLength];
            System.arraycopy(payload, 0, data, 0, payload.length);
            data[frameLength - 1] = (byte) (TAIL_START | TAIL_END | TAIL_TOGGLE | transferId);
            return Collections.singletonList(new CanFrame(canIdentifier, true, format, data, -1));
        }

        int padding = findMultiFramePadding(payload.length, capacity, mtu, format);
        byte[] paddedPayload = Arrays.copyOf(payload, payload.length + padding);
        int crc = Crc16CcittFalse.compute(paddedPayload);
        byte[] stream = Arrays.copyOf(paddedPayload, paddedPayload.length + 2);
        stream[stream.length - 2] = (byte) (crc >>> 8);
        stream[stream.length - 1] = (byte) crc;

        int frameCount = (stream.length + capacity - 1) / capacity;
        List<CanFrame> frames = new ArrayList<CanFrame>(frameCount);
        int offset = 0;
        for (int frameIndex = 0; frameIndex < frameCount; frameIndex++) {
            int chunkLength = Math.min(capacity, stream.length - offset);
            boolean first = frameIndex == 0;
            boolean last = frameIndex == frameCount - 1;
            int frameDataLength = chunkLength + 1;
            byte[] data = new byte[frameDataLength];
            System.arraycopy(stream, offset, data, 0, chunkLength);
            int tail = (first ? TAIL_START : 0)
                    | (last ? TAIL_END : 0)
                    | ((frameIndex & 1) == 0 ? TAIL_TOGGLE : 0)
                    | transferId;
            data[frameDataLength - 1] = (byte) tail;
            frames.add(new CanFrame(canIdentifier, true, format, data, -1));
            offset += chunkLength;
        }
        return Collections.unmodifiableList(frames);
    }

    /**
     * Reassembles and validates a complete single-frame or multi-frame Cyphal/CAN transfer.
     *
     * <p>For both single-frame CAN FD transfers (DLC zero-padded past logical length) and
     * multi-frame transfers (CRC-covered zero padding before the 2-byte CRC), the returned
     * payload excludes the tail byte and CRC bytes while retaining trailing transport zero padding.
     * DSDL deserializers and {@link CyphalMessageNode} validate/tolerate that trailing zero padding.</p>
     *
     * <p>For multi-frame CAN FD, the encoder selects padding before the CRC so the final frame's data
     * field matches an exact legal CAN FD DLC. The decoder rejects non-conforming DLCs rather than
     * guessing padding boundaries.</p>
     *
     * @param frames ordered list of frames forming one complete transfer (non-null, non-empty)
     * @return immutable decoded transfer containing the 29-bit CAN ID, format, Transfer-ID, and payload
     * @throws IllegalArgumentException if frames are malformed, inconsistent, fail toggle/SOT/EOT checks, or fail CRC
     */
    public static Transfer decode(List<CanFrame> frames) {
        if (frames == null || frames.isEmpty()) {
            throw new IllegalArgumentException("frames must contain a complete transfer");
        }
        CanFrame first = frames.get(0);
        if (first == null) throw new IllegalArgumentException("frame must not be null");
        if (!first.hasExtendedIdentifier()) {
            throw new IllegalArgumentException("Cyphal/CAN requires extended 29-bit frames");
        }
        int identifier = first.getIdentifier();
        CanFrame.Format format = first.getFormat();
        int mtu = format == CanFrame.Format.CLASSIC ? 8 : 64;
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        int transferId = -1;
        boolean multiFrame = frames.size() > 1;

        for (int i = 0; i < frames.size(); i++) {
            CanFrame frame = frames.get(i);
            if (frame == null) throw new IllegalArgumentException("frame must not be null");
            if (!frame.hasExtendedIdentifier() || frame.getIdentifier() != identifier
                    || frame.getFormat() != format) {
                throw new IllegalArgumentException("all frames must share extended CAN ID and format");
            }
            byte[] data = frame.getData();
            if (data.length < 1 || data.length > mtu) {
                throw new IllegalArgumentException("invalid Cyphal/CAN data field length");
            }
            int tail = data[data.length - 1] & 0xFF;
            boolean start = (tail & TAIL_START) != 0;
            boolean end = (tail & TAIL_END) != 0;
            boolean toggle = (tail & TAIL_TOGGLE) != 0;
            int currentTransferId = tail & TAIL_TRANSFER_ID_MASK;
            if (transferId < 0) transferId = currentTransferId;
            if (currentTransferId != transferId) {
                throw new IllegalArgumentException("Transfer-ID changed within transfer");
            }

            boolean firstFrame = i == 0;
            boolean lastFrame = i == frames.size() - 1;
            if (!multiFrame) {
                if (!start || !end || !toggle) {
                    throw new IllegalArgumentException("single-frame transfer requires SOT, EOT, and toggle set");
                }
            } else {
                if (data.length < 2) {
                    throw new IllegalArgumentException("multi-frame CAN frame must contain payload or CRC bytes");
                }
                if (start != firstFrame) {
                    throw new IllegalArgumentException("invalid start-of-transfer position");
                }
                if (end != lastFrame) {
                    throw new IllegalArgumentException("invalid end-of-transfer position");
                }
                boolean expectedToggle = (i & 1) == 0;
                if (toggle != expectedToggle) {
                    throw new IllegalArgumentException("invalid toggle-bit sequence");
                }
                if (!lastFrame && data.length != mtu) {
                    throw new IllegalArgumentException("non-final multi-frame must fill transport MTU");
                }
                if (lastFrame && format == CanFrame.Format.FD && !isFdLength(data.length)) {
                    throw new IllegalArgumentException("final CAN FD frame has an illegal data length");
                }
            }
            stream.write(data, 0, data.length - 1);
        }

        byte[] assembled = stream.toByteArray();
        if (multiFrame) {
            if (assembled.length < 2) {
                throw new IllegalArgumentException("multi-frame transfer is shorter than its CRC");
            }
            int expectedCrc = ((assembled[assembled.length - 2] & 0xFF) << 8)
                    | (assembled[assembled.length - 1] & 0xFF);
            int actualCrc = Crc16CcittFalse.compute(assembled, 0, assembled.length - 2);
            if (actualCrc != expectedCrc) {
                throw new IllegalArgumentException("transfer CRC mismatch");
            }
            assembled = Arrays.copyOf(assembled, assembled.length - 2);
        }
        return new Transfer(identifier, format, transferId, assembled, multiFrame);
    }

    private static int findMultiFramePadding(int payloadLength, int capacity, int mtu,
                                             CanFrame.Format format) {
        for (int padding = 0; padding <= mtu; padding++) {
            int streamLength = payloadLength + padding + 2;
            int frameCount = (streamLength + capacity - 1) / capacity;
            int lastChunkLength = streamLength - (frameCount - 1) * capacity;
            int lastFrameLength = lastChunkLength + 1;
            if (format == CanFrame.Format.CLASSIC || isFdLength(lastFrameLength)) {
                return padding;
            }
        }
        throw new IllegalArgumentException("unable to pad transfer to a legal CAN FD data length");
    }

    private static int nextFdLength(int minimum) {
        if (minimum <= 0) return 0;
        if (minimum <= 8) return minimum;
        if (minimum <= 12) return 12;
        if (minimum <= 16) return 16;
        if (minimum <= 20) return 20;
        if (minimum <= 24) return 24;
        if (minimum <= 32) return 32;
        if (minimum <= 48) return 48;
        if (minimum <= 64) return 64;
        throw new IllegalArgumentException("CAN FD data field exceeds 64 bytes");
    }

    private static boolean isFdLength(int length) {
        return length <= 8 || length == 12 || length == 16 || length == 20
                || length == 24 || length == 32 || length == 48 || length == 64;
    }

    /** Immutable decoded transfer. */
    public static final class Transfer {
        private final int canIdentifier;
        private final CanFrame.Format format;
        private final int transferId;
        private final byte[] payload;
        private final boolean multiFrame;

        private Transfer(int canIdentifier, CanFrame.Format format, int transferId,
                         byte[] payload, boolean multiFrame) {
            this.canIdentifier = canIdentifier;
            this.format = format;
            this.transferId = transferId;
            this.payload = Arrays.copyOf(payload, payload.length);
            this.multiFrame = multiFrame;
        }

        /** @return 29-bit extended CAN identifier shared by the transfer's frames */
        public int getCanIdentifier() { return canIdentifier; }
        /** @return Classic CAN or CAN FD format */
        public CanFrame.Format getFormat() { return format; }
        /** @return modulo-32 Transfer-ID in {@code [0, 31]} */
        public int getTransferId() { return transferId; }
        /** @return defensive copy of decoded payload bytes (including any CAN FD trailing zero padding) */
        public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
        /** @return {@code true} if decoded from more than one CAN frame */
        public boolean isMultiFrame() { return multiFrame; }
    }
}
