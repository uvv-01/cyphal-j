package poc;

/** Bit-level helper for the integer-only Cyphal-J DSDL PoC. Author: Yuvraj Singh. */
final class BitCodec {
    private BitCodec() {}

    static void write(byte[] destination, int bitOffset, int width, long value) {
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

    static long read(byte[] source, int bitOffset, int width, boolean signed) {
        long value = 0;
        for (int bit = 0; bit < width; bit++) {
            int sourceBit = bitOffset + bit;
            int byteIndex = sourceBit >>> 3;
            int mask = 1 << (sourceBit & 7);
            // Cyphal v1.0 DSDL deserialization treats missing trailing bits as zero.
            if (byteIndex < source.length && (((source[byteIndex] & 0xFF) & mask) != 0)) {
                value |= 1L << bit;
            }
        }
        if (signed && (value & (1L << (width - 1))) != 0) {
            value |= -1L << width;
        }
        return value;
    }
}
