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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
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
 * Extended Phase 5 JMH microbenchmark suite covering Classic CAN, CAN FD payload sizes,
 * larger multi-frame transfers, raw {@link DsdlBitCodec} read/write, and service concurrency.
 */
@State(Scope.Thread)
public class CyphalPhase5JmhBenchmark {
    private static final int BATCH_CALLS = 16;

    private byte[] dsdlWriteScratch;
    private byte[] dsdlReadSource;

    private byte[] payload7;
    private byte[] payload8;
    private byte[] payload16;
    private byte[] payload32;
    private byte[] payload48;
    private byte[] payload64;
    private byte[] payload150;
    private byte[] payload256;
    private byte[] payload512;

    private InMemoryCanBus classicBus;
    private InMemoryCanDriver classicPubDriver;
    private InMemoryCanDriver classicSubDriver;
    private CyphalMessageNode classicPubNode;
    private CyphalMessageNode classicSubNode;

    private InMemoryCanBus fdBus;
    private InMemoryCanDriver fdPubDriver;
    private InMemoryCanDriver fdSubDriver;
    private CyphalMessageNode fdPubNode;
    private CyphalMessageNode fdSubNode;

    private InMemoryCanBus oooBus;
    private InMemoryCanDriver oooClientDriver;
    private InMemoryCanDriver oooServerDriver;
    private CyphalMessageNode oooClientNode;
    private List<List<CanFrame>> oooResponses;
    private int oooRound;

    private final AtomicInteger sink = new AtomicInteger();

