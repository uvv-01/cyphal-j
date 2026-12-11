package io.github.cyphalj.transport.can;

/**
 * Incremental CRC-16/CCITT-FALSE calculator used by Cyphal/CAN multi-frame transfers.
 *
 * <p>Parameters: width 16, polynomial 0x1021, initial value 0xFFFF,
 * no reflection, no final XOR. The resulting transfer CRC is serialized
 * most-significant byte first.</p>
 *
 * <p>Instances are mutable and not thread-safe. Use one instance per calculation.</p>
 */
public final class Crc16CcittFalse {
    private static final int INITIAL_VALUE = 0xFFFF;
    private static final int POLYNOMIAL = 0x1021;
    private int value = INITIAL_VALUE;

    /** Creates a CRC-16/CCITT-FALSE accumulator initialized to {@code 0xFFFF}. */
    public Crc16CcittFalse() {
    }

    /**
     * Updates the CRC with one byte. Only the low eight bits are consumed.
     *
     * @param inputByte byte value (masked with {@code 0xFF})
     */
    public void update(int inputByte) {
        value ^= (inputByte & 0xFF) << 8;
        for (int bit = 0; bit < 8; bit++) {
            if ((value & 0x8000) != 0) {
                value = ((value << 1) ^ POLYNOMIAL) & 0xFFFF;
            } else {
                value = (value << 1) & 0xFFFF;
            }
        }
    }

    /**
     * Updates the CRC over all bytes of {@code data}.
     *
     * @param data input byte array (non-null)
     * @throws IllegalArgumentException if {@code data} is null
     */
    public void update(byte[] data) {
        if (data == null) throw new IllegalArgumentException("data must not be null");
        update(data, 0, data.length);
    }

    /**
     * Updates the CRC over {@code length} bytes of {@code data} starting at {@code offset}.
     *
     * @param data input byte array (non-null)
     * @param offset starting index in {@code data}
     * @param length number of bytes to consume
     * @throws IllegalArgumentException if {@code data} is null
     * @throws IndexOutOfBoundsException if {@code offset}/{@code length} exceed array bounds
     */
    public void update(byte[] data, int offset, int length) {
        if (data == null) throw new IllegalArgumentException("data must not be null");
        if (offset < 0 || length < 0 || offset > data.length - length) {
            throw new IndexOutOfBoundsException("invalid data range");
        }
        for (int i = offset; i < offset + length; i++) update(data[i]);
    }

    /** @return current unsigned 16-bit CRC value in {@code [0, 0xFFFF]} */
    public int getValue() { return value; }

    /**
     * Returns the current CRC as two bytes, most-significant byte first.
     *
     * @return 2-byte big-endian CRC array
     */
    public byte[] getValueBigEndian() {
        return new byte[] {(byte) (value >>> 8), (byte) value};
    }

    /** Resets the accumulator to the initial value {@code 0xFFFF}. */
    public void reset() { value = INITIAL_VALUE; }

    /**
     * Computes CRC-16/CCITT-FALSE over all bytes of {@code data}.
     *
     * @param data input byte array (non-null)
     * @return unsigned 16-bit CRC value
     */
    public static int compute(byte[] data) {
        Crc16CcittFalse calculator = new Crc16CcittFalse();
        calculator.update(data);
        return calculator.getValue();
    }

    /**
     * Computes CRC-16/CCITT-FALSE over a slice of {@code data}.
     *
     * @param data input byte array (non-null)
     * @param offset starting byte index
     * @param length byte count
     * @return unsigned 16-bit CRC value
     */
    public static int compute(byte[] data, int offset, int length) {
        Crc16CcittFalse calculator = new Crc16CcittFalse();
        calculator.update(data, offset, length);
        return calculator.getValue();
    }
}
