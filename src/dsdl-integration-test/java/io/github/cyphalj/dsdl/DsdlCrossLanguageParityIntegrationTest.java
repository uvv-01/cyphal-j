package io.github.cyphalj.dsdl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import telemetry.ParityBitsInts;
import telemetry.ParityExtentChild;
import telemetry.ParityExtentParent;
import telemetry.ParityExtentUnion;
import telemetry.ParitySealedUnion;

/**
 * Verifies DSDL wire-byte and deserialization parity between Cyphal-J generated Java types
 * and independent OpenCyphal PyCyphal 1.27.1 + Nunavut 2.3.1 + PyDSDL 1.25.0 vectors.
 */
class DsdlCrossLanguageParityIntegrationTest {

    private static final class VectorRow {
        final String id;
        final String type;
        final String mode;
        final String outcome;
        final byte[] wire;

        VectorRow(String id, String type, String mode, String outcome, byte[] wire) {
            this.id = id;
            this.type = type;
            this.mode = mode;
            this.outcome = outcome;
            this.wire = wire;
        }
    }

    @Test
    void verifyAllPyCyphalNunavutWireParityAndBoundaryVectors() throws Exception {
        Map<String, VectorRow> rows = loadVectors();
        assertEquals(23, rows.size(), "Expected all 23 PyCyphal/Nunavut DSDL parity vectors");

        // 1. Signed/unsigned integers, bit-packed arrays, variable-length arrays (PARITY)
        ParityBitsInts pbi1 = new ParityBitsInts(
                1L, -2L, -16L,
                new boolean[] {true, false, true, false, true, true, false, false, true},
                -64L, -4096L,
                new long[] {0L, 17L, 31L},
                new long[] {-256L, 0L, 255L},
                255L, -128L,
                0xFFFFFFFFL, Integer.MIN_VALUE,
                0xFFFFFFFFFFFFFFFFL, Long.MIN_VALUE,
                new long[] {1L, 65535L, 1024L},
                new long[] {-4096L, 4095L},
                new boolean[] {true, false, true, true, false, false, true, false, true, true});
        assertParity("DSDL-BITS-MINMAX-1", rows, pbi1.serialize(), pbi1.serializedSize());
        assertBitsIntsEquals(pbi1, ParityBitsInts.deserialize(rows.get("DSDL-BITS-MINMAX-1").wire));
        assertNonZeroOffsetSerDeserParity(
                rows.get("DSDL-BITS-MINMAX-1").wire,
                pbi1::serializeTo,
                (b, off, len) -> assertBitsIntsEquals(pbi1, ParityBitsInts.deserialize(b, off, len)));

        ParityBitsInts pbi2 = new ParityBitsInts(
                0L, 1L, 15L,
                new boolean[] {false, true, false, true, false, false, true, true, false},
                63L, 4095L,
                new long[] {31L, 0L, 16L},
                new long[] {255L, -1L, -256L},
                0L, 127L,
                0L, Integer.MAX_VALUE,
                0x0123456789ABCDEFL, Long.MAX_VALUE,
                new long[0], new long[0], new boolean[0]);
        assertParity("DSDL-BITS-MINMAX-2", rows, pbi2.serialize(), pbi2.serializedSize());
        assertBitsIntsEquals(pbi2, ParityBitsInts.deserialize(rows.get("DSDL-BITS-MINMAX-2").wire));

        ParityBitsInts pbi3 = new ParityBitsInts(
                1L, -1L, 0L,
                new boolean[] {true, true, true, true, true, true, true, true, true},
                0L, -1L,
                new long[] {1L, 2L, 3L},
                new long[] {-128L, 128L, -1L},
                0xA5L, -42L,
                0x89ABCDEFL, -1000000L,
                0x8000000000000001L, -1L,
                new long[] {0L, 1L, 32768L, 65535L},
                new long[] {-4096L, 0L, 4095L},
                new boolean[] {true, true, false, true, false, false, true, false, true, false});
        assertEquals(ParityBitsInts.MAX_SERIALIZED_SIZE, pbi3.serializedSize());
        assertParity("DSDL-BITS-MAXVLA", rows, pbi3.serialize(), pbi3.serializedSize());
        assertBitsIntsEquals(pbi3, ParityBitsInts.deserialize(rows.get("DSDL-BITS-MAXVLA").wire));

        // Invalid VLA length rejected
        VectorRow badVla = rows.get("DSDL-BITS-REJ-VLA");
        assertEquals("REJECT", badVla.mode);
        assertThrows(IllegalArgumentException.class, () -> ParityBitsInts.deserialize(badVla.wire));

        // 2. Sealed @union variants + invalid tag
        checkSealedUnion(rows, "DSDL-SUNION-T0-TRUE", ParitySealedUnion.ofFlag(true));
        checkSealedUnion(rows, "DSDL-SUNION-T0-FALSE", ParitySealedUnion.ofFlag(false));
        checkSealedUnion(rows, "DSDL-SUNION-T1-MIN", ParitySealedUnion.ofSignedVal(-4096L));
        checkSealedUnion(rows, "DSDL-SUNION-T2-PACKED", ParitySealedUnion.ofPackedU5(new long[] {31L, 0L, 15L}));
        checkSealedUnion(rows, "DSDL-SUNION-T3-CHILD", ParitySealedUnion.ofChild(new ParityExtentChild(77L, -123L)));
        checkSealedUnion(rows, "DSDL-SUNION-T4-VLA", ParitySealedUnion.ofItems(new long[] {0x1234L, 0xABCDL, 0xFFFFL}));
        VectorRow badSealedTag = rows.get("DSDL-SUNION-REJ-TAG");
        assertEquals("REJECT", badSealedTag.mode);
        assertThrows(IllegalArgumentException.class, () -> ParitySealedUnion.deserialize(badSealedTag.wire));

        // 3. @extent @union variants + invalid tag
        checkExtentUnion(rows, "DSDL-EUNION-T0-U8", ParityExtentUnion.ofU8Val(254L));
        checkExtentUnion(rows, "DSDL-EUNION-T1-U64", ParityExtentUnion.ofU64Val(0xFEDCBA9876543210L));
        checkExtentUnion(rows, "DSDL-EUNION-T2-FLAGS9", ParityExtentUnion.ofFlags9(
                new boolean[] {true, false, true, true, false, true, false, false, true}));
        checkExtentUnion(rows, "DSDL-EUNION-T3-VLA16", ParityExtentUnion.ofVla16(new long[] {10L, 200L, 3000L, 40000L}));
        VectorRow badExtTag = rows.get("DSDL-EUNION-REJ-TAG");
        assertEquals("REJECT", badExtTag.mode);
        assertThrows(IllegalArgumentException.class, () -> ParityExtentUnion.deserialize(badExtTag.wire));

        // 4. @extent child & implicit zero-extension
        ParityExtentChild childFull = new ParityExtentChild(0xABCDL, -1024L);
        assertParity("DSDL-CHILD-FULL", rows, childFull.serialize(), ParityExtentChild.SERIALIZED_SIZE);
        assertExtentChildEquals(childFull, ParityExtentChild.deserialize(rows.get("DSDL-CHILD-FULL").wire));

        ParityExtentChild zext2b = ParityExtentChild.deserialize(rows.get("DSDL-CHILD-ZEXT-2B").wire);
        assertEquals(0xABCDL, zext2b.seq_no);
        assertEquals(0L, zext2b.delta);

        ParityExtentChild zext0b = ParityExtentChild.deserialize(rows.get("DSDL-CHILD-ZEXT-0B").wire);
        assertEquals(0L, zext0b.seq_no);
        assertEquals(0L, zext0b.delta);

        // 5. Delimited parent: full, evolved delimited skipping unknown fields, short child implicit zero-extension, truncated delim reject
        ParityExtentParent parFull = new ParityExtentParent(
                0x5AL,
                new ParityExtentChild(100L, -1L),
                ParityExtentUnion.ofU64Val(0x0123456789ABCDEFL),
                new ParityExtentChild[] {new ParityExtentChild(1L, -2048L), new ParityExtentChild(2L, 2047L)});
        assertParity("DSDL-PARENT-FULL", rows, parFull.serialize(), parFull.serializedSize());
        assertExtentParentEquals(parFull, ParityExtentParent.deserialize(rows.get("DSDL-PARENT-FULL").wire));
        assertNonZeroOffsetSerDeserParity(
                rows.get("DSDL-PARENT-FULL").wire,
                parFull::serializeTo,
                (b, off, len) -> assertExtentParentEquals(parFull, ParityExtentParent.deserialize(b, off, len)));

        ParityExtentParent parEv = ParityExtentParent.deserialize(rows.get("DSDL-PARENT-EVOLVED").wire);
        assertEquals(0x5AL, parEv.header);
        assertExtentChildEquals(new ParityExtentChild(999L, -500L), parEv.nested_child);
        assertExtentUnionEquals(ParityExtentUnion.ofU64Val(0x0123456789ABCDEFL), parEv.nested_union);
        assertEquals(1, parEv.child_vla().length);
        assertExtentChildEquals(new ParityExtentChild(55L, 10L), parEv.child_vla()[0]);

        ParityExtentParent parChildZext = ParityExtentParent.deserialize(rows.get("DSDL-PARENT-CHILD-ZEXT").wire);
        assertEquals(0x7EL, parChildZext.header);
        assertExtentChildEquals(new ParityExtentChild(999L, 0L), parChildZext.nested_child);
        assertExtentUnionEquals(ParityExtentUnion.ofU8Val(0x42L), parChildZext.nested_union);
        assertEquals(0, parChildZext.child_vla().length);

        VectorRow badDelimTrunc = rows.get("DSDL-PARENT-REJ-DELIM-TRUNC");
        assertThrows(IllegalArgumentException.class, () -> ParityExtentParent.deserialize(badDelimTrunc.wire));
    }

