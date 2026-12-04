package io.github.cyphalj.dsdl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import telemetry.ConfigureTelemetryRequest;
import telemetry.ConfigureTelemetryResponse;
import telemetry.DelimEvolution;
import telemetry.TelemetryBatch;
import telemetry.TelemetrySample;
import telemetry.UnionPayload;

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

    @Test
    void generatedUnionsAndDelimitedVersionEvolutionRoundTripOverNode() {
        InMemoryCanBus bus = new InMemoryCanBus();
        CanDriverCapabilities caps = CanDriverCapabilities.classicCan(128);
        InMemoryCanDriver txDriver = bus.createDriver(caps, 128, false);
        InMemoryCanDriver rxDriver = bus.createDriver(caps, 128, false);
        txDriver.open();
        rxDriver.open();

        try (CyphalMessageNode tx = new CyphalMessageNode(txDriver, 31, CanFrame.Format.CLASSIC);
             CyphalMessageNode rx = new CyphalMessageNode(rxDriver, 32, CanFrame.Format.CLASSIC)) {
            List<UnionPayload> unionMsgs = new ArrayList<>();
            List<DelimEvolution> delimMsgs = new ArrayList<>();

            rx.subscribe(1030, (CyphalMessage m) -> unionMsgs.add(UnionPayload.deserialize(m.getPayload())));
            rx.subscribe(1031, (CyphalMessage m) -> delimMsgs.add(DelimEvolution.deserialize(m.getPayload())));

            UnionPayload u0 = UnionPayload.ofStatusCode(200);
            UnionPayload u1 = UnionPayload.ofReadings(new float[] {-12.5f, 0.0f, 65504.0f});
            UnionPayload u2 = UnionPayload.ofSnapshot(new TelemetrySample(15, 22.0f, (short) 3300, true));

            assertTrue(tx.publishMessage(1030, 3, u0.serialize()).isFullyAcceptedByDriver());
            assertTrue(tx.publishMessage(1030, 3, u1.serialize()).isFullyAcceptedByDriver());
            assertTrue(tx.publishMessage(1030, 3, u2.serialize()).isFullyAcceptedByDriver());

            TelemetrySample sample = new TelemetrySample(44, 18.5f, (short) 5000, true);
            byte[] utf8Bytes = "phase4-utf8".getBytes(StandardCharsets.UTF_8);
            long[] utf8 = new long[utf8Bytes.length];
            for (int i = 0; i < utf8Bytes.length; i++) {
                utf8[i] = utf8Bytes[i] & 0xFFL;
            }
            DelimEvolution ev = new DelimEvolution(
                    sample,
                    0xCAFE,
                    new boolean[] {true, false, true, false, true, true, false},
                    utf8);
            byte[] wire = ev.serialize();

            // Inject +4 extension bytes inside nested_sample (delim at bytes 0..3 == 7 -> 11)
            byte[] evolvedWire = new byte[wire.length + 4];
            System.arraycopy(wire, 0, evolvedWire, 0, 11);
            evolvedWire[0] = 11;
            evolvedWire[11] = (byte) 0xDE;
            evolvedWire[12] = (byte) 0xAD;
            evolvedWire[13] = (byte) 0xBE;
            evolvedWire[14] = (byte) 0xEF;
            System.arraycopy(wire, 11, evolvedWire, 15, wire.length - 11);

            assertTrue(tx.publishMessage(1031, 4, evolvedWire).isFullyAcceptedByDriver());
            rx.pollAvailable();

            assertEquals(3, unionMsgs.size());
            assertTrue(unionMsgs.get(0).isStatusCode() && unionMsgs.get(0).status_code() == 200);
            assertTrue(unionMsgs.get(1).isReadings() && unionMsgs.get(1).readings()[2] == 65504.0f);
            assertTrue(unionMsgs.get(2).isSnapshot() && unionMsgs.get(2).snapshot().sensor_id == 15);

            assertEquals(1, delimMsgs.size());
            DelimEvolution got = delimMsgs.get(0);
            assertEquals(44, got.nested_sample.sensor_id);
            assertEquals(0xCAFE, got.tail_marker);
            assertArrayEquals(new boolean[] {true, false, true, false, true, true, false}, got.flags());
            assertArrayEquals(utf8, got.label_utf8());
        }
    }
}
