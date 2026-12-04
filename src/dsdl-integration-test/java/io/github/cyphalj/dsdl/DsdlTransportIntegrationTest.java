package io.github.cyphalj.dsdl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CyphalMessage;
import io.github.cyphalj.transport.can.CyphalMessageNode;
import io.github.cyphalj.transport.can.InMemoryCanBus;
import io.github.cyphalj.transport.can.InMemoryCanDriver;
import io.github.cyphalj.transport.can.MessagePublishResult;
import io.github.cyphalj.transport.can.ServiceCall;
import io.github.cyphalj.transport.can.ServiceRequest;
import io.github.cyphalj.transport.can.ServiceResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import telemetry.ConfigureTelemetryRequest;
import telemetry.ConfigureTelemetryResponse;
import telemetry.TelemetryBatch;
import telemetry.TelemetrySample;

class DsdlTransportIntegrationTest {

    @Test
    void generatedSingleAndMultiFrameMessagesRoundTripOverCyphalMessageNode() {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(64);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 64, false);
        txDriver.open();
        rxDriver.open();

        try (CyphalMessageNode pub = new CyphalMessageNode(txDriver, 42, CanFrame.Format.CLASSIC);
             CyphalMessageNode sub = new CyphalMessageNode(rxDriver, 43, CanFrame.Format.CLASSIC)) {
            List<TelemetrySample> singleReceived = new ArrayList<>();
            List<TelemetryBatch> batchReceived = new ArrayList<>();

            sub.subscribe(1024, (CyphalMessage msg) ->
                    singleReceived.add(TelemetrySample.deserialize(msg.getPayload())));
            sub.subscribe(1025, (CyphalMessage msg) ->
                    batchReceived.add(TelemetryBatch.deserialize(msg.getPayload())));

            TelemetrySample sample1 = new TelemetrySample(7, 23.5f, (short) 3300, true);
            byte[] singlePayload = sample1.serialize();
            assertEquals(7, singlePayload.length, "7-byte TelemetrySample uses single Classic CAN frame");

            MessagePublishResult singlePub = pub.publishMessage(1024, 3, singlePayload);
            assertTrue(singlePub.isFullyAcceptedByDriver());
            assertEquals(1, singlePub.getFrameCount());

            TelemetrySample sample2 = new TelemetrySample(8, -12.25f, (short) -125, false);
            TelemetryBatch batch = new TelemetryBatch(
                    0x01020304L,
                    new TelemetrySample[] {sample1, sample2},
                    true);
            byte[] batchPayload = batch.serialize();
            assertTrue(batchPayload.length > 7, "TelemetryBatch requires multi-frame CAN transfer");

            MessagePublishResult batchPub = pub.publishMessage(1025, 4, batchPayload);
            assertTrue(batchPub.isFullyAcceptedByDriver());
            assertTrue(batchPub.getFrameCount() > 1);

            sub.pollAvailable();

            assertEquals(1, singleReceived.size());
            TelemetrySample decSingle = singleReceived.get(0);
            assertEquals(7, decSingle.sensor_id);
            assertEquals(23.5f, decSingle.temperature_c);
            assertEquals(3300, decSingle.voltage_mv);
            assertTrue(decSingle.nominal);

            assertEquals(1, batchReceived.size());
            TelemetryBatch decBatch = batchReceived.get(0);
            assertEquals(0x01020304L, decBatch.sequence_id);
            assertTrue(decBatch.alert_active);
            assertEquals(2, decBatch.samples().length);
            assertEquals(8, decBatch.samples()[1].sensor_id);
            assertEquals(-12.25f, decBatch.samples()[1].temperature_c);
            assertEquals(-125, decBatch.samples()[1].voltage_mv);
            assertFalse(decBatch.samples()[1].nominal);
        }
    }

    @Test
    void generatedServiceRequestAndResponseRoundTripOverCyphalMessageNode() throws Exception {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(64);
        InMemoryCanDriver clientDriver = bus.createDriver(caps, 64, false);
        InMemoryCanDriver serverDriver = bus.createDriver(caps, 64, false);
        clientDriver.open();
        serverDriver.open();

        try (CyphalMessageNode client = new CyphalMessageNode(clientDriver, 10, CanFrame.Format.CLASSIC);
             CyphalMessageNode server = new CyphalMessageNode(serverDriver, 20, CanFrame.Format.CLASSIC)) {
            server.registerService(120, (ServiceRequest req) -> {
                ConfigureTelemetryRequest decoded = ConfigureTelemetryRequest.deserialize(req.getPayload());
                float clamped = Math.max(-40.0f, Math.min(85.0f, decoded.target_temp_c));
                boolean accepted = decoded.mode <= 3 && decoded.threshold.nominal;
                ConfigureTelemetryResponse reply = new ConfigureTelemetryResponse(
                        accepted,
                        accepted ? decoded.mode : 0,
                        clamped);
                return reply.serialize();
            });

            TelemetrySample threshold = new TelemetrySample(99, 60.0f, (short) 5000, true);
            ConfigureTelemetryRequest request = new ConfigureTelemetryRequest(
                    2, 110.5f, 250L, threshold);
            ServiceCall call = client.callService(
                    20, 120, 2, request.serialize(), TimeUnit.SECONDS.toNanos(5));
            assertTrue(call.isFullyAcceptedByDriver());

            server.pollAvailable();
            client.pollAvailable();

            ServiceResponse rawResponse = call.getResponse().get(1, TimeUnit.SECONDS);
            assertNotNull(rawResponse);
            ConfigureTelemetryResponse decodedResponse =
                    ConfigureTelemetryResponse.deserialize(rawResponse.getPayload());
            assertTrue(decodedResponse.accepted);
            assertEquals(2, decodedResponse.applied_mode);
            assertEquals(85.0f, decodedResponse.clamped_temp_c);
        }
    }
}
