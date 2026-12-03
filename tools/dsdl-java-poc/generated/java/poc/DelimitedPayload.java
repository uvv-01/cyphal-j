// Generated from DelimitedPayload.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class DelimitedPayload {
    public static final int EXTENT_BYTES = 16;
    public static final int MIN_SERIALIZED_SIZE = 2;
    public static final int MAX_SERIALIZED_SIZE = 6;
    public final long code;
    private final long[] samples;

    public DelimitedPayload(long code, long[] samples) {
        if (code < 0L || code > 255L) {
            throw new IllegalArgumentException("code is outside [0, 255]");
        }
        this.code = code;
        Objects.requireNonNull(samples, "samples");
        if (samples.length > 2) {
            throw new IllegalArgumentException("samples length " + samples.length + " exceeds capacity 2");
        }
        long[] samplesCopy_ = Arrays.copyOf(samples, samples.length);
        for (int i_ = 0; i_ < samplesCopy_.length; i_++) {
            long element_ = samplesCopy_[i_];
            if (element_ < 0L || element_ > 65535L) {
                throw new IllegalArgumentException("samples[" + i_ + "] is outside [0, 65535]");
            }
        }
        this.samples = samplesCopy_;
    }

    public long[] samples() {
        return Arrays.copyOf(this.samples, this.samples.length);
    }

    public int serializedSize() {
        int bitLength = 8;
        bitLength += 8 + this.samples.length * 16;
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
        BitCodec.write(destination, bitOffset, 8, this.code);
        bitOffset += 8;
        BitCodec.write(destination, bitOffset, 8, this.samples.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.samples.length; i_++) {
            BitCodec.write(destination, bitOffset, 16, this.samples[i_]);
            bitOffset += 16;
        }
        return destination;
    }

    public static DelimitedPayload deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long code = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        long samplesLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(samplesLength_, 2L) > 0) {
            throw new IllegalArgumentException("samples length " + Long.toUnsignedString(samplesLength_) + " exceeds capacity 2");
        }
        int samplesCount_ = (int) samplesLength_;
        long[] samples = new long[samplesCount_];
        for (int i_ = 0; i_ < samplesCount_; i_++) {
            samples[i_] = BitCodec.read(source, bitOffset, 16, false);
            bitOffset += 16;
        }
        return new DelimitedPayload(code, samples);
    }
}
