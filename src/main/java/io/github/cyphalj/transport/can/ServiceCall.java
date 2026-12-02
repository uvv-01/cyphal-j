package io.github.cyphalj.transport.can;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;

/** Result of submitting a service request to the local CAN driver. */
public final class ServiceCall {
    public enum Status { ACCEPTED, DRIVER_CLOSED, UNSUPPORTED_FRAME, CAPACITY_EXHAUSTED, TRANSFER_ID_IN_USE }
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
                    throws InterruptedException, ExecutionException, java.util.concurrent.TimeoutException {
                return response.get(timeout, unit);
            }
        };
    }
    public int getTransferId() { return transferId; }
    public int getFrameCount() { return frameCount; }
    public int getAcceptedFrameCount() { return acceptedFrameCount; }
    public Status getStatus() { return status; }
    public boolean isFullyAcceptedByDriver() { return status == Status.ACCEPTED; }
    /** Completes on the polling thread when a matching response is received; use {@link #cancel()} to retire pending state. */
    public Future<ServiceResponse> getResponse() { return responseView; }
    /** Cancels local waiting only; it cannot retract frames already sent. */
    public boolean cancel() { return cancellation.runAndReport(response); }

    interface Cancellation extends Runnable { boolean runAndReport(CompletableFuture<ServiceResponse> future); }
}
