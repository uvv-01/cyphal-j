package io.github.cyphalj.transport.can;

/** Immutable feature declaration for a CAN frame driver. */
public final class CanDriverCapabilities {
    private final boolean extendedIdentifiers;
    private final boolean classicCan;
    private final boolean canFd;
    private final int maximumReceiveQueueCapacity;

    public CanDriverCapabilities(boolean extendedIdentifiers, boolean classicCan,
                                 boolean canFd, int maximumReceiveQueueCapacity) {
        if (!classicCan && !canFd) {
            throw new IllegalArgumentException("at least one CAN frame format must be supported");
        }
        if (maximumReceiveQueueCapacity < 1) {
            throw new IllegalArgumentException("maximumReceiveQueueCapacity must be positive");
        }
        this.extendedIdentifiers = extendedIdentifiers;
        this.classicCan = classicCan;
        this.canFd = canFd;
        this.maximumReceiveQueueCapacity = maximumReceiveQueueCapacity;
    }

    public static CanDriverCapabilities classicCan(int queueCapacity) {
        return new CanDriverCapabilities(true, true, false, queueCapacity);
    }

    public static CanDriverCapabilities classicAndFd(int queueCapacity) {
        return new CanDriverCapabilities(true, true, true, queueCapacity);
    }

    public boolean supportsExtendedIdentifiers() { return extendedIdentifiers; }
    public boolean supportsClassicCan() { return classicCan; }
    public boolean supportsCanFd() { return canFd; }
    public int getMaximumReceiveQueueCapacity() { return maximumReceiveQueueCapacity; }

    public boolean supports(CanFrame frame) {
        if (frame == null) return false;
        if (frame.hasExtendedIdentifier() && !extendedIdentifiers) return false;
        if (frame.getFormat() == CanFrame.Format.CLASSIC && !classicCan) return false;
        if (frame.getFormat() == CanFrame.Format.FD && !canFd) return false;
        return true;
    }
}
