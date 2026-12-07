package com.example.consumer;

import acme.GetScaleRequest;
import acme.GetScaleResponse;
import acme.SensorReading;
import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanSendResult;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.CyphalMessageNodeLimits;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ExternalConsumerApp {
    public static final class RunSummary {
        public final SensorReading receivedReading;
        public final long messageReceptionTimestampNanos;
        public final GetScaleResponse scaleResponse;
        public final long responseReceptionTimestampNanos;
        public final boolean closedDriverRejectedPublish;
        public final boolean postCloseRejectedCall;
        public final boolean timeoutHandled;

        public RunSummary(SensorReading receivedReading, long messageReceptionTimestampNanos,
                          GetScaleResponse scaleResponse, long responseReceptionTimestampNanos,
                          boolean closedDriverRejectedPublish, boolean postCloseRejectedCall,
                          boolean timeoutHandled) {
            this.receivedReading = receivedReading;
            this.messageReceptionTimestampNanos = messageReceptionTimestampNanos;
            this.scaleResponse = scaleResponse;
            this.responseReceptionTimestampNanos = responseReceptionTimestampNanos;
            this.closedDriverRejectedPublish = closedDriverRejectedPublish;
            this.postCloseRejectedCall = postCloseRejectedCall;
            this.timeoutHandled = timeoutHandled;
        }
    }

    public static RunSummary runAllChecks() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicAndFd(64);
        InMemoryCanDriver pubDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver subDriver = bus.createDriver(caps, 64, false);
        pubDriver.open();
        subDriver.open();

        CyphalMessageNodeLimits limits = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
                .incompleteTransferTimeoutNanos(TimeUnit.SECONDS.toNanos(2))
                .maximumReceiveSessions(32)
                .maximumInFlightTransfers(32)
                .maximumFramesPerTransfer(64)
                .maximumTransferPayloadBytes(4096)
                .maximumServiceSessions(16)
                .maximumPendingServiceRequests(16)
                .maximumMessageTxSessions(16)
                .build();

        SensorReading receivedReading;
        long msgTs;
        GetScaleResponse scaleResp;
        long respTs;
        boolean closedDriverRejectedPublish = false;
        boolean postCloseRejectedCall = false;
        boolean timeoutHandled = false;

        try (CyphalMessageNode nodeA = new CyphalMessageNode(pubDriver, 10, CanFrame.Format.CLASSIC, System::nanoTime, limits);
             CyphalMessageNode nodeB = new CyphalMessageNode(subDriver, 20, CanFrame.Format.CLASSIC, System::nanoTime, limits)) {
            List<SensorReading> readings = new ArrayList<SensorReading>();
            List<Long> timestamps = new ArrayList<Long>();

            try (CyphalMessageNode.Subscription sub = nodeB.subscribe(1000, (CyphalMessage m) -> {
                readings.add(SensorReading.deserialize(m.getPayload()));
                timestamps.add(m.getReceptionTimestampNanos());
            });
                 CyphalMessageNode.ServiceSubscription svc = nodeB.registerService(50, req -> {
                     GetScaleRequest decodedReq = GetScaleRequest.deserialize(req.getPayload());
                     byte[] utf8 = "degC".getBytes(StandardCharsets.UTF_8);
                     long[] label = new long[utf8.length];
                     for (int i = 0; i < utf8.length; i++) {
                         label[i] = utf8[i] & 0xFFL;
                     }
                     return new GetScaleResponse(decodedReq.channel_id == 3, 2.5f, label).serialize();
                 })) {

                // 1. Two-node DSDL message pub/sub
                SensorReading txMsg = new SensorReading(7, 24.5f, true);
                MessagePublishResult pubRes = nodeA.publishMessage(1000, 3, txMsg.serialize());
                if (!pubRes.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("publish failed: " + pubRes.getFailure());
                }
                nodeB.pollAvailable();
                receivedReading = readings.get(0);
                msgTs = timestamps.get(0);

                // 2. Service request/response using caller polling loop
                GetScaleRequest req = new GetScaleRequest(3);
                ServiceCall call = nodeA.callService(20, 50, 2, req.serialize(), TimeUnit.SECONDS.toNanos(1));
                if (!call.isFullyAcceptedByDriver()) {
                    throw new IllegalStateException("service submit failed: " + call.getStatus());
                }
                while (!call.getResponse().isDone()) {
                    nodeB.pollAvailable();
                    nodeA.pollAvailable();
                }
                ServiceResponse rawResp = call.getResponse().get();
                scaleResp = GetScaleResponse.deserialize(rawResp.getPayload());
                respTs = rawResp.getReceptionTimestampNanos();

                // 3. Error handling: timeout without remote reply
                ServiceCall unmatched = nodeA.callService(99, 50, 2, req.serialize(), 1L);
                Thread.sleep(2);
                nodeA.poll();
                try {
                    unmatched.getResponse().get();
                } catch (ExecutionException expected) {
                    timeoutHandled = expected.getCause() instanceof TimeoutException;
                }

                // 4. Error handling: driver closed
                pubDriver.close();
                MessagePublishResult closedPub = nodeA.publishMessage(1000, 3, txMsg.serialize());
                closedDriverRejectedPublish = !closedPub.isFullyAcceptedByDriver()
                        && closedPub.getFailure() == CanSendResult.DRIVER_CLOSED;
            }

            nodeA.close();
            try {
                nodeA.publishMessage(1000, 3, new byte[] {1});
            } catch (IllegalStateException expected) {
                postCloseRejectedCall = true;
            }
        } finally {
            subDriver.close();
            pubDriver.close();
        }
        return new RunSummary(receivedReading, msgTs, scaleResp, respTs,
                closedDriverRejectedPublish, postCloseRejectedCall, timeoutHandled);
    }

    public static void main(String[] args) throws Exception {
        RunSummary s = runAllChecks();
        System.out.println("EXTERNAL_CONSUMER_OK sensor_id=" + s.receivedReading.sensor_id
                + " temp=" + s.receivedReading.value_c
                + " scale_found=" + s.scaleResponse.found
                + " scale_gain=" + s.scaleResponse.gain
                + " closed_driver=" + s.closedDriverRejectedPublish
                + " post_close=" + s.postCloseRejectedCall
                + " timeout=" + s.timeoutHandled);
    }
}
