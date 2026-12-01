package io.github.cyphalj.transport.can;

import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicIntegerArray;
import static org.junit.jupiter.api.Assertions.*;

class TransferIdCounterTest {
    @Test void startsAtZeroAndAdvancesModulo32() {
        TransferIdCounter counter = new TransferIdCounter();
        assertEquals(0, counter.peek());
        for (int expected = 0; expected < 32; expected++) assertEquals(expected, counter.next());
        assertEquals(0, counter.peek());
        assertEquals(0, counter.next());
        assertEquals(1, counter.next());
    }

    @Test void countersAreIndependentPerSession() {
        TransferIdCounter first = new TransferIdCounter();
        TransferIdCounter second = new TransferIdCounter();
        assertEquals(0, first.next());
        assertEquals(0, second.next());
        assertEquals(1, first.next());
        assertEquals(1, second.peek());
    }

    @Test void computesCyclicDifferenceAcrossWraparound() {
        assertEquals(0, TransferIdCounter.difference(7, 7));
        assertEquals(1, TransferIdCounter.difference(0, 31));
        assertEquals(3, TransferIdCounter.difference(2, 31));
        assertEquals(31, TransferIdCounter.difference(31, 0));
    }

    @Test void validatesTransferIdRange() {
        assertEquals(0, TransferIdCounter.validate(0));
        assertEquals(31, TransferIdCounter.validate(31));
        assertThrows(IllegalArgumentException.class, () -> TransferIdCounter.validate(-1));
        assertThrows(IllegalArgumentException.class, () -> TransferIdCounter.validate(32));
        assertThrows(IllegalArgumentException.class, () -> TransferIdCounter.difference(32, 0));
        assertThrows(IllegalArgumentException.class, () -> TransferIdCounter.difference(0, -1));
    }

    @Test void concurrentAllocationIsAtomicAcrossWraparound() throws Exception {
        final TransferIdCounter counter = new TransferIdCounter();
        final AtomicIntegerArray counts = new AtomicIntegerArray(32);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            Future<?>[] tasks = new Future<?>[8];
            for (int t = 0; t < tasks.length; t++) {
                tasks[t] = pool.submit(() -> {
                    for (int i = 0; i < 1000; i++) counts.incrementAndGet(counter.next());
                });
            }
            for (Future<?> task : tasks) task.get(10, TimeUnit.SECONDS);
            for (int value = 0; value < 32; value++) assertEquals(250, counts.get(value));
            assertEquals(8 * 1000 % 32, counter.peek());
        } finally {
            pool.shutdownNow();
        }
    }
}
