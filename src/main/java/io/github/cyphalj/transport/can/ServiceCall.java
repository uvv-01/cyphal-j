package io.github.cyphalj.transport.can;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * Handle representing one submitted Cyphal service request and its eventual response.
 *
 * <p><strong>Caller-driven polling requirement:</strong> {@link CyphalMessageNode} has no
 * background thread. Calling {@code getResponse().get()} before {@link CyphalMessageNode#poll()}
 * or {@link CyphalMessageNode#pollAvailable()} is invoked (from a loop on another thread or before
 * awaiting) will block until timeout or completion. Prefer polling {@link Future#isDone()} in a
 * polling loop on single-threaded applications:</p>
 *
 * <pre>{@code
 * ServiceCall call = node.callService(serverNodeId, 42, 3, requestBytes, timeoutNanos);
 * if (call.isFullyAcceptedByDriver()) {
 *     while (!call.getResponse().isDone()) {
 *         node.pollAvailable();
 *     }
 *     ServiceResponse response = call.getResponse().get();
 * }
 * }</pre>
 */
public final class ServiceCall {
    /** Local submission status reported synchronously by {@link CyphalMessageNode#callService}. */
    public enum Status {
        /** All request frames were accepted by the local {@link CanDriver}. */
        ACCEPTED,
        /** The underlying {@link CanDriver} returned {@link CanSendResult#DRIVER_CLOSED}. */
        DRIVER_CLOSED,
        /** The underlying {@link CanDriver} rejected a frame as {@link CanSendResult#UNSUPPORTED_FRAME}. */
        UNSUPPORTED_FRAME,
        /** Pending client call capacity ({@code maximumPendingServiceRequests}) or TX session capacity was exhausted. */
        CAPACITY_EXHAUSTED,
        /** All 32 Transfer-IDs for the target {@code (serverNodeId, serviceId)} currently have pending calls. */
        TRANSFER_ID_IN_USE
    }

    private final int transferId, frameCount, acceptedFrameCount;
    private final Status status;
    private final CompletableFuture<ServiceResponse> response;
    private final Cancellation cancellation;
    private final Future<ServiceResponse> responseView;

    ServiceCall(int transferId, int frameCount, int acceptedFrameCount, Status status,
                CompletableFuture<ServiceResponse> response, Cancellation cancellation) {
        this.transferId = transferId; this.frameCount = frameCount;
        this.acceptedFrameCount = acceptedFrameCount; this.status = status;
        this.response = response; this.cancellation = cancellation;
        this.responseView = new Future<ServiceResponse>() {
            @Override public boolean cancel(boolean mayInterruptIfRunning) { return false; }
            @Override public boolean isCancelled() { return response.isCancelled(); }
            @Override public boolean isDone() { return response.isDone(); }
            @Override public ServiceResponse get() throws InterruptedException, ExecutionException { return response.get(); }
            @Override public ServiceResponse get(long timeout, TimeUnit unit)
                    throws InterruptedException, ExecutionException, TimeoutException {
                return response.get(timeout, unit);
            }
        };
    }

    /** @return allocated modulo-32 Transfer-ID of the submitted request */
    public int getTransferId() { return transferId; }
    /** @return total encoded CAN frames for this request ({@code 0} if not submitted) */
    public int getFrameCount() { return frameCount; }
    /** @return count of request frames accepted by the local {@link CanDriver} */
    public int getAcceptedFrameCount() { return acceptedFrameCount; }
    /** @return local driver submission status */
    public Status getStatus() { return status; }
    /** @return {@code true} only when {@link #getStatus()} equals {@link Status#ACCEPTED} */
    public boolean isFullyAcceptedByDriver() { return status == Status.ACCEPTED; }

    /**
     * Returns a read-only {@link Future} view that completes on the polling thread when a matching
     * response arrives, completes exceptionally with {@link TimeoutException} when timed out inside
     * {@link CyphalMessageNode#poll()}, or fails with {@link IllegalStateException} if the node closes.
     *
     * <p>{@link Future#cancel(boolean)} on this view always returns {@code false}; call {@link #cancel()}
     * instead to cancel local waiting and release pending call capacity.</p>
     *
     * @return read-only future view of the eventual service response
     */
    public Future<ServiceResponse> getResponse() { return responseView; }

    /**
     * Cancels local waiting for this pending request and releases its pending slot atomically.
     * Does not retract frames already submitted to the CAN driver.
     *
     * @return {@code true} if the call was still pending and was cancelled by this invocation
     */
    public boolean cancel() { return cancellation.runAndReport(response); }

    interface Cancellation extends Runnable { boolean runAndReport(CompletableFuture<ServiceResponse> future); }
}
