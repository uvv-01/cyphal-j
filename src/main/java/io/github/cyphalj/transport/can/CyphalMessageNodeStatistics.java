package io.github.cyphalj.transport.can;

/** Immutable counters for message processing and bounded receive-state decisions. */
public final class CyphalMessageNodeStatistics {
    private final long receivedFrames;
    private final long dispatchedTransfers;
    private final long malformedFrames;
    private final long duplicateTransfers;
    private final long staleTransfers;
    private final long reorderedTransfers;
    private final long timedOutTransfers;
    private final long evictedReceiveStates;
    private final long resourceLimitDrops;
    private final long callbackExceptions;
    private final long ignoredFrames;
    private final int activeReceiveSessions;
    private final int inFlightTransfers;
    private final int bufferedTransfers;

    CyphalMessageNodeStatistics(long receivedFrames, long dispatchedTransfers,
                                long malformedFrames, long duplicateTransfers, long staleTransfers,
                                long reorderedTransfers,
                                long timedOutTransfers, long evictedReceiveStates,
                                long resourceLimitDrops, long callbackExceptions,
                                long ignoredFrames, int activeReceiveSessions,
                                int inFlightTransfers, int bufferedTransfers) {
        this.receivedFrames = receivedFrames;
        this.dispatchedTransfers = dispatchedTransfers;
        this.malformedFrames = malformedFrames;
        this.duplicateTransfers = duplicateTransfers;
        this.staleTransfers = staleTransfers;
        this.reorderedTransfers = reorderedTransfers;
        this.timedOutTransfers = timedOutTransfers;
        this.evictedReceiveStates = evictedReceiveStates;
        this.resourceLimitDrops = resourceLimitDrops;
        this.callbackExceptions = callbackExceptions;
        this.ignoredFrames = ignoredFrames;
        this.activeReceiveSessions = activeReceiveSessions;
        this.inFlightTransfers = inFlightTransfers;
        this.bufferedTransfers = bufferedTransfers;
    }

    public long getReceivedFrames() { return receivedFrames; }
    public long getDispatchedTransfers() { return dispatchedTransfers; }
    public long getMalformedFrames() { return malformedFrames; }
    public long getDuplicateTransfers() { return duplicateTransfers; }
    public long getStaleTransfers() { return staleTransfers; }
    /** Number of fully reassembled transfers held until earlier session transfers resolve. */
    public long getReorderedTransfers() { return reorderedTransfers; }
    public long getTimedOutTransfers() { return timedOutTransfers; }
    public long getEvictedReceiveStates() { return evictedReceiveStates; }
    public long getResourceLimitDrops() { return resourceLimitDrops; }
    public long getCallbackExceptions() { return callbackExceptions; }
    public long getIgnoredFrames() { return ignoredFrames; }
    public int getActiveReceiveSessions() { return activeReceiveSessions; }
    public int getInFlightTransfers() { return inFlightTransfers; }
    public int getBufferedTransfers() { return bufferedTransfers; }
}
