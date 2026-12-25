package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

public final class ChallengeFactory {
    private ChallengeFactory() {
    }

    public static Challenge create(ChallengeDef def) {
        return switch (def.type()) {
            case KILL -> new KillChallenge(def);
            case MINIBOSS -> new MiniBossChallenge(def);
            case SURVIVE -> new SurviveChallenge(def);
            case FIND, ACTIVATE, COLLECT -> new ObjectiveChallenge(def);
            case PARKOUR -> new ParkourChallenge(def);
            case DEFEND -> new DefendChallenge(def);
        };
    }
}
