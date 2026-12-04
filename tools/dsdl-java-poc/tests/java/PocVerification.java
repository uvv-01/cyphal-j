// Cyphal-J DSDL PoC verification harness. Author: Yuvraj Singh.
package poc;

import java.util.Arrays;

public final class PocVerification {
    private PocVerification() {}

    public static void main(String[] args) {
        verifyFixedPrimitives();
        verifyNonAligned();
        verifyFixedArrays();
        verifyVariableArrays();
        verifyNestedComposites();
        verifyTaggedUnions();
        verifyDelimitedComposites();
        verifyServiceTypes();
        verifyBooleanTypes();
        verifyImplicitZeroExtension();
        verifyFailures();
        System.out.println("Java PoC verification passed.");
    }

    private static void verifyFixedPrimitives() {
        byte[] reference = hex("052efb78563412");
        FixedPrimitives value = new FixedPrimitives(5, -1234, 0x12345678L);
        check(Arrays.equals(reference, value.serialize()), "F1 field order/byte vector");

        FixedPrimitives decoded = FixedPrimitives.deserialize(reference);
        check(decoded.unsigned_value == 5, "F1 unsigned field");
        check(decoded.signed_value == -1234, "F1 signed field");
        check(decoded.wide_value == 0x12345678L, "F1 32-bit field");

        check(Arrays.equals(hex("00 00 00 00 00 00 00"), new FixedPrimitives(0, 0, 0).serialize()), "F1 zero boundary");
        check(Arrays.equals(hex("ff 00 80 ff ff ff ff"), new FixedPrimitives(255, -32768, 0xFFFFFFFFL).serialize()), "F1 maximum/minimum boundaries");
    }

    private static void verifyNonAligned() {
        byte[] reference = hex("edbc7afc0c");
        NonAligned value = new NonAligned(5, -3, 0xABC, -12345);
        check(Arrays.equals(reference, value.serialize()), "F2 non-aligned byte vector");

        NonAligned decoded = NonAligned.deserialize(reference);
        check(decoded.mode == 5, "F2 first 3-bit field");
        check(decoded.delta == -3, "F2 signed 5-bit field");
        check(decoded.sample == 0xABC, "F2 12-bit field crossing a byte boundary");
        check(decoded.signed_sample == -12345, "F2 signed 16-bit field crossing byte boundaries");

        check(Arrays.equals(hex("0000000000"), new NonAligned(0, 0, 0, 0).serialize()), "F2 zero boundary");
        check(Arrays.equals(hex("7fffffff07"), new NonAligned(7, 15, 4095, 32767).serialize()), "F2 maximum boundaries");
        check(Arrays.equals(hex("8000000008"), new NonAligned(0, -16, 0, -32768).serialize()), "F2 minimum signed boundaries");
    }

    private static void verifyFixedArrays() {
        byte[] reference = hex("ad7a67905747e2f8f9ff0fcf8a46e2ffffff1f000000b014");
        long[] bits = new long[] {1, 0, 1, 1, 0};
        long[] smallUnsigned = new long[] {5, 2, 7};
        long[] smallSigned = new long[] {-3, 12, -16};
        long[] crossingUnsigned = new long[] {2748, 291};
        long[] signedWords = new long[] {-12345, 32767};
        long[] wideUnsigned = new long[] {305419896L, 4294967295L};
        long[] singleSigned32 = new long[] {-2147483648L};
        FixedArrays value = new FixedArrays(
                bits, smallUnsigned, smallSigned, crossingUnsigned,
                signedWords, wideUnsigned, singleSigned32, 165);

        // Mutating caller-owned input arrays must not affect already constructed value.
        bits[0] = 0;
        wideUnsigned[0] = 0;

        byte[] encoded = value.serialize();
        check(Arrays.equals(reference, encoded), "F3 representative vector matches PyDSDL");

        FixedArrays decoded = FixedArrays.deserialize(reference);
        check(Arrays.equals(new long[] {1, 0, 1, 1, 0}, decoded.bits()), "F3 uint1[5] elements");
        check(Arrays.equals(new long[] {5, 2, 7}, decoded.small_unsigned()), "F3 uint3[3] elements");
        check(Arrays.equals(new long[] {-3, 12, -16}, decoded.small_signed()), "F3 int5[3] elements");
        check(Arrays.equals(new long[] {2748, 291}, decoded.crossing_unsigned()), "F3 uint12[2] elements");
        check(Arrays.equals(new long[] {-12345, 32767}, decoded.signed_words()), "F3 int16[2] elements");
        check(Arrays.equals(new long[] {305419896L, 4294967295L}, decoded.wide_unsigned()), "F3 uint32[2] elements");
        check(Arrays.equals(new long[] {-2147483648L}, decoded.single_signed_32()), "F3 int32[1] element");
        check(decoded.trailing == 165, "F3 trailing scalar field after arrays");
        check(Arrays.equals(reference, decoded.serialize()), "F3 deserialize->serialize round-trip");

        // Mutating an array returned by an accessor must not mutate internal state or invariants.
        long[] copiedOut = decoded.small_unsigned();
        copiedOut[1] = 999L;
        check(Arrays.equals(new long[] {5, 2, 7}, decoded.small_unsigned()), "F3 accessor returns defensive copy");
        check(Arrays.equals(reference, decoded.serialize()), "F3 serialized output remains unaffected by accessor mutation");

        FixedArrays zeros = new FixedArrays(
                new long[] {0, 0, 0, 0, 0},
                new long[] {0, 0, 0},
                new long[] {0, 0, 0},
                new long[] {0, 0},
                new long[] {0, 0},
                new long[] {0, 0},
                new long[] {0},
                0);
        check(Arrays.equals(hex("000000000000000000000000000000000000000000000000"), zeros.serialize()),
                "F3 zero boundaries");

        FixedArrays max = new FixedArrays(
                new long[] {1, 1, 1, 1, 1},
                new long[] {7, 7, 7},
                new long[] {15, 15, 15},
                new long[] {4095, 4095},
                new long[] {32767, 32767},
                new long[] {4294967295L, 4294967295L},
                new long[] {2147483647L},
                255);
        check(Arrays.equals(hex("ffff7befffffffffefffefffffffffffffffffffffffef1f"), max.serialize()),
                "F3 maximum boundaries");

        FixedArrays minSigned = new FixedArrays(
                new long[] {0, 0, 0, 0, 0},
                new long[] {0, 0, 0},
                new long[] {-16, -16, -16},
                new long[] {0, 0},
                new long[] {-32768, -32768},
                new long[] {0, 0},
                new long[] {-2147483648L},
                0);
        check(Arrays.equals(hex("000084100000000010001000000000000000000000001000"), minSigned.serialize()),
                "F3 minimum signed boundaries");
    }

