package dev.riftevents.model;

import dev.riftevents.util.WeightedTable;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable, validated definitions parsed from the YAML files. */
public final class Defs {
    private Defs() {
    }

    public enum Rarity {
        COMMON("<white>", "Common"),
        UNCOMMON("<green>", "Uncommon"),
        RARE("<aqua>", "Rare"),
        EPIC("<light_purple>", "Epic"),
        LEGENDARY("<gold>", "Legendary");

        public final String color;
        public final String label;

        Rarity(String color, String label) {
            this.color = color;
            this.label = label;
        }

        public String colored(String text) {
            return color + text + color.replace("<", "</");
        }
    }

    public enum ChallengeType { KILL, MINIBOSS, SURVIVE, FIND, ACTIVATE, PARKOUR, DEFEND, COLLECT }

    public enum ChallengeMode { SEQUENCE, RANDOM }

    public enum AbilityType { LEAP, SLAM, FIREBALL, SUMMON, POISON_CLOUD, TELEPORT_STRIKE, HEAL_PULSE }

    public enum RewardType { ITEM, COMMAND }

    public enum Shape { DISK, RING, WALL, PILLARS, BOX }

    public enum WeatherSetting { CLEAR, RAIN }

    public record ParticleDef(Particle particle, int count, double offsetX, double offsetY, double offsetZ,
                              double speed, int intervalTicks) {
    }

    public record SoundDef(String key, float volume, float pitch, int intervalTicks) {
    }

    public record EffectDef(String key, int amplifier) {
    }

    public record AbilityDef(AbilityType type, int cooldownTicks, double power, double radius, int count,
                             String enemyId) {
    }

    /** Numeric fields use -1 to mean "keep the vanilla value". */
    public record EnemyDef(String id, EntityType type, String name, double health, double damage, double speed,
                           double armor, double knockbackResistance, double scale,
                           Map<String, Material> equipment, List<AbilityDef> abilities, boolean boss,
                           boolean glow) {
    }

    public record ItemSpec(Material material, int min, int max, String name, List<String> lore,
                           Map<String, Integer> enchants, int customModelData, boolean glow) {
    }

    public record RewardEntry(RewardType type, double weight, ItemSpec item, String command, String label,
                              String rarity, String collectibleId) {
    }

    public record RewardTable(String id, List<RewardEntry> entries, WeightedTable<RewardEntry> table) {
        public double chance(RewardEntry e) {
            return table.chance(e);
        }
    }

    public record RewardSlot(String tableId, int rolls, double chance) {
    }

    public record RewardSet(String id, RewardSlot participation, RewardSlot completion, RewardSlot firstCompletion,
                            RewardSlot bonus) {
    }

    public record StructureOp(Shape shape, WeightedTable<Material> materials, int radius, int y, int height,
                              int count, int[] min, int[] max) {
    }

    public record ArenaTemplate(String id, String name, int radius, int[] spawnOffset, List<StructureOp> ops,
                                int lightLevel, int lightHeight, int lightSpacing, long time,
                                WeatherSetting weather, List<ParticleDef> particles, List<SoundDef> sounds,
                                List<EffectDef> effects) {
    }

    public record ChallengeDef(String id, ChallengeType type, String name, String description,
                               ConfigurationSection params) {
        public int i(String key, int def) {
            return params.getInt(key, def);
        }

        public double d(String key, double def) {
            return params.getDouble(key, def);
        }

        public String s(String key, String def) {
            return params.getString(key, def);
        }

        public boolean b(String key, boolean def) {
            return params.getBoolean(key, def);
        }

        public List<String> list(String key) {
            return new ArrayList<>(params.getStringList(key));
        }

        public Map<String, Double> weights(String key) {
            Map<String, Double> out = new LinkedHashMap<>();
            ConfigurationSection sec = params.getConfigurationSection(key);
            if (sec != null) {
                for (String k : sec.getKeys(false)) out.put(k, sec.getDouble(k));
            }
            return out;
        }
    }

    public record RiftTypeDef(String id, String name, Rarity rarity, double weight, boolean enabled, Material icon,
                              List<String> description, BossBar.Color barColor, Particle portalParticle,
                              int portalSeconds, int startDelaySeconds, int joinWindowSeconds,
                              int timeLimitSeconds, int maxPlayers, double difficulty, String difficultyLabel,
                              double enemyHealthMultiplier, double enemyDamageMultiplier, String arenaId,
                              ChallengeMode mode, List<String> challengeIds, int pick, String rewardSetId,
                              List<EffectDef> effects, List<String> worlds) {
    }
}
