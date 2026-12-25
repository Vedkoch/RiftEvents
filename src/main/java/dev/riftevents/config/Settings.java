package dev.riftevents.config;

import dev.riftevents.model.Defs.Rarity;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Typed view of config.yml. Missing keys fall back to defaults and invalid values are reported. */
public final class Settings {
    public enum BarMode { ALL, NEARBY, NONE }

    public final boolean schedulerEnabled;
    public final int minIntervalSec;
    public final int maxIntervalSec;
    public final int maxConcurrent;
    public final int minOnline;

    public final List<String> spawnWorlds;
    public final int spawnMinRadius;
    public final int spawnMaxRadius;
    public final int spawnAttempts;
    public final int minRiftDistance;
    public final Set<String> blockedBiomes;

    public final double portalRadius;
    public final List<Integer> countdownMarks;
    public final boolean beamEnabled;

    public final boolean announceGlobal;
    public final Rarity titleMinRarity;
    public final String revealMode;
    public final String announceSound;
    public final BarMode barMode;
    public final double barNearbyRadius;

    public final String arenaWorld;
    public final int slotSpacing;
    public final int maxSlots;
    public final int blocksPerTick;
    public final int emptyGraceSec;
    public final int lives;
    public final int closeDelaySec;
    public final int failCloseDelaySec;
    public final boolean keepInventory;
    public final boolean pvp;
    public final boolean forceSurvival;
    public final boolean purgeOnStartup;
    public final Set<String> allowedCommands;

    public final int tickInterval;
    public final int maxEnemiesPerRift;
    public final int maxEnemiesTotal;
    public final int abilityInterval;
    public final int retargetInterval;

    public final double scalingHealth;
    public final double scalingDamage;

    public final boolean requirePresence;

    public final String storageType;
    public final String sqliteFile;
    public final String mysqlHost;
    public final int mysqlPort;
    public final String mysqlDb;
    public final String mysqlUser;
    public final String mysqlPass;
    public final boolean mysqlSsl;

    public final boolean locateEnabled;
    public final String locateMode;
    public final int locateCooldownSec;

