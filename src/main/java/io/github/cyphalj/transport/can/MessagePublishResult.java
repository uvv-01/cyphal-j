package io.github.cyphalj.transport.can;

/** Outcome of submitting one message transfer to the local CAN driver. */
public final class MessagePublishResult {
    private final int transferId;
    private final int frameCount;
    private final int acceptedFrameCount;
    private final CanSendResult failure;

    MessagePublishResult(int transferId, int frameCount, int acceptedFrameCount,
                         CanSendResult failure) {
        this.transferId = transferId;
        this.frameCount = frameCount;
        this.acceptedFrameCount = acceptedFrameCount;
        this.failure = failure;
    }

    public int getTransferId() { return transferId; }
    public int getFrameCount() { return frameCount; }
    public int getAcceptedFrameCount() { return acceptedFrameCount; }
    /** True means every frame was accepted by the local driver; it does not mean remote delivery. */
    public boolean isFullyAcceptedByDriver() { return failure == null; }
    /** Null only when all frames were accepted by the local driver. */
    public CanSendResult getFailure() { return failure; }
}