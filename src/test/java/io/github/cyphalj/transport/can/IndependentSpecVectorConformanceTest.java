package io.github.cyphalj.transport.can;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * Verifies Cyphal-J CAN identifiers, framing, CRC-16, and node RX handling against
 * independently generated libcanard v4.0.0 (d362f195) and Cyphal v1.0 specification vectors.
 */
class IndependentSpecVectorConformanceTest {

    @Test
    void verifyAllIndependentLibcanardAndSpecVectors() throws Exception {
        InputStream stream = IndependentSpecVectorConformanceTest.class
                .getResourceAsStream("/spec-vectors/cyphal-v1-can-vectors.tsv");
        assertTrue(stream != null, "Missing /spec-vectors/cyphal-v1-can-vectors.tsv");

        int checkedCount = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("id\t")) {
                    continue;
                }
                String[] cols = line.split("\t", -1);
                assertEquals(14, cols.length, "Unexpected TSV column count for line: " + line);

                String id = cols[0];
                String kind = cols[3];
                String outcome = cols[4];

                if ("ACCEPT".equals(outcome)) {
                    verifyAcceptVector(id, kind, cols);
                } else {
                    verifyRejectVector(id, kind, outcome, cols);
                }
                checkedCount++;
            }
        }
        assertTrue(checkedCount >= 22, "Expected at least 22 independent golden vectors, got " + checkedCount);
    }

    private static void verifyAcceptVector(String id, String kind, String[] cols) {
        int prio = Integer.parseInt(cols[5]);
        int portId = Integer.parseInt(cols[6]);
        int srcNode = Integer.parseInt(cols[7]);
        int dstNode = Integer.parseInt(cols[8]);
        String role = cols[9];
        boolean anon = "1".equals(cols[10]);
        int tid = Integer.parseInt(cols[11]);
        byte[] payload = "-".equals(cols[12]) ? new byte[0] : hexToBytes(cols[12]);
        List<CanFrame> libcanardFrames = parseFrames(cols[13]);

        CyphalCanId expectedCanId = "MESSAGE".equals(kind)
                ? CyphalCanId.message(prio, portId, srcNode, anon)
                : CyphalCanId.service(prio, portId, dstNode, srcNode, CyphalCanId.ServiceRole.valueOf(role));

        // 1. Verify exact byte-for-byte wire match on TX against libcanard v4.0.0.
        List<CanFrame> javaFrames = CanTransferCodec.encode(
                expectedCanId.toCanIdentifier(), CanFrame.Format.CLASSIC, payload, tid);
        assertEquals(libcanardFrames.size(), javaFrames.size(), id + ": frame count mismatch");
        for (int i = 0; i < libcanardFrames.size(); i++) {
            assertEquals(libcanardFrames.get(i).getIdentifier(), javaFrames.get(i).getIdentifier(),
                    id + ": CAN ID mismatch at frame " + i);
            assertArrayEquals(libcanardFrames.get(i).getData(), javaFrames.get(i).getData(),
                    id + ": frame bytes mismatch vs libcanard at frame " + i);
        }

        // 2. Verify CyphalCanId + CanTransferCodec RX decode of libcanard frames.
        CyphalCanId parsedId = CyphalCanId.fromFrame(libcanardFrames.get(0));
        assertEquals(expectedCanId, parsedId, id + ": decoded CAN ID mismatch");
        CanTransferCodec.Transfer decoded = CanTransferCodec.decode(libcanardFrames);
        assertEquals(tid, decoded.getTransferId(), id + ": TID mismatch");
        assertArrayEquals(payload, decoded.getPayload(), id + ": decoded payload mismatch");

        // 3. Verify CyphalMessageNode RX acceptance for messages and service requests.
        if ("MESSAGE".equals(kind) || "REQUEST".equals(role)) {
            int localNode = "MESSAGE".equals(kind) ? 120 : dstNode;
            AtomicLong clock = new AtomicLong(1_000_000_000L);
            InMemoryCanBus bus = new InMemoryCanBus();
            CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
            InMemoryCanDriver injector = bus.createDriver(caps, 128, false);
            InMemoryCanDriver rxDriver = bus.createDriver(caps, 128, false);
            injector.open();
            rxDriver.open();

            try (CyphalMessageNode node = new CyphalMessageNode(rxDriver, localNode, CanFrame.Format.CLASSIC,
                         clock::get, CyphalMessageNodeLimits.defaults())) {
                List<byte[]> gotPayloads = new ArrayList<byte[]>();
                List<Integer> gotTids = new ArrayList<Integer>();
                List<Boolean> gotAnon = new ArrayList<Boolean>();
                List<Integer> gotSources = new ArrayList<Integer>();

                if ("MESSAGE".equals(kind)) {
                    node.subscribe(portId, new java.util.function.Consumer<CyphalMessage>() {
                        @Override
                        public void accept(CyphalMessage m) {
                            gotPayloads.add(m.getPayload());
                            gotTids.add(m.getTransferId());
                            gotAnon.add(m.isAnonymous());
                            gotSources.add(m.getSourceNodeId());
                        }
                    });
                } else {
                    node.registerService(portId, new ServiceHandler() {
                        @Override
                        public byte[] handle(ServiceRequest r) {
                            gotPayloads.add(r.getPayload());
                            gotTids.add(r.getTransferId());
                            gotAnon.add(false);
                            gotSources.add(r.getClientNodeId());
                            return new byte[] {1};
                        }
                    });
                }

                for (CanFrame f : libcanardFrames) {
                    assertEquals(CanSendResult.SENT, injector.send(f));
                }
                node.pollAvailable();
                assertEquals(1, gotPayloads.size(), id + ": expected node RX dispatch");
                assertArrayEquals(payload, gotPayloads.get(0), id + ": node payload mismatch");
                assertEquals(tid, gotTids.get(0), id + ": node TID mismatch");
                assertEquals(anon, gotAnon.get(0), id + ": node anon flag mismatch");
                assertEquals(anon ? -1 : srcNode, gotSources.get(0), id + ": node source mismatch");
            }
        }
    }

    private static void verifyRejectVector(String id, String kind, String outcome, String[] cols) {
        int portId = Integer.parseInt(cols[6]);
        int localNode = Integer.parseInt(cols[8]);
        List<CanFrame> frames = parseFrames(cols[13]);

        if ("REJECT_ALL".equals(outcome)) {
            assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromFrame(frames.get(0)),
                    id + ": CyphalCanId should reject");
        } else if ("REJECT_TRANSFER".equals(outcome)) {
            assertThrows(IllegalArgumentException.class, () -> CanTransferCodec.decode(frames),
                    id + ": CanTransferCodec should reject");
        }

        // In every reject case, CyphalMessageNode must never dispatch any message or invoke service handler.
        AtomicLong clock = new AtomicLong(1_000_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(32);
        InMemoryCanDriver injector = bus.createDriver(caps, 32, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 32, false);
        injector.open();
        rxDriver.open();

        try (CyphalMessageNode node = new CyphalMessageNode(rxDriver, localNode, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> delivered = new ArrayList<byte[]>();
            if ("MESSAGE".equals(kind)) {
                node.subscribe(portId, new java.util.function.Consumer<CyphalMessage>() {
                    @Override
                    public void accept(CyphalMessage m) {
                        delivered.add(m.getPayload());
                    }
                });
            } else {
                node.registerService(portId, new ServiceHandler() {
                    @Override
                    public byte[] handle(ServiceRequest r) {
                        delivered.add(r.getPayload());
                        return new byte[] {1};
                    }
                });
            }
            for (CanFrame f : frames) {
                assertEquals(CanSendResult.SENT, injector.send(f));
            }
            node.pollAvailable();
            assertTrue(delivered.isEmpty(), id + ": CyphalMessageNode must reject without dispatch");
            CyphalMessageNodeStatistics stats = node.getStatistics();
            assertTrue(stats.getMalformedFrames() > 0 || stats.getIgnoredFrames() > 0,
                    id + ": expected observable reject counter");
            assertFalse(stats.getDispatchedTransfers() > 0 || stats.getServiceRequestsReceived() > 0,
                    id + ": unexpected transfer acceptance");
        }
    }

    private static List<CanFrame> parseFrames(String csv) {
        String[] parts = csv.split(";");
        List<CanFrame> out = new ArrayList<CanFrame>(parts.length);
        for (String p : parts) {
            int hash = p.indexOf('#');
            assertTrue(hash > 0, "Invalid frame format: " + p);
            int canId = (int) Long.parseLong(p.substring(0, hash), 16);
            String dataHex = p.substring(hash + 1);
            byte[] data = dataHex.isEmpty() ? new byte[0] : hexToBytes(dataHex);
            out.add(new CanFrame(canId, true, CanFrame.Format.CLASSIC, data, -1L));
        }
        return out;
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
