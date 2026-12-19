package io.github.cyphalj.transport.can;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class CyphalNormativeAndStressTest {

    private static byte[] patternPayload(int length, int seed) {
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte) ((seed * 31 + i) & 0xFF);
        }
        return data;
    }

    @Test
    void sustainedTransferIdRolloverAcross75MessageAndServiceTransfers() throws Exception {
        AtomicLong clock = new AtomicLong(1_000_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(256);
        InMemoryCanDriver nodeADriver = bus.createDriver(caps, 256, false);
        InMemoryCanDriver nodeBDriver = bus.createDriver(caps, 256, false);
        nodeADriver.open();
        nodeBDriver.open();

        try (CyphalMessageNode nodeA = new CyphalMessageNode(nodeADriver, 11, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults());
             CyphalMessageNode nodeB = new CyphalMessageNode(nodeBDriver, 22, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<CyphalMessage> messages = new ArrayList<CyphalMessage>();
            nodeB.subscribe(2100, messages::add);
            nodeB.registerService(75, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    byte[] req = request.getPayload();
                    byte[] resp = new byte[req.length];
                    for (int i = 0; i < req.length; i++) {
                        resp[i] = (byte) (req[i] ^ 0x5A);
                    }
                    return resp;
                }
            });

            for (int i = 0; i < 75; i++) {
                byte[] msgPayload = patternPayload((i % 2 == 0) ? 7 : 17, i);
                MessagePublishResult pub = nodeA.publishMessage(2100, i % 8, msgPayload);
                assertTrue(pub.isFullyAcceptedByDriver());
                assertEquals(i & 0x1F, pub.getTransferId());

                nodeB.pollAvailable();
                assertEquals(i + 1, messages.size());
                assertEquals(i & 0x1F, messages.get(i).getTransferId());
                assertArrayEquals(msgPayload, messages.get(i).getPayload());

                byte[] reqPayload = patternPayload((i % 3 == 0) ? 5 : 15, i + 100);
                ServiceCall call = nodeA.callService(22, 75, i % 8, reqPayload, 5_000_000_000L);
                assertTrue(call.isFullyAcceptedByDriver());
                assertEquals(i & 0x1F, call.getTransferId());

                nodeB.pollAvailable();
                nodeA.pollAvailable();
                ServiceResponse resp = call.getResponse().get(1, TimeUnit.SECONDS);
                assertEquals(i & 0x1F, resp.getTransferId());
                byte[] expected = new byte[reqPayload.length];
                for (int j = 0; j < reqPayload.length; j++) {
                    expected[j] = (byte) (reqPayload[j] ^ 0x5A);
                }
                assertArrayEquals(expected, resp.getPayload());
            }
            assertEquals(0, nodeA.getStatistics().getPendingServiceRequests());
        }
    }

    @Test
    void payloadSizeBoundariesEmpty7B8BAndLargeMultiFrameRoundTrip() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(512);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 512, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 512, false);
        txDriver.open();
        rxDriver.open();

        int[] sizes = new int[] {0, 1, 7, 8, 14, 21, 256};
        try (CyphalMessageNode tx = new CyphalMessageNode(txDriver, 5, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults());
             CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 6, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> received = new ArrayList<byte[]>();
            rx.subscribe(3000, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });

            for (int i = 0; i < sizes.length; i++) {
                byte[] payload = patternPayload(sizes[i], i + 1);
                MessagePublishResult res = tx.publishMessage(3000, 3, payload);
                assertTrue(res.isFullyAcceptedByDriver());
                if (sizes[i] <= 7) {
                    assertEquals(1, res.getFrameCount(), "0..7 bytes must fit in single Classic CAN frame");
                } else {
                    assertTrue(res.getFrameCount() >= 2, "8+ bytes must use multi-frame Classic CAN transfer");
                }
                rx.pollAvailable();
            }

            assertEquals(sizes.length, received.size());
            for (int i = 0; i < sizes.length; i++) {
                assertArrayEquals(patternPayload(sizes[i], i + 1), received.get(i));
            }
        }
    }

    @Test
    void driverClosedAndReopenedMidStreamRecoversCleanlyWithoutCorruption() throws Exception {
        AtomicLong clock = new AtomicLong(5_000_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(64);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 64, false);
        txDriver.open();
        rxDriver.open();

        try (CyphalMessageNode client = new CyphalMessageNode(txDriver, 15, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults());
             CyphalMessageNode server = new CyphalMessageNode(rxDriver, 16, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> received = new ArrayList<byte[]>();
            server.subscribe(400, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });
            server.registerService(40, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return request.getPayload();
                }
            });

            assertTrue(client.publishMessage(400, 2, new byte[] {1, 2, 3}).isFullyAcceptedByDriver());
            server.pollAvailable();
            assertEquals(1, received.size());

            txDriver.close();
            MessagePublishResult closedPub = client.publishMessage(400, 2, new byte[] {9});
            assertFalse(closedPub.isFullyAcceptedByDriver());
            assertEquals(CanSendResult.DRIVER_CLOSED, closedPub.getFailure());

            ServiceCall closedCall = client.callService(16, 40, 2, new byte[] {9, 8}, 1_000_000_000L);
            assertEquals(ServiceCall.Status.DRIVER_CLOSED, closedCall.getStatus());
            assertEquals(0, client.getStatistics().getPendingServiceRequests());

            txDriver.open();
            assertTrue(client.publishMessage(400, 2, patternPayload(14, 7)).isFullyAcceptedByDriver());
            ServiceCall okCall = client.callService(16, 40, 2, patternPayload(11, 9), 1_000_000_000L);
            assertEquals(ServiceCall.Status.ACCEPTED, okCall.getStatus());

            server.pollAvailable();
            client.pollAvailable();
            assertEquals(2, received.size());
            assertArrayEquals(patternPayload(14, 7), received.get(1));
            assertArrayEquals(patternPayload(11, 9), okCall.getResponse().get(1, TimeUnit.SECONDS).getPayload());
            assertEquals(0, client.getStatistics().getPendingServiceRequests());
        }
    }

    @Test
    void malformedFramesStandardIdReservedBitEmptyFrameAndBadCrcDoNotBlockValidTraffic() {
        AtomicLong clock = new AtomicLong(2_000_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
        InMemoryCanDriver rawDriver = bus.createDriver(caps, 128, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 128, false);
        rawDriver.open();
        rxDriver.open();

        try (CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 30, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> received = new ArrayList<byte[]>();
            rx.subscribe(500, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });

            // 11-bit standard identifier (non-Cyphal)
            assertEquals(CanSendResult.SENT, rawDriver.send(
                    new CanFrame(0x123, false, CanFrame.Format.CLASSIC, new byte[] {1, (byte) 0xE0}, -1L)));
            // Extended identifier with reserved bit 23 set (Cyphal/CAN message reserved bit rule)
            int validMsgId = CyphalCanId.message(3, 500, 31).toCanIdentifier();
            assertEquals(CanSendResult.SENT, rawDriver.send(
                    new CanFrame(validMsgId | (1 << 23), true, CanFrame.Format.CLASSIC,
                            new byte[] {7, (byte) 0xE0}, -1L)));
            // Empty CAN frame (missing tail byte)
            assertEquals(CanSendResult.SENT, rawDriver.send(
                    new CanFrame(validMsgId, true, CanFrame.Format.CLASSIC, new byte[0], -1L)));

            // Multi-frame transfer with corrupted CRC on final frame
            byte[] badTransfer = patternPayload(10, 4);
            List<CanFrame> frames = CanTransferCodec.encode(validMsgId, CanFrame.Format.CLASSIC, badTransfer, 3);
            CanFrame last = frames.get(frames.size() - 1);
            byte[] corrupt = last.getData();
            corrupt[0] ^= 0xFF;
            for (int i = 0; i < frames.size() - 1; i++) {
                rawDriver.send(frames.get(i));
            }
            rawDriver.send(new CanFrame(last.getIdentifier(), true, CanFrame.Format.CLASSIC, corrupt, -1L));

            rx.pollAvailable();
            assertTrue(received.isEmpty());
            assertTrue(rx.getStatistics().getMalformedFrames() > 0 || rx.getStatistics().getIgnoredFrames() > 0);

            // Subsequent valid multi-frame message arrives cleanly.
            byte[] goodPayload = patternPayload(12, 8);
            for (CanFrame frame : CanTransferCodec.encode(validMsgId, CanFrame.Format.CLASSIC, goodPayload, 4)) {
                assertEquals(CanSendResult.SENT, rawDriver.send(frame));
            }
            rx.pollAvailable();
            assertEquals(1, received.size());
            assertArrayEquals(goodPayload, received.get(0));
        }
    }

    @Test
    void pendingServiceCapacityExhaustionRecoversAfterDeterministicClockExpiry() throws Exception {
        AtomicLong clock = new AtomicLong(10_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(64);
        InMemoryCanDriver clientDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver serverDriver = bus.createDriver(caps, 64, false);
        clientDriver.open();
        serverDriver.open();

        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(100_000L)
                .incompleteTransferTimeoutNanos(100_000L)
                .maximumReceiveSessions(16)
                .maximumInFlightTransfers(16)
                .maximumFramesPerTransfer(64)
                .maximumTransferPayloadBytes(4096)
                .maximumServiceSessions(16)
                .maximumPendingServiceRequests(4)
                .maximumMessageTxSessions(16)
                .build();
        try (CyphalMessageNode client = new CyphalMessageNode(clientDriver, 40, CanFrame.Format.CLASSIC, clock::get, limits);
             CyphalMessageNode server = new CyphalMessageNode(serverDriver, 41, CanFrame.Format.CLASSIC, clock::get, limits)) {
            server.registerService(90, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return new byte[] {42};
                }
            });

            List<ServiceCall> initial = new ArrayList<ServiceCall>();
            for (int i = 0; i < 4; i++) {
                ServiceCall call = client.callService(41, 90, 2, new byte[] {(byte) i}, 500L);
                assertEquals(ServiceCall.Status.ACCEPTED, call.getStatus());
                initial.add(call);
            }
            ServiceCall rejected = client.callService(41, 90, 2, new byte[] {99}, 500L);
            assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED, rejected.getStatus());

            // Drain unread requests on server by recreating/draining? Just advance clock and expire client calls.
            serverDriver.close();
            serverDriver.open();
            clock.set(10_600L);
            client.poll();
            assertEquals(4, client.getStatistics().getServiceTimedOut());
            assertEquals(0, client.getStatistics().getPendingServiceRequests());
            for (ServiceCall call : initial) {
                assertTrue(call.getResponse().isDone());
            }

            ServiceCall recovered = client.callService(41, 90, 2, new byte[] {7}, 500L);
            assertEquals(ServiceCall.Status.ACCEPTED, recovered.getStatus());
            server.pollAvailable();
            client.pollAvailable();
            assertArrayEquals(new byte[] {42}, recovered.getResponse().get(1, TimeUnit.SECONDS).getPayload());
            assertEquals(0, client.getStatistics().getPendingServiceRequests());
        }
    }

    @Test
    void payloadAndFrameLimitsEnforcedOnRxWithoutSessionCorruption() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 128, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 128, false);
        txDriver.open();
        rxDriver.open();

        CyphalMessageNodeLimits rxLimits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(2_000_000_000L)
                .incompleteTransferTimeoutNanos(2_000_000_000L)
                .maximumReceiveSessions(16)
                .maximumInFlightTransfers(16)
                .maximumFramesPerTransfer(3)
                .maximumTransferPayloadBytes(12)
                .build();
        try (CyphalMessageNode tx = new CyphalMessageNode(txDriver, 50, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults());
             CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 51, CanFrame.Format.CLASSIC,
                     clock::get, rxLimits)) {
            List<byte[]> received = new ArrayList<byte[]>();
            rx.subscribe(700, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });

            // 40-byte payload requires > 3 Classic CAN frames; RX must drop on resource limits.
            assertTrue(tx.publishMessage(700, 3, patternPayload(40, 1)).isFullyAcceptedByDriver());
            rx.pollAvailable();
            assertTrue(received.isEmpty());
            assertTrue(rx.getStatistics().getResourceLimitDrops() > 0);

            // Next transfer within rxLimits succeeds cleanly.
            byte[] valid = patternPayload(10, 2);
            assertTrue(tx.publishMessage(700, 3, valid).isFullyAcceptedByDriver());
            rx.pollAvailable();
            assertEquals(1, received.size());
            assertArrayEquals(valid, received.get(0));
        }
    }

    @Test
    void deterministic500TransferMixedPriorityBurstWithoutLosses() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(1024);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 1024, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 1024, false);
        txDriver.open();
        rxDriver.open();

        try (CyphalMessageNode tx = new CyphalMessageNode(txDriver, 60, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults());
             CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 61, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> received = new ArrayList<byte[]>();
            rx.subscribe(888, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });

            for (int i = 0; i < 500; i++) {
                byte[] payload = patternPayload((i % 3 == 0) ? 7 : 18, i);
                MessagePublishResult res = tx.publishMessage(888, i % 8, payload);
                assertTrue(res.isFullyAcceptedByDriver());
                if ((i & 7) == 7) {
                    rx.pollAvailable();
                }
            }
            rx.pollAvailable();

            assertEquals(500, received.size());
            for (int i = 0; i < 500; i++) {
                assertArrayEquals(patternPayload((i % 3 == 0) ? 7 : 18, i), received.get(i));
            }
        }
    }

    @Test
    void concurrentProducersAndDedicatedPollerRemainLosslessAndLeakFree() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(2048);
        InMemoryCanDriver clientDriver = bus.createDriver(caps, 2048, false);
        InMemoryCanDriver serverDriver = bus.createDriver(caps, 2048, false);
        clientDriver.open();
        serverDriver.open();

        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(2_000_000_000L)
                .incompleteTransferTimeoutNanos(2_000_000_000L)
                .maximumReceiveSessions(64)
                .maximumInFlightTransfers(128)
                .maximumFramesPerTransfer(64)
                .maximumTransferPayloadBytes(4096)
                .maximumServiceSessions(64)
                .maximumPendingServiceRequests(64)
                .maximumMessageTxSessions(64)
                .build();
        try (CyphalMessageNode client = new CyphalMessageNode(clientDriver, 70, CanFrame.Format.CLASSIC,
                     System::nanoTime, limits);
             CyphalMessageNode server = new CyphalMessageNode(serverDriver, 71, CanFrame.Format.CLASSIC,
                     System::nanoTime, limits)) {
            AtomicInteger msgCount = new AtomicInteger();
            server.subscribe(900, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    msgCount.incrementAndGet();
                }
            });
            server.registerService(95, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return request.getPayload();
                }
            });

            int threadCount = 4;
            int msgsPerThread = 25;
            int callsPerThread = 10;
            ExecutorService pool = Executors.newFixedThreadPool(threadCount + 1);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch producersDone = new CountDownLatch(threadCount);
            AtomicBoolean stopPolling = new AtomicBoolean(false);
            AtomicInteger completedCalls = new AtomicInteger();
            List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<Throwable>());

            pool.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        while (!stopPolling.get()) {
                            int processed = server.pollAvailable() + client.pollAvailable();
                            if (processed == 0) {
                                Thread.yield();
                            }
                        }
                        server.pollAvailable();
                        client.pollAvailable();
                    } catch (Throwable t) {
                        errors.add(t);
                    }
                }
            });

            for (int t = 0; t < threadCount; t++) {
                final int tidx = t;
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            for (int i = 0; i < msgsPerThread; i++) {
                                assertTrue(client.publishMessage(900, i % 8, patternPayload(10, tidx * 100 + i))
                                        .isFullyAcceptedByDriver());
                            }
                            for (int i = 0; i < callsPerThread; i++) {
                                byte[] req = patternPayload(9, tidx * 50 + i);
                                ServiceCall call = client.callService(71, 95, 3, req, TimeUnit.SECONDS.toNanos(5));
                                assertEquals(ServiceCall.Status.ACCEPTED, call.getStatus());
                                ServiceResponse resp = call.getResponse().get(5, TimeUnit.SECONDS);
                                assertArrayEquals(req, resp.getPayload());
                                completedCalls.incrementAndGet();
                            }
                        } catch (Throwable t1) {
                            errors.add(t1);
                        } finally {
                            producersDone.countDown();
                        }
                    }
                });
            }

            start.countDown();
            assertTrue(producersDone.await(10, TimeUnit.SECONDS));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (msgCount.get() < threadCount * msgsPerThread && System.nanoTime() < deadline) {
                Thread.yield();
            }
            stopPolling.set(true);
            pool.shutdown();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

            assertTrue(errors.isEmpty(), "Unexpected concurrent errors: " + errors);
            assertEquals(threadCount * msgsPerThread, msgCount.get());
            assertEquals(threadCount * callsPerThread, completedCalls.get());
            assertEquals(0, client.getStatistics().getPendingServiceRequests());
        }
    }

    @Test
    void nodeRejectsEmptyMultiFrameEndFrameForMessagesAndServices() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(32);
        InMemoryCanDriver rawDriver = bus.createDriver(caps, 32, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 32, false);
        rawDriver.open();
        rxDriver.open();

        try (CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 25, CanFrame.Format.CLASSIC,
                     clock::get, CyphalMessageNodeLimits.defaults())) {
            List<byte[]> received = new ArrayList<byte[]>();
            rx.subscribe(600, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    received.add(message.getPayload());
                }
            });
            rx.registerService(60, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return request.getPayload();
                }
            });

            byte[] payload5 = new byte[] {1, 2, 3, 4, 5};
            int crc = Crc16CcittFalse.compute(payload5);
            byte[] frame0 = new byte[] {1, 2, 3, 4, 5, (byte) ((crc >>> 8) & 0xFF), (byte) (crc & 0xFF), (byte) 0xA0};
            byte[] emptyEot = new byte[] {(byte) 0x40};

            int msgId = CyphalCanId.message(3, 600, 12).toCanIdentifier();
            rawDriver.send(new CanFrame(msgId, true, CanFrame.Format.CLASSIC, frame0, -1L));
            rawDriver.send(new CanFrame(msgId, true, CanFrame.Format.CLASSIC, emptyEot, -1L));

            int svcId = CyphalCanId.service(3, 60, 25, 12, CyphalCanId.ServiceRole.REQUEST).toCanIdentifier();
            rawDriver.send(new CanFrame(svcId, true, CanFrame.Format.CLASSIC, frame0, -1L));
            rawDriver.send(new CanFrame(svcId, true, CanFrame.Format.CLASSIC, emptyEot, -1L));

            rx.pollAvailable();
            assertTrue(received.isEmpty());
            assertEquals(2L, rx.getStatistics().getMalformedFrames());
            assertEquals(1L, rx.getStatistics().getServiceMalformedFrames());
        }
    }
    @Test
    void threePublishersSameSubjectInterleavedAndMultiPriorityCanFdStressWithRecovery() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities fdCaps = CanDriverCapabilities.classicAndFd(512);
        InMemoryCanDriver d1 = bus.createDriver(fdCaps, 512, false);
        InMemoryCanDriver d2 = bus.createDriver(fdCaps, 512, false);
        InMemoryCanDriver d3 = bus.createDriver(fdCaps, 512, false);
        InMemoryCanDriver rxDrv = bus.createDriver(fdCaps, 512, false);
        d1.open(); d2.open(); d3.open(); rxDrv.open();

        CyphalMessageNodeLimits fdLimits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(1_000_000L)
                .incompleteTransferTimeoutNanos(1_000_000L)
                .maximumReceiveSessions(8)
                .maximumInFlightTransfers(16)
                .maximumFramesPerTransfer(32)
                .maximumTransferPayloadBytes(512)
                .build();

        try (CyphalMessageNode p1 = new CyphalMessageNode(d1, 11, CanFrame.Format.FD, clock::get, fdLimits);
             CyphalMessageNode p2 = new CyphalMessageNode(d2, 12, CanFrame.Format.FD, clock::get, fdLimits);
             CyphalMessageNode p3 = new CyphalMessageNode(d3, 13, CanFrame.Format.FD, clock::get, fdLimits);
             CyphalMessageNode sub = new CyphalMessageNode(rxDrv, 40, CanFrame.Format.FD, clock::get, fdLimits)) {
            final java.util.Map<Integer, List<Integer>> tidsBySource = new java.util.HashMap<Integer, List<Integer>>();
            final List<Integer> sub2201Tids = new ArrayList<Integer>();
            sub.subscribe(2200, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    List<Integer> list = tidsBySource.get(message.getSourceNodeId());
                    if (list == null) {
                        list = new ArrayList<Integer>();
                        tidsBySource.put(message.getSourceNodeId(), list);
                    }
                    list.add(message.getTransferId());
                    int expectedLen = message.getSourceNodeId() == 11 ? 73 : (message.getSourceNodeId() == 12 ? 150 : 12);
                    assertTrue(message.getPayload().length >= expectedLen);
                    assertArrayEquals(patternPayload(expectedLen, message.getSourceNodeId() * 100 + message.getTransferId()),
                            java.util.Arrays.copyOf(message.getPayload(), expectedLen));
                }
            });
            sub.subscribe(2201, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    sub2201Tids.add(message.getTransferId());
                }
            });

            for (int step = 0; step < 35; step++) {
                clock.addAndGet(1_000L);
                assertTrue(p1.publishMessage(2200, step % 8, patternPayload(73, 1100 + (step & 31))).isFullyAcceptedByDriver());
                assertTrue(p2.publishMessage(2200, (step + 3) % 8, patternPayload(150, 1200 + (step & 31))).isFullyAcceptedByDriver());
                assertTrue(p3.publishMessage(2200, (step + 5) % 8, patternPayload(12, 1300 + (step & 31))).isFullyAcceptedByDriver());
                assertTrue(p1.publishMessage(2201, 4, new byte[] {(byte) step}).isFullyAcceptedByDriver());
                sub.pollAvailable();
            }

            assertEquals(35, tidsBySource.get(11).size());
            assertEquals(35, tidsBySource.get(12).size());
            assertEquals(35, tidsBySource.get(13).size());
            assertEquals(35, sub2201Tids.size());
            for (int step = 0; step < 35; step++) {
                assertEquals(step & 31, tidsBySource.get(11).get(step).intValue());
                assertEquals(step & 31, tidsBySource.get(12).get(step).intValue());
                assertEquals(step & 31, tidsBySource.get(13).get(step).intValue());
                assertEquals(step & 31, sub2201Tids.get(step).intValue());
            }
            assertEquals(0, sub.getStatistics().getInFlightTransfers());
        }

        InMemoryCanDriver rawTx = bus.createDriver(fdCaps, 64, false);
        InMemoryCanDriver boundedRxDrv = bus.createDriver(fdCaps, 64, false);
        rawTx.open(); boundedRxDrv.open();
        CyphalMessageNodeLimits tightLimits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(100L)
                .incompleteTransferTimeoutNanos(100L)
                .maximumReceiveSessions(2)
                .maximumInFlightTransfers(2)
                .maximumFramesPerTransfer(8)
                .maximumTransferPayloadBytes(256)
                .build();
        try (CyphalMessageNode bounded = new CyphalMessageNode(boundedRxDrv, 41, CanFrame.Format.FD, clock::get, tightLimits)) {
            final List<Integer> deliveredTids = new ArrayList<Integer>();
            bounded.subscribe(2300, new java.util.function.Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    deliveredTids.add(message.getTransferId());
                }
            });

            int lowId = CyphalCanId.message(6, 2300, 21).toCanIdentifier();
            int highId = CyphalCanId.message(1, 2300, 21).toCanIdentifier();
            List<CanFrame> lowFd = CanTransferCodec.encode(lowId, CanFrame.Format.FD, patternPayload(150, 1), 0);
            List<CanFrame> highFd = CanTransferCodec.encode(highId, CanFrame.Format.FD, patternPayload(150, 2), 1);

            clock.set(10_000_000L);
            rawTx.send(lowFd.get(0));
            bounded.pollAvailable();
            clock.set(10_000_010L);
            for (CanFrame f : highFd) rawTx.send(f);
            bounded.pollAvailable();
            assertEquals(0, deliveredTids.size());
            assertEquals(1, bounded.getStatistics().getBufferedTransfers());

            rawTx.send(CanTransferCodec.encode(CyphalCanId.message(4, 2300, 22).toCanIdentifier(),
                    CanFrame.Format.FD, patternPayload(100, 3), 0).get(0));
            rawTx.send(CanTransferCodec.encode(CyphalCanId.message(4, 2300, 23).toCanIdentifier(),
                    CanFrame.Format.FD, patternPayload(100, 4), 0).get(0));
            bounded.pollAvailable();
            assertTrue(bounded.getStatistics().getEvictedReceiveStates() >= 1);

            clock.set(10_000_500L);
            bounded.poll();
            assertEquals(0, bounded.getStatistics().getInFlightTransfers());
            assertTrue(bounded.getStatistics().getTimedOutTransfers() >= 1);

            int cleanId = CyphalCanId.message(2, 2300, 24).toCanIdentifier();
            for (CanFrame f : CanTransferCodec.encode(cleanId, CanFrame.Format.FD, patternPayload(150, 5), 7)) {
                rawTx.send(f);
            }
            bounded.pollAvailable();
            assertTrue(deliveredTids.contains(7));
            assertEquals(0, bounded.getStatistics().getInFlightTransfers());
            assertEquals(0, bounded.getStatistics().getBufferedTransfers());
        }
    }
}
