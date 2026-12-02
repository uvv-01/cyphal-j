package io.github.cyphalj.transport.can;

import java.util.Arrays;

/** Immutable response matched to a local service call. */
public final class ServiceResponse {
    private final int serverNodeId, serviceId, priority, transferId;
    private final long receiveTimestampNanos;
    private final byte[] payload;

    ServiceResponse(int serverNodeId, int serviceId, int priority, int transferId,
                    long receiveTimestampNanos, byte[] payload) {
        this.serverNodeId = serverNodeId;
        this.serviceId = serviceId;
        this.priority = priority;
        this.transferId = transferId;
        this.receiveTimestampNanos = receiveTimestampNanos;
        this.payload = Arrays.copyOf(payload, payload.length);
    }
    public int getServerNodeId() { return serverNodeId; }
    public int getServiceId() { return serviceId; }
    public int getPriority() { return priority; }
    public int getTransferId() { return transferId; }
    public long getReceiveTimestampNanos() { return receiveTimestampNanos; }
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}
