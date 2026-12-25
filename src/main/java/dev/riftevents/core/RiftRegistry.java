package dev.riftevents.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

/**
 * Thread-safe registry of live rifts that enforces the concurrent-rift cap atomically. Registration is
 * synchronized so two simultaneous spawn attempts can never exceed the cap.
 */
public final class RiftRegistry<T> {
    private final Map<String, T> map = new ConcurrentHashMap<>();
    private final IntSupplier cap;

    public RiftRegistry(IntSupplier cap) {
        this.cap = cap;
    }

    /** Returns false if the cap is reached (unless ignored) or the id already exists. */
    public synchronized boolean tryRegister(String id, T value, boolean ignoreCap) {
        if (!ignoreCap && map.size() >= cap.getAsInt()) return false;
        return map.putIfAbsent(id, value) == null;
    }

    public T remove(String id) {
        return map.remove(id);
    }

    public T get(String id) {
        return map.get(id);
    }

    public boolean contains(String id) {
        return map.containsKey(id);
    }

    public int size() {
        return map.size();
    }

    public List<T> values() {
        return new ArrayList<>(map.values());
    }
}
