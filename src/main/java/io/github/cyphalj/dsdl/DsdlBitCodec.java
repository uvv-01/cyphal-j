package io.github.cyphalj.dsdl;

/**
 * Portable, allocation-free bit-level codec supporting Cyphal v1.0 DSDL LSB-first serialization.
 * Covers integer widths [1, 64] bits and IEEE-754 binary16/binary32/binary64 floating-point values.
 */
public final class DsdlBitCodec {
    private DsdlBitCodec() {}

    /**
     * Writes {@code width} LSB-first bits of {@code value} into {@code destination} starting at {@code bitOffset}.
     * Validates destination capacity atomically before writing any bit.
     *
     * @param destination target byte buffer
     * @param bitOffset non-negative starting bit offset within {@code destination}
     * @param width integer bit width in {@code [1, 64]}
     * @param value bit pattern to write (least significant {@code width} bits are encoded)
     * @throws IllegalArgumentException if {@code destination} is null, {@code bitOffset} is negative,
     *         {@code width} is outside {@code [1, 64]}, or {@code destination} has insufficient byte capacity
     */
    public static void write(byte[] destination, int bitOffset, int width, long value) {
        if (destination == null) {
            throw new IllegalArgumentException("destination must not be null");
        }
        if (bitOffset < 0) {
            throw new IllegalArgumentException("bitOffset must be non-negative");
        }
        if (width < 1 || width > 64) {
            throw new IllegalArgumentException("width must be in [1, 64]");
        }
        long endBit = (long) bitOffset + (long) width;
        long requiredBytes = (endBit + 7L) >>> 3;
        if (requiredBytes > destination.length) {
            throw new IllegalArgumentException(
                    "destination requires at least " + requiredBytes + " bytes for bitOffset="
                            + bitOffset + ", width=" + width);
        }
        for (int bit = 0; bit < width; bit++) {
            int destinationBit = bitOffset + bit;
            int byteIndex = destinationBit >>> 3;
            int mask = 1 << (destinationBit & 7);
            if (((value >>> bit) & 1L) != 0) {
                destination[byteIndex] = (byte) (destination[byteIndex] | mask);
            } else {
                destination[byteIndex] = (byte) (destination[byteIndex] & ~mask);
            }
        }
    }

    /**
     * Reads {@code width} LSB-first bits from {@code source} starting at {@code bitOffset}.
     * Bits past {@code source.length} read as zero per Cyphal v1.0 implicit zero-extension.
     *
     * @param source encoded byte array
     * @param bitOffset non-negative starting bit offset within {@code source}
     * @param width integer bit width in {@code [1, 64]}
     * @param signed true to sign-extend from bit {@code width - 1}
     * @return decoded integer value
     * @throws IllegalArgumentException if {@code source} is null, {@code bitOffset} is negative,
     *         or {@code width} is outside {@code [1, 64]}
     */
    public static long read(byte[] source, int bitOffset, int width, boolean signed) {
        if (source == null) {
            throw new IllegalArgumentException("source must not be null");
        }
        return read(source, source.length, bitOffset, width, signed);
    }

    /**
     * Reads {@code width} LSB-first bits from {@code source} bounded by {@code sourceEndByte}.
     * Bits at or past {@code sourceEndByte} read as zero without allocating a slice array.
     *
     * @param source encoded byte array
     * @param sourceEndByte exclusive upper byte bound in {@code [0, source.length]}
     * @param bitOffset non-negative starting bit offset within {@code source}
     * @param width integer bit width in {@code [1, 64]}
     * @param signed true to sign-extend from bit {@code width - 1}
     * @return decoded integer value
     * @throws IllegalArgumentException if {@code source} is null, {@code sourceEndByte} is out of bounds,
     *         {@code bitOffset} is negative, or {@code width} is outside {@code [1, 64]}
     */
    public static long read(byte[] source, int sourceEndByte, int bitOffset, int width, boolean signed) {
        if (source == null) {
            throw new IllegalArgumentException("source must not be null");
        }
        if (sourceEndByte < 0 || sourceEndByte > source.length) {
            throw new IllegalArgumentException("sourceEndByte out of bounds");
        }
        if (bitOffset < 0) {
            throw new IllegalArgumentException("bitOffset must be non-negative");
        }
        if (width < 1 || width > 64) {
            throw new IllegalArgumentException("width must be in [1, 64]");
        }
        long value = 0L;
        for (int bit = 0; bit < width; bit++) {
            int sourceBit = bitOffset + bit;
            int byteIndex = sourceBit >>> 3;
            int mask = 1 << (sourceBit & 7);
            if (byteIndex < sourceEndByte && (((source[byteIndex] & 0xFF) & mask) != 0)) {
                value |= 1L << bit;
            }
        }
        if (signed && width < 64 && (value & (1L << (width - 1))) != 0) {
            value |= -1L << width;
        }
        return value;
    }

