package dev.riftevents.enemy;

import dev.riftevents.model.Defs.AbilityDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.function.Consumer;

/**
 * Executes special abilities from one central loop per rift (not one task per mob), at most one ability per
 * enemy per run, and only when a participant is within range.
 */
public final class AbilityRunner {
    private static final double TRIGGER_RANGE_SQ = 28 * 28;

    private AbilityRunner() {
    }

    public static void run(List<TrackedEnemy> enemies, List<Player> players, long now, Consumer<String> summoner) {
        if (players.isEmpty()) return;
        for (TrackedEnemy te : enemies) {
            LivingEntity self = te.entity();
            if (!self.isValid() || te.def().abilities().isEmpty()) continue;
            Player target = nearest(self, players);
            if (target == null) continue;
            List<AbilityDef> abilities = te.def().abilities();
            for (int i = 0; i < abilities.size(); i++) {
                if (now < te.nextUse()[i]) continue;
                AbilityDef a = abilities.get(i);
                te.nextUse()[i] = now + a.cooldownTicks();
                perform(a, self, target, players, enemies, summoner);
                break;
            }
        }
    }

    private static Player nearest(LivingEntity self, List<Player> players) {
        Player best = null;
        double bestD = TRIGGER_RANGE_SQ;
        for (Player p : players) {
            if (p.getWorld() != self.getWorld() || p.isDead()) continue;
            double d = p.getLocation().distanceSquared(self.getLocation());
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private static void perform(AbilityDef a, LivingEntity self, Player target, List<Player> players,
                                List<TrackedEnemy> allies, Consumer<String> summoner) {
        World w = self.getWorld();
        Location loc = self.getLocation();
        switch (a.type()) {
            case LEAP -> {
                Vector dir = target.getLocation().toVector().subtract(loc.toVector()).setY(0);
                if (dir.lengthSquared() < 0.01) return;
                self.setVelocity(dir.normalize().multiply(Math.max(0.4, a.power() / 5.0)).setY(0.45));
                w.playSound(loc, "entity.ravager.roar", SoundCategory.HOSTILE, 0.6f, 1.4f);
            }
            case SLAM -> {
                w.spawnParticle(Particle.EXPLOSION, loc, 1);
                w.spawnParticle(Particle.CLOUD, loc, 30, a.radius() / 3, 0.1, a.radius() / 3, 0.05);
                w.playSound(loc, "entity.generic.explode", SoundCategory.HOSTILE, 0.8f, 0.8f);
                for (Player p : players) {
                    if (p.getWorld() != w || p.getLocation().distanceSquared(loc) > a.radius() * a.radius()) continue;
                    p.damage(a.power(), self);
                    Vector kb = p.getLocation().toVector().subtract(loc.toVector()).setY(0);
                    if (kb.lengthSquared() > 0.01) p.setVelocity(kb.normalize().multiply(0.8).setY(0.4));
                }
            }
            case FIREBALL -> {
                Vector dir = target.getEyeLocation().toVector().subtract(self.getEyeLocation().toVector());
                if (dir.lengthSquared() < 0.01) return;
                SmallFireball fb = self.launchProjectile(SmallFireball.class, dir.normalize().multiply(0.9));
                fb.setIsIncendiary(false);
                fb.setYield(0f);
                w.playSound(loc, "entity.blaze.shoot", SoundCategory.HOSTILE, 0.8f, 1f);
            }
            case SUMMON -> {
                for (int i = 0; i < a.count(); i++) summoner.accept(a.enemyId());
                w.spawnParticle(Particle.PORTAL, loc, 40, 0.6, 1, 0.6, 0.3);
            }
            case POISON_CLOUD -> {
                w.spawnParticle(Particle.WITCH, loc, 60, a.radius() / 2, 0.6, a.radius() / 2, 0.02);
                for (Player p : players) {
                    if (p.getWorld() != w || p.getLocation().distanceSquared(loc) > a.radius() * a.radius()) continue;
                    p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, 0));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0));
                }
            }
            case TELEPORT_STRIKE -> {
                Vector back = target.getLocation().getDirection().setY(0);
                if (back.lengthSquared() < 0.01) return;
                Location behind = target.getLocation().add(back.normalize().multiply(-1.5));
                if (!behind.getBlock().isPassable() || !behind.clone().add(0, 1, 0).getBlock().isPassable()
                        || !behind.clone().add(0, -1, 0).getBlock().getType().isSolid()) return;
                w.spawnParticle(Particle.PORTAL, loc, 30, 0.4, 0.8, 0.4, 0.2);
                self.teleport(behind);
                target.damage(a.power(), self);
                w.playSound(behind, "entity.enderman.teleport", SoundCategory.HOSTILE, 0.8f, 1f);
            }
            case HEAL_PULSE -> {
                w.spawnParticle(Particle.HEART, loc, 8, 0.5, 0.8, 0.5, 0.0);
                for (TrackedEnemy ally : allies) {
                    LivingEntity e = ally.entity();
                    if (!e.isValid() || e.getWorld() != w || e.getLocation().distanceSquared(loc) > a.radius() * a.radius()) continue;
                    AttributeInstance max = e.getAttribute(Attribute.MAX_HEALTH);
                    double cap = max == null ? e.getHealth() : max.getValue();
                    e.setHealth(Math.min(cap, e.getHealth() + a.power()));
                }
            }
        }
    }
}
