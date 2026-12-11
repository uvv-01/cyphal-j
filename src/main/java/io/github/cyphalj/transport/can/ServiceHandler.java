package io.github.cyphalj.transport.can;

/**
 * Synchronous callback handling incoming Cyphal service requests on the node's polling thread.
 */
public interface ServiceHandler {
    /**
     * Processes one validated service request and returns serialized response payload bytes.
     * Throwing an exception, returning {@code null}, or returning a payload exceeding configured limits
     * suppresses the wire response and increments statistics.
     *
     * @param request decoded incoming request metadata and payload
     * @return already-serialized response payload bytes (non-null)
     * @throws Exception if handling fails and no response should be sent
     */
    byte[] handle(ServiceRequest request) throws Exception;
}
