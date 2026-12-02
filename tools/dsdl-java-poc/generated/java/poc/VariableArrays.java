// Generated from VariableArrays.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class VariableArrays {
    public static final int MIN_SERIALIZED_SIZE = 7;
    public static final int MAX_SERIALIZED_SIZE = 58;
    public final long head;
    private final long[] small_signed;
    private final long[] crossing_unsigned;
    private final long[] wide_unsigned;
    private final long[] single_signed_32;
    private final long[] many_bits;
    public final long tail;

    public VariableArrays(long head, long[] small_signed, long[] crossing_unsigned, long[] wide_unsigned, long[] single_signed_32, long[] many_bits, long tail) {
        if (head < 0L || head > 7L) {
            throw new IllegalArgumentException("head is outside [0, 7]");
        }
        this.head = head;
        Objects.requireNonNull(small_signed, "small_signed");
        if (small_signed.length > 4) {
            throw new IllegalArgumentException("small_signed length " + small_signed.length + " exceeds capacity 4");
        }
        long[] small_signedCopy_ = Arrays.copyOf(small_signed, small_signed.length);
        for (int i_ = 0; i_ < small_signedCopy_.length; i_++) {
            long element_ = small_signedCopy_[i_];
            if (element_ < -16L || element_ > 15L) {
                throw new IllegalArgumentException("small_signed[" + i_ + "] is outside [-16, 15]");
            }
        }
        this.small_signed = small_signedCopy_;
        Objects.requireNonNull(crossing_unsigned, "crossing_unsigned");
        if (crossing_unsigned.length > 3) {
            throw new IllegalArgumentException("crossing_unsigned length " + crossing_unsigned.length + " exceeds capacity 3");
        }
        long[] crossing_unsignedCopy_ = Arrays.copyOf(crossing_unsigned, crossing_unsigned.length);
        for (int i_ = 0; i_ < crossing_unsignedCopy_.length; i_++) {
            long element_ = crossing_unsignedCopy_[i_];
            if (element_ < 0L || element_ > 4095L) {
                throw new IllegalArgumentException("crossing_unsigned[" + i_ + "] is outside [0, 4095]");
            }
        }
        this.crossing_unsigned = crossing_unsignedCopy_;
        Objects.requireNonNull(wide_unsigned, "wide_unsigned");
        if (wide_unsigned.length > 2) {
            throw new IllegalArgumentException("wide_unsigned length " + wide_unsigned.length + " exceeds capacity 2");
        }
        long[] wide_unsignedCopy_ = Arrays.copyOf(wide_unsigned, wide_unsigned.length);
        for (int i_ = 0; i_ < wide_unsignedCopy_.length; i_++) {
            long element_ = wide_unsignedCopy_[i_];
            if (element_ < 0L || element_ > 4294967295L) {
                throw new IllegalArgumentException("wide_unsigned[" + i_ + "] is outside [0, 4294967295]");
            }
        }
        this.wide_unsigned = wide_unsignedCopy_;
        Objects.requireNonNull(single_signed_32, "single_signed_32");
        if (single_signed_32.length > 1) {
            throw new IllegalArgumentException("single_signed_32 length " + single_signed_32.length + " exceeds capacity 1");
        }
        long[] single_signed_32Copy_ = Arrays.copyOf(single_signed_32, single_signed_32.length);
        for (int i_ = 0; i_ < single_signed_32Copy_.length; i_++) {
            long element_ = single_signed_32Copy_[i_];
            if (element_ < -2147483648L || element_ > 2147483647L) {
                throw new IllegalArgumentException("single_signed_32[" + i_ + "] is outside [-2147483648, 2147483647]");
            }
        }
        this.single_signed_32 = single_signed_32Copy_;
        Objects.requireNonNull(many_bits, "many_bits");
        if (many_bits.length > 256) {
            throw new IllegalArgumentException("many_bits length " + many_bits.length + " exceeds capacity 256");
        }
        long[] many_bitsCopy_ = Arrays.copyOf(many_bits, many_bits.length);
        for (int i_ = 0; i_ < many_bitsCopy_.length; i_++) {
            long element_ = many_bitsCopy_[i_];
            if (element_ < 0L || element_ > 1L) {
                throw new IllegalArgumentException("many_bits[" + i_ + "] is outside [0, 1]");
            }
        }
        this.many_bits = many_bitsCopy_;
        if (tail < 0L || tail > 15L) {
            throw new IllegalArgumentException("tail is outside [0, 15]");
        }
        this.tail = tail;
    }

    public long[] small_signed() {
        return Arrays.copyOf(this.small_signed, this.small_signed.length);
    }

    public long[] crossing_unsigned() {
        return Arrays.copyOf(this.crossing_unsigned, this.crossing_unsigned.length);
    }

    public long[] wide_unsigned() {
        return Arrays.copyOf(this.wide_unsigned, this.wide_unsigned.length);
    }

    public long[] single_signed_32() {
        return Arrays.copyOf(this.single_signed_32, this.single_signed_32.length);
    }

    public long[] many_bits() {
        return Arrays.copyOf(this.many_bits, this.many_bits.length);
    }

    public int serializedSize() {
        int bitLength = 7;
        bitLength += 8 + this.small_signed.length * 5;
        bitLength += 8 + this.crossing_unsigned.length * 12;
        bitLength += 8 + this.wide_unsigned.length * 32;
        bitLength += 8 + this.single_signed_32.length * 32;
        bitLength += 16 + this.many_bits.length * 1;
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
        BitCodec.write(destination, bitOffset, 8, this.small_signed.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.small_signed.length; i_++) {
            BitCodec.write(destination, bitOffset, 5, this.small_signed[i_]);
            bitOffset += 5;
        }
        BitCodec.write(destination, bitOffset, 8, this.crossing_unsigned.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.crossing_unsigned.length; i_++) {
            BitCodec.write(destination, bitOffset, 12, this.crossing_unsigned[i_]);
            bitOffset += 12;
        }
        BitCodec.write(destination, bitOffset, 8, this.wide_unsigned.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.wide_unsigned.length; i_++) {
            BitCodec.write(destination, bitOffset, 32, this.wide_unsigned[i_]);
            bitOffset += 32;
        }
        BitCodec.write(destination, bitOffset, 8, this.single_signed_32.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.single_signed_32.length; i_++) {
            BitCodec.write(destination, bitOffset, 32, this.single_signed_32[i_]);
            bitOffset += 32;
        }
        BitCodec.write(destination, bitOffset, 16, this.many_bits.length);
        bitOffset += 16;
        for (int i_ = 0; i_ < this.many_bits.length; i_++) {
            BitCodec.write(destination, bitOffset, 1, this.many_bits[i_]);
            bitOffset += 1;
        }
        BitCodec.write(destination, bitOffset, 4, this.tail);
        bitOffset += 4;
        return destination;
    }

    public static VariableArrays deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long head = BitCodec.read(source, bitOffset, 3, false);
        bitOffset += 3;
        long small_signedLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(small_signedLength_, 4L) > 0) {
            throw new IllegalArgumentException("small_signed length " + Long.toUnsignedString(small_signedLength_) + " exceeds capacity 4");
        }
        int small_signedCount_ = (int) small_signedLength_;
        long[] small_signed = new long[small_signedCount_];
        for (int i_ = 0; i_ < small_signedCount_; i_++) {
            small_signed[i_] = BitCodec.read(source, bitOffset, 5, true);
            bitOffset += 5;
        }
        long crossing_unsignedLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(crossing_unsignedLength_, 3L) > 0) {
            throw new IllegalArgumentException("crossing_unsigned length " + Long.toUnsignedString(crossing_unsignedLength_) + " exceeds capacity 3");
        }
        int crossing_unsignedCount_ = (int) crossing_unsignedLength_;
        long[] crossing_unsigned = new long[crossing_unsignedCount_];
        for (int i_ = 0; i_ < crossing_unsignedCount_; i_++) {
            crossing_unsigned[i_] = BitCodec.read(source, bitOffset, 12, false);
            bitOffset += 12;
        }
        long wide_unsignedLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(wide_unsignedLength_, 2L) > 0) {
            throw new IllegalArgumentException("wide_unsigned length " + Long.toUnsignedString(wide_unsignedLength_) + " exceeds capacity 2");
        }
        int wide_unsignedCount_ = (int) wide_unsignedLength_;
        long[] wide_unsigned = new long[wide_unsignedCount_];
        for (int i_ = 0; i_ < wide_unsignedCount_; i_++) {
            wide_unsigned[i_] = BitCodec.read(source, bitOffset, 32, false);
            bitOffset += 32;
        }
        long single_signed_32Length_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(single_signed_32Length_, 1L) > 0) {
            throw new IllegalArgumentException("single_signed_32 length " + Long.toUnsignedString(single_signed_32Length_) + " exceeds capacity 1");
        }
        int single_signed_32Count_ = (int) single_signed_32Length_;
        long[] single_signed_32 = new long[single_signed_32Count_];
        for (int i_ = 0; i_ < single_signed_32Count_; i_++) {
            single_signed_32[i_] = BitCodec.read(source, bitOffset, 32, true);
            bitOffset += 32;
        }
        long many_bitsLength_ = BitCodec.read(source, bitOffset, 16, false);
        bitOffset += 16;
        if (Long.compareUnsigned(many_bitsLength_, 256L) > 0) {
            throw new IllegalArgumentException("many_bits length " + Long.toUnsignedString(many_bitsLength_) + " exceeds capacity 256");
        }
        int many_bitsCount_ = (int) many_bitsLength_;
        long[] many_bits = new long[many_bitsCount_];
        for (int i_ = 0; i_ < many_bitsCount_; i_++) {
            many_bits[i_] = BitCodec.read(source, bitOffset, 1, false);
            bitOffset += 1;
        }
        long tail = BitCodec.read(source, bitOffset, 4, false);
        bitOffset += 4;
        return new VariableArrays(head, small_signed, crossing_unsigned, wide_unsigned, single_signed_32, many_bits, tail);
    }
}