    private static void verifyBooleanTypes() {
        byte[] repRef = hex("db062a");
        boolean[] fixed = new boolean[] {true, false, true, true, false};
        boolean[] var = new boolean[] {true, false, true};
        BooleanTypes value = new BooleanTypes(true, 5, fixed, var, 2);

        // Caller array mutations must not leak into immutable instance.
        fixed[0] = false;
        var[0] = false;

        byte[] encoded = value.serialize();
        check(value.serializedSize() == 3, "F9 representative serializedSize");
        check(Arrays.equals(repRef, encoded), "F9 representative vector matches PyDSDL");

        BooleanTypes decoded = BooleanTypes.deserialize(repRef);
        check(decoded.flag, "F9 scalar bool");
        check(decoded.prefix == 5, "F9 prefix");
        check(Arrays.equals(new boolean[] {true, false, true, true, false}, decoded.fixed_flags()), "F9 fixed bool[5]");
        check(Arrays.equals(new boolean[] {true, false, true}, decoded.var_flags()), "F9 var bool[<=6]");
        check(decoded.suffix == 2, "F9 suffix");

        // Accessor defensive copies must not mutate internal state.
        boolean[] acc = decoded.var_flags();
        acc[0] = false;
        check(decoded.var_flags()[0], "F9 defensive copy accessor");

        // Empty, partial alternating, and full capacity boundary vectors from PyDSDL.
        BooleanTypes empty = new BooleanTypes(false, 0, new boolean[5], new boolean[0], 0);
        check(empty.serializedSize() == 3, "F9 empty serializedSize");
        check(Arrays.equals(hex("000000"), empty.serialize()), "F9 empty vector");
        check(BooleanTypes.deserialize(hex("000000")).var_flags().length == 0, "F9 empty deserialize");

        BooleanTypes partial = new BooleanTypes(
                false, 3, new boolean[] {false, true, false, true, true},
                new boolean[] {false, true, true, false}, 1);
        check(Arrays.equals(hex("a6092c"), partial.serialize()), "F9 alternating vector");
        check(Arrays.equals(new boolean[] {false, true, true, false}, BooleanTypes.deserialize(hex("a6092c")).var_flags()),
                "F9 alternating deserialize");

        BooleanTypes full = new BooleanTypes(
                true, 7,
                new boolean[] {true, true, true, true, true},
                new boolean[] {true, true, true, true, true, true},
                3);
        check(full.serializedSize() == 4, "F9 full serializedSize");
        check(Arrays.equals(hex("ff0dfe01"), full.serialize()), "F9 full vector");
        BooleanTypes fullDecoded = BooleanTypes.deserialize(hex("ff0dfe01"));
        check(fullDecoded.var_flags().length == 6 && fullDecoded.suffix == 3, "F9 full deserialize");

        // Implicit zero-extension on short input yields false for omitted bits.
        BooleanTypes shortDecoded = BooleanTypes.deserialize(new byte[0]);
        check(!shortDecoded.flag && shortDecoded.prefix == 0 && shortDecoded.var_flags().length == 0,
                "F9 implicit zero extension");
    }

