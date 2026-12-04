package io.github.cyphalj.dsdl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DsdlBitCodecTest {

    @Test
    void supportsFull64BitSignedAndUnsignedUnalignedRoundTrip() {
        byte[] buf = new byte[18];
        long u64Max = -1L; // 0xFFFFFFFFFFFFFFFFL
        long i64Min = Long.MIN_VALUE;
        DsdlBitCodec.write(buf, 3, 64, u64Max);
        DsdlBitCodec.write(buf, 67, 64, i64Min);
        assertEquals(u64Max, DsdlBitCodec.read(buf, 3, 64, false));
        assertEquals(i64Min, DsdlBitCodec.read(buf, 67, 64, true));

        DsdlBitCodec.write(buf, 5, 48, -140737488355328L);
        assertEquals(-140737488355328L, DsdlBitCodec.read(buf, 5, 48, true));
        assertEquals(0x800000000000L, DsdlBitCodec.read(buf, 5, 48, false));
    }

    @Test
    void supportsAllFloat16RoundTripsAndSpecialValues() {
        for (int bits = 0; bits <= 0xFFFF; bits++) {
            float f = DsdlBitCodec.float16BitsToFloat(bits);
            int reencoded = DsdlBitCodec.floatToFloat16Bits(f);
            if (Float.isNaN(f)) {
                assertTrue((reencoded & 0x7C00) == 0x7C00 && (reencoded & 0x03FF) != 0);
            } else {
                assertEquals(bits, reencoded, "Failed round-trip for bits=0x" + Integer.toHexString(bits));
            }
        }
        assertEquals(0x0000, DsdlBitCodec.floatToFloat16Bits(0.0f));
        assertEquals(0x8000, DsdlBitCodec.floatToFloat16Bits(-0.0f));
        assertEquals(0x7C00, DsdlBitCodec.floatToFloat16Bits(Float.POSITIVE_INFINITY));
        assertEquals(0xFC00, DsdlBitCodec.floatToFloat16Bits(Float.NEGATIVE_INFINITY));
        assertEquals(0x7BFF, DsdlBitCodec.floatToFloat16Bits(65504.0f));
        assertEquals(0x7C00, DsdlBitCodec.floatToFloat16Bits(65520.0f));
        assertEquals(0x0001, DsdlBitCodec.floatToFloat16Bits((float) Math.pow(2.0, -24)));
        assertEquals(0x0000, DsdlBitCodec.floatToFloat16Bits((float) Math.pow(2.0, -25)));
        assertEquals(0x0001, DsdlBitCodec.floatToFloat16Bits((float) Math.pow(2.0, -25) * 1.01f));
        assertEquals(0x0400, DsdlBitCodec.floatToFloat16Bits(6.103515625E-5f));
    }

    @Test
    void supportsUnalignedFloat16Float32AndFloat64AndZeroExtension() {
        byte[] buf = new byte[20];
        DsdlBitCodec.writeFloat16(buf, 1, -12.5f);
        DsdlBitCodec.writeFloat32(buf, 17, 3.25f);
        DsdlBitCodec.writeFloat64(buf, 49, -123456.789012345);

        assertEquals(-12.5f, DsdlBitCodec.readFloat16(buf, 1));
        assertEquals(3.25f, DsdlBitCodec.readFloat32(buf, 17));
        assertEquals(-123456.789012345, DsdlBitCodec.readFloat64(buf, 49));
        assertEquals(0L, DsdlBitCodec.read(new byte[0], 0, 64, true));
    }

    @Test
    void rejectsInvalidCodecArguments() {
        byte[] buf = new byte[8];
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.write(null, 0, 8, 1));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.write(buf, -1, 8, 1));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.write(buf, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.write(buf, 0, 65, 1));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.read(null, 0, 8, false));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.read(buf, -1, 8, false));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.read(buf, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> DsdlBitCodec.read(buf, 0, 65, false));
    }
}
