// Generated from NonAligned.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class NonAligned {
    public static final int SERIALIZED_SIZE = 5;
    public final long mode;
    public final long delta;
    public final long sample;
    public final long signed_sample;

    public NonAligned(long mode, long delta, long sample, long signed_sample) {
        if (mode < 0L || mode > 7L) {
            throw new IllegalArgumentException("mode is outside [0, 7]");
        }
        this.mode = mode;
        if (delta < -16L || delta > 15L) {
            throw new IllegalArgumentException("delta is outside [-16, 15]");
        }
        this.delta = delta;
        if (sample < 0L || sample > 4095L) {
            throw new IllegalArgumentException("sample is outside [0, 4095]");
        }
        this.sample = sample;
        if (signed_sample < -32768L || signed_sample > 32767L) {
            throw new IllegalArgumentException("signed_sample is outside [-32768, 32767]");
        }
        this.signed_sample = signed_sample;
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
        BitCodec.write(destination, bitOffset, 3, this.mode);
        bitOffset += 3;
        BitCodec.write(destination, bitOffset, 5, this.delta);
        bitOffset += 5;
        BitCodec.write(destination, bitOffset, 12, this.sample);
        bitOffset += 12;
        BitCodec.write(destination, bitOffset, 16, this.signed_sample);
        bitOffset += 16;
        return destination;
    }

    public static NonAligned deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long mode = BitCodec.read(source, bitOffset, 3, false);
        bitOffset += 3;
        long delta = BitCodec.read(source, bitOffset, 5, true);
        bitOffset += 5;
        long sample = BitCodec.read(source, bitOffset, 12, false);
        bitOffset += 12;
        long signed_sample = BitCodec.read(source, bitOffset, 16, true);
        bitOffset += 16;
        return new NonAligned(mode, delta, sample, signed_sample);
    }
}