    @Setup(Level.Trial)
    public void setup() {
        dsdlWriteScratch = new byte[24];
        dsdlReadSource = new byte[24];
        DsdlBitCodec.write(dsdlReadSource, 0, 1, 1L);
        DsdlBitCodec.write(dsdlReadSource, 1, 12, -123L);
        DsdlBitCodec.writeFloat16(dsdlReadSource, 13, 23.5f);
        DsdlBitCodec.writeFloat32(dsdlReadSource, 29, -412.25f);
        DsdlBitCodec.writeFloat64(dsdlReadSource, 61, 987654.321d);
        DsdlBitCodec.write(dsdlReadSource, 125, 48, 0x010203040506L);

        payload7 = pattern(7);
        payload8 = pattern(8);
        payload16 = pattern(16);
        payload32 = pattern(32);
        payload48 = pattern(48);
        payload64 = pattern(64);
        payload150 = pattern(150);
        payload256 = pattern(256);
        payload512 = pattern(512);

        CanDriverCapabilities classicCaps = CanDriverCapabilities.classicCan(512);
        classicBus = new InMemoryCanBus();
        classicPubDriver = classicBus.createDriver(classicCaps, 512, false);
        classicSubDriver = classicBus.createDriver(classicCaps, 512, false);
        classicPubDriver.open();
        classicSubDriver.open();
        classicPubNode = new CyphalMessageNode(classicPubDriver, 10, CanFrame.Format.CLASSIC);
        classicSubNode = new CyphalMessageNode(classicSubDriver, 20, CanFrame.Format.CLASSIC);
        classicSubNode.subscribe(1024, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sink.addAndGet(message.getPayload().length);
            }
        });
        classicSubNode.registerService(100, new ServiceHandler() {
            @Override
            public byte[] handle(ServiceRequest request) {
                return request.getPayload();
            }
        });

        CanDriverCapabilities fdCaps = CanDriverCapabilities.classicAndFd(512);
        fdBus = new InMemoryCanBus();
        fdPubDriver = fdBus.createDriver(fdCaps, 512, false);
        fdSubDriver = fdBus.createDriver(fdCaps, 512, false);
        fdPubDriver.open();
        fdSubDriver.open();
        fdPubNode = new CyphalMessageNode(fdPubDriver, 11, CanFrame.Format.FD);
        fdSubNode = new CyphalMessageNode(fdSubDriver, 21, CanFrame.Format.FD);
        fdSubNode.subscribe(1025, new Consumer<CyphalMessage>() {
            @Override
            public void accept(CyphalMessage message) {
                sink.addAndGet(message.getPayload().length);
            }
        });
        fdSubNode.registerService(101, new ServiceHandler() {
            @Override
            public byte[] handle(ServiceRequest request) {
                return request.getPayload();
            }
        });

        CanDriverCapabilities oooCaps = CanDriverCapabilities.classicCan(512);
        oooBus = new InMemoryCanBus();
        oooClientDriver = oooBus.createDriver(oooCaps, 512, false);
        oooServerDriver = oooBus.createDriver(oooCaps, 512, false);
        oooClientDriver.open();
        oooServerDriver.open();
        oooClientNode = new CyphalMessageNode(oooClientDriver, 12, CanFrame.Format.CLASSIC);
        int responseCanId = CyphalCanId.service(2, 102, 12, 22, CyphalCanId.ServiceRole.RESPONSE).toCanIdentifier();
        oooResponses = new ArrayList<List<CanFrame>>(32);
        for (int tid = 0; tid < 32; tid++) {
            oooResponses.add(CanTransferCodec.encode(responseCanId, CanFrame.Format.CLASSIC, payload7, tid));
        }
        oooRound = 0;
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        classicPubNode.close();
        classicSubNode.close();
        classicPubDriver.close();
        classicSubDriver.close();

        fdPubNode.close();
        fdSubNode.close();
        fdPubDriver.close();
        fdSubDriver.close();

        oooClientNode.close();
        oooClientDriver.close();
        oooServerDriver.close();
    }

    private static byte[] pattern(int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            out[i] = (byte) (i * 17 + 3);
        }
        return out;
    }

    // --- DSDL Bit Codec ---

    @Benchmark
    public void dsdlBitCodecWrite(Blackhole bh) {
        byte[] buf = dsdlWriteScratch;
        DsdlBitCodec.write(buf, 0, 1, 1L);
        DsdlBitCodec.write(buf, 1, 12, -123L);
        DsdlBitCodec.writeFloat16(buf, 13, 23.5f);
        DsdlBitCodec.writeFloat32(buf, 29, -412.25f);
        DsdlBitCodec.writeFloat64(buf, 61, 987654.321d);
        DsdlBitCodec.write(buf, 125, 48, 0x010203040506L);
        bh.consume(buf);
    }

    @Benchmark
    public void dsdlBitCodecRead(Blackhole bh) {
        byte[] src = dsdlReadSource;
        long f = DsdlBitCodec.read(src, 0, 1, false);
        long i12 = DsdlBitCodec.read(src, 1, 12, true);
        float f16 = DsdlBitCodec.readFloat16(src, 13);
        float f32 = DsdlBitCodec.readFloat32(src, 29);
        double f64 = DsdlBitCodec.readFloat64(src, 61);
        long i48 = DsdlBitCodec.read(src, 125, 48, false);
        bh.consume(f ^ i12 ^ i48 ^ Float.floatToRawIntBits(f16 + f32) ^ Double.doubleToRawLongBits(f64));
    }

    // --- Classic CAN Messages ---

    @Benchmark
    public void msgClassicSingle7B(Blackhole bh) {
        MessagePublishResult pub = classicPubNode.publishMessage(1024, 3, payload7);
        int polled = classicSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgClassicMulti32B(Blackhole bh) {
        MessagePublishResult pub = classicPubNode.publishMessage(1024, 3, payload32);
        int polled = classicSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgClassicMulti64B(Blackhole bh) {
        MessagePublishResult pub = classicPubNode.publishMessage(1024, 3, payload64);
        int polled = classicSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgClassicMulti256B(Blackhole bh) {
        MessagePublishResult pub = classicPubNode.publishMessage(1024, 3, payload256);
        int polled = classicSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    // --- CAN FD Messages (8, 16, 32, 48, 64, 150, 512 B) ---

    @Benchmark
    public void msgCanFd8B(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload8);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd16B(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload16);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd32B(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload32);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd48B(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload48);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd64BMultiFrame(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload64);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd150BMultiFrame(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload150);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    @Benchmark
    public void msgCanFd512BMultiFrame(Blackhole bh) {
        MessagePublishResult pub = fdPubNode.publishMessage(1025, 3, payload512);
        int polled = fdSubNode.pollAvailable();
        bh.consume(pub);
        bh.consume(polled);
    }

    // --- Services ---

    @Benchmark
    public void serviceRoundTripClassic7B(Blackhole bh) throws Exception {
        ServiceCall call = classicPubNode.callService(20, 100, 2, payload7, TimeUnit.SECONDS.toNanos(5));
        classicSubNode.pollAvailable();
        classicPubNode.pollAvailable();
        ServiceResponse response = call.getResponse().get();
        bh.consume(response);
    }

    @Benchmark
    public void serviceRoundTripCanFd48B(Blackhole bh) throws Exception {
        ServiceCall call = fdPubNode.callService(21, 101, 2, payload48, TimeUnit.SECONDS.toNanos(5));
        fdSubNode.pollAvailable();
        fdPubNode.pollAvailable();
        ServiceResponse response = call.getResponse().get();
        bh.consume(response);
    }

    @Benchmark
    @OperationsPerInvocation(BATCH_CALLS)
    public void serviceMultipleOutstanding16(Blackhole bh) throws Exception {
        ServiceCall[] calls = new ServiceCall[BATCH_CALLS];
        long timeout = TimeUnit.SECONDS.toNanos(5);
        for (int i = 0; i < BATCH_CALLS; i++) {
            calls[i] = classicPubNode.callService(20, 100, 2, payload7, timeout);
        }
        classicSubNode.pollAvailable();
        classicPubNode.pollAvailable();
        for (int i = 0; i < BATCH_CALLS; i++) {
            bh.consume(calls[i].getResponse().get());
        }
    }

    @Benchmark
    @OperationsPerInvocation(BATCH_CALLS)
    public void serviceOutOfOrderResponses16(Blackhole bh) throws Exception {
        ServiceCall[] calls = new ServiceCall[BATCH_CALLS];
        long timeout = TimeUnit.SECONDS.toNanos(5);
        int startOffset = oooRound;
        oooRound = (oooRound + BATCH_CALLS) & 0x1F;
        for (int i = 0; i < BATCH_CALLS; i++) {
            calls[i] = oooClientNode.callService(22, 102, 2, payload7, timeout);
        }
        while (oooServerDriver.poll().isPresent()) {
            // Drain incoming request frames from simulator queue
        }
        for (int i = BATCH_CALLS - 1; i >= 0; i--) {
            int tid = (startOffset + i) & 0x1F;
            oooServerDriver.send(oooResponses.get(tid).get(0));
        }
        oooClientNode.pollAvailable();
        for (int i = 0; i < BATCH_CALLS; i++) {
            bh.consume(calls[i].getResponse().get());
        }
    }
}
