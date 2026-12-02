// Generated from NestedLeaf.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class NestedLeaf {
    public static final int SERIALIZED_SIZE = 3;
    public final long level;
    public final long delta;
    private final long[] samples;

    public NestedLeaf(long level, long delta, long[] samples) {
        if (level < 0L || level > 31L) {
            throw new IllegalArgumentException("level is outside [0, 31]");
        }
        this.level = level;
        if (delta < -1024L || delta > 1023L) {
            throw new IllegalArgumentException("delta is outside [-1024, 1023]");
        }
        this.delta = delta;
        Objects.requireNonNull(samples, "samples");
        if (samples.length != 2) {
            throw new IllegalArgumentException("samples requires length 2");
        }
        long[] samplesCopy_ = Arrays.copyOf(samples, 2);
        for (int i_ = 0; i_ < 2; i_++) {
            long element_ = samplesCopy_[i_];
            if (element_ < 0L || element_ > 7L) {
                throw new IllegalArgumentException("samples[" + i_ + "] is outside [0, 7]");
            }
        }
        this.samples = samplesCopy_;
    }

    public long[] samples() {
        return Arrays.copyOf(this.samples, this.samples.length);
    }

    public byte[] serialize() {
        return serialize(new byte[SERIALIZED_SIZE]);
    }

    public byte[] serialize(byte[] destination) {
        Objects.requireNonNull(destination, "destination");
        if (destination.length < SERIALIZED_SIZE) {
            throw new IllegalArgumentException("destination requires at least " + SERIALIZED_SIZE + " bytes");
        }
        Arrays.fill(destination, 0, SERIALIZED_SIZE, (byte) 0);
        int bitOffset = 0;
        BitCodec.write(destination, bitOffset, 5, this.level);
        bitOffset += 5;
        BitCodec.write(destination, bitOffset, 11, this.delta);
        bitOffset += 11;
        for (int i_ = 0; i_ < 2; i_++) {
            BitCodec.write(destination, bitOffset, 3, this.samples[i_]);
            bitOffset += 3;
        }
        return destination;
    }

    public static NestedLeaf deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long level = BitCodec.read(source, bitOffset, 5, false);
        bitOffset += 5;
        long delta = BitCodec.read(source, bitOffset, 11, true);
        bitOffset += 11;
        long[] samples = new long[2];
        for (int i_ = 0; i_ < 2; i_++) {
            samples[i_] = BitCodec.read(source, bitOffset, 3, false);
            bitOffset += 3;
        }
        return new NestedLeaf(level, delta, samples);
    }
}
