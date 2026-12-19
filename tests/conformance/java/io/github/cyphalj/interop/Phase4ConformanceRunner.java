package io.github.cyphalj.interop;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanTransferCodec;
import io.github.cyphalj.transport.can.ServiceHandler;
import io.github.cyphalj.transport.can.ServiceRequest;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.cyphalj.transport.can.CanSendResult;
import io.github.cyphalj.transport.can.CyphalCanId;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.CyphalMessageNodeStatistics;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import telemetry.ConfigureTelemetryRequest;
import telemetry.ConfigureTelemetryResponse;
import telemetry.TelemetrySample;

public final class Phase4ConformanceRunner {
    private static final int JAVA_NODE_ID = 42;
    private static final int PEER_NODE_ID = 17;

    private Phase4ConformanceRunner() {}

    public static void main(String[] args) throws Exception {
        String iface = args[0];
        Path bridge = Paths.get(args[1]);
        String mode = args[2];

        try (SocketCanDriver driver = new SocketCanDriver(bridge, iface, 256);
             CyphalMessageNode node = new CyphalMessageNode(driver, JAVA_NODE_ID, CanFrame.Format.CLASSIC)) {
            driver.open();

            if ("boundary_rx".equals(mode)) {
                runBoundaryRx(node);
            } else if ("boundary_tx".equals(mode)) {
                runBoundaryTx(node);
            } else if ("rollover_rx".equals(mode)) {
                runRolloverRx(node);
            } else if ("rollover_tx".equals(mode)) {
                runRolloverTx(node);
            } else if ("anon_rx".equals(mode)) {
                runAnonRx(node);
            } else if ("anon_tx".equals(mode)) {
                runAnonTx(driver);
            } else if ("preempt_rx".equals(mode)) {
                runPreemptRx(node);
            } else if ("dsdl_service_client".equals(mode)) {
                runDsdlServiceClient(node);
            } else if ("adversarial_rx".equals(mode)) {
                runAdversarialRx(node);
            } else if ("tid_policy_rx".equals(mode)) {
                runTidPolicyRx(driver);
            } else if ("cl_svc_server".equals(mode)) {
                runClSvcServer(node);
            } else if ("cl_preempt_tx".equals(mode)) {
                runClPreemptTx(driver);
            } else if ("cl_xsub_preempt_tx".equals(mode)) {
                runClXsubPreemptTx(driver);
            } else if ("cl_pyc_adversarial_rx".equals(mode)) {
                runClPycAdversarialRx(node);
            } else if ("cl_adversarial_tx".equals(mode)) {
                runClAdversarialTx(driver);
            } else {
                throw new IllegalArgumentException("Unknown mode: " + mode);
            }
        }
    }

