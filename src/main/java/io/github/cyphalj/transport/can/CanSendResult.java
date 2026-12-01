package io.github.cyphalj.transport.can;

/** Result of a non-blocking CAN frame send attempt. */
public enum CanSendResult {
    /** The frame was accepted by the driver/bus abstraction. */
    SENT,
    /** The driver has not been opened or has already been closed. */
    DRIVER_CLOSED,
    /** The frame format or identifier type is not supported by this driver. */
    UNSUPPORTED_FRAME
}
