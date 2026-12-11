// Generated from BooleanTypes.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class BooleanTypes {
    public static final int MIN_SERIALIZED_SIZE = 3;
    public static final int MAX_SERIALIZED_SIZE = 4;
    public final boolean flag;
    public final long prefix;
    private final boolean[] fixed_flags;
    private final boolean[] var_flags;
    public final long suffix;

    public BooleanTypes(boolean flag, long prefix, boolean[] fixed_flags, boolean[] var_flags, long suffix) {
        this.flag = flag;
        if (prefix < 0L || prefix > 7L) {
            throw new IllegalArgumentException("prefix is outside [0, 7]");
        }
        this.prefix = prefix;
        Objects.requireNonNull(fixed_flags, "fixed_flags");
        if (fixed_flags.length != 5) {
            throw new IllegalArgumentException("fixed_flags requires length 5");
        }
        boolean[] fixed_flagsCopy_ = Arrays.copyOf(fixed_flags, 5);
        this.fixed_flags = fixed_flagsCopy_;
        Objects.requireNonNull(var_flags, "var_flags");
        if (var_flags.length > 6) {
            throw new IllegalArgumentException("var_flags length " + var_flags.length + " exceeds capacity 6");
        }
        boolean[] var_flagsCopy_ = Arrays.copyOf(var_flags, var_flags.length);
        this.var_flags = var_flagsCopy_;
        if (suffix < 0L || suffix > 3L) {
            throw new IllegalArgumentException("suffix is outside [0, 3]");
        }
        this.suffix = suffix;
    }

    public boolean[] fixed_flags() {
        return Arrays.copyOf(this.fixed_flags, this.fixed_flags.length);
    }

    public boolean[] var_flags() {
        return Arrays.copyOf(this.var_flags, this.var_flags.length);
    }

    public int serializedSize() {
        int bitLength = 11;
        bitLength += 8 + this.var_flags.length * 1;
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
        BitCodec.write(destination, bitOffset, 1, this.flag ? 1L : 0L);
        bitOffset += 1;
        BitCodec.write(destination, bitOffset, 3, this.prefix);
        bitOffset += 3;
        for (int i_ = 0; i_ < 5; i_++) {
            BitCodec.write(destination, bitOffset, 1, this.fixed_flags[i_] ? 1L : 0L);
            bitOffset += 1;
        }
        BitCodec.write(destination, bitOffset, 8, this.var_flags.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.var_flags.length; i_++) {
            BitCodec.write(destination, bitOffset, 1, this.var_flags[i_] ? 1L : 0L);
            bitOffset += 1;
        }
        BitCodec.write(destination, bitOffset, 2, this.suffix);
        bitOffset += 2;
        return destination;
    }

    public static BooleanTypes deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        boolean flag = BitCodec.read(source, bitOffset, 1, false) != 0L;
        bitOffset += 1;
        long prefix = BitCodec.read(source, bitOffset, 3, false);
        bitOffset += 3;
        boolean[] fixed_flags = new boolean[5];
        for (int i_ = 0; i_ < 5; i_++) {
            fixed_flags[i_] = BitCodec.read(source, bitOffset, 1, false) != 0L;
            bitOffset += 1;
        }
        long var_flagsLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(var_flagsLength_, 6L) > 0) {
            throw new IllegalArgumentException("var_flags length " + Long.toUnsignedString(var_flagsLength_) + " exceeds capacity 6");
        }
        int var_flagsCount_ = (int) var_flagsLength_;
        boolean[] var_flags = new boolean[var_flagsCount_];
        for (int i_ = 0; i_ < var_flagsCount_; i_++) {
            var_flags[i_] = BitCodec.read(source, bitOffset, 1, false) != 0L;
            bitOffset += 1;
        }
        long suffix = BitCodec.read(source, bitOffset, 2, false);
        bitOffset += 2;
        return new BooleanTypes(flag, prefix, fixed_flags, var_flags, suffix);
    }
}
