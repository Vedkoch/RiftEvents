package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;
import dev.riftevents.util.Text;
import org.bukkit.Material;

import java.util.Map;

/** Defend an objective for a duration. Enemies that reach it drain its health. */
public final class DefendChallenge extends AbstractChallenge {
    private final int durationTicks;
    private final double maxHealth;
    private final double contactRadius;
    private final double drainPerContactSecond;
    private final Material material;
    private final SpawnPlan plan;
    private double health;
    private int elapsed;

    public DefendChallenge(ChallengeDef def) {
        super(def);
        this.durationTicks = Math.max(100, def.i("duration-seconds", 90) * 20);
        this.maxHealth = Math.max(1, def.d("objective-health", 200));
        this.contactRadius = Math.max(1.5, def.d("contact-radius", 3.5));
        this.drainPerContactSecond = Math.max(0, def.d("damage-per-contact-second", 2.0));
        Material m = Material.matchMaterial(def.s("objective-material", "BEACON"));
        this.material = m != null ? m : Material.BEACON;
        this.plan = new SpawnPlan(def, -1);
        this.health = maxHealth;
    }

    @Override
    public void start(ChallengeContext ctx) {
        plan.prime();
        ctx.spawnDefendObjective(material, maxHealth);
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (complete || failed) return;
        elapsed += dt;
        plan.tick(ctx, dt, 0);
        int contacts = ctx.enemiesNearObjective(contactRadius);
        if (contacts > 0) health -= contacts * drainPerContactSecond * (dt / 20.0);
        if (health <= 0) {
            health = 0;
            failed = true;
        } else if (elapsed >= durationTicks) {
            complete = true;
        }
        ctx.updateDefendObjective(health, maxHealth);
    }

    @Override
    public double progress() {
        return clamp01((double) elapsed / durationTicks);
    }

    @Override
    public String statusKey() {
        return "challenge.status.defend";
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        long remaining = Math.max(0, (durationTicks - elapsed + 19) / 20);
        return Map.of("health", String.valueOf(Math.round(health)), "max", String.valueOf(Math.round(maxHealth)),
                "remaining", Text.time(remaining));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearEnemies();
        ctx.removeDefendObjective();
    }
}