    private static void verifyImplicitZeroExtension() {
        FixedPrimitives f1 = FixedPrimitives.deserialize(hex("05 2e fb 78 56 34"));
        check(f1.unsigned_value == 5, "F1 truncated input preserves earlier fields");
        check(f1.signed_value == -1234, "F1 truncated input preserves signed field");
        check(f1.wide_value == 0x00345678L, "F1 missing trailing byte is zero-extended");

        NonAligned f2 = NonAligned.deserialize(hex("ed bc 7a fc"));
        check(f2.mode == 5, "F2 truncated input preserves mode");
        check(f2.delta == -3, "F2 truncated input preserves delta");
        check(f2.sample == 0xABC, "F2 truncated input preserves sample");
        check(f2.signed_sample == 4039, "F2 missing trailing nibble is zero-extended");

        NonAligned padded = NonAligned.deserialize(hex("ed bc 7a fc fc"));
        check(padded.mode == 5 && padded.delta == -3 && padded.sample == 0xABC
                && padded.signed_sample == -12345,
                "F2 final alignment padding bits are ignored");

        FixedPrimitives empty = FixedPrimitives.deserialize(new byte[0]);
        check(empty.unsigned_value == 0 && empty.signed_value == 0 && empty.wide_value == 0,
                "empty input is an all-zero representation under implicit zero extension");

        FixedPrimitives excess = FixedPrimitives.deserialize(hex("05 2e fb 78 56 34 12 ff"));
        check(excess.wide_value == 0x12345678L, "excess trailing bytes are ignored");

        FixedArrays f3Truncated = FixedArrays.deserialize(hex("ad7a"));
        check(Arrays.equals(new long[] {1, 0, 1, 1, 0}, f3Truncated.bits()), "F3 truncated preserves uint1[5]");
        check(Arrays.equals(new long[] {5, 2, 7}, f3Truncated.small_unsigned()), "F3 truncated preserves uint3[3]");
        check(Arrays.equals(new long[] {1, 0, 0}, f3Truncated.small_signed()), "F3 truncated zero-extends partial/missing elements");
        check(Arrays.equals(new long[] {0, 0}, f3Truncated.crossing_unsigned()), "F3 truncated zero-extends later array");
        check(f3Truncated.trailing == 0, "F3 truncated zero-extends trailing scalar");

        byte[] f3Excess = hex("ad7a67905747e2f8f9ff0fcf8a46e2ffffff1f000000b014ff");
        FixedArrays f3DecodedExcess = FixedArrays.deserialize(f3Excess);
        check(f3DecodedExcess.trailing == 165, "F3 excess trailing bytes are ignored");

        VariableArrays f4Truncated = VariableArrays.deserialize(hex("05"));
        check(f4Truncated.head == 5, "F4 truncated preserves head");
        check(f4Truncated.small_signed().length == 0, "F4 truncated zero-extends empty length prefixes");
        check(f4Truncated.many_bits().length == 0, "F4 truncated zero-extends 16-bit empty length prefix");
        check(f4Truncated.tail == 0, "F4 truncated zero-extends tail");

        byte[] f4Excess = hex("1d80e009f0ea4804e059d1480400000000460024495affaa");
        VariableArrays f4DecodedExcess = VariableArrays.deserialize(f4Excess);
        check(Arrays.equals(new long[] {-16, 0, 15}, f4DecodedExcess.small_signed()), "F4 excess trailing bytes preserve payload");
        check(f4DecodedExcess.tail == 11, "F4 excess trailing bytes are ignored");

        NestedComposite f5Truncated = NestedComposite.deserialize(hex("05d3"));
        check(f5Truncated.tag == 5, "F5 truncated preserves head tag");
        check(f5Truncated.primary.level == 19 && f5Truncated.primary.delta == 6, "F5 truncated zero-extends partial nested struct");
        check(f5Truncated.middle == 0 && f5Truncated.tail == 0, "F5 truncated zero-extends middle and tail");
        check(f5Truncated.dynamic.small_signed().length == 0, "F5 truncated zero-extends nested variable arrays");

        byte[] f5Excess = hex(
                "05d3fa150bad7a67905747e2f8f9ff0fcf8a46e2ffffff1f000000b014"
                        + "1d80e009f0ea4804e059d1480400000000460024495a03aabb");
        NestedComposite f5DecodedExcess = NestedComposite.deserialize(f5Excess);
        check(f5DecodedExcess.tail == 3, "F5 excess trailing bytes are ignored");

        TaggedUnion f6Truncated = TaggedUnion.deserialize(hex("04d3"));
        check(f6Truncated.isNestedLeaf(), "F6 truncated preserves selected variant");
        check(f6Truncated.nested_leaf().level == 19 && f6Truncated.nested_leaf().delta == 6,
                "F6 truncated zero-extends selected nested alternative");

        TaggedUnion f6Excess = TaggedUnion.deserialize(hex("001faabbcc"));
        check(f6Excess.isSmallBits() && f6Excess.small_bits() == 31, "F6 excess trailing bytes are ignored");

        // F7 top-level delimited truncation & excess trailing bytes:
        DelimitedPayload f7TopTrunc = DelimitedPayload.deserialize(hex("12"));
        check(f7TopTrunc.code == 18 && f7TopTrunc.samples().length == 0, "F7 top-level truncated zero-extends");

        DelimitedPayload f7TopExcess = DelimitedPayload.deserialize(hex("12015634deadbeef"));
        check(f7TopExcess.code == 18 && Arrays.equals(new long[] {13398}, f7TopExcess.samples()),
                "F7 top-level excess trailing bytes are ignored");

        // F7 nested delimited short delimiter (bounded decoding stops at delimiter length before parent tail):
        DelimitedHolder f7ShortDelim = DelimitedHolder.deserialize(hex("05010000001209"));
        check(f7ShortDelim.head == 5 && f7ShortDelim.payload.code == 18
                && f7ShortDelim.payload.samples().length == 0 && f7ShortDelim.tail == 9,
                "F7 nested short delimiter=1 zero-extends inner payload without corrupting parent tail");

        DelimitedHolder f7ZeroDelim = DelimitedHolder.deserialize(hex("050000000009"));
        check(f7ZeroDelim.head == 5 && f7ZeroDelim.payload.code == 0
                && f7ZeroDelim.payload.samples().length == 0 && f7ZeroDelim.tail == 9,
                "F7 nested zero delimiter=0 zero-extends inner payload");

        // F7 nested extra bytes inside delimiter header (extent compatibility) + excess after outer struct:
        DelimitedHolder f7ExtraInDelim = DelimitedHolder.deserialize(hex("050600000012015634aabb09ccdd"));
        check(f7ExtraInDelim.head == 5 && f7ExtraInDelim.payload.code == 18
                && Arrays.equals(new long[] {13398}, f7ExtraInDelim.payload.samples())
                && f7ExtraInDelim.tail == 9,
                "F7 extra bytes inside delimiter header are skipped before reading parent tail");

        // F8 service request/response truncation & excess trailing bytes:
        ServiceEchoRequest f8ReqTrunc = ServiceEchoRequest.deserialize(hex("15d3"));
        check(f8ReqTrunc.command == 21 && f8ReqTrunc.item.level == 19
                && f8ReqTrunc.item.delta == 6 && f8ReqTrunc.arguments().length == 0,
                "F8 request truncated zero-extends nested leaf and var array length");

        ServiceEchoResponse f8ResTrunc = ServiceEchoResponse.deserialize(hex("c887"));
        check(f8ResTrunc.status == 200 && f8ResTrunc.echoed.level == 7
                && f8ResTrunc.echoed.delta == 4 && f8ResTrunc.data().length == 0,
                "F8 response truncated zero-extends nested leaf and var array length");

        ServiceEchoRequest f8ReqExcess = ServiceEchoRequest.deserialize(hex("15d3fa1502bc3a12ff99"));
        check(Arrays.equals(new long[] {2748, 291}, f8ReqExcess.arguments()), "F8 request excess bytes ignored");

        ServiceEchoResponse f8ResExcess = ServiceEchoResponse.deserialize(hex("c8870c31030a141eff99"));
        check(Arrays.equals(new long[] {10, 20, 30}, f8ResExcess.data()), "F8 response excess bytes ignored");
    }

