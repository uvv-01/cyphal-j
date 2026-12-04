package subns.node;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class DsdlConformanceVerification {
    private DsdlConformanceVerification() {}

    public static void main(String[] args) {
        verifyEmptyAndRegulated();
        verifyDelimitedVersionEvolution();
        verifyImplicitZeroExtensionAndBoundaries();
        verifyMalformedRejections();
        System.out.println("DSDL Phase 4 conformance verification passed.");
    }

    private static void verifyEmptyAndRegulated() {
        EmptySealed empty = new EmptySealed();
        check(empty.serialize().length == 0, "EmptySealed size == 0");
        EmptySealed emptyDec = EmptySealed.deserialize(new byte[0]);
        check(emptyDec != null, "EmptySealed deserialize");

        RegulatedLike hb = new RegulatedLike(0x11223344L, 2);
        byte[] encoded = hb.serialize();
        check(encoded.length == 5, "RegulatedLike == 5 bytes");
        RegulatedLike dec = RegulatedLike.deserialize(encoded);
        check(dec.uptime == 0x11223344L && dec.health == 2, "RegulatedLike round-trip");
    }

    private static void verifyDelimitedVersionEvolution() {
        // Construct an AuditEnvelope, serialize it, then inject +4 simulated v1.1 extension bytes into 'child' delimiter.
        DelimChild child = new DelimChild(0x1234, true);
        ComplexUnion unionVal = ComplexUnion.ofFlags(new boolean[] {true, false, true, true, false, false, true});
        byte[] utf8Bytes = "cyphal-v1".getBytes(StandardCharsets.UTF_8);
        long[] utf8 = new long[utf8Bytes.length];
        for (int i = 0; i < utf8Bytes.length; i++) {
            utf8[i] = utf8Bytes[i] & 0xFFL;
        }
        AuditEnvelope orig = new AuditEnvelope(
                new EmptyDelim(),
                child,
                0xCAFE,
                new boolean[] {true, false, false, true, true, false, true, false, true},
                utf8,
                unionVal);
        byte[] base = orig.serialize();
        AuditEnvelope round = AuditEnvelope.deserialize(base);
        check(round.tail_marker == 0xCAFE, "base tail_marker");
        check(Arrays.equals(utf8, round.text_utf8()), "base utf8");
        check(round.choice.isFlags() && round.choice.flags()[6], "base union bool[7]");

        // Base layout starts with 4-byte zero delimiter for EmptyDelim (0..3), then 4-byte delimiter for child (4..7) == 3,
        // then 3 bytes of child (8..10), then remaining fields (11..end).
        // Simulate evolved peer appending 4 unknown bytes [0xAA, 0xBB, 0xCC, 0xDD] inside DelimChild (delimiter=7).
        int childDelim = (base[4] & 0xFF) | ((base[5] & 0xFF) << 8);
        check(childDelim == 3, "DelimChild serialized size == 3");
        byte[] evolved = new byte[base.length + 4];
        System.arraycopy(base, 0, evolved, 0, 11);
        evolved[4] = 7; // delimiter updated from 3 -> 7
        evolved[11] = (byte) 0xAA;
        evolved[12] = (byte) 0xBB;
        evolved[13] = (byte) 0xCC;
        evolved[14] = (byte) 0xDD;
        System.arraycopy(base, 11, evolved, 15, base.length - 11);

        AuditEnvelope evolvedDec = AuditEnvelope.deserialize(evolved);
        check(evolvedDec.child.id == 0x1234 && evolvedDec.child.ok, "evolved DelimChild decoded");
        check(evolvedDec.tail_marker == 0xCAFE, "evolved tail_marker skipped extension bytes cleanly");
        check(Arrays.equals(utf8, evolvedDec.text_utf8()), "evolved utf8 preserved");
        check(evolvedDec.choice.isFlags() && evolvedDec.choice.flags()[0] && evolvedDec.choice.flags()[6],
                "evolved union preserved");
    }

    private static void verifyImplicitZeroExtensionAndBoundaries() {
        // Empty byte[] triggers Cyphal v1.0 implicit zero extension for fixed scalars
        RegulatedLike zeroExt = RegulatedLike.deserialize(new byte[] {0x05});
        check(zeroExt.uptime == 5L && zeroExt.health == 0, "short payload implicit zero extension");

        // Union with delimited composite + empty composite variants
        ComplexUnion u1 = ComplexUnion.ofEmptyOpt(new EmptySealed());
        ComplexUnion u1d = ComplexUnion.deserialize(u1.serialize());
        check(u1d.isEmptyOpt(), "union EmptySealed variant");

        ComplexUnion u2 = ComplexUnion.ofDelimOpt(new DelimChild(999, false));
        ComplexUnion u2d = ComplexUnion.deserialize(u2.serialize());
        check(u2d.isDelimOpt() && u2d.delim_opt().id == 999 && !u2d.delim_opt().ok, "union DelimChild variant");
    }

    private static void verifyMalformedRejections() {
        // 1. Delimiter header exceeding remaining payload length must fail
        byte[] badDelim = new byte[] {0, 0, 0, 0, 100, 0, 0, 0, 1, 2};
        expectIae(() -> AuditEnvelope.deserialize(badDelim), "oversized delimiter header");

        // 2. Variable array length > capacity (bits max 9) must fail
        byte[] badArrLen = new byte[] {
                0, 0, 0, 0,
                3, 0, 0, 0, 1, 0, 0,
                0x34, 0x12,
                10, // bits length 10 > 9
                0, 0
        };
        expectIae(() -> AuditEnvelope.deserialize(badArrLen), "oversized bool[<=9] length");

        // 3. Invalid union tag (3 >= 3) must fail
        expectIae(() -> ComplexUnion.deserialize(new byte[] {3}), "invalid union tag");
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Verification failed: " + msg);
        }
    }

    private static void expectIae(Runnable r, String msg) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException for: " + msg);
    }
}
