package io.github.cyphalj.transport.can;

/**
 * Immutable resource and timeout limits enforced by {@link CyphalMessageNode}.
 *
 * <p>Prefer {@link #builder()} or {@link #defaults()} over the legacy positional
 * constructors, which carry similarly typed {@code int} arguments in differing positions.</p>
 */
public final class CyphalMessageNodeLimits {
    /** Default Transfer-ID deduplication timeout in nanoseconds (2 seconds, per Cyphal/CAN v1.0). */
    public static final long DEFAULT_TRANSFER_ID_TIMEOUT_NANOS = 2_000_000_000L;
    /** Default incomplete multi-frame transfer assembly timeout in nanoseconds (2 seconds). */
    public static final long DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS = 2_000_000_000L;

    static final int DEFAULT_MAXIMUM_RECEIVE_SESSIONS = 128;
    static final int DEFAULT_MAXIMUM_IN_FLIGHT_TRANSFERS = 128;
    static final int DEFAULT_MAXIMUM_FRAMES_PER_TRANSFER = 256;
    static final int DEFAULT_MAXIMUM_TRANSFER_PAYLOAD_BYTES = 16_384;
    static final int DEFAULT_MAXIMUM_SERVICE_SESSIONS = 128;
    static final int DEFAULT_MAXIMUM_PENDING_SERVICE_REQUESTS = 128;
    static final int DEFAULT_MAXIMUM_MESSAGE_TX_SESSIONS = 128;

    private final long transferIdTimeoutNanos;
    private final long incompleteTransferTimeoutNanos;
    private final int maximumReceiveSessions;
    private final int maximumInFlightTransfers;
    private final int maximumFramesPerTransfer;
    private final int maximumTransferPayloadBytes;
    private final int maximumPendingServiceRequests;
    private final int maximumServiceSessions;
    private final int maximumMessageTxSessions;

