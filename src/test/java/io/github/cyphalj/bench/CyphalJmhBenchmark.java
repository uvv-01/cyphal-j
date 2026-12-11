package io.github.cyphalj.bench;

import io.github.cyphalj.dsdl.DsdlBitCodec;
import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanTransferCodec;
import io.github.cyphalj.transport.can.CyphalCanId;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceHandler;
import io.github.cyphalj.transport.can.ServiceRequest;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;

@State(Scope.Thread)
public class CyphalJmhBenchmark {

    private byte[] dsdlScratch;
    private byte[] payload7;
    private byte[] payload32;
    private byte[] payload64;
    private int msgCanId;
    private int tidCounter;

    private InMemoryCanBus bus;
    private InMemoryCanDriver clientDriver;
    private InMemoryCanDriver serverDriver;
    private CyphalMessageNode clientNode;
    private CyphalMessageNode serverNode;
    private final AtomicInteger sinkCounter = new AtomicInteger();

    @Setup(Level.Trial)
    public void setup() {
        dsdlScratch = new byte[24];
        payload7 = pattern(7);
        payload32 = pattern(32);
        payload64 = pattern(64);
        msgCanId = CyphalCanId.message(3, 1024, 42).toCanIdentifier();
        tidCounter = 0;

        bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
        clientDriver = bus.createDriver(caps, 128, false);
        serverDriver = bus.createDriver(caps, 128, false);
        clientDriver.open();
        serverDriver.open();

        clientNode = new CyphalMessageNode(clientDriver, 10, CanFrame.Format.CLASSIC,
                System::nanoTime, CyphalMessageNodeLimits.defaults());
        serverNode = new CyphalMessageNode(serverDriver, 20, CanFrame.Format.CLASSIC,
                System::nanoTime, CyphalMessageNodeLimits.defaults());
        serverNode.subscribe(1024, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sinkCounter.addAndGet(message.getPayload().length);
            }
        });
        serverNode.registerService(100, new ServiceHandler() {
            @Override
            public byte[] handle(ServiceRequest request) {
                return request.getPayload();
            }
        });
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        clientNode.close();
        serverNode.close();
        clientDriver.close();
        serverDriver.close();
    }

    private static byte[] pattern(int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            out[i] = (byte) (i * 13 + 7);
        }
        return out;
    }

    @Benchmark
    public void dsdlBitCodecRoundTrip(Blackhole bh) {
        byte[] buf = dsdlScratch;
        DsdlBitCodec.write(buf, 0, 1, 1L);
        DsdlBitCodec.write(buf, 1, 12, -123L);
        DsdlBitCodec.writeFloat16(buf, 13, 23.5f);
        DsdlBitCodec.writeFloat32(buf, 29, -412.25f);
        DsdlBitCodec.writeFloat64(buf, 61, 987654.321d);
        DsdlBitCodec.write(buf, 125, 48, 0x010203040506L);

        long f = DsdlBitCodec.read(buf, 0, 1, false);
        long i12 = DsdlBitCodec.read(buf, 1, 12, true);
        float f16 = DsdlBitCodec.readFloat16(buf, 13);
        float f32 = DsdlBitCodec.readFloat32(buf, 29);
        double f64 = DsdlBitCodec.readFloat64(buf, 61);
        long i48 = DsdlBitCodec.read(buf, 125, 48, false);
        bh.consume(f ^ i12 ^ i48 ^ Float.floatToRawIntBits(f16 + f32) ^ Double.doubleToRawLongBits(f64));
    }

    @Benchmark
    public void canTransferCodecSingleFrame7B(Blackhole bh) {
        int tid = tidCounter++ & 0x1F;
        List<CanFrame> frames = CanTransferCodec.encode(msgCanId, CanFrame.Format.CLASSIC, payload7, tid);
        CanTransferCodec.Transfer decoded = CanTransferCodec.decode(frames);
        bh.consume(decoded);
    }

    @Benchmark
    public void canTransferCodecMultiFrame64B(Blackhole bh) {
        int tid = tidCounter++ & 0x1F;
        List<CanFrame> frames = CanTransferCodec.encode(msgCanId, CanFrame.Format.CLASSIC, payload64, tid);
        CanTransferCodec.Transfer decoded = CanTransferCodec.decode(frames);
        bh.consume(decoded);
    }

    @Benchmark
    public void nodePubSubSingleFrame7B(Blackhole bh) {
        MessagePublishResult pub = clientNode.publishMessage(1024, 3, payload7);
        int polled = serverNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void nodePubSubMultiFrame32B(Blackhole bh) {
        MessagePublishResult pub = clientNode.publishMessage(1024, 3, payload32);
        int polled = serverNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void nodeServiceRoundTrip(Blackhole bh) throws Exception {
        ServiceCall call = clientNode.callService(20, 100, 2, payload7, TimeUnit.SECONDS.toNanos(5));
        serverNode.pollAvailable();
        clientNode.pollAvailable();
        ServiceResponse response = call.getResponse().get();
        bh.consume(response);
    }

    public static void main(String[] args) throws Exception {
        if (args.length >= 1 && "--heap-check".equals(args[0])) {
            int count = args.length >= 2 ? Integer.parseInt(args[1]) : 100_000;
            runSustainedHeapCheck(count);
            return;
        }
        org.openjdk.jmh.Main.main(args);
    }

    private static void runSustainedHeapCheck(int iterations) throws Exception {
        CyphalJmhBenchmark bench = new CyphalJmhBenchmark();
        bench.setup();
        try {
            // Warmup 5,000 transfers
            for (int i = 0; i < 5_000; i++) {
                bench.clientNode.publishMessage(1024, 3, bench.payload32);
                bench.serverNode.pollAvailable();
            }
            System.gc();
            long beforeUsed = usedHeapBytes();
            for (int i = 0; i < iterations; i++) {
                bench.clientNode.publishMessage(1024, 3, bench.payload32);
                bench.serverNode.pollAvailable();
                if ((i & 3) == 0) {
                    ServiceCall call = bench.clientNode.callService(
                            20, 100, 2, bench.payload7, TimeUnit.SECONDS.toNanos(5));
                    bench.serverNode.pollAvailable();
                    bench.clientNode.pollAvailable();
                    call.getResponse().get();
                }
            }
            long midUsed = usedHeapBytes();
            System.gc();
            long afterGcUsed = usedHeapBytes();
            long deltaBytes = afterGcUsed - beforeUsed;
            System.out.printf(
                    "Sustained %d transfers: beforeGcBytes=%d midUsedBytes=%d afterGcBytes=%d retainedDeltaBytes=%d pending=%d%n",
                    iterations, beforeUsed, midUsed, afterGcUsed, deltaBytes,
                    bench.clientNode.getStatistics().getPendingServiceRequests());
        } finally {
            bench.tearDown();
        }
    }

    private static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }
}
