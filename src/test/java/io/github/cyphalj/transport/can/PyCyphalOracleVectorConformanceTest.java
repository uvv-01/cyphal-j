package io.github.cyphalj.transport.can;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import io.github.cyphalj.transport.can.CyphalMessageNodeStatistics;
import org.junit.jupiter.api.Test;

/**
 * Verifies Cyphal-J wire compatibility against independently generated vectors from
 * pinned OpenCyphal PyCyphal (v1.27.1) across Classic CAN and CAN FD.
 */
class PyCyphalOracleVectorConformanceTest {

    @Test
    void verifyAllIndependentPyCyphalClassicAndFdVectors() throws Exception {
        InputStream stream = PyCyphalOracleVectorConformanceTest.class
                .getResourceAsStream("/spec-vectors/pycyphal-v1-can-vectors.tsv");
        assertTrue(stream != null, "Missing /spec-vectors/pycyphal-v1-can-vectors.tsv");

        int checked = 0;
        AtomicLong rollClock = new AtomicLong(1_000_000L);
        InMemoryCanBus rollBus = new InMemoryCanBus();
        InMemoryCanDriver rollRaw = rollBus.createDriver(CanDriverCapabilities.classicCan(32), 32, false);
        InMemoryCanDriver rollRxDrv = rollBus.createDriver(CanDriverCapabilities.classicCan(32), 32, false);
        rollRaw.open();
        rollRxDrv.open();
        List<Integer> rolloverTids = new ArrayList<Integer>();

        try (CyphalMessageNode rollRx = new CyphalMessageNode(rollRxDrv, 90, CanFrame.Format.CLASSIC,
                rollClock::get, CyphalMessageNodeLimits.defaults())) {
            rollRx.subscribe(2100, m -> rolloverTids.add(m.getTransferId()));

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty() || line.startsWith("#") || line.startsWith("id	")) {
                        continue;
                    }
                    String[] cols = line.split("	", -1);
                    assertEquals(14, cols.length, "Unexpected TSV columns: " + line);

                    String id = cols[0];
                    String kind = cols[3];
                    CanFrame.Format format = CanFrame.Format.valueOf(cols[4]);
                    int prio = Integer.parseInt(cols[5]);
                    int portId = Integer.parseInt(cols[6]);
                    int srcNode = Integer.parseInt(cols[7]);
                    int dstNode = Integer.parseInt(cols[8]);
                    String role = cols[9];
                    boolean anon = "1".equals(cols[10]);
                    int tid = Integer.parseInt(cols[11]);
                    byte[] payload = "-".equals(cols[12]) ? new byte[0] : hexToBytes(cols[12]);
                    List<CanFrame> pycFrames = parseFrames(cols[13]);

                    CyphalCanId expectedCanId = "MESSAGE".equals(kind)
                            ? CyphalCanId.message(prio, portId, srcNode, anon)
                            : CyphalCanId.service(prio, portId, dstNode, srcNode, CyphalCanId.ServiceRole.valueOf(role));

                    // 1. Exact wire match between PyCyphal 1.27.1 and Cyphal-J TX encoder.
                    List<CanFrame> javaFrames = CanTransferCodec.encode(
                            expectedCanId.toCanIdentifier(), format, payload, tid);
                    assertEquals(pycFrames.size(), javaFrames.size(), id + ": frame count mismatch");
                    for (int i = 0; i < pycFrames.size(); i++) {
                        assertEquals(pycFrames.get(i).getIdentifier(), javaFrames.get(i).getIdentifier(),
                                id + ": CAN ID mismatch at frame " + i);
                        assertEquals(pycFrames.get(i).getFormat(), javaFrames.get(i).getFormat(),
                                id + ": format mismatch at frame " + i);
                        assertArrayEquals(pycFrames.get(i).getData(), javaFrames.get(i).getData(),
                                id + ": wire bytes mismatch vs PyCyphal at frame " + i);
                    }

                    // 2. Decode PyCyphal wire frames via CyphalCanId + CanTransferCodec.
                    CyphalCanId parsedId = CyphalCanId.fromFrame(pycFrames.get(0));
                    assertEquals(expectedCanId, parsedId, id + ": decoded CAN ID mismatch");
                    CanTransferCodec.Transfer decoded = CanTransferCodec.decode(pycFrames);
                    assertEquals(tid, decoded.getTransferId(), id + ": TID mismatch");
                    assertTrue(decoded.getPayload().length >= payload.length, id + ": decoded payload shorter");
                    assertArrayEquals(payload, Arrays.copyOf(decoded.getPayload(), payload.length), id + ": prefix mismatch");
                    for (int i = payload.length; i < decoded.getPayload().length; i++) {
                        assertEquals(0, decoded.getPayload()[i], id + ": non-zero DLC padding at " + i);
                    }

                    // 3. End-to-end node RX verification.
                    verifyNodeRx(id, kind, format, portId, dstNode, role, anon, tid, payload, pycFrames);

                    if (id.startsWith("PYC-CL-ROLL-")) {
                        rollClock.addAndGet(1_000L);
                        for (CanFrame f : pycFrames) rollRaw.send(f);
                        rollRx.pollAvailable();
                    }
                    checked++;
                }
            }
        }
        assertEquals(Arrays.asList(30, 31, 0, 1), rolloverTids);
        assertEquals(29, checked, "Expected all 29 PyCyphal golden vectors");
    }


    @Test
    void verifyPyCyphalNegativeAndRejectionVectors() throws Exception {
        InputStream stream = PyCyphalOracleVectorConformanceTest.class
                .getResourceAsStream("/spec-vectors/pycyphal-v1-can-negative-vectors.tsv");
        assertTrue(stream != null, "Missing /spec-vectors/pycyphal-v1-can-negative-vectors.tsv");

        int checked = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("id\t")) {
                    continue;
                }
                String[] cols = line.split("\t", -1);
                assertEquals(12, cols.length, "Unexpected negative TSV columns: " + line);

                String id = cols[0];
                String kind = cols[2];
                CanFrame.Format format = CanFrame.Format.valueOf(cols[3]);
                int portId = Integer.parseInt(cols[5]);
                int dstNode = Integer.parseInt(cols[7]);
                String expectedCounter = cols[9];
                int expectedAccepted = Integer.parseInt(cols[10]);
                List<CanFrame> frames = parseFrames(cols[11]);

                AtomicLong clock = new AtomicLong(1_000_000L);
                InMemoryCanBus bus = new InMemoryCanBus();
                CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
                InMemoryCanDriver raw = bus.createDriver(caps, 64, false);
                InMemoryCanDriver rxDrv = bus.createDriver(caps, 64, false);
                raw.open();
                rxDrv.open();
                int localNodeId = ("SERVICE".equals(kind) && dstNode >= 0) ? dstNode : 90;

                try (CyphalMessageNode node = new CyphalMessageNode(
                        rxDrv, localNodeId, format, clock::get, CyphalMessageNodeLimits.defaults())) {
                    List<CyphalMessage> messages = new ArrayList<CyphalMessage>();
                    List<ServiceRequest> requests = new ArrayList<ServiceRequest>();
                    if ("MESSAGE".equals(kind)) {
                        node.subscribe(portId, messages::add);
                    } else {
                        node.registerService(portId, req -> {
                            requests.add(req);
                            return new byte[] { 1 };
                        });
                    }
                    for (CanFrame f : frames) {
                        clock.addAndGet(1_000L);
                        raw.send(f);
                    }
                    node.pollAvailable();

                    int accepted = "MESSAGE".equals(kind) ? messages.size() : requests.size();
                    assertEquals(expectedAccepted, accepted, id + ": accepted transfer count mismatch");
                    CyphalMessageNodeStatistics stats = node.getStatistics();
                    if ("MALFORMED".equals(expectedCounter)) {
                        assertTrue(stats.getMalformedFrames() >= 1, id + ": expected malformedFrames >= 1, got " + stats.getMalformedFrames());
                        if ("SERVICE".equals(kind) && !id.contains("RESERVED-BIT")) {
                            assertTrue(stats.getServiceMalformedFrames() >= 1,
                                    id + ": expected serviceMalformedFrames >= 1, got " + stats.getServiceMalformedFrames());
                        }
                    } else if ("DUPLICATE".equals(expectedCounter)) {
                        assertEquals(1L, stats.getDuplicateTransfers(), id + ": expected duplicateTransfers == 1");
                    } else {
                        throw new AssertionError("Unknown expected_counter: " + expectedCounter);
                    }
                }
                checked++;
            }
        }
        assertEquals(14, checked, "Expected all 14 PyCyphal negative/diff vectors");
    }

    private static void verifyNodeRx(String id, String kind, CanFrame.Format format, int portId, int dstNode,
                                     String role, boolean anon, int tid, byte[] expectedPayload,
                                     List<CanFrame> wireFrames) {
        AtomicLong clock = new AtomicLong(1_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
        InMemoryCanDriver raw = bus.createDriver(caps, 64, false);
        InMemoryCanDriver rxDrv = bus.createDriver(caps, 64, false);
        raw.open();
        rxDrv.open();

        int localNodeId = ("SERVICE".equals(kind) && dstNode >= 0) ? dstNode : 99;
        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .maximumTransferPayloadBytes(expectedPayload.length)
                .build();

        try (CyphalMessageNode node = new CyphalMessageNode(rxDrv, localNodeId, format, clock::get, limits)) {
            if ("MESSAGE".equals(kind)) {
                List<CyphalMessage> delivered = new ArrayList<CyphalMessage>();
                node.subscribe(portId, delivered::add);
                for (CanFrame f : wireFrames) raw.send(f);
                node.pollAvailable();
                assertEquals(1, delivered.size(), id + ": expected 1 delivered message");
                assertEquals(anon, delivered.get(0).isAnonymous(), id + ": anonymous flag mismatch");
                assertEquals(tid, delivered.get(0).getTransferId(), id + ": message TID mismatch");
                assertArrayEquals(expectedPayload, delivered.get(0).getPayload(), id + ": message payload mismatch");
            } else if ("REQUEST".equals(role)) {
                List<ServiceRequest> requests = new ArrayList<ServiceRequest>();
                node.registerService(portId, req -> {
                    requests.add(req);
                    return new byte[] { 1 };
                });
                for (CanFrame f : wireFrames) raw.send(f);
                node.pollAvailable();
                assertEquals(1, requests.size(), id + ": expected 1 service request");
                assertEquals(tid, requests.get(0).getTransferId(), id + ": request TID mismatch");
                assertArrayEquals(expectedPayload, requests.get(0).getPayload(), id + ": request payload mismatch");
            }
        }
    }

    private static List<CanFrame> parseFrames(String csv) {
        String[] parts = csv.split(";");
        List<CanFrame> out = new ArrayList<CanFrame>(parts.length);
        for (String part : parts) {
            CanFrame.Format fmt = part.contains("##") ? CanFrame.Format.FD : CanFrame.Format.CLASSIC;
            String sep = fmt == CanFrame.Format.FD ? "##" : "#";
            int idx = part.indexOf(sep);
            int canId = (int) Long.parseLong(part.substring(0, idx), 16);
            byte[] data = hexToBytes(part.substring(idx + sep.length()));
            out.add(new CanFrame(canId, true, fmt, data, -1));
        }
        return out;
    }

    private static byte[] hexToBytes(String hex) {
        if (hex.isEmpty()) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
