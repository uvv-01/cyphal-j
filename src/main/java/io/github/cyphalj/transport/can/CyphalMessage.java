package io.github.cyphalj.transport.can;

import java.util.Arrays;

/** Immutable message transfer delivered after complete Cyphal/CAN validation. */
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

    public int getSubjectId() { return subjectId; }
    public int getSourceNodeId() { return sourceNodeId; }
    public int getPriority() { return priority; }
    public int getTransferId() { return transferId; }
    public long getReceptionTimestampNanos() { return receptionTimestampNanos; }
    public boolean isAnonymous() { return anonymous; }
    public byte[] getPayload() { return Arrays.copyOf(payload, payload.length); }
}