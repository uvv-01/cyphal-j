package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryCanDriverTest {
    private CanFrame frame(int identifier, byte value) {
        return new CanFrame(identifier, true, CanFrame.Format.CLASSIC, new byte[] {value}, -1);
    }

    @Test
    void deliversFramesBetweenOpenDriversInOrder() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver a = bus.createDriver(CanDriverCapabilities.classicCan(8), 8, false);
        InMemoryCanDriver b = bus.createDriver(CanDriverCapabilities.classicCan(8), 8, false);
        a.open();
        b.open();

        assertEquals(CanSendResult.SENT, a.send(frame(10, (byte) 1)));
        assertEquals(CanSendResult.SENT, a.send(frame(11, (byte) 2)));
        assertEquals(frame(10, (byte) 1), b.poll().get());
        assertEquals(frame(11, (byte) 2), b.poll().get());
        assertFalse(b.poll().isPresent());
        assertFalse(a.poll().isPresent());
    }

    @Test
    void loopbackIsExplicit() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver withoutLoopback = bus.createDriver(CanDriverCapabilities.classicCan(4), 4, false);
        InMemoryCanDriver withLoopback = bus.createDriver(CanDriverCapabilities.classicCan(4), 4, true);
        withoutLoopback.open();
        withLoopback.open();

        withoutLoopback.send(frame(1, (byte) 1));
        withLoopback.send(frame(2, (byte) 2));

        assertEquals(frame(2, (byte) 2), withoutLoopback.poll().get());
        assertEquals(frame(1, (byte) 1), withLoopback.poll().get());
        assertEquals(frame(2, (byte) 2), withLoopback.poll().get());
    }

    @Test
    void rejectsSendWhenClosedAndUnsupportedFrames() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver driver = bus.createDriver(
                new CanDriverCapabilities(false, true, false, 4), 4, false);
        assertEquals(CanSendResult.DRIVER_CLOSED, driver.send(frame(1, (byte) 1)));
        driver.open();
        assertEquals(CanSendResult.UNSUPPORTED_FRAME, driver.send(frame(1, (byte) 1)));
        assertEquals(CanSendResult.UNSUPPORTED_FRAME,
                driver.send(new CanFrame(1, false, CanFrame.Format.FD, new byte[12], -1)));
    }

    @Test
    void boundedQueueDropsNewestWithoutCorruptingExistingOrder() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver sender = bus.createDriver(CanDriverCapabilities.classicCan(8), 8, false);
        InMemoryCanDriver receiver = bus.createDriver(CanDriverCapabilities.classicCan(8), 2, false);
        sender.open();
        receiver.open();

        sender.send(frame(1, (byte) 1));
        sender.send(frame(2, (byte) 2));
        sender.send(frame(3, (byte) 3));

        assertEquals(1, receiver.getDroppedFrameCount());
        assertEquals(frame(1, (byte) 1), receiver.poll().get());
        assertEquals(frame(2, (byte) 2), receiver.poll().get());
        assertFalse(receiver.poll().isPresent());
    }

    @Test
    void incompatibleReceiverRejectsFrameAndTracksIt() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver sender = bus.createDriver(CanDriverCapabilities.classicAndFd(8), 8, false);
        InMemoryCanDriver receiver = bus.createDriver(
                new CanDriverCapabilities(false, true, false, 4), 4, false);
        sender.open();
        receiver.open();

        sender.send(frame(1, (byte) 1));
        assertEquals(1, receiver.getRejectedFrameCount());
        assertFalse(receiver.poll().isPresent());
    }

    @Test
    void closeUnregistersAndClearsPendingFrames() {
        InMemoryCanBus bus = new InMemoryCanBus();
        InMemoryCanDriver sender = bus.createDriver(CanDriverCapabilities.classicCan(4), 4, false);
        InMemoryCanDriver receiver = bus.createDriver(CanDriverCapabilities.classicCan(4), 4, false);
        sender.open();
        receiver.open();
        sender.send(frame(1, (byte) 1));
        receiver.close();
        sender.send(frame(2, (byte) 2));
        assertFalse(receiver.poll().isPresent());
        receiver.open();
        assertFalse(receiver.poll().isPresent());
    }

    @Test
    void validatesBusQueueCapacityAgainstDeclaredMaximum() {
        InMemoryCanBus bus = new InMemoryCanBus();
        assertThrows(IllegalArgumentException.class,
                () -> bus.createDriver(CanDriverCapabilities.classicCan(2), 3, false));
    }
}