    @Test
    void verifySerializationAndDeserializationBoundaries() {
        // Constructor range & array-size guards
        assertThrows(IllegalArgumentException.class, () -> new ParityExtentChild(-1L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ParityExtentChild(65536L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new ParityExtentChild(0L, -2049L));
        assertThrows(IllegalArgumentException.class, () -> new ParityExtentChild(0L, 2048L));
        assertThrows(IllegalArgumentException.class, () -> new ParityBitsInts(
                2L, 0L, 0L, new boolean[9], 0L, 0L, new long[3], new long[3],
                0L, 0L, 0L, 0L, 0L, 0L, new long[0], new long[0], new boolean[0]));
        assertThrows(IllegalArgumentException.class, () -> new ParityBitsInts(
                0L, 0L, 0L, new boolean[8], 0L, 0L, new long[3], new long[3],
                0L, 0L, 0L, 0L, 0L, 0L, new long[0], new long[0], new boolean[0]));
        assertThrows(IllegalArgumentException.class, () -> new ParityBitsInts(
                0L, 0L, 0L, new boolean[9], 0L, 0L, new long[] {0L, 0L, 32L}, new long[3],
                0L, 0L, 0L, 0L, 0L, 0L, new long[0], new long[0], new boolean[0]));
        assertThrows(IllegalArgumentException.class, () -> ParitySealedUnion.ofPackedU5(new long[] {1L, 2L}));
        assertThrows(IllegalArgumentException.class, () -> ParityExtentUnion.ofVla16(new long[5]));

        // serializeTo short buffer and invalid offsets
        ParityExtentChild child = new ParityExtentChild(12L, -34L);
        assertThrows(IllegalArgumentException.class, () -> child.serializeTo(new byte[3], 0));
        assertThrows(IllegalArgumentException.class, () -> child.serializeTo(new byte[10], 7));
        assertThrows(IllegalArgumentException.class, () -> child.serializeTo(new byte[10], -1));
        assertThrows(IllegalArgumentException.class, () -> ParityExtentChild.deserialize(new byte[4], 1, 4));
        assertThrows(IllegalArgumentException.class, () -> ParityExtentChild.deserialize(new byte[4], -1, 2));

        // Delimited child header <= remaining bytes (17 <= 25) is accepted identically to PyCyphal/Nunavut;
        // delimiter header > remaining bytes (26 > 25) throws IllegalArgumentException.
        byte[] okOverExtent = new byte[30];
        okOverExtent[0] = (byte) 0x5A;
        okOverExtent[1] = 17;
        ParityExtentParent parsed = ParityExtentParent.deserialize(okOverExtent);
        assertEquals(0x5AL, parsed.header);
        assertExtentChildEquals(new ParityExtentChild(0L, 0L), parsed.nested_child);

        byte[] truncOverRem = new byte[30];
        truncOverRem[0] = (byte) 0x5A;
        truncOverRem[1] = 26;
        assertThrows(IllegalArgumentException.class, () -> ParityExtentParent.deserialize(truncOverRem));
    }

    private static void assertBitsIntsEquals(ParityBitsInts exp, ParityBitsInts act) {
        assertEquals(exp.u1, act.u1);
        assertEquals(exp.i2, act.i2);
        assertEquals(exp.i5, act.i5);
        assertArrayEquals(exp.flags9(), act.flags9());
        assertEquals(exp.i7, act.i7);
        assertEquals(exp.i13, act.i13);
        assertArrayEquals(exp.u5_arr(), act.u5_arr());
        assertArrayEquals(exp.i9_arr(), act.i9_arr());
        assertEquals(exp.u8, act.u8);
        assertEquals(exp.i8, act.i8);
        assertEquals(exp.u32, act.u32);
        assertEquals(exp.i32, act.i32);
        assertEquals(exp.u64, act.u64);
        assertEquals(exp.i64, act.i64);
        assertArrayEquals(exp.u16_vla(), act.u16_vla());
        assertArrayEquals(exp.i13_vla(), act.i13_vla());
        assertArrayEquals(exp.bool_vla(), act.bool_vla());
    }

    private static void assertExtentChildEquals(ParityExtentChild exp, ParityExtentChild act) {
        assertEquals(exp.seq_no, act.seq_no);
        assertEquals(exp.delta, act.delta);
    }

    private static void assertSealedUnionEquals(ParitySealedUnion exp, ParitySealedUnion act) {
        assertEquals(exp.variant(), act.variant());
        switch (exp.variant()) {
            case FLAG:
                assertEquals(exp.flag(), act.flag());
                break;
            case SIGNED_VAL:
                assertEquals(exp.signed_val(), act.signed_val());
                break;
            case PACKED_U5:
                assertArrayEquals(exp.packed_u5(), act.packed_u5());
                break;
            case CHILD:
                assertExtentChildEquals(exp.child(), act.child());
                break;
            case ITEMS:
                assertArrayEquals(exp.items(), act.items());
                break;
            default:
                throw new AssertionError("Unknown variant " + exp.variant());
        }
    }

    private static void assertExtentUnionEquals(ParityExtentUnion exp, ParityExtentUnion act) {
        assertEquals(exp.variant(), act.variant());
        switch (exp.variant()) {
            case U8_VAL:
                assertEquals(exp.u8_val(), act.u8_val());
                break;
            case U64_VAL:
                assertEquals(exp.u64_val(), act.u64_val());
                break;
            case FLAGS9:
                assertArrayEquals(exp.flags9(), act.flags9());
                break;
            case VLA16:
                assertArrayEquals(exp.vla16(), act.vla16());
                break;
            default:
                throw new AssertionError("Unknown variant " + exp.variant());
        }
    }

    private static void assertExtentParentEquals(ParityExtentParent exp, ParityExtentParent act) {
        assertEquals(exp.header, act.header);
        assertExtentChildEquals(exp.nested_child, act.nested_child);
        assertExtentUnionEquals(exp.nested_union, act.nested_union);
        assertEquals(exp.child_vla().length, act.child_vla().length);
        for (int i = 0; i < exp.child_vla().length; i++) {
            assertExtentChildEquals(exp.child_vla()[i], act.child_vla()[i]);
        }
    }

    private interface SerToFn {
        int apply(byte[] dst, int offset);
    }

    private interface DeserSliceFn {
        void apply(byte[] src, int offset, int length);
    }

    private static void assertNonZeroOffsetSerDeserParity(byte[] expected, SerToFn serTo, DeserSliceFn deser) {
        int off = 3;
        byte[] buf = new byte[off + expected.length + 3];
        Arrays.fill(buf, (byte) 0xA5);
        int written = serTo.apply(buf, off);
        assertEquals(expected.length, written);
        for (int i = 0; i < off; i++) {
            assertEquals((byte) 0xA5, buf[i], "Leading canary modified at " + i);
        }
        assertArrayEquals(expected, Arrays.copyOfRange(buf, off, off + expected.length));
        for (int i = off + expected.length; i < buf.length; i++) {
            assertEquals((byte) 0xA5, buf[i], "Trailing canary modified at " + i);
        }
        deser.apply(buf, off, expected.length);
    }

    private static void checkSealedUnion(Map<String, VectorRow> rows, String id, ParitySealedUnion value) {
        assertParity(id, rows, value.serialize(), value.serializedSize());
        assertSealedUnionEquals(value, ParitySealedUnion.deserialize(rows.get(id).wire));
    }

    private static void checkExtentUnion(Map<String, VectorRow> rows, String id, ParityExtentUnion value) {
        assertParity(id, rows, value.serialize(), value.serializedSize());
        assertExtentUnionEquals(value, ParityExtentUnion.deserialize(rows.get(id).wire));
    }

    private static void assertParity(String id, Map<String, VectorRow> rows, byte[] actual, int actualSize) {
        VectorRow row = rows.get(id);
        assertNotNull(row, "Missing parity vector " + id);
        assertEquals("PARITY", row.mode);
        assertEquals("ACCEPT", row.outcome);
        assertEquals(row.wire.length, actualSize, id + ": serializedSize mismatch");
        assertArrayEquals(row.wire, actual, id + ": wire byte mismatch vs PyCyphal/Nunavut");
    }

    private static Map<String, VectorRow> loadVectors() throws Exception {
        InputStream stream = DsdlCrossLanguageParityIntegrationTest.class
                .getResourceAsStream("/spec-vectors/dsdl-pycyphal-nunavut-vectors.tsv");
        assertNotNull(stream, "Missing /spec-vectors/dsdl-pycyphal-nunavut-vectors.tsv");
        Map<String, VectorRow> map = new HashMap<String, VectorRow>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("id\t")) {
                    continue;
                }
                String[] cols = line.split("\t", -1);
                assertEquals(6, cols.length, "Unexpected column count: " + line);
                byte[] wire = "-".equals(cols[5]) ? new byte[0] : hexToBytes(cols[5]);
                VectorRow prev = map.put(cols[0], new VectorRow(cols[0], cols[1], cols[2], cols[3], wire));
                assertTrue(prev == null, "Duplicate vector ID: " + cols[0]);
            }
        }
        return map;
    }

    private static byte[] hexToBytes(String hex) {
        if (hex.isEmpty()) {
            return new byte[0];
        }
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) ((Character.digit(hex.charAt(i * 2), 16) << 4)
                    | Character.digit(hex.charAt(i * 2 + 1), 16));
        }
        return out;
    }
}

