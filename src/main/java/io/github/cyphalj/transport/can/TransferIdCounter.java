package io.github.cyphalj.transport.can;

/**
 * Outgoing Cyphal/CAN transfer-ID counter for one session specifier.
 *
 * <p>Create one instance for each distinct local outgoing session. Cyphal/CAN
 * uses cyclic transfer-ID modulo 32 and requires a new counter to start at zero.
 * This class allocates IDs for message and service-request transfers. A service
 * response must copy the transfer-ID of its corresponding request and must not
 * consume this counter.</p>
 *
 * <p>Counter operations are synchronized so concurrent callers cannot obtain
 * the same counter state before modulo-32 wraparound.</p>
 */
public final class TransferIdCounter {
    public static final int MODULO = 32;
    public static final int MAX_VALUE = MODULO - 1;

    private int nextValue;

    /** Creates a session counter initialized to zero, as required by Cyphal. */
    public TransferIdCounter() { this.nextValue = 0; }

    /** Returns the current transfer-ID and then increments the counter modulo 32. */
    public synchronized int next() {
        int result = nextValue;
        nextValue = (nextValue + 1) % MODULO;
        return result;
    }

    /** Returns the next value without advancing the counter. */
    public synchronized int peek() { return nextValue; }

    /** Returns the forward cyclic distance from b to a, modulo 32. */
    public static int difference(int a, int b) {
        validate(a);
        validate(b);
        return (a - b + MODULO) % MODULO;
    }

    /** Validates and returns a Cyphal/CAN transfer-ID in the range 0..31. */
    public static int validate(int transferId) {
        if (transferId < 0 || transferId > MAX_VALUE) {
            throw new IllegalArgumentException("transfer-ID must be in [0, 31]");
        }
        return transferId;
    }
}
