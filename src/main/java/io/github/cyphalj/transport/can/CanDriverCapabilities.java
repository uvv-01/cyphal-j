package io.github.cyphalj.transport.can;

/**
 * Immutable feature declaration for a {@link CanDriver}.
 */
public final class CanDriverCapabilities {
    private final boolean extendedIdentifiers;
    private final boolean classicCan;
    private final boolean canFd;
    private final int maximumReceiveQueueCapacity;

    /**
     * Constructs immutable CAN driver capabilities.
     *
     * @param extendedIdentifiers {@code true} if 29-bit extended identifiers are supported
     * @param classicCan {@code true} if Classic CAN (up to 8-byte payload) frames are supported
     * @param canFd {@code true} if CAN FD (up to 64-byte payload) frames are supported
     * @param maximumReceiveQueueCapacity positive receive queue capacity limit (&gt;= 1)
     * @throws IllegalArgumentException if neither Classic CAN nor CAN FD is enabled, or queue capacity &lt; 1
     */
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

    /**
     * Creates capabilities supporting extended 29-bit IDs and Classic CAN only.
     *
     * @param queueCapacity positive maximum receive queue capacity (&gt;= 1)
     * @return Classic CAN capabilities
     */
    public static CanDriverCapabilities classicCan(int queueCapacity) {
        return new CanDriverCapabilities(true, true, false, queueCapacity);
    }

    /**
     * Creates capabilities supporting extended 29-bit IDs with both Classic CAN and CAN FD.
     *
     * @param queueCapacity positive maximum receive queue capacity (&gt;= 1)
     * @return Classic CAN + CAN FD capabilities
     */
    public static CanDriverCapabilities classicAndFd(int queueCapacity) {
        return new CanDriverCapabilities(true, true, true, queueCapacity);
    }

    /** @return {@code true} if 29-bit extended CAN identifiers are supported */
    public boolean supportsExtendedIdentifiers() { return extendedIdentifiers; }
    /** @return {@code true} if Classic CAN format is supported */
    public boolean supportsClassicCan() { return classicCan; }
    /** @return {@code true} if CAN FD format is supported */
    public boolean supportsCanFd() { return canFd; }
    /** @return configured maximum receive queue capacity in frames */
    public int getMaximumReceiveQueueCapacity() { return maximumReceiveQueueCapacity; }

    /**
     * Returns whether {@code frame} is compatible with these capabilities.
     *
     * @param frame candidate frame (nullable; returns {@code false} if null)
     * @return {@code true} if non-null and supported in identifier width and frame format
     */
    public boolean supports(CanFrame frame) {
        if (frame == null) return false;
        if (frame.hasExtendedIdentifier() && !extendedIdentifiers) return false;
        if (frame.getFormat() == CanFrame.Format.CLASSIC && !classicCan) return false;
        if (frame.getFormat() == CanFrame.Format.FD && !canFd) return false;
        return true;
    }
}
