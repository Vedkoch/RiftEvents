package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

import java.util.Map;

abstract class AbstractChallenge implements Challenge {
    protected final ChallengeDef def;
    protected boolean complete;
    protected boolean failed;

    protected AbstractChallenge(ChallengeDef def) {
        this.def = def;
    }

    @Override
    public ChallengeDef def() {
        return def;
    }

    @Override
    public boolean isComplete() {
        return complete;
    }

    @Override
    public boolean isFailed() {
        return failed;
    }

    @Override
    public Map<String, String> statusPlaceholders() {
        return Map.of();
    }

    @Override
    public void finish(ChallengeContext ctx) {
    }

    protected static double clamp01(double v) {
        return v < 0 ? 0 : Math.min(1, v);
    }
}
