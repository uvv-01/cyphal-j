package io.github.cyphalj.conformance.fd;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanSendResult;
import io.github.cyphalj.transport.can.CanTransferCodec;
import io.github.cyphalj.transport.can.CyphalCanId;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.CyphalMessageNodeStatistics;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceHandler;
import io.github.cyphalj.transport.can.ServiceRequest;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Phase4CanFdRunner {
    private static final int JAVA_NODE_ID = 42;
    private static final int PEER_NODE_ID = 17;

    private Phase4CanFdRunner() {}

    public static void main(String[] args) throws Exception {
        String iface = args[0];
        Path bridge = Paths.get(args[1]);
        String mode = args[2];

        try (SocketCanFdDriver driver = new SocketCanFdDriver(bridge, iface, 256);
             CyphalMessageNode node = new CyphalMessageNode(driver, JAVA_NODE_ID, CanFrame.Format.FD)) {
            driver.open();
            if ("fd_msg_rx".equals(mode)) {
                runFdMsgRx(node);
            } else if ("fd_msg_tx".equals(mode)) {
                runFdMsgTx(node);
            } else if ("fd_svc_client".equals(mode)) {
                runFdSvcClient(node);
            } else if ("fd_svc_server".equals(mode)) {
                runFdSvcServer(node);
            } else if ("fd_anon_rx".equals(mode)) {
                runFdAnonRx(node);
            } else if ("fd_anon_tx".equals(mode)) {
                runFdAnonTx(driver);
            } else if ("fd_adversarial_rx".equals(mode)) {
                runFdAdversarialRx(driver);
            } else if ("fd_adversarial_tx".equals(mode)) {
                runFdAdversarialTx(driver);
            } else if ("fd_rollover_rx".equals(mode)) {
                runFdRolloverRx(node);
            } else if ("fd_rollover_tx".equals(mode)) {
                runFdRolloverTx(node);
            } else if ("fd_preempt_rx".equals(mode)) {
                runFdPreemptRx(node);
            } else if ("fd_xsub_preempt_tx".equals(mode)) {
                runFdXsubPreemptTx(driver);
            } else if ("fd_tid_policy_rx".equals(mode)) {
                runFdTidPolicyRx(driver);
            } else if ("fd_edge_rx".equals(mode)) {
                runFdEdgeRx(node);
            } else if ("fd_edge_tx".equals(mode)) {
                runFdEdgeTx(node);
            } else {
                throw new IllegalArgumentException("Unknown CAN FD mode: " + mode);
            }
        }
    }

    private static byte[] pattern(int len, int seed) {
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            out[i] = (byte) ((seed * 37 + i) & 0xFF);
        }
        return out;
    }

    private static void verifyPaddedPayload(byte[] got, byte[] expected, String label) {
        if (got.length < expected.length) {
            throw new AssertionError(label + ": payload shorter than expected " + got.length + " < " + expected.length);
        }
        if (!Arrays.equals(expected, Arrays.copyOf(got, expected.length))) {
            throw new AssertionError(label + ": payload prefix mismatch");
        }
        for (int i = expected.length; i < got.length; i++) {
            if (got[i] != 0) {
                throw new AssertionError(label + ": non-zero CAN FD padding at byte " + i);
            }
        }
    }

    private static void runFdMsgRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1400, rx::add);
        System.out.println("READY");
        System.out.flush();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.size() < 5 && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.size() < 5) Thread.sleep(2L);
        }
        if (rx.size() != 5) {
            throw new AssertionError("Expected 5 CAN FD messages, got " + rx.size());
        }
        int[] sizes = {10, 45, 63, 73, 150};
        for (int i = 0; i < 5; i++) {
            CyphalMessage m = rx.get(i);
            verifyPaddedPayload(m.getPayload(), pattern(sizes[i], i + 1), "fd_msg_rx[" + i + "]");
            if (m.getTransferId() != i) {
                throw new AssertionError("CAN FD RX TID mismatch at " + i);
            }
        }
        System.out.println("JAVA_CANFD_MSG_RX_OK count=5 sizes=10,45,63,73,150");
    }

    private static void runFdMsgTx(CyphalMessageNode node) {
        int[] sizes = {10, 45, 63, 73, 150};
        for (int i = 0; i < 5; i++) {
            MessagePublishResult res = node.publishMessage(1400, 2, pattern(sizes[i], i + 20));
            if (!res.isFullyAcceptedByDriver() || res.getTransferId() != i) {
                throw new AssertionError("CAN FD TX failed at " + i);
            }
        }
        System.out.println("JAVA_CANFD_MSG_TX_OK count=5 sizes=10,45,63,73,150");
    }

    private static void runFdSvcClient(CyphalMessageNode node) throws Exception {
        byte[] req = pattern(100, 5);
        ServiceCall call = node.callService(PEER_NODE_ID, 250, 3, req, TimeUnit.SECONDS.toNanos(10));
        if (!call.isFullyAcceptedByDriver() || call.getFrameCount() != 2) {
            throw new AssertionError("CAN FD service call TX failed or unexpected frame count: status="
                    + call.getStatus() + " frames=" + call.getFrameCount());
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!call.getResponse().isDone() && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (!call.getResponse().isDone()) Thread.sleep(2L);
        }
        ServiceResponse resp = call.getResponse().get(1, TimeUnit.SECONDS);
        verifyPaddedPayload(resp.getPayload(), pattern(80, 9), "fd_svc_client");
        if (resp.getTransferId() != call.getTransferId()) {
            throw new AssertionError("CAN FD service TID mismatch");
        }
        System.out.println("JAVA_CANFD_SVC_CLIENT_OK req=100 resp=80 tid=" + resp.getTransferId());
    }

    private static void runFdSvcServer(CyphalMessageNode node) throws InterruptedException {
        AtomicBoolean handled = new AtomicBoolean(false);
        node.registerService(251, new ServiceHandler() {
            @Override
            public byte[] handle(ServiceRequest req) {
                verifyPaddedPayload(req.getPayload(), pattern(90, 11), "fd_svc_server");
                if (req.getClientNodeId() != PEER_NODE_ID || req.getTransferId() != 6) {
                    throw new AssertionError("Unexpected CAN FD client/TID");
                }
                handled.set(true);
                return pattern(70, 15);
            }
        });
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!handled.get() && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (!handled.get()) Thread.sleep(2L);
        }
        if (!handled.get()) {
            throw new AssertionError("Timed out waiting for CAN FD service request");
        }
        System.out.println("JAVA_CANFD_SVC_SERVER_OK req=90 resp=70 tid=6");
    }
    private static void runFdAnonRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1401, rx::add);
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.isEmpty() && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.isEmpty()) Thread.sleep(2L);
        }
        if (rx.size() != 1) {
            throw new AssertionError("Expected 1 anonymous CAN FD message, got " + rx.size());
        }
        CyphalMessage m = rx.get(0);
        if (!m.isAnonymous() || m.getSourceNodeId() != -1 || !Arrays.equals(pattern(63, 31), m.getPayload())) {
            throw new AssertionError("Anonymous CAN FD RX mismatch");
        }
        System.out.println("JAVA_CANFD_ANON_RX_OK anon=true len=63");
    }

    private static void runFdAnonTx(SocketCanFdDriver driver) {
        try (CyphalMessageNode anon = CyphalMessageNode.anonymous(driver, CanFrame.Format.FD)) {
            MessagePublishResult res = anon.publishAnonymousMessage(1401, 2, 99, pattern(63, 41));
            if (!res.isFullyAcceptedByDriver() || res.getFrameCount() != 1) {
                throw new AssertionError("Anonymous CAN FD TX failed: " + res.getFailure());
            }
        }
        System.out.println("JAVA_CANFD_ANON_TX_OK len=63");
    }

    private static void runFdAdversarialRx(SocketCanFdDriver driver) throws InterruptedException {
        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .maximumTransferPayloadBytes(70)
                .build();
        try (CyphalMessageNode advNode = new CyphalMessageNode(driver, JAVA_NODE_ID, CanFrame.Format.FD,
                System::nanoTime, limits)) {
            List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
            advNode.subscribe(1402, rx::add);
            System.out.println("READY");
            System.out.flush();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (rx.isEmpty() && System.nanoTime() < deadline) {
                advNode.pollAvailable();
                if (rx.isEmpty()) Thread.sleep(2L);
            }
            if (rx.size() != 1) {
                throw new AssertionError("Expected 1 recovered CAN FD transfer, got " + rx.size());
            }
            CyphalMessage m = rx.get(0);
            if (m.getTransferId() != 9 || !Arrays.equals(pattern(70, 77), m.getPayload())) {
                throw new AssertionError("Recovered CAN FD payload mismatch: tid=" + m.getTransferId()
                        + " len=" + m.getPayload().length);
            }
            CyphalMessageNodeStatistics stats = advNode.getStatistics();
            if (stats.getMalformedFrames() < 4 || stats.getResourceLimitDrops() != 1
                    || stats.getDispatchedTransfers() != 1) {
                throw new AssertionError("Unexpected CAN FD adversarial counters: malformed="
                        + stats.getMalformedFrames() + " drops=" + stats.getResourceLimitDrops()
                        + " dispatched=" + stats.getDispatchedTransfers());
            }
            System.out.println("JAVA_CANFD_ADVERSARIAL_RX_OK malformed=" + stats.getMalformedFrames()
                    + " resource_drops=" + stats.getResourceLimitDrops() + " dispatched=1");
        }
    }

    private static void runFdRolloverRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1406, rx::add);
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.size() < 35 && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.size() < 35) Thread.sleep(2L);
        }
        if (rx.size() != 35) {
            throw new AssertionError("Expected 35 FD rollover transfers, got " + rx.size());
        }
        for (int i = 0; i < 35; i++) {
            int len = (i % 2 == 0) ? 12 : 80;
            CyphalMessage m = rx.get(i);
            if (m.getTransferId() != (i & 31)) {
                throw new AssertionError("FD rollover TID mismatch at " + i + ": " + m.getTransferId());
            }
            verifyPaddedPayload(m.getPayload(), pattern(len, i), "fd_rollover_rx[" + i + "]");
        }
        System.out.println("JAVA_CANFD_ROLLOVER_RX_OK count=35");
    }

    private static void runFdRolloverTx(CyphalMessageNode node) {
        for (int i = 0; i < 35; i++) {
            int len = (i % 2 == 0) ? 12 : 80;
            MessagePublishResult res = node.publishMessage(1406, 4, pattern(len, i));
            if (!res.isFullyAcceptedByDriver() || res.getTransferId() != (i & 31)) {
                throw new AssertionError("FD rollover TX mismatch at " + i);
            }
        }
        System.out.println("JAVA_CANFD_ROLLOVER_TX_OK count=35");
    }

    private static void runFdPreemptRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1403, rx::add);
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.size() < 2 && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.size() < 2) Thread.sleep(2L);
        }
        if (rx.size() != 2) {
            throw new AssertionError("Expected 2 CAN FD preemption transfers, got " + rx.size());
        }
        if (rx.get(0).getTransferId() != 0 || rx.get(0).getPriority() != 6) {
            throw new AssertionError("Expected FD tid=0 (prio=6) first, got tid=" + rx.get(0).getTransferId());
        }
        verifyPaddedPayload(rx.get(0).getPayload(), pattern(140, 42), "fd_preempt_low");
        if (rx.get(1).getTransferId() != 1 || rx.get(1).getPriority() != 1) {
            throw new AssertionError("Expected FD tid=1 (prio=1) second, got tid=" + rx.get(1).getTransferId());
        }
        verifyPaddedPayload(rx.get(1).getPayload(), pattern(80, 99), "fd_preempt_high");
        System.out.println("JAVA_CANFD_PREEMPT_RX_OK order=tid0(prio6,140B),tid1(prio1,80B)");
    }

    private static void runFdXsubPreemptTx(SocketCanFdDriver driver) throws InterruptedException {
        int lowId = CyphalCanId.message(6, 1403, JAVA_NODE_ID, false).toCanIdentifier();
        int highId = CyphalCanId.message(1, 1404, JAVA_NODE_ID, false).toCanIdentifier();
        List<CanFrame> lowFrames = CanTransferCodec.encode(lowId, CanFrame.Format.FD, pattern(140, 42), 0);
        List<CanFrame> highFrames = CanTransferCodec.encode(highId, CanFrame.Format.FD, pattern(80, 99), 0);
        if (driver.send(lowFrames.get(0)) != CanSendResult.SENT) {
            throw new AssertionError("Failed sending low FD SOF");
        }
        Thread.sleep(5L);
        for (CanFrame hf : highFrames) {
            if (driver.send(hf) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending high FD frame");
            }
            Thread.sleep(2L);
        }
        Thread.sleep(5L);
        for (int i = 1; i < lowFrames.size(); i++) {
            if (driver.send(lowFrames.get(i)) != CanSendResult.SENT) {
                throw new AssertionError("Failed sending resumed low FD frame " + i);
            }
            Thread.sleep(2L);
        }
        System.out.println("JAVA_CANFD_XSUB_PREEMPT_TX_OK low=1403(140B,prio6) high=1404(80B,prio1)");
    }

    private static void runFdTidPolicyRx(SocketCanFdDriver driver) throws InterruptedException {
        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(TimeUnit.MILLISECONDS.toNanos(200))
                .incompleteTransferTimeoutNanos(TimeUnit.MILLISECONDS.toNanos(200))
                .build();
        try (CyphalMessageNode tidNode = new CyphalMessageNode(driver, JAVA_NODE_ID,
                CanFrame.Format.FD, System::nanoTime, limits)) {
            List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
            tidNode.subscribe(1405, rx::add);
            System.out.println("READY");
            System.out.flush();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (rx.size() < 7 && System.nanoTime() < deadline) {
                tidNode.pollAvailable();
                if (rx.size() < 7) Thread.sleep(2L);
            }
            int[] expected = {0, 15, 0, 16, 31, 31, 0};
            if (rx.size() != expected.length) {
                throw new AssertionError("FD TID policy expected 7 transfers, got " + rx.size());
            }
            for (int i = 0; i < expected.length; i++) {
                if (rx.get(i).getTransferId() != expected[i]) {
                    throw new AssertionError("FD TID policy mismatch at " + i);
                }
            }
            CyphalMessageNodeStatistics stats = tidNode.getStatistics();
            if (stats.getStaleTransfers() != 2 || stats.getDuplicateTransfers() != 1) {
                throw new AssertionError("FD expected stale=2 dup=1, got stale="
                        + stats.getStaleTransfers() + " dup=" + stats.getDuplicateTransfers());
            }
            System.out.println("JAVA_CANFD_TID_POLICY_RX_OK accepted=0,15,0,16,31,31,0 stale=2 dup=1");
        }
    }

    private static void runFdEdgeRx(CyphalMessageNode node) throws InterruptedException {
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        node.subscribe(1407, rx::add);
        System.out.println("READY");
        System.out.flush();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (rx.size() < 4 && System.nanoTime() < deadline) {
            node.pollAvailable();
            if (rx.size() < 4) Thread.sleep(2L);
        }
        if (rx.size() != 4) {
            throw new AssertionError("Expected 4 FD edge boundary messages, got " + rx.size());
        }
        int[] sizes = {0, 1, 63, 64};
        for (int i = 0; i < 4; i++) {
            verifyPaddedPayload(rx.get(i).getPayload(), pattern(sizes[i], i + 5), "fd_edge_rx[" + i + "]");
            if (rx.get(i).getTransferId() != i) {
                throw new AssertionError("FD edge TID mismatch at " + i);
            }
        }
        System.out.println("JAVA_CANFD_EDGE_RX_OK sizes=0,1,63,64");
    }

    private static void runFdEdgeTx(CyphalMessageNode node) {
        int[] sizes = {0, 1, 63, 64};
        for (int i = 0; i < 4; i++) {
            MessagePublishResult res = node.publishMessage(1407, 2, pattern(sizes[i], i + 15));
            if (!res.isFullyAcceptedByDriver() || res.getTransferId() != i) {
                throw new AssertionError("FD edge TX failed at " + i);
            }
        }
        System.out.println("JAVA_CANFD_EDGE_TX_OK sizes=0,1,63,64");
    }

    private static void runFdAdversarialTx(SocketCanFdDriver driver) throws InterruptedException {
        int canId = CyphalCanId.message(3, 1402, JAVA_NODE_ID, false).toCanIdentifier();
        // 1. 0-byte empty FD frame
        driver.send(new CanFrame(canId, true, CanFrame.Format.FD, new byte[0], 0L));
        // 2. Bad CRC multi-frame FD transfer on TID=1
        List<CanFrame> badCrc = CanTransferCodec.encode(canId, CanFrame.Format.FD, pattern(80, 7), 1);
        byte[] lastBad = Arrays.copyOf(badCrc.get(1).getData(), badCrc.get(1).getData().length);
        lastBad[0] = (byte) (lastBad[0] ^ 0xFF);
        driver.send(badCrc.get(0));
        driver.send(new CanFrame(canId, true, CanFrame.Format.FD, lastBad, 0L));
        // 3. SOF with toggle=0 on TID=2
        byte[] badTog = Arrays.copyOf(badCrc.get(0).getData(), 64);
        badTog[63] = (byte) ((badTog[63] & ~0x20 & ~0x1F) | 2);
        driver.send(new CanFrame(canId, true, CanFrame.Format.FD, badTog, 0L));
        Thread.sleep(5L);
        // 4. Valid 70-byte multi-frame FD transfer on TID=9
        for (CanFrame f : CanTransferCodec.encode(canId, CanFrame.Format.FD, pattern(70, 77), 9)) {
            driver.send(f);
            Thread.sleep(2L);
        }
        System.out.println("JAVA_CANFD_ADVERSARIAL_TX_OK recovered_tid=9 len=70");
    }
}
