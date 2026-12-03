// Generated from TaggedUnion.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class TaggedUnion {
    public static final int TAG_BIT_LENGTH = 8;
    public static final int MIN_SERIALIZED_SIZE = 2;
    public static final int MAX_SERIALIZED_SIZE = 5;

    public enum Variant {
        SMALL_BITS(0),
        SIGNED_WORD(1),
        WIDE_VALUE(2),
        VAR_NIBBLES(3),
        NESTED_LEAF(4);

        public final int tag;

        Variant(int tag) {
            this.tag = tag;
        }
    }

    private final Variant variant;
    private final long small_bits;
    private final long signed_word;
    private final long wide_value;
    private final long[] var_nibbles;
    private final NestedLeaf nested_leaf;

    private TaggedUnion(
            Variant variant,
            long small_bits,
            long signed_word,
            long wide_value,
            long[] var_nibbles,
            NestedLeaf nested_leaf) {
        this.variant = Objects.requireNonNull(variant, "variant");
        this.small_bits = small_bits;
        this.signed_word = signed_word;
        this.wide_value = wide_value;
        this.var_nibbles = var_nibbles;
        this.nested_leaf = nested_leaf;
    }

    public static TaggedUnion ofSmallBits(long small_bits) {
        if (small_bits < 0L || small_bits > 31L) {
            throw new IllegalArgumentException("small_bits is outside [0, 31]");
        }
        long small_bitsCopy_ = small_bits;
        return new TaggedUnion(
                Variant.SMALL_BITS,
small_bitsCopy_,
0L,
0L,
null,
null);
    }

    public static TaggedUnion ofSignedWord(long signed_word) {
        if (signed_word < -32768L || signed_word > 32767L) {
            throw new IllegalArgumentException("signed_word is outside [-32768, 32767]");
        }
        long signed_wordCopy_ = signed_word;
        return new TaggedUnion(
                Variant.SIGNED_WORD,
0L,
signed_wordCopy_,
0L,
null,
null);
    }

    public static TaggedUnion ofWideValue(long wide_value) {
        if (wide_value < 0L || wide_value > 4294967295L) {
            throw new IllegalArgumentException("wide_value is outside [0, 4294967295]");
        }
        long wide_valueCopy_ = wide_value;
        return new TaggedUnion(
                Variant.WIDE_VALUE,
0L,
0L,
wide_valueCopy_,
null,
null);
    }

    public static TaggedUnion ofVarNibbles(long[] var_nibbles) {
        Objects.requireNonNull(var_nibbles, "var_nibbles");
        if (var_nibbles.length > 4) {
            throw new IllegalArgumentException("var_nibbles length " + var_nibbles.length + " exceeds capacity 4");
        }
        long[] var_nibblesCopy_ = Arrays.copyOf(var_nibbles, var_nibbles.length);
        for (int i_ = 0; i_ < var_nibblesCopy_.length; i_++) {
            long element_ = var_nibblesCopy_[i_];
            if (element_ < 0L || element_ > 15L) {
                throw new IllegalArgumentException("var_nibbles[" + i_ + "] is outside [0, 15]");
            }
        }
        return new TaggedUnion(
                Variant.VAR_NIBBLES,
0L,
0L,
0L,
var_nibblesCopy_,
null);
    }

    public static TaggedUnion ofNestedLeaf(NestedLeaf nested_leaf) {
        Objects.requireNonNull(nested_leaf, "nested_leaf");
        NestedLeaf nested_leafCopy_ = nested_leaf;
        return new TaggedUnion(
                Variant.NESTED_LEAF,
0L,
0L,
0L,
null,
nested_leafCopy_);
    }

    public Variant variant() {
        return this.variant;
    }

    public int tag() {
        return this.variant.tag;
    }

    public boolean isSmallBits() {
        return this.variant == Variant.SMALL_BITS;
    }

    public long small_bits() {
        if (this.variant != Variant.SMALL_BITS) {
            throw new IllegalStateException("Active variant is " + this.variant + ", not SMALL_BITS");
        }
        return this.small_bits;
    }

    public boolean isSignedWord() {
        return this.variant == Variant.SIGNED_WORD;
    }

    public long signed_word() {
        if (this.variant != Variant.SIGNED_WORD) {
            throw new IllegalStateException("Active variant is " + this.variant + ", not SIGNED_WORD");
        }
        return this.signed_word;
    }

    public boolean isWideValue() {
        return this.variant == Variant.WIDE_VALUE;
    }

    public long wide_value() {
        if (this.variant != Variant.WIDE_VALUE) {
            throw new IllegalStateException("Active variant is " + this.variant + ", not WIDE_VALUE");
        }
        return this.wide_value;
    }

    public boolean isVarNibbles() {
        return this.variant == Variant.VAR_NIBBLES;
    }

    public long[] var_nibbles() {
        if (this.variant != Variant.VAR_NIBBLES) {
            throw new IllegalStateException("Active variant is " + this.variant + ", not VAR_NIBBLES");
        }
        return Arrays.copyOf(this.var_nibbles, this.var_nibbles.length);
    }

    public boolean isNestedLeaf() {
        return this.variant == Variant.NESTED_LEAF;
    }

    public NestedLeaf nested_leaf() {
        if (this.variant != Variant.NESTED_LEAF) {
            throw new IllegalStateException("Active variant is " + this.variant + ", not NESTED_LEAF");
        }
        return this.nested_leaf;
    }

    public int serializedSize() {
        int bitLength = TAG_BIT_LENGTH;
        switch (this.variant) {
            case SMALL_BITS:
                bitLength += 5;
                break;
            case SIGNED_WORD:
                bitLength += 16;
                break;
            case WIDE_VALUE:
                bitLength += 32;
                break;
            case VAR_NIBBLES:
                bitLength += 8 + this.var_nibbles.length * 4;
                break;
            case NESTED_LEAF:
                bitLength = (bitLength + 7) & ~7;
                bitLength += NestedLeaf.SERIALIZED_SIZE * 8;
                break;
            default:
                throw new IllegalStateException("Unsupported variant: " + this.variant);
        }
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
        BitCodec.write(destination, bitOffset, TAG_BIT_LENGTH, this.variant.tag);
        bitOffset += TAG_BIT_LENGTH;
        switch (this.variant) {
            case SMALL_BITS:
                BitCodec.write(destination, bitOffset, 5, this.small_bits);
                bitOffset += 5;
                break;
            case SIGNED_WORD:
                BitCodec.write(destination, bitOffset, 16, this.signed_word);
                bitOffset += 16;
                break;
            case WIDE_VALUE:
                BitCodec.write(destination, bitOffset, 32, this.wide_value);
                bitOffset += 32;
                break;
            case VAR_NIBBLES:
                BitCodec.write(destination, bitOffset, 8, this.var_nibbles.length);
                bitOffset += 8;
                for (int i_ = 0; i_ < this.var_nibbles.length; i_++) {
                    BitCodec.write(destination, bitOffset, 4, this.var_nibbles[i_]);
                    bitOffset += 4;
                }
                break;
            case NESTED_LEAF:
                bitOffset = (bitOffset + 7) & ~7;
                byte[] nested_leafBytes_ = this.nested_leaf.serialize();
                System.arraycopy(nested_leafBytes_, 0, destination, bitOffset >>> 3, nested_leafBytes_.length);
                bitOffset += nested_leafBytes_.length * 8;
                break;
            default:
                throw new IllegalStateException("Unsupported variant: " + this.variant);
        }
        return destination;
    }

    public static TaggedUnion deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long rawTag_ = BitCodec.read(source, bitOffset, TAG_BIT_LENGTH, false);
        bitOffset += TAG_BIT_LENGTH;
        if (Long.compareUnsigned(rawTag_, 4L) > 0) {
            throw new IllegalArgumentException(
                    "Invalid union tag " + Long.toUnsignedString(rawTag_) + " for TaggedUnion (valid [0, 4])");
        }
        switch ((int) rawTag_) {
            case 0: {
                return ofSmallBits(BitCodec.read(source, bitOffset, 5, false));
            }
            case 1: {
                return ofSignedWord(BitCodec.read(source, bitOffset, 16, true));
            }
            case 2: {
                return ofWideValue(BitCodec.read(source, bitOffset, 32, false));
            }
            case 3: {
                long var_nibblesLength_ = BitCodec.read(source, bitOffset, 8, false);
                bitOffset += 8;
                if (Long.compareUnsigned(var_nibblesLength_, 4L) > 0) {
                    throw new IllegalArgumentException(
                            "var_nibbles length " + Long.toUnsignedString(var_nibblesLength_) + " exceeds capacity 4");
                }
                int var_nibblesCount_ = (int) var_nibblesLength_;
                long[] var_nibbles = new long[var_nibblesCount_];
                for (int i_ = 0; i_ < var_nibblesCount_; i_++) {
                    var_nibbles[i_] = BitCodec.read(source, bitOffset, 4, false);
                    bitOffset += 4;
                }
                return ofVarNibbles(var_nibbles);
            }
            case 4: {
                bitOffset = (bitOffset + 7) & ~7;
                int nested_leafByteOffset_ = bitOffset >>> 3;
                byte[] nested_leafSlice_ = nested_leafByteOffset_ < source.length
                        ? Arrays.copyOfRange(source, nested_leafByteOffset_, source.length)
                        : new byte[0];
                return ofNestedLeaf(NestedLeaf.deserialize(nested_leafSlice_));
            }
            default:
                throw new IllegalArgumentException("Invalid union tag " + rawTag_);
        }
    }
}
