// Generated from ServiceEcho.1.0.dsdl by the Cyphal-J DSDL Java PoC.
// Project author: Yuvraj Singh. Do not edit this generated file.
package poc;

import java.util.Arrays;
import java.util.Objects;

public final class ServiceEchoRequest {
    public static final int MIN_SERIALIZED_SIZE = 5;
    public static final int MAX_SERIALIZED_SIZE = 8;
    public final long command;
    public final NestedLeaf item;
    private final long[] arguments;

    public ServiceEchoRequest(long command, NestedLeaf item, long[] arguments) {
        if (command < 0L || command > 31L) {
            throw new IllegalArgumentException("command is outside [0, 31]");
        }
        this.command = command;
        Objects.requireNonNull(item, "item");
        this.item = item;
        Objects.requireNonNull(arguments, "arguments");
        if (arguments.length > 2) {
            throw new IllegalArgumentException("arguments length " + arguments.length + " exceeds capacity 2");
        }
        long[] argumentsCopy_ = Arrays.copyOf(arguments, arguments.length);
        for (int i_ = 0; i_ < argumentsCopy_.length; i_++) {
            long element_ = argumentsCopy_[i_];
            if (element_ < 0L || element_ > 4095L) {
                throw new IllegalArgumentException("arguments[" + i_ + "] is outside [0, 4095]");
            }
        }
        this.arguments = argumentsCopy_;
    }

    public long[] arguments() {
        return Arrays.copyOf(this.arguments, this.arguments.length);
    }

    public int serializedSize() {
        int bitLength = 0;
        bitLength += 5;
        bitLength = (bitLength + 7) & ~7;
        bitLength += NestedLeaf.SERIALIZED_SIZE * 8;
        bitLength += 8 + this.arguments.length * 12;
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
        BitCodec.write(destination, bitOffset, 5, this.command);
        bitOffset += 5;
        bitOffset = (bitOffset + 7) & ~7;
        byte[] itemBytes_ = this.item.serialize();
        System.arraycopy(itemBytes_, 0, destination, bitOffset >>> 3, itemBytes_.length);
        bitOffset += itemBytes_.length * 8;
        BitCodec.write(destination, bitOffset, 8, this.arguments.length);
        bitOffset += 8;
        for (int i_ = 0; i_ < this.arguments.length; i_++) {
            BitCodec.write(destination, bitOffset, 12, this.arguments[i_]);
            bitOffset += 12;
        }
        return destination;
    }

    public static ServiceEchoRequest deserialize(byte[] source) {
        Objects.requireNonNull(source, "source");
        int bitOffset = 0;
        long command = BitCodec.read(source, bitOffset, 5, false);
        bitOffset += 5;
        bitOffset = (bitOffset + 7) & ~7;
        int itemByteOffset_ = bitOffset >>> 3;
        byte[] itemSlice_ = itemByteOffset_ < source.length
                ? Arrays.copyOfRange(source, itemByteOffset_, source.length)
                : new byte[0];
        NestedLeaf item = NestedLeaf.deserialize(itemSlice_);
        bitOffset += NestedLeaf.SERIALIZED_SIZE * 8;
        long argumentsLength_ = BitCodec.read(source, bitOffset, 8, false);
        bitOffset += 8;
        if (Long.compareUnsigned(argumentsLength_, 2L) > 0) {
            throw new IllegalArgumentException("arguments length " + Long.toUnsignedString(argumentsLength_) + " exceeds capacity 2");
        }
        int argumentsCount_ = (int) argumentsLength_;
        long[] arguments = new long[argumentsCount_];
        for (int i_ = 0; i_ < argumentsCount_; i_++) {
            arguments[i_] = BitCodec.read(source, bitOffset, 12, false);
            bitOffset += 12;
        }
        return new ServiceEchoRequest(command, item, arguments);
    }
}