    /**
     * Writes an IEEE-754 binary16 value converted with round-to-nearest-even at {@code bitOffset}.
     *
     * @param destination target byte buffer
     * @param bitOffset non-negative starting bit offset
     * @param value single-precision value to narrow and encode
     * @throws IllegalArgumentException if arguments or capacity are invalid
     */
    public static void writeFloat16(byte[] destination, int bitOffset, float value) {
        write(destination, bitOffset, 16, floatToFloat16Bits(value) & 0xFFFFL);
    }

    /**
     * Reads a 16-bit IEEE-754 binary16 value starting at {@code bitOffset}.
     *
     * @param source encoded byte array
     * @param bitOffset non-negative starting bit offset
     * @return widened float value
     */
    public static float readFloat16(byte[] source, int bitOffset) {
        return float16BitsToFloat((int) read(source, bitOffset, 16, false));
    }

    /**
     * Reads a 16-bit IEEE-754 binary16 value bounded by {@code sourceEndByte}.
     *
     * @param source encoded byte array
     * @param sourceEndByte exclusive upper byte bound in {@code [0, source.length]}
     * @param bitOffset non-negative starting bit offset
     * @return widened float value
     */
    public static float readFloat16(byte[] source, int sourceEndByte, int bitOffset) {
        return float16BitsToFloat((int) read(source, sourceEndByte, bitOffset, 16, false));
    }

    /**
     * Writes a 32-bit IEEE-754 float value LSB-first starting at {@code bitOffset}.
     *
     * @param destination target byte buffer
     * @param bitOffset non-negative starting bit offset
     * @param value float value to encode
     */
    public static void writeFloat32(byte[] destination, int bitOffset, float value) {
        write(destination, bitOffset, 32, Float.floatToRawIntBits(value) & 0xFFFFFFFFL);
    }

    /**
     * Reads a 32-bit IEEE-754 float value starting at {@code bitOffset}.
     *
     * @param source encoded byte array
     * @param bitOffset non-negative starting bit offset
     * @return decoded float value
     */
    public static float readFloat32(byte[] source, int bitOffset) {
        return Float.intBitsToFloat((int) read(source, bitOffset, 32, false));
    }

    /**
     * Reads a 32-bit IEEE-754 float value bounded by {@code sourceEndByte}.
     *
     * @param source encoded byte array
     * @param sourceEndByte exclusive upper byte bound in {@code [0, source.length]}
     * @param bitOffset non-negative starting bit offset
     * @return decoded float value
     */
    public static float readFloat32(byte[] source, int sourceEndByte, int bitOffset) {
        return Float.intBitsToFloat((int) read(source, sourceEndByte, bitOffset, 32, false));
    }

    /**
     * Writes a 64-bit IEEE-754 double value LSB-first starting at {@code bitOffset}.
     *
     * @param destination target byte buffer
     * @param bitOffset non-negative starting bit offset
     * @param value double value to encode
     */
    public static void writeFloat64(byte[] destination, int bitOffset, double value) {
        write(destination, bitOffset, 64, Double.doubleToRawLongBits(value));
    }

