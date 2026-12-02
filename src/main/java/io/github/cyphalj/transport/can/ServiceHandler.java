package io.github.cyphalj.transport.can;

/** Synchronous service handler; it is invoked on the node's polling thread. */
public interface ServiceHandler {
    /** Returns an already-serialized response. Throwing suppresses the response. */
    byte[] handle(ServiceRequest request) throws Exception;
}
