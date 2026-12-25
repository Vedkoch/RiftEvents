package dev.riftevents.config;

import dev.riftevents.model.Defs.*;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

/**
 * Validation that needs the running server registries (block / item checks, effect and enchantment keys).
 * Kept separate from {@link RiftConfig} so the pure parser stays unit-testable without a server.
 */
final class RuntimeChecks {
    private RuntimeChecks() {
    }

    static void run(RiftConfig cfg, ConfigIssues issues) {
        for (ArenaTemplate a : cfg.arenas.values()) {
            for (StructureOp op : a.ops()) {
                for (Material m : op.materials().items()) {
                    if (!m.isBlock()) issues.error("arenas.yml arenas." + a.id(), m + " is not a placeable block");
                }
            }
            for (EffectDef e : a.effects()) checkEffect(e, "arenas.yml arenas." + a.id() + ".effects", issues);
        }
        for (RiftTypeDef r : cfg.rifts.values()) {
            for (EffectDef e : r.effects()) checkEffect(e, "rifts.yml rifts." + r.id() + ".effects", issues);
        }
        for (ChallengeDef c : cfg.challenges.values()) {
            switch (c.type()) {
                case FIND, ACTIVATE -> requireBlock(c, "material", issues);
                case DEFEND -> {
                    if (c.params().contains("objective-material")) requireBlock(c, "objective-material", issues);
                }
                case PARKOUR -> {
                    if (c.params().contains("material")) requireBlock(c, "material", issues);
                }
                case COLLECT -> {
                    Material m = Material.matchMaterial(c.s("material", ""));
                    if (m != null && !m.isItem()) issues.error("challenges.yml challenges." + c.id() + ".material", m + " is not an item");
                }
                default -> {
                }
            }
        }
        for (RewardTable t : cfg.tables.values()) {
            for (RewardEntry e : t.entries()) {
                if (e.item() == null) continue;
                if (!e.item().material().isItem()) {
                    issues.error("rewards.yml tables." + t.id(), e.item().material() + " is not an item");
                }
                for (String ench : e.item().enchants().keySet()) {
                    if (Registry.ENCHANTMENT.get(NamespacedKey.minecraft(ench)) == null) {
                        issues.warn("rewards.yml tables." + t.id(), "unknown enchantment '" + ench + "' (it will be skipped)");
                    }
                }
            }
        }
    }

    private static void requireBlock(ChallengeDef c, String key, ConfigIssues issues) {
        Material m = Material.matchMaterial(c.s(key, ""));
        if (m != null && !m.isBlock()) {
            issues.error("challenges.yml challenges." + c.id() + "." + key, m + " is not a placeable block");
        }
    }

    private static void checkEffect(EffectDef e, String path, ConfigIssues issues) {
        if (Registry.EFFECT.get(NamespacedKey.minecraft(e.key())) == null) {
            issues.error(path, "unknown potion effect '" + e.key() + "' (use vanilla ids such as slowness, darkness, weakness)");
        }
    }
}