    /**
     * Reads a 64-bit IEEE-754 double value starting at {@code bitOffset}.
     *
     * @param source encoded byte array
     * @param bitOffset non-negative starting bit offset
     * @return decoded double value
     */
    public static double readFloat64(byte[] source, int bitOffset) {
        return Double.longBitsToDouble(read(source, bitOffset, 64, false));
    }

    /**
     * Reads a 64-bit IEEE-754 double value bounded by {@code sourceEndByte}.
     *
     * @param source encoded byte array
     * @param sourceEndByte exclusive upper byte bound in {@code [0, source.length]}
     * @param bitOffset non-negative starting bit offset
     * @return decoded double value
     */
    public static double readFloat64(byte[] source, int sourceEndByte, int bitOffset) {
        return Double.longBitsToDouble(read(source, sourceEndByte, bitOffset, 64, false));
    }

    /**
     * Converts a 32-bit IEEE-754 float to IEEE-754 binary16 using round-to-nearest-even.
     *
     * @param value single-precision float
     * @return unsigned 16-bit binary16 pattern in bits {@code 0..15}
     */
    public static int floatToFloat16Bits(float value) {
        int bits32 = Float.floatToRawIntBits(value);
        int sign16 = (bits32 >>> 16) & 0x8000;
        int rawExp = (bits32 >>> 23) & 0xFF;
        int mant32 = bits32 & 0x007FFFFF;

        if (rawExp == 0xFF) {
            if (mant32 == 0) {
                return sign16 | 0x7C00;
            }
            int nanPayload = mant32 >>> 13;
            return sign16 | 0x7E00 | (nanPayload != 0 ? nanPayload : 1);
        }

        int unbiasedExp = rawExp - 127;
        if (unbiasedExp > 15) {
            return sign16 | 0x7C00;
        }
        if (unbiasedExp >= -14) {
            int biasedExp16 = unbiasedExp + 15;
            int lsb = (mant32 >>> 13) & 1;
            int roundedMant = mant32 + 0x0FFF + lsb;
            if ((roundedMant & 0x00800000) != 0) {
                roundedMant = 0;
                biasedExp16++;
            }
            if (biasedExp16 >= 31) {
                return sign16 | 0x7C00;
            }
            return sign16 | (biasedExp16 << 10) | (roundedMant >>> 13);
        }
        if (rawExp == 0 || unbiasedExp < -25) {
            return sign16;
        }
        int sig = 0x00800000 | mant32;
        int shift = -1 - unbiasedExp;
        int half = 1 << (shift - 1);
        int lsb = (sig >>> shift) & 1;
        int rounded = (sig + (half - 1) + lsb) >>> shift;
        return sign16 | rounded;
    }

    /**
     * Converts an IEEE-754 binary16 bit pattern to a 32-bit IEEE-754 float.
     *
     * @param bits16 unsigned 16-bit binary16 pattern in bits {@code 0..15}
     * @return decoded single-precision float
     */
    public static float float16BitsToFloat(int bits16) {
        int h = bits16 & 0xFFFF;
        int sign32 = (h & 0x8000) << 16;
        int exp16 = (h >>> 10) & 0x1F;
        int mant16 = h & 0x03FF;

        if (exp16 == 0) {
            if (mant16 == 0) {
                return Float.intBitsToFloat(sign32);
            }
            int shift = 0;
            int normalized = mant16;
            while ((normalized & 0x0400) == 0) {
                normalized <<= 1;
                shift++;
            }
            int exp32 = 113 - shift;
            return Float.intBitsToFloat(sign32 | (exp32 << 23) | ((normalized & 0x03FF) << 13));
        }
        if (exp16 == 0x1F) {
            if (mant16 == 0) {
                return Float.intBitsToFloat(sign32 | 0x7F800000);
            }
            return Float.intBitsToFloat(sign32 | 0x7FC00000 | (mant16 << 13));
        }
        int exp32 = exp16 + 112;
        return Float.intBitsToFloat(sign32 | (exp32 << 23) | (mant16 << 13));
    }
}
