package io.github.cyphalj.transport.can;

import java.util.Optional;

/**
 * Transport-neutral, non-blocking CAN frame I/O contract.
 *
 * Implementations must document their threading and receive-overflow behavior.
 * Cyphal protocol semantics (CAN-ID construction, transfer framing, CRC and
 * Transfer-ID state) do not belong in this interface or its adapters.
 */
public interface CanDriver extends AutoCloseable {
    void open();
    @Override void close();
    boolean isOpen();

    /** Attempts to enqueue/transmit one frame without waiting for bus capacity. */
    CanSendResult send(CanFrame frame);

    /** Returns the next received frame, or Optional.empty() when no frame is queued. */
    Optional<CanFrame> poll();

    CanDriverCapabilities getCapabilities();
}