    private static byte[] pattern(int len, int seed) {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            out[i] = (byte) ((seed * 31 + i) & 0xFF);
        }
        return out;
    }

    private static List<CyphalMessage> waitForMessages(CyphalMessageNode node, List<CyphalMessage> rx, int expected)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.size() < expected && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.size() < expected) {
                Thread.sleep(2L);
            }
        }
        if (rx.size() != expected) {
            throw new AssertionError("Expected " + expected + " messages, got " + rx.size());
        }
        return rx;
    }

    private static void runBoundaryRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1234, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 5);
        int[] sizes = {0, 7, 8, 12, 63};
        for (int i = 0; i < 5; i++) {
            CyphalMessage m = rx.get(i);
            if (!Arrays.equals(pattern(sizes[i], i + 1), m.getPayload()) || m.getTransferId() != i) {
                throw new AssertionError("Boundary RX mismatch at index " + i);
            }
        }
        System.out.println("JAVA_P4_BOUNDARY_RX_OK count=5");
    }

    private static void runBoundaryTx(CyphalMessageNode node) {
        int[] sizes = {0, 7, 8, 12, 63};
        for (int i = 0; i < 5; i++) {
            MessagePublishResult res = node.publishMessage(1234, 2, pattern(sizes[i], i + 10));
            if (!res.isFullyAcceptedByDriver() || res.getTransferId() != i) {
                throw new AssertionError("Boundary TX failed at " + i);
            }
        }
        System.out.println("JAVA_P4_BOUNDARY_TX_OK count=5");
    }

    private static void runRolloverRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1235, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 35);
        for (int i = 0; i < 35; i++) {
            int len = (i % 2 == 0) ? 5 : 10;
            CyphalMessage m = rx.get(i);
            if (m.getTransferId() != (i & 31) || !Arrays.equals(pattern(len, i), m.getPayload())) {
                throw new AssertionError("Rollover RX mismatch at " + i + " tid=" + m.getTransferId());
            }
        }
        System.out.println("JAVA_P4_ROLLOVER_RX_OK count=35");
    }

    private static void runRolloverTx(CyphalMessageNode node) {
        for (int i = 0; i < 35; i++) {
            int len = (i % 2 == 0) ? 5 : 10;
            MessagePublishResult res = node.publishMessage(1235, 4, pattern(len, i));
            if (!res.isFullyAcceptedByDriver() || res.getTransferId() != (i & 31)) {
                throw new AssertionError("Rollover TX mismatch at " + i);
            }
        }
        System.out.println("JAVA_P4_ROLLOVER_TX_OK count=35");
    }

    private static void runAnonRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1236, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 1);
        CyphalMessage m = rx.get(0);
        byte[] exp = {(byte) 0xA1, (byte) 0xB2, (byte) 0xC3, (byte) 0xD4, (byte) 0xE5};
        if (!m.isAnonymous() || m.getSourceNodeId() != -1 || !Arrays.equals(exp, m.getPayload())) {
            throw new AssertionError("Anon RX mismatch: anon=" + m.isAnonymous() + " src=" + m.getSourceNodeId());
        }
        System.out.println("JAVA_P4_ANON_RX_OK anon=true");
    }

    private static void runAnonTx(SocketCanDriver driver) {
        try (CyphalMessageNode anon = CyphalMessageNode.anonymous(driver, CanFrame.Format.CLASSIC)) {
            byte[] payload = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF};
            MessagePublishResult res = anon.publishAnonymousMessage(1236, 2, 99, payload);
            if (!res.isFullyAcceptedByDriver() || res.getFrameCount() != 1) {
                throw new AssertionError("Anon TX publish failed: " + res.getFailure());
            }
        }
        System.out.println("JAVA_P4_ANON_TX_OK");
    }

    private static void runPreemptRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1237, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 2);
        if (rx.get(0).getTransferId() != 0 || rx.get(0).getPriority() != 6 || !Arrays.equals(pattern(16, 42), rx.get(0).getPayload())) {
            throw new AssertionError("Expected initiated tid=0 (prio=6) transfer first");
        }
        if (rx.get(1).getTransferId() != 1 || rx.get(1).getPriority() != 1 || !Arrays.equals(pattern(10, 99), rx.get(1).getPayload())) {
            throw new AssertionError("Expected preempting tid=1 (prio=1) transfer second");
        }
        System.out.println("JAVA_P4_PREEMPT_RX_OK order=tid0(prio6),tid1(prio1)");
    }

    private static void runDsdlServiceClient(CyphalMessageNode node) throws Exception {
        TelemetrySample threshold = new TelemetrySample(99, 60.0f, (short) 5000, true);
        ConfigureTelemetryRequest req = new ConfigureTelemetryRequest(2, 110.5f, 250L, threshold);
        ServiceCall call = node.callService(PEER_NODE_ID, 120, 3, req.serialize(), TimeUnit.SECONDS.toNanos(10));
        if (!call.isFullyAcceptedByDriver()) {
            throw new AssertionError("DSDL service request TX failed: " + call.getStatus());
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!call.getResponse().isDone() && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (!call.getResponse().isDone()) {
                Thread.sleep(2L);
            }
        }
        ServiceResponse rawResp = call.getResponse().get(1, TimeUnit.SECONDS);
        ConfigureTelemetryResponse resp = ConfigureTelemetryResponse.deserialize(rawResp.getPayload());
        if (!resp.accepted || resp.applied_mode != 2 || resp.clamped_temp_c != 85.0f) {
            throw new AssertionError("DSDL response mismatch: accepted=" + resp.accepted
                    + " mode=" + resp.applied_mode + " temp=" + resp.clamped_temp_c);
        }
        System.out.println("JAVA_P4_DSDL_SERVICE_OK accepted=true mode=2 temp=85.0");
    }

    private static void runAdversarialRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1238, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 1);
        CyphalMessage m = rx.get(0);
        if (m.getTransferId() != 9 || !Arrays.equals(pattern(16, 77), m.getPayload())) {
            throw new AssertionError("Adversarial recovery transfer mismatch");
        }
        CyphalMessageNodeStatistics stats = node.getStatistics();
        if (stats.getMalformedFrames() < 4 || stats.getDispatchedTransfers() != 1) {
            throw new AssertionError("Expected >=4 malformed frames and 1 valid dispatch, got malformed="
                    + stats.getMalformedFrames() + " dispatched=" + stats.getDispatchedTransfers());
        }
        System.out.println("JAVA_P4_ADVERSARIAL_RX_OK malformed=" + stats.getMalformedFrames() + " dispatched=1");
    }
    private static void runTidPolicyRx(SocketCanDriver driver) throws InterruptedException {
        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(TimeUnit.MILLISECONDS.toNanos(200))
                .incompleteTransferTimeoutNanos(TimeUnit.MILLISECONDS.toNanos(200))
                .build();
        try (CyphalMessageNode tidNode = new CyphalMessageNode(driver, JAVA_NODE_ID,
                CanFrame.Format.CLASSIC, System::nanoTime, limits)) {
            List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
            tidNode.subscribe(1239, rx::add);
            System.out.println("READY");
            System.out.flush();
            // Cyphal-J half-modulo accepts [0, 15, 0, 16, 31, 31, 0]; drops 16, 31 within 200ms as stale (2) + dup 0 (1).
            waitForMessages(tidNode, rx, 7);
            int[] expected = {0, 15, 0, 16, 31, 31, 0};
            for (int i = 0; i < expected.length; i++) {
                if (rx.get(i).getTransferId() != expected[i]) {
                    throw new AssertionError("TID policy sequence mismatch at " + i
                            + " expected=" + expected[i] + " got=" + rx.get(i).getTransferId());
                }
            }
            CyphalMessageNodeStatistics stats = tidNode.getStatistics();
            if (stats.getStaleTransfers() != 2 || stats.getDuplicateTransfers() != 1) {
                throw new AssertionError("Expected stale=2, duplicate=1, got stale="
                        + stats.getStaleTransfers() + " dup=" + stats.getDuplicateTransfers());
            }
            System.out.println("JAVA_P4_TID_POLICY_RX_OK accepted=0,15,0,16,31,31,0 stale=2 dup=1");
        }
    }

    private static void runClSvcServer(CyphalMessageNode node) throws InterruptedException {
        AtomicBoolean handled = new AtomicBoolean(false);
        node.registerService(251, new ServiceHandler() {
            @Override
            public byte[] handle(ServiceRequest req) {
                if (req.getClientNodeId() != PEER_NODE_ID || req.getTransferId() != 6) {
                    throw new AssertionError("Unexpected Classic client/TID: src=" + req.getClientNodeId()
                            + " tid=" + req.getTransferId());
                }
                if (!Arrays.equals(pattern(25, 11), req.getPayload())) {
                    throw new AssertionError("Classic svc_server request payload mismatch");
                }
                handled.set(true);
                return pattern(19, 15);
            }
        });
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!handled.get() && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (!handled.get()) {
                Thread.sleep(2L);
            }
        }
        if (!handled.get()) {
            throw new AssertionError("Timed out waiting for Classic service request");
        }
        System.out.println("JAVA_P4_CL_SVC_SERVER_OK req=25 resp=19 tid=6");
    }

    private static void runClPreemptTx(SocketCanDriver driver) throws InterruptedException {
        int lowId = CyphalCanId.message(6, 1237, JAVA_NODE_ID, false).toCanIdentifier();
        int highId = CyphalCanId.message(1, 1237, JAVA_NODE_ID, false).toCanIdentifier();
        List<CanFrame> lowFrames = CanTransferCodec.encode(lowId, CanFrame.Format.CLASSIC, pattern(16, 42), 0);
        List<CanFrame> highFrames = CanTransferCodec.encode(highId, CanFrame.Format.CLASSIC, pattern(10, 99), 1);

        if (driver.send(lowFrames.get(0)) != CanSendResult.SENT) {
            throw new AssertionError("Failed sending low SOF frame");
        }
        Thread.sleep(5L);
        for (CanFrame hf : highFrames) {
            if (driver.send(hf) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending preempting high frame");
            }
            Thread.sleep(2L);
        }
        Thread.sleep(5L);
        for (int i = 1; i < lowFrames.size(); i++) {
            if (driver.send(lowFrames.get(i)) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending resumed low frame " + i);
            }
            Thread.sleep(2L);
        }
        System.out.println("JAVA_P4_CL_PREEMPT_TX_OK low=16B(tid0,prio6) high=10B(tid1,prio1)");
    }

    private static void runClPycAdversarialRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1238, rx::add);
        System.out.println("READY");
        System.out.flush();
        waitForMessages(node, rx, 2);
        if (rx.get(0).getTransferId() != 9 || !Arrays.equals(pattern(7, 77), rx.get(0).getPayload())) {
            throw new AssertionError("Expected valid TID=9 (7B) first, got tid=" + rx.get(0).getTransferId());
        }
        if (rx.get(1).getTransferId() != 10 || !Arrays.equals(pattern(16, 78), rx.get(1).getPayload())) {
            throw new AssertionError("Expected valid TID=10 (16B) second, got tid=" + rx.get(1).getTransferId());
        }
        CyphalMessageNodeStatistics stats = node.getStatistics();
        if (stats.getMalformedFrames() < 4 || stats.getDuplicateTransfers() != 1 || stats.getDispatchedTransfers() != 2) {
            throw new AssertionError("Unexpected PyCyphal adversarial stats: malformed=" + stats.getMalformedFrames()
                    + " dup=" + stats.getDuplicateTransfers() + " dispatched=" + stats.getDispatchedTransfers());
        }
        System.out.println("JAVA_P4_CL_PYC_ADVERSARIAL_RX_OK malformed=" + stats.getMalformedFrames()
                + " dup=1 dispatched=2");
    }

    private static void runClAdversarialTx(SocketCanDriver driver) throws InterruptedException {
        int canId = CyphalCanId.message(3, 1238, JAVA_NODE_ID, false).toCanIdentifier();
        // 1. 0-byte empty Classic frame
        driver.send(new CanFrame(canId, true, CanFrame.Format.CLASSIC, new byte[0], 0L));
        // 2. Bad CRC multi-frame on TID=4
        List<CanFrame> badCrc = CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, pattern(12, 5), 4);
        byte[] lastBad = Arrays.copyOf(badCrc.get(1).getData(), badCrc.get(1).getData().length);
        lastBad[0] = (byte) (lastBad[0] ^ 0xFF);
        driver.send(badCrc.get(0));
        driver.send(new CanFrame(canId, true, CanFrame.Format.CLASSIC, lastBad, 0L));
        // 3. SOF with toggle=0 on TID=5
        List<CanFrame> badTog = CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, pattern(12, 6), 5);
        byte[] f0BadTog = Arrays.copyOf(badTog.get(0).getData(), 8);
        f0BadTog[7] = (byte) (f0BadTog[7] & ~0x20);
        driver.send(new CanFrame(canId, true, CanFrame.Format.CLASSIC, f0BadTog, 0L));
        driver.send(badTog.get(1));
        // 4. Short non-EOT SOF (< 8 bytes) on TID=6
        driver.send(new CanFrame(canId, true, CanFrame.Format.CLASSIC,
                new byte[] {1, 2, 3, 4, (byte) 0xA6}, 0L));
        Thread.sleep(5L);
        // 5. Duplicate valid single-frame TID=9 (5B, sent twice)
        List<CanFrame> dup9 = CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, pattern(5, 77), 9);
        driver.send(dup9.get(0));
        Thread.sleep(2L);
        driver.send(dup9.get(0));
        Thread.sleep(2L);
        // 6. Valid multi-frame TID=10 (16B)
        for (CanFrame f : CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, pattern(16, 78), 10)) {
            driver.send(f);
            Thread.sleep(2L);
        }
        System.out.println("JAVA_P4_CL_ADVERSARIAL_TX_OK");
    }

    private static void runClXsubPreemptTx(SocketCanDriver driver) throws InterruptedException {
        int lowId = CyphalCanId.message(6, 1237, JAVA_NODE_ID, false).toCanIdentifier();
        int highId = CyphalCanId.message(1, 1240, JAVA_NODE_ID, false).toCanIdentifier();
        List<CanFrame> lowFrames = CanTransferCodec.encode(lowId, CanFrame.Format.CLASSIC, pattern(16, 42), 0);
        List<CanFrame> highFrames = CanTransferCodec.encode(highId, CanFrame.Format.CLASSIC, pattern(10, 99), 0);

        if (driver.send(lowFrames.get(0)) != CanSendResult.SENT) {
            throw new AssertionError("Failed sending low SOF frame");
        }
        Thread.sleep(5L);
        for (CanFrame hf : highFrames) {
            if (driver.send(hf) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending preempting high frame");
            }
            Thread.sleep(2L);
        }
        Thread.sleep(5L);
        for (int i = 1; i < lowFrames.size(); i++) {
            if (driver.send(lowFrames.get(i)) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending resumed low frame " + i);
            }
            Thread.sleep(2L);
        }
        System.out.println("JAVA_P4_CL_XSUB_PREEMPT_TX_OK low=subj1237(prio6,16B) high=subj1240(prio1,10B)");
    }
}
