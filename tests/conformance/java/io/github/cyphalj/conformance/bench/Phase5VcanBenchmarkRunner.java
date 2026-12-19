package io.github.cyphalj.conformance.bench;

import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.MessagePublishResult;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.Consumer;

/**
 * Phase 5 Linux virtual-CAN ({@code vcan0}) end-to-end latency, throughput, multi-publisher,
 * and priority-contention benchmark runner.
 *
 * <p>All measurements include stdio bridge pipe IPC + Linux {@code vcan0} socket delivery overhead
 * and do <strong>not</strong> represent physical CAN bus bit timing or hardware latency.</p>
 */
public final class Phase5VcanBenchmarkRunner {
    private Phase5VcanBenchmarkRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: Phase5VcanBenchmarkRunner <iface> <classic_bridge> <canfd_bridge>");
            System.exit(2);
        }
        String iface = args[0];
        Path classicBridge = Paths.get(args[1]);
        Path fdBridge = Paths.get(args[2]);

        System.out.println("=== Cyphal-J Phase 5 vcan0 End-to-End Benchmarks ===");
        System.out.println("java.version=" + System.getProperty("java.version")
                + " java.vendor=" + System.getProperty("java.vendor")
                + " iface=" + iface);
        System.out.println("NOTE: Loopback vcan0 + stdio pipe bridge IPC only (NOT physical CAN / JNI).");
        System.out.println();

        runSequentialLatency(iface, classicBridge, CanFrame.Format.CLASSIC, 7, 200, 1000, "vcan_classic_7b_sf");
        runSequentialLatency(iface, classicBridge, CanFrame.Format.CLASSIC, 32, 100, 400, "vcan_classic_32b_mf");

        int[] fdSizes = {8, 16, 32, 48, 63, 64, 150};
        for (int size : fdSizes) {
            runSequentialLatency(iface, fdBridge, CanFrame.Format.FD, size, 100, 400, "vcan_fd_" + size + "b");
        }

        runSustainedThroughput(iface, fdBridge, CanFrame.Format.FD, 48, 2000, "vcan_fd_sustained_48b");
        runMultiPublisher(iface, fdBridge, 48, 3, 250, "vcan_fd_multipub_3x250");
        runPriorityContention(iface, fdBridge, 200, "vcan_fd_priority_contention");
    }

    private static void runSequentialLatency(String iface, Path bridge, CanFrame.Format format,
                                             int payloadBytes, int warmup, int measured, String label)
            throws Exception {
        int total = warmup + measured;
        final long[] latenciesNanos = new long[measured];
        final AtomicInteger rxCount = new AtomicInteger();
        final AtomicInteger expectedSeq = new AtomicInteger();
        final long[] activeStartNanos = new long[1];

        try (VcanSocketCanDriver pubDriver = new VcanSocketCanDriver(bridge, iface, format, 4096);
             VcanSocketCanDriver subDriver = new VcanSocketCanDriver(bridge, iface, format, 4096);
             CyphalMessageNode pub = new CyphalMessageNode(pubDriver, 40, format);
             CyphalMessageNode sub = new CyphalMessageNode(subDriver, 50, format)) {
            pubDriver.open();
            subDriver.open();

            sub.subscribe(1024, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    long recvNanos = System.nanoTime();
                    byte[] payload = message.getPayload();
                    int seq = decodeInt(payload, 0);
                    int idx = rxCount.getAndIncrement();
                    if (seq != expectedSeq.get() - 1) {
                        throw new IllegalStateException("Out-of-order/missed seq in " + label + ": " + seq);
                    }
                    if (idx >= warmup) {
                        latenciesNanos[idx - warmup] = recvNanos - activeStartNanos[0];
                    }
                }
            });

            byte[] payload = pattern(payloadBytes);
            long benchStartNanos = System.nanoTime();
            long cpuStartNanos = processCpuTimeNanos();
            for (int i = 0; i < total; i++) {
                encodeInt(payload, 0, i);
                expectedSeq.set(i + 1);
                activeStartNanos[0] = System.nanoTime();
                MessagePublishResult res = pub.publishMessage(1024, 3, payload);
                if (!res.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("Send failed in " + label + ": " + res.getFailure());
                }
                int target = i + 1;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (rxCount.get() < target) {
                    if (sub.pollAvailable() == 0) {
                        if (System.nanoTime() > deadline) {
                            throw new IllegalStateException("Timed out waiting for seq=" + i + " in " + label);
                        }
                        Thread.yield();
                    }
                }
                if (i + 1 == warmup) {
                    benchStartNanos = System.nanoTime();
                    cpuStartNanos = processCpuTimeNanos();
                }
            }
            long elapsedNanos = System.nanoTime() - benchStartNanos;
            long cpuElapsedNanos = processCpuTimeNanos() - cpuStartNanos;
            printLatencyReport(label, format, payloadBytes, measured, elapsedNanos, cpuElapsedNanos,
                    latenciesNanos, subDriver.getDroppedRxFrames());
        }
    }

    private static void runSustainedThroughput(String iface, Path bridge, CanFrame.Format format,
                                               int payloadBytes, final int total, String label)
            throws Exception {
        final AtomicInteger rxCount = new AtomicInteger();
        final AtomicBoolean done = new AtomicBoolean(false);
        final Throwable[] readerError = new Throwable[1];

        try (VcanSocketCanDriver pubDriver = new VcanSocketCanDriver(bridge, iface, format, 8192);
             VcanSocketCanDriver subDriver = new VcanSocketCanDriver(bridge, iface, format, 8192);
             CyphalMessageNode pub = new CyphalMessageNode(pubDriver, 41, format);
             CyphalMessageNode sub = new CyphalMessageNode(subDriver, 51, format)) {
            pubDriver.open();
            subDriver.open();

            sub.subscribe(1025, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    rxCount.incrementAndGet();
                }
            });

            Thread poller = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        while (!done.get() || rxCount.get() < total) {
                            if (sub.pollAvailable() == 0) {
                                Thread.yield();
                            }
                        }
                    } catch (Throwable t) {
                        readerError[0] = t;
                    }
                }
            }, "vcan-sustained-rx");
            poller.start();

            byte[] payload = pattern(payloadBytes);
            long startNanos = System.nanoTime();
            long cpuStartNanos = processCpuTimeNanos();
            for (int i = 0; i < total; i++) {
                encodeInt(payload, 0, i);
                MessagePublishResult res = pub.publishMessage(1025, 3, payload);
                if (!res.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("Send failed in " + label);
                }
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (rxCount.get() < total && System.nanoTime() < deadline) {
                Thread.sleep(1L);
            }
            done.set(true);
            poller.join(5000L);
            if (readerError[0] != null) {
                throw new RuntimeException(readerError[0]);
            }
            long elapsedNanos = System.nanoTime() - startNanos;
            long cpuElapsedNanos = processCpuTimeNanos() - cpuStartNanos;
            if (rxCount.get() != total) {
                throw new IllegalStateException("Expected " + total + " received, got " + rxCount.get()
                        + " drops=" + subDriver.getDroppedRxFrames());
            }
            double secs = elapsedNanos / 1_000_000_000.0;
            double opsPerSec = total / secs;
            double bytesPerSec = (total * (double) payloadBytes) / secs;
            double cpuPct = cpuElapsedNanos >= 0 ? (100.0 * cpuElapsedNanos) / Math.max(1.0, (double) elapsedNanos) : -1.0;
            System.out.printf(Locale.ROOT,
                    "RESULT name=%s format=%s payload=%dB count=%d elapsedMs=%.2f opsPerSec=%.1f payloadBytesPerSec=%.1f rxDrops=%d jvmCpuPct=%.1f%n",
                    label, format, payloadBytes, total, elapsedNanos / 1_000_000.0, opsPerSec, bytesPerSec,
                    subDriver.getDroppedRxFrames(), cpuPct);
        }
    }

    private static void runMultiPublisher(String iface, Path bridge, final int payloadBytes,
                                          final int publisherCount, final int perPublisherCount, String label)
            throws Exception {
        final int totalExpected = publisherCount * perPublisherCount;
        final AtomicInteger rxCount = new AtomicInteger();
        final long[] latencies = new long[totalExpected];
        final AtomicLongArray[] sendTimes = new AtomicLongArray[publisherCount];
        for (int p = 0; p < publisherCount; p++) {
            sendTimes[p] = new AtomicLongArray(perPublisherCount);
        }

        final VcanSocketCanDriver subDriver = new VcanSocketCanDriver(bridge, iface, CanFrame.Format.FD, 8192);
        final CyphalMessageNode sub = new CyphalMessageNode(subDriver, 60, CanFrame.Format.FD);
        final VcanSocketCanDriver[] pubDrivers = new VcanSocketCanDriver[publisherCount];
        final CyphalMessageNode[] pubNodes = new CyphalMessageNode[publisherCount];
        for (int p = 0; p < publisherCount; p++) {
            pubDrivers[p] = new VcanSocketCanDriver(bridge, iface, CanFrame.Format.FD, 1024);
            pubNodes[p] = new CyphalMessageNode(pubDrivers[p], 61 + p, CanFrame.Format.FD);
        }

        final AtomicBoolean done = new AtomicBoolean(false);
        try {
            subDriver.open();
            for (int p = 0; p < publisherCount; p++) {
                pubDrivers[p].open();
            }

            sub.subscribe(1026, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    long recvNanos = System.nanoTime();
                    byte[] payload = message.getPayload();
                    int pubIndex = decodeInt(payload, 0);
                    int seq = decodeInt(payload, 4);
                    long sentNanos = sendTimes[pubIndex].get(seq);
                    int idx = rxCount.getAndIncrement();
                    if (idx < latencies.length) {
                        latencies[idx] = recvNanos - sentNanos;
                    }
                }
            });

            Thread poller = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!done.get() || rxCount.get() < totalExpected) {
                        if (sub.pollAvailable() == 0) {
                            Thread.yield();
                        }
                    }
                }
            }, "vcan-multipub-rx");
            poller.start();

            final CountDownLatch startGate = new CountDownLatch(1);
            Thread[] threads = new Thread[publisherCount];
            for (int p = 0; p < publisherCount; p++) {
                final int pubIdx = p;
                threads[p] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        byte[] payload = pattern(payloadBytes);
                        encodeInt(payload, 0, pubIdx);
                        try {
                            startGate.await();
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                        for (int seq = 0; seq < perPublisherCount; seq++) {
                            encodeInt(payload, 4, seq);
                            sendTimes[pubIdx].set(seq, System.nanoTime());
                            MessagePublishResult res = pubNodes[pubIdx].publishMessage(1026, 3 + (pubIdx & 1), payload);
                            if (!res.isFullyAcceptedByDriver()) {
                                throw new IllegalStateException("Send failed pub=" + pubIdx);
                            }
                        }
                    }
                }, "vcan-pub-" + p);
                threads[p].start();
            }

            long startNanos = System.nanoTime();
            long cpuStartNanos = processCpuTimeNanos();
            startGate.countDown();
            for (Thread t : threads) {
                t.join(15000L);
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (rxCount.get() < totalExpected && System.nanoTime() < deadline) {
                Thread.sleep(1L);
            }
            done.set(true);
            poller.join(5000L);
            long elapsedNanos = System.nanoTime() - startNanos;
            long cpuElapsedNanos = processCpuTimeNanos() - cpuStartNanos;
            if (rxCount.get() != totalExpected) {
                throw new IllegalStateException("Expected " + totalExpected + " in multi-pub, got " + rxCount.get());
            }
            printLatencyReport(label, CanFrame.Format.FD, payloadBytes, totalExpected, elapsedNanos,
                    cpuElapsedNanos, latencies, subDriver.getDroppedRxFrames());
        } finally {
            done.set(true);
            for (int p = 0; p < publisherCount; p++) {
                pubNodes[p].close();
                pubDrivers[p].close();
            }
            sub.close();
            subDriver.close();
        }
    }

    private static void runPriorityContention(String iface, Path bridge, final int probeCount, String label)
            throws Exception {
        final AtomicLongArray probeSentNanos = new AtomicLongArray(probeCount);
        final long[] probeLatencies = new long[probeCount];
        final AtomicInteger probeRx = new AtomicInteger();
        final AtomicInteger bgRx = new AtomicInteger();
        final AtomicBoolean stopBg = new AtomicBoolean(false);
        final AtomicBoolean stopPoller = new AtomicBoolean(false);

        try (VcanSocketCanDriver bgPubDriver = new VcanSocketCanDriver(bridge, iface, CanFrame.Format.FD, 2048);
             VcanSocketCanDriver fgPubDriver = new VcanSocketCanDriver(bridge, iface, CanFrame.Format.FD, 2048);
             VcanSocketCanDriver subDriver = new VcanSocketCanDriver(bridge, iface, CanFrame.Format.FD, 8192);
             CyphalMessageNode bgPub = new CyphalMessageNode(bgPubDriver, 70, CanFrame.Format.FD);
             CyphalMessageNode fgPub = new CyphalMessageNode(fgPubDriver, 71, CanFrame.Format.FD);
             CyphalMessageNode sub = new CyphalMessageNode(subDriver, 72, CanFrame.Format.FD)) {
            bgPubDriver.open();
            fgPubDriver.open();
            subDriver.open();

            sub.subscribe(1027, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    long recvNanos = System.nanoTime();
                    int seq = decodeInt(message.getPayload(), 0);
                    int idx = probeRx.getAndIncrement();
                    if (idx < probeLatencies.length) {
                        probeLatencies[idx] = recvNanos - probeSentNanos.get(seq);
                    }
                }
            });
            sub.subscribe(1028, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage message) {
                    bgRx.incrementAndGet();
                }
            });

            Thread poller = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!stopPoller.get()) {
                        if (sub.pollAvailable() == 0) {
                            Thread.yield();
                        }
                    }
                }
            }, "vcan-prio-rx");
            poller.start();

            Thread bgThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] bgPayload = pattern(150);
                    while (!stopBg.get()) {
                        bgPub.publishMessage(1028, 6, bgPayload);
                    }
                }
            }, "vcan-prio-bg");
            bgThread.start();

            Thread.sleep(20L);
            byte[] fgPayload = pattern(8);
            long startNanos = System.nanoTime();
            long cpuStartNanos = processCpuTimeNanos();
            for (int i = 0; i < probeCount; i++) {
                encodeInt(fgPayload, 0, i);
                probeSentNanos.set(i, System.nanoTime());
                MessagePublishResult res = fgPub.publishMessage(1027, 0, fgPayload);
                if (!res.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("FG send failed at " + i);
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (probeRx.get() <= i) {
                    if (System.nanoTime() > deadline) {
                        throw new IllegalStateException("Timed out waiting for prio probe " + i);
                    }
                    Thread.yield();
                }
            }
            long elapsedNanos = System.nanoTime() - startNanos;
            long cpuElapsedNanos = processCpuTimeNanos() - cpuStartNanos;
            stopBg.set(true);
            bgThread.join(5000L);
            Thread.sleep(20L);
            stopPoller.set(true);
            poller.join(5000L);

            printLatencyReport(label + "_fg_prio0_under_bg_prio6", CanFrame.Format.FD, 8, probeCount,
                    elapsedNanos, cpuElapsedNanos, probeLatencies, subDriver.getDroppedRxFrames());
            System.out.printf(Locale.ROOT,
                    "RESULT_CONTENTION_BG name=%s bgCompleted150B=%d malformedFrames=%d resourceDrops=%d%n",
                    label, bgRx.get(), sub.getStatistics().getMalformedFrames(),
                    sub.getStatistics().getResourceLimitDrops());
        }
    }

    private static void printLatencyReport(String label, CanFrame.Format format, int payloadBytes,
                                           int count, long elapsedNanos, long cpuElapsedNanos,
                                           long[] samplesNanos, long rxDrops) {
        long[] sorted = Arrays.copyOf(samplesNanos, samplesNanos.length);
        Arrays.sort(sorted);
        double sumUs = 0.0;
        for (long ns : sorted) {
            sumUs += ns / 1000.0;
        }
        double meanUs = sumUs / sorted.length;
        double p50Us = percentile(sorted, 0.50) / 1000.0;
        double p95Us = percentile(sorted, 0.95) / 1000.0;
        double p99Us = percentile(sorted, 0.99) / 1000.0;
        double maxUs = sorted[sorted.length - 1] / 1000.0;
        double secs = elapsedNanos / 1_000_000_000.0;
        double opsPerSec = count / secs;
        double bytesPerSec = (count * (double) payloadBytes) / secs;
        double cpuPct = cpuElapsedNanos >= 0 ? (100.0 * cpuElapsedNanos) / Math.max(1.0, (double) elapsedNanos) : -1.0;

        System.out.printf(Locale.ROOT,
                "RESULT name=%s format=%s payload=%dB count=%d opsPerSec=%.1f payloadBytesPerSec=%.1f meanUs=%.2f p50Us=%.2f p95Us=%.2f p99Us=%.2f maxUs=%.2f rxDrops=%d jvmCpuPct=%.1f%n",
                label, format, payloadBytes, count, opsPerSec, bytesPerSec, meanUs, p50Us, p95Us, p99Us, maxUs,
                rxDrops, cpuPct);
    }

    private static long percentile(long[] sorted, double p) {
        int idx = (int) Math.ceil(p * sorted.length) - 1;
        if (idx < 0) idx = 0;
        if (idx >= sorted.length) idx = sorted.length - 1;
        return sorted[idx];
    }

    private static long processCpuTimeNanos() {
        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        if (os instanceof com.sun.management.OperatingSystemMXBean) {
            return ((com.sun.management.OperatingSystemMXBean) os).getProcessCpuTime();
        }
        return -1L;
    }

    private static byte[] pattern(int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            out[i] = (byte) (i * 23 + 9);
        }
        return out;
    }

    private static void encodeInt(byte[] buf, int offset, int value) {
        buf[offset] = (byte) value;
        buf[offset + 1] = (byte) (value >>> 8);
        buf[offset + 2] = (byte) (value >>> 16);
        buf[offset + 3] = (byte) (value >>> 24);
    }

    private static int decodeInt(byte[] buf, int offset) {
        return (buf[offset] & 0xFF)
                | ((buf[offset + 1] & 0xFF) << 8)
                | ((buf[offset + 2] & 0xFF) << 16)
                | ((buf[offset + 3] & 0xFF) << 24);
    }
}
