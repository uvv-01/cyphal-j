// Generated from ServiceEcho.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class ServiceEchoResponse {
    public static final int EXTENT_BYTES = 24;
    public static final int MIN_SERIALIZED_SIZE = 5;
    public static final int MAX_SERIALIZED_SIZE = 9;
    public final long status;
    public final NestedLeaf echoed;
    private final long[] data;

    public ServiceEchoResponse(long status, NestedLeaf echoed, long[] data) {
        if (status < 0L || status > 255L) {
            throw new IllegalArgumentException("status is outside [0, 255]");
        }
        this.status = status;
        Objects.requireNonNull(echoed, "echoed");
        this.echoed = echoed;
        Objects.requireNonNull(data, "data");
        if (data.length > 4) {
            throw new IllegalArgumentException("data length " + data.length + " exceeds capacity 4");
        }
        long[] dataCopy_ = Arrays.copyOf(data, data.length);
        for (int i_ = 0; i_ < dataCopy_.length; i_++) {
            long element_ = dataCopy_[i_];
            if (element_ < 0L || element_ > 255L) {
                throw new IllegalArgumentException("data[" + i_ + "] is outside [0, 255]");
            }
        }
        this.data = dataCopy_;
    }

    public long[] data() {
        return Arrays.copyOf(this.data, this.data.length);
    }

    public int serializedSize() {
        int bitLength = 0;
        bitLength += 8;
        bitLength = (bitLength + 7) & ~7;
        bitLength += NestedLeaf.SERIALIZED_SIZE * 8;
        bitLength += 8 + this.data.length * 8;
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
        BitCodec.write(destination, bitOffset, 8, this.status);
        bitOffset += 8;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] echoedBytes_ = this.echoed.serialize();
        System.arraycopy(echoedBytes_, 0, destination, bitOffset >>> 3, echoedBytes_.length);
        bitOffset += echoedBytes_.length * 8;
        BitCodec.write(destination, bitOffset, 8, this.data.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.data.length; i_++) {
            BitCodec.write(destination, bitOffset, 8, this.data[i_]);
            bitOffset += 8;
        }
        return destination;
    }

    public static ServiceEchoResponse deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long status = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        bitOffset = (bitOffset + 7) & ~7;
        int echoedByteOffset_ = bitOffset >>> 3;
        byte[] echoedSlice_ = echoedByteOffset_ < source.length
                ? Arrays.copyOfRange(source, echoedByteOffset_, source.length)
                : new byte[0];
        NestedLeaf echoed = NestedLeaf.deserialize(echoedSlice_);
        bitOffset += NestedLeaf.SERIALIZED_SIZE * 8;
        long dataLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(dataLength_, 4L) > 0) {
            throw new IllegalArgumentException("data length " + Long.toUnsignedString(dataLength_) + " exceeds capacity 4");
        }
        int dataCount_ = (int) dataLength_;
        long[] data = new long[dataCount_];
        for (int i_ = 0; i_ < dataCount_; i_++) {
            data[i_] = BitCodec.read(source, bitOffset, 8, false);
            bitOffset += 8;
        }
        return new ServiceEchoResponse(status, echoed, data);
    }
}
