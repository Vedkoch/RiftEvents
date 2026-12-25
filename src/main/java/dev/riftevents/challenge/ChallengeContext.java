package dev.riftevents.challenge;

import org.bukkit.Material;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** World-facing operations a challenge may request. Implemented by the live rift instance. */
public interface ChallengeContext {
    Collection<UUID> participants();

    int aliveEnemies();

    /** Remaining room for enemies (per-rift and global caps already applied). */
    int maxAlive();

    /** Spawns an enemy; returns its id or null when capped / impossible. */
    UUID spawnEnemy(String enemyId, boolean boss);

    boolean isEnemyAlive(UUID id);

    /** 0..1, or 0 when unknown. */
    double enemyHealthFraction(UUID id);

    void clearEnemies();

    /** Places objectives in the arena. Returns how many were actually placed. */
    int placeObjectives(ObjectiveKind kind, Material material, int count);

    void markObjective(int index, boolean done);

    void clearObjectives();

    void buildParkour(int platforms, Material material, int checkpointEvery);

    void clearParkour();

    void spawnDefendObjective(Material material, double health);

    void updateDefendObjective(double health, double max);

    int enemiesNearObjective(double radius);

    void removeDefendObjective();

    void message(String key, Map<String, String> placeholders);
}
