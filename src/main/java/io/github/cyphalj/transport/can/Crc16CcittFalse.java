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

    public Crc16CcittFalse() {
    }

    /** Updates the CRC with one byte. Only the low eight bits are consumed. */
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

    public void update(byte[] data) {
        if (data == null) throw new IllegalArgumentException("data must not be null");
        update(data, 0, data.length);
    }

    public void update(byte[] data, int offset, int length) {
        if (data == null) throw new IllegalArgumentException("data must not be null");
        if (offset < 0 || length < 0 || offset > data.length - length) {
            throw new IndexOutOfBoundsException("invalid data range");
        }
        for (int i = offset; i < offset + length; i++) update(data[i]);
    }

    public int getValue() { return value; }

    /** Returns the current CRC as two bytes, most-significant byte first. */
    public byte[] getValueBigEndian() {
        return new byte[] {(byte) (value >>> 8), (byte) value};
    }

    public void reset() { value = INITIAL_VALUE; }

    public static int compute(byte[] data) {
        Crc16CcittFalse calculator = new Crc16CcittFalse();
        calculator.update(data);
        return calculator.getValue();
    }

    public static int compute(byte[] data, int offset, int length) {
        Crc16CcittFalse calculator = new Crc16CcittFalse();
        calculator.update(data, offset, length);
        return calculator.getValue();
    }
}
