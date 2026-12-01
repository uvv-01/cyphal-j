// Cyphal-J DSDL PoC verification harness. Author: Yuvraj Singh.
package poc;

import java.util.Arrays;

public final class PocVerification {
    private PocVerification() {}

    public static void main(String[] args) {
        verifyFixedPrimitives();
        verifyNonAligned();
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

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
