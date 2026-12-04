package io.github.cyphalj.conformance.fd;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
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
}
