// Generated from DelimitedHolder.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class DelimitedHolder {
    public static final int MIN_SERIALIZED_SIZE = 6;
    public static final int MAX_SERIALIZED_SIZE = 22;
    public final long head;
    public final DelimitedPayload payload;
    public final long tail;

    public DelimitedHolder(long head, DelimitedPayload payload, long tail) {
        if (head < 0L || head > 7L) {
            throw new IllegalArgumentException("head is outside [0, 7]");
        }
        this.head = head;
        Objects.requireNonNull(payload, "payload");
        this.payload = payload;
        if (tail < 0L || tail > 15L) {
            throw new IllegalArgumentException("tail is outside [0, 15]");
        }
        this.tail = tail;
    }

    public int serializedSize() {
        int bitLength = 0;
        bitLength += 3;
        bitLength = (bitLength + 7) & ~7;
        bitLength += (4 + this.payload.serializedSize()) * 8;
        bitLength += 4;
        return (bitLength + 7) >>> 3;
    }

    public byte[] serialize() {
        return serialize(new byte[serializedSize()]);
    }

    public byte[] serialize(byte[] destination) {
        Objects.requireNonNull(destination, "destination");
        int requiredSize = serializedSize();
        if (destination.length < requiredSize) {
            throw new IllegalArgumentException("destination requires at least " + requiredSize + " bytes");
        }
        Arrays.fill(destination, 0, requiredSize, (byte) 0);
        int bitOffset = 0;
        BitCodec.write(destination, bitOffset, 3, this.head);
        bitOffset += 3;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] payloadBytes_ = this.payload.serialize();
        BitCodec.write(destination, bitOffset, 32, payloadBytes_.length);
        bitOffset += 32;
        System.arraycopy(payloadBytes_, 0, destination, bitOffset >>> 3, payloadBytes_.length);
        bitOffset += payloadBytes_.length * 8;
        BitCodec.write(destination, bitOffset, 4, this.tail);
        bitOffset += 4;
        return destination;
    }

    public static DelimitedHolder deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long head = BitCodec.read(source, bitOffset, 3, false);
        bitOffset += 3;
        bitOffset = (bitOffset + 7) & ~7;
        long payloadDelimBytes_ = BitCodec.read(source, bitOffset, 32, false);
        bitOffset += 32;
        int payloadByteOffset_ = bitOffset >>> 3;
        long payloadRemainingBytes_ = Math.max(0L, (long) source.length - payloadByteOffset_);
        if (Long.compareUnsigned(payloadDelimBytes_, payloadRemainingBytes_) > 0) {
            throw new IllegalArgumentException(
                    "payload delimiter specifies " + Long.toUnsignedString(payloadDelimBytes_)
                            + " bytes, only " + payloadRemainingBytes_ + " bytes remain");
        }
        int payloadBoundedCount_ = (int) payloadDelimBytes_;
        byte[] payloadSlice_ = Arrays.copyOfRange(
                source, payloadByteOffset_, payloadByteOffset_ + payloadBoundedCount_);
        DelimitedPayload payload = DelimitedPayload.deserialize(payloadSlice_);
        bitOffset += payloadBoundedCount_ * 8;
        long tail = BitCodec.read(source, bitOffset, 4, false);
        bitOffset += 4;
        return new DelimitedHolder(head, payload, tail);
    }
}