    public Settings(ConfigurationSection c, ConfigIssues issues) {
        schedulerEnabled = c.getBoolean("scheduler.enabled", true);
        int minI = c.getInt("scheduler.min-interval-seconds", 1800);
        int maxI = c.getInt("scheduler.max-interval-seconds", 3600);
        if (minI < 10) {
            issues.error("config.yml scheduler.min-interval-seconds", "must be >= 10");
            minI = 10;
        }
        if (maxI < minI) {
            issues.error("config.yml scheduler.max-interval-seconds", "must be >= min-interval-seconds");
            maxI = minI;
        }
        minIntervalSec = minI;
        maxIntervalSec = maxI;
        int conc = c.getInt("scheduler.max-concurrent-rifts", 3);
        if (conc < 1) {
            issues.error("config.yml scheduler.max-concurrent-rifts", "must be >= 1");
            conc = 1;
        }
        maxConcurrent = conc;
        minOnline = Math.max(0, c.getInt("scheduler.min-online-players", 1));

        List<String> worlds = c.getStringList("spawn.worlds");
        spawnWorlds = worlds.isEmpty() ? List.of("world") : List.copyOf(worlds);
        int minR = Math.max(0, c.getInt("spawn.min-radius", 200));
        int maxR = c.getInt("spawn.max-radius", 3000);
        if (maxR <= minR) {
            issues.error("config.yml spawn.max-radius", "must be greater than spawn.min-radius");
            maxR = minR + 100;
        }
        spawnMinRadius = minR;
        spawnMaxRadius = maxR;
        spawnAttempts = Math.max(1, c.getInt("spawn.attempts", 20));
        minRiftDistance = Math.max(0, c.getInt("spawn.min-distance-between-rifts", 300));
        Set<String> biomes = new HashSet<>();
        for (String b : c.getStringList("spawn.blocked-biomes")) biomes.add(b.toLowerCase(Locale.ROOT));
        blockedBiomes = Collections.unmodifiableSet(biomes);

        portalRadius = Math.max(1.0, c.getDouble("portal.radius", 2.0));
        List<Integer> marks = new ArrayList<>(c.getIntegerList("portal.countdown-marks"));
        marks.sort(Collections.reverseOrder());
        countdownMarks = List.copyOf(marks);
        beamEnabled = c.getBoolean("portal.beam", true);

        announceGlobal = c.getBoolean("announcements.global", true);
        Rarity tr = Parse.enumVal(Rarity.class, c.getString("announcements.title-min-rarity", "RARE"), Rarity.RARE,
                "config.yml announcements.title-min-rarity", issues);
        titleMinRarity = tr == null ? Rarity.RARE : tr;
        String reveal = c.getString("announcements.reveal-location", "REGION").toUpperCase(Locale.ROOT);
        if (!reveal.equals("NONE") && !reveal.equals("REGION") && !reveal.equals("EXACT")) {
            issues.error("config.yml announcements.reveal-location", "must be NONE, REGION or EXACT");
            reveal = "REGION";
        }
        revealMode = reveal;
        announceSound = c.getString("announcements.sound", "block.end_portal.spawn");
        BarMode bm = Parse.enumVal(BarMode.class, c.getString("announcements.bossbar", "ALL"), BarMode.ALL,
                "config.yml announcements.bossbar", issues);
        barMode = bm == null ? BarMode.ALL : bm;
        barNearbyRadius = Math.max(8, c.getDouble("announcements.bossbar-nearby-radius", 128));

        String aw = c.getString("arena.world-name", "rift_arenas");
        if (!aw.matches("[A-Za-z0-9_\\-]+")) {
            issues.error("config.yml arena.world-name", "only letters, digits, '_' and '-' are allowed");
            aw = "rift_arenas";
        }
        arenaWorld = aw;
        int spacing = c.getInt("arena.slot-spacing", 512);
        if (spacing < 300) {
            issues.error("config.yml arena.slot-spacing", "must be >= 300 so arenas never overlap");
            spacing = 300;
        }
        slotSpacing = spacing;
        maxSlots = Math.max(1, Math.min(256, c.getInt("arena.max-slots", 32)));
        blocksPerTick = Math.max(200, c.getInt("arena.blocks-per-tick", 3000));
        emptyGraceSec = Math.max(5, c.getInt("arena.empty-grace-seconds", 30));
        lives = Math.max(0, c.getInt("arena.lives", 3));
        closeDelaySec = Math.max(0, c.getInt("arena.close-delay-seconds", 15));
        failCloseDelaySec = Math.max(0, c.getInt("arena.fail-close-delay-seconds", 8));
        keepInventory = c.getBoolean("arena.keep-inventory", true);
        pvp = c.getBoolean("arena.pvp", false);
        forceSurvival = c.getBoolean("arena.force-survival", true);
        purgeOnStartup = c.getBoolean("arena.purge-on-startup", true);
        Set<String> cmds = new HashSet<>();
        for (String s : c.getStringList("arena.allowed-commands")) cmds.add(s.toLowerCase(Locale.ROOT));
        allowedCommands = Collections.unmodifiableSet(cmds);

        tickInterval = Math.max(2, Math.min(20, c.getInt("performance.tick-interval", 10)));
        maxEnemiesPerRift = Math.max(1, c.getInt("performance.max-enemies-per-rift", 30));
        maxEnemiesTotal = Math.max(maxEnemiesPerRift, c.getInt("performance.max-enemies-total", 80));
        abilityInterval = Math.max(tickInterval, c.getInt("performance.ability-interval", 20));
        retargetInterval = Math.max(tickInterval, c.getInt("performance.retarget-interval", 40));

        scalingHealth = Math.max(0, c.getDouble("scaling.per-extra-player-health", 0.25));
        scalingDamage = Math.max(0, c.getDouble("scaling.per-extra-player-damage", 0.10));

        requirePresence = c.getBoolean("rewards.require-presence", true);

        String st = c.getString("storage.type", "sqlite").toLowerCase(Locale.ROOT);
        if (!st.equals("sqlite") && !st.equals("mysql")) {
            issues.error("config.yml storage.type", "must be sqlite or mysql");
            st = "sqlite";
        }
        storageType = st;
        sqliteFile = c.getString("storage.sqlite-file", "rift-data.db");
        mysqlHost = c.getString("storage.mysql.host", "localhost");
        mysqlPort = c.getInt("storage.mysql.port", 3306);
        mysqlDb = c.getString("storage.mysql.database", "riftevents");
        mysqlUser = c.getString("storage.mysql.username", "root");
        mysqlPass = c.getString("storage.mysql.password", "");
        mysqlSsl = c.getBoolean("storage.mysql.use-ssl", false);

        locateEnabled = c.getBoolean("locate.enabled", true);
        String lm = c.getString("locate.mode", "DIRECTION").toUpperCase(Locale.ROOT);
        if (!lm.equals("EXACT") && !lm.equals("DIRECTION") && !lm.equals("APPROXIMATE")) {
            issues.error("config.yml locate.mode", "must be EXACT, APPROXIMATE or DIRECTION");
            lm = "DIRECTION";
        }
        locateMode = lm;
        locateCooldownSec = Math.max(0, c.getInt("locate.cooldown-seconds", 10));
    }
}
