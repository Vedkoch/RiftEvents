package dev.riftevents.enemy;

import dev.riftevents.model.Defs.EnemyDef;
import org.bukkit.entity.LivingEntity;

/** A live enemy belonging to a rift, with per-ability cooldown timestamps. */
public final class TrackedEnemy {
    private final LivingEntity entity;
    private final EnemyDef def;
    private final boolean boss;
    private final long[] nextUse;

    public TrackedEnemy(LivingEntity entity, EnemyDef def, boolean boss, long now) {
        this.entity = entity;
        this.def = def;
        this.boss = boss;
        this.nextUse = new long[def.abilities().size()];
        for (int i = 0; i < nextUse.length; i++) {
            // stagger first use so freshly spawned groups do not all fire at once
            nextUse[i] = now + def.abilities().get(i).cooldownTicks() / 2 + (long) (Math.random() * 40);
        }
    }

    public LivingEntity entity() {
        return entity;
    }

    public EnemyDef def() {
        return def;
    }

    public boolean boss() {
        return boss;
    }

    public long[] nextUse() {
        return nextUse;
    }
}
