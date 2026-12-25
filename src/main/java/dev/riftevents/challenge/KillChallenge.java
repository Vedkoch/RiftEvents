package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

import java.util.Map;
import java.util.UUID;

/** Eliminate a configured number of enemies. */
public final class KillChallenge extends AbstractChallenge {
    private final int target;
    private final SpawnPlan plan;
    private int kills;

    public KillChallenge(ChallengeDef def) {
        super(def);
        this.target = Math.max(1, def.i("count", 10));
        this.plan = new SpawnPlan(def, target);
    }

    @Override
    public void start(ChallengeContext ctx) {
        plan.prime();
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (complete) return;
        int outstanding = plan.spawned() - kills;
        if (outstanding > ctx.aliveEnemies()) plan.refund(outstanding - ctx.aliveEnemies());
        plan.tick(ctx, dt, 0);
        if (kills >= target) complete = true;
    }

    @Override
    public void onEnemyKilled(ChallengeContext ctx, UUID killer, String enemyId, boolean boss) {
        if (!complete && kills < target) {
            kills++;
            if (kills >= target) complete = true;
        }
    }

    @Override
    public double progress() {
        return clamp01((double) kills / target);
    }

    @Override
    public String statusKey() {
        return "challenge.status.kill";
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        return Map.of("done", String.valueOf(kills), "total", String.valueOf(target));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearEnemies();
    }
}
