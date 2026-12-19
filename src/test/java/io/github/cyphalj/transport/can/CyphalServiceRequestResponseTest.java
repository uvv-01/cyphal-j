package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class CyphalServiceRequestResponseTest {
    private static final int CLIENT = 10, SERVER = 20, SERVICE = 17;

    @Test
    void serviceIdFieldsAndSingleFrameRoundTripShareOnePollingNode() throws Exception {
        TestDriver clientDriver = new TestDriver(-1), serverDriver = new TestDriver(-1);
        CyphalMessageNode client = node(clientDriver, CLIENT, new AtomicLong());
        CyphalMessageNode server = node(serverDriver, SERVER, new AtomicLong());
        server.registerService(SERVICE, request -> {
            assertEquals(CLIENT, request.getClientNodeId());
            assertEquals(2, request.getPriority());
            return new byte[] {(byte) (request.getPayload()[0] + 1)};
        });
        ServiceCall call = client.callService(SERVER, SERVICE, 2, new byte[] {4}, 100);
        assertTrue(call.isFullyAcceptedByDriver());
        assertEquals(0, call.getTransferId());
        CanFrame sent = clientDriver.sent.get(0);
        CyphalCanId id = CyphalCanId.fromFrame(sent);
        assertEquals(CyphalCanId.ServiceRole.REQUEST, id.getServiceRole());
        assertEquals(CLIENT, id.getSourceNodeIdOrPseudoId());
        assertEquals(SERVER, id.getDestinationNodeId());
        assertEquals(SERVICE, id.getServiceId());
        assertEquals(2, id.getPriority());
        for (CanFrame frame : clientDriver.sent) serverDriver.enqueue(frame);
        server.pollAvailable();
        for (CanFrame frame : serverDriver.sent) clientDriver.enqueue(frame);
        client.pollAvailable();
        ServiceResponse response = call.getResponse().get();
        assertEquals(0, response.getTransferId());
        assertArrayEquals(new byte[] {5}, response.getPayload());
        CyphalCanId responseId = CyphalCanId.fromFrame(serverDriver.sent.get(serverDriver.sent.size() - 1));
        assertEquals(CyphalCanId.ServiceRole.RESPONSE, responseId.getServiceRole());
        assertEquals(SERVER, responseId.getSourceNodeIdOrPseudoId());
        assertEquals(CLIENT, responseId.getDestinationNodeId());
        assertEquals(SERVICE, responseId.getServiceId());
        assertEquals(2, responseId.getPriority());
    }

    @Test
    void multiFrameRequestsAndResponsesAreReassembledAndTransferIdIsEchoed() throws Exception {
        TestDriver a = new TestDriver(-1), b = new TestDriver(-1);
        CyphalMessageNode client = node(a, CLIENT, new AtomicLong());
        CyphalMessageNode server = node(b, SERVER, new AtomicLong());
        byte[] payload = sequence(50);
        server.registerService(SERVICE, request -> request.getPayload());
        ServiceCall call = client.callService(SERVER, SERVICE, 3, payload, 100);
        assertTrue(call.getFrameCount() > 1);
        for (CanFrame frame : a.sent) b.enqueue(frame);
        server.pollAvailable();
        for (CanFrame frame : b.sent) a.enqueue(frame);
        client.pollAvailable();
        assertArrayEquals(payload, call.getResponse().get().getPayload());
        assertEquals(call.getTransferId(), call.getResponse().get().getTransferId());
        assertTrue(server.getStatistics().getServiceRequestsReceived() == 1);
    }

    @Test
    void requestsAllocateIndependentSessionIdsAndProtectOutstandingWrapCollision() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, CLIENT, new AtomicLong());
        List<ServiceCall> calls = new ArrayList<ServiceCall>();
        for (int i = 0; i < 32; i++) calls.add(node.callService(SERVER, SERVICE, 4, new byte[] {(byte)i}, 1_000));
        for (int i = 0; i < 32; i++) assertEquals(i, calls.get(i).getTransferId());
        assertEquals(ServiceCall.Status.TRANSFER_ID_IN_USE,
                node.callService(SERVER, SERVICE, 4, new byte[] {0}, 1_000).getStatus());
        assertTrue(calls.get(0).cancel());
        assertEquals(0, node.callService(SERVER, SERVICE, 4, new byte[] {0}, 1_000).getTransferId());
        assertEquals(0, node.callService(SERVER, SERVICE + 1, 4, new byte[] {0}, 1_000).getTransferId());
        assertEquals(0, node.callService(SERVER + 1, SERVICE, 4, new byte[] {0}, 1_000).getTransferId());
    }

    @Test
    void matchesOutOfOrderResponsesAndIgnoresWrongSessionAndDuplicate() throws Exception {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, CLIENT, new AtomicLong());
        List<CyphalMessage> messages = new ArrayList<CyphalMessage>();
        node.subscribe(222, messages::add);
        ServiceCall first = node.callService(SERVER, SERVICE, 2, new byte[] {1}, 100);
        ServiceCall second = node.callService(SERVER, SERVICE, 2, new byte[] {2}, 100);
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, second.getTransferId(), new byte[] {22});
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, first.getTransferId(), new byte[] {11});
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, first.getTransferId(), new byte[] {11}); // duplicate
        enqueueResponse(driver, SERVER + 1, SERVICE, CLIENT, 2, second.getTransferId(), new byte[] {99});
        enqueueResponse(driver, SERVER, SERVICE + 1, CLIENT, 2, first.getTransferId(), new byte[] {99});
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, 31, new byte[] {99});
        enqueueResponse(driver, SERVER, SERVICE, SERVER, 2, first.getTransferId(), new byte[] {99}); // wrong destination
        for (CanFrame frame : CanTransferCodec.encode(
                CyphalCanId.message(3, 222, SERVER).toCanIdentifier(), CanFrame.Format.CLASSIC,
                new byte[] {7}, 0)) driver.enqueue(frame);
        node.pollAvailable();
        assertArrayEquals(new byte[] {22}, second.getResponse().get().getPayload());
        assertArrayEquals(new byte[] {11}, first.getResponse().get().getPayload());
        assertEquals(4, node.getStatistics().getServiceUnmatchedResponses());
        assertEquals(1, node.getStatistics().getIgnoredFrames());
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
        assertEquals(1, messages.size(), "message subscription remains on the shared polling path");
        assertArrayEquals(new byte[] {7}, messages.get(0).getPayload());
    }

    @Test
    void timeoutCancellationClosedAndPartialSubmissionAreExplicit() throws Exception {
        AtomicLong now = new AtomicLong(10);
        TestDriver driver = new TestDriver(2);
        CyphalMessageNode node = node(driver, CLIENT, now);
        ServiceCall partial = node.callService(SERVER, SERVICE, 1, sequence(20), 5);
        assertEquals(ServiceCall.Status.UNSUPPORTED_FRAME, partial.getStatus());
        assertEquals(1, partial.getAcceptedFrameCount());
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
        driver.failAt = -1;
        ServiceCall cancelled = node.callService(SERVER, SERVICE, 1, new byte[] {1}, 5);
        assertFalse(cancelled.getResponse().cancel(false), "call cancellation must release the node's pending slot");
        assertTrue(cancelled.cancel());
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 1, cancelled.getTransferId(), new byte[] {1});
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getServiceUnmatchedResponses());
        ServiceCall timed = node.callService(SERVER, SERVICE, 1, new byte[] {2}, 5);
        now.set(15); node.poll();
        assertFalse(timed.getResponse().isDone(), "the configured boundary is inclusive");
        now.set(16); node.poll();
        ExecutionException failure = assertThrows(ExecutionException.class, () -> timed.getResponse().get());
        assertTrue(failure.getCause() instanceof TimeoutException);
        assertEquals(1, node.getStatistics().getServiceTimedOut());
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 1, timed.getTransferId(), new byte[] {2});
        node.pollAvailable();
        assertEquals(2, node.getStatistics().getServiceUnmatchedResponses());
        ServiceCall boundary = node.callService(SERVER, SERVICE, 1, new byte[] {4}, 5);
        now.set(now.get() + 5);
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 1, boundary.getTransferId(), new byte[] {44});
        node.pollAvailable();
        assertArrayEquals(new byte[] {44}, boundary.getResponse().get().getPayload(),
                "a matching response at the exact timeout boundary is still accepted");
        driver.failure = CanSendResult.DRIVER_CLOSED; driver.failAt = driver.sendCount + 1;
        assertEquals(ServiceCall.Status.DRIVER_CLOSED,
                node.callService(SERVER, SERVICE, 1, new byte[] {3}, 5).getStatus());
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
    }

    @Test
    void requestDedupUnknownServiceAndHandlerFailureAreDeterministic() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = node(driver, SERVER, new AtomicLong());
        final int[] calls = {0};
        server.registerService(SERVICE, request -> { calls[0]++; assertFalse(server.poll(), "reentrant poll is suppressed during handler dispatch"); throw new IllegalStateException("handler failure"); });
        List<CanFrame> frames = request(CLIENT, SERVER, SERVICE, 3, 0, new byte[] {1});
        for (CanFrame f : frames) driver.enqueue(f);
        for (CanFrame f : frames) driver.enqueue(f);
        server.pollAvailable();
        assertEquals(1, calls[0]);
        assertEquals(1, server.getStatistics().getServiceDuplicates());
        assertEquals(1, server.getStatistics().getServiceHandlerExceptions());
        enqueueRequest(driver, CLIENT, SERVER, SERVICE + 1, 3, 1, new byte[] {2});
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getServiceUnknownRequests());
        assertTrue(driver.sent.isEmpty());
    }

    @Test
    void serviceTransferPriorityInterleavingKeepsRequestOrderAndMessagesCoexist() throws Exception {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, SERVER, now);
        List<Integer> seen = new ArrayList<Integer>();
        node.registerService(SERVICE, request -> { seen.add(request.getTransferId()); return new byte[] {1}; });
        List<CanFrame> earlier = request(CLIENT, SERVER, SERVICE, 6, 0, sequence(30));
        List<CanFrame> later = request(CLIENT, SERVER, SERVICE, 1, 1, new byte[] {8});
        List<CanFrame> laterAgain = request(CLIENT, SERVER, SERVICE, 2, 2, new byte[] {9});
        for (CanFrame f : Arrays.asList(earlier.get(0), later.get(0), laterAgain.get(0))) driver.enqueue(f);
        node.pollAvailable();
        assertTrue(seen.isEmpty());
        for (int i = 1; i < earlier.size(); i++) driver.enqueue(earlier.get(i));
        node.pollAvailable();
        assertEquals(Arrays.asList(0, 1, 2), seen);
        assertTrue(driver.sent.stream().allMatch(f -> CyphalCanId.fromFrame(f).getServiceRole() == CyphalCanId.ServiceRole.RESPONSE));
    }

    @Test
    void incompleteServiceTransferExpiresOnEmptyPollAndMalformedCrcIsRejected() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(5, 5, 4, 4, 16, 100, 4).build());
        node.registerService(SERVICE, req -> new byte[0]);
        List<CanFrame> partial = request(CLIENT, SERVER, SERVICE, 2, 0, sequence(30));
        driver.enqueue(partial.get(0)); node.poll();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        now.set(6); node.poll();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getTimedOutTransfers());
        List<CanFrame> badToggle = new ArrayList<CanFrame>(request(CLIENT, SERVER, SERVICE, 2, 1, sequence(30)));
        CanFrame second = badToggle.get(1); byte[] secondData = second.getData(); secondData[secondData.length - 1] ^= 0x20;
        badToggle.set(1, new CanFrame(second.getIdentifier(), true, second.getFormat(), secondData, -1));
        driver.enqueue(badToggle.get(0));
        driver.enqueue(badToggle.get(1));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getServiceMalformedFrames());
        for (int i = 2; i < badToggle.size(); i++) driver.enqueue(badToggle.get(i));
        node.pollAvailable();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(3, node.getStatistics().getServiceMalformedFrames());
        List<CanFrame> corrupt = new ArrayList<CanFrame>(request(CLIENT, SERVER, SERVICE, 2, 2, sequence(30)));
        CanFrame last = corrupt.get(corrupt.size() - 1); byte[] bytes = last.getData(); bytes[0] ^= 1;
        corrupt.set(corrupt.size() - 1, new CanFrame(last.getIdentifier(), true, last.getFormat(), bytes, -1));
        for (CanFrame f : corrupt) driver.enqueue(f);
        node.pollAvailable();
        assertEquals(4, node.getStatistics().getServiceMalformedFrames());
    }

    @Test
    void concurrentCallsAllocateUniqueIdsAndPendingCapacityIsBounded() throws Exception {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = new CyphalMessageNode(driver, CLIENT, CanFrame.Format.CLASSIC,
                System::nanoTime, limitsBuilder(100, 100, 16, 16, 64, 4096, 8).build());
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch ready = new CountDownLatch(8), start = new CountDownLatch(1);
        List<ServiceCall> calls = java.util.Collections.synchronizedList(new ArrayList<ServiceCall>());
        for (int i = 0; i < 8; i++) pool.execute(() -> {
            ready.countDown();
            try { start.await(); calls.add(node.callService(SERVER, SERVICE, 3, new byte[] {1}, 1_000_000_000L)); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        });
        assertTrue(ready.await(2, TimeUnit.SECONDS)); start.countDown(); pool.shutdown();
        assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS));
        assertEquals(8, calls.size());
        List<Integer> ids = new ArrayList<Integer>(); for (ServiceCall call : calls) ids.add(call.getTransferId());
        assertEquals(8, new java.util.HashSet<Integer>(ids).size());
        assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED,
                node.callService(SERVER, SERVICE, 3, new byte[] {9}, 1_000_000_000L).getStatus());
        for (ServiceCall call : calls) call.cancel();
    }

    @Test
    void invalidArgumentsRegistrationLifecycleAndServiceSessionEvictionAreExplicit() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                System::nanoTime, limitsBuilder(10, 1_000_000_000L, 1, 2, 8, 100, 2).build());
        assertThrows(IllegalArgumentException.class, () -> node.callService(SERVER, SERVICE, 1, new byte[0], 10));
        assertThrows(IllegalArgumentException.class, () -> node.callService(CLIENT, 512, 1, new byte[0], 10));
        assertThrows(IllegalArgumentException.class, () -> node.callService(CLIENT, SERVICE, 8, new byte[0], 10));
        assertThrows(IllegalArgumentException.class, () -> node.callService(CLIENT, SERVICE, 1, null, 10));
        assertThrows(IllegalArgumentException.class, () -> node.callService(CLIENT, SERVICE, 1, new byte[0], -1));
        CyphalMessageNode.ServiceSubscription registration = node.registerService(SERVICE, request -> new byte[0]);
        assertThrows(IllegalStateException.class, () -> node.registerService(SERVICE, request -> new byte[0]));
        registration.close();
        node.registerService(SERVICE, request -> new byte[0]);
        List<CanFrame> first = request(CLIENT, SERVER, SERVICE, 3, 0, sequence(30));
        List<CanFrame> second = request(CLIENT + 1, SERVER, SERVICE, 3, 0, sequence(30));
        driver.enqueue(first.get(0)); driver.enqueue(second.get(0)); node.pollAvailable();
        assertEquals(1, node.getStatistics().getActiveReceiveSessions());
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getEvictedReceiveStates());
    }

    @Test
    void partialServiceAssemblyReplacementReleasesSlotAndDrainsMultipleHeldRequests() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = node(driver, SERVER, new AtomicLong());
        List<Integer> seen = new ArrayList<Integer>();
        server.registerService(SERVICE, request -> {
            seen.add(request.getTransferId());
            return new byte[] {1};
        });

        List<CanFrame> abandoned = request(CLIENT, SERVER, SERVICE, 6, 0, sequence(30));
        driver.enqueue(abandoned.get(0));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getInFlightTransfers());

        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 1, 1, new byte[] {1});
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 2, 2, new byte[] {2});
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 3, new byte[] {3});
        server.pollAvailable();
        assertTrue(seen.isEmpty());
        assertEquals(1, server.getStatistics().getInFlightTransfers());
        assertEquals(3, server.getStatistics().getBufferedTransfers());

        // Replace priority-6 assembly with a new multi-frame assembly (TID 4); TID 1..3 are before TID 4 and must drain.
        List<CanFrame> replacementMulti = request(CLIENT, SERVER, SERVICE, 6, 4, sequence(30));
        driver.enqueue(replacementMulti.get(0));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getInFlightTransfers());
        assertEquals(0, server.getStatistics().getBufferedTransfers());
        assertEquals(Arrays.asList(1, 2, 3), seen);

        // Buffer TID 5 and 6 behind multi-frame TID 4, then replace TID 4 with single-frame TID 7 at priority 6.
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 1, 5, new byte[] {5});
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 2, 6, new byte[] {6});
        server.pollAvailable();
        assertEquals(2, server.getStatistics().getBufferedTransfers());

        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 6, 7, new byte[] {7});
        server.pollAvailable();
        assertEquals(0, server.getStatistics().getInFlightTransfers());
        assertEquals(0, server.getStatistics().getBufferedTransfers());
        assertEquals(Arrays.asList(1, 2, 3, 5, 6, 7), seen);
    }

    @Test
    void staleHeldServiceTransferIsPurgedInsteadOfLeakingOrFiringAfterTimeout() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(10, 50, 16, 16, 64, 4096, 16).build());
        List<Integer> seen = new ArrayList<Integer>();
        server.registerService(SERVICE, request -> {
            seen.add(request.getTransferId());
            return new byte[] {1};
        });

        List<CanFrame> earlier = request(CLIENT, SERVER, SERVICE, 6, 5, sequence(30));
        driver.enqueue(earlier.get(0));
        server.pollAvailable();
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 1, 25, new byte[] {25});
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getBufferedTransfers());

        for (int i = 1; i < earlier.size(); i++) driver.enqueue(earlier.get(i));
        server.pollAvailable();
        assertEquals(Arrays.asList(5), seen);
        assertEquals(0, server.getStatistics().getBufferedTransfers());
        assertEquals(1, server.getStatistics().getServiceStaleRequests());

        now.set(20);
        server.poll();
        assertEquals(Arrays.asList(5), seen);
        assertEquals(0, server.getStatistics().getBufferedTransfers());
    }

    @Test
    void multiFrameLimitOneAndDuplicateMultiFrameStartAreRejectedWithoutEvicting() {
        TestDriver limitDriver = new TestDriver(-1);
        CyphalMessageNode limited = new CyphalMessageNode(limitDriver, SERVER, CanFrame.Format.CLASSIC,
                System::nanoTime, limitsBuilder(100, 100, 8, 8, 1, 4096, 8).build());
        limitDriver.enqueue(request(CLIENT, SERVER, SERVICE, 3, 0, sequence(30)).get(0));
        int respId = CyphalCanId.service(3, SERVICE, SERVER, CLIENT, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();
        limitDriver.enqueue(CanTransferCodec.encode(respId, CanFrame.Format.CLASSIC, sequence(30), 0).get(0));
        limited.pollAvailable();
        assertEquals(0, limited.getStatistics().getInFlightTransfers());
        assertEquals(0, limited.getStatistics().getActiveReceiveSessions());
        assertEquals(2, limited.getStatistics().getResourceLimitDrops());

        TestDriver dedupDriver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(10);
        CyphalMessageNode server = new CyphalMessageNode(dedupDriver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 1, 16, 4096, 8).build());
        List<Integer> seen = new ArrayList<Integer>();
        server.registerService(SERVICE, request -> {
            seen.add(request.getClientNodeId());
            return new byte[] {1};
        });
        List<CanFrame> reqA = request(CLIENT, SERVER, SERVICE, 3, 0, sequence(20));
        for (CanFrame f : reqA) dedupDriver.enqueue(f);
        server.pollAvailable();
        assertEquals(Arrays.asList(CLIENT), seen);

        List<CanFrame> reqB = request(CLIENT + 1, SERVER, SERVICE, 3, 0, sequence(20));
        dedupDriver.enqueue(reqB.get(0));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getInFlightTransfers());

        // Duplicate multi-frame start for already accepted reqA must be suppressed without evicting reqB.
        dedupDriver.enqueue(reqA.get(0));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getServiceDuplicates());
        assertEquals(0, server.getStatistics().getEvictedReceiveStates());

        for (int i = 1; i < reqB.size(); i++) dedupDriver.enqueue(reqB.get(i));
        server.pollAvailable();
        assertEquals(Arrays.asList(CLIENT, CLIENT + 1), seen);
    }

    @Test
    void unifiedInFlightEvictionReclaimsOldestAcrossMessagesAndServices() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 1, 16, 4096, 8).build());
        List<CyphalMessage> messages = new ArrayList<CyphalMessage>();
        List<ServiceRequest> requests = new ArrayList<ServiceRequest>();
        node.subscribe(123, messages::add);
        node.registerService(SERVICE, req -> {
            requests.add(req);
            return new byte[] {1};
        });

        List<CanFrame> oldSvc = request(CLIENT, SERVER, SERVICE, 3, 0, sequence(20));
        driver.enqueue(oldSvc.get(0));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());

        now.set(10);
        List<CanFrame> msg = CanTransferCodec.encode(
                CyphalCanId.message(3, 123, CLIENT).toCanIdentifier(),
                CanFrame.Format.CLASSIC, sequence(20), 0);
        for (CanFrame f : msg) driver.enqueue(f);
        node.pollAvailable();
        assertEquals(1, messages.size());
        assertEquals(1, node.getStatistics().getEvictedReceiveStates());
        assertEquals(0, node.getStatistics().getResourceLimitDrops());

        now.set(20);
        List<CanFrame> oldMsg = CanTransferCodec.encode(
                CyphalCanId.message(3, 123, CLIENT).toCanIdentifier(),
                CanFrame.Format.CLASSIC, sequence(20), 1);
        driver.enqueue(oldMsg.get(0));
        node.pollAvailable();

        now.set(30);
        for (CanFrame f : request(CLIENT, SERVER, SERVICE, 3, 1, sequence(20))) driver.enqueue(f);
        node.pollAvailable();
        assertEquals(1, requests.size());
        assertEquals(2, node.getStatistics().getEvictedReceiveStates());
        assertEquals(0, node.getStatistics().getResourceLimitDrops());
    }

    @Test
    void multiFrameResponseDoesNotLeaveZombieReceiveSessionAndValidatesCrcAndToggle() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode client = node(driver, CLIENT, now);

        ServiceCall ok = client.callService(SERVER, SERVICE, 2, new byte[] {1}, 100);
        enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, ok.getTransferId(), sequence(30));
        client.pollAvailable();
        assertArrayEquals(sequence(30), ok.getResponse().get().getPayload());
        assertEquals(0, client.getStatistics().getActiveReceiveSessions());
        assertEquals(0, client.getStatistics().getInFlightTransfers());

        ServiceCall pending = client.callService(SERVER, SERVICE, 2, new byte[] {2}, 100);
        int respId = CyphalCanId.service(2, SERVICE, CLIENT, SERVER, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();
        List<CanFrame> badToggle = new ArrayList<CanFrame>(
                CanTransferCodec.encode(respId, CanFrame.Format.CLASSIC, sequence(25), pending.getTransferId()));
        byte[] toggleBytes = badToggle.get(1).getData();
        toggleBytes[toggleBytes.length - 1] ^= 0x20;
        badToggle.set(1, new CanFrame(respId, true, CanFrame.Format.CLASSIC, toggleBytes, -1));
        driver.enqueue(badToggle.get(0));
        driver.enqueue(badToggle.get(1));
        client.pollAvailable();
        // Stray wrong-toggle continuation does not destroy the active response assembly;
        // valid subsequent frame or timeout cleans it up cleanly.
        assertEquals(1, client.getStatistics().getInFlightTransfers());
        assertFalse(pending.getResponse().isDone());
        now.addAndGet(101);
        client.poll();
        assertEquals(0, client.getStatistics().getInFlightTransfers());
        assertEquals(0, client.getStatistics().getActiveReceiveSessions());
        assertTrue(pending.getResponse().isDone());
        pending = client.callService(SERVER, SERVICE, 2, new byte[] {3}, 100);
        respId = CyphalCanId.service(2, SERVICE, CLIENT, SERVER, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();

        List<CanFrame> badCrc = new ArrayList<CanFrame>(
                CanTransferCodec.encode(respId, CanFrame.Format.CLASSIC, sequence(25), pending.getTransferId()));
        byte[] crcBytes = badCrc.get(badCrc.size() - 1).getData();
        crcBytes[0] ^= 1;
        badCrc.set(badCrc.size() - 1, new CanFrame(respId, true, CanFrame.Format.CLASSIC, crcBytes, -1));
        for (CanFrame f : badCrc) driver.enqueue(f);
        client.pollAvailable();
        assertEquals(0, client.getStatistics().getActiveReceiveSessions());
        assertEquals(0, client.getStatistics().getInFlightTransfers());
        assertFalse(pending.getResponse().isDone());
        assertTrue(client.getStatistics().getServiceMalformedFrames() >= 2);

        // Incomplete multi-frame response expires and clears session.
        driver.enqueue(CanTransferCodec.encode(respId, CanFrame.Format.CLASSIC, sequence(25), pending.getTransferId()).get(0));
        client.pollAvailable();
        assertEquals(1, client.getStatistics().getInFlightTransfers());
        now.set(202);
        client.poll();
        assertEquals(0, client.getStatistics().getInFlightTransfers());
        assertEquals(0, client.getStatistics().getActiveReceiveSessions());
        assertEquals(2, client.getStatistics().getTimedOutTransfers());
        assertEquals(2, client.getStatistics().getServiceTimedOut());
    }

    @Test
    void clientTransferIdWraparoundAndSessionCapacityAndNoLeakOnRejectedCalls() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode oneSessionClient = new CyphalMessageNode(driver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 2, 16, 1).maximumServiceSessions(1).maximumMessageTxSessions(1).build());
        // Frame-limit failure on new session must not consume the single maximumServiceSessions slot.
        assertThrows(IllegalArgumentException.class,
                () -> oneSessionClient.callService(SERVER, SERVICE, 3, sequence(16), 100));
        ServiceCall validAfterError = oneSessionClient.callService(SERVER + 1, SERVICE, 3, new byte[] {1}, 100);
        assertEquals(ServiceCall.Status.ACCEPTED, validAfterError.getStatus());
        assertTrue(validAfterError.cancel());

        CyphalMessageNode client = new CyphalMessageNode(driver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 2, 16, 1).maximumServiceSessions(2).maximumMessageTxSessions(2).build());

        ServiceCall active = client.callService(SERVER, SERVICE, 3, new byte[] {1}, 100);
        assertEquals(ServiceCall.Status.ACCEPTED, active.getStatus());

        // Pending capacity failure on a second session must not consume the second maximumServiceSessions slot.
        assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED,
                client.callService(SERVER + 1, SERVICE, 3, new byte[] {2}, 100).getStatus());
        assertTrue(active.cancel());

        // A distinct second session still succeeds because the rejected call did not leak a session slot.
        ServiceCall secondSession = client.callService(SERVER + 2, SERVICE, 3, new byte[] {3}, 100);
        assertEquals(ServiceCall.Status.ACCEPTED, secondSession.getStatus());
        assertTrue(secondSession.cancel());

        // Now both session slots are occupied, so a third distinct session hits CAPACITY_EXHAUSTED.
        assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED,
                client.callService(SERVER + 3, SERVICE, 3, new byte[] {4}, 100).getStatus());

        // Drive 34 sequential completed round-trips on the first session to verify 0..31 -> 0 -> 1 wraparound.
        // active already consumed TID 0, so next calls allocate 1..31, 0, 1, 2.
        for (int step = 1; step <= 34; step++) {
            int expectedTid = step & 31;
            ServiceCall call = client.callService(SERVER, SERVICE, 3, new byte[] {(byte) step}, 100);
            assertEquals(ServiceCall.Status.ACCEPTED, call.getStatus());
            assertEquals(expectedTid, call.getTransferId());
            enqueueResponse(driver, SERVER, SERVICE, CLIENT, 3, expectedTid, new byte[] {(byte) step});
            client.pollAvailable();
            assertEquals(expectedTid, call.getResponse().get().getTransferId());
            assertArrayEquals(new byte[] {(byte) step}, call.getResponse().get().getPayload());
        }
        assertEquals(0, client.getStatistics().getPendingServiceRequests());
    }

    @Test
    void callServiceDriverRuntimeExceptionAndPreSubmissionTimeoutIsolation() throws Exception {
        AtomicLong now = new AtomicLong(10);
        AtomicBoolean triggerPollInSend = new AtomicBoolean(true);
        AtomicInteger throwOnFrame = new AtomicInteger(0);
        AtomicInteger callFrameCounter = new AtomicInteger(0);
        AtomicBoolean returnClosedInSend = new AtomicBoolean(false);
        final CyphalMessageNode[] holder = new CyphalMessageNode[1];
        CanDriver hookDriver = new CanDriver() {
            @Override public void open() { }
            @Override public void close() { }
            @Override public boolean isOpen() { return true; }
            @Override public CanSendResult send(CanFrame frame) {
                int frameNumber = callFrameCounter.incrementAndGet();
                if (throwOnFrame.get() > 0 && frameNumber == throwOnFrame.get()) {
                    throw new IllegalStateException("driver boom");
                }
                if (triggerPollInSend.get()) {
                    now.addAndGet(10);
                    holder[0].poll();
                }
                if (returnClosedInSend.get()) {
                    return CanSendResult.DRIVER_CLOSED;
                }
                return CanSendResult.SENT;
            }
            @Override public Optional<CanFrame> poll() { return Optional.empty(); }
            @Override public CanDriverCapabilities getCapabilities() { return CanDriverCapabilities.classicCan(4096); }
        };
        CyphalMessageNode node = new CyphalMessageNode(hookDriver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 16, 4096, 8).build());
        holder[0] = node;

        // With timeoutNanos == 0 and poll() running during driver.send(), pending must not time out before send completes.
        ServiceCall accepted = node.callService(SERVER, SERVICE, 2, new byte[] {1}, 0);
        assertEquals(ServiceCall.Status.ACCEPTED, accepted.getStatus());
        assertFalse(accepted.getResponse().isDone());
        assertEquals(0, node.getStatistics().getServiceTimedOut());
        assertEquals(1, node.getStatistics().getPendingServiceRequests());
        now.set(21);
        node.poll();
        ExecutionException timeoutEx = assertThrows(ExecutionException.class, () -> accepted.getResponse().get());
        assertTrue(timeoutEx.getCause() instanceof TimeoutException);
        assertEquals(1, node.getStatistics().getServiceTimedOut());

        // Driver failure during send with concurrent poll() must fail as DRIVER_CLOSED without incrementing serviceTimedOut.
        returnClosedInSend.set(true);
        ServiceCall closedCall = node.callService(SERVER, SERVICE, 2, new byte[] {2}, 0);
        assertEquals(ServiceCall.Status.DRIVER_CLOSED, closedCall.getStatus());
        assertEquals(1, node.getStatistics().getServiceTimedOut());
        assertEquals(1, node.getStatistics().getServiceSendFailures());
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
        ExecutionException sendEx = assertThrows(ExecutionException.class, () -> closedCall.getResponse().get());
        assertTrue(sendEx.getCause() instanceof IllegalStateException);

        // RuntimeException on frame 2 of a multi-frame send must clean up pending state.
        returnClosedInSend.set(false);
        triggerPollInSend.set(false);
        callFrameCounter.set(0);
        throwOnFrame.set(2);
        assertThrows(IllegalStateException.class,
                () -> node.callService(SERVER, SERVICE, 2, sequence(20), 100));
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
        assertEquals(2, node.getStatistics().getServiceSendFailures());
    }

    @Test
    void futureViewCannotMutateInternalStateAndSupportsTimedGet() throws Exception {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode client = node(driver, CLIENT, new AtomicLong());
        ServiceCall call = client.callService(SERVER, SERVICE, 2, new byte[] {1}, 100);
        Future<ServiceResponse> view = call.getResponse();
        assertFalse(view instanceof CompletableFuture);
        assertFalse(view instanceof CompletionStage);
        assertFalse(view.cancel(true));
        assertFalse(view.isCancelled());
        assertFalse(view.isDone());
        assertEquals(1, client.getStatistics().getPendingServiceRequests());
        assertThrows(TimeoutException.class, () -> view.get(1, TimeUnit.NANOSECONDS));

        assertTrue(call.cancel());
        assertFalse(call.cancel());
        assertTrue(view.isCancelled());
        assertTrue(view.isDone());
        assertEquals(0, client.getStatistics().getPendingServiceRequests());
        assertThrows(CancellationException.class, view::get);
    }

    @Test
    void serverHandlesWraparoundStaleRequestsNullOversizedAndSendFailuresAndRecovers() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = new CyphalMessageNode(driver, SERVER, CanFrame.Format.FD,
                now::get, limitsBuilder(10, 10, 8, 8, 16, 60, 8).build());
        List<Integer> acceptedTids = new ArrayList<Integer>();
        final int[] mode = {0};
        server.registerService(SERVICE, req -> {
            acceptedTids.add(req.getTransferId());
            if (mode[0] == 1) return null;
            if (mode[0] == 2) return new byte[61]; // raw payload > 60
            if (mode[0] == 3) {
                byte[] exact = new byte[60];
                exact[59] = 0x7E;
                return exact; // exact logical limit 60 is legal even with FD DLC 64-byte padding
            }
            return new byte[] {9};
        });

        // Wraparound 30 -> 31 -> 0 -> 1 and stale backward TID 30.
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 30, new byte[] {1});
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 31, new byte[] {2});
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {3});
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 1, new byte[] {4});
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 30, new byte[] {5});
        server.pollAvailable();
        assertEquals(Arrays.asList(30, 31, 0, 1), acceptedTids);
        assertEquals(1, server.getStatistics().getServiceStaleRequests());

        // Timeout allows TID 30 as new baseline.
        now.set(11);
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 30, new byte[] {6});
        server.pollAvailable();
        assertEquals(Arrays.asList(30, 31, 0, 1, 30), acceptedTids);

        int sentBefore = driver.sent.size();
        mode[0] = 1; // null response
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 31, new byte[] {7});
        server.pollAvailable();
        mode[0] = 2; // raw oversized response
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {8});
        server.pollAvailable();
        assertEquals(2, server.getStatistics().getServiceHandlerExceptions());
        assertEquals(sentBefore, driver.sent.size());

        mode[0] = 3; // exact 60-byte logical response succeeds despite 64-byte FD DLC wire frame
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 1, new byte[] {9});
        server.pollAvailable();
        assertEquals(0, server.getStatistics().getResourceLimitDrops());
        assertEquals(sentBefore + 1, driver.sent.size());
        sentBefore = driver.sent.size();

        // Server send failure does not break subsequent valid request.
        mode[0] = 0;
        driver.failure = CanSendResult.UNSUPPORTED_FRAME;
        driver.failAt = driver.sendCount + 1;
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 2, new byte[] {10});
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getServiceSendFailures());

        driver.failAt = -1;
        enqueueFdRequest(driver, CLIENT, SERVER, SERVICE, 3, 3, new byte[] {11});
        server.pollAvailable();
        assertEquals(sentBefore + 1, driver.sent.size());
    }

    @Test
    void nodeCloseFailsPendingCallsReleasesResourcesAndRejectsNewWork() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, SERVER, new AtomicLong());
        node.subscribe(123, msg -> { });
        node.registerService(SERVICE, req -> new byte[] {1});

        ServiceCall call1 = node.callService(CLIENT, SERVICE, 2, new byte[] {1}, 100);
        ServiceCall call2 = node.callService(CLIENT + 1, SERVICE, 2, new byte[] {2}, 100);
        // Add an incomplete assembly and a buffered held request.
        List<CanFrame> multi = request(CLIENT, SERVER, SERVICE, 6, 0, sequence(30));
        driver.enqueue(multi.get(0));
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 1, 1, new byte[] {7});
        node.pollAvailable();
        assertEquals(2, node.getStatistics().getPendingServiceRequests());
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getBufferedTransfers());

        node.close();
        node.close(); // idempotent

        assertTrue(driver.isOpen(), "node.close() must not close the caller-owned driver");
        assertEquals(0, node.getStatistics().getPendingServiceRequests());
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(0, node.getStatistics().getBufferedTransfers());
        assertEquals(0, node.getStatistics().getActiveReceiveSessions());
        assertFalse(call1.cancel());
        assertFalse(call2.cancel());
        ExecutionException ex1 = assertThrows(ExecutionException.class, () -> call1.getResponse().get());
        ExecutionException ex2 = assertThrows(ExecutionException.class, () -> call2.getResponse().get());
        assertTrue(ex1.getCause() instanceof IllegalStateException);
        assertTrue(ex2.getCause() instanceof IllegalStateException);

        assertFalse(node.poll());
        assertEquals(0, node.pollAvailable());
        assertThrows(IllegalStateException.class, () -> node.publishMessage(123, 2, new byte[] {1}));
        assertThrows(IllegalStateException.class, () -> node.callService(CLIENT, SERVICE, 2, new byte[] {1}, 100));
        assertThrows(IllegalStateException.class, () -> node.registerService(SERVICE + 1, req -> new byte[0]));
        assertThrows(IllegalStateException.class, () -> node.subscribe(124, msg -> { }));
    }

    @Test
    void concurrentCancelResponseAndTimeoutRacesLeaveZeroPendingLeak() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode client = new CyphalMessageNode(driver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 16, 16, 64, 4096, 64).build());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 50; round++) {
                ServiceCall call = client.callService(SERVER, SERVICE, 2, new byte[] {(byte) round}, 5);
                if (round % 2 == 0) {
                    enqueueResponse(driver, SERVER, SERVICE, CLIENT, 2, call.getTransferId(), new byte[] {(byte) round});
                } else {
                    now.addAndGet(10);
                }
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                Future<Boolean> cancelFuture = pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return call.cancel();
                });
                Future<Integer> pollFuture = pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return client.pollAvailable();
                });
                assertTrue(ready.await(2, TimeUnit.SECONDS));
                start.countDown();
                boolean cancelled = cancelFuture.get(2, TimeUnit.SECONDS);
                pollFuture.get(2, TimeUnit.SECONDS);
                assertTrue(call.getResponse().isDone());
                if (cancelled) {
                    assertTrue(call.getResponse().isCancelled());
                    assertThrows(CancellationException.class, () -> call.getResponse().get());
                } else if (round % 2 == 0) {
                    assertEquals(call.getTransferId(), call.getResponse().get().getTransferId());
                } else {
                    ExecutionException ex = assertThrows(ExecutionException.class, () -> call.getResponse().get());
                    assertTrue(ex.getCause() instanceof TimeoutException);
                }
            }
            assertEquals(0, client.getStatistics().getPendingServiceRequests());
            assertEquals(0, client.getStatistics().getInFlightTransfers());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void inMemoryCanBusCoexistsMessagesAndServicesEndToEnd() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
        try (InMemoryCanDriver driverA = bus.createDriver(caps, 64, false);
             InMemoryCanDriver driverB = bus.createDriver(caps, 64, false);
             CyphalMessageNode nodeA = new CyphalMessageNode(driverA, CLIENT, CanFrame.Format.CLASSIC);
             CyphalMessageNode nodeB = new CyphalMessageNode(driverB, SERVER, CanFrame.Format.CLASSIC)) {
            driverA.open();
            driverB.open();
            List<CyphalMessage> messagesA = new ArrayList<CyphalMessage>();
            List<CyphalMessage> messagesB = new ArrayList<CyphalMessage>();
            nodeA.subscribe(300, messagesA::add);
            nodeB.subscribe(301, messagesB::add);
            nodeB.registerService(SERVICE, req -> {
                byte[] in = req.getPayload();
                byte[] out = new byte[in.length];
                for (int i = 0; i < in.length; i++) out[i] = (byte) (in[i] ^ 0x5A);
                return out;
            });

            assertTrue(nodeA.publishMessage(301, 4, sequence(15)).isFullyAcceptedByDriver());
            assertTrue(nodeB.publishMessage(300, 4, new byte[] {42}).isFullyAcceptedByDriver());
            ServiceCall call = nodeA.callService(SERVER, SERVICE, 2, sequence(24), 5_000_000_000L);
            assertTrue(call.isFullyAcceptedByDriver());

            nodeB.pollAvailable();
            nodeA.pollAvailable();

            assertEquals(1, messagesB.size());
            assertArrayEquals(sequence(15), Arrays.copyOf(messagesB.get(0).getPayload(), 15));
            assertEquals(1, messagesA.size());
            assertArrayEquals(new byte[] {42}, messagesA.get(0).getPayload());
            byte[] expectedResp = new byte[24];
            for (int i = 0; i < 24; i++) expectedResp[i] = (byte) (i ^ 0x5A);
            assertArrayEquals(expectedResp, call.getResponse().get().getPayload());
        }
    }


    @Test
    void serviceRequestAndResponseAssembliesSurviveStrayWrongTidAndToggleFrames() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver serverDriver = new TestDriver(-1);
        TestDriver clientDriver = new TestDriver(-1);
        CyphalMessageNode server = node(serverDriver, SERVER, now);
        CyphalMessageNode client = node(clientDriver, CLIENT, now);
        server.registerService(SERVICE, req -> req.getPayload());

        ServiceCall call = client.callService(SERVER, SERVICE, 3, sequence(22), 100);
        List<CanFrame> reqFrames = new ArrayList<CanFrame>(clientDriver.sent);
        serverDriver.enqueue(reqFrames.get(0));
        byte[] strayTid = reqFrames.get(1).getData();
        strayTid[strayTid.length - 1] = (byte) ((strayTid[strayTid.length - 1] & ~0x1F) | 15);
        serverDriver.enqueue(new CanFrame(reqFrames.get(1).getIdentifier(), true, CanFrame.Format.CLASSIC, strayTid, -1));
        byte[] strayToggle = reqFrames.get(1).getData();
        strayToggle[strayToggle.length - 1] ^= 0x20;
        serverDriver.enqueue(new CanFrame(reqFrames.get(1).getIdentifier(), true, CanFrame.Format.CLASSIC, strayToggle, -1));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getInFlightTransfers());
        assertEquals(2, server.getStatistics().getServiceMalformedFrames());
        for (int i = 1; i < reqFrames.size(); i++) serverDriver.enqueue(reqFrames.get(i));
        server.pollAvailable();
        assertEquals(0, server.getStatistics().getInFlightTransfers());

        List<CanFrame> respFrames = new ArrayList<CanFrame>(serverDriver.sent);
        clientDriver.enqueue(respFrames.get(0));
        byte[] badRespToggle = respFrames.get(1).getData();
        badRespToggle[badRespToggle.length - 1] ^= 0x20;
        clientDriver.enqueue(new CanFrame(respFrames.get(1).getIdentifier(), true, CanFrame.Format.CLASSIC, badRespToggle, -1));
        client.pollAvailable();
        assertEquals(1, client.getStatistics().getInFlightTransfers());
        assertFalse(call.getResponse().isDone());
        for (int i = 1; i < respFrames.size(); i++) clientDriver.enqueue(respFrames.get(i));
        client.pollAvailable();
        assertTrue(call.getResponse().isDone());
        assertArrayStartsWith(sequence(22), call.getResponse().get().getPayload());
    }

    @Test
    void unknownServiceFloodDoesNotAllocateOrEvictRegisteredServiceSessions() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 2, 4, 16, 100, 4).build());
        final int[] handled = {0};
        server.registerService(SERVICE, req -> { handled[0]++; return req.getPayload(); });

        // Establish active duplicate-suppression session on the registered service.
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 5, new byte[] {42});
        server.pollAvailable();
        assertEquals(1, handled[0]);
        assertEquals(1, server.getStatistics().getActiveReceiveSessions());

        // Flood 300 unknown services (single-frame and multi-frame) from many client IDs.
        for (int i = 0; i < 150; i++) {
            int fakeClient = 10 + (i % 100);
            if (fakeClient == SERVER) fakeClient++;
            int unknownSvc = (SERVICE + 1 + i) % 512;
            if (unknownSvc == SERVICE) unknownSvc = (SERVICE + 200) % 512;
            enqueueRequest(driver, fakeClient, SERVER, unknownSvc, 4, i % 32, new byte[] {1, 2});
            for (CanFrame f : request(fakeClient, SERVER, unknownSvc, 4, (i + 1) % 32, sequence(20))) {
                driver.enqueue(f);
            }
        }
        // Also send unmatched single-frame and multi-frame responses.
        enqueueResponse(driver, 99, SERVICE, SERVER, 4, 7, new byte[] {9});
        for (CanFrame f : CanTransferCodec.encode(
                CyphalCanId.service(4, SERVICE, SERVER, 98, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier(),
                CanFrame.Format.CLASSIC, sequence(20), 9)) {
            driver.enqueue(f);
        }
        server.pollAvailable();

        assertEquals(300, server.getStatistics().getServiceUnknownRequests());
        assertEquals(2, server.getStatistics().getServiceUnmatchedResponses());
        assertEquals(1, server.getStatistics().getActiveReceiveSessions());
        assertEquals(0, server.getStatistics().getEvictedReceiveStates());
        assertEquals(0, server.getStatistics().getResourceLimitDrops());
        assertEquals(0, server.getStatistics().getServiceMalformedFrames());

        // Registered session duplicate suppression must still be intact.
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 5, new byte[] {42});
        server.pollAvailable();
        assertEquals(1, handled[0]);
        assertEquals(1, server.getStatistics().getServiceDuplicates());
    }

    @Test
    void registeredServiceSessionExhaustionExpirationAndCloseStayBounded() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(50, 50, 3, 6, 16, 100, 4).build());
        server.registerService(SERVICE, req -> req.getPayload());

        for (int clientId = 1; clientId <= 10; clientId++) {
            if (clientId == SERVER) continue;
            enqueueRequest(driver, clientId, SERVER, SERVICE, 3, 0, new byte[] {1});
        }
        server.pollAvailable();
        assertEquals(3, server.getStatistics().getActiveReceiveSessions());
        assertEquals(7, server.getStatistics().getEvictedReceiveStates());

        now.set(51);
        server.poll();
        assertEquals(0, server.getStatistics().getActiveReceiveSessions());

        List<CanFrame> partial = request(CLIENT, SERVER, SERVICE, 3, 1, sequence(25));
        driver.enqueue(partial.get(0));
        server.pollAvailable();
        assertEquals(1, server.getStatistics().getInFlightTransfers());
        server.close();
        assertEquals(0, server.getStatistics().getActiveReceiveSessions());
        assertEquals(0, server.getStatistics().getInFlightTransfers());
    }

    @Test
    void serviceTxSessionsPruneAfterIdleTimeoutPreserveActiveAndWorkPast128Endpoints() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        // Bounded 2 service TX sessions with 100ns transfer-ID timeout.
        CyphalMessageNode client = new CyphalMessageNode(driver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 16, 100, 4).maximumServiceSessions(2).maximumMessageTxSessions(2).build());

        // 1. Call server 20 and complete it at t=0; call server 21 with a pending response kept open.
        ServiceCall s20 = client.callService(20, SERVICE, 3, new byte[] {1}, 500);
        assertEquals(0, s20.getTransferId());
        enqueueResponse(driver, 20, SERVICE, CLIENT, 3, 0, new byte[] {1});
        client.pollAvailable();
        assertTrue(s20.getResponse().isDone());

        ServiceCall s21 = client.callService(21, SERVICE, 3, new byte[] {2}, 500);
        assertEquals(0, s21.getTransferId());

        // Within timeout (t=50), both sessions are retained; a 3rd endpoint hits CAPACITY_EXHAUSTED.
        now.set(50);
        assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED,
                client.callService(22, SERVICE, 3, new byte[] {3}, 500).getStatus());

        // Advance past t=101: s20 is idle with 0 pending calls -> evicted; s21 still has a pending call -> preserved!
        now.set(101);
        ServiceCall s22 = client.callService(22, SERVICE, 3, new byte[] {4}, 500);
        assertEquals(ServiceCall.Status.ACCEPTED, s22.getStatus());
        assertEquals(0, s22.getTransferId());

        // s21 must still accept its response AND allocate TID=1 (not reset to 0!) because it had a pending call.
        enqueueResponse(driver, 21, SERVICE, CLIENT, 3, 0, new byte[] {2});
        client.pollAvailable();
        assertEquals(0, s21.getResponse().get().getTransferId());
        ServiceCall s21Second = client.callService(21, SERVICE, 3, new byte[] {5}, 500);
        assertEquals(ServiceCall.Status.ACCEPTED, s21Second.getStatus());
        assertEquals(1, s21Second.getTransferId());

        // Driver failure still consumes TID monotonically.
        driver.failure = CanSendResult.UNSUPPORTED_FRAME;
        driver.failAt = driver.sendCount + 1;
        ServiceCall failedCall = client.callService(21, SERVICE, 3, new byte[] {6}, 500);
        assertEquals(ServiceCall.Status.UNSUPPORTED_FRAME, failedCall.getStatus());
        assertEquals(2, failedCall.getTransferId());
        driver.failAt = -1;
        assertEquals(3, client.callService(21, SERVICE, 3, new byte[] {7}, 500).getTransferId());

        // Verify a default client (128 sessions) can call >200 distinct (server, service) pairs over time as idle sessions expire.
        AtomicLong sweepNow = new AtomicLong(0);
        TestDriver sweepDriver = new TestDriver(-1);
        CyphalMessageNode sweepClient = new CyphalMessageNode(sweepDriver, CLIENT, CanFrame.Format.CLASSIC,
                sweepNow::get, CyphalMessageNodeLimits.defaults());
        for (int svc = 0; svc < 200; svc++) {
            int remote = 20 + (svc % 20);
            if (remote == CLIENT) remote++;
            ServiceCall c = sweepClient.callService(remote, svc, 3, new byte[] {(byte) svc}, 100);
            assertEquals(ServiceCall.Status.ACCEPTED, c.getStatus());
            enqueueResponse(sweepDriver, remote, svc, CLIENT, 3, c.getTransferId(), new byte[] {1});
            sweepClient.pollAvailable();
            assertTrue(c.getResponse().isDone());
            sweepNow.addAndGet(CyphalMessageNodeLimits.DEFAULT_TRANSFER_ID_TIMEOUT_NANOS + 1);
            sweepClient.poll();
        }
        sweepClient.close();
        client.close();
    }

    @Test
    void canFdServiceRequestAndResponseExactBoundariesAndNonZeroPadding() throws Exception {
        int[] boundaries = {9, 10, 11, 12, 13, 45, 46, 47, 48, 62, 63, 64, 70};
        for (int limit : boundaries) {
            AtomicLong now = new AtomicLong(0);
            TestDriver cDriver = new TestDriver(-1);
            TestDriver sDriver = new TestDriver(-1);
            CyphalMessageNodeLimits lim = limitsBuilder(100, 100, 8, 8, 16, limit, 8).build();
            CyphalMessageNode client = new CyphalMessageNode(cDriver, CLIENT, CanFrame.Format.FD, now::get, lim);
            CyphalMessageNode server = new CyphalMessageNode(sDriver, SERVER, CanFrame.Format.FD, now::get, lim);
            server.registerService(SERVICE, req -> req.getPayload());

            byte[] logical = sequence(limit);
            ServiceCall okCall = client.callService(SERVER, SERVICE, 3, logical, 100);
            assertEquals(ServiceCall.Status.ACCEPTED, okCall.getStatus(), "request limit=" + limit);
            for (CanFrame f : cDriver.sent) sDriver.enqueue(f);
            server.pollAvailable();
            assertEquals(0, server.getStatistics().getResourceLimitDrops(), "server drop at limit=" + limit);
            for (CanFrame f : sDriver.sent) cDriver.enqueue(f);
            client.pollAvailable();
            assertArrayEquals(logical, okCall.getResponse().get().getPayload());

            // 1 byte over limit rejected on request TX without leaking TID.
            assertThrows(IllegalArgumentException.class,
                    () -> client.callService(SERVER, SERVICE, 3, sequence(limit + 1), 100));
            assertEquals(1, client.callService(SERVER, SERVICE, 3, new byte[] {1}, 100).getTransferId());
            client.close();
            server.close();
        }
    }

    private static void assertArrayStartsWith(byte[] expected, byte[] actual) {
        assertTrue(actual.length >= expected.length);
        assertArrayEquals(expected, Arrays.copyOf(actual, expected.length));
    }

    private static void enqueueFdRequest(TestDriver driver, int client, int server, int service,
                                         int priority, int tid, byte[] payload) {
        int id = CyphalCanId.service(priority, service, server, client, CyphalCanId.ServiceRole.REQUEST).toCanIdentifier();
        for (CanFrame frame : CanTransferCodec.encode(id, CanFrame.Format.FD, payload, tid)) driver.enqueue(frame);
    }

    @Test
    @SuppressWarnings("deprecation")
    void receptionTimestampsAndPollingDrivenServiceCallLifecycleWorkAsDocumented() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(64);
        InMemoryCanDriver clientDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver serverDriver = bus.createDriver(caps, 64, false);
        clientDriver.open();
        serverDriver.open();

        AtomicLong clock = new AtomicLong(1_000L);
        CyphalMessageNodeLimits limits = limitsBuilder(500L, 500L, 8, 8, 16, 512, 8).build();
        try (CyphalMessageNode client = new CyphalMessageNode(clientDriver, 10, CanFrame.Format.CLASSIC, clock::get, limits);
             CyphalMessageNode server = new CyphalMessageNode(serverDriver, 20, CanFrame.Format.CLASSIC, clock::get, limits)) {
            final long[] seenReqTs = new long[2];
            server.registerService(7, request -> {
                seenReqTs[0] = request.getReceptionTimestampNanos();
                seenReqTs[1] = request.getReceiveTimestampNanos();
                return new byte[] {42};
            });

            ServiceCall call = client.callService(20, 7, 2, new byte[] {1, 2}, 100L);
            assertTrue(call.isFullyAcceptedByDriver());

            // Without polling, no background thread advances the future.
            assertThrows(TimeoutException.class, () -> call.getResponse().get(5, TimeUnit.MILLISECONDS));

            clock.set(1_050L);
            server.pollAvailable();
            assertEquals(1_050L, seenReqTs[0]);
            assertEquals(seenReqTs[0], seenReqTs[1]);

            clock.set(1_080L);
            client.pollAvailable();
            assertTrue(call.getResponse().isDone());
            ServiceResponse response = call.getResponse().get();
            assertEquals(1_080L, response.getReceptionTimestampNanos());
            assertEquals(response.getReceptionTimestampNanos(), response.getReceiveTimestampNanos());

            // Timeout expires only when poll() advances past timeoutNanos.
            ServiceCall timedOut = client.callService(20, 7, 2, new byte[] {3}, 100L);
            assertTrue(timedOut.isFullyAcceptedByDriver());
            clock.set(1_500L);
            assertFalse(timedOut.getResponse().isDone());
            client.poll();
            assertTrue(timedOut.getResponse().isDone());
            ExecutionException ex = assertThrows(ExecutionException.class, () -> timedOut.getResponse().get());
            assertTrue(ex.getCause() instanceof TimeoutException);
        }
    }

    @Test
    void serviceRequestHalfModuloBoundariesAndPostTimeoutRecoveryFromZero() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode server = new CyphalMessageNode(driver, SERVER, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 16, 128, 8).build());
        List<Integer> acceptedTids = new ArrayList<Integer>();
        server.registerService(SERVICE, req -> {
            acceptedTids.add(req.getTransferId());
            return new byte[] {(byte) req.getTransferId()};
        });

        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {1});
        now.set(10);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 1, new byte[] {2});
        server.pollAvailable();
        assertEquals(Arrays.asList(0, 1), acceptedTids);

        now.set(200);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {3});
        now.set(210);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 15, new byte[] {4});
        server.pollAvailable();
        assertEquals(Arrays.asList(0, 1, 0, 15), acceptedTids);

        now.set(400);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {5});
        server.pollAvailable();
        now.set(410);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 16, new byte[] {6});
        now.set(420);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 31, new byte[] {7});
        now.set(430);
        enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, 0, new byte[] {8});
        server.pollAvailable();
        assertEquals(Arrays.asList(0, 1, 0, 15, 0), acceptedTids);
        assertEquals(2, server.getStatistics().getServiceStaleRequests());
        assertEquals(1, server.getStatistics().getServiceDuplicates());

        int[] postTimeout = {16, 31, 0, 1, 15};
        long t = 550;
        for (int i = 0; i < postTimeout.length; i++) {
            t += 200;
            now.set(t);
            enqueueRequest(driver, CLIENT, SERVER, SERVICE, 3, postTimeout[i], new byte[] {(byte) (20 + i)});
            server.pollAvailable();
        }
        assertEquals(Arrays.asList(0, 1, 0, 15, 0, 16, 31, 0, 1, 15), acceptedTids);
        assertEquals(10, server.getStatistics().getServiceRequestsReceived());
        assertEquals(2, server.getStatistics().getServiceStaleRequests());
        assertEquals(1, server.getStatistics().getServiceDuplicates());
        server.close();
    }

    @Test
    void multiClientConcurrentServiceRequestsOutOfOrderResponsesAndCapacityRecovery() throws Exception {
        AtomicLong now = new AtomicLong(0);
        TestDriver clientDriver = new TestDriver(-1);
        CyphalMessageNode client = new CyphalMessageNode(clientDriver, CLIENT, CanFrame.Format.CLASSIC,
                now::get, limitsBuilder(100, 100, 8, 8, 16, 256, 4).build());

        ServiceCall c0 = client.callService(SERVER, SERVICE, 3, new byte[] {10}, 50);
        ServiceCall c1 = client.callService(SERVER, SERVICE, 3, new byte[] {11}, 50);
        ServiceCall c2 = client.callService(SERVER, SERVICE, 3, new byte[] {12}, 50);
        ServiceCall c3 = client.callService(SERVER, SERVICE, 3, new byte[] {13}, 50);
        ServiceCall overflow = client.callService(SERVER, SERVICE, 3, new byte[] {14}, 50);
        assertEquals(ServiceCall.Status.CAPACITY_EXHAUSTED, overflow.getStatus());
        assertEquals(4, client.getStatistics().getPendingServiceRequests());

        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 31, new byte[] {99});
        enqueueResponse(clientDriver, SERVER + 5, SERVICE, CLIENT, 2, 0, new byte[] {98});
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 3, new byte[] {103});
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 1, new byte[] {101});
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 0, new byte[] {100});
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 2, new byte[] {102});
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 2, 2, new byte[] {102});
        client.pollAvailable();

        assertArrayEquals(new byte[] {100}, c0.getResponse().get().getPayload());
        assertArrayEquals(new byte[] {101}, c1.getResponse().get().getPayload());
        assertArrayEquals(new byte[] {102}, c2.getResponse().get().getPayload());
        assertArrayEquals(new byte[] {103}, c3.getResponse().get().getPayload());
        assertEquals(3, client.getStatistics().getServiceUnmatchedResponses());
        assertEquals(0, client.getStatistics().getPendingServiceRequests());

        ServiceCall t0 = client.callService(SERVER, SERVICE, 3, new byte[] {20}, 20);
        ServiceCall t1 = client.callService(SERVER, SERVICE, 3, new byte[] {21}, 20);
        ServiceCall t2 = client.callService(SERVER, SERVICE, 3, new byte[] {22}, 20);
        ServiceCall t3 = client.callService(SERVER, SERVICE, 3, new byte[] {23}, 20);
        assertEquals(4, t0.getTransferId());
        assertEquals(7, t3.getTransferId());
        now.set(25);
        client.poll();
        assertEquals(0, client.getStatistics().getPendingServiceRequests());
        assertEquals(4, client.getStatistics().getServiceTimedOut());
        assertThrows(ExecutionException.class, () -> t0.getResponse().get());
        assertThrows(ExecutionException.class, () -> t1.getResponse().get());
        assertThrows(ExecutionException.class, () -> t2.getResponse().get());
        assertThrows(ExecutionException.class, () -> t3.getResponse().get());

        ServiceCall recovered = client.callService(SERVER, SERVICE, 3, new byte[] {30}, 50);
        assertEquals(ServiceCall.Status.ACCEPTED, recovered.getStatus());
        assertEquals(8, recovered.getTransferId());
        enqueueResponse(clientDriver, SERVER, SERVICE, CLIENT, 3, 8, new byte[] {108});
        client.pollAvailable();
        assertArrayEquals(new byte[] {108}, recovered.getResponse().get().getPayload());
        assertEquals(0, client.getStatistics().getPendingServiceRequests());
        client.close();
    }

    private static CyphalMessageNodeLimits.Builder limitsBuilder(long transferTimeout, long incompleteTimeout,
                                                                int sessions, int inFlight, int frames,
                                                                int bytes, int pendingRequests) {
        return CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(transferTimeout)
                .incompleteTransferTimeoutNanos(incompleteTimeout)
                .maximumReceiveSessions(sessions)
                .maximumInFlightTransfers(inFlight)
                .maximumFramesPerTransfer(frames)
                .maximumTransferPayloadBytes(bytes)
                .maximumPendingServiceRequests(pendingRequests);
    }

    private static CyphalMessageNode node(CanDriver driver, int local, AtomicLong now) {
        return new CyphalMessageNode(driver, local, CanFrame.Format.CLASSIC, now::get,
                limitsBuilder(100, 100, 16, 16, 64, 4096, 64).build());
    }

    private static List<CanFrame> request(int client, int server, int service, int priority, int tid, byte[] payload) {
        int id = CyphalCanId.service(priority, service, server, client, CyphalCanId.ServiceRole.REQUEST).toCanIdentifier();
        return CanTransferCodec.encode(id, CanFrame.Format.CLASSIC, payload, tid);
    }
    private static void enqueueRequest(TestDriver driver, int client, int server, int service, int priority, int tid, byte[] payload) {
        for (CanFrame frame : request(client, server, service, priority, tid, payload)) driver.enqueue(frame);
    }
    private static void enqueueResponse(TestDriver driver, int server, int service, int client, int priority, int tid, byte[] payload) {
        int id = CyphalCanId.service(priority, service, client, server, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();
        for (CanFrame frame : CanTransferCodec.encode(id, CanFrame.Format.CLASSIC, payload, tid)) driver.enqueue(frame);
    }
    private static byte[] sequence(int length) { byte[] result=new byte[length]; for(int i=0;i<length;i++) result[i]=(byte)i; return result; }

    private static final class TestDriver implements CanDriver {
        private final List<CanFrame> sent = new ArrayList<CanFrame>();
        private final List<CanFrame> queue = new ArrayList<CanFrame>();
        private int failAt, sendCount;
        private CanSendResult failure = CanSendResult.UNSUPPORTED_FRAME;
        private TestDriver(int failAt) { this.failAt=failAt; }
        private void enqueue(CanFrame frame) { queue.add(frame); }
        @Override public void open() { }
        @Override public void close() { }
        @Override public boolean isOpen() { return true; }
        @Override public CanSendResult send(CanFrame frame) { sendCount++; if(failAt>0&&sendCount==failAt)return failure; sent.add(frame); return CanSendResult.SENT; }
        @Override public Optional<CanFrame> poll() { return queue.isEmpty()?Optional.empty():Optional.of(queue.remove(0)); }
        @Override public CanDriverCapabilities getCapabilities() { return CanDriverCapabilities.classicCan(4096); }
    }
}
