// Generated from FixedArrays.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class FixedArrays {
    public static final int SERIALIZED_SIZE = 24;
    private final long[] bits;
    private final long[] small_unsigned;
    private final long[] small_signed;
    private final long[] crossing_unsigned;
    private final long[] signed_words;
    private final long[] wide_unsigned;
    private final long[] single_signed_32;
    public final long trailing;

    public FixedArrays(long[] bits, long[] small_unsigned, long[] small_signed, long[] crossing_unsigned, long[] signed_words, long[] wide_unsigned, long[] single_signed_32, long trailing) {
        Objects.requireNonNull(bits, "bits");
        if (bits.length != 5) {
            throw new IllegalArgumentException("bits requires length 5");
        }
        long[] bitsCopy_ = Arrays.copyOf(bits, 5);
        for (int i_ = 0; i_ < 5; i_++) {
            long element_ = bitsCopy_[i_];
            if (element_ < 0L || element_ > 1L) {
                throw new IllegalArgumentException("bits[" + i_ + "] is outside [0, 1]");
            }
        }
        this.bits = bitsCopy_;
        Objects.requireNonNull(small_unsigned, "small_unsigned");
        if (small_unsigned.length != 3) {
            throw new IllegalArgumentException("small_unsigned requires length 3");
        }
        long[] small_unsignedCopy_ = Arrays.copyOf(small_unsigned, 3);
        for (int i_ = 0; i_ < 3; i_++) {
            long element_ = small_unsignedCopy_[i_];
            if (element_ < 0L || element_ > 7L) {
                throw new IllegalArgumentException("small_unsigned[" + i_ + "] is outside [0, 7]");
            }
        }
        this.small_unsigned = small_unsignedCopy_;
        Objects.requireNonNull(small_signed, "small_signed");
        if (small_signed.length != 3) {
            throw new IllegalArgumentException("small_signed requires length 3");
        }
        long[] small_signedCopy_ = Arrays.copyOf(small_signed, 3);
        for (int i_ = 0; i_ < 3; i_++) {
            long element_ = small_signedCopy_[i_];
            if (element_ < -16L || element_ > 15L) {
                throw new IllegalArgumentException("small_signed[" + i_ + "] is outside [-16, 15]");
            }
        }
        this.small_signed = small_signedCopy_;
        Objects.requireNonNull(crossing_unsigned, "crossing_unsigned");
        if (crossing_unsigned.length != 2) {
            throw new IllegalArgumentException("crossing_unsigned requires length 2");
        }
        long[] crossing_unsignedCopy_ = Arrays.copyOf(crossing_unsigned, 2);
        for (int i_ = 0; i_ < 2; i_++) {
            long element_ = crossing_unsignedCopy_[i_];
            if (element_ < 0L || element_ > 4095L) {
                throw new IllegalArgumentException("crossing_unsigned[" + i_ + "] is outside [0, 4095]");
            }
        }
        this.crossing_unsigned = crossing_unsignedCopy_;
        Objects.requireNonNull(signed_words, "signed_words");
        if (signed_words.length != 2) {
            throw new IllegalArgumentException("signed_words requires length 2");
        }
        long[] signed_wordsCopy_ = Arrays.copyOf(signed_words, 2);
        for (int i_ = 0; i_ < 2; i_++) {
            long element_ = signed_wordsCopy_[i_];
            if (element_ < -32768L || element_ > 32767L) {
                throw new IllegalArgumentException("signed_words[" + i_ + "] is outside [-32768, 32767]");
            }
        }
        this.signed_words = signed_wordsCopy_;
        Objects.requireNonNull(wide_unsigned, "wide_unsigned");
        if (wide_unsigned.length != 2) {
            throw new IllegalArgumentException("wide_unsigned requires length 2");
        }
        long[] wide_unsignedCopy_ = Arrays.copyOf(wide_unsigned, 2);
        for (int i_ = 0; i_ < 2; i_++) {
            long element_ = wide_unsignedCopy_[i_];
            if (element_ < 0L || element_ > 4294967295L) {
                throw new IllegalArgumentException("wide_unsigned[" + i_ + "] is outside [0, 4294967295]");
            }
        }
        this.wide_unsigned = wide_unsignedCopy_;
        Objects.requireNonNull(single_signed_32, "single_signed_32");
        if (single_signed_32.length != 1) {
            throw new IllegalArgumentException("single_signed_32 requires length 1");
        }
        long[] single_signed_32Copy_ = Arrays.copyOf(single_signed_32, 1);
        for (int i_ = 0; i_ < 1; i_++) {
            long element_ = single_signed_32Copy_[i_];
            if (element_ < -2147483648L || element_ > 2147483647L) {
                throw new IllegalArgumentException("single_signed_32[" + i_ + "] is outside [-2147483648, 2147483647]");
            }
        }
        this.single_signed_32 = single_signed_32Copy_;
        if (trailing < 0L || trailing > 255L) {
            throw new IllegalArgumentException("trailing is outside [0, 255]");
        }
        this.trailing = trailing;
    }

    public long[] bits() {
        return Arrays.copyOf(this.bits, this.bits.length);
    }

    public long[] small_unsigned() {
        return Arrays.copyOf(this.small_unsigned, this.small_unsigned.length);
    }

    public long[] small_signed() {
        return Arrays.copyOf(this.small_signed, this.small_signed.length);
    }

    public long[] crossing_unsigned() {
        return Arrays.copyOf(this.crossing_unsigned, this.crossing_unsigned.length);
    }

    public long[] signed_words() {
        return Arrays.copyOf(this.signed_words, this.signed_words.length);
    }

    public long[] wide_unsigned() {
        return Arrays.copyOf(this.wide_unsigned, this.wide_unsigned.length);
    }

    public long[] single_signed_32() {
        return Arrays.copyOf(this.single_signed_32, this.single_signed_32.length);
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
        for (int i_ = 0; i_ < 5; i_++) {
            BitCodec.write(destination, bitOffset, 1, this.bits[i_]);
            bitOffset += 1;
        }
        for (int i_ = 0; i_ < 3; i_++) {
            BitCodec.write(destination, bitOffset, 3, this.small_unsigned[i_]);
            bitOffset += 3;
        }
        for (int i_ = 0; i_ < 3; i_++) {
            BitCodec.write(destination, bitOffset, 5, this.small_signed[i_]);
            bitOffset += 5;
        }
        for (int i_ = 0; i_ < 2; i_++) {
            BitCodec.write(destination, bitOffset, 12, this.crossing_unsigned[i_]);
            bitOffset += 12;
        }
        for (int i_ = 0; i_ < 2; i_++) {
            BitCodec.write(destination, bitOffset, 16, this.signed_words[i_]);
            bitOffset += 16;
        }
        for (int i_ = 0; i_ < 2; i_++) {
            BitCodec.write(destination, bitOffset, 32, this.wide_unsigned[i_]);
            bitOffset += 32;
        }
        for (int i_ = 0; i_ < 1; i_++) {
            BitCodec.write(destination, bitOffset, 32, this.single_signed_32[i_]);
            bitOffset += 32;
        }
        BitCodec.write(destination, bitOffset, 8, this.trailing);
        bitOffset += 8;
        return destination;
    }

    public static FixedArrays deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long[] bits = new long[5];
        for (int i_ = 0; i_ < 5; i_++) {
            bits[i_] = BitCodec.read(source, bitOffset, 1, false);
            bitOffset += 1;
        }
        long[] small_unsigned = new long[3];
        for (int i_ = 0; i_ < 3; i_++) {
            small_unsigned[i_] = BitCodec.read(source, bitOffset, 3, false);
            bitOffset += 3;
        }
        long[] small_signed = new long[3];
        for (int i_ = 0; i_ < 3; i_++) {
            small_signed[i_] = BitCodec.read(source, bitOffset, 5, true);
            bitOffset += 5;
        }
        long[] crossing_unsigned = new long[2];
        for (int i_ = 0; i_ < 2; i_++) {
            crossing_unsigned[i_] = BitCodec.read(source, bitOffset, 12, false);
            bitOffset += 12;
        }
        long[] signed_words = new long[2];
        for (int i_ = 0; i_ < 2; i_++) {
            signed_words[i_] = BitCodec.read(source, bitOffset, 16, true);
            bitOffset += 16;
        }
        long[] wide_unsigned = new long[2];
        for (int i_ = 0; i_ < 2; i_++) {
            wide_unsigned[i_] = BitCodec.read(source, bitOffset, 32, false);
            bitOffset += 32;
        }
        long[] single_signed_32 = new long[1];
        for (int i_ = 0; i_ < 1; i_++) {
            single_signed_32[i_] = BitCodec.read(source, bitOffset, 32, true);
            bitOffset += 32;
        }
        long trailing = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        return new FixedArrays(bits, small_unsigned, small_signed, crossing_unsigned, signed_words, wide_unsigned, single_signed_32, trailing);
    }
}
