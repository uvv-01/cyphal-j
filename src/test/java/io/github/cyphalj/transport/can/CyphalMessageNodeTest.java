package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class CyphalMessageNodeTest {
    private static final int SUBJECT_A = 123;
    private static final int SUBJECT_B = 456;
    private static final int SOURCE = 42;

    @Test
    void publisherBuildsMessageIdentifierAndUsesPerSubjectTransferIds() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        MessagePublishResult a0 = node.publishMessage(SUBJECT_A, 2, new byte[] {1});
        MessagePublishResult b0 = node.publishMessage(SUBJECT_B, 5, new byte[] {2});
        MessagePublishResult a1 = node.publishMessage(SUBJECT_A, 2, new byte[] {3});

        assertTrue(a0.isFullyAcceptedByDriver());
        assertEquals(0, a0.getTransferId());
        assertEquals(0, b0.getTransferId());
        assertEquals(1, a1.getTransferId());
        CyphalCanId id = CyphalCanId.fromCanIdentifier(driver.sent.get(0).getIdentifier());
        assertEquals(CyphalCanId.Kind.MESSAGE, id.getKind());
        assertEquals(SUBJECT_A, id.getSubjectId());
        assertEquals(7, id.getSourceNodeIdOrPseudoId());
        assertEquals(2, id.getPriority());
        assertEquals(0, driver.sent.get(0).getData()[1] & 0x1F);
        assertEquals(0, driver.sent.get(1).getData()[1] & 0x1F);
        assertEquals(1, driver.sent.get(2).getData()[1] & 0x1F);
    }

    @Test
    void publisherReportsPartialAndClosedDriverFailuresWithoutClaimingDelivery() {
        TestDriver driver = new TestDriver(2);
        CyphalMessageNode node = node(driver, new AtomicLong());
        MessagePublishResult partial = node.publishMessage(SUBJECT_A, 4, sequence(20));
        assertFalse(partial.isFullyAcceptedByDriver());
        assertEquals(CanSendResult.UNSUPPORTED_FRAME, partial.getFailure());
        assertEquals(1, partial.getAcceptedFrameCount());
        assertTrue(partial.getFrameCount() > partial.getAcceptedFrameCount());

        driver.failAt = -1;
        MessagePublishResult next = node.publishMessage(SUBJECT_A, 4, new byte[] {9});
        assertEquals(1, next.getTransferId());
        assertTrue(next.isFullyAcceptedByDriver());

        TestDriver closed = new TestDriver(1);
        closed.failAt = 1;
        closed.failure = CanSendResult.DRIVER_CLOSED;
        MessagePublishResult failure = node(closed, new AtomicLong()).publishMessage(SUBJECT_B, 1, new byte[0]);
        assertEquals(CanSendResult.DRIVER_CLOSED, failure.getFailure());
        assertFalse(failure.isFullyAcceptedByDriver());
    }

    @Test
    void canFdLogicalPayloadBoundariesAcceptExactLimitRejectAboveAndRejectNonZeroPadding() {
        int[] boundaries = {9, 10, 11, 12, 13, 45, 46, 47, 48, 62, 63, 64, 70};
        for (int limit : boundaries) {
            TestDriver driver = new TestDriver(-1);
            CyphalMessageNode tx = new CyphalMessageNode(driver, 7, CanFrame.Format.FD,
                    () -> 0L, limits(100, 100, 4, 4, 16, limit));
            CyphalMessageNode rx = new CyphalMessageNode(driver, 8, CanFrame.Format.FD,
                    () -> 0L, limits(100, 100, 4, 4, 16, limit));
            List<CyphalMessage> received = new ArrayList<CyphalMessage>();
            rx.subscribe(SUBJECT_A, received::add);

            byte[] logical = new byte[limit];
            for (int i = 0; i < limit; i++) logical[i] = (byte) (i + 1);
            MessagePublishResult ok = tx.publishMessage(SUBJECT_A, 3, logical);
            assertTrue(ok.isFullyAcceptedByDriver(), "limit=" + limit);
            for (CanFrame f : driver.sent) driver.enqueue(f);
            rx.pollAvailable();
            assertEquals(1, received.size(), "RX failed for exact FD limit=" + limit);
            assertArrayEquals(logical, received.get(0).getPayload());

            // 1 byte above logical limit is rejected on TX without consuming TID.
            byte[] over = new byte[limit + 1];
            over[limit] = 0x5A;
            assertThrows(IllegalArgumentException.class, () -> tx.publishMessage(SUBJECT_A, 3, over));
            assertEquals(1, tx.publishMessage(SUBJECT_A, 3, new byte[limit]).getTransferId());

            // Receiver configured one byte tighter (limit - 1) drops non-zero byte at index limit - 1.
            TestDriver tightDriver = new TestDriver(-1);
            CyphalMessageNode tightRx = new CyphalMessageNode(tightDriver, 9, CanFrame.Format.FD,
                    () -> 0L, limits(100, 100, 4, 4, 16, limit - 1));
            tightRx.subscribe(SUBJECT_A, m -> { });
            for (CanFrame f : CanTransferCodec.encode(
                    CyphalCanId.message(3, SUBJECT_A, 7).toCanIdentifier(), CanFrame.Format.FD, logical, 0)) {
                tightDriver.enqueue(f);
            }
            tightRx.pollAvailable();
            assertEquals(1, tightRx.getStatistics().getResourceLimitDrops(), "tight RX limit=" + (limit - 1));
        }

        // Classic CAN never adds padding, so limit=10 accepts 10 and rejects 11.
        TestDriver classicDriver = new TestDriver(-1);
        CyphalMessageNode classicTx = new CyphalMessageNode(classicDriver, 7, CanFrame.Format.CLASSIC,
                () -> 0L, limits(100, 100, 4, 4, 16, 10));
        CyphalMessageNode classicRx = new CyphalMessageNode(classicDriver, 8, CanFrame.Format.CLASSIC,
                () -> 0L, limits(100, 100, 4, 4, 16, 10));
        List<CyphalMessage> classicRxList = new ArrayList<CyphalMessage>();
        classicRx.subscribe(SUBJECT_A, classicRxList::add);
        assertTrue(classicTx.publishMessage(SUBJECT_A, 3, new byte[10]).isFullyAcceptedByDriver());
        for (CanFrame f : classicDriver.sent) classicDriver.enqueue(f);
        classicRx.pollAvailable();
        assertEquals(1, classicRxList.size());
        assertThrows(IllegalArgumentException.class, () -> classicTx.publishMessage(SUBJECT_A, 3, new byte[11]));

        // Explicit invalid non-zero padding check (single-frame FD 9-byte limit receiving non-zero byte at index 9,
        // and multi-frame FD 70-byte limit receiving non-zero byte at index 70) must be dropped on RX.
        TestDriver padDriver = new TestDriver(-1);
        CyphalMessageNode padRxSf = new CyphalMessageNode(padDriver, 10, CanFrame.Format.FD,
                () -> 0L, limits(100, 100, 4, 4, 16, 9));
        padRxSf.subscribe(SUBJECT_A, m -> { });
        byte[] sfNonZeroPad = new byte[10];
        sfNonZeroPad[9] = 0x01;
        for (CanFrame f : CanTransferCodec.encode(
                CyphalCanId.message(3, SUBJECT_A, 7).toCanIdentifier(), CanFrame.Format.FD, sfNonZeroPad, 0)) {
            padDriver.enqueue(f);
        }
        padRxSf.pollAvailable();
        assertEquals(1, padRxSf.getStatistics().getResourceLimitDrops());

        CyphalMessageNode padRxMf = new CyphalMessageNode(padDriver, 10, CanFrame.Format.FD,
                () -> 0L, limits(100, 100, 4, 4, 16, 70));
        padRxMf.subscribe(SUBJECT_A, m -> { });
        byte[] mfNonZeroPad = new byte[71];
        mfNonZeroPad[70] = 0x01;
        for (CanFrame f : CanTransferCodec.encode(
                CyphalCanId.message(3, SUBJECT_A, 7).toCanIdentifier(), CanFrame.Format.FD, mfNonZeroPad, 1)) {
            padDriver.enqueue(f);
        }
        padRxMf.pollAvailable();
        assertEquals(1, padRxMf.getStatistics().getResourceLimitDrops());
    }

    @Test
    void subscriberDispatchesSingleFrameMetadataAndMultipleSubjects() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(10);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        node.subscribe(SUBJECT_B, received::add);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 4, new byte[] {7, 8}));
        inject(node, driver, encode(SUBJECT_B, SOURCE + 1, 1, 9, new byte[] {5}));

        assertEquals(2, received.size());
        assertEquals(SUBJECT_A, received.get(0).getSubjectId());
        assertEquals(SOURCE, received.get(0).getSourceNodeId());
        assertEquals(3, received.get(0).getPriority());
        assertEquals(4, received.get(0).getTransferId());
        assertEquals(10, received.get(0).getReceptionTimestampNanos());
        assertArrayEquals(new byte[] {7, 8}, received.get(0).getPayload());
        assertEquals(SUBJECT_B, received.get(1).getSubjectId());
    }

    @Test
    void subscriberReassemblesMultiFrameAndInterleavedSessions() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        node.subscribe(SUBJECT_B, received::add);
        List<CanFrame> a = encode(SUBJECT_A, SOURCE, 3, 0, sequence(31));
        List<CanFrame> b = encode(SUBJECT_B, SOURCE + 1, 2, 0, sequence(25));
        assertTrue(a.size() > 1);
        assertTrue(b.size() > 1);
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            if (i < a.size()) driver.enqueue(a.get(i));
            if (i < b.size()) driver.enqueue(b.get(i));
        }
        node.pollAvailable();
        assertEquals(2, received.size());
        CyphalMessage messageA = received.get(0).getSubjectId() == SUBJECT_A ? received.get(0) : received.get(1);
        CyphalMessage messageB = received.get(0).getSubjectId() == SUBJECT_B ? received.get(0) : received.get(1);
        assertArrayStartsWith(sequence(31), messageA.getPayload());
        assertArrayStartsWith(sequence(25), messageB.getPayload());
        assertEquals(0, node.getStatistics().getInFlightTransfers());
    }

    @Test
    void subscriberSupportsPriorityPreemptionWithinSameSession() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        List<CanFrame> low = encode(SUBJECT_A, SOURCE, 6, 0, sequence(35));
        List<CanFrame> high = encode(SUBJECT_A, SOURCE, 1, 1, sequence(36));
        driver.enqueue(low.get(0));
        driver.enqueue(high.get(0));
        for (int i = 1; i < Math.max(low.size(), high.size()); i++) {
            if (i < low.size()) driver.enqueue(low.get(i));
            if (i < high.size()) driver.enqueue(high.get(i));
        }
        node.pollAvailable();
        assertEquals(2, received.size());
        assertEquals(0, received.get(0).getTransferId());
        assertEquals(1, received.get(1).getTransferId());
        assertArrayStartsWith(sequence(35), received.get(0).getPayload());
        assertArrayStartsWith(sequence(36), received.get(1).getPayload());
    }

    @Test
    void laterPriorityTransferWaitsForEarlierTransferInSameSession() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, message -> {
            received.add(message);
            if (message.getTransferId() == 1) {
                driver.enqueue(encode(SUBJECT_A, SOURCE, 1, 3, new byte[] {3}).get(0));
                assertFalse(node.poll(), "reentrant polling waits until the ordered callback batch completes");
            }
        });

        inject(node, driver, encode(SUBJECT_A, SOURCE, 4, 0, new byte[] {0}));
        List<CanFrame> earlier = encode(SUBJECT_A, SOURCE, 6, 1, sequence(30));
        List<CanFrame> later = encode(SUBJECT_A, SOURCE, 1, 2, sequence(31));

        now.set(1);
        driver.enqueue(earlier.get(0));
        node.pollAvailable();
        now.set(2);
        driver.enqueue(later.get(0));
        node.pollAvailable();
        for (int i = 1; i < later.size(); i++) {
            now.set(2 + i);
            driver.enqueue(later.get(i));
            node.pollAvailable();
        }

        assertEquals(1, received.size(), "the later transfer is held while TID 1 is assembling");
        assertEquals(1, node.getStatistics().getBufferedTransfers());
        inject(node, driver, later);
        assertEquals(1, node.getStatistics().getDuplicateTransfers());
        assertEquals(1, node.getStatistics().getBufferedTransfers());

        for (int i = 1; i < earlier.size(); i++) {
            now.set(10 + i);
            driver.enqueue(earlier.get(i));
            node.pollAvailable();
        }

        assertEquals(Arrays.asList(0, 1, 2, 3), transferIds(received));
        assertEquals(0, node.getStatistics().getBufferedTransfers());
        assertEquals(1, node.getStatistics().getReorderedTransfers());
    }

    @Test
    void initialSessionOrdersTransfersWhenReceiveTimestampsAreEqual() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        List<CanFrame> earlier = encode(SUBJECT_A, SOURCE, 6, 0, sequence(30));
        List<CanFrame> later = encode(SUBJECT_A, SOURCE, 1, 1, sequence(31));
        driver.enqueue(earlier.get(0));
        assertEquals(1, node.pollAvailable());

        inject(node, driver, later);
        assertTrue(received.isEmpty(), "the later transfer must wait for the observed earlier assembly");
        assertEquals(1, node.getStatistics().getBufferedTransfers());

        for (int i = 1; i < earlier.size(); i++) driver.enqueue(earlier.get(i));
        node.pollAvailable();

        assertEquals(Arrays.asList(0, 1), transferIds(received));
        assertEquals(0, node.getStatistics().getBufferedTransfers());
    }

    @Test
    void laterTransferIsReleasedWhenEarlierAssemblyTimesOut() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC,
                now::get, limits(100, 10, 8, 8, 32, 4096));
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        inject(node, driver, encode(SUBJECT_A, SOURCE, 4, 0, new byte[] {0}));
        List<CanFrame> earlier = encode(SUBJECT_A, SOURCE, 6, 1, sequence(30));
        List<CanFrame> later = encode(SUBJECT_A, SOURCE, 1, 2, sequence(31));
        driver.enqueue(earlier.get(0));
        node.pollAvailable();
        inject(node, driver, later);

        assertEquals(Arrays.asList(0), transferIds(received));
        assertEquals(1, node.getStatistics().getBufferedTransfers());

        now.set(11);
        assertFalse(node.poll(), "an empty poll advances deterministic timeout processing");
        assertEquals(Arrays.asList(0, 2), transferIds(received));
        assertEquals(1, node.getStatistics().getTimedOutTransfers());
        assertEquals(0, node.getStatistics().getBufferedTransfers());
    }

    @Test
    void transferIdSequenceUsesModuloWrapAndSuppressesLateStaleId() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 30, new byte[] {30}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 31, new byte[] {31}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {0}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 31, new byte[] {99}));
        assertEquals(Arrays.asList(30, 31, 0), transferIds(received));
        assertEquals(1, node.getStatistics().getStaleTransfers());
    }

    @Test
    void differentSourcesOnSameSubjectKeepOrderingStateIndependent() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 5, new byte[] {1}));
        inject(node, driver, encode(SUBJECT_A, SOURCE + 1, 3, 1, new byte[] {2}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 6, new byte[] {3}));
        assertEquals(Arrays.asList(5, 1, 6), transferIds(received));
        assertEquals(Arrays.asList(SOURCE, SOURCE + 1, SOURCE), sourceIds(received));
    }

    @Test
    void malformedCrcAndOutOfOrderFramesAreRejectedAndCleanedUp() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        List<CanFrame> frames = encode(SUBJECT_A, SOURCE, 3, 0, sequence(30));
        byte[] bad = frames.get(1).getData();
        bad[bad.length - 1] ^= 0x20;
        driver.enqueue(frames.get(0));
        driver.enqueue(new CanFrame(frames.get(1).getIdentifier(), true,
                frames.get(1).getFormat(), bad, -1));
        node.pollAvailable();
        assertTrue(received.isEmpty());
        // Stray wrong-toggle continuation preserves active assembly until completion or timeout.
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getMalformedFrames());
        now.addAndGet(101);
        node.poll();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getTimedOutTransfers());

        List<CanFrame> corruptCrc = new ArrayList<CanFrame>(encode(SUBJECT_A, SOURCE, 3, 1, sequence(30)));
        CanFrame last = corruptCrc.get(corruptCrc.size() - 1);
        byte[] data = last.getData();
        data[0] ^= 1;
        corruptCrc.set(corruptCrc.size() - 1,
                new CanFrame(last.getIdentifier(), true, last.getFormat(), data, -1));
        inject(node, driver, corruptCrc);
        assertTrue(received.isEmpty());
        assertEquals(2, node.getStatistics().getMalformedFrames());
        assertEquals(0, node.getStatistics().getInFlightTransfers());
    }

    @Test
    void newSingleFrameReplacesAnAbandonedSamePriorityAssembly() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        List<CanFrame> abandoned = encode(SUBJECT_A, SOURCE, 3, 0, sequence(30));
        driver.enqueue(abandoned.get(0));
        driver.enqueue(encode(SUBJECT_A, SOURCE, 3, 1, new byte[] {9}).get(0));
        node.pollAvailable();
        assertEquals(1, received.size());
        assertArrayEquals(new byte[] {9}, received.get(0).getPayload());
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        for (int i = 1; i < abandoned.size(); i++) driver.enqueue(abandoned.get(i));
        node.pollAvailable();
        assertEquals(1, received.size());
        assertTrue(node.getStatistics().getMalformedFrames() > 0);
    }

    @Test
    void duplicateTransferIsRejectedUntilTransferIdTimeoutThenAccepted() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(100);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        List<CanFrame> same = encode(SUBJECT_A, SOURCE, 3, 7, new byte[] {1});
        inject(node, driver, same);
        inject(node, driver, same);
        assertEquals(1, received.size());
        assertEquals(1, node.getStatistics().getDuplicateTransfers());
        List<CanFrame> next = encode(SUBJECT_A, SOURCE, 3, 8, new byte[] {2});
        inject(node, driver, next);
        inject(node, driver, next);
        assertEquals(2, received.size());
        assertEquals(2, node.getStatistics().getDuplicateTransfers());
        now.set(100 + CyphalMessageNodeLimits.DEFAULT_TRANSFER_ID_TIMEOUT_NANOS + 1);
        inject(node, driver, next);
        assertEquals(3, received.size());
    }

    @Test
    void incompleteTransfersExpireAndTimeoutAllowsAnyNextTransferId() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNodeLimits limits = limits(10, 10, 4, 4, 10, 100);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC, now::get, limits);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        List<CanFrame> incomplete = encode(SUBJECT_A, SOURCE, 3, 0, sequence(30));
        driver.enqueue(incomplete.get(0));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        now.set(11);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 19, new byte[] {2}));
        assertEquals(1, node.getStatistics().getTimedOutTransfers());
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(1, received.size());
        assertEquals(19, received.get(0).getTransferId());
        driver.enqueue(incomplete.get(1));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getMalformedFrames());
        assertEquals(1, received.size());
    }

    @Test
    void transferIdGapsAreAcceptedBecauseTransfersCanBeLost() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 31, new byte[] {1}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {2}));
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 2, new byte[] {3}));
        assertEquals(3, received.size());
        assertEquals(0, node.getStatistics().getDuplicateTransfers());
    }

    @Test
    void sessionAndFrameLimitsAreBoundedAndEvictionIsObservable() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong();
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC, now::get,
                limits(100, 100, 1, 1, 1, 100));
        node.subscribe(SUBJECT_A, message -> { });
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {1}));
        inject(node, driver, encode(SUBJECT_A, SOURCE + 1, 3, 0, new byte[] {2}));
        assertEquals(1, node.getStatistics().getActiveReceiveSessions());
        assertEquals(1, node.getStatistics().getEvictedReceiveStates());

        List<CanFrame> multi = encode(SUBJECT_A, SOURCE + 1, 3, 1, sequence(30));
        driver.enqueue(multi.get(0));
        driver.enqueue(multi.get(1));
        node.pollAvailable();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertTrue(node.getStatistics().getResourceLimitDrops() > 0);
    }

    @Test
    void callbackExceptionsAreIsolatedAndCallbacksRunOnPollThread() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<Thread> callbackThreads = new ArrayList<Thread>();
        node.subscribe(SUBJECT_A, message -> { throw new IllegalStateException("test callback"); });
        node.subscribe(SUBJECT_A, message -> callbackThreads.add(Thread.currentThread()));
        Thread pollingThread = Thread.currentThread();
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {1}));
        assertEquals(Arrays.asList(pollingThread), callbackThreads);
        assertEquals(1, node.getStatistics().getCallbackExceptions());
    }

    @Test
    void listenerRemovalAndImmutablePayloadAreEnforced() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        CyphalMessageNode.Subscription subscription = node.subscribe(SUBJECT_A, received::add);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {4}));
        byte[] copy = received.get(0).getPayload();
        copy[0] = 99;
        assertArrayEquals(new byte[] {4}, received.get(0).getPayload());
        subscription.close();
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 1, new byte[] {5}));
        assertEquals(1, received.size());
    }


    @Test
    void strayWrongTidAndWrongToggleContinuationsPreserveActiveMultiFrameAssembly() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = node(driver, now);
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        byte[] expected = sequence(22);
        List<CanFrame> valid = encode(SUBJECT_A, SOURCE, 3, 2, expected);
        assertTrue(valid.size() >= 3);

        // Case A & C: frame 0 starts TID=2, interrupted by wrong-TID continuation (TID=9), then legitimate frames complete.
        driver.enqueue(valid.get(0));
        byte[] wrongTidData = valid.get(1).getData();
        wrongTidData[wrongTidData.length - 1] = (byte) ((wrongTidData[wrongTidData.length - 1] & ~0x1F) | 9);
        driver.enqueue(new CanFrame(valid.get(1).getIdentifier(), true, valid.get(1).getFormat(), wrongTidData, -1));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getMalformedFrames());
        assertTrue(received.isEmpty());

        for (int i = 1; i < valid.size(); i++) {
            driver.enqueue(valid.get(i));
        }
        node.pollAvailable();
        assertEquals(1, received.size());
        assertEquals(2, received.get(0).getTransferId());
        assertArrayStartsWith(expected, received.get(0).getPayload());
        assertEquals(0, node.getStatistics().getInFlightTransfers());

        // Case B & F: next transfer TID=3 interrupted repeatedly by wrong-toggle continuation before valid frames complete.
        byte[] expected2 = sequence(23);
        List<CanFrame> valid2 = encode(SUBJECT_A, SOURCE, 3, 3, expected2);
        driver.enqueue(valid2.get(0));
        for (int rep = 0; rep < 3; rep++) {
            byte[] wrongToggle = valid2.get(1).getData();
            wrongToggle[wrongToggle.length - 1] ^= 0x20;
            driver.enqueue(new CanFrame(valid2.get(1).getIdentifier(), true, valid2.get(1).getFormat(), wrongToggle, -1));
        }
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        assertEquals(4, node.getStatistics().getMalformedFrames());
        for (int i = 1; i < valid2.size(); i++) {
            driver.enqueue(valid2.get(i));
        }
        node.pollAvailable();
        assertEquals(2, received.size());
        assertEquals(3, received.get(1).getTransferId());
        assertArrayStartsWith(expected2, received.get(1).getPayload());
        assertEquals(0, node.getStatistics().getInFlightTransfers());

        // Case D: valid new start-of-transfer at another priority coexists while earlier assembly finishes,
        // and valid new same-priority start replaces abandoned assembly without corruption.
        List<CanFrame> prio5 = encode(SUBJECT_A, SOURCE, 5, 4, sequence(20));
        List<CanFrame> prio2 = encode(SUBJECT_A, SOURCE, 2, 5, sequence(20));
        driver.enqueue(prio5.get(0));
        driver.enqueue(prio2.get(0));
        node.pollAvailable();
        assertEquals(2, node.getStatistics().getInFlightTransfers());
        for (int i = 1; i < prio2.size(); i++) driver.enqueue(prio2.get(i));
        for (int i = 1; i < prio5.size(); i++) driver.enqueue(prio5.get(i));
        node.pollAvailable();
        assertEquals(4, received.size());
        assertEquals(Arrays.asList(2, 3, 4, 5), transferIds(received));
        assertEquals(0, node.getStatistics().getInFlightTransfers());

        // Case E: wrong-TID noise cannot prevent timeout cleanup of abandoned assembly; subsequent valid transfer succeeds.
        List<CanFrame> abandoned = encode(SUBJECT_A, SOURCE, 4, 6, sequence(20));
        driver.enqueue(abandoned.get(0));
        driver.enqueue(new CanFrame(abandoned.get(1).getIdentifier(), true, abandoned.get(1).getFormat(), wrongTidData, -1));
        node.pollAvailable();
        assertEquals(1, node.getStatistics().getInFlightTransfers());
        now.addAndGet(101);
        node.poll();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getTimedOutTransfers());
        inject(node, driver, encode(SUBJECT_A, SOURCE, 4, 7, new byte[] {42}));
        assertEquals(5, received.size());
        assertEquals(7, received.get(4).getTransferId());
    }

    @Test
    void ignoresUnknownSubjectsAndAcceptsAnonymousSingleFrameMessages() {
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = node(driver, new AtomicLong());
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);
        inject(node, driver, encode(SUBJECT_B, SOURCE, 3, 0, new byte[] {1}));
        int anonymousId = CyphalCanId.message(3, SUBJECT_A, 17, true).toCanIdentifier();
        driver.enqueue(new CanFrame(anonymousId, true, CanFrame.Format.CLASSIC,
                new byte[] {9, (byte) 0xE0}, -1));
        node.pollAvailable();
        assertEquals(1, received.size());
        assertTrue(received.get(0).isAnonymous());
        assertEquals(-1, received.get(0).getSourceNodeId());
        assertEquals(1, node.getStatistics().getIgnoredFrames());
    }

    private static CyphalMessageNode node(TestDriver driver, AtomicLong now) {
        return new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC, now::get,
                limits(100, 100, 16, 16, 64, 4096));
    }

    @Test
    void messageTxSessionsAreBoundedPrunedOnIdleTimeoutPreservedWithinTimeoutAndClearedOnClose() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNodeLimits custom = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(100)
                .incompleteTransferTimeoutNanos(100)
                .maximumReceiveSessions(8)
                .maximumInFlightTransfers(8)
                .maximumFramesPerTransfer(16)
                .maximumTransferPayloadBytes(100)
                .maximumServiceSessions(8)
                .maximumPendingServiceRequests(8)
                .maximumMessageTxSessions(3)
                .build();
        CyphalMessageNode node = new CyphalMessageNode(driver, 42, CanFrame.Format.CLASSIC, now::get, custom);

        assertEquals(0, node.publishMessage(100, 3, new byte[] {1}).getTransferId());
        assertEquals(0, node.publishMessage(101, 3, new byte[] {2}).getTransferId());
        assertEquals(0, node.publishMessage(102, 3, new byte[] {3}).getTransferId());
        // Within transfer-ID timeout all 3 sessions are active, so a 4th subject is rejected cleanly.
        now.set(50);
        assertThrows(IllegalStateException.class, () -> node.publishMessage(103, 3, new byte[] {4}));
        // Publishing again to existing subject 100 preserves its monotonic TID=1 and refreshes LRU timestamp to 50.
        assertEquals(1, node.publishMessage(100, 3, new byte[] {5}).getTransferId());

        // Advance past timeout for 101 and 102 (last used at 0), while keeping 100 alive at now=101 (< 50+100).
        now.set(101);
        assertEquals(2, node.publishMessage(100, 3, new byte[] {6}).getTransferId());
        // Subjects 101 & 102 timed out (>100ns idle), so subjects 103 & 104 reclaim their slots cleanly.
        assertEquals(0, node.publishMessage(103, 3, new byte[] {7}).getTransferId());
        assertEquals(0, node.publishMessage(104, 3, new byte[] {8}).getTransferId());
        // Failed transmit still consumes TID cleanly and preserves sequence.
        driver.failure = CanSendResult.UNSUPPORTED_FRAME;
        driver.failAt = driver.sendCount + 1;
        MessagePublishResult failed = node.publishMessage(100, 3, new byte[] {9});
        assertEquals(3, failed.getTransferId());
        assertFalse(failed.isFullyAcceptedByDriver());
        driver.failAt = -1;
        assertEquals(4, node.publishMessage(100, 3, new byte[] {10}).getTransferId());

        node.close();
        assertThrows(IllegalStateException.class, () -> node.publishMessage(100, 3, new byte[] {11}));
        // New node over same driver resets deterministically and supports concurrent publishing within TX bounds.
        CyphalMessageNode reopened = new CyphalMessageNode(driver, 42, CanFrame.Format.CLASSIC, now::get, custom);
        assertEquals(0, reopened.publishMessage(100, 3, new byte[] {12}).getTransferId());
        reopened.close();
    }

    @Test
    void anonymousNodeAndAnonymousMessagePublicationEnforceNormativeRules() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode anon = CyphalMessageNode.anonymous(driver, CanFrame.Format.CLASSIC,
                now::get, CyphalMessageNodeLimits.defaults());
        assertTrue(anon.isAnonymous());
        assertEquals(CyphalMessageNode.ANONYMOUS_NODE_ID, anon.getLocalNodeId());

        // Anonymous endpoint cannot publish node-addressed messages or invoke/register services.
        assertThrows(IllegalStateException.class, () -> anon.publishMessage(SUBJECT_A, 3, new byte[] {1}));
        assertThrows(IllegalStateException.class, () -> anon.callService(7, 10, 3, new byte[] {1}, 100));
        assertThrows(IllegalStateException.class, () -> anon.registerService(10, req -> new byte[0]));

        // Anonymous publication must reject multi-frame payloads (>7 bytes in Classic CAN).
        assertThrows(IllegalArgumentException.class, () -> anon.publishAnonymousMessage(SUBJECT_A, 2, new byte[8]));
        MessagePublishResult pub1 = anon.publishAnonymousMessage(SUBJECT_A, 2, new byte[] {1, 2, 3});
        assertTrue(pub1.isFullyAcceptedByDriver());
        assertEquals(1, pub1.getFrameCount());
        assertEquals(0, pub1.getTransferId());
        CyphalCanId wireId1 = CyphalCanId.fromFrame(driver.sent.get(0));
        assertTrue(wireId1.isAnonymous());
        assertEquals(SUBJECT_A, wireId1.getSubjectId());

        // Explicit pseudoNodeId validation and variation across auto calls.
        assertThrows(IllegalArgumentException.class, () -> anon.publishAnonymousMessage(SUBJECT_A, 2, 128, new byte[] {1}));
        assertTrue(anon.publishAnonymousMessage(SUBJECT_A, 2, 77, new byte[] {4, 5}).isFullyAcceptedByDriver());
        assertEquals(77, CyphalCanId.fromFrame(driver.sent.get(1)).getSourceNodeIdOrPseudoId());
        assertTrue(anon.publishAnonymousMessage(SUBJECT_A, 2, new byte[] {1, 2, 3}).isFullyAcceptedByDriver());
        assertNotEquals(wireId1.getSourceNodeIdOrPseudoId(),
                CyphalCanId.fromFrame(driver.sent.get(2)).getSourceNodeIdOrPseudoId());

        // Anonymous node can subscribe and ignore addressed service traffic cleanly.
        List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
        anon.subscribe(SUBJECT_A, rx::add);
        driver.enqueue(driver.sent.get(0));
        driver.enqueue(CanTransferCodec.encode(
                CyphalCanId.service(2, 10, 0, 7, CyphalCanId.ServiceRole.REQUEST).toCanIdentifier(),
                CanFrame.Format.CLASSIC, new byte[] {9}, 0).get(0));
        anon.pollAvailable();
        assertEquals(1, rx.size());
        assertTrue(rx.get(0).isAnonymous());
        assertEquals(1, anon.getStatistics().getIgnoredFrames());
        anon.close();

        // CAN FD anonymous supports up to 63 bytes single-frame and rejects 64+ bytes;
        // assigned-ID nodes preserve TX session TIDs across anonymous sends.
        TestDriver fdDriver = new TestDriver(-1);
        CyphalMessageNode assignedFd = new CyphalMessageNode(fdDriver, 42, CanFrame.Format.FD,
                now::get, CyphalMessageNodeLimits.defaults());
        assertFalse(assignedFd.isAnonymous());
        assertEquals(0, assignedFd.publishMessage(SUBJECT_A, 3, new byte[] {1}).getTransferId());
        assertTrue(assignedFd.publishAnonymousMessage(SUBJECT_A, 2, new byte[63]).isFullyAcceptedByDriver());
        assertThrows(IllegalArgumentException.class, () -> assignedFd.publishAnonymousMessage(SUBJECT_A, 2, new byte[64]));
        assertEquals(1, assignedFd.publishMessage(SUBJECT_A, 3, new byte[] {2}).getTransferId());
        assignedFd.close();
    }

    @Test
    void messageRxHalfModuloBoundariesAndPostTimeoutRecoveryFromZero() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(0);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC,
                now::get, limits(100, 100, 8, 8, 16, 256));
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {10}));
        now.set(10);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 1, new byte[] {11}));
        assertEquals(Arrays.asList(0, 1), transferIds(received));
        assertEquals(0, node.getStatistics().getStaleTransfers());

        now.set(200);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {12}));
        now.set(210);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 15, new byte[] {13}));
        assertEquals(Arrays.asList(0, 1, 0, 15), transferIds(received));
        assertEquals(0, node.getStatistics().getStaleTransfers());

        now.set(400);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {14}));
        now.set(410);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 16, new byte[] {15}));
        assertEquals(1, node.getStatistics().getStaleTransfers());
        now.set(420);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 31, new byte[] {16}));
        assertEquals(2, node.getStatistics().getStaleTransfers());
        now.set(430);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 0, new byte[] {17}));
        assertEquals(1, node.getStatistics().getDuplicateTransfers());
        assertEquals(Arrays.asList(0, 1, 0, 15, 0), transferIds(received));
        assertEquals(0, node.getStatistics().getInFlightTransfers());

        now.set(440);
        inject(node, driver, encode(SUBJECT_A, SOURCE, 3, 16, sequence(12)));
        assertEquals(3, node.getStatistics().getStaleTransfers());
        assertEquals(0, node.getStatistics().getInFlightTransfers());

        long[] postTimeoutIds = {16, 31, 0, 1, 15};
        long t = 550;
        for (int idx = 0; idx < postTimeoutIds.length; idx++) {
            t += 200;
            now.set(t);
            inject(node, driver, encode(SUBJECT_A, SOURCE, 3, (int) postTimeoutIds[idx], new byte[] {(byte) (30 + idx)}));
        }
        assertEquals(Arrays.asList(0, 1, 0, 15, 0, 16, 31, 0, 1, 15), transferIds(received));
        assertEquals(3, node.getStatistics().getStaleTransfers());
        assertEquals(1, node.getStatistics().getDuplicateTransfers());
        assertEquals(1, node.getStatistics().getActiveReceiveSessions());
    }

    @Test
    void selfSourceMessageFollowsDriverLoopbackPolicyWhileServicesRejectSelfSource() {
        AtomicLong now = new AtomicLong(0);
        InMemoryCanBus noLoopBus = new InMemoryCanBus();
        InMemoryCanDriver noLoopDrv = noLoopBus.createDriver(CanDriverCapabilities.classicCan(16), 16, false);
        noLoopDrv.open();
        try (CyphalMessageNode noLoop = new CyphalMessageNode(noLoopDrv, 42, CanFrame.Format.CLASSIC,
                now::get, limits(100, 100, 8, 8, 16, 256))) {
            List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
            noLoop.subscribe(SUBJECT_A, rx::add);
            assertTrue(noLoop.publishMessage(SUBJECT_A, 3, new byte[] {1, 2}).isFullyAcceptedByDriver());
            noLoop.pollAvailable();
            assertTrue(rx.isEmpty());
            assertEquals(0, noLoop.getStatistics().getActiveReceiveSessions());
        }

        InMemoryCanBus loopBus = new InMemoryCanBus();
        InMemoryCanDriver loopDrv = loopBus.createDriver(CanDriverCapabilities.classicCan(32), 32, true);
        InMemoryCanDriver rawDrv = loopBus.createDriver(CanDriverCapabilities.classicCan(32), 32, false);
        loopDrv.open();
        rawDrv.open();
        try (CyphalMessageNode node = new CyphalMessageNode(loopDrv, 42, CanFrame.Format.CLASSIC,
                now::get, limits(100, 100, 8, 8, 16, 256))) {
            List<CyphalMessage> rx = new ArrayList<CyphalMessage>();
            node.subscribe(SUBJECT_A, rx::add);
            node.registerService(10, req -> new byte[] {99});

            assertTrue(node.publishMessage(SUBJECT_A, 3, new byte[] {5, 6}).isFullyAcceptedByDriver());
            int remoteMsgId = CyphalCanId.message(3, SUBJECT_A, 43).toCanIdentifier();
            rawDrv.send(CanTransferCodec.encode(remoteMsgId, CanFrame.Format.CLASSIC, new byte[] {7}, 0).get(0));
            int anonMsgId = CyphalCanId.message(3, SUBJECT_A, 11, true).toCanIdentifier();
            rawDrv.send(CanTransferCodec.encode(anonMsgId, CanFrame.Format.CLASSIC, new byte[] {8}, 0).get(0));
            int selfSvcReq = CyphalCanId.service(3, 10, 42, 42, CyphalCanId.ServiceRole.REQUEST).toCanIdentifier();
            rawDrv.send(CanTransferCodec.encode(selfSvcReq, CanFrame.Format.CLASSIC, new byte[] {1}, 0).get(0));
            int selfSvcResp = CyphalCanId.service(3, 10, 42, 42, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();
            rawDrv.send(CanTransferCodec.encode(selfSvcResp, CanFrame.Format.CLASSIC, new byte[] {2}, 0).get(0));

            node.pollAvailable();
            assertEquals(3, rx.size());
            assertEquals(42, rx.get(0).getSourceNodeId());
            assertEquals(43, rx.get(1).getSourceNodeId());
            assertTrue(rx.get(2).isAnonymous());
            assertEquals(2, node.getStatistics().getIgnoredFrames());
            assertEquals(0, node.getStatistics().getServiceRequestsReceived());
        }
    }

    @Test
    void canFdAnonymousAdversarialAndMultiFrameRecovery() {
        AtomicLong now = new AtomicLong(0);
        TestDriver driver = new TestDriver(-1);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.FD,
                now::get, limits(100, 100, 8, 8, 16, 160));
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        byte[] anon63 = sequence(63);
        int anonId = CyphalCanId.message(2, SUBJECT_A, 77, true).toCanIdentifier();
        driver.enqueue(CanTransferCodec.encode(anonId, CanFrame.Format.FD, anon63, 0).get(0));
        node.pollAvailable();
        assertEquals(1, received.size());
        assertTrue(received.get(0).isAnonymous());
        assertArrayEquals(anon63, received.get(0).getPayload());

        TestDriver anonPadDriver = new TestDriver(-1);
        CyphalMessageNode tightNode = new CyphalMessageNode(anonPadDriver, 8, CanFrame.Format.FD,
                now::get, limits(100, 100, 8, 8, 16, 10));
        List<CyphalMessage> tightRxList = new ArrayList<CyphalMessage>();
        tightNode.subscribe(SUBJECT_A, tightRxList::add);
        byte[] badAnonPad = new byte[12];
        badAnonPad[10] = 0x42;
        badAnonPad[11] = (byte) 0xE0;
        byte[] badAnonEot0 = new byte[12];
        badAnonEot0[11] = (byte) 0xA0;
        byte[] badAnonToggle0 = new byte[12];
        badAnonToggle0[11] = (byte) 0xC0;
        anonPadDriver.enqueue(new CanFrame(anonId, true, CanFrame.Format.FD, badAnonPad, -1));
        anonPadDriver.enqueue(new CanFrame(anonId, true, CanFrame.Format.FD, badAnonEot0, -1));
        anonPadDriver.enqueue(new CanFrame(anonId, true, CanFrame.Format.FD, badAnonToggle0, -1));
        anonPadDriver.enqueue(CanTransferCodec.encode(anonId, CanFrame.Format.FD, sequence(10), 0).get(0));
        tightNode.pollAvailable();
        assertEquals(1, tightNode.getStatistics().getResourceLimitDrops());
        assertEquals(2, tightNode.getStatistics().getMalformedFrames());
        assertEquals(1, tightRxList.size());
        assertArrayEquals(sequence(10), tightRxList.get(0).getPayload());
        tightNode.close();

        int srcId = CyphalCanId.message(3, SUBJECT_A, SOURCE).toCanIdentifier();
        driver.enqueue(new CanFrame(srcId, true, CanFrame.Format.FD, new byte[0], -1));
        byte[] shortStart = new byte[32];
        shortStart[31] = (byte) 0xA1;
        driver.enqueue(new CanFrame(srcId, true, CanFrame.Format.FD, shortStart, -1));

        List<CanFrame> badCrcMf = new ArrayList<CanFrame>(
                CanTransferCodec.encode(srcId, CanFrame.Format.FD, sequence(150), 2));
        byte[] corruptedLast = badCrcMf.get(badCrcMf.size() - 1).getData();
        corruptedLast[corruptedLast.length - 2] ^= 0x55;
        badCrcMf.set(badCrcMf.size() - 1,
                new CanFrame(srcId, true, CanFrame.Format.FD, corruptedLast, -1));
        for (CanFrame f : badCrcMf) driver.enqueue(f);

        driver.enqueue(badCrcMf.get(0));
        byte[] emptyEot = new byte[] { (byte) 0x42 };
        driver.enqueue(new CanFrame(srcId, true, CanFrame.Format.FD, emptyEot, -1));

        byte[] over161 = sequence(161);
        over161[160] = 0x7F;
        for (CanFrame f : CanTransferCodec.encode(srcId, CanFrame.Format.FD, over161, 3)) driver.enqueue(f);
        node.pollAvailable();
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        assertEquals(1, node.getStatistics().getResourceLimitDrops());
        assertTrue(node.getStatistics().getMalformedFrames() >= 4);

        List<CanFrame> valid150 = CanTransferCodec.encode(srcId, CanFrame.Format.FD, sequence(150), 4);
        assertEquals(3, valid150.size());
        driver.enqueue(valid150.get(0));
        byte[] strayWrongTid = valid150.get(1).getData();
        strayWrongTid[strayWrongTid.length - 1] = (byte) ((strayWrongTid[strayWrongTid.length - 1] & ~0x1F) | 9);
        driver.enqueue(new CanFrame(srcId, true, CanFrame.Format.FD, strayWrongTid, -1));
        byte[] strayWrongToggle = valid150.get(1).getData();
        strayWrongToggle[strayWrongToggle.length - 1] ^= 0x20;
        driver.enqueue(new CanFrame(srcId, true, CanFrame.Format.FD, strayWrongToggle, -1));
        driver.enqueue(valid150.get(1));
        driver.enqueue(valid150.get(2));
        node.pollAvailable();

        assertEquals(2, received.size());
        assertEquals(4, received.get(1).getTransferId());
        byte[] got150 = received.get(1).getPayload();
        assertArrayStartsWith(sequence(150), got150);
        for (int i = 150; i < got150.length; i++) assertEquals(0, got150[i]);
        assertEquals(0, node.getStatistics().getInFlightTransfers());
        node.close();
    }

    @Test
    void repeatedIdlePollingReturnsFalseAdvancesTimeoutsAndResumesCleanly() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(100);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC,
                now::get, limits(100, 10, 8, 8, 32, 4096));
        List<CyphalMessage> received = new ArrayList<CyphalMessage>();
        node.subscribe(SUBJECT_A, received::add);

        for (int i = 0; i < 64; i++) {
            assertFalse(node.poll());
            now.addAndGet(1);
        }
        assertEquals(0, node.pollAvailable());
        assertTrue(received.isEmpty());
        assertEquals(0, node.getStatistics().getReceivedFrames());
        assertEquals(0, node.getStatistics().getDispatchedTransfers());

        // Start a multi-frame transfer and verify idle poll expires it, plus expires a pending service call.
        List<CanFrame> incomplete = encode(SUBJECT_A, SOURCE, 3, 0, sequence(20));
        driver.enqueue(incomplete.get(0));
        assertTrue(node.poll());
        assertFalse(node.poll());
        ServiceCall call = node.callService(SOURCE, 17, 2, new byte[] {9}, 5);
        assertEquals(ServiceCall.Status.ACCEPTED, call.getStatus());

        now.addAndGet(11);
        assertFalse(node.poll(), "idle poll still advances timers without incoming frames");
        assertEquals(1, node.getStatistics().getTimedOutTransfers());
        assertEquals(1, node.getStatistics().getServiceTimedOut());
        assertTrue(call.getResponse().isDone());
        try {
            call.getResponse().get(0, TimeUnit.MILLISECONDS);
            fail("expected TimeoutException from timed-out service call");
        } catch (Exception ex) {
            assertTrue(ex.getCause() instanceof TimeoutException);
        }

        // Subsequent normal frame resumes cleanly, then goes idle again.
        driver.enqueue(encode(SUBJECT_A, SOURCE, 3, 1, new byte[] {42, 43}).get(0));
        assertTrue(node.poll());
        assertFalse(node.poll());
        assertEquals(1, received.size());
        assertArrayEquals(new byte[] {42, 43}, received.get(0).getPayload());
        node.close();
    }

    @Test
    void pollingSingleAvailableMultipleAvailableMultiFrameAndCallbackOrder() {
        TestDriver driver = new TestDriver(-1);
        AtomicLong now = new AtomicLong(1);
        CyphalMessageNode node = new CyphalMessageNode(driver, 7, CanFrame.Format.CLASSIC,
                now::get, limits(1000, 500, 8, 8, 32, 4096));
        List<Integer> seenTids = new ArrayList<Integer>();
        AtomicBoolean reentrantPollResult = new AtomicBoolean(true);
        AtomicReference<CyphalMessageNode.Subscription> oneShotRef =
                new AtomicReference<CyphalMessageNode.Subscription>();

        node.subscribe(SUBJECT_A, message -> {
            seenTids.add(message.getTransferId());
            if (message.getTransferId() == 0) {
                reentrantPollResult.set(node.poll());
            }
        });
        oneShotRef.set(node.subscribe(SUBJECT_A, message -> {
            CyphalMessageNode.Subscription sub = oneShotRef.get();
            if (sub != null) sub.close();
        }));

        // 1. Poll with one available frame -> consumes 1, then returns false.
        driver.enqueue(encode(SUBJECT_A, SOURCE, 4, 0, new byte[] {1}).get(0));
        assertTrue(node.poll());
        assertFalse(node.poll());
        assertFalse(reentrantPollResult.get(), "reentrant poll during callback must return false");

        // 2. Multiple available single frames drained in FIFO order via pollAvailable().
        driver.enqueue(encode(SUBJECT_A, SOURCE, 4, 1, new byte[] {2}).get(0));
        driver.enqueue(encode(SUBJECT_A, SOURCE, 4, 2, new byte[] {3}).get(0));
        assertEquals(2, node.pollAvailable());
        assertEquals(Arrays.asList(0, 1, 2), seenTids);

        // 3. Multi-frame transfer interleaved with idle polls, plus priority preemption unblocking deferred order.
        List<CanFrame> lowPrio = encode(SUBJECT_A, SOURCE, 6, 3, sequence(18));
        List<CanFrame> highPrio = encode(SUBJECT_A, SOURCE, 1, 4, sequence(19));
        driver.enqueue(lowPrio.get(0));
        assertTrue(node.poll());
        assertFalse(node.poll());
        for (CanFrame f : highPrio) driver.enqueue(f);
        assertEquals(highPrio.size(), node.pollAvailable());
        // TID 4 (higher priority 1) is buffered until preceding TID 3 completes.
        assertEquals(Arrays.asList(0, 1, 2), seenTids);
        for (int i = 1; i < lowPrio.size(); i++) driver.enqueue(lowPrio.get(i));
        assertEquals(lowPrio.size() - 1, node.pollAvailable());
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), seenTids);
        assertEquals(0, node.getStatistics().getBufferedTransfers());
        node.close();
    }

    @Test
    void concurrentPublishersAndSubscribersDeliverAllMessagesCleanly() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(512);
        InMemoryCanDriver pubDriverA = bus.createDriver(caps, 512, false);
        InMemoryCanDriver pubDriverB = bus.createDriver(caps, 512, false);
        InMemoryCanDriver subDriver = bus.createDriver(caps, 512, false);
        pubDriverA.open();
        pubDriverB.open();
        subDriver.open();

        CyphalMessageNode pubA = new CyphalMessageNode(pubDriverA, 11, CanFrame.Format.FD);
        CyphalMessageNode pubB = new CyphalMessageNode(pubDriverB, 12, CanFrame.Format.FD);
        CyphalMessageNode sub = new CyphalMessageNode(subDriver, 21, CanFrame.Format.FD);

        final int perPublisher = 80;
        final List<CyphalMessage> received = Collections.synchronizedList(new ArrayList<CyphalMessage>());
        sub.subscribe(SUBJECT_A, received::add);
        sub.subscribe(SUBJECT_B, received::add);

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicBoolean stopSub = new AtomicBoolean(false);
        final AtomicInteger sendFailures = new AtomicInteger();

        Thread subThread = new Thread(() -> {
            while (!stopSub.get() || received.size() < perPublisher * 2) {
                if (sub.pollAvailable() == 0) {
                    Thread.yield();
                }
            }
        });
        subThread.start();

        Runnable pubTaskA = () -> {
            try {
                start.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            for (int i = 0; i < perPublisher; i++) {
                byte[] payload = (i & 1) == 0 ? new byte[] {(byte) i, 1, 2, 3} : sequence(75);
                MessagePublishResult r = pubA.publishMessage(SUBJECT_A, 3, payload);
                if (!r.isFullyAcceptedByDriver()) sendFailures.incrementAndGet();
            }
        };
        Runnable pubTaskB = () -> {
            try {
                start.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            for (int i = 0; i < perPublisher; i++) {
                byte[] payload = (i % 3) == 0 ? sequence(48) : new byte[] {(byte) i, 9, 8};
                MessagePublishResult r = pubB.publishMessage(SUBJECT_B, 2, payload);
                if (!r.isFullyAcceptedByDriver()) sendFailures.incrementAndGet();
            }
        };

        Thread tA = new Thread(pubTaskA);
        Thread tB = new Thread(pubTaskB);
        tA.start();
        tB.start();
        start.countDown();
        tA.join(10_000L);
        tB.join(10_000L);
        stopSub.set(true);
        subThread.join(10_000L);
        assertFalse(tA.isAlive());
        assertFalse(tB.isAlive());
        assertFalse(subThread.isAlive());

        assertEquals(0, sendFailures.get());
        assertEquals(perPublisher * 2, received.size());
        assertEquals(0, sub.getStatistics().getMalformedFrames());
        assertEquals(0, sub.getStatistics().getResourceLimitDrops());
        assertEquals(0, sub.getStatistics().getCallbackExceptions());
        pubA.close();
        pubB.close();
        sub.close();
    }

    private static CyphalMessageNodeLimits limits(long transferTimeout, long incompleteTimeout,
                                                   int sessions, int inFlight, int frames, int bytes) {
        return CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(transferTimeout)
                .incompleteTransferTimeoutNanos(incompleteTimeout)
                .maximumReceiveSessions(sessions)
                .maximumInFlightTransfers(inFlight)
                .maximumFramesPerTransfer(frames)
                .maximumTransferPayloadBytes(bytes)
                .build();
    }

    private static List<CanFrame> encode(int subject, int source, int priority,
                                         int transferId, byte[] payload) {
        return CanTransferCodec.encode(CyphalCanId.message(priority, subject, source).toCanIdentifier(),
                CanFrame.Format.CLASSIC, payload, transferId);
    }

    private static void inject(CyphalMessageNode node, TestDriver driver, List<CanFrame> frames) {
        for (CanFrame frame : frames) driver.enqueue(frame);
        node.pollAvailable();
    }

    private static byte[] sequence(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) bytes[i] = (byte) i;
        return bytes;
    }

    private static void assertArrayStartsWith(byte[] expected, byte[] actual) {
        assertTrue(actual.length >= expected.length);
        assertArrayEquals(expected, Arrays.copyOf(actual, expected.length));
    }

    private static List<Integer> transferIds(List<CyphalMessage> messages) {
        List<Integer> result = new ArrayList<Integer>();
        for (CyphalMessage message : messages) result.add(message.getTransferId());
        return result;
    }

    private static List<Integer> sourceIds(List<CyphalMessage> messages) {
        List<Integer> result = new ArrayList<Integer>();
        for (CyphalMessage message : messages) result.add(message.getSourceNodeId());
        return result;
    }

    private static final class TestDriver implements CanDriver {
        private final List<CanFrame> sent = new ArrayList<CanFrame>();
        private final List<CanFrame> queue = new ArrayList<CanFrame>();
        private int failAt;
        private int sendCount;
        private CanSendResult failure = CanSendResult.UNSUPPORTED_FRAME;
        private TestDriver(int failAt) { this.failAt = failAt; }
        private void enqueue(CanFrame frame) { queue.add(frame); }
        @Override public void open() { }
        @Override public void close() { }
        @Override public boolean isOpen() { return true; }
        @Override public CanSendResult send(CanFrame frame) {
            sendCount++;
            if (failAt > 0 && sendCount == failAt) {
                return failure;
            }
            sent.add(frame);
            return CanSendResult.SENT;
        }
        @Override public Optional<CanFrame> poll() {
            return queue.isEmpty() ? Optional.empty() : Optional.of(queue.remove(0));
        }
        @Override public CanDriverCapabilities getCapabilities() {
            return CanDriverCapabilities.classicCan(4096);
        }
    }
}
