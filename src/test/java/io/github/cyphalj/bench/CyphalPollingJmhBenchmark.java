package io.github.cyphalj.bench;

import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanTransferCodec;
import io.github.cyphalj.transport.can.CyphalCanId;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Isolated JMH benchmarks for idle and active {@link CyphalMessageNode#poll()} and
 * {@link CyphalMessageNode#pollAvailable()} paths.
 */
@State(Scope.Thread)
public class CyphalPollingJmhBenchmark {
    private static final int BATCH_FRAMES = 64;

    private InMemoryCanBus idleBus;
    private InMemoryCanDriver idleDriver;
    private CyphalMessageNode idleNode;

    private PreloadedCanDriver singleFrameDriver;
    private CyphalMessageNode singleFrameNode;

    private PreloadedCanDriver batchMultiFrameDriver;
    private CyphalMessageNode batchMultiFrameNode;

    private final AtomicInteger sink = new AtomicInteger();

    @Setup(Level.Trial)
    public void setup() {
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(256);
        idleBus = new InMemoryCanBus();
        idleDriver = idleBus.createDriver(caps, 256, false);
        idleDriver.open();
        idleNode = new CyphalMessageNode(idleDriver, 30, CanFrame.Format.CLASSIC);
        idleNode.subscribe(1024, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sink.addAndGet(message.getPayload().length);
            }
        });

        int canId = CyphalCanId.message(3, 1024, 42).toCanIdentifier();
        byte[] payload7 = new byte[7];
        for (int i = 0; i < payload7.length; i++) {
            payload7[i] = (byte) (i + 1);
        }
        CanFrame[] sfRing = new CanFrame[32];
        for (int tid = 0; tid < 32; tid++) {
            sfRing[tid] = CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, payload7, tid).get(0);
        }
        singleFrameDriver = new PreloadedCanDriver(caps, sfRing);
        singleFrameDriver.open();
        singleFrameNode = new CyphalMessageNode(singleFrameDriver, 31, CanFrame.Format.CLASSIC);
        singleFrameNode.subscribe(1024, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sink.addAndGet(message.getPayload().length);
            }
        });

        // Multi-frame 25B payload takes exactly 4 Classic CAN frames per transfer -> 16 transfers = 64 frames.
        byte[] payload25 = new byte[25];
        for (int i = 0; i < payload25.length; i++) {
            payload25[i] = (byte) (i + 11);
        }
        CanFrame[] mfRing = new CanFrame[128];
        for (int tid = 0; tid < 32; tid++) {
            List<CanFrame> encoded = CanTransferCodec.encode(canId, CanFrame.Format.CLASSIC, payload25, tid);
            if (encoded.size() != 4) {
                throw new IllegalStateException("Expected 4 Classic CAN frames for 25B payload, got " + encoded.size());
            }
            for (int f = 0; f < 4; f++) {
                mfRing[tid * 4 + f] = encoded.get(f);
            }
        }
        batchMultiFrameDriver = new PreloadedCanDriver(caps, mfRing);
        batchMultiFrameDriver.open();
        batchMultiFrameNode = new CyphalMessageNode(batchMultiFrameDriver, 32, CanFrame.Format.CLASSIC,
                System::nanoTime, CyphalMessageNodeLimits.defaults());
        batchMultiFrameNode.subscribe(1024, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sink.addAndGet(message.getPayload().length);
            }
        });
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        idleNode.close();
        idleDriver.close();
        singleFrameNode.close();
        singleFrameDriver.close();
        batchMultiFrameNode.close();
        batchMultiFrameDriver.close();
    }

    @Benchmark
    public boolean pollIdle() {
        return idleNode.poll();
    }

    @Benchmark
    public int pollAvailableIdle() {
        return idleNode.pollAvailable();
    }

    @Benchmark
    @OperationsPerInvocation(BATCH_FRAMES)
    public void pollOneFrameEach64(Blackhole bh) {
        singleFrameDriver.arm(BATCH_FRAMES);
        for (int i = 0; i < BATCH_FRAMES; i++) {
            bh.consume(singleFrameNode.poll());
        }
    }

    @Benchmark
    @OperationsPerInvocation(BATCH_FRAMES)
    public int pollAvailableSingleFrames64() {
        singleFrameDriver.arm(BATCH_FRAMES);
        return singleFrameNode.pollAvailable();
    }

    @Benchmark
    @OperationsPerInvocation(BATCH_FRAMES)
    public int pollAvailableMultiFrame64Frames() {
        batchMultiFrameDriver.arm(BATCH_FRAMES);
        return batchMultiFrameNode.pollAvailable();
    }
}
