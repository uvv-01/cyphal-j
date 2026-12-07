package io.github.cyphalj.transport.can;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Queue;

/**
 * Synchronous in-memory driver. Queue overflow uses DROP_NEWEST: the bus send
 * succeeds, while the affected receiver drops the arriving frame and increments
 * its drop counter. All state transitions and queue operations are serialized
 * by the owning bus monitor.
 */
public final class InMemoryCanDriver implements CanDriver {
    private final InMemoryCanBus bus;
    private final CanDriverCapabilities capabilities;
    private final int receiveQueueCapacity;
    private final boolean loopback;
    private final Queue<CanFrame> receiveQueue = new ArrayDeque<CanFrame>();
    private boolean open;
    private long droppedFrameCount;
    private long rejectedFrameCount;

    InMemoryCanDriver(InMemoryCanBus bus, CanDriverCapabilities capabilities,
                      int receiveQueueCapacity, boolean loopback) {
        this.bus = bus;
        this.capabilities = capabilities;
        this.receiveQueueCapacity = receiveQueueCapacity;
        this.loopback = loopback;
    }

    @Override
    public void open() {
        synchronized (bus) {
            if (!open) {
                open = true;
                bus.register(this);
            }
        }
    }

    @Override
    public void close() {
        synchronized (bus) {
            if (open) {
                open = false;
                bus.unregister(this);
            }
        }
    }

    @Override
    public boolean isOpen() {
        synchronized (bus) { return open; }
    }

    @Override
    public CanSendResult send(CanFrame frame) {
        if (frame == null) throw new IllegalArgumentException("frame must not be null");
        synchronized (bus) {
            if (!open) return CanSendResult.DRIVER_CLOSED;
            if (!capabilities.supports(frame)) return CanSendResult.UNSUPPORTED_FRAME;
            bus.transmit(this, frame);
            return CanSendResult.SENT;
        }
    }

    @Override
    public Optional<CanFrame> poll() {
        synchronized (bus) {
            return Optional.ofNullable(receiveQueue.poll());
        }
    }

    @Override
    public CanDriverCapabilities getCapabilities() { return capabilities; }

    /** @return number of inbound frames dropped because the receive queue was full */
    public long getDroppedFrameCount() {
        synchronized (bus) { return droppedFrameCount; }
    }

    /** @return number of inbound frames rejected because they violated declared driver capabilities */
    public long getRejectedFrameCount() {
        synchronized (bus) { return rejectedFrameCount; }
    }

    boolean isLoopbackEnabled() { return loopback; }

    void accept(CanFrame frame) {
        if (!capabilities.supports(frame)) {
            rejectedFrameCount++;
        } else if (receiveQueue.size() >= receiveQueueCapacity) {
            droppedFrameCount++;
        } else {
            receiveQueue.add(frame);
        }
    }

    void clearQueue() { receiveQueue.clear(); }
}
