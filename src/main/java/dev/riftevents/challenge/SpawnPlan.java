package dev.riftevents.challenge;

import dev.riftevents.model.Defs.ChallengeDef;
import dev.riftevents.util.WeightedTable;

import java.util.concurrent.ThreadLocalRandom;

/** Timed, capped, weighted enemy spawning shared by the combat challenges. */
final class SpawnPlan {
    private final WeightedTable<String> table;
    private final int interval;
    private final int batch;
    private final int maxAlive;
    private final int budget; // -1 = unlimited
    private int timer;
    private int spawned;

    SpawnPlan(ChallengeDef def, int budget) {
        this.table = WeightedTable.ofWeights(def.weights("enemies"));
        this.interval = Math.max(10, def.i("spawn-interval-ticks", 40));
        this.batch = Math.max(1, def.i("batch", 2));
        this.maxAlive = Math.max(1, def.i("max-alive", 12));
        this.budget = budget;
        this.timer = interval;
    }

    int spawned() {
        return spawned;
    }

    /** Gives back spawn budget for enemies that vanished without being killed. */
    void refund(int n) {
        spawned = Math.max(0, spawned - n);
    }

    void prime() {
        timer = interval;
    }

    void tick(ChallengeContext ctx, int dt, int batchBonus) {
        if (table.isEmpty() || ctx.participants().isEmpty()) return;
        timer += dt;
        if (timer < interval) return;
        timer = 0;
        int cap = Math.min(maxAlive, ctx.maxAlive());
        int n = batch + Math.max(0, batchBonus);
        for (int i = 0; i < n; i++) {
            if (budget >= 0 && spawned >= budget) break;
            if (ctx.aliveEnemies() >= cap) break;
            String id = table.roll(ThreadLocalRandom.current());
            if (id == null) break;
            if (ctx.spawnEnemy(id, false) == null) break;
            spawned++;
        }
    }
}
