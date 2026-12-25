package dev.riftevents.storage;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Persistent per-player rift statistics. Access is synchronized by {@link StatsService}. */
public final class PlayerStats {
    public final UUID uuid;
    public String name;
    public long entered;
    public long completed;
    public long failed;
    public long kills;
    public long bosses;
    public long objectives;
    public long rewards;
    public long playSeconds;
    public final Map<String, Integer> completions = new HashMap<>();
    public final Map<String, Integer> collectibles = new HashMap<>();

    public PlayerStats(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public PlayerStats copy() {
        PlayerStats c = new PlayerStats(uuid, name);
        c.entered = entered;
        c.completed = completed;
        c.failed = failed;
        c.kills = kills;
        c.bosses = bosses;
        c.objectives = objectives;
        c.rewards = rewards;
        c.playSeconds = playSeconds;
        c.completions.putAll(completions);
        c.collectibles.putAll(collectibles);
        return c;
    }

    public boolean hasCompleted(String typeId) {
        return completions.getOrDefault(typeId, 0) > 0;
    }
}
