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

    /** @return Transfer-ID used ({@code 0} for anonymous messages; allocated modulo-32 ID for assigned nodes) */
    public int getTransferId() { return transferId; }
    /** @return total frames encoded for the transfer */
    public int getFrameCount() { return frameCount; }
    /** @return number of frames accepted by the local {@link CanDriver} before returning or failing */
    public int getAcceptedFrameCount() { return acceptedFrameCount; }
    /**
     * Returns whether every encoded frame was accepted by the local driver.
     * Note: local acceptance does not prove remote bus delivery or subscriber reception.
     *
     * @return {@code true} when all frames were accepted without driver error
     */
    public boolean isFullyAcceptedByDriver() { return failure == null; }
    /**
     * Returns the first local {@link CanSendResult} failure encountered, or {@code null} on full acceptance.
     *
     * @return first non-{@link CanSendResult#SENT} driver result, or {@code null}
     */
    public CanSendResult getFailure() { return failure; }
}