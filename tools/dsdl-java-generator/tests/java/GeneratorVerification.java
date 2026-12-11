package gen;

import java.util.Arrays;

public final class GeneratorVerification {
    private GeneratorVerification() {}

    public static void main(String[] args) {
        verifyExpandedStruct();
        verifyExpandedUnionAndService();
        verifyMangledNames();
        verifyBoundaryAndErrorCases();
        System.out.println("Generator Java verification passed.");
    }

    private static void verifyExpandedStruct() {
        byte[] ref = hex(
                "40ca00008002fa445bfe6420f107feffffffff070000000000fcffffffffffffff0700000000000000"
                + "040102430200010300000009003e20");
        Item i1 = new Item(1, new long[] {3, 4});
        Item i2 = new Item(2, new long[0]);
        DelimItem d1 = new DelimItem(9, 1.5f);
        Expanded val = new Expanded(
                -12.5f,
                3.25f,
                -123456.789012345d,
                (1L << 40) - 1L,
                -(1L << 47),
                -1L,
                Long.MIN_VALUE,
                new Item[] {i1, i2},
                new DelimItem[] {d1},
                true);

        byte[] encoded = val.serialize();
        check(Arrays.equals(ref, encoded), "Expanded struct matches PyDSDL reference bytes");

        Expanded dec = Expanded.deserialize(ref);
        check(dec.f16 == -12.5f, "float16");
        check(dec.f32 == 3.25f, "float32");
        check(dec.f64 == -123456.789012345d, "float64");
        check(dec.u40 == ((1L << 40) - 1L), "uint40");
        check(dec.i48 == -(1L << 47), "int48");
        check(dec.u64 == -1L, "uint64");
        check(dec.i64 == Long.MIN_VALUE, "int64");
        check(dec.fixed_items().length == 2 && dec.fixed_items()[0].id == 1 && Arrays.equals(new long[] {3, 4}, dec.fixed_items()[0].vals()), "fixed composite array[0]");
        check(dec.fixed_items()[1].id == 2 && dec.fixed_items()[1].vals().length == 0, "fixed composite array[1]");
        check(dec.var_delim().length == 1 && dec.var_delim()[0].code == 9 && dec.var_delim()[0].gain == 1.5f, "var delimited composite array");
        check(dec.tail_flag, "tail bool after void5");

        // Verify defensive array copy on composite arrays.
        Item[] origFixed = dec.fixed_items();
        origFixed[0] = new Item(99, new long[0]);
        check(dec.fixed_items()[0].id == 1, "defensive copy on composite array accessor");
    }

    private static void verifyExpandedUnionAndService() {
        ExpandedUnion uFloat = ExpandedUnion.ofF16Vec(new float[] {-0.0f, 65504.0f, Float.POSITIVE_INFINITY});
        byte[] uEnc = uFloat.serialize();
        ExpandedUnion uDec = ExpandedUnion.deserialize(uEnc);
        check(uDec.isF16Vec(), "union variant f16_vec");
        check(Float.floatToRawIntBits(uDec.f16_vec()[0]) == Float.floatToRawIntBits(-0.0f), "union -0.0f preserved");
        check(uDec.f16_vec()[1] == 65504.0f, "union float16 max");
        check(Float.isInfinite(uDec.f16_vec()[2]) && uDec.f16_vec()[2] > 0, "union +Inf");

        ExpandedUnion uComp = ExpandedUnion.ofItems(new Item[] {new Item(7, new long[] {1})});
        ExpandedUnion uCompDec = ExpandedUnion.deserialize(uComp.serialize());
        check(uCompDec.isItems() && uCompDec.items().length == 1 && uCompDec.items()[0].id == 7, "union var composite array");

        ComplexServiceRequest req = new ComplexServiceRequest(
                new float[] {Float.NaN, -Float.MAX_VALUE},
                new double[] {Math.PI});
        ComplexServiceRequest reqDec = ComplexServiceRequest.deserialize(req.serialize());
        check(Float.isNaN(reqDec.samples_f32()[0]), "service f32 NaN");
        check(reqDec.samples_f32()[1] == -Float.MAX_VALUE, "service f32 -MAX");
        check(reqDec.samples_f64()[0] == Math.PI, "service f64 PI");
    }

    private static void verifyMangledNames() {
        CollisionNames cn = new CollisionNames(12, true, new long[] {1, 2});
        CollisionNames cnDec = CollisionNames.deserialize(cn.serialize());
        check(cnDec.class_ == 12 && cnDec.default_ && Arrays.equals(new long[] {1, 2}, cnDec.serialize_()),
                "mangled Java keyword/method names");

        CollisionUnion cu = CollisionUnion.ofVariant_(true);
        check(cu.isVariant_() && CollisionUnion.deserialize(cu.serialize()).variant_(), "mangled union reserved name");
    }

    private static void verifyBoundaryAndErrorCases() {
        // Null element inside composite array rejected.
        expectNpe(() -> new Expanded(0f, 0f, 0d, 0L, 0L, 0L, 0L,
                new Item[] {new Item(1, new long[0]), null}, new DelimItem[0], false),
                "null element in fixed composite array");
        expectNpe(() -> new Expanded(0f, 0f, 0d, 0L, 0L, 0L, 0L,
                new Item[] {new Item(1, new long[0]), new Item(2, new long[0])},
                new DelimItem[] {null}, false),
                "null element in var composite array");
        // Out of bounds uint40 / int48 rejected.
        expectIae(() -> new Expanded(0f, 0f, 0d, 1L << 40, 0L, 0L, 0L,
                new Item[] {new Item(1, new long[0]), new Item(2, new long[0])},
                new DelimItem[0], false),
                "uint40 overflow");
        expectIae(() -> new Expanded(0f, 0f, 0d, 0L, -(1L << 47) - 1L, 0L, 0L,
                new Item[] {new Item(1, new long[0]), new Item(2, new long[0])},
                new DelimItem[0], false),
                "int48 underflow");
        // Truncated/invalid delimiter length inside composite array rejected.
        byte[] badVarDelim = hex(
                "000000000000000000000000000000000000000000000000000000000000000000000000000000000000"
                + "00000000"
                + "01"
                + "ff000000");
        expectIae(() -> Expanded.deserialize(badVarDelim), "corrupted delimiter header in composite array");
        // Short zero extension does not crash.
        Expanded zero = Expanded.deserialize(new byte[0]);
        check(!zero.tail_flag && zero.fixed_items().length == 2 && zero.var_delim().length == 0, "short zero extension");
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void expectNpe(Runnable r, String msg) {
        try { r.run(); throw new AssertionError(msg); } catch (NullPointerException expected) {}
    }

    private static void expectIae(Runnable r, String msg) {
        try { r.run(); throw new AssertionError(msg); } catch (IllegalArgumentException expected) {}
    }
}
