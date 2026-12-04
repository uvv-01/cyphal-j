package io.github.cyphalj.interop;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.MessagePublishResult;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Step 3.9 Java interoperability runner exercising {@link CyphalMessageNode} over Linux SocketCAN.
 */
public final class InteroperabilityRunner {
    private static final int JAVA_NODE_ID = 42;
    private static final int PEER_NODE_ID = 17;
    private static final int SUBJECT_ID = 1234;

    private InteroperabilityRunner() {}

    public static void main(String[] args) throws Exception {
        String testCase = null;
        String iface = "vcan0";
        String bridgePath = null;
        long timeoutMs = 10000L;

        for (int i = 0; i + 1 < args.length; i += 2) {
            if ("--case".equals(args[i])) {
                testCase = args[i + 1];
            } else if ("--iface".equals(args[i])) {
                iface = args[i + 1];
            } else if ("--bridge".equals(args[i])) {
                bridgePath = args[i + 1];
            } else if ("--timeout-ms".equals(args[i])) {
                timeoutMs = Long.parseLong(args[i + 1]);
            } else {
                throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        if (testCase == null || bridgePath == null) {
            throw new IllegalArgumentException("Usage: InteroperabilityRunner --case A|B|C|D --bridge <path> [--iface vcan0]");
        }

        Path bridge = Paths.get(bridgePath);
        try (SocketCanDriver driver = new SocketCanDriver(bridge, iface, 256);
             CyphalMessageNode node = new CyphalMessageNode(driver, JAVA_NODE_ID, CanFrame.Format.CLASSIC)) {
            driver.open();
            if ("A".equals(testCase)) {
                runRxCase(node, 2, 0, hexToBytes("1122334455"), "A", timeoutMs);
            } else if ("B".equals(testCase)) {
                runTxCase(node, 3, 1, hexToBytes("A1B2C3D4E5F607"), "B");
            } else if ("C".equals(testCase)) {
                runRxCase(node, 4, 3, hexToBytes("0102030405060708090A0B0C0D0E0F10111213"), "C", timeoutMs);
            } else if ("D".equals(testCase)) {
                runTxCase(node, 5, 4, hexToBytes("101112131415161718191A1B1C1D1E1F20212223"), "D");
            } else {
                throw new IllegalArgumentException("Unsupported --case: " + testCase);
            }
        }
    }

    private static void runRxCase(CyphalMessageNode node, int expectedPriority, int expectedTransferId,
                                  byte[] expectedPayload, String label, long timeoutMs) throws InterruptedException {
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_ID, received::add);
        System.out.println("READY");
        System.out.flush();

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (received.isEmpty() && System.nanoTime() < deadline) {
            node.poll();
            if (received.isEmpty()) {
                Thread.sleep(5L);
            }
        }
        if (received.size() != 1) {
            throw new AssertionError("Case " + label + " expected 1 message, got " + received.size());
        }
        CyphalMessage msg = received.get(0);
        if (msg.getSubjectId() != SUBJECT_ID
                || msg.getSourceNodeId() != PEER_NODE_ID
                || msg.getPriority() != expectedPriority
                || msg.getTransferId() != expectedTransferId
                || msg.isAnonymous()
                || !Arrays.equals(expectedPayload, msg.getPayload())) {
            throw new AssertionError(String.format(
                    "Case %s mismatch: subject=%d source=%d priority=%d tid=%d anon=%s payload=%s",
                    label, msg.getSubjectId(), msg.getSourceNodeId(), msg.getPriority(),
                    msg.getTransferId(), msg.isAnonymous(), bytesToHex(msg.getPayload())));
        }
        System.out.printf("JAVA_RX_OK case=%s subject_id=%d source_node_id=%d priority=%d transfer_id=%d payload_len=%d payload=%s%n",
                label, msg.getSubjectId(), msg.getSourceNodeId(), msg.getPriority(),
                msg.getTransferId(), msg.getPayload().length, bytesToHex(msg.getPayload()));
        System.out.flush();
    }

    private static void runTxCase(CyphalMessageNode node, int priority, int expectedFrameCount,
                                  byte[] payload, String label) {
        MessagePublishResult result = node.publishMessage(SUBJECT_ID, priority, payload);
        if (!result.isFullyAcceptedByDriver()
                || result.getFrameCount() != expectedFrameCount
                || result.getAcceptedFrameCount() != expectedFrameCount
                || result.getTransferId() != 0) {
            throw new AssertionError(String.format(
                    "Case %s publish failed: fullyAccepted=%s frames=%d/%d tid=%d failure=%s",
                    label, result.isFullyAcceptedByDriver(), result.getAcceptedFrameCount(),
                    result.getFrameCount(), result.getTransferId(), result.getFailure()));
        }
        System.out.printf("JAVA_TX_OK case=%s node_id=%d subject_id=%d priority=%d transfer_id=%d frames=%d payload_len=%d payload=%s%n",
                label, JAVA_NODE_ID, SUBJECT_ID, priority, result.getTransferId(),
                result.getFrameCount(), payload.length, bytesToHex(payload));
        System.out.flush();
    }

    private static byte[] hexToBytes(String hex) {
        byte[] result = new byte[hex.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            result[i] = (byte) ((hi << 4) | lo);
        }
        return result;
    }

    private static String bytesToHex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString().toUpperCase();
    }
}
