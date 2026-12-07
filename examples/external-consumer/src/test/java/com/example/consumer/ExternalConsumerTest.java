package com.example.consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import acme.SensorReading;
import org.junit.jupiter.api.Test;

class ExternalConsumerTest {
    @Test
    void independentMavenConsumerExercisesAllDocumentedCapabilities() throws Exception {
        ExternalConsumerApp.RunSummary s = ExternalConsumerApp.runAllChecks();
        assertEquals(1, SensorReading.PROTOCOL_VERSION);
        assertEquals(7, s.receivedReading.sensor_id);
        assertEquals(24.5f, s.receivedReading.value_c);
        assertTrue(s.receivedReading.ok);
        assertTrue(s.messageReceptionTimestampNanos > 0);
        assertTrue(s.scaleResponse.found);
        assertEquals(2.5f, s.scaleResponse.gain);
        assertArrayEquals(new long[] {'d', 'e', 'g', 'C'}, s.scaleResponse.label());
        assertTrue(s.responseReceptionTimestampNanos > 0);
        assertTrue(s.closedDriverRejectedPublish);
        assertTrue(s.postCloseRejectedCall);
        assertTrue(s.timeoutHandled);
    }
}
