package io.github.cyphalj.transport.can;

/**
 * Immutable Cyphal/CAN v1.0 29-bit extended CAN identifier encoder and decoder.
 *
 * <p>Implements message and unicast service identifier layouts per Cyphal Specification v1.0 &sect;4.2.1,
 * including priority, subject-ID, service-ID, request/response role, anonymous bit, node-IDs,
 * and transmit-one/receive-ignore/zero reserved bits.</p>
 */
public final class CyphalCanId {
    /** Cyphal CAN identifier frame classification. */
    public enum Kind {
        /** Publish/subscribe message transfer identifier (bit 25 = 0). */
        MESSAGE,
        /** Unicast client/server service transfer identifier (bit 25 = 1). */
        SERVICE
    }

    /** Direction role within a Cyphal/CAN service identifier. */
    public enum ServiceRole {
        /** Client-to-server service request (bit 24 = 1). */
        REQUEST,
        /** Server-to-client service response (bit 24 = 0). */
        RESPONSE
    }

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

    /**
     * Builds a node-addressed Cyphal/CAN message identifier.
     *
     * @param priority Cyphal transfer priority in {@code [0, 7]} ({@code 0} highest)
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param sourceNodeId originating source node-ID in {@code [0, 127]}
     * @return encoded message CAN identifier descriptor
     * @throws IllegalArgumentException if any field is out of range
     */
    public static CyphalCanId message(int priority, int subjectId, int sourceNodeId) {
        return message(priority, subjectId, sourceNodeId, false);
    }

    /**
     * Builds a Cyphal/CAN message identifier, optionally marked anonymous.
     *
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param sourceNodeIdOrPseudoId 7-bit source node-ID or anonymous pseudo-ID in {@code [0, 127]}
     * @param anonymous {@code true} for anonymous message publication
     * @return encoded message CAN identifier descriptor
     * @throws IllegalArgumentException if any field is out of range
     */
    public static CyphalCanId message(int priority, int subjectId,
                                      int sourceNodeIdOrPseudoId, boolean anonymous) {
        requireRange("priority", priority, 0, 7);
        requireRange("subjectId", subjectId, 0, 8191);
        requireRange("sourceNodeIdOrPseudoId", sourceNodeIdOrPseudoId, 0, 127);
        return new CyphalCanId(Kind.MESSAGE, priority, subjectId, -1,
                sourceNodeIdOrPseudoId, -1, anonymous, null);
    }

    /**
     * Builds a unicast Cyphal/CAN service request or response identifier.
     *
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param serviceId Cyphal service-ID in {@code [0, 511]}
     * @param destinationNodeId target peer node-ID in {@code [0, 127]}
     * @param sourceNodeId local source node-ID in {@code [0, 127]}
     * @param role {@link ServiceRole#REQUEST} or {@link ServiceRole#RESPONSE}
     * @return encoded service CAN identifier descriptor
     * @throws IllegalArgumentException if {@code role} is null or any numeric field is out of range
     */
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

    /**
     * Encodes this descriptor into an unsigned 29-bit extended CAN identifier integer.
     *
     * @return 29-bit extended CAN identifier
     */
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

    /**
     * Decodes a raw 29-bit extended CAN identifier according to Cyphal/CAN v1.0 bit rules.
     * Rejects non-29-bit values and non-zero reserved-zero bits (bits 23 and 7 for messages; bit 23 for services).
     *
     * @param identifier raw 29-bit extended CAN identifier
     * @return decoded identifier descriptor
     * @throws IllegalArgumentException if outside 29 bits or violating Cyphal reserved-zero bit rules
     */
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

    /**
     * Decodes the Cyphal/CAN identifier carried by an extended CAN frame.
     *
     * @param frame input CAN frame (non-null, must use a 29-bit extended identifier)
     * @return decoded identifier descriptor
     * @throws IllegalArgumentException if {@code frame} is null, standard 11-bit, or non-conforming
     */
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

    /** @return whether this is a {@link Kind#MESSAGE} or {@link Kind#SERVICE} identifier */
    public Kind getKind() { return kind; }
    /** @return priority in {@code [0, 7]} */
    public int getPriority() { return priority; }
    /** @return subject-ID in {@code [0, 8191]} for messages, or {@code -1} for services */
    public int getSubjectId() { return subjectId; }
    /** @return service-ID in {@code [0, 511]} for services, or {@code -1} for messages */
    public int getServiceId() { return serviceId; }
    /** @return 7-bit source node-ID or anonymous pseudo-ID in {@code [0, 127]} */
    public int getSourceNodeIdOrPseudoId() { return sourceNodeIdOrPseudoId; }
    /** @return destination node-ID in {@code [0, 127]} for services, or {@code -1} for messages */
    public int getDestinationNodeId() { return destinationNodeId; }
    /** @return {@code true} only for anonymous message identifiers */
    public boolean isAnonymous() { return kind == Kind.MESSAGE && anonymous; }
    /** @return {@link ServiceRole} for service identifiers, or {@code null} for messages */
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