    private static void verifyServiceTypes() {
        check(ServiceEchoRequest.MIN_SERIALIZED_SIZE == 5, "F8 request min serialized size");
        check(ServiceEchoRequest.MAX_SERIALIZED_SIZE == 8, "F8 request max serialized size");
        check(ServiceEchoResponse.EXTENT_BYTES == 24, "F8 response extent bytes");
        check(ServiceEchoResponse.MIN_SERIALIZED_SIZE == 5, "F8 response min serialized size");
        check(ServiceEchoResponse.MAX_SERIALIZED_SIZE == 9, "F8 response max serialized size");

        NestedLeaf reqLeaf = new NestedLeaf(19, -42, new long[] {5, 2});
        ServiceEchoRequest request = new ServiceEchoRequest(21, reqLeaf, new long[] {2748, 291});
        check(request.serializedSize() == 8, "F8 request serializedSize()");
        byte[] reqBytes = request.serialize();
        check(Arrays.equals(hex("15d3fa1502bc3a12"), reqBytes), "F8 request reference vector");
        ServiceEchoRequest reqDecoded = ServiceEchoRequest.deserialize(reqBytes);
        check(reqDecoded.command == 21 && reqDecoded.item.delta == -42, "F8 request decode scalars & nested");
        check(Arrays.equals(new long[] {2748, 291}, reqDecoded.arguments()), "F8 request decode arguments");

        NestedLeaf resLeaf = new NestedLeaf(7, 100, new long[] {1, 6});
        ServiceEchoResponse response = new ServiceEchoResponse(200, resLeaf, new long[] {10, 20, 30});
        check(response.serializedSize() == 8, "F8 response serializedSize()");
        byte[] resBytes = response.serialize();
        check(Arrays.equals(hex("c8870c31030a141e"), resBytes), "F8 response reference vector");
        ServiceEchoResponse resDecoded = ServiceEchoResponse.deserialize(resBytes);
        check(resDecoded.status == 200 && resDecoded.echoed.delta == 100, "F8 response decode scalars & nested");
        check(Arrays.equals(new long[] {10, 20, 30}, resDecoded.data()), "F8 response decode data");
    }

    private static void verifyDelimitedComposites() {
        check(DelimitedPayload.EXTENT_BYTES == 16, "F7 DelimitedPayload extent bytes");
        check(DelimitedPayload.MIN_SERIALIZED_SIZE == 2, "F7 DelimitedPayload min serialized size");
        check(DelimitedPayload.MAX_SERIALIZED_SIZE == 6, "F7 DelimitedPayload max serialized size");
        check(DelimitedHolder.MIN_SERIALIZED_SIZE == 6, "F7 DelimitedHolder min serialized size");
        check(DelimitedHolder.MAX_SERIALIZED_SIZE == 22, "F7 DelimitedHolder max serialized size");

        // Top-level serialization emits NO 32-bit delimiter header:
        DelimitedPayload normalPayload = new DelimitedPayload(18, new long[] {13398});
        byte[] topNormal = normalPayload.serialize();
        check(normalPayload.serializedSize() == 4 && Arrays.equals(hex("12015634"), topNormal),
                "F7 top-level delimited payload omits delimiter header");
        DelimitedPayload topNormalDecoded = DelimitedPayload.deserialize(topNormal);
        check(topNormalDecoded.code == 18 && Arrays.equals(new long[] {13398}, topNormalDecoded.samples()),
                "F7 top-level normal round-trip");

        DelimitedPayload maxPayload = new DelimitedPayload(255, new long[] {1, 65535});
        byte[] topMax = maxPayload.serialize();
        check(maxPayload.serializedSize() == 6 && Arrays.equals(hex("ff020100ffff"), topMax),
                "F7 top-level max payload reference vector");

        // Nested serialization emits 32-bit unsigned delimiter header:
        DelimitedHolder holderNormal = new DelimitedHolder(5, normalPayload, 9);
        byte[] nestedNormal = holderNormal.serialize();
        check(holderNormal.serializedSize() == 10 && Arrays.equals(hex("05040000001201563409"), nestedNormal),
                "F7 nested delimited includes 32-bit delimiter header");
        DelimitedHolder nestedNormalDecoded = DelimitedHolder.deserialize(nestedNormal);
        check(nestedNormalDecoded.head == 5 && nestedNormalDecoded.payload.code == 18
                && Arrays.equals(new long[] {13398}, nestedNormalDecoded.payload.samples())
                && nestedNormalDecoded.tail == 9,
                "F7 nested normal round-trip");

        DelimitedHolder holderMax = new DelimitedHolder(7, maxPayload, 15);
        byte[] nestedMax = holderMax.serialize();
        check(holderMax.serializedSize() == 12 && Arrays.equals(hex("0706000000ff020100ffff0f"), nestedMax),
                "F7 nested max payload reference vector");
    }

