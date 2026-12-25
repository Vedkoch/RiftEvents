package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

import java.util.Map;

/** Survive for a duration while waves of enemies spawn. */
public final class SurviveChallenge extends AbstractChallenge {
    private final int durationTicks;
    private final int rampTicks;
    private final SpawnPlan plan;
    private int elapsed;

    public SurviveChallenge(ChallengeDef def) {
        super(def);
        this.durationTicks = Math.max(100, def.i("duration-seconds", 60) * 20);
        this.rampTicks = Math.max(0, def.i("ramp-seconds", 0) * 20);
        this.plan = new SpawnPlan(def, -1);
    }

    @Override
    public void start(ChallengeContext ctx) {
        plan.prime();
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (complete) return;
        elapsed += dt;
        int bonus = rampTicks > 0 ? elapsed / rampTicks : 0;
        plan.tick(ctx, dt, bonus);
        if (elapsed >= durationTicks) complete = true;
    }

    @Override
    public double progress() {
        return clamp01((double) elapsed / durationTicks);
    }

    @Override
    public String statusKey() {
        return "challenge.status.survive";
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        long remaining = Math.max(0, (durationTicks - elapsed + 19) / 20);
        return Map.of("remaining", dev.riftevents.util.Text.time(remaining));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearEnemies();
    }
}
