package io.github.cyphalj.transport.can;

public final class CyphalCanId {
    public enum Kind { MESSAGE, SERVICE }
    public enum ServiceRole { REQUEST, RESPONSE }

    private static final int MAX_CAN_ID = 0x1FFFFFFF;
    private static final int PRIORITY_SHIFT = 26;
    private static final int SERVICE_NOT_MESSAGE = 1 << 25;
    private static final int ANONYMOUS = 1 << 24;
    private static final int MESSAGE_TX_RESERVED_ONES = (1 << 22) | (1 << 21);

    private final Kind kind;
    private final int priority;
    private final int subjectId;
    private final int serviceId;
    private final int sourceNodeIdOrPseudoId;
    private final int destinationNodeId;
    private final boolean anonymous;
    private final ServiceRole serviceRole;

    private CyphalCanId(Kind kind, int priority, int subjectId, int serviceId,
                        int sourceNodeIdOrPseudoId, int destinationNodeId,
                        boolean anonymous, ServiceRole serviceRole) {
        this.kind = kind;
        this.priority = priority;
        this.subjectId = subjectId;
        this.serviceId = serviceId;
        this.sourceNodeIdOrPseudoId = sourceNodeIdOrPseudoId;
        this.destinationNodeId = destinationNodeId;
        this.anonymous = anonymous;
        this.serviceRole = serviceRole;
    }

    public static CyphalCanId message(int priority, int subjectId, int sourceNodeId) {
        return message(priority, subjectId, sourceNodeId, false);
    }

    public static CyphalCanId message(int priority, int subjectId,
                                      int sourceNodeIdOrPseudoId, boolean anonymous) {
        requireRange("priority", priority, 0, 7);
        requireRange("subjectId", subjectId, 0, 8191);
        requireRange("sourceNodeIdOrPseudoId", sourceNodeIdOrPseudoId, 0, 127);
        return new CyphalCanId(Kind.MESSAGE, priority, subjectId, -1,
                sourceNodeIdOrPseudoId, -1, anonymous, null);
    }

    public static CyphalCanId service(int priority, int serviceId,
                                      int destinationNodeId, int sourceNodeId,
                                      ServiceRole role) {
        requireRange("priority", priority, 0, 7);
        requireRange("serviceId", serviceId, 0, 511);
        requireRange("destinationNodeId", destinationNodeId, 0, 127);
        requireRange("sourceNodeId", sourceNodeId, 0, 127);
        if (role == null) throw new IllegalArgumentException("service role must not be null");
        return new CyphalCanId(Kind.SERVICE, priority, -1, serviceId,
                sourceNodeId, destinationNodeId, false, role);
    }

    public int toCanIdentifier() {
        int value = priority << PRIORITY_SHIFT;
        if (kind == Kind.MESSAGE) {
            if (anonymous) value |= ANONYMOUS;
            value |= MESSAGE_TX_RESERVED_ONES;
            value |= subjectId << 8;
            value |= sourceNodeIdOrPseudoId;
        } else {
            value |= SERVICE_NOT_MESSAGE;
            if (serviceRole == ServiceRole.REQUEST) value |= 1 << 24;
            value |= serviceId << 14;
            value |= destinationNodeId << 7;
            value |= sourceNodeIdOrPseudoId;
        }
        return value;
    }

    public static CyphalCanId fromCanIdentifier(int identifier) {
        if (identifier < 0 || identifier > MAX_CAN_ID)
            throw new IllegalArgumentException("CAN identifier must be an unsigned 29-bit value");
        int priority = (identifier >>> PRIORITY_SHIFT) & 0x7;
        boolean service = (identifier & SERVICE_NOT_MESSAGE) != 0;
        if (!service) {
            if ((identifier & (1 << 23)) != 0)
                throw new IllegalArgumentException("message CAN ID reserved bit 23 must be zero");
            if ((identifier & (1 << 7)) != 0)
                throw new IllegalArgumentException("message CAN ID reserved bit 7 must be zero");
            // Message bits 22 and 21 are transmit-one/receive-ignore fields.
            boolean anonymous = (identifier & ANONYMOUS) != 0;
            return message(priority, (identifier >>> 8) & 0x1FFF,
                    identifier & 0x7F, anonymous);
        }
        if ((identifier & (1 << 23)) != 0)
            throw new IllegalArgumentException("service CAN ID reserved bit 23 must be zero");
        ServiceRole role = (identifier & ANONYMOUS) != 0
                ? ServiceRole.REQUEST : ServiceRole.RESPONSE;
        return service(priority, (identifier >>> 14) & 0x1FF,
                (identifier >>> 7) & 0x7F, identifier & 0x7F, role);
    }

    public static CyphalCanId fromFrame(CanFrame frame) {
        if (frame == null) throw new IllegalArgumentException("frame must not be null");
        if (!frame.hasExtendedIdentifier())
            throw new IllegalArgumentException("Cyphal/CAN requires an extended 29-bit CAN identifier");
        return fromCanIdentifier(frame.getIdentifier());
    }

    private static void requireRange(String name, int value, int minimum, int maximum) {
        if (value < minimum || value > maximum)
            throw new IllegalArgumentException(name + " must be in [" + minimum + ", " + maximum + "]");
    }

    public Kind getKind() { return kind; }
    public int getPriority() { return priority; }
    public int getSubjectId() { return subjectId; }
    public int getServiceId() { return serviceId; }
    public int getSourceNodeIdOrPseudoId() { return sourceNodeIdOrPseudoId; }
    public int getDestinationNodeId() { return destinationNodeId; }
    public boolean isAnonymous() { return kind == Kind.MESSAGE && anonymous; }
    public ServiceRole getServiceRole() { return serviceRole; }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof CyphalCanId
                && toCanIdentifier() == ((CyphalCanId) other).toCanIdentifier());
    }

    @Override
    public int hashCode() { return toCanIdentifier(); }

    @Override
    public String toString() {
        return "CyphalCanId{kind=" + kind + ", priority=" + priority
                + ", identifier=0x" + Integer.toHexString(toCanIdentifier()) + '}';
    }
}
