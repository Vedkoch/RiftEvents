package dev.riftevents.reward;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prevents duplicate reward claims: one claim per (rift, player, kind). The in-memory set is authoritative and
 * thread-safe; the optional persistence hook only writes an audit record.
 */
public final class ClaimLedger {
    @FunctionalInterface
    public interface Persistence {
        void record(String riftId, UUID player, String kind);
    }

    private final Set<String> claimed = ConcurrentHashMap.newKeySet();
    private final Persistence persistence;

    public ClaimLedger(Persistence persistence) {
        this.persistence = persistence;
    }

    /** True exactly once per (rift, player, kind). */
    public boolean tryClaim(String riftId, UUID player, String kind) {
        if (!claimed.add(key(riftId, player, kind))) return false;
        if (persistence != null) persistence.record(riftId, player, kind);
        return true;
    }

    public boolean hasClaimed(String riftId, UUID player, String kind) {
        return claimed.contains(key(riftId, player, kind));
    }

    /** Drops the in-memory entries of a finished rift. */
    public void forget(String riftId) {
        String prefix = riftId + "|";
        claimed.removeIf(k -> k.startsWith(prefix));
    }

    private static String key(String riftId, UUID player, String kind) {
        return riftId + "|" + player + "|" + kind;
    }
}
