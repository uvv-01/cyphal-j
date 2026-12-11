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

    /** @return total CAN frames polled from the driver */
    public long getReceivedFrames() { return receivedFrames; }
    /** @return total validated message transfers delivered to subject listeners */
    public long getDispatchedTransfers() { return dispatchedTransfers; }
    /** @return frames dropped due to malformed Cyphal identifiers, tail bytes, or CRC mismatch */
    public long getMalformedFrames() { return malformedFrames; }
    /** @return message transfers suppressed as duplicate Transfer-IDs within timeout */
    public long getDuplicateTransfers() { return duplicateTransfers; }
    /** @return message transfers suppressed as stale behind the active session Transfer-ID */
    public long getStaleTransfers() { return staleTransfers; }
    /** @return completed message transfers held temporarily behind an earlier in-flight transfer */
    public long getReorderedTransfers() { return reorderedTransfers; }
    /** @return incomplete message or service assemblies expired by {@code incompleteTransferTimeoutNanos} */
    public long getTimedOutTransfers() { return timedOutTransfers; }
    /** @return receive sessions or assemblies evicted due to capacity limits */
    public long getEvictedReceiveStates() { return evictedReceiveStates; }
    /** @return incoming transfers or service responses dropped due to frame/payload/capacity bounds */
    public long getResourceLimitDrops() { return resourceLimitDrops; }
    /** @return {@link RuntimeException}s caught and isolated from subscriber callbacks */
    public long getCallbackExceptions() { return callbackExceptions; }
    /** @return frames validly formatted for Cyphal but ignored (unsubscribed subjects or non-local service traffic) */
    public long getIgnoredFrames() { return ignoredFrames; }
    /** @return current count of active tracked message receive sessions */
    public int getActiveReceiveSessions() { return activeReceiveSessions; }
    /** @return current count of incomplete multi-frame message and service assemblies */
    public int getInFlightTransfers() { return inFlightTransfers; }
    /** @return current count of completed message and service-request transfers held pending reordering */
    public int getBufferedTransfers() { return bufferedTransfers; }
    /** @return current count of pending client service calls awaiting responses */
    public int getPendingServiceRequests() { return pendingServiceRequests; }
    /** @return total validated service requests dispatched to registered handlers */
    public long getServiceRequestsReceived() { return serviceRequestsReceived; }
    /** @return total validated service responses matched to pending client calls */
    public long getServiceResponsesReceived() { return serviceResponsesReceived; }
    /** @return service requests ignored because no handler was registered for their service-ID */
    public long getServiceUnknownRequests() { return serviceUnknownRequests; }
    /** @return duplicate service requests suppressed on active request sessions */
    public long getServiceDuplicates() { return serviceDuplicates; }
    /** @return stale service requests suppressed or purged */
    public long getServiceStaleRequests() { return serviceStaleRequests; }
    /** @return service responses ignored because no matching pending client call existed */
    public long getServiceUnmatchedResponses() { return serviceUnmatchedResponses; }
    /** @return pending client service calls expired past their configured timeout */
    public long getServiceTimedOut() { return serviceTimedOut; }
    /** @return service request handler failures (thrown exception, null response, or invalid response length) */
    public long getServiceHandlerExceptions() { return serviceHandlerExceptions; }
    /** @return service response frame send failures reported by the {@link CanDriver} */
    public long getServiceSendFailures() { return serviceSendFailures; }
    /** @return malformed service CAN frames dropped prior to completion */
    public long getServiceMalformedFrames() { return serviceMalformedFrames; }
}
