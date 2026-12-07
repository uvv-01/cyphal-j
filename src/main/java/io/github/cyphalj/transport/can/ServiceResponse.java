package io.github.cyphalj.transport.can;

import java.util.Arrays;

/**
 * Immutable Cyphal service response matched to an outgoing {@link ServiceCall}.
 */
public final class ServiceResponse {
    private final int serverNodeId, serviceId, priority, transferId;
    private final long receptionTimestampNanos;
    private final byte[] payload;

    ServiceResponse(int serverNodeId, int serviceId, int priority, int transferId,
                    long receptionTimestampNanos, byte[] payload) {
        this.serverNodeId = serverNodeId;
        this.serviceId = serviceId;
        this.priority = priority;
        this.transferId = transferId;
        this.receptionTimestampNanos = receptionTimestampNanos;
        this.payload = Arrays.copyOf(payload, payload.length);
    }

    /** @return responding server node-ID in {@code [0, 127]} */
    public int getServerNodeId() { return serverNodeId; }
    /** @return responded Cyphal service-ID in {@code [0, 511]} */
    public int getServiceId() { return serviceId; }
    /** @return Cyphal transfer priority in {@code [0, 7]} */
    public int getPriority() { return priority; }
    /** @return modulo-32 Cyphal Transfer-ID echoed from the request */
    public int getTransferId() { return transferId; }

    /**
     * Returns the node clock timestamp in nanoseconds when the first frame of this response was received.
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

    /** @return defensive copy of the reassembled response payload bytes (may include CAN FD trailing zero padding) */
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}
