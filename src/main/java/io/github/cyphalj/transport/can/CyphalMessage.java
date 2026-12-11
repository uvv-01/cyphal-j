package io.github.cyphalj.transport.can;

import java.util.Arrays;

/**
 * Immutable Cyphal/CAN message transfer delivered after framing, CRC, and session validation.
 */
public final class CyphalMessage {
    private final int subjectId;
    private final int sourceNodeId;
    private final int priority;
    private final int transferId;
    private final long receptionTimestampNanos;
    private final boolean anonymous;
    private final byte[] payload;

    CyphalMessage(int subjectId, int sourceNodeId, int priority, int transferId,
                  long receptionTimestampNanos, boolean anonymous, byte[] payload) {
        this.subjectId = subjectId;
        this.sourceNodeId = sourceNodeId;
        this.priority = priority;
        this.transferId = transferId;
        this.receptionTimestampNanos = receptionTimestampNanos;
        this.anonymous = anonymous;
        this.payload = Arrays.copyOf(payload, payload.length);
    }

    /** @return Cyphal subject-ID in {@code [0, 8191]} */
    public int getSubjectId() { return subjectId; }
    /** @return source node-ID in {@code [0, 127]}, or {@link CyphalMessageNode#ANONYMOUS_NODE_ID} ({@code -1}) if anonymous */
    public int getSourceNodeId() { return sourceNodeId; }
    /** @return Cyphal transfer priority in {@code [0, 7]} */
    public int getPriority() { return priority; }
    /** @return modulo-32 Cyphal Transfer-ID */
    public int getTransferId() { return transferId; }
    /** @return node clock timestamp in nanoseconds when the first frame of this transfer was received */
    public long getReceptionTimestampNanos() { return receptionTimestampNanos; }
    /** @return {@code true} if the message originated from an anonymous endpoint */
    public boolean isAnonymous() { return anonymous; }
    /** @return defensive copy of the reassembled message payload bytes (may include CAN FD trailing zero padding) */
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}
