package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CyphalCanIdTest {
    @Test void encodesAndDecodesMessageVector() {
        CyphalCanId id = CyphalCanId.message(4, 0x1234, 42);
        assertEquals(0x1072342A, id.toCanIdentifier());
        CyphalCanId decoded = CyphalCanId.fromCanIdentifier(0x1072342A);
        assertEquals(id, decoded);
        assertEquals(4, decoded.getPriority());
        assertEquals(0x1234, decoded.getSubjectId());
        assertEquals(42, decoded.getSourceNodeIdOrPseudoId());
        assertFalse(decoded.isAnonymous());
    }

    @Test void encodesAnonymousMessageAndPreservesPseudoId() {
        CyphalCanId id = CyphalCanId.message(0, 0x123, 0x45, true);
        assertEquals(0x01612345, id.toCanIdentifier());
        CyphalCanId decoded = CyphalCanId.fromCanIdentifier(id.toCanIdentifier());
        assertTrue(decoded.isAnonymous());
        assertEquals(0x45, decoded.getSourceNodeIdOrPseudoId());
    }

    @Test void encodesServiceRequestAndResponseVectors() {
        CyphalCanId request = CyphalCanId.service(2, 0x155, 42, 10,
                CyphalCanId.ServiceRole.REQUEST);
        assertEquals(0x0B55550A, request.toCanIdentifier());
        assertEquals(request, CyphalCanId.fromCanIdentifier(request.toCanIdentifier()));
        assertEquals(42, CyphalCanId.fromCanIdentifier(request.toCanIdentifier()).getDestinationNodeId());

        CyphalCanId response = CyphalCanId.service(7, 511, 127, 127,
                CyphalCanId.ServiceRole.RESPONSE);
        assertEquals(0x1E7FFFFF, response.toCanIdentifier());
        assertEquals(response, CyphalCanId.fromCanIdentifier(response.toCanIdentifier()));
    }

    @Test void decodesNormativeSpecificationExamples() {
        // Cyphal Specification v1.0, section 4.2.3, examples on pages 61-62.
        CyphalCanId heartbeat = CyphalCanId.fromCanIdentifier(0x107D552A);
        assertEquals(CyphalCanId.Kind.MESSAGE, heartbeat.getKind());
        assertEquals(4, heartbeat.getPriority());
        assertEquals(0x1D55, heartbeat.getSubjectId());
        assertEquals(42, heartbeat.getSourceNodeIdOrPseudoId());
        assertFalse(heartbeat.isAnonymous());

        CyphalCanId anonymous = CyphalCanId.fromCanIdentifier(0x11133775);
        assertEquals(CyphalCanId.Kind.MESSAGE, anonymous.getKind());
        assertEquals(0x1337, anonymous.getSubjectId());
        assertEquals(0x75, anonymous.getSourceNodeIdOrPseudoId());
        assertTrue(anonymous.isAnonymous());

        CyphalCanId request = CyphalCanId.fromCanIdentifier(0x136B957B);
        assertEquals(CyphalCanId.Kind.SERVICE, request.getKind());
        assertEquals(CyphalCanId.ServiceRole.REQUEST, request.getServiceRole());
        assertEquals(0x1AE, request.getServiceId());
        assertEquals(42, request.getDestinationNodeId());
        assertEquals(123, request.getSourceNodeIdOrPseudoId());

        CyphalCanId response = CyphalCanId.fromCanIdentifier(0x126BBDAA);
        assertEquals(CyphalCanId.ServiceRole.RESPONSE, response.getServiceRole());
        assertEquals(0x1AE, response.getServiceId());
        assertEquals(123, response.getDestinationNodeId());
        assertEquals(42, response.getSourceNodeIdOrPseudoId());
    }

    @Test void appliesReservedBitTransmitAndReceiveRules() {
        CyphalCanId message = CyphalCanId.message(3, 12, 7);
        int id = message.toCanIdentifier();
        assertEquals(1, (id >>> 22) & 1);
        assertEquals(1, (id >>> 21) & 1);
        assertEquals(message, CyphalCanId.fromCanIdentifier(id & ~((1 << 22) | (1 << 21))));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromCanIdentifier(id | (1 << 23)));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromCanIdentifier(id | (1 << 7)));

        CyphalCanId service = CyphalCanId.service(1, 1, 2, 3, CyphalCanId.ServiceRole.REQUEST);
        assertThrows(IllegalArgumentException.class,
                () -> CyphalCanId.fromCanIdentifier(service.toCanIdentifier() | (1 << 23)));
    }

    @Test void validatesFieldBoundaries() {
        assertDoesNotThrow(() -> CyphalCanId.message(7, 8191, 127));
        assertDoesNotThrow(() -> CyphalCanId.service(7, 511, 127, 127, CyphalCanId.ServiceRole.RESPONSE));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.message(8, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.message(0, 8192, 0));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.message(0, 0, 128));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalCanId.service(0, 512, 0, 0, CyphalCanId.ServiceRole.REQUEST));
        assertThrows(IllegalArgumentException.class,
                () -> CyphalCanId.service(0, 0, 128, 0, CyphalCanId.ServiceRole.REQUEST));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromCanIdentifier(-1));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromCanIdentifier(0x20000000));
    }

    @Test void frameDecoderRequiresExtendedIdentifier() {
        CanFrame standard = new CanFrame(0x123, false, CanFrame.Format.CLASSIC, new byte[0], -1);
        CanFrame extended = new CanFrame(0x123, true, CanFrame.Format.CLASSIC, new byte[0], -1);
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromFrame(standard));
        assertEquals(CyphalCanId.fromCanIdentifier(0x123), CyphalCanId.fromFrame(extended));
        assertThrows(IllegalArgumentException.class, () -> CyphalCanId.fromFrame(null));
    }

    @Test void allPrioritiesRoundTripForBothTransferKinds() {
        for (int priority = 0; priority <= 7; priority++) {
            CyphalCanId message = CyphalCanId.message(priority, 8191, 127);
            assertEquals(message, CyphalCanId.fromCanIdentifier(message.toCanIdentifier()));
            CyphalCanId service = CyphalCanId.service(priority, 511, 127, 126,
                    CyphalCanId.ServiceRole.REQUEST);
            assertEquals(service, CyphalCanId.fromCanIdentifier(service.toCanIdentifier()));
        }
    }
}
