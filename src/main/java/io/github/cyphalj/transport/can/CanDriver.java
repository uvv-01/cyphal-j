package io.github.cyphalj.transport.can;

import java.util.Optional;

/**
 * Transport-neutral, non-blocking CAN frame I/O contract.
 *
 * <p>Implementations own physical or simulated bus resources and must document their
 * threading and receive-overflow behavior. Cyphal protocol semantics (CAN-ID construction,
 * transfer framing, CRC, and Transfer-ID state) belong in {@link CyphalMessageNode} and
 * {@link CanTransferCodec}, not in implementations of this interface.</p>
 */
public interface CanDriver extends AutoCloseable {
    /**
     * Opens the underlying CAN driver and enables frame transmission and reception.
     */
    void open();

    /**
     * Closes the underlying CAN driver idempotently and releases any owned bus resources.
     */
    @Override
    void close();

    /**
     * Returns whether this driver is currently open for I/O.
     *
     * @return {@code true} if open
     */
    boolean isOpen();

    /**
     * Attempts to enqueue or transmit one frame without blocking for bus arbitration or queue capacity.
     *
     * @param frame validated frame to send (non-null)
     * @return {@link CanSendResult#SENT}, {@link CanSendResult#DRIVER_CLOSED}, or {@link CanSendResult#UNSUPPORTED_FRAME}
     */
    CanSendResult send(CanFrame frame);

    /**
     * Returns the next received frame without blocking, or {@link Optional#empty()} when none is queued.
     *
     * @return next queued inbound frame, if present
     */
    Optional<CanFrame> poll();

    /**
     * Returns immutable capabilities declared by this driver.
     *
     * @return static driver capabilities
     */
    CanDriverCapabilities getCapabilities();
}
