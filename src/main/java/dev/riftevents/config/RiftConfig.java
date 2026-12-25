package dev.riftevents.config;

import dev.riftevents.model.Defs.*;
import dev.riftevents.util.WeightedTable;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable snapshot of every configuration file. {@link #parse} never throws: all problems are
 * collected into {@link ConfigIssues} and the caller refuses to use the result when there are errors.
 */
public final class RiftConfig {
    private static final Set<EntityType> DENIED = EnumSet.of(EntityType.ENDER_DRAGON, EntityType.WITHER,
            EntityType.ENDERMAN, EntityType.SHULKER);
    private static final Set<String> EQUIPMENT_SLOTS = Set.of("helmet", "chestplate", "leggings", "boots", "mainhand", "offhand");

    public final YamlConfiguration raw;
    public final Settings settings;
    public final Map<String, EnemyDef> enemies;
    public final Map<String, ArenaTemplate> arenas;
    public final Map<String, ChallengeDef> challenges;
    public final Map<String, RewardTable> tables;
    public final Map<String, RewardSet> rewardSets;
    public final Map<String, RiftTypeDef> rifts;

    private RiftConfig(YamlConfiguration raw, Settings settings, Map<String, EnemyDef> enemies,
                       Map<String, ArenaTemplate> arenas, Map<String, ChallengeDef> challenges,
                       Map<String, RewardTable> tables, Map<String, RewardSet> rewardSets,
                       Map<String, RiftTypeDef> rifts) {
        this.raw = raw;
        this.settings = settings;
        this.enemies = Collections.unmodifiableMap(enemies);
        this.arenas = Collections.unmodifiableMap(arenas);
        this.challenges = Collections.unmodifiableMap(challenges);
        this.tables = Collections.unmodifiableMap(tables);
        this.rewardSets = Collections.unmodifiableMap(rewardSets);
        this.rifts = Collections.unmodifiableMap(rifts);
    }

    public static RiftConfig parse(YamlConfiguration main, YamlConfiguration riftsY, YamlConfiguration challengesY,
                                   YamlConfiguration enemiesY, YamlConfiguration rewardsY,
                                   YamlConfiguration arenasY, ConfigIssues issues) {
        Settings settings = new Settings(main, issues);

        Map<String, EnemyDef> enemies = new LinkedHashMap<>();
        ConfigurationSection enemyRoot = enemiesY.getConfigurationSection("enemies");
        if (enemyRoot == null) {
            issues.error("enemies.yml", "missing 'enemies' section");
        } else {
            for (String id : enemyRoot.getKeys(false)) {
                ConfigurationSection s = enemyRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("enemies.yml enemies." + id, "must be a section");
                    continue;
                }
                EnemyDef def = parseEnemy(id, s, issues);
                if (def != null) enemies.put(id, def);
            }
            for (EnemyDef def : enemies.values()) {
                for (AbilityDef a : def.abilities()) {
                    if (a.type() == AbilityType.SUMMON && !enemies.containsKey(a.enemyId())) {
                        issues.error("enemies.yml enemies." + def.id() + ".abilities", "SUMMON references unknown enemy '" + a.enemyId() + "'");
                    }
                }
            }
        }

        Map<String, ArenaTemplate> arenas = new LinkedHashMap<>();
        ConfigurationSection arenaRoot = arenasY.getConfigurationSection("arenas");
        if (arenaRoot == null) {
            issues.error("arenas.yml", "missing 'arenas' section");
        } else {
            for (String id : arenaRoot.getKeys(false)) {
                ConfigurationSection s = arenaRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("arenas.yml arenas." + id, "must be a section");
                    continue;
                }
                ArenaTemplate t = parseArena(id, s, issues);
                if (t != null) arenas.put(id, t);
            }
        }

        Map<String, ChallengeDef> challenges = new LinkedHashMap<>();
        ConfigurationSection chRoot = challengesY.getConfigurationSection("challenges");
        if (chRoot == null) {
            issues.error("challenges.yml", "missing 'challenges' section");
        } else {
            for (String id : chRoot.getKeys(false)) {
                ConfigurationSection s = chRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("challenges.yml challenges." + id, "must be a section");
                    continue;
                }
                ChallengeDef def = parseChallenge(id, s, enemies, issues);
                if (def != null) challenges.put(id, def);
            }
        }

        Map<String, RewardTable> tables = new LinkedHashMap<>();
        ConfigurationSection tableRoot = rewardsY.getConfigurationSection("tables");
        if (tableRoot == null) {
            issues.error("rewards.yml", "missing 'tables' section");
        } else {
            for (String id : tableRoot.getKeys(false)) {
                ConfigurationSection s = tableRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("rewards.yml tables." + id, "must be a section");
                    continue;
                }
                RewardTable t = parseTable(id, s, issues);
                if (t != null) tables.put(id, t);
            }
        }

        Map<String, RewardSet> sets = new LinkedHashMap<>();
        ConfigurationSection setRoot = rewardsY.getConfigurationSection("reward-sets");
        if (setRoot == null) {
            issues.error("rewards.yml", "missing 'reward-sets' section");
        } else {
            for (String id : setRoot.getKeys(false)) {
                ConfigurationSection s = setRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("rewards.yml reward-sets." + id, "must be a section");
                    continue;
                }
                sets.put(id, new RewardSet(id,
                        slot(s, "participation", tables, issues, id),
                        slot(s, "completion", tables, issues, id),
                        slot(s, "first-completion", tables, issues, id),
                        slot(s, "bonus", tables, issues, id)));
            }
        }

        Map<String, RiftTypeDef> rifts = new LinkedHashMap<>();
        ConfigurationSection riftRoot = riftsY.getConfigurationSection("rifts");
        if (riftRoot == null) {
            issues.error("rifts.yml", "missing 'rifts' section");
        } else {
            for (String id : riftRoot.getKeys(false)) {
                ConfigurationSection s = riftRoot.getConfigurationSection(id);
                if (s == null) {
                    issues.error("rifts.yml rifts." + id, "must be a section");
                    continue;
                }
                RiftTypeDef def = parseRift(id, s, arenas, challenges, sets, issues);
                if (def != null) rifts.put(id, def);
            }
            boolean anyEnabled = rifts.values().stream().anyMatch(r -> r.enabled() && r.weight() > 0);
            if (!anyEnabled) issues.error("rifts.yml", "at least one enabled rift type with weight > 0 is required");
        }

        return new RiftConfig(main, settings, enemies, arenas, challenges, tables, sets, rifts);
    }

    // ------------------------------------------------------------------ enemies

    private static EnemyDef parseEnemy(String id, ConfigurationSection s, ConfigIssues issues) {
        String p = "enemies.yml enemies." + id;
        String rawType = s.getString("type");
        if (rawType == null) {
            issues.error(p + ".type", "is required");
            return null;
        }
        EntityType type = Parse.enumVal(EntityType.class, rawType, null, p + ".type", issues);
        if (type == null) return null;
        Class<?> cls = type.getEntityClass();
        if (!type.isSpawnable() || !type.isAlive() || cls == null || !Mob.class.isAssignableFrom(cls) || DENIED.contains(type)) {
            issues.error(p + ".type", type + " cannot be used as a rift enemy (must be a spawnable mob; dragons, withers, endermen and shulkers are blocked)");
            return null;
        }
        double health = s.getDouble("health", 20);
        if (health < 1 || health > 1024) {
            issues.error(p + ".health", "must be between 1 and 1024");
            return null;
        }
        double scale = s.getDouble("scale", 1.0);
        if (scale < 0.0625 || scale > 16) {
            issues.error(p + ".scale", "must be between 0.0625 and 16");
            return null;
        }
        Map<String, Material> equipment = new LinkedHashMap<>();
        ConfigurationSection eq = s.getConfigurationSection("equipment");
        if (eq != null) {
            for (String slot : eq.getKeys(false)) {
                if (!EQUIPMENT_SLOTS.contains(slot)) {
                    issues.error(p + ".equipment." + slot, "unknown slot (use helmet, chestplate, leggings, boots, mainhand, offhand)");
                    continue;
                }
                Material m = Parse.material(eq.getString(slot), p + ".equipment." + slot, issues);
                if (m != null) equipment.put(slot, m);
            }
        }
        List<AbilityDef> abilities = new ArrayList<>();
        int idx = 0;
        for (Map<?, ?> m : s.getMapList("abilities")) {
            ConfigurationSection a = Parse.sectionOf(m);
            String ap = p + ".abilities[" + idx + "]";
            AbilityType at = Parse.enumVal(AbilityType.class, a.getString("type"), null, ap + ".type", issues);
            if (at == null && a.getString("type") == null) issues.error(ap + ".type", "is required");
            if (at != null) {
                int cd = Math.max(1, (int) Math.round(a.getDouble("cooldown-seconds", 8) * 20));
                abilities.add(new AbilityDef(at, cd, a.getDouble("power", 6), Math.max(1, a.getDouble("radius", 5)),
                        Math.max(1, Math.min(10, a.getInt("count", 2))), a.getString("enemy", "")));
            }
            idx++;
        }
        return new EnemyDef(id, type, s.getString("name", id), health, s.getDouble("damage", -1),
                s.getDouble("speed", -1), s.getDouble("armor", -1), s.getDouble("knockback-resistance", -1),
                scale, equipment, abilities, s.getBoolean("boss", false), s.getBoolean("glow", false));
    }

    // ------------------------------------------------------------------ arenas

    private static ArenaTemplate parseArena(String id, ConfigurationSection s, ConfigIssues issues) {
        String p = "arenas.yml arenas." + id;
        int radius = s.getInt("radius", 20);
        if (radius < 4 || radius > 60) {
            issues.error(p + ".radius", "must be between 4 and 60");
            return null;
        }
        int[] spawn = Parse.triple(s, "spawn-offset", new int[]{0, 0, 4});
        if (Math.abs(spawn[0]) < 3 && Math.abs(spawn[2]) < 3) {
            issues.warn(p + ".spawn-offset", "too close to the arena centre (objectives live there); using z=4");
            spawn = new int[]{spawn[0], spawn[1], 4};
        }
        List<StructureOp> ops = new ArrayList<>();
        List<? extends Map<?, ?>> layers = s.getMapList("layers");
        if (layers.isEmpty()) issues.error(p + ".layers", "needs at least one layer (a floor)");
        int li = 0;
        for (Map<?, ?> m : layers) {
            ConfigurationSection l = Parse.sectionOf(m);
            String lp = p + ".layers[" + li++ + "]";
            Shape shape = Parse.enumVal(Shape.class, l.getString("shape"), null, lp + ".shape", issues);
            if (shape == null) {
                if (l.getString("shape") == null) issues.error(lp + ".shape", "is required");
                continue;
            }
            Map<Material, Double> mats = new LinkedHashMap<>();
            ConfigurationSection ms = l.getConfigurationSection("materials");
            if (ms != null) {
                for (String k : ms.getKeys(false)) {
                    Material mat = Parse.material(k, lp + ".materials." + k, issues);
                    if (mat != null) mats.put(mat, ms.getDouble(k, 1));
                }
            } else {
                Material mat = Parse.material(l.getString("material"), lp + ".material", issues);
                if (mat != null) mats.put(mat, 1.0);
            }
            WeightedTable<Material> table = new WeightedTable<>(mats.keySet(), mats::get);
            if (table.isEmpty()) {
                issues.error(lp, "no usable material");
                continue;
            }
            int r = l.getInt("radius", 0);
            int height = Math.max(1, Math.min(64, l.getInt("height", 1)));
            int count = Math.max(1, Math.min(64, l.getInt("count", 4)));
            int[] min = Parse.triple(l, "min", new int[]{0, 0, 0});
            int[] max = Parse.triple(l, "max", new int[]{0, 0, 0});
            if (shape != Shape.BOX && (r < 1 || r > 60)) {
                issues.error(lp + ".radius", "must be between 1 and 60");
                continue;
            }
            if (shape == Shape.BOX && (!l.isList("min") || !l.isList("max"))) {
                issues.error(lp, "BOX needs min: [x,y,z] and max: [x,y,z]");
                continue;
            }
            ops.add(new StructureOp(shape, table, r, l.getInt("y", 0), height, count, min, max));
        }
        WeatherSetting weather = Parse.enumVal(WeatherSetting.class, s.getString("weather", "CLEAR"), WeatherSetting.CLEAR, p + ".weather", issues);

        List<ParticleDef> particles = new ArrayList<>();
        int pi = 0;
        for (Map<?, ?> m : s.getMapList("particles")) {
            ConfigurationSection a = Parse.sectionOf(m);
            String pp = p + ".particles[" + pi++ + "]";
            Particle part = Parse.particle(a.getString("particle"), null, pp + ".particle", issues);
            if (part == null) {
                if (a.getString("particle") == null) issues.error(pp + ".particle", "is required");
                continue;
            }
            List<Double> off = a.getDoubleList("offset");
            double ox = off.size() == 3 ? off.get(0) : 3, oy = off.size() == 3 ? off.get(1) : 2, oz = off.size() == 3 ? off.get(2) : 3;
            particles.add(new ParticleDef(part, Math.max(1, Math.min(60, a.getInt("count", 5))), ox, oy, oz,
                    a.getDouble("speed", 0.01), Math.max(2, a.getInt("interval-ticks", 20))));
        }
        List<SoundDef> sounds = new ArrayList<>();
        int si = 0;
        for (Map<?, ?> m : s.getMapList("sounds")) {
            ConfigurationSection a = Parse.sectionOf(m);
            String sp = p + ".sounds[" + si++ + "]";
            String key = a.getString("sound", "").toLowerCase(Locale.ROOT);
            if (!Parse.KEY.matcher(key).matches()) {
                issues.error(sp + ".sound", "invalid sound key '" + key + "' (example: ambient.cave)");
                continue;
            }
            sounds.add(new SoundDef(key, (float) a.getDouble("volume", 0.5), (float) a.getDouble("pitch", 1.0),
                    Math.max(20, a.getInt("interval-ticks", 200))));
        }
        List<EffectDef> effects = Parse.effects(s.getMapList("effects"), p + ".effects", issues);
        return new ArenaTemplate(id, s.getString("name", id), radius, spawn, ops,
                Math.max(0, Math.min(15, s.getInt("light.level", 0))),
                s.getInt("light.height", 8), Math.max(2, s.getInt("light.spacing", 6)),
                s.getLong("time", 18000), weather == null ? WeatherSetting.CLEAR : weather,
                particles, sounds, effects);
    }

    // ------------------------------------------------------------------ challenges

    private static ChallengeDef parseChallenge(String id, ConfigurationSection s, Map<String, EnemyDef> enemies,
                                               ConfigIssues issues) {
        String p = "challenges.yml challenges." + id;
        String rawType = s.getString("type");
        if (rawType == null) {
            issues.error(p + ".type", "is required");
            return null;
        }
        ChallengeType type = Parse.enumVal(ChallengeType.class, rawType, null, p + ".type", issues);
        if (type == null) return null;
        int before = issues.errors().size();
        switch (type) {
            case KILL -> {
                if (s.getInt("count", 10) < 1) issues.error(p + ".count", "must be >= 1");
                requireEnemies(s, p, enemies, issues);
            }
            case MINIBOSS -> {
                String boss = s.getString("boss");
                if (boss == null || !enemies.containsKey(boss)) issues.error(p + ".boss", "must reference an existing enemy id");
                if (s.isConfigurationSection("enemies")) requireEnemies(s, p, enemies, issues);
            }
            case SURVIVE -> {
                if (s.getInt("duration-seconds", 60) < 5) issues.error(p + ".duration-seconds", "must be >= 5");
                requireEnemies(s, p, enemies, issues);
            }
            case DEFEND -> {
                if (s.getInt("duration-seconds", 90) < 5) issues.error(p + ".duration-seconds", "must be >= 5");
                if (s.getDouble("objective-health", 200) <= 0) issues.error(p + ".objective-health", "must be > 0");
                requireEnemies(s, p, enemies, issues);
                if (s.contains("objective-material")) Parse.material(s.getString("objective-material"), p + ".objective-material", issues);
            }
            case FIND, ACTIVATE -> {
                int c = s.getInt("count", 3);
                if (c < 1 || c > 32) issues.error(p + ".count", "must be between 1 and 32");
                Parse.material(s.getString("material"), p + ".material", issues);
                if (s.contains("activated-material")) Parse.material(s.getString("activated-material"), p + ".activated-material", issues);
            }
            case COLLECT -> {
                int amount = s.getInt("amount", 5);
                if (amount < 1 || amount > 64) issues.error(p + ".amount", "must be between 1 and 64");
                if (s.getInt("scatter", amount + 2) < amount) issues.error(p + ".scatter", "must be >= amount");
                Parse.material(s.getString("material"), p + ".material", issues);
            }
            case PARKOUR -> {
                int pl = s.getInt("platforms", 12);
                if (pl < 3 || pl > 60) issues.error(p + ".platforms", "must be between 3 and 60");
                if (s.contains("material")) Parse.material(s.getString("material"), p + ".material", issues);
                String req = s.getString("require", "ANY").toUpperCase(Locale.ROOT);
                if (!req.equals("ANY") && !req.equals("ALL")) issues.error(p + ".require", "must be ANY or ALL");
            }
        }
        if (issues.errors().size() > before) return null;
        return new ChallengeDef(id, type, s.getString("name", id), s.getString("description", ""), s);
    }

    private static void requireEnemies(ConfigurationSection s, String p, Map<String, EnemyDef> enemies, ConfigIssues issues) {
        ConfigurationSection e = s.getConfigurationSection("enemies");
        if (e == null || e.getKeys(false).isEmpty()) {
            issues.error(p + ".enemies", "needs at least one enemy id with a weight");
            return;
        }
        boolean any = false;
        for (String k : e.getKeys(false)) {
            if (!enemies.containsKey(k)) {
                issues.error(p + ".enemies." + k, "unknown enemy id");
            } else if (e.getDouble(k) <= 0) {
                issues.error(p + ".enemies." + k, "weight must be > 0");
            } else {
                any = true;
            }
        }
        if (!any && !issues.hasErrors()) issues.error(p + ".enemies", "no usable enemies");
    }

    // ------------------------------------------------------------------ rewards

    private static RewardTable parseTable(String id, ConfigurationSection s, ConfigIssues issues) {
        String p = "rewards.yml tables." + id;
        List<RewardEntry> entries = new ArrayList<>();
        int i = 0;
        for (Map<?, ?> m : s.getMapList("entries")) {
            ConfigurationSection e = Parse.sectionOf(m);
            String ep = p + ".entries[" + i++ + "]";
            RewardType type = Parse.enumVal(RewardType.class, e.getString("type", "ITEM"), RewardType.ITEM, ep + ".type", issues);
            if (type == null) continue;
            double weight = e.getDouble("weight", 1);
            if (weight <= 0) {
                issues.error(ep + ".weight", "must be > 0");
                continue;
            }
            String rarity = e.getString("rarity", "common");
            String collectible = e.getString("collectible");
            if (type == RewardType.ITEM) {
                Material mat = Parse.material(e.getString("material"), ep + ".material", issues);
                int[] range = Parse.range(e.get("amount"), 1, 1);
                if (range == null) {
                    issues.error(ep + ".amount", "must be a positive number or a range like 4-8");
                    continue;
                }
                if (mat == null) continue;
                Map<String, Integer> ench = new LinkedHashMap<>();
                ConfigurationSection es = e.getConfigurationSection("enchants");
                if (es != null) {
                    for (String k : es.getKeys(false)) ench.put(k.toLowerCase(Locale.ROOT), Math.max(1, Math.min(255, es.getInt(k, 1))));
                }
                ItemSpec spec = new ItemSpec(mat, range[0], range[1], e.getString("name"), e.getStringList("lore"),
                        ench, e.getInt("custom-model-data", 0), e.getBoolean("glow", false));
                String label = e.getString("label", e.getString("name", mat.name()));
                entries.add(new RewardEntry(type, weight, spec, null, label, rarity, collectible));
            } else {
                String cmd = e.getString("command", "").trim();
                if (cmd.startsWith("/")) cmd = cmd.substring(1);
                if (cmd.isEmpty()) {
                    issues.error(ep + ".command", "is required for COMMAND rewards");
                    continue;
                }
                entries.add(new RewardEntry(type, weight, null, cmd, e.getString("label", "Reward"), rarity, collectible));
            }
        }
        if (entries.isEmpty()) {
            issues.error(p + ".entries", "needs at least one valid entry");
            return null;
        }
        return new RewardTable(id, List.copyOf(entries), new WeightedTable<>(entries, RewardEntry::weight));
    }

    private static RewardSlot slot(ConfigurationSection s, String name, Map<String, RewardTable> tables,
                                   ConfigIssues issues, String setId) {
        ConfigurationSection x = s.getConfigurationSection(name);
        if (x == null) return null;
        String p = "rewards.yml reward-sets." + setId + "." + name;
        String table = x.getString("table");
        if (table == null || !tables.containsKey(table)) {
            issues.error(p + ".table", "unknown reward table '" + table + "'");
            return null;
        }
        int rolls = x.getInt("rolls", 1);
        if (rolls < 1 || rolls > 50) {
            issues.error(p + ".rolls", "must be between 1 and 50");
            return null;
        }
        double chance = x.getDouble("chance", 1.0);
        if (chance < 0 || chance > 1) {
            issues.error(p + ".chance", "must be between 0 and 1");
            return null;
        }
        return new RewardSlot(table, rolls, chance);
    }

    // ------------------------------------------------------------------ rifts

    private static RiftTypeDef parseRift(String id, ConfigurationSection s, Map<String, ArenaTemplate> arenas,
                                         Map<String, ChallengeDef> challenges, Map<String, RewardSet> sets,
                                         ConfigIssues issues) {
        String p = "rifts.yml rifts." + id;
        int before = issues.errors().size();
        Rarity rarity = Parse.enumVal(Rarity.class, s.getString("rarity"), Rarity.COMMON, p + ".rarity", issues);
        double weight = s.getDouble("weight", 10);
        if (weight < 0) issues.error(p + ".weight", "must be >= 0");
        Material icon = s.contains("icon") ? Parse.material(s.getString("icon"), p + ".icon", issues) : Material.ENDER_EYE;
        BossBar.Color color = Parse.enumVal(BossBar.Color.class, s.getString("bar-color"), BossBar.Color.PURPLE, p + ".bar-color", issues);
        Particle particle = Parse.particle(s.getString("portal-particle"), Particle.PORTAL, p + ".portal-particle", issues);

        int portal = s.getInt("portal-duration-seconds", 300);
        int startDelay = s.getInt("start-delay-seconds", 15);
        int joinWindow = s.getInt("join-window-seconds", 60);
        int timeLimit = s.getInt("time-limit-seconds", 900);
        int maxPlayers = s.getInt("max-players", 8);
        if (portal < 10) issues.error(p + ".portal-duration-seconds", "must be >= 10");
        if (startDelay < 3) issues.error(p + ".start-delay-seconds", "must be >= 3");
        if (joinWindow < 0) issues.error(p + ".join-window-seconds", "must be >= 0");
        if (timeLimit != 0 && timeLimit < 30) issues.error(p + ".time-limit-seconds", "must be 0 (unlimited) or >= 30");
        if (maxPlayers < 1 || maxPlayers > 100) issues.error(p + ".max-players", "must be between 1 and 100");

        double difficulty = s.getDouble("difficulty", 1.0);
        if (difficulty <= 0) issues.error(p + ".difficulty", "must be > 0");
        double hm = s.getDouble("enemy-health-multiplier", difficulty);
        double dm = s.getDouble("enemy-damage-multiplier", difficulty);
        if (hm <= 0 || dm <= 0) issues.error(p, "enemy multipliers must be > 0");

        String arena = s.getString("arena");
        if (arena == null || !arenas.containsKey(arena)) issues.error(p + ".arena", "unknown arena '" + arena + "'");
        String rewardSet = s.getString("reward-set");
        if (rewardSet == null || !sets.containsKey(rewardSet)) issues.error(p + ".reward-set", "unknown reward set '" + rewardSet + "'");

        ChallengeMode mode = ChallengeMode.SEQUENCE;
        List<String> list = new ArrayList<>();
        int pick = 0;
        ConfigurationSection ch = s.getConfigurationSection("challenges");
        if (ch == null) {
            issues.error(p + ".challenges", "is required");
        } else {
            ChallengeMode m = Parse.enumVal(ChallengeMode.class, ch.getString("mode", "SEQUENCE"), ChallengeMode.SEQUENCE, p + ".challenges.mode", issues);
            if (m != null) mode = m;
            list.addAll(ch.getStringList("list"));
            if (list.isEmpty()) issues.error(p + ".challenges.list", "needs at least one challenge id");
            for (String cid : list) {
                if (!challenges.containsKey(cid)) issues.error(p + ".challenges.list", "unknown challenge '" + cid + "'");
            }
            pick = ch.getInt("pick", list.size());
            if (mode == ChallengeMode.RANDOM && (pick < 1 || pick > list.size())) {
                issues.error(p + ".challenges.pick", "must be between 1 and the size of the list (" + list.size() + ")");
            }
        }
        List<EffectDef> effects = Parse.effects(s.getMapList("effects"), p + ".effects", issues);
        if (issues.errors().size() > before || rarity == null || color == null || particle == null || icon == null) return null;
        return new RiftTypeDef(id, s.getString("display-name", id), rarity, weight, s.getBoolean("enabled", true), icon,
                s.getStringList("description"), color, particle, portal, startDelay, joinWindow, timeLimit,
                maxPlayers, difficulty, s.getString("difficulty-label", "Normal"), hm, dm, arena, mode,
                List.copyOf(list), pick, rewardSet, effects, s.getStringList("worlds"));
    }
}
