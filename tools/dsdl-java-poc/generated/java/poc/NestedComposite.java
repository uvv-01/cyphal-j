// Generated from NestedComposite.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class NestedComposite {
    public static final int MIN_SERIALIZED_SIZE = 37;
    public static final int MAX_SERIALIZED_SIZE = 88;
    public final long tag;
    public final NestedLeaf primary;
    public final long middle;
    public final FixedArrays arrays;
    public final VariableArrays dynamic;
    public final long tail;

    public NestedComposite(long tag, NestedLeaf primary, long middle, FixedArrays arrays, VariableArrays dynamic, long tail) {
        if (tag < 0L || tag > 7L) {
            throw new IllegalArgumentException("tag is outside [0, 7]");
        }
        this.tag = tag;
        Objects.requireNonNull(primary, "primary");
        this.primary = primary;
        if (middle < 0L || middle > 15L) {
            throw new IllegalArgumentException("middle is outside [0, 15]");
        }
        this.middle = middle;
        Objects.requireNonNull(arrays, "arrays");
        this.arrays = arrays;
        Objects.requireNonNull(dynamic, "dynamic");
        this.dynamic = dynamic;
        if (tail < 0L || tail > 3L) {
            throw new IllegalArgumentException("tail is outside [0, 3]");
        }
        this.tail = tail;
    }

    public int serializedSize() {
        int bitLength = 0;
        bitLength += 3;
        bitLength = (bitLength + 7) & ~7;
        bitLength += NestedLeaf.SERIALIZED_SIZE * 8;
        bitLength += 4;
        bitLength = (bitLength + 7) & ~7;
        bitLength += FixedArrays.SERIALIZED_SIZE * 8;
        bitLength = (bitLength + 7) & ~7;
        bitLength += this.dynamic.serializedSize() * 8;
        bitLength += 2;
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
        BitCodec.write(destination, bitOffset, 3, this.tag);
        bitOffset += 3;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] primaryBytes_ = this.primary.serialize();
        System.arraycopy(primaryBytes_, 0, destination, bitOffset >>> 3, primaryBytes_.length);
        bitOffset += primaryBytes_.length * 8;
        BitCodec.write(destination, bitOffset, 4, this.middle);
        bitOffset += 4;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] arraysBytes_ = this.arrays.serialize();
        System.arraycopy(arraysBytes_, 0, destination, bitOffset >>> 3, arraysBytes_.length);
        bitOffset += arraysBytes_.length * 8;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] dynamicBytes_ = this.dynamic.serialize();
        System.arraycopy(dynamicBytes_, 0, destination, bitOffset >>> 3, dynamicBytes_.length);
        bitOffset += dynamicBytes_.length * 8;
        BitCodec.write(destination, bitOffset, 2, this.tail);
        bitOffset += 2;
        return destination;
    }

    public static NestedComposite deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long tag = BitCodec.read(source, bitOffset, 3, false);
        bitOffset += 3;
        bitOffset = (bitOffset + 7) & ~7;
        int primaryByteOffset_ = bitOffset >>> 3;
        byte[] primarySlice_ = primaryByteOffset_ < source.length
                ? Arrays.copyOfRange(source, primaryByteOffset_, source.length)
                : new byte[0];
        NestedLeaf primary = NestedLeaf.deserialize(primarySlice_);
        bitOffset += NestedLeaf.SERIALIZED_SIZE * 8;
        long middle = BitCodec.read(source, bitOffset, 4, false);
        bitOffset += 4;
        bitOffset = (bitOffset + 7) & ~7;
        int arraysByteOffset_ = bitOffset >>> 3;
        byte[] arraysSlice_ = arraysByteOffset_ < source.length
                ? Arrays.copyOfRange(source, arraysByteOffset_, source.length)
                : new byte[0];
        FixedArrays arrays = FixedArrays.deserialize(arraysSlice_);
        bitOffset += FixedArrays.SERIALIZED_SIZE * 8;
        bitOffset = (bitOffset + 7) & ~7;
        int dynamicByteOffset_ = bitOffset >>> 3;
        byte[] dynamicSlice_ = dynamicByteOffset_ < source.length
                ? Arrays.copyOfRange(source, dynamicByteOffset_, source.length)
                : new byte[0];
        VariableArrays dynamic = VariableArrays.deserialize(dynamicSlice_);
        bitOffset += dynamic.serializedSize() * 8;
        long tail = BitCodec.read(source, bitOffset, 2, false);
        bitOffset += 2;
        return new NestedComposite(tag, primary, middle, arrays, dynamic, tail);
    }
}
