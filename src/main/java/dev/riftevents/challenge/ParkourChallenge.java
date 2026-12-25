package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;
import org.bukkit.Material;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reach the end of a generated parkour course. The rift instance does the position tracking. */
public final class ParkourChallenge extends AbstractChallenge {
    private final int platforms;
    private final int checkpointEvery;
    private final Material material;
    private final boolean requireAll;
    private final Set<UUID> finished = new HashSet<>();

    public ParkourChallenge(ChallengeDef def) {
        super(def);
        this.platforms = Math.max(3, Math.min(60, def.i("platforms", 12)));
        this.checkpointEvery = Math.max(1, def.i("checkpoint-every", 4));
        Material m = Material.matchMaterial(def.s("material", "QUARTZ_BLOCK"));
        this.material = m != null ? m : Material.QUARTZ_BLOCK;
        this.requireAll = def.s("require", "ANY").toUpperCase(Locale.ROOT).equals("ALL");
    }

    @Override
    public void start(ChallengeContext ctx) {
        ctx.buildParkour(platforms, material, checkpointEvery);
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (complete || finished.isEmpty()) return;
        if (!requireAll) {
            complete = true;
            return;
        }
        // players who leave mid-course no longer block completion
        if (finished.containsAll(ctx.participants())) complete = true;
    }

    @Override
    public void onParkourFinish(ChallengeContext ctx, UUID player) {
        if (complete) return;
        finished.add(player);
        if (!requireAll) complete = true;
    }

    @Override
    public double progress() {
        return complete ? 1.0 : (finished.isEmpty() ? 0.0 : 0.5);
    }

    @Override
    public String statusKey() {
        return "challenge.status.parkour";
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        return Map.of("done", String.valueOf(finished.size()));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearParkour();
    }
}
