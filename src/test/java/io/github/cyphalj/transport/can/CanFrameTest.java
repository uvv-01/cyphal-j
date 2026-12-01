package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CanFrameTest {
    @Test
    void defensivelyCopiesPayloadOnInputAndOutput() {
        byte[] source = new byte[] {1, 2, 3};
        CanFrame frame = new CanFrame(0x123, true, CanFrame.Format.CLASSIC, source, -1);
        source[0] = 99;
        byte[] returned = frame.getData();
        returned[1] = 88;
        assertArrayEquals(new byte[] {1, 2, 3}, frame.getData());
    }

    @Test
    void acceptsIdentifierBoundaries() {
        assertDoesNotThrow(() -> new CanFrame(0x7FF, false, CanFrame.Format.CLASSIC, new byte[0], -1));
        assertDoesNotThrow(() -> new CanFrame(0x1FFFFFFF, true, CanFrame.Format.FD, new byte[64], 0));
    }

    @Test
    void rejectsInvalidIdentifiersAndPayloadLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(0x800, false, CanFrame.Format.CLASSIC, new byte[0], -1));
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(0x20000000, true, CanFrame.Format.CLASSIC, new byte[0], -1));
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(1, true, CanFrame.Format.CLASSIC, new byte[9], -1));
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(1, true, CanFrame.Format.FD, new byte[65], -1));
        assertThrows(IllegalArgumentException.class,
                () -> new CanFrame(1, true, CanFrame.Format.FD, new byte[9], -1));
        assertDoesNotThrow(() -> new CanFrame(1, true, CanFrame.Format.FD, new byte[12], -1));
    }

    @Test
    void equalityIncludesFrameMetadataAndPayload() {
        CanFrame a = new CanFrame(42, true, CanFrame.Format.CLASSIC, new byte[] {4}, -1);
        CanFrame b = new CanFrame(42, true, CanFrame.Format.CLASSIC, new byte[] {4}, -1);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }
}
