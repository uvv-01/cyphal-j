package io.github.cyphalj.transport.can;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CyphalMessageNodeLimitsTest {

    @Test
    void builderDefaultsMatchDocumentedDefaults() {
        CyphalMessageNodeLimits defaults = CyphalMessageNodeLimits.defaults();
        CyphalMessageNodeLimits built = CyphalMessageNodeLimits.builder().build();

        assertEquals(CyphalMessageNodeLimits.DEFAULT_TRANSFER_ID_TIMEOUT_NANOS, built.getTransferIdTimeoutNanos());
        assertEquals(CyphalMessageNodeLimits.DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS,
                built.getIncompleteTransferTimeoutNanos());
        assertEquals(defaults.getTransferIdTimeoutNanos(), built.getTransferIdTimeoutNanos());
        assertEquals(defaults.getIncompleteTransferTimeoutNanos(), built.getIncompleteTransferTimeoutNanos());
        assertEquals(128, built.getMaximumReceiveSessions());
        assertEquals(128, built.getMaximumInFlightTransfers());
        assertEquals(256, built.getMaximumFramesPerTransfer());
        assertEquals(16_384, built.getMaximumTransferPayloadBytes());
        assertEquals(128, built.getMaximumServiceSessions());
        assertEquals(128, built.getMaximumPendingServiceRequests());
        assertEquals(128, built.getMaximumMessageTxSessions());
    }

    @Test
    void builderCustomValuesToBuilderAndImmutabilityWorkCorrectly() {
        CyphalMessageNodeLimits.Builder builder = CyphalMessageNodeLimits.builder()
                .transferIdTimeoutNanos(0L)
                .incompleteTransferTimeoutNanos(500L)
                .maximumReceiveSessions(1)
                .maximumInFlightTransfers(2)
                .maximumFramesPerTransfer(3)
                .maximumTransferPayloadBytes(0)
                .maximumServiceSessions(4)
                .maximumPendingServiceRequests(5)
                .maximumMessageTxSessions(6);
        CyphalMessageNodeLimits first = builder.build();

        // Mutating builder after build() must not affect previously built immutable object.
        builder.maximumReceiveSessions(99).maximumTransferPayloadBytes(2048);

        assertEquals(0L, first.getTransferIdTimeoutNanos());
        assertEquals(500L, first.getIncompleteTransferTimeoutNanos());
        assertEquals(1, first.getMaximumReceiveSessions());
        assertEquals(2, first.getMaximumInFlightTransfers());
        assertEquals(3, first.getMaximumFramesPerTransfer());
        assertEquals(0, first.getMaximumTransferPayloadBytes());
        assertEquals(4, first.getMaximumServiceSessions());
        assertEquals(5, first.getMaximumPendingServiceRequests());
        assertEquals(6, first.getMaximumMessageTxSessions());

        CyphalMessageNodeLimits derived = first.toBuilder()
                .maximumTransferPayloadBytes(512)
                .maximumMessageTxSessions(12)
                .build();
        assertEquals(1, derived.getMaximumReceiveSessions());
        assertEquals(512, derived.getMaximumTransferPayloadBytes());
        assertEquals(12, derived.getMaximumMessageTxSessions());
        assertEquals(0, first.getMaximumTransferPayloadBytes());
    }

    @Test
    void builderRejectsInvalidBoundaryValues() {
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().transferIdTimeoutNanos(-1L));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().incompleteTransferTimeoutNanos(-1L));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumReceiveSessions(0));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumInFlightTransfers(0));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumFramesPerTransfer(0));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumTransferPayloadBytes(-1));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumServiceSessions(0));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumPendingServiceRequests(0));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalMessageNodeLimits.builder().maximumMessageTxSessions(0));
    }

    @Test
    @SuppressWarnings("deprecation")
    void legacyPositionalConstructorsPreserveExactParameterMeanings() {
        CyphalMessageNodeLimits c6 = new CyphalMessageNodeLimits(10L, 20L, 4, 5, 6, 70);
        assertEquals(128, c6.getMaximumServiceSessions());
        assertEquals(128, c6.getMaximumPendingServiceRequests());
        assertEquals(128, c6.getMaximumMessageTxSessions());

        // 7-arg: parameter 7 is maximumPendingServiceRequests
        CyphalMessageNodeLimits c7 = new CyphalMessageNodeLimits(10L, 20L, 4, 5, 6, 70, 9);
        assertEquals(128, c7.getMaximumServiceSessions());
        assertEquals(9, c7.getMaximumPendingServiceRequests());
        assertEquals(128, c7.getMaximumMessageTxSessions());

        // 8-arg: parameter 7 shifts to maximumServiceSessions and also sets maximumMessageTxSessions
        CyphalMessageNodeLimits c8 = new CyphalMessageNodeLimits(10L, 20L, 4, 5, 6, 70, 11, 13);
        assertEquals(11, c8.getMaximumServiceSessions());
        assertEquals(13, c8.getMaximumPendingServiceRequests());
        assertEquals(11, c8.getMaximumMessageTxSessions());

        // 9-arg: all explicit
        CyphalMessageNodeLimits c9 = new CyphalMessageNodeLimits(10L, 20L, 4, 5, 6, 70, 11, 13, 15);
        assertEquals(11, c9.getMaximumServiceSessions());
        assertEquals(13, c9.getMaximumPendingServiceRequests());
        assertEquals(15, c9.getMaximumMessageTxSessions());
    }
}
