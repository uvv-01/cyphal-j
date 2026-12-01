// Generated from FixedPrimitives.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class FixedPrimitives {
    public static final int SERIALIZED_SIZE = 7;
    public final long unsigned_value;
    public final long signed_value;
    public final long wide_value;

    public FixedPrimitives(long unsigned_value, long signed_value, long wide_value) {
        if (unsigned_value < 0L || unsigned_value > 255L) {
            throw new IllegalArgumentException("unsigned_value is outside [0, 255]");
        }
        this.unsigned_value = unsigned_value;
        if (signed_value < -32768L || signed_value > 32767L) {
            throw new IllegalArgumentException("signed_value is outside [-32768, 32767]");
        }
        this.signed_value = signed_value;
        if (wide_value < 0L || wide_value > 4294967295L) {
            throw new IllegalArgumentException("wide_value is outside [0, 4294967295]");
        }
        this.wide_value = wide_value;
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
        BitCodec.write(destination, bitOffset, 8, this.unsigned_value);
        bitOffset += 8;
        BitCodec.write(destination, bitOffset, 16, this.signed_value);
        bitOffset += 16;
        BitCodec.write(destination, bitOffset, 32, this.wide_value);
        bitOffset += 32;
        return destination;
    }

    public static FixedPrimitives deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long unsigned_value = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        long signed_value = BitCodec.read(source, bitOffset, 16, true);
        bitOffset += 16;
        long wide_value = BitCodec.read(source, bitOffset, 32, false);
        bitOffset += 32;
        return new FixedPrimitives(unsigned_value, signed_value, wide_value);
    }
}
