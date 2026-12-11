package io.github.cyphalj.transport.can;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic, synchronous in-memory CAN bus used for tests and desktop
 * simulation. It models frame delivery and bounded receive queues, not
 * arbitration, bit timing, ACK/error frames, retransmission or electrical faults.
 */
public final class InMemoryCanBus {
    private final List<InMemoryCanDriver> drivers = new ArrayList<InMemoryCanDriver>();

    /**
     * Creates a closed {@link InMemoryCanDriver} endpoint bound to this bus.
     * Call {@link InMemoryCanDriver#open()} before transmitting or polling frames.
     *
     * @param capabilities immutable frame/identifier capabilities for this driver (non-null)
     * @param receiveQueueCapacity positive receive queue capacity within {@code capabilities} bounds
     * @param loopback {@code true} to deliver frames sent by this driver back into its own receive queue
     * @return new closed driver attached to this bus
     * @throws IllegalArgumentException if {@code capabilities} is null or capacity is out of bounds
     */
    public synchronized InMemoryCanDriver createDriver(CanDriverCapabilities capabilities,
                                                        int receiveQueueCapacity,
                                                        boolean loopback) {
        if (capabilities == null) throw new IllegalArgumentException("capabilities must not be null");
        if (receiveQueueCapacity < 1
                || receiveQueueCapacity > capabilities.getMaximumReceiveQueueCapacity()) {
            throw new IllegalArgumentException("receiveQueueCapacity is outside driver capability bounds");
        }
        return new InMemoryCanDriver(this, capabilities, receiveQueueCapacity, loopback);
    }

    synchronized void register(InMemoryCanDriver driver) {
        if (!drivers.contains(driver)) drivers.add(driver);
    }

    synchronized void unregister(InMemoryCanDriver driver) {
        drivers.remove(driver);
        driver.clearQueue();
    }

    synchronized void transmit(InMemoryCanDriver sender, CanFrame frame) {
        for (InMemoryCanDriver receiver : drivers) {
            if (!receiver.isOpen()) continue;
            if (receiver == sender && !sender.isLoopbackEnabled()) continue;
            receiver.accept(frame);
        }
    }
}
