package dev.riftevents.enemy;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.model.Defs.EnemyDef;
import dev.riftevents.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;

/** Spawns and configures rift enemies. Enemies carry their rift id in their persistent data. */
public final class EnemyManager {
    private final RiftEventsPlugin plugin;
    private final NamespacedKey riftKey;
    private final NamespacedKey enemyKey;

    public EnemyManager(RiftEventsPlugin plugin) {
        this.plugin = plugin;
        this.riftKey = new NamespacedKey(plugin, "rift_id");
        this.enemyKey = new NamespacedKey(plugin, "enemy_id");
    }

    /** Rift id stored on the entity, or null if it is not a rift enemy. */
    public String riftIdOf(Entity e) {
        return e.getPersistentDataContainer().get(riftKey, PersistentDataType.STRING);
    }

    public TrackedEnemy spawn(EnemyDef def, Location loc, double healthMult, double damageMult, String riftId,
                              boolean boss, long now) {
        World w = loc.getWorld();
        if (w == null) return null;
        Entity e;
        try {
            e = w.spawnEntity(loc, def.type());
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Cannot spawn " + def.type() + " for enemy '" + def.id() + "': " + ex.getMessage());
            return null;
        }
        if (!(e instanceof Mob mob)) {
            e.remove();
            return null;
        }
        mob.setRemoveWhenFarAway(false);
        mob.setPersistent(false);
        mob.setCanPickupItems(false);

        double hp = Math.max(1, Math.min(1024, def.health() * healthMult));
        setBase(mob, Attribute.MAX_HEALTH, hp);
        AttributeInstance max = mob.getAttribute(Attribute.MAX_HEALTH);
        mob.setHealth(max == null ? hp : Math.min(hp, max.getValue()));

        AttributeInstance dmg = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmg != null) {
            double base = def.damage() >= 0 ? def.damage() : dmg.getBaseValue();
            dmg.setBaseValue(base * damageMult);
        }
        if (def.speed() >= 0) setBase(mob, Attribute.MOVEMENT_SPEED, def.speed());
        if (def.armor() >= 0) setBase(mob, Attribute.ARMOR, def.armor());
        if (def.knockbackResistance() >= 0) setBase(mob, Attribute.KNOCKBACK_RESISTANCE, Math.min(1.0, def.knockbackResistance()));
        if (def.scale() != 1.0) setBase(mob, Attribute.SCALE, def.scale());

        EntityEquipment eq = mob.getEquipment();
        if (eq != null) {
            for (Map.Entry<String, Material> en : def.equipment().entrySet()) {
                ItemStack stack = new ItemStack(en.getValue());
                switch (en.getKey()) {
                    case "helmet" -> eq.setHelmet(stack);
                    case "chestplate" -> eq.setChestplate(stack);
                    case "leggings" -> eq.setLeggings(stack);
                    case "boots" -> eq.setBoots(stack);
                    case "mainhand" -> eq.setItemInMainHand(stack);
                    case "offhand" -> eq.setItemInOffHand(stack);
                    default -> {
                    }
                }
            }
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                eq.setDropChance(slot, 0f);
            }
        }
        mob.customName(Text.mm(def.name()));
        mob.setCustomNameVisible(true);
        mob.setGlowing(def.glow() || boss);
        mob.getPersistentDataContainer().set(riftKey, PersistentDataType.STRING, riftId);
        mob.getPersistentDataContainer().set(enemyKey, PersistentDataType.STRING, def.id());
        return new TrackedEnemy(mob, def, boss, now);
    }

    private static void setBase(LivingEntity e, Attribute attr, double value) {
        AttributeInstance inst = e.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }
}