    /**
     * Legacy positional constructor using default service/TX session limits (128).
     *
     * @param transferIdTimeoutNanos Transfer-ID deduplication and TX idle timeout in nanoseconds (&gt;= 0)
     * @param incompleteTransferTimeoutNanos incomplete multi-frame assembly timeout in nanoseconds (&gt;= 0)
     * @param maximumReceiveSessions maximum tracked receive sessions per session table (&gt;= 1)
     * @param maximumInFlightTransfers maximum shared in-flight/reordered transfers (&gt;= 1)
     * @param maximumFramesPerTransfer maximum CAN frames per incoming/outgoing transfer (&gt;= 1)
     * @param maximumTransferPayloadBytes maximum logical transfer payload length in bytes (&gt;= 0)
     * @throws IllegalArgumentException if any limit is out of bounds
     * @deprecated Use {@link #builder()} to avoid positional parameter ambiguity.
     */
    @Deprecated
    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes) {
        this(transferIdTimeoutNanos, incompleteTransferTimeoutNanos, maximumReceiveSessions,
                maximumInFlightTransfers, maximumFramesPerTransfer, maximumTransferPayloadBytes,
                DEFAULT_MAXIMUM_SERVICE_SESSIONS, DEFAULT_MAXIMUM_PENDING_SERVICE_REQUESTS,
                DEFAULT_MAXIMUM_MESSAGE_TX_SESSIONS);
    }

    /**
     * Legacy positional constructor specifying {@code maximumPendingServiceRequests} as the 7th parameter.
     * Note that the 8-parameter overload inserts {@code maximumServiceSessions} at the 7th position.
     *
     * @param transferIdTimeoutNanos Transfer-ID deduplication and TX idle timeout in nanoseconds (&gt;= 0)
     * @param incompleteTransferTimeoutNanos incomplete multi-frame assembly timeout in nanoseconds (&gt;= 0)
     * @param maximumReceiveSessions maximum tracked receive sessions per session table (&gt;= 1)
     * @param maximumInFlightTransfers maximum shared in-flight/reordered transfers (&gt;= 1)
     * @param maximumFramesPerTransfer maximum CAN frames per incoming/outgoing transfer (&gt;= 1)
     * @param maximumTransferPayloadBytes maximum logical transfer payload length in bytes (&gt;= 0)
     * @param maximumPendingServiceRequests maximum concurrent pending client service calls (&gt;= 1)
     * @throws IllegalArgumentException if any limit is out of bounds
     * @deprecated Use {@link #builder()} because this overload shifts parameter 7 relative to the 8-argument overload.
     */
    @Deprecated
    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes,
                                   int maximumPendingServiceRequests) {
        this(transferIdTimeoutNanos, incompleteTransferTimeoutNanos, maximumReceiveSessions,
                maximumInFlightTransfers, maximumFramesPerTransfer, maximumTransferPayloadBytes,
                DEFAULT_MAXIMUM_SERVICE_SESSIONS, maximumPendingServiceRequests,
                DEFAULT_MAXIMUM_MESSAGE_TX_SESSIONS);
    }

    /**
     * Legacy positional constructor specifying {@code maximumServiceSessions} before
     * {@code maximumPendingServiceRequests}, and setting {@code maximumMessageTxSessions} equal to
     * {@code maximumServiceSessions}.
     *
     * @param transferIdTimeoutNanos Transfer-ID deduplication and TX idle timeout in nanoseconds (&gt;= 0)
     * @param incompleteTransferTimeoutNanos incomplete multi-frame assembly timeout in nanoseconds (&gt;= 0)
     * @param maximumReceiveSessions maximum tracked receive sessions per session table (&gt;= 1)
     * @param maximumInFlightTransfers maximum shared in-flight/reordered transfers (&gt;= 1)
     * @param maximumFramesPerTransfer maximum CAN frames per incoming/outgoing transfer (&gt;= 1)
     * @param maximumTransferPayloadBytes maximum logical transfer payload length in bytes (&gt;= 0)
     * @param maximumServiceSessions maximum active outgoing service TX session entries (&gt;= 1)
     * @param maximumPendingServiceRequests maximum concurrent pending client service calls (&gt;= 1)
     * @throws IllegalArgumentException if any limit is out of bounds
     * @deprecated Use {@link #builder()} to avoid positional parameter ambiguity.
     */
    @Deprecated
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

    /**
     * Legacy positional constructor specifying all nine limit parameters explicitly.
     *
     * @param transferIdTimeoutNanos Transfer-ID deduplication and TX idle timeout in nanoseconds (&gt;= 0)
     * @param incompleteTransferTimeoutNanos incomplete multi-frame assembly timeout in nanoseconds (&gt;= 0)
     * @param maximumReceiveSessions maximum tracked receive sessions per session table (&gt;= 1)
     * @param maximumInFlightTransfers maximum shared in-flight/reordered transfers (&gt;= 1)
     * @param maximumFramesPerTransfer maximum CAN frames per incoming/outgoing transfer (&gt;= 1)
     * @param maximumTransferPayloadBytes maximum logical transfer payload length in bytes (&gt;= 0)
     * @param maximumServiceSessions maximum active outgoing service TX session entries (&gt;= 1)
     * @param maximumPendingServiceRequests maximum concurrent pending client service calls (&gt;= 1)
     * @param maximumMessageTxSessions maximum active outgoing message TX session entries (&gt;= 1)
     * @throws IllegalArgumentException if any limit is out of bounds
     * @deprecated Use {@link #builder()} to avoid positional parameter ambiguity.
     */
    @Deprecated
    public CyphalMessageNodeLimits(long transferIdTimeoutNanos,
                                   long incompleteTransferTimeoutNanos,
                                   int maximumReceiveSessions,
                                   int maximumInFlightTransfers,
                                   int maximumFramesPerTransfer,
                                   int maximumTransferPayloadBytes,
                                   int maximumServiceSessions,
                                   int maximumPendingServiceRequests,
                                   int maximumMessageTxSessions) {
        this.transferIdTimeoutNanos = requireNonNegative("transferIdTimeoutNanos", transferIdTimeoutNanos);
        this.incompleteTransferTimeoutNanos = requireNonNegative(
                "incompleteTransferTimeoutNanos", incompleteTransferTimeoutNanos);
        this.maximumReceiveSessions = requirePositive("maximumReceiveSessions", maximumReceiveSessions);
        this.maximumInFlightTransfers = requirePositive("maximumInFlightTransfers", maximumInFlightTransfers);
        this.maximumFramesPerTransfer = requirePositive("maximumFramesPerTransfer", maximumFramesPerTransfer);
        this.maximumTransferPayloadBytes = requireNonNegativeInt(
                "maximumTransferPayloadBytes", maximumTransferPayloadBytes);
        this.maximumServiceSessions = requirePositive("maximumServiceSessions", maximumServiceSessions);
        this.maximumPendingServiceRequests = requirePositive(
                "maximumPendingServiceRequests", maximumPendingServiceRequests);
        this.maximumMessageTxSessions = requirePositive("maximumMessageTxSessions", maximumMessageTxSessions);
    }

    private CyphalMessageNodeLimits(Builder builder) {
        this.transferIdTimeoutNanos = builder.transferIdTimeoutNanos;
        this.incompleteTransferTimeoutNanos = builder.incompleteTransferTimeoutNanos;
        this.maximumReceiveSessions = builder.maximumReceiveSessions;
        this.maximumInFlightTransfers = builder.maximumInFlightTransfers;
        this.maximumFramesPerTransfer = builder.maximumFramesPerTransfer;
        this.maximumTransferPayloadBytes = builder.maximumTransferPayloadBytes;
        this.maximumServiceSessions = builder.maximumServiceSessions;
        this.maximumPendingServiceRequests = builder.maximumPendingServiceRequests;
        this.maximumMessageTxSessions = builder.maximumMessageTxSessions;
    }

    /**
     * Returns an instance configured with default Cyphal-J limits (2 s timeouts,
     * 128 sessions/in-flight/pending requests, 256 frames/transfer, 16,384 payload bytes).
     *
     * @return default immutable node limits
     */
    public static CyphalMessageNodeLimits defaults() {
        return builder().build();
    }

    /**
     * Returns a new builder initialized with the documented default limits.
     *
     * @return a mutable builder initialized to {@link #defaults()}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns a new builder pre-populated with all values from this instance.
     *
     * @return a mutable copy of these limits
     */
    public Builder toBuilder() {
        return new Builder(this);
    }

    /** @return Transfer-ID deduplication and TX idle timeout in nanoseconds */
    public long getTransferIdTimeoutNanos() { return transferIdTimeoutNanos; }
    /** @return incomplete multi-frame transfer assembly timeout in nanoseconds */
    public long getIncompleteTransferTimeoutNanos() { return incompleteTransferTimeoutNanos; }
    /** @return maximum tracked receive sessions per session table */
    public int getMaximumReceiveSessions() { return maximumReceiveSessions; }
    /** @return maximum shared in-flight and reordered-held transfers */
    public int getMaximumInFlightTransfers() { return maximumInFlightTransfers; }
    /** @return maximum CAN frames permitted per incoming or outgoing transfer */
    public int getMaximumFramesPerTransfer() { return maximumFramesPerTransfer; }
    /** @return maximum logical transfer payload length in bytes */
    public int getMaximumTransferPayloadBytes() { return maximumTransferPayloadBytes; }
    /** @return maximum concurrent pending client service requests */
    public int getMaximumPendingServiceRequests() { return maximumPendingServiceRequests; }
    /** @return maximum active outgoing service transmit sessions */
    public int getMaximumServiceSessions() { return maximumServiceSessions; }
    /** @return maximum active outgoing message transmit sessions */
    public int getMaximumMessageTxSessions() { return maximumMessageTxSessions; }

    private static long requireNonNegative(String name, long value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int requireNonNegativeInt(String name, int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
        return value;
    }

    private static int requirePositive(String name, int value) {
        if (value < 1) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
        return value;
    }

    /**
     * Fluent builder for {@link CyphalMessageNodeLimits}.
     *
     * <p>All fields start at the values returned by {@link CyphalMessageNodeLimits#defaults()}.
     * Invalid values are rejected immediately with {@link IllegalArgumentException}.</p>
     */
    public static final class Builder {
        private long transferIdTimeoutNanos = DEFAULT_TRANSFER_ID_TIMEOUT_NANOS;
        private long incompleteTransferTimeoutNanos = DEFAULT_INCOMPLETE_TRANSFER_TIMEOUT_NANOS;
        private int maximumReceiveSessions = DEFAULT_MAXIMUM_RECEIVE_SESSIONS;
        private int maximumInFlightTransfers = DEFAULT_MAXIMUM_IN_FLIGHT_TRANSFERS;
        private int maximumFramesPerTransfer = DEFAULT_MAXIMUM_FRAMES_PER_TRANSFER;
        private int maximumTransferPayloadBytes = DEFAULT_MAXIMUM_TRANSFER_PAYLOAD_BYTES;
        private int maximumServiceSessions = DEFAULT_MAXIMUM_SERVICE_SESSIONS;
        private int maximumPendingServiceRequests = DEFAULT_MAXIMUM_PENDING_SERVICE_REQUESTS;
        private int maximumMessageTxSessions = DEFAULT_MAXIMUM_MESSAGE_TX_SESSIONS;

        private Builder() { }

        private Builder(CyphalMessageNodeLimits source) {
            this.transferIdTimeoutNanos = source.transferIdTimeoutNanos;
            this.incompleteTransferTimeoutNanos = source.incompleteTransferTimeoutNanos;
            this.maximumReceiveSessions = source.maximumReceiveSessions;
            this.maximumInFlightTransfers = source.maximumInFlightTransfers;
            this.maximumFramesPerTransfer = source.maximumFramesPerTransfer;
            this.maximumTransferPayloadBytes = source.maximumTransferPayloadBytes;
            this.maximumServiceSessions = source.maximumServiceSessions;
            this.maximumPendingServiceRequests = source.maximumPendingServiceRequests;
            this.maximumMessageTxSessions = source.maximumMessageTxSessions;
        }

        /**
         * Sets the Transfer-ID deduplication timeout and idle transmit session pruning timeout.
         *
         * @param transferIdTimeoutNanos timeout in nanoseconds (&gt;= 0)
         * @return this builder
         * @throws IllegalArgumentException if negative
         */
        public Builder transferIdTimeoutNanos(long transferIdTimeoutNanos) {
            this.transferIdTimeoutNanos = requireNonNegative("transferIdTimeoutNanos", transferIdTimeoutNanos);
            return this;
        }

        /**
         * Sets the maximum age allowed from the first frame of an incomplete multi-frame transfer.
         *
         * @param incompleteTransferTimeoutNanos timeout in nanoseconds (&gt;= 0)
         * @return this builder
         * @throws IllegalArgumentException if negative
         */
        public Builder incompleteTransferTimeoutNanos(long incompleteTransferTimeoutNanos) {
            this.incompleteTransferTimeoutNanos = requireNonNegative(
                    "incompleteTransferTimeoutNanos", incompleteTransferTimeoutNanos);
            return this;
        }

        /**
         * Sets the maximum tracked receive sessions per receive session table (messages and services).
         *
         * @param maximumReceiveSessions session cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumReceiveSessions(int maximumReceiveSessions) {
            this.maximumReceiveSessions = requirePositive("maximumReceiveSessions", maximumReceiveSessions);
            return this;
        }

        /**
         * Sets the shared capacity for concurrent incomplete receive assemblies and held reordered transfers.
         *
         * @param maximumInFlightTransfers transfer cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumInFlightTransfers(int maximumInFlightTransfers) {
            this.maximumInFlightTransfers = requirePositive("maximumInFlightTransfers", maximumInFlightTransfers);
            return this;
        }

        /**
         * Sets the maximum CAN frames allowed for a single incoming or outgoing transfer.
         *
         * @param maximumFramesPerTransfer frame cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumFramesPerTransfer(int maximumFramesPerTransfer) {
            this.maximumFramesPerTransfer = requirePositive("maximumFramesPerTransfer", maximumFramesPerTransfer);
            return this;
        }

        /**
         * Sets the maximum logical payload length in bytes permitted for transmitted and received transfers.
         *
         * @param maximumTransferPayloadBytes logical payload cap in bytes (&gt;= 0)
         * @return this builder
         * @throws IllegalArgumentException if negative
         */
        public Builder maximumTransferPayloadBytes(int maximumTransferPayloadBytes) {
            this.maximumTransferPayloadBytes = requireNonNegativeInt(
                    "maximumTransferPayloadBytes", maximumTransferPayloadBytes);
            return this;
        }

        /**
         * Sets the maximum active outgoing service transmit sessions tracked concurrently.
         *
         * @param maximumServiceSessions session cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumServiceSessions(int maximumServiceSessions) {
            this.maximumServiceSessions = requirePositive("maximumServiceSessions", maximumServiceSessions);
            return this;
        }

        /**
         * Sets the maximum concurrent pending client service requests awaiting responses.
         *
         * @param maximumPendingServiceRequests pending request cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumPendingServiceRequests(int maximumPendingServiceRequests) {
            this.maximumPendingServiceRequests = requirePositive(
                    "maximumPendingServiceRequests", maximumPendingServiceRequests);
            return this;
        }

        /**
         * Sets the maximum active outgoing message transmit sessions tracked concurrently.
         *
         * @param maximumMessageTxSessions session cap (&gt;= 1)
         * @return this builder
         * @throws IllegalArgumentException if less than 1
         */
        public Builder maximumMessageTxSessions(int maximumMessageTxSessions) {
            this.maximumMessageTxSessions = requirePositive("maximumMessageTxSessions", maximumMessageTxSessions);
            return this;
        }

        /**
         * Builds an immutable {@link CyphalMessageNodeLimits} instance from this builder's configuration.
         *
         * @return immutable node limits
         */
        public CyphalMessageNodeLimits build() {
            return new CyphalMessageNodeLimits(this);
        }
    }
}
