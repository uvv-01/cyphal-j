package io.github.cyphalj.transport.can;

import java.util.Arrays;

/** Immutable, already-serialized service request delivered to a registered handler. */
public final class ServiceRequest {
    private final int clientNodeId, serviceId, priority, transferId;
    private final long receiveTimestampNanos;
    private final byte[] payload;

    ServiceRequest(int clientNodeId, int serviceId, int priority, int transferId,
                   long receiveTimestampNanos, byte[] payload) {
        this.clientNodeId = clientNodeId;
        this.serviceId = serviceId;
        this.priority = priority;
        this.transferId = transferId;
        this.receiveTimestampNanos = receiveTimestampNanos;
        this.payload = Arrays.copyOf(payload, payload.length);
    }
    public int getClientNodeId() { return clientNodeId; }
    public int getServiceId() { return serviceId; }
    public int getPriority() { return priority; }
    public int getTransferId() { return transferId; }
    public long getReceiveTimestampNanos() { return receiveTimestampNanos; }
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}
