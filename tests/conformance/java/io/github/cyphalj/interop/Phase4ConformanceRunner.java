package io.github.cyphalj.interop;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanSendResult;
import io.github.cyphalj.transport.can.CyphalCanId;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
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
}