    private static void verifyTaggedUnions() {
        check(TaggedUnion.TAG_BIT_LENGTH == 8, "F6 union tag bit length");
        check(TaggedUnion.MIN_SERIALIZED_SIZE == 2, "F6 union min serialized size");
        check(TaggedUnion.MAX_SERIALIZED_SIZE == 5, "F6 union max serialized size");

        TaggedUnion smallMin = TaggedUnion.ofSmallBits(0);
        check(smallMin.serializedSize() == 2, "F6 small_bits serializedSize()");
        check(Arrays.equals(hex("0000"), smallMin.serialize()), "F6 small_bits min vector");

        TaggedUnion smallMax = TaggedUnion.ofSmallBits(31);
        check(smallMax.tag() == 0 && smallMax.variant() == TaggedUnion.Variant.SMALL_BITS, "F6 variant tag 0");
        check(smallMax.isSmallBits() && !smallMax.isSignedWord() && !smallMax.isWideValue(), "F6 variant predicates");
        check(Arrays.equals(hex("001f"), smallMax.serialize()), "F6 small_bits max vector");
        check(TaggedUnion.deserialize(hex("001f")).small_bits() == 31, "F6 small_bits decode");

        TaggedUnion wordMin = TaggedUnion.ofSignedWord(-32768);
        check(wordMin.serializedSize() == 3 && Arrays.equals(hex("010080"), wordMin.serialize()), "F6 int16 min vector");
        check(TaggedUnion.deserialize(hex("010080")).signed_word() == -32768, "F6 int16 min decode");

        TaggedUnion wordMax = TaggedUnion.ofSignedWord(32767);
        check(Arrays.equals(hex("01ff7f"), wordMax.serialize()), "F6 int16 max vector");
        check(TaggedUnion.deserialize(hex("01ff7f")).signed_word() == 32767, "F6 int16 max decode");

        TaggedUnion wideMax = TaggedUnion.ofWideValue(4294967295L);
        check(wideMax.serializedSize() == 5 && Arrays.equals(hex("02ffffffff"), wideMax.serialize()), "F6 uint32 max vector");
        check(TaggedUnion.deserialize(hex("02ffffffff")).wide_value() == 4294967295L, "F6 uint32 max decode");

        TaggedUnion emptyArray = TaggedUnion.ofVarNibbles(new long[0]);
        check(emptyArray.serializedSize() == 2 && Arrays.equals(hex("0300"), emptyArray.serialize()), "F6 empty var array vector");

        long[] inputNibbles = new long[] {5, 10, 15};
        TaggedUnion varNibbles = TaggedUnion.ofVarNibbles(inputNibbles);
        inputNibbles[0] = 0;
        check(varNibbles.var_nibbles()[0] == 5, "F6 defensive copy on input array");
        long[] copyOut = varNibbles.var_nibbles();
        copyOut[1] = 0;
        check(varNibbles.var_nibbles()[1] == 10, "F6 defensive copy on accessor array");
        check(varNibbles.serializedSize() == 4 && Arrays.equals(hex("0303a50f"), varNibbles.serialize()), "F6 var_nibbles vector");
        check(Arrays.equals(new long[] {5, 10, 15}, TaggedUnion.deserialize(hex("0303a50f")).var_nibbles()), "F6 var_nibbles decode");

        TaggedUnion nested = TaggedUnion.ofNestedLeaf(new NestedLeaf(19, -42, new long[] {5, 2}));
        check(nested.serializedSize() == 4 && Arrays.equals(hex("04d3fa15"), nested.serialize()), "F6 nested_leaf vector");
        TaggedUnion nestedDecoded = TaggedUnion.deserialize(hex("04d3fa15"));
        check(nestedDecoded.isNestedLeaf() && nestedDecoded.nested_leaf().delta == -42, "F6 nested_leaf decode");
    }

