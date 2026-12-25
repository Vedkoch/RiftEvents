package dev.riftevents.arena;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Remembers every block the plugin placed in an arena so cleanup can restore it deterministically.
 * Positions are packed into longs (26 bits x, 26 bits z, 12 bits y).
 */
public final class BlockTracker {
    private final Set<Long> positions = new LinkedHashSet<>();

    public static long pack(int x, int y, int z) {
        return ((x & 0x3FFFFFFL) << 38) | ((z & 0x3FFFFFFL) << 12) | ((y + 2048) & 0xFFFL);
    }

    public static int unpackX(long p) {
        return (int) (p >> 38);
    }

    public static int unpackZ(long p) {
        return (int) ((p << 26) >> 38);
    }

    public static int unpackY(long p) {
        return (int) (p & 0xFFFL) - 2048;
    }

    public synchronized boolean track(int x, int y, int z) {
        return positions.add(pack(x, y, z));
    }

    public synchronized boolean contains(int x, int y, int z) {
        return positions.contains(pack(x, y, z));
    }

    public synchronized int size() {
        return positions.size();
    }

    /** Removes and returns up to {@code max} tracked positions. */
    public synchronized long[] drain(int max) {
        int n = Math.min(max, positions.size());
        long[] out = new long[n];
        Iterator<Long> it = positions.iterator();
        for (int i = 0; i < n; i++) {
            out[i] = it.next();
            it.remove();
        }
        return out;
    }
}
