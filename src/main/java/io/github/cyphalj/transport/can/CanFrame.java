package io.github.cyphalj.transport.can;

import java.util.Arrays;

/**
 * Immutable CAN data frame. Identifier validation is performed at construction;
 * driver capability validation is performed when the frame is sent or received.
 */
public final class CanFrame {
    /** Physical CAN frame format supported on the bus. */
    public enum Format {
        /** Classic CAN 2.0 frame format (8-byte maximum MTU). */
        CLASSIC,
        /** CAN FD frame format (64-byte maximum MTU with discrete legal DLC lengths). */
        FD
    }

    private final int identifier;
    private final boolean extendedIdentifier;
    private final Format format;
    private final byte[] data;
    private final long timestampNanos;

    /**
     * @param identifier 11-bit standard or 29-bit extended identifier
     * @param extendedIdentifier true for a 29-bit identifier
     * @param format Classic CAN or CAN FD
     * @param data frame payload (0..8 bytes for Classic; legal CAN FD lengths for FD)
     * @param timestampNanos frame timestamp supplied by the adapter, or -1 if unavailable
     * @throws IllegalArgumentException if arguments violate CAN identifier, payload length, or timestamp bounds
     */
    public CanFrame(int identifier, boolean extendedIdentifier, Format format,
                    byte[] data, long timestampNanos) {
        if (format == null) throw new IllegalArgumentException("format must not be null");
        if (data == null) throw new IllegalArgumentException("data must not be null");
        int maxIdentifier = extendedIdentifier ? 0x1FFFFFFF : 0x7FF;
        if (identifier < 0 || identifier > maxIdentifier) {
            throw new IllegalArgumentException("identifier is outside the selected CAN identifier width");
        }
        int maxLength = format == Format.CLASSIC ? 8 : 64;
        if (data.length > maxLength) {
            throw new IllegalArgumentException("payload exceeds " + maxLength + " bytes for " + format);
        }
        if (format == Format.FD && !isValidFdLength(data.length)) {
            throw new IllegalArgumentException("invalid CAN FD payload length: " + data.length);
        }
        if (timestampNanos < -1) {
            throw new IllegalArgumentException("timestampNanos must be -1 (unavailable) or non-negative");
        }
        this.identifier = identifier;
        this.extendedIdentifier = extendedIdentifier;
        this.format = format;
        this.data = Arrays.copyOf(data, data.length);
        this.timestampNanos = timestampNanos;
    }

    private static boolean isValidFdLength(int length) {
        return length <= 8 || length == 12 || length == 16 || length == 20
                || length == 24 || length == 32 || length == 48 || length == 64;
    }

    /** @return 11-bit standard or 29-bit extended CAN identifier */
    public int getIdentifier() { return identifier; }
    /** @return {@code true} for an extended 29-bit CAN identifier */
    public boolean hasExtendedIdentifier() { return extendedIdentifier; }
    /** @return Classic CAN or CAN FD frame format */
    public Format getFormat() { return format; }
    /** @return frame data payload length in bytes */
    public int getDataLength() { return data.length; }
    /** @return defensive copy of frame data payload bytes */
    public byte[] getData() { return Arrays.copyOf(data, data.length); }
    /**
     * Returns the raw driver/adapter frame timestamp in nanoseconds, or {@code -1L} if unavailable.
     * Note that higher-level decoded transfers ({@link CyphalMessage}, {@link ServiceRequest},
     * {@link ServiceResponse}) expose {@code getReceptionTimestampNanos()} from the node's clock.
     *
     * @return frame timestamp in nanoseconds, or {@code -1L} if unavailable
     */
    public long getTimestampNanos() { return timestampNanos; }
    /** @return {@code true} if {@link #getTimestampNanos()} is non-negative */
    public boolean hasTimestamp() { return timestampNanos >= 0; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CanFrame)) return false;
        CanFrame that = (CanFrame) other;
        return identifier == that.identifier
                && extendedIdentifier == that.extendedIdentifier
                && format == that.format
                && timestampNanos == that.timestampNanos
                && Arrays.equals(data, that.data);
    }

    @Override
    public int hashCode() {
        int result = identifier;
        result = 31 * result + (extendedIdentifier ? 1 : 0);
        result = 31 * result + format.hashCode();
        result = 31 * result + Arrays.hashCode(data);
        result = 31 * result + (int) (timestampNanos ^ (timestampNanos >>> 32));
        return result;
    }

    @Override
    public String toString() {
        return "CanFrame{identifier=0x" + Integer.toHexString(identifier)
                + ", extended=" + extendedIdentifier + ", format=" + format
                + ", dataLength=" + data.length + ", timestampNanos=" + timestampNanos + '}';
    }
}