    private static void verifyNestedComposites() {
        check(NestedLeaf.SERIALIZED_SIZE == 3, "F5 NestedLeaf fixed serialized size");
        check(NestedComposite.MIN_SERIALIZED_SIZE == 37, "F5 NestedComposite min serialized size");
        check(NestedComposite.MAX_SERIALIZED_SIZE == 88, "F5 NestedComposite max serialized size");

        NestedLeaf leaf = new NestedLeaf(19, -42, new long[] {5, 2});
        byte[] leafBytes = leaf.serialize();
        check(Arrays.equals(hex("d3fa15"), leafBytes), "F5 NestedLeaf reference vector");
        NestedLeaf leafDecoded = NestedLeaf.deserialize(leafBytes);
        check(leafDecoded.level == 19 && leafDecoded.delta == -42, "F5 NestedLeaf round-trip scalars");
        check(Arrays.equals(new long[] {5, 2}, leafDecoded.samples()), "F5 NestedLeaf round-trip array");

        FixedArrays fixedArrays = FixedArrays.deserialize(hex("ad7a67905747e2f8f9ff0fcf8a46e2ffffff1f000000b014"));
        VariableArrays varArrays = VariableArrays.deserialize(hex("1d80e009f0ea4804e059d1480400000000460024495a"));
        NestedComposite nested = new NestedComposite(5, leaf, 11, fixedArrays, varArrays, 3);
        check(nested.serializedSize() == 52, "F5 NestedComposite serializedSize()");

        byte[] expected = hex(
                "05d3fa150bad7a67905747e2f8f9ff0fcf8a46e2ffffff1f000000b014"
                        + "1d80e009f0ea4804e059d1480400000000460024495a03");
        byte[] actual = nested.serialize();
        check(Arrays.equals(expected, actual), "F5 NestedComposite reference vector");

        NestedComposite decoded = NestedComposite.deserialize(actual);
        check(decoded.tag == 5, "F5 decoded tag");
        check(decoded.primary.level == 19 && decoded.primary.delta == -42, "F5 decoded primary leaf");
        check(Arrays.equals(new long[] {5, 2}, decoded.primary.samples()), "F5 decoded primary array");
        check(decoded.middle == 11, "F5 decoded middle");
        check(Arrays.equals(fixedArrays.crossing_unsigned(), decoded.arrays.crossing_unsigned()), "F5 decoded fixed arrays");
        check(Arrays.equals(varArrays.many_bits(), decoded.dynamic.many_bits()), "F5 decoded dynamic arrays");
        check(decoded.tail == 3, "F5 decoded tail");
    }

