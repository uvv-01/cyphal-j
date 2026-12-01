package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class Crc16CcittFalseTest {
    @Test void matchesPublishedCheckValue() {
        assertEquals(0x29B1, Crc16CcittFalse.compute("123456789".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test void emptyInputRetainsInitialValue() {
        assertEquals(0xFFFF, Crc16CcittFalse.compute(new byte[0]));
    }

    @Test void incrementalUpdatesMatchOneShotCalculation() {
        byte[] input = "Cyphal-J incremental CRC test".getBytes(StandardCharsets.US_ASCII);
        Crc16CcittFalse crc = new Crc16CcittFalse();
        crc.update(input, 0, 7);
        crc.update(input, 7, 5);
        crc.update(input, 12, input.length - 12);
        assertEquals(Crc16CcittFalse.compute(input), crc.getValue());
    }

    @Test void emitsBigEndianCrcBytes() {
        Crc16CcittFalse crc = new Crc16CcittFalse();
        crc.update("123456789".getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals(new byte[] {(byte) 0x29, (byte) 0xB1}, crc.getValueBigEndian());
    }

    @Test void supportsRangeCalculationAndReset() {
        byte[] input = "x123456789y".getBytes(StandardCharsets.US_ASCII);
        assertEquals(0x29B1, Crc16CcittFalse.compute(input, 1, 9));
        Crc16CcittFalse crc = new Crc16CcittFalse();
        crc.update(input);
        crc.reset();
        assertEquals(0xFFFF, crc.getValue());
    }

    @Test void validatesInputAndRanges() {
        Crc16CcittFalse crc = new Crc16CcittFalse();
        assertThrows(IllegalArgumentException.class, () -> crc.update((byte[]) null));
        assertThrows(IllegalArgumentException.class, () -> Crc16CcittFalse.compute(null));
        assertThrows(IndexOutOfBoundsException.class, () -> crc.update(new byte[2], -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> crc.update(new byte[2], 1, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> crc.update(new byte[2], 0, -1));
    }
}
