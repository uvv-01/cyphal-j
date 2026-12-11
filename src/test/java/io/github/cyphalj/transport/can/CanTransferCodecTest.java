package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CanTransferCodecTest {
    private static final int CAN_ID = 0x107D552A;

    @Test void encodesSpecHeartbeatAsSingleFrame() {
        byte[] payload = {0, 0, 0, 0, 0, 1, (byte) 0xA1};
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, payload, 0);
        assertEquals(1, frames.size());
        assertArrayEquals(new byte[] {0, 0, 0, 0, 0, 1, (byte) 0xA1, (byte) 0xE0},
                frames.get(0).getData());
        CanTransferCodec.Transfer decoded = CanTransferCodec.decode(frames);
        assertArrayEquals(payload, decoded.getPayload());
        assertEquals(0, decoded.getTransferId());
        assertFalse(decoded.isMultiFrame());
    }

    @Test void handlesEmptySingleFramePayload() {
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, new byte[0], 31);
        assertEquals(1, frames.size());
        assertArrayEquals(new byte[] {(byte) 0xFF}, frames.get(0).getData());
        assertArrayEquals(new byte[0], CanTransferCodec.decode(frames).getPayload());
    }

    @Test void segmentsAndReassemblesClassicCanWithCrc() {
        byte[] payload = sequence(40);
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, payload, 7);
        assertTrue(frames.size() > 1);
        for (int i = 0; i < frames.size() - 1; i++) assertEquals(8, frames.get(i).getDataLength());
        CanTransferCodec.Transfer decoded = CanTransferCodec.decode(frames);
        assertTrue(decoded.isMultiFrame());
        assertEquals(7, decoded.getTransferId());
        assertArrayEquals(payload, decoded.getPayload());
    }

    @Test void fdPaddingUsesLegalLengthAndRoundTrips() {
        byte[] payload = sequence(70);
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.FD, payload, 2);
        assertTrue(frames.size() > 1);
        for (CanFrame frame : frames) {
            int n = frame.getDataLength();
            assertTrue(n <= 8 || n == 12 || n == 16 || n == 20 || n == 24
                    || n == 32 || n == 48 || n == 64);
        }
        byte[] decoded = CanTransferCodec.decode(frames).getPayload();
        assertTrue(decoded.length >= payload.length);
        assertArrayEquals(payload, Arrays.copyOf(decoded, payload.length));
        for (int i = payload.length; i < decoded.length; i++) assertEquals(0, decoded[i]);
    }

    @Test void rejectsBadCrc() {
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, sequence(20), 1);
        List<CanFrame> corrupted = new ArrayList<CanFrame>(frames);
        CanFrame last = corrupted.get(corrupted.size() - 1);
        byte[] data = last.getData();
        data[0] ^= 1;
        corrupted.set(corrupted.size() - 1,
                new CanFrame(last.getIdentifier(), true, last.getFormat(), data, -1));
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(corrupted));
    }

    @Test void rejectsInvalidTailOrderingAndMismatchedFrames() {
        List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, sequence(20), 1);
        List<CanFrame> missingLast = new ArrayList<CanFrame>(frames);
        missingLast.remove(missingLast.size() - 1);
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(missingLast));
        List<CanFrame> changedId = new ArrayList<CanFrame>(frames);
        CanFrame f = changedId.get(1);
        changedId.set(1, new CanFrame(f.getIdentifier() ^ 1, true, f.getFormat(), f.getData(), -1));
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(changedId));
    }

    @Test void rejectsOutOfRangeIdentifierAndInvalidTransferId() {
        assertThrows(IllegalArgumentException.class,
                () -> CanTransferCodec.encode(0x20000000, CanFrame.Format.CLASSIC, new byte[0], 0));
        assertThrows(IllegalArgumentException.class,
                () -> CanTransferCodec.encode(CAN_ID, CanFrame.Format.CLASSIC, new byte[0], 32));
        CanFrame standard = new CanFrame(1, false, CanFrame.Format.CLASSIC, new byte[] {(byte) 0xE0}, -1);
        assertThrows(IllegalArgumentException.class,
                () -> CanTransferCodec.decode(Arrays.asList(standard)));
    }

    @Test void rejectsEmptyMultiFrameEndFrameEvenWhenPrecedingBytesMatchCrc() {
        byte[] prefixPayload = new byte[] {1, 2, 3, 4, 5};
        int crc = Crc16CcittFalse.compute(prefixPayload);
        byte[] frame0 = new byte[] {1, 2, 3, 4, 5, (byte) ((crc >>> 8) & 0xFF), (byte) (crc & 0xFF), (byte) 0xA0};
        byte[] emptyEot = new byte[] {(byte) 0x40};
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                new CanFrame(CAN_ID, true, CanFrame.Format.CLASSIC, frame0, -1),
                new CanFrame(CAN_ID, true, CanFrame.Format.CLASSIC, emptyEot, -1))));
    }

    @Test void frameCountAndMaxEncodedPayloadLengthMatchEncodeForBoundaries() {
        int[] boundaries = {0, 1, 7, 8, 9, 10, 11, 12, 13, 45, 46, 47, 48, 62, 63, 64, 70, 200};
        for (int len : boundaries) {
            for (CanFrame.Format fmt : CanFrame.Format.values()) {
                List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, fmt, sequence(len), 0);
                assertEquals(frames.size(), CanTransferCodec.frameCount(fmt, len), "frameCount fmt=" + fmt + " len=" + len);
                int decodedLen = CanTransferCodec.decode(frames).getPayload().length;
                assertEquals(decodedLen, CanTransferCodec.maximumEncodedPayloadLength(fmt, len),
                        "maxEncoded fmt=" + fmt + " len=" + len);
            }
        }
    }

    private static byte[] sequence(int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) out[i] = (byte) i;
        return out;
    }
}
