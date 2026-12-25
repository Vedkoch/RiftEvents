package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;

import java.util.Map;
import java.util.UUID;

/**
 * One step of a rift. Implementations contain only game logic; everything that touches the world goes through
 * {@link ChallengeContext}, which makes them unit-testable with a fake context.
 */
public interface Challenge {
    ChallengeDef def();

    void start(ChallengeContext ctx);

    /** Called every scheduler tick-interval while active. {@code dtTicks} is the elapsed ticks since the last call. */
    void tick(ChallengeContext ctx, int dtTicks);

    default void onEnemyKilled(ChallengeContext ctx, UUID killer, String enemyId, boolean boss) {
    }

    default void onObjective(ChallengeContext ctx, UUID player, int index) {
    }

    default void onParkourFinish(ChallengeContext ctx, UUID player) {
    }

    boolean isComplete();

    boolean isFailed();

    /** 0..1, shown on the boss bar. */
    double progress();

    /** messages.yml key describing the current status, with {@link #statusPlaceholders()}. */
    String statusKey();

    Map<String, String> statusPlaceholders();

    /** Removes everything the challenge placed in the world. Must be idempotent. */
    void finish(ChallengeContext ctx);
}
