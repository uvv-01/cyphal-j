package io.github.cyphalj.bench;

import io.github.cyphalj.transport.can.CanDriver;
import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanSendResult;
import java.util.Optional;

/**
 * Benchmark-only deterministic {@link CanDriver} serving a pre-built ring of valid frames
 * without synchronization or bus-enqueue overhead during {@link #poll()} measurements.
 */
final class PreloadedCanDriver implements CanDriver {
    private final CanDriverCapabilities capabilities;
    private final CanFrame[] frames;
    private volatile boolean open;
    private int cursor;
    private int remaining;

    PreloadedCanDriver(CanDriverCapabilities capabilities, CanFrame[] frames) {
        this.capabilities = capabilities;
        this.frames = frames;
    }

    void arm(int count) {
        this.remaining = count;
    }

    @Override
    public void open() {
        open = true;
    }

    @Override
    public void close() {
        open = false;
        remaining = 0;
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public CanSendResult send(CanFrame frame) {
        if (frame == null) {
            throw new IllegalArgumentException("frame must not be null");
        }
        return open ? CanSendResult.SENT : CanSendResult.DRIVER_CLOSED;
    }

    @Override
    public Optional<CanFrame> poll() {
        if (!open || remaining <= 0) {
            return Optional.empty();
        }
        remaining--;
        CanFrame next = frames[cursor];
        cursor = (cursor + 1) % frames.length;
        return Optional.of(next);
    }

    @Override
    public CanDriverCapabilities getCapabilities() {
        return capabilities;
    }
}
