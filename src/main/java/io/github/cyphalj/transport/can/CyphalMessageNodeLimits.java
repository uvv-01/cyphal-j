package io.github.cyphalj.transport.can;

/** Immutable resource and timeout limits enforced by {@link CyphalMessageNode}. */
public final class CyphalMessageNodeLimits {
    public static final long DEFAULT_TRANSFER_ID_TIMEOUT_NANOS = 2_000_000_000L;
    public static final long DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS = 2_000_000_000L;

    private final long transferIdTimeoutNanos;
    private final long incompleteTransferTimeoutNanos;
    private final int maximumReceiveSessions;
    private final int maximumInFlightTransfers;
    private final int maximumFramesPerTransfer;
    private final int maximumTransferPayloadBytes;
    private final int maximumPendingServiceRequests;
    private final int maximumServiceSessions;
    private final int maximumMessageTxSessions;

    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes) {
        this(transferIdTimeoutNanos, incompleteTransferTimeoutNanos, maximumReceiveSessions,
                maximumInFlightTransfers, maximumFramesPerTransfer, maximumTransferPayloadBytes, 128, 128, 128);
    }

    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes,
                                   int maximumPendingServiceRequests) {
        this(transferIdTimeoutNanos, incompleteTransferTimeoutNanos, maximumReceiveSessions,
                maximumInFlightTransfers, maximumFramesPerTransfer, maximumTransferPayloadBytes,
                128, maximumPendingServiceRequests, 128);
    }

    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes,
                                   int maximumServiceSessions,
                                   int maximumPendingServiceRequests) {
        this(transferIdTimeoutNanos, incompleteTransferTimeoutNanos, maximumReceiveSessions,
                maximumInFlightTransfers, maximumFramesPerTransfer, maximumTransferPayloadBytes,
                maximumServiceSessions, maximumPendingServiceRequests, maximumServiceSessions);
    }

    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes,
                                   int maximumServiceSessions,
                                   int maximumPendingServiceRequests,
                                   int maximumMessageTxSessions) {
        if (transferIdTimeoutNanos < 0 || incompleteTransferTimeoutNanos < 0) {
            throw new IllegalArgumentException("timeouts must be non-negative");
        }
        if (maximumReceiveSessions < 1 || maximumInFlightTransfers < 1
                || maximumFramesPerTransfer < 1 || maximumTransferPayloadBytes < 0
                || maximumServiceSessions < 1 || maximumPendingServiceRequests < 1
                || maximumMessageTxSessions < 1) {
            throw new IllegalArgumentException("session/transfer limits must be positive (payload bytes may be zero)");
        }
        this.transferIdTimeoutNanos = transferIdTimeoutNanos;
        this.incompleteTransferTimeoutNanos = incompleteTransferTimeoutNanos;
        this.maximumReceiveSessions = maximumReceiveSessions;
        this.maximumInFlightTransfers = maximumInFlightTransfers;
        this.maximumFramesPerTransfer = maximumFramesPerTransfer;
        this.maximumTransferPayloadBytes = maximumTransferPayloadBytes;
        this.maximumPendingServiceRequests = maximumPendingServiceRequests;
        this.maximumServiceSessions = maximumServiceSessions;
        this.maximumMessageTxSessions = maximumMessageTxSessions;
    }

    public static CyphalMessageNodeLimits defaults() {
        return new CyphalMessageNodeLimits(DEFAULT_TRANSFER_ID_TIMEOUT_NANOS,
                DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS, 128, 128, 256, 16_384);
    }

    public long getTransferIdTimeoutNanos() { return transferIdTimeoutNanos; }
    public long getIncompleteTransferTimeoutNanos() { return incompleteTransferTimeoutNanos; }
    public int getMaximumReceiveSessions() { return maximumReceiveSessions; }
    public int getMaximumInFlightTransfers() { return maximumInFlightTransfers; }
    public int getMaximumFramesPerTransfer() { return maximumFramesPerTransfer; }
    public int getMaximumTransferPayloadBytes() { return maximumTransferPayloadBytes; }
    public int getMaximumPendingServiceRequests() { return maximumPendingServiceRequests; }
    public int getMaximumServiceSessions() { return maximumServiceSessions; }
    public int getMaximumMessageTxSessions() { return maximumMessageTxSessions; }
}
