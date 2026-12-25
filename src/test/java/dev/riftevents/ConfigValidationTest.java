package dev.riftevents;

import dev.riftevents.config.ConfigIssues;
import dev.riftevents.config.RiftConfig;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Invalid configuration files must be reported (never thrown) and must never produce a usable config. */
class ConfigValidationTest {
    private static final String ENEMIES = """
            enemies:
              zed:
                type: ZOMBIE
                health: 20
              warlord:
                type: ZOMBIE
                health: 100
                boss: true
            """;
    private static final String ARENAS = """
            arenas:
              a:
                radius: 10
                layers:
                  - { shape: DISK, radius: 10, y: -1, material: STONE }
            """;
    private static final String CHALLENGES = """
            challenges:
              kill:
                type: KILL
                count: 3
                enemies: { zed: 1 }
              boss:
                type: MINIBOSS
                boss: warlord
            """;
    private static final String REWARDS = """
            tables:
              t:
                entries:
                  - { type: COMMAND, weight: 1, command: "say {player}" }
                  - { type: ITEM, weight: 2, material: DIAMOND, amount: 1-3 }
            reward-sets:
              s:
                completion: { table: t, rolls: 1 }
            """;
    private static final String RIFTS = """
            rifts:
              r:
                arena: a
                reward-set: s
                challenges: { mode: SEQUENCE, list: [kill, boss] }
            """;

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return y;
    }

    private static ConfigIssues parse(String rifts, String challenges, String enemies, String rewards, String arenas, String main, RiftConfig[] out) {
        ConfigIssues issues = new ConfigIssues();
        out[0] = RiftConfig.parse(yaml(main), yaml(rifts), yaml(challenges), yaml(enemies), yaml(rewards), yaml(arenas), issues);
        return issues;
    }

    private static ConfigIssues parse(String rifts, String challenges, String enemies, String rewards, String arenas) {
        return parse(rifts, challenges, enemies, rewards, arenas, "", new RiftConfig[1]);
    }

    @Test
    void validConfigurationHasNoErrors() {
        RiftConfig[] out = new RiftConfig[1];
        ConfigIssues issues = parse(RIFTS, CHALLENGES, ENEMIES, REWARDS, ARENAS, "", out);
        assertEquals(java.util.List.of(), issues.errors());
        RiftConfig cfg = out[0];
        assertNotNull(cfg);
        assertEquals(2, cfg.enemies.size());
        assertTrue(cfg.enemies.get("warlord").boss());
        assertEquals(1, cfg.rifts.size());
        assertEquals(java.util.List.of("kill", "boss"), cfg.rifts.get("r").challengeIds());
        assertEquals(2, cfg.tables.get("t").entries().size());
        assertEquals(3, cfg.settings.maxConcurrent);
    }

    @Test
    void malformedYamlThrowsAtLoadTimeAndIsCaughtByTheManager() {
        // ConfigManager catches InvalidConfigurationException and reports it as an error for that file
        assertThrows(InvalidConfigurationException.class, () -> new YamlConfiguration().loadFromString("rifts:\n  r: [unclosed"));
    }

    @Test
    void missingSectionsAreErrors() {
        ConfigIssues issues = parse("other: 1", "other: 1", "other: 1", "other: 1", "other: 1");
        assertTrue(issues.hasErrors());
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("rifts.yml"));
        assertTrue(all.contains("challenges.yml"));
        assertTrue(all.contains("enemies.yml"));
        assertTrue(all.contains("rewards.yml"));
        assertTrue(all.contains("arenas.yml"));
    }

    @Test
    void riftReferencingUnknownChallengeArenaOrRewardSetIsRejected() {
        String bad = """
                rifts:
                  r:
                    arena: nope
                    reward-set: nothing
                    challenges: { mode: SEQUENCE, list: [kill, ghost] }
                """;
        ConfigIssues issues = parse(bad, CHALLENGES, ENEMIES, REWARDS, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("unknown arena 'nope'"), all);
        assertTrue(all.contains("unknown reward set 'nothing'"), all);
        assertTrue(all.contains("unknown challenge 'ghost'"), all);
    }

    @Test
    void emptyChallengeListIsRejected() {
        String bad = RIFTS.replace("[kill, boss]", "[]");
        assertTrue(parse(bad, CHALLENGES, ENEMIES, REWARDS, ARENAS).hasErrors());
    }

    @Test
    void randomPickLargerThanThePoolIsRejected() {
        String bad = RIFTS.replace("mode: SEQUENCE", "mode: RANDOM, pick: 5");
        ConfigIssues issues = parse(bad, CHALLENGES, ENEMIES, REWARDS, ARENAS);
        assertTrue(String.join("\n", issues.errors()).contains("challenges.pick"));
    }

    @Test
    void challengeWithUnknownEnemyOrBossIsRejected() {
        String bad = """
                challenges:
                  kill:
                    type: KILL
                    count: 3
                    enemies: { ghost: 1 }
                  boss:
                    type: MINIBOSS
                    boss: nobody
                """;
        ConfigIssues issues = parse(RIFTS, bad, ENEMIES, REWARDS, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("unknown enemy id"), all);
        assertTrue(all.contains("challenges.boss.boss"), all);
    }

    @Test
    void invalidChallengeTypeAndValuesAreRejected() {
        String bad = """
                challenges:
                  a:
                    type: DANCE
                  b:
                    type: KILL
                    count: 0
                    enemies: { zed: 1 }
                  c:
                    type: SURVIVE
                    duration-seconds: 1
                    enemies: { zed: 1 }
                  d:
                    type: PARKOUR
                    platforms: 500
                """;
        ConfigIssues issues = parse(RIFTS, bad, ENEMIES, REWARDS, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("unknown value 'DANCE'"), all);
        assertTrue(all.contains("challenges.b.count"), all);
        assertTrue(all.contains("challenges.c.duration-seconds"), all);
        assertTrue(all.contains("challenges.d.platforms"), all);
    }

    @Test
    void invalidEnemiesAreRejected() {
        String bad = """
                enemies:
                  a:
                    type: ENDER_DRAGON
                  b:
                    type: ZOMBIE
                    health: -5
                  c:
                    health: 10
                  d:
                    type: NOT_A_MOB
                  e:
                    type: ZOMBIE
                    abilities:
                      - { type: SUMMON, enemy: ghost }
                      - { type: TELEPORT_HOME }
                """;
        ConfigIssues issues = parse(RIFTS, CHALLENGES, bad, REWARDS, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("cannot be used as a rift enemy"), all);
        assertTrue(all.contains("enemies.b.health"), all);
        assertTrue(all.contains("enemies.c.type"), all);
        assertTrue(all.contains("unknown value 'NOT_A_MOB'"), all);
        assertTrue(all.contains("SUMMON references unknown enemy 'ghost'"), all);
        assertTrue(all.contains("unknown value 'TELEPORT_HOME'"), all);
    }

    @Test
    void invalidRewardTablesAreRejected() {
        String bad = """
                tables:
                  empty:
                    entries: []
                  t:
                    entries:
                      - { type: ITEM, weight: -1, material: DIAMOND }
                      - { type: ITEM, weight: 1, material: NOT_AN_ITEM }
                      - { type: ITEM, weight: 1, material: DIAMOND, amount: "x-y" }
                      - { type: COMMAND, weight: 1 }
                      - { type: ITEM, weight: 1, material: DIAMOND, amount: 2 }
                reward-sets:
                  s:
                    completion: { table: missing, rolls: 1 }
                    bonus: { table: t, rolls: 0 }
                    first-completion: { table: t, rolls: 1, chance: 1.5 }
                """;
        ConfigIssues issues = parse(RIFTS, CHALLENGES, ENEMIES, bad, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("tables.empty.entries"), all);
        assertTrue(all.contains(".weight"), all);
        assertTrue(all.contains("unknown material 'NOT_AN_ITEM'"), all);
        assertTrue(all.contains(".amount"), all);
        assertTrue(all.contains("is required for COMMAND rewards"), all);
        assertTrue(all.contains("unknown reward table 'missing'"), all);
        assertTrue(all.contains("reward-sets.s.bonus.rolls"), all);
        assertTrue(all.contains("reward-sets.s.first-completion.chance"), all);
    }

    @Test
    void invalidArenasAreRejected() {
        String bad = """
                arenas:
                  tiny:
                    radius: 1
                    layers: []
                  nolayers:
                    radius: 10
                    layers: []
                  badshape:
                    radius: 10
                    layers:
                      - { shape: BLOB, radius: 5, material: STONE }
                      - { shape: DISK, radius: 5, material: NOT_A_BLOCK }
                """;
        ConfigIssues issues = parse(RIFTS, CHALLENGES, ENEMIES, REWARDS, bad);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("arenas.tiny.radius"), all);
        assertTrue(all.contains("arenas.nolayers.layers"), all);
        assertTrue(all.contains("unknown value 'BLOB'"), all);
        assertTrue(all.contains("unknown material 'NOT_A_BLOCK'"), all);
    }

    @Test
    void riftNumbersAreValidated() {
        String bad = """
                rifts:
                  r:
                    arena: a
                    reward-set: s
                    rarity: MYTHIC
                    weight: -3
                    portal-duration-seconds: 1
                    max-players: 0
                    difficulty: 0
                    challenges: { list: [kill] }
                """;
        ConfigIssues issues = parse(bad, CHALLENGES, ENEMIES, REWARDS, ARENAS);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("unknown value 'MYTHIC'"), all);
        assertTrue(all.contains("rifts.r.weight"), all);
        assertTrue(all.contains("portal-duration-seconds"), all);
        assertTrue(all.contains("max-players"), all);
        assertTrue(all.contains("difficulty"), all);
    }

    @Test
    void atLeastOneEnabledRiftTypeIsRequired() {
        String bad = RIFTS.replace("arena: a", "enabled: false\n    arena: a");
        ConfigIssues issues = parse(bad, CHALLENGES, ENEMIES, REWARDS, ARENAS);
        assertTrue(String.join("\n", issues.errors()).contains("at least one enabled rift type"));
    }

    @Test
    void invalidMainSettingsAreReported() {
        String main = """
                scheduler:
                  min-interval-seconds: 600
                  max-interval-seconds: 60
                  max-concurrent-rifts: 0
                spawn:
                  min-radius: 500
                  max-radius: 100
                arena:
                  world-name: "../etc"
                  slot-spacing: 10
                storage:
                  type: mongodb
                locate:
                  mode: PSYCHIC
                announcements:
                  reveal-location: ALWAYS
                """;
        RiftConfig[] out = new RiftConfig[1];
        ConfigIssues issues = parse(RIFTS, CHALLENGES, ENEMIES, REWARDS, ARENAS, main, out);
        String all = String.join("\n", issues.errors());
        assertTrue(all.contains("max-interval-seconds"), all);
        assertTrue(all.contains("max-concurrent-rifts"), all);
        assertTrue(all.contains("spawn.max-radius"), all);
        assertTrue(all.contains("arena.world-name"), all);
        assertTrue(all.contains("slot-spacing"), all);
        assertTrue(all.contains("storage.type"), all);
        assertTrue(all.contains("locate.mode"), all);
        assertTrue(all.contains("reveal-location"), all);
    }

    @Test
    void nothingIsThrownForGarbageInput() {
        ConfigIssues issues = parse("rifts: 5", "challenges: [1,2]", "enemies: hello", "tables: x", "arenas: true");
        assertTrue(issues.hasErrors());
        assertFalse(issues.errors().isEmpty());
    }
}
