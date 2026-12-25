package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;
import dev.riftevents.model.Defs.ChallengeType;
import org.bukkit.Material;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Find hidden objects, activate several objectives, or collect specific items. All three share the same
 * bookkeeping: unique objective indexes are recorded once, duplicates are ignored.
 */
public final class ObjectiveChallenge extends AbstractChallenge {
    private final ObjectiveKind kind;
    private final Material material;
    private final int placeCount;
    private int required;
    private final Set<Integer> done = new HashSet<>();

    public ObjectiveChallenge(ChallengeDef def) {
        super(def);
        this.kind = switch (def.type()) {
            case FIND -> ObjectiveKind.FIND;
            case COLLECT -> ObjectiveKind.COLLECT;
            default -> ObjectiveKind.ACTIVATE;
        };
        Material m = Material.matchMaterial(def.s("material", ""));
        this.material = m != null ? m : Material.AMETHYST_CLUSTER;
        if (def.type() == ChallengeType.COLLECT) {
            this.required = Math.max(1, def.i("amount", 5));
            this.placeCount = Math.max(required, def.i("scatter", required + 2));
        } else {
            this.required = Math.max(1, def.i("count", 3));
            this.placeCount = required;
        }
    }

    @Override
    public void start(ChallengeContext ctx) {
        int placed = ctx.placeObjectives(kind, material, placeCount);
        if (placed <= 0) {
            failed = true;
            return;
        }
        if (placed < required) required = placed;
    }

    @Override
    public void tick(ChallengeContext ctx, int dt) {
        if (!failed && done.size() >= required) complete = true;
    }

    @Override
    public void onObjective(ChallengeContext ctx, UUID player, int index) {
        if (complete || failed) return;
        if (done.add(index)) {
            ctx.markObjective(index, true);
            if (done.size() >= required) complete = true;
        }
    }

    public int found() {
        return done.size();
    }

    @Override
    public double progress() {
        return clamp01((double) done.size() / required);
    }

    @Override
    public String statusKey() {
        return switch (kind) {
            case FIND -> "challenge.status.find";
            case COLLECT -> "challenge.status.collect";
            case ACTIVATE -> "challenge.status.activate";
        };
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        return Map.of("done", String.valueOf(Math.min(done.size(), required)), "total", String.valueOf(required));
    }

    @Override
    public void finish(ChallengeContext ctx) {
        ctx.clearObjectives();
    }
}
