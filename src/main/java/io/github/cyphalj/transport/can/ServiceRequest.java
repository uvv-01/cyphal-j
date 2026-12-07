package io.github.cyphalj.transport.can;

import java.util.Arrays;

/**
 * Immutable, already-serialized Cyphal service request delivered to a registered {@link ServiceHandler}.
 */
public final class ServiceRequest {
    private final int clientNodeId, serviceId, priority, transferId;
    private final long receptionTimestampNanos;
    private final byte[] payload;

    ServiceRequest(int clientNodeId, int serviceId, int priority, int transferId,
                   long receptionTimestampNanos, byte[] payload) {
        this.clientNodeId = clientNodeId;
        this.serviceId = serviceId;
        this.priority = priority;
        this.transferId = transferId;
        this.receptionTimestampNanos = receptionTimestampNanos;
        this.payload = Arrays.copyOf(payload, payload.length);
    }

    /** @return source client node-ID in {@code [0, 127]} */
    public int getClientNodeId() { return clientNodeId; }
    /** @return requested Cyphal service-ID in {@code [0, 511]} */
    public int getServiceId() { return serviceId; }
    /** @return Cyphal nominal transfer priority in {@code [0, 7]} */
    public int getPriority() { return priority; }
    /** @return modulo-32 Cyphal Transfer-ID of the request */
    public int getTransferId() { return transferId; }

    /**
     * Returns the node clock timestamp in nanoseconds when the first frame of this request was received.
     *
     * @return reception timestamp in nanoseconds from the node's monotonic clock
     */
    public long getReceptionTimestampNanos() { return receptionTimestampNanos; }

    /**
     * Legacy alias for {@link #getReceptionTimestampNanos()}.
     *
     * @return reception timestamp in nanoseconds from the node's monotonic clock
     * @deprecated Use {@link #getReceptionTimestampNanos()} for consistency with {@link CyphalMessage}.
     */
    @Deprecated
    public long getReceiveTimestampNanos() { return receptionTimestampNanos; }

    /** @return defensive copy of the reassembled request payload bytes (may include CAN FD trailing zero padding) */
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}
