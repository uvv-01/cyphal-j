package io.github.cyphalj.transport.can;

/** Explicit bounds and timeout policy for one message node. */
public final class CyphalMessageNodeLimits {
    public static final long DEFAULT_TRANSFER_ID_TIMEOUT_NANOS = 2_000_000_000L;
    public static final long DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS = 2_000_000_000L;

    private final long transferIdTimeoutNanos;
    private final long incompleteTransferTimeoutNanos;
    private final int maximumReceiveSessions;
    private final int maximumInFlightTransfers;
    private final int maximumFramesPerTransfer;
    private final int maximumTransferPayloadBytes;

    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes) {
        if (transferIdTimeoutNanos < 0 || incompleteTransferTimeoutNanos < 0) {
            throw new IllegalArgumentException("timeouts must be non-negative");
        }
        if (maximumReceiveSessions < 1 || maximumInFlightTransfers < 1
                || maximumFramesPerTransfer < 1 || maximumTransferPayloadBytes < 0) {
            throw new IllegalArgumentException("receive limits must be positive (payload bytes may be zero)");
        }
        this.transferIdTimeoutNanos = transferIdTimeoutNanos;
        this.incompleteTransferTimeoutNanos = incompleteTransferTimeoutNanos;
        this.maximumReceiveSessions = maximumReceiveSessions;
        this.maximumInFlightTransfers = maximumInFlightTransfers;
        this.maximumFramesPerTransfer = maximumFramesPerTransfer;
        this.maximumTransferPayloadBytes = maximumTransferPayloadBytes;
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
}