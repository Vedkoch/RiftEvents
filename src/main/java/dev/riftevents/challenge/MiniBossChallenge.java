package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

import java.util.Map;
import java.util.UUID;

/** Defeat a mini-boss (optionally supported by minions). */
public final class MiniBossChallenge extends AbstractChallenge {
    private static final int MAX_RESPAWNS = 3;

    private final String bossId;
    private final SpawnPlan minions;
    private UUID bossUuid;
    private int respawns;
    private double bossHealth = 1.0;

    public MiniBossChallenge(ChallengeDef def) {
        super(def);
        this.bossId = def.s("boss", "");
        this.minions = def.weights("enemies").isEmpty() ? null : new SpawnPlan(def, -1);
    }

    @Override
    public void start(ChallengeContext ctx) {
        bossUuid = ctx.spawnEnemy(bossId, true);
        if (bossUuid == null) failed = true;
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (complete || failed) return;
        if (bossUuid == null || !ctx.isEnemyAlive(bossUuid)) {
            // killed enemies are reported through onEnemyKilled; reaching this means it vanished unexpectedly
            if (respawns >= MAX_RESPAWNS) {
                failed = true;
                return;
            }
            respawns++;
            bossUuid = ctx.spawnEnemy(bossId, true);
            if (bossUuid == null) failed = true;
            return;
        }
        bossHealth = ctx.enemyHealthFraction(bossUuid);
        if (minions != null) minions.tick(ctx, dt, 0);
    }

    @Override
    public void onEnemyKilled(ChallengeContext ctx, UUID killer, String enemyId, boolean boss) {
        if (boss && enemyId.equals(bossId)) {
            complete = true;
            bossHealth = 0;
        }
    }

    @Override
    public double progress() {
        return clamp01(1.0 - bossHealth);
    }

    @Override
    public String statusKey() {
        return "challenge.status.miniboss";
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        return Map.of("health", String.valueOf(Math.round(bossHealth * 100)));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearEnemies();
    }
}
