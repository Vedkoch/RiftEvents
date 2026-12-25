package dev.riftevents;

import dev.riftevents.core.RiftRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Concurrent event handling: the cap on simultaneous rifts can never be exceeded. */
class RiftRegistryTest {
    @Test
    void capIsEnforcedUnderContention() throws Exception {
        RiftRegistry<String> reg = new RiftRegistry<>(() -> 3);
        int threads = 32;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final String id = "rift" + i;
            futures.add(pool.submit(() -> {
                start.await();
                if (reg.tryRegister(id, id, false)) ok.incrementAndGet();
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) f.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertEquals(3, ok.get());
        assertEquals(3, reg.size());
    }

    @Test
    void removingFreesASlotAndIdsAreUnique() {
        RiftRegistry<String> reg = new RiftRegistry<>(() -> 2);
        assertTrue(reg.tryRegister("a", "A", false));
        assertFalse(reg.tryRegister("a", "again", true), "duplicate id");
        assertTrue(reg.tryRegister("b", "B", false));
        assertFalse(reg.tryRegister("c", "C", false), "cap reached");
        assertEquals("A", reg.remove("a"));
        assertTrue(reg.tryRegister("c", "C", false));
        assertEquals(2, reg.size());
    }

    @Test
    void adminForceIgnoresTheCap() {
        RiftRegistry<String> reg = new RiftRegistry<>(() -> 1);
        assertTrue(reg.tryRegister("a", "A", false));
        assertTrue(reg.tryRegister("b", "B", true));
        assertEquals(2, reg.size());
        assertEquals(2, reg.values().size());
    }

    @Test
    void capCanChangeAtRuntime() {
        int[] cap = {1};
        RiftRegistry<String> reg = new RiftRegistry<>(() -> cap[0]);
        assertTrue(reg.tryRegister("a", "A", false));
        assertFalse(reg.tryRegister("b", "B", false));
        cap[0] = 2; // e.g. after /rift reload
        assertTrue(reg.tryRegister("b", "B", false));
    }
}
