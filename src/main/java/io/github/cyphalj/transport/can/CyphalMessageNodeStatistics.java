package io.github.cyphalj.transport.can;

/** Immutable counters for message processing and bounded receive-state decisions. */
public final class CyphalMessageNodeStatistics {
    private final long receivedFrames;
    private final long dispatchedTransfers;
    private final long malformedFrames;
    private final long duplicateTransfers;
    private final long timedOutTransfers;
    private final long evictedReceiveStates;
    private final long resourceLimitDrops;
    private final long callbackExceptions;
    private final long ignoredFrames;
    private final int activeReceiveSessions;
    private final int inFlightTransfers;

    CyphalMessageNodeStatistics(long receivedFrames, long dispatchedTransfers,
                                long malformedFrames, long duplicateTransfers,
                                long timedOutTransfers, long evictedReceiveStates,
                                long resourceLimitDrops, long callbackExceptions,
                                long ignoredFrames, int activeReceiveSessions,
                                int inFlightTransfers) {
        this.receivedFrames = receivedFrames;
        this.dispatchedTransfers = dispatchedTransfers;
        this.malformedFrames = malformedFrames;
        this.duplicateTransfers = duplicateTransfers;
        this.timedOutTransfers = timedOutTransfers;
        this.evictedReceiveStates = evictedReceiveStates;
        this.resourceLimitDrops = resourceLimitDrops;
        this.callbackExceptions = callbackExceptions;
        this.ignoredFrames = ignoredFrames;
        this.activeReceiveSessions = activeReceiveSessions;
        this.inFlightTransfers = inFlightTransfers;
    }

    public long getReceivedFrames() { return receivedFrames; }
    public long getDispatchedTransfers() { return dispatchedTransfers; }
    public long getMalformedFrames() { return malformedFrames; }
    public long getDuplicateTransfers() { return duplicateTransfers; }
    public long getTimedOutTransfers() { return timedOutTransfers; }
    public long getEvictedReceiveStates() { return evictedReceiveStates; }
    public long getResourceLimitDrops() { return resourceLimitDrops; }
    public long getCallbackExceptions() { return callbackExceptions; }
    public long getIgnoredFrames() { return ignoredFrames; }
    public int getActiveReceiveSessions() { return activeReceiveSessions; }
    public int getInFlightTransfers() { return inFlightTransfers; }
}