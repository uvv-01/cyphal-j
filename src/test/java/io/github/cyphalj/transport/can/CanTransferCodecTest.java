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

    @Test void fdDlcRoundingMatchesAllStandardLengthTransitionsAndZeroPads() {
        int[] expectedSingleFrameWireLen = new int[64];
        for (int len = 0; len <= 63; len++) {
            int raw = len + 1;
            int dlc;
            if (raw <= 8) dlc = raw;
            else if (raw <= 12) dlc = 12;
            else if (raw <= 16) dlc = 16;
            else if (raw <= 20) dlc = 20;
            else if (raw <= 24) dlc = 24;
            else if (raw <= 32) dlc = 32;
            else if (raw <= 48) dlc = 48;
            else dlc = 64;
            expectedSingleFrameWireLen[len] = dlc;
        }
        for (int len = 0; len <= 63; len++) {
            byte[] payload = sequence(len);
            List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.FD, payload, len & 31);
            assertEquals(1, frames.size(), "single-frame FD expected at len=" + len);
            CanFrame f = frames.get(0);
            assertEquals(expectedSingleFrameWireLen[len], f.getDataLength(), "DLC rounding mismatch at len=" + len);
            byte[] data = f.getData();
            for (int i = len; i < data.length - 1; i++) {
                assertEquals(0, data[i], "Non-zero FD DLC pad byte at len=" + len + " idx=" + i);
            }
            byte[] decoded = CanTransferCodec.decode(frames).getPayload();
            assertEquals(f.getDataLength() - 1, decoded.length);
            assertArrayEquals(payload, Arrays.copyOf(decoded, len));
        }
        List<CanFrame> mf64 = CanTransferCodec.encode(CAN_ID, CanFrame.Format.FD, sequence(64), 7);
        assertEquals(2, mf64.size());
        assertEquals(64, mf64.get(0).getDataLength());
        CanTransferCodec.Transfer decoded64 = CanTransferCodec.decode(mf64);
        assertTrue(decoded64.isMultiFrame());
        assertEquals(7, decoded64.getTransferId());
        assertArrayEquals(sequence(64), Arrays.copyOf(decoded64.getPayload(), 64));
    }

    @Test void rejectsCanFdMalformedFramesBadCrcTruncatedNonFinalAndBadTail() {
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, new byte[0], -1))));
        byte[] sfNoToggle = new byte[12];
        sfNoToggle[11] = (byte) 0xC0;
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, sfNoToggle, -1))));
        byte[] shortStart = new byte[32];
        shortStart[31] = (byte) 0xA0;
        List<CanFrame> validMf = CanTransferCodec.encode(CAN_ID, CanFrame.Format.FD, sequence(70), 3);
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, shortStart, -1),
                validMf.get(1))));
        byte[] emptyEot = new byte[] { (byte) 0x43 };
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                validMf.get(0),
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, emptyEot, -1))));
        byte[] badToggle = validMf.get(1).getData();
        badToggle[badToggle.length - 1] ^= 0x20;
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                validMf.get(0),
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, badToggle, -1))));
        byte[] badCrc = validMf.get(1).getData();
        badCrc[badCrc.length - 3] ^= 0x01;
        assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(Arrays.asList(
                validMf.get(0),
                new CanFrame(CAN_ID, true, CanFrame.Format.FD, badCrc, -1))));
    }

    @Test void everySupportedCanFdDlcAndMultiFrameBoundaryRoundTripsAndRejectsIllegalDlc() {
        int[] legalFdLengths = {0, 1, 2, 3, 4, 5, 6, 7, 8, 12, 16, 20, 24, 32, 48, 64};
        boolean[] seenDlc = new boolean[65];

        // Single-frame CAN FD 0..63 and multi-frame CAN FD 64..200 boundary sweeps
        for (int len = 0; len <= 200; len++) {
            byte[] payload = sequence(len);
            List<CanFrame> frames = CanTransferCodec.encode(CAN_ID, CanFrame.Format.FD, payload, len & 31);
            assertEquals(frames.size(), CanTransferCodec.frameCount(CanFrame.Format.FD, len),
                    "FD frameCount mismatch at len=" + len);
            for (CanFrame frame : frames) {
                int dl = frame.getDataLength();
                seenDlc[dl] = true;
                assertTrue(dl <= 8 || dl == 12 || dl == 16 || dl == 20 || dl == 24
                        || dl == 32 || dl == 48 || dl == 64, "illegal FD DLC " + dl + " at len=" + len);
            }
            CanTransferCodec.Transfer decoded = CanTransferCodec.decode(frames);
            assertEquals(len > 63, decoded.isMultiFrame());
            assertArrayEquals(payload, Arrays.copyOf(decoded.getPayload(), len));
            for (int pad = len; pad < decoded.getPayload().length; pad++) {
                assertEquals(0, decoded.getPayload()[pad], "non-zero pad byte at len=" + len);
            }
            assertEquals(decoded.getPayload().length,
                    CanTransferCodec.maximumEncodedPayloadLength(CanFrame.Format.FD, len));
        }

        // Verify all non-zero legal FD frame lengths used by Cyphal/CAN (>=1 byte tail) are exercised
        for (int dlc : legalFdLengths) {
            if (dlc >= 1) {
                assertTrue(seenDlc[dlc], "expected FD DLC " + dlc + " to be exercised");
            }
        }

        // Verify all illegal intermediate CAN FD lengths (9..63 outside legal DLCs) are rejected by CanFrame
        for (int len = 0; len <= 64; len++) {
            boolean legal = (len <= 8 || len == 12 || len == 16 || len == 20
                    || len == 24 || len == 32 || len == 48 || len == 64);
            final byte[] probe = new byte[len];
            if (legal) {
                assertEquals(len, new CanFrame(CAN_ID, true, CanFrame.Format.FD, probe, -1).getDataLength());
            } else {
                assertThrows(IllegalArgumentException.class,
                        () -> new CanFrame(CAN_ID, true, CanFrame.Format.FD, probe, -1));
            }
        }
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(CAN_ID, true, CanFrame.Format.FD, new byte[65], -1));
    }

    private static byte[] sequence(int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) out[i] = (byte) i;
        return out;
    }
}
