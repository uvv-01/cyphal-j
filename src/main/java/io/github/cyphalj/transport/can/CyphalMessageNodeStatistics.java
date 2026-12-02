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
    private final int pendingServiceRequests;
    private final long serviceRequestsReceived, serviceResponsesReceived, serviceUnknownRequests;
    private final long serviceDuplicates, serviceStaleRequests, serviceUnmatchedResponses, serviceTimedOut;
    private final long serviceHandlerExceptions, serviceSendFailures, serviceMalformedFrames;

    CyphalMessageNodeStatistics(long receivedFrames, long dispatchedTransfers,
                                long malformedFrames, long duplicateTransfers, long staleTransfers,
                                long reorderedTransfers,
                                long timedOutTransfers, long evictedReceiveStates,
                                long resourceLimitDrops, long callbackExceptions,
                                long ignoredFrames, int activeReceiveSessions,
                                int inFlightTransfers, int bufferedTransfers,
                                int pendingServiceRequests, long serviceRequestsReceived,
                                long serviceResponsesReceived, long serviceUnknownRequests,
                                long serviceDuplicates, long serviceStaleRequests, long serviceUnmatchedResponses,
                                long serviceTimedOut, long serviceHandlerExceptions,
                                long serviceSendFailures, long serviceMalformedFrames) {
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
        this.pendingServiceRequests = pendingServiceRequests;
        this.serviceRequestsReceived = serviceRequestsReceived;
        this.serviceResponsesReceived = serviceResponsesReceived;
        this.serviceUnknownRequests = serviceUnknownRequests;
        this.serviceDuplicates = serviceDuplicates;
        this.serviceStaleRequests = serviceStaleRequests;
        this.serviceUnmatchedResponses = serviceUnmatchedResponses;
        this.serviceTimedOut = serviceTimedOut;
        this.serviceHandlerExceptions = serviceHandlerExceptions;
        this.serviceSendFailures = serviceSendFailures;
        this.serviceMalformedFrames = serviceMalformedFrames;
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
    public int getPendingServiceRequests() { return pendingServiceRequests; }
    public long getServiceRequestsReceived() { return serviceRequestsReceived; }
    public long getServiceResponsesReceived() { return serviceResponsesReceived; }
    public long getServiceUnknownRequests() { return serviceUnknownRequests; }
    public long getServiceDuplicates() { return serviceDuplicates; }
    public long getServiceStaleRequests() { return serviceStaleRequests; }
    public long getServiceUnmatchedResponses() { return serviceUnmatchedResponses; }
    public long getServiceTimedOut() { return serviceTimedOut; }
    public long getServiceHandlerExceptions() { return serviceHandlerExceptions; }
    public long getServiceSendFailures() { return serviceSendFailures; }
    public long getServiceMalformedFrames() { return serviceMalformedFrames; }
}
