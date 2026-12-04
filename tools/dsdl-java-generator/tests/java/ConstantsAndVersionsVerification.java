package vertest;

import java.util.Arrays;
import uavcan.node.Health;
import uavcan.node.Heartbeat;
import uavcan.node.Mode;

public final class ConstantsAndVersionsVerification {
    private ConstantsAndVersionsVerification() {}

    public static void main(String[] args) {
        verifyRegulatedHeartbeat();
        verifyBoundaryConstants();
        verifyUnionConstants();
        verifySimultaneousMinorVersions();
        System.out.println("Constants and minor versioning verification passed.");
    }

    private static void verifyRegulatedHeartbeat() {
        check(Health.NOMINAL == 0L && Health.ADVISORY == 1L && Health.CAUTION == 2L && Health.WARNING == 3L,
                "Health constants");
        check(Mode.OPERATIONAL == 0L && Mode.INITIALIZATION == 1L && Mode.OFFLINE == 7L,
                "Mode constants");
        check(Heartbeat.MAX_PUBLICATION_PERIOD == 1L && Heartbeat.OFFLINE_TIMEOUT == 3L,
                "Heartbeat constants");

        Heartbeat hb = new Heartbeat(
                0L,
                new Health(Health.NOMINAL),
                new Mode(Mode.INITIALIZATION),
                0xA1L);
        byte[] wire = hb.serialize();
        // Matches Cyphal v1.0 specification Â§4.2.3 normative Heartbeat frame bytes
        check(Arrays.equals(new byte[] {0, 0, 0, 0, 0, 1, (byte) 0xA1}, wire),
                "Heartbeat wire bytes match Cyphal v1.0 S4.2.3");
        Heartbeat dec = Heartbeat.deserialize(wire);
        check(dec.uptime == 0L && dec.health.value == Health.NOMINAL
                && dec.mode.value == Mode.INITIALIZATION && dec.vendor_specific_status_code == 0xA1L,
                "Heartbeat round-trip");
    }

    private static void verifyBoundaryConstants() {
        check(ConstAll.BOOL_TRUE && !ConstAll.BOOL_FALSE, "boolean constants");
        check(ConstAll.ASCII_A == 65L && ConstAll.ASCII_LF == 10L, "uint8 ASCII char constants");
        check(ConstAll.U64_MAX == -1L && Long.toUnsignedString(ConstAll.U64_MAX).equals("18446744073709551615"),
                "uint64 max constant lossless");
        check(ConstAll.I64_MIN == Long.MIN_VALUE && ConstAll.I64_MAX == Long.MAX_VALUE,
                "int64 min/max constants lossless");
        check(ConstAll.F16_VAL == 12.5f && ConstAll.F32_VAL == -3.25f, "float16/32 constants");
        check(ConstAll.F32_THIRD == (1.0f / 3.0f), "rational 1/3 float32 constant");
        check(ConstAll.F64_VAL == 1.0e-9d, "float64 constant");
    }

    private static void verifyUnionConstants() {
        check(UnionConst.MODE_A == 10L && UnionConst.FLAG, "union constants preserved");
        UnionConst u = UnionConst.ofA(UnionConst.MODE_A);
        UnionConst dec = UnionConst.deserialize(u.serialize());
        check(dec.isA() && dec.a() == 10L, "union using constant round-trip");
    }

    private static void verifySimultaneousMinorVersions() {
        check(Foo_1_0.VER == 10L && Foo_1_1.VER == 11L, "versioned constants preserved");
        Foo_1_0 f10 = new Foo_1_0(7L);
        Foo_1_1 f11 = new Foo_1_1(8L, 1024L);

        Wrapper_1_0 w10 = new Wrapper_1_0(f10);
        Wrapper_1_1 w11 = new Wrapper_1_1(f11, 55L);
        MixedConsumer mix = new MixedConsumer(f10, f11);

        Wrapper_1_0 w10Dec = Wrapper_1_0.deserialize(w10.serialize());
        Wrapper_1_1 w11Dec = Wrapper_1_1.deserialize(w11.serialize());
        MixedConsumer mixDec = MixedConsumer.deserialize(mix.serialize());

        check(w10Dec.item.a == 7L, "Wrapper_1_0 references Foo_1_0");
        check(w11Dec.item.a == 8L && w11Dec.item.b == 1024L && w11Dec.extra == 55L,
                "Wrapper_1_1 references Foo_1_1");
        check(mixDec.old_foo.a == 7L && mixDec.new_foo.a == 8L && mixDec.new_foo.b == 1024L,
                "MixedConsumer references both Foo_1_0 and Foo_1_1");

        Svc_1_0Request s10 = new Svc_1_0Request(f10);
        Svc_1_1Request s11 = new Svc_1_1Request(f11);
        check(Svc_1_0Request.VER == 10L && Svc_1_1Request.VER == 11L, "versioned service constants");
        check(Svc_1_0Request.deserialize(s10.serialize()).req.a == 7L, "Svc_1_0Request");
        check(Svc_1_1Request.deserialize(s11.serialize()).req.b == 1024L, "Svc_1_1Request");
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Verification failed: " + msg);
        }
    }
}
