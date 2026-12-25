package dev.riftevents;

import dev.riftevents.challenge.Challenge;
import dev.riftevents.challenge.ChallengeContext;
import dev.riftevents.challenge.ObjectiveKind;
import dev.riftevents.core.RiftSession;
import dev.riftevents.core.RiftState;
import dev.riftevents.core.SessionListener;
import dev.riftevents.model.Defs.ChallengeDef;
import dev.riftevents.model.Defs.ChallengeType;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Shared fakes for the pure-logic tests. No Bukkit server is involved. */
final class TestSupport {
    private TestSupport() {
    }

    static ChallengeDef def(ChallengeType type, String yaml) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return new ChallengeDef("c-" + type.name().toLowerCase(), type, "Name", "Desc", y);
    }

    static RiftSession.Settings settings(int maxPlayers) {
        // portal 200t, start delay 40t, join window 100t, time limit 1000t, empty grace 60t
        return new RiftSession.Settings(200, 40, 100, 1000, maxPlayers, 60);
    }

    static final class Recording implements SessionListener {
        final List<RiftState> states = new ArrayList<>();
        final List<Integer> started = new ArrayList<>();
        final List<Integer> completed = new ArrayList<>();

        @Override
        public void onStateChanged(RiftSession s, RiftState from, RiftState to) {
            states.add(to);
        }

        @Override
        public void onChallengeStarted(RiftSession s, int index, Challenge c) {
            started.add(index);
        }

        @Override
        public void onChallengeCompleted(RiftSession s, int index, Challenge c) {
            completed.add(index);
        }
    }

    /** In-memory stand-in for the live rift instance. */
    static class FakeContext implements ChallengeContext {
        final Set<UUID> players = new LinkedHashSet<>();
        final Map<UUID, String> enemies = new LinkedHashMap<>();
        final Set<Integer> marked = new HashSet<>();
        int cap = 20;
        int contacts;
        int objectivesPlaced;
        int clearObjectivesCalls;
        int clearEnemiesCalls;
        boolean parkourBuilt;
        boolean parkourCleared;
        boolean defendSpawned;
        boolean defendRemoved;
        double lastDefendHealth = -1;

        @Override
        public Collection<UUID> participants() {
            return players;
        }

        @Override
        public int aliveEnemies() {
            return enemies.size();
        }

        @Override
        public int maxAlive() {
            return cap;
        }

        @Override
        public UUID spawnEnemy(String enemyId, boolean boss) {
            if (!boss && enemies.size() >= cap) return null;
            UUID id = UUID.randomUUID();
            enemies.put(id, enemyId);
            return id;
        }

        @Override
        public boolean isEnemyAlive(UUID id) {
            return enemies.containsKey(id);
        }

        @Override
        public double enemyHealthFraction(UUID id) {
            return 1.0;
        }

        @Override
        public void clearEnemies() {
            enemies.clear();
            clearEnemiesCalls++;
        }

        @Override
        public int placeObjectives(ObjectiveKind kind, Material material, int count) {
            objectivesPlaced = count;
            return count;
        }

        @Override
        public void markObjective(int index, boolean done) {
            marked.add(index);
        }

        @Override
        public void clearObjectives() {
            clearObjectivesCalls++;
        }

        @Override
        public void buildParkour(int platforms, Material material, int checkpointEvery) {
            parkourBuilt = true;
        }

        @Override
        public void clearParkour() {
            parkourCleared = true;
        }

        @Override
        public void spawnDefendObjective(Material material, double health) {
            defendSpawned = true;
        }

        @Override
        public void updateDefendObjective(double health, double max) {
            lastDefendHealth = health;
        }

        @Override
        public int enemiesNearObjective(double radius) {
            return contacts;
        }

        @Override
        public void removeDefendObjective() {
            defendRemoved = true;
        }

        @Override
        public void message(String key, Map<String, String> placeholders) {
        }

        /** Removes the oldest enemy and reports the kill to the session. */
        UUID kill(RiftSession session, UUID killer) {
            UUID id = enemies.keySet().iterator().next();
            String enemyId = enemies.remove(id);
            session.onEnemyKilled(killer, enemyId, false);
            return id;
        }
    }
}
