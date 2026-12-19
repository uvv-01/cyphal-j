package io.github.cyphalj.bench;

import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceHandler;
import io.github.cyphalj.transport.can.ServiceRequest;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Group;
import org.openjdk.jmh.annotations.GroupThreads;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Concurrency and multi-session benchmarks covering multi-publisher interleaving,
 * multiple subscribers, mixed priorities, and multi-thread JMH {@link Group} contention.
 */
public class CyphalConcurrencyJmhBenchmark {

    @State(Scope.Thread)
    public static class InterleavedState {
        private InMemoryCanBus bus;
        private InMemoryCanDriver pub1Driver;
        private InMemoryCanDriver pub2Driver;
        private InMemoryCanDriver pub3Driver;
        private InMemoryCanDriver subDriver;

        private CyphalMessageNode pub1;
        private CyphalMessageNode pub2;
        private CyphalMessageNode pub3;
        private CyphalMessageNode subNode;

        private byte[] fd150A;
        private byte[] fd150B;
        private byte[] fd32C;
        private byte[] svcReq;
        private final AtomicInteger sink = new AtomicInteger();

        @Setup(Level.Trial)
        public void setup() {
            CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(512);
            bus = new InMemoryCanBus();
            pub1Driver = bus.createDriver(caps, 512, false);
            pub2Driver = bus.createDriver(caps, 512, false);
            pub3Driver = bus.createDriver(caps, 512, false);
            subDriver = bus.createDriver(caps, 512, false);
            pub1Driver.open();
            pub2Driver.open();
            pub3Driver.open();
            subDriver.open();

            pub1 = new CyphalMessageNode(pub1Driver, 11, CanFrame.Format.FD);
            pub2 = new CyphalMessageNode(pub2Driver, 12, CanFrame.Format.FD);
            pub3 = new CyphalMessageNode(pub3Driver, 13, CanFrame.Format.FD);
            subNode = new CyphalMessageNode(subDriver, 20, CanFrame.Format.FD);

            Consumer<CyphalMessage> listenerA = new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage msg) {
                    sink.addAndGet(msg.getPayload().length);
                }
            };
            Consumer<CyphalMessage> listenerB = new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage msg) {
                    sink.addAndGet(msg.getSubjectId());
                }
            };
            subNode.subscribe(1024, listenerA);
            subNode.subscribe(1024, listenerB);
            subNode.subscribe(1025, listenerA);
            subNode.registerService(100, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return request.getPayload();
                }
            });

            fd150A = pattern(150, 1);
            fd150B = pattern(150, 2);
            fd32C = pattern(32, 3);
            svcReq = pattern(40, 4);
        }

        @TearDown(Level.Trial)
        public void tearDown() {
            pub1.close();
            pub2.close();
            pub3.close();
            subNode.close();
            pub1Driver.close();
            pub2Driver.close();
            pub3Driver.close();
            subDriver.close();
        }
    }

    @State(Scope.Group)
    public static class GroupContentionState {
        private InMemoryCanBus bus;
        private InMemoryCanDriver sharedPubDriver;
        private InMemoryCanDriver secondaryPubDriver;
        private InMemoryCanDriver subServerDriver;

        private CyphalMessageNode sharedPubNode;
        private CyphalMessageNode secondaryPubNode;
        private CyphalMessageNode subServerNode;

        private byte[] fd48;
        private byte[] fd150;
        private final AtomicInteger sink = new AtomicInteger();

        @Setup(Level.Trial)
        public void setup() {
            CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(4096);
            CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                    .maximumPendingServiceRequests(128)
                    .maximumInFlightTransfers(256)
                    .build();
            bus = new InMemoryCanBus();
            sharedPubDriver = bus.createDriver(caps, 4096, false);
            secondaryPubDriver = bus.createDriver(caps, 4096, false);
            subServerDriver = bus.createDriver(caps, 4096, false);
            sharedPubDriver.open();
            secondaryPubDriver.open();
            subServerDriver.open();

            sharedPubNode = new CyphalMessageNode(sharedPubDriver, 40, CanFrame.Format.FD,
                    System::nanoTime, limits);
            secondaryPubNode = new CyphalMessageNode(secondaryPubDriver, 41, CanFrame.Format.FD,
                    System::nanoTime, limits);
            subServerNode = new CyphalMessageNode(subServerDriver, 50, CanFrame.Format.FD,
                    System::nanoTime, limits);

            subServerNode.subscribe(1024, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage msg) {
                    sink.addAndGet(msg.getPayload().length);
                }
            });
            subServerNode.subscribe(1025, new Consumer<CyphalMessage>() {
                @Override
                public void accept(CyphalMessage msg) {
                    sink.addAndGet(msg.getPayload().length);
                }
            });
            subServerNode.registerService(100, new ServiceHandler() {
                @Override
                public byte[] handle(ServiceRequest request) {
                    return request.getPayload();
                }
            });

            fd48 = pattern(48, 5);
            fd150 = pattern(150, 7);
        }

        @TearDown(Level.Trial)
        public void tearDown() {
            sharedPubNode.close();
            secondaryPubNode.close();
            subServerNode.close();
            sharedPubDriver.close();
            secondaryPubDriver.close();
            subServerDriver.close();
        }
    }

    private static byte[] pattern(int len, int seed) {
        byte[] b = new byte[len];
        for (int i = 0; i < len; i++) {
            b[i] = (byte) (i * 19 + seed);
        }
        return b;
    }

    @Benchmark
    public void multiPubMultiSubPriorityAndServiceInterleaved(InterleavedState s, Blackhole bh) throws Exception {
        MessagePublishResult p1 = s.pub1.publishMessage(1024, 5, s.fd150A);
        MessagePublishResult p2 = s.pub1.publishMessage(1024, 1, s.fd32C);
        MessagePublishResult p3 = s.pub2.publishMessage(1024, 3, s.fd150B);
        MessagePublishResult p4 = s.pub3.publishMessage(1025, 2, s.fd32C);
        ServiceCall call = s.pub3.callService(20, 100, 1, s.svcReq, TimeUnit.SECONDS.toNanos(5));

        int sPolled = s.subNode.pollAvailable();
        int cPolled = s.pub3.pollAvailable();
        bh.consume(p1);
        bh.consume(p2);
        bh.consume(p3);
        bh.consume(p4);
        bh.consume(sPolled);
        bh.consume(cPolled);
        bh.consume(call.getResponse().get());
    }

    @Benchmark
    @Group("concurrentPubSubAndService")
    @GroupThreads(2)
    public void publisherThreadsContended(GroupContentionState s, Blackhole bh) {
        MessagePublishResult r1 = s.sharedPubNode.publishMessage(1024, 2, s.fd48);
        MessagePublishResult r2 = s.sharedPubNode.publishMessage(1025, 4, s.fd150);
        bh.consume(r1);
        bh.consume(r2);
    }

    @Benchmark
    @Group("concurrentPubSubAndService")
    @GroupThreads(1)
    public void serviceClientThread(GroupContentionState s, Blackhole bh) {
        ServiceCall call = s.secondaryPubNode.callService(50, 100, 1, s.fd48, TimeUnit.SECONDS.toNanos(2));
        int rx = s.secondaryPubNode.pollAvailable();
        if (call.getStatus() == ServiceCall.Status.CAPACITY_EXHAUSTED
                || call.getStatus() == ServiceCall.Status.TRANSFER_ID_IN_USE) {
            Thread.yield();
        }
        bh.consume(call.getStatus());
        bh.consume(rx);
    }

    @Benchmark
    @Group("concurrentPubSubAndService")
    @GroupThreads(1)
    public int receiverServerPollThread(GroupContentionState s) {
        return s.subServerNode.pollAvailable();
    }
}