    private static void verifyVariableArrays() {
        check(VariableArrays.MIN_SERIALIZED_SIZE == 7, "F4 minimum serialized size");
        check(VariableArrays.MAX_SERIALIZED_SIZE == 58, "F4 maximum serialized size");

        VariableArrays empty = new VariableArrays(
                0, new long[0], new long[0], new long[0], new long[0], new long[0], 0);
        check(empty.serializedSize() == 7, "F4 empty serializedSize()");
        byte[] emptyBytes = empty.serialize();
        check(Arrays.equals(hex("00000000000000"), emptyBytes), "F4 empty reference vector");
        VariableArrays emptyDecoded = VariableArrays.deserialize(emptyBytes);
        check(emptyDecoded.head == 0 && emptyDecoded.tail == 0, "F4 empty scalars");
        check(emptyDecoded.small_signed().length == 0 && emptyDecoded.many_bits().length == 0, "F4 empty arrays");

        long[] inputSmallSigned = new long[] {-16, 0, 15};
        long[] inputCrossing = new long[] {2748, 291};
        long[] inputWide = new long[] {305419896L};
        long[] inputSigned32 = new long[] {-2147483648L};
        long[] inputManyBits = new long[] {1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0};

        VariableArrays partial = new VariableArrays(
                5, inputSmallSigned, inputCrossing, inputWide, inputSigned32, inputManyBits, 11);
        inputSmallSigned[0] = 9;
        long[] exposedSmall = partial.small_signed();
        check(exposedSmall[0] == -16, "F4 defensive copy isolates constructor array");
        exposedSmall[1] = 12;
        check(partial.small_signed()[1] == 0, "F4 defensive copy isolates accessor array");

        check(partial.serializedSize() == 22, "F4 partial serializedSize()");
        byte[] partialBytes = partial.serialize();
        byte[] partialExpected = hex("1d80e009f0ea4804e059d1480400000000460024495a");
        check(Arrays.equals(partialExpected, partialBytes), "F4 partial reference vector");

        VariableArrays partialDecoded = VariableArrays.deserialize(partialExpected);
        check(partialDecoded.head == 5, "F4 partial decoded head");
        check(Arrays.equals(new long[] {-16, 0, 15}, partialDecoded.small_signed()), "F4 partial small_signed");
        check(Arrays.equals(new long[] {2748, 291}, partialDecoded.crossing_unsigned()), "F4 partial crossing_unsigned");
        check(Arrays.equals(new long[] {305419896L}, partialDecoded.wide_unsigned()), "F4 partial wide_unsigned");
        check(Arrays.equals(new long[] {-2147483648L}, partialDecoded.single_signed_32()), "F4 partial single_signed_32");
        check(Arrays.equals(inputManyBits, partialDecoded.many_bits()), "F4 partial many_bits");
        check(partialDecoded.tail == 11, "F4 partial decoded tail");

        long[] fullManyBits = new long[256];
        for (int i = 0; i < fullManyBits.length; i++) {
            fullManyBits[i] = (i % 2 == 0) ? 1L : 0L;
        }
        VariableArrays full = new VariableArrays(
                7,
                new long[] {-16, -1, 7, 15},
                new long[] {4095, 0, 1365},
                new long[] {0L, 4294967295L},
                new long[] {2147483647L},
                fullManyBits,
                15);
        check(full.serializedSize() == 58, "F4 full serializedSize()");
        byte[] fullExpected = hex(
                "2780ffbc81ff0780aa1200000000f8ffffff0ff8ffffff0308a8"
                        + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa7a");
        byte[] fullBytes = full.serialize();
        check(Arrays.equals(fullExpected, fullBytes), "F4 full reference vector");
        VariableArrays fullDecoded = VariableArrays.deserialize(fullExpected);
        check(Arrays.equals(new long[] {0L, 4294967295L}, fullDecoded.wide_unsigned()), "F4 full uint32 bounds");
        check(Arrays.equals(fullManyBits, fullDecoded.many_bits()), "F4 full 256-bit variable array");
        check(fullDecoded.tail == 15, "F4 full decoded tail");
    }

    private static void verifyFailures() {
        expectIllegalArgument(() -> new FixedPrimitives(256, 0, 0), "F1 invalid unsigned value");
        expectIllegalArgument(() -> new FixedPrimitives(0, -32769, 0), "F1 invalid signed value");
        expectIllegalArgument(() -> new FixedPrimitives(0, 0, 0x1_0000_0000L), "F1 invalid 32-bit unsigned value");
        expectIllegalArgument(() -> new NonAligned(8, 0, 0, 0), "F2 invalid 3-bit value");
        expectIllegalArgument(() -> new NonAligned(0, -17, 0, 0), "F2 invalid 5-bit signed value");
        expectIllegalArgument(() -> new NonAligned(0, 16, 0, 0), "F2 upper 5-bit signed bound");
        expectIllegalArgument(() -> new NonAligned(0, 0, 4096, 0), "F2 invalid 12-bit value");
        expectIllegalArgument(() -> new NonAligned(0, 0, 0, 32768), "F2 invalid 16-bit signed value");

        byte[] tooSmall = new byte[FixedPrimitives.SERIALIZED_SIZE - 1];
        expectIllegalArgument(() -> new FixedPrimitives(0, 0, 0).serialize(tooSmall), "insufficient output capacity");

        byte[] larger = new byte[FixedPrimitives.SERIALIZED_SIZE + 1];
        Arrays.fill(larger, (byte) 0x55);
        new FixedPrimitives(1, 2, 3).serialize(larger);
        check(larger[larger.length - 1] == (byte) 0x55, "serialization leaves output beyond the encoded value alone");

        // F3 array length, null, and element-range validations.
        expectNullPointer(() -> new FixedArrays(
                null, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0), "F3 null array");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0), "F3 short array");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0), "F3 long array");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 2, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0), "F3 uint1 element above max");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, -17, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0), "F3 int5 element below min");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0x1_0000_0000L}, new long[] {0}, 0), "F3 uint32 element above max");
        expectIllegalArgument(() -> new FixedArrays(
                new long[] {0, 0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {-2147483649L}, 0), "F3 int32 element below min");

        FixedArrays validForSize = new FixedArrays(
                new long[] {0, 0, 0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0, 0}, new long[] {0, 0},
                new long[] {0, 0}, new long[] {0, 0}, new long[] {0}, 0);
        byte[] f3TooSmall = new byte[FixedArrays.SERIALIZED_SIZE - 1];
        expectIllegalArgument(() -> validForSize.serialize(f3TooSmall), "F3 insufficient output capacity");

        byte[] f3Larger = new byte[FixedArrays.SERIALIZED_SIZE + 1];
        Arrays.fill(f3Larger, (byte) 0x5A);
        validForSize.serialize(f3Larger);
        check(f3Larger[f3Larger.length - 1] == (byte) 0x5A, "F3 serialization leaves trailing output alone");

        // F4 null array, length > capacity, element-range, encoded length, and output buffer validations.
        expectNullPointer(() -> new VariableArrays(
                0, null, new long[0], new long[0], new long[0], new long[0], 0), "F4 null array");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[] {0, 0, 0, 0, 0}, new long[0], new long[0], new long[0], new long[0], 0),
                "F4 array exceeds capacity");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[] {-17}, new long[0], new long[0], new long[0], new long[0], 0),
                "F4 int5 element below min");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[] {16}, new long[0], new long[0], new long[0], new long[0], 0),
                "F4 int5 element above max");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[0], new long[0], new long[] {0x1_0000_0000L}, new long[0], new long[0], 0),
                "F4 uint32 element above max");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[0], new long[0], new long[0], new long[] {-2147483649L}, new long[0], 0),
                "F4 int32 element below min");
        expectIllegalArgument(() -> new VariableArrays(
                0, new long[0], new long[0], new long[0], new long[0], new long[] {2}, 0),
                "F4 uint1 element above max");
        expectIllegalArgument(() -> VariableArrays.deserialize(hex("2d000000000000")),
                "F4 encoded length exceeds capacity");

        VariableArrays validF4 = new VariableArrays(
                5, new long[] {-16, 0, 15}, new long[] {2748}, new long[0], new long[0], new long[] {1, 0, 1}, 11);
        byte[] f4TooSmall = new byte[validF4.serializedSize() - 1];
        expectIllegalArgument(() -> validF4.serialize(f4TooSmall), "F4 insufficient output capacity");

        byte[] f4Larger = new byte[validF4.serializedSize() + 1];
        Arrays.fill(f4Larger, (byte) 0x5A);
        validF4.serialize(f4Larger);
        check(f4Larger[f4Larger.length - 1] == (byte) 0x5A, "F4 serialization leaves trailing output alone");

        // F5 null nested composite validation and output capacity checks.
        NestedLeaf validLeaf = new NestedLeaf(0, 0, new long[] {0, 0});
        FixedArrays validFixed = FixedArrays.deserialize(new byte[FixedArrays.SERIALIZED_SIZE]);
        VariableArrays validVar = VariableArrays.deserialize(new byte[VariableArrays.MIN_SERIALIZED_SIZE]);
        expectNullPointer(() -> new NestedComposite(0, null, 0, validFixed, validVar, 0), "F5 null primary");
        expectNullPointer(() -> new NestedComposite(0, validLeaf, 0, null, validVar, 0), "F5 null arrays");
        expectNullPointer(() -> new NestedComposite(0, validLeaf, 0, validFixed, null, 0), "F5 null dynamic");
        NestedComposite validF5 = new NestedComposite(1, validLeaf, 2, validFixed, validVar, 3);
        byte[] f5TooSmall = new byte[validF5.serializedSize() - 1];
        expectIllegalArgument(() -> validF5.serialize(f5TooSmall), "F5 insufficient output capacity");

        // F6 union validation: unselected alternatives, bounds, invalid tags, and insufficient buffer.
        TaggedUnion activeSmall = TaggedUnion.ofSmallBits(7);
        expectIllegalState(() -> activeSmall.signed_word(), "F6 reading unselected signed_word");
        expectIllegalState(() -> activeSmall.wide_value(), "F6 reading unselected wide_value");
        expectIllegalState(() -> activeSmall.var_nibbles(), "F6 reading unselected var_nibbles");
        expectIllegalState(() -> activeSmall.nested_leaf(), "F6 reading unselected nested_leaf");
        expectIllegalArgument(() -> TaggedUnion.ofSmallBits(32), "F6 small_bits above max");
        expectIllegalArgument(() -> TaggedUnion.ofSignedWord(-32769), "F6 signed_word below min");
        expectNullPointer(() -> TaggedUnion.ofVarNibbles(null), "F6 null array alternative");
        expectNullPointer(() -> TaggedUnion.ofNestedLeaf(null), "F6 null nested alternative");
        expectIllegalArgument(() -> TaggedUnion.deserialize(hex("050000")), "F6 invalid union tag 5");
        expectIllegalArgument(() -> TaggedUnion.deserialize(hex("ff0000")), "F6 invalid union tag 255");
        expectIllegalArgument(() -> activeSmall.serialize(new byte[1]), "F6 insufficient output capacity");

        // F7 null delimited field, malformed delimiter lengths exceeding remaining payload, and insufficient buffer.
        expectNullPointer(() -> new DelimitedHolder(0, null, 0), "F7 null delimited field");
        expectIllegalArgument(() -> DelimitedHolder.deserialize(hex("0502")), "F7 truncated delimiter header with non-zero count");
        expectIllegalArgument(() -> DelimitedHolder.deserialize(hex("05100000001201")), "F7 delimiter length exceeds remaining bytes");
        expectIllegalArgument(() -> DelimitedHolder.deserialize(hex("05ffffffff1201")), "F7 0xFFFFFFFF delimiter overflows bounds");
        DelimitedHolder validF7 = new DelimitedHolder(0, new DelimitedPayload(1, new long[0]), 0);
        expectIllegalArgument(() -> validF7.serialize(new byte[validF7.serializedSize() - 1]), "F7 insufficient output capacity");

        // F8 service request/response validations.
        expectNullPointer(() -> new ServiceEchoRequest(0, null, new long[0]), "F8 null request nested item");
        expectNullPointer(() -> new ServiceEchoResponse(0, null, new long[0]), "F8 null response nested echoed");
        expectIllegalArgument(() -> new ServiceEchoRequest(32, validLeaf, new long[0]), "F8 command out of range");
        expectIllegalArgument(() -> new ServiceEchoResponse(0, validLeaf, new long[] {1, 2, 3, 4, 5}),
                "F8 response array exceeds capacity");
        expectIllegalArgument(() -> ServiceEchoRequest.deserialize(hex("15d3fa150300")),
                "F8 request encoded length exceeds capacity");
        expectIllegalArgument(() -> ServiceEchoResponse.deserialize(hex("c8870c310500")),
                "F8 response encoded length exceeds capacity");

        // F9 boolean array null, length, invalid wire length, and output buffer bounds.
        boolean[] okFixed = new boolean[5];
        boolean[] okVar = new boolean[0];
        expectNullPointer(() -> new BooleanTypes(false, 0, null, okVar, 0), "F9 null fixed bool array");
        expectNullPointer(() -> new BooleanTypes(false, 0, okFixed, null, 0), "F9 null var bool array");
        expectIllegalArgument(() -> new BooleanTypes(false, 0, new boolean[4], okVar, 0), "F9 wrong fixed length");
        expectIllegalArgument(() -> new BooleanTypes(false, 0, okFixed, new boolean[7], 0), "F9 var exceeds capacity");
        expectIllegalArgument(() -> BooleanTypes.deserialize(hex("5b0e00")), "F9 wire length 7 exceeds capacity 6");
        BooleanTypes validF9 = new BooleanTypes(false, 0, okFixed, okVar, 0);
        expectIllegalArgument(() -> validF9.serialize(new byte[2]), "F9 insufficient output buffer");
    }

    private static byte[] hex(String value) {
        String compact = value.replace(" ", "");
        byte[] result = new byte[compact.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(compact.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    private static void expectIllegalArgument(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError(label + " should fail");
        } catch (IllegalArgumentException expected) {
            // Expected validation failure.
        }
    }

    private static void expectNullPointer(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError(label + " should fail");
        } catch (NullPointerException expected) {
            // Expected validation failure.
        }
    }

    private static void expectIllegalState(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError(label + " should fail");
        } catch (IllegalStateException expected) {
            // Expected validation failure.
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
