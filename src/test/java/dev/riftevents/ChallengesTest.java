package dev.riftevents;

import dev.riftevents.TestSupport.FakeContext;
import dev.riftevents.challenge.Challenge;
import dev.riftevents.challenge.ChallengeFactory;
import dev.riftevents.challenge.DefendChallenge;
import dev.riftevents.challenge.KillChallenge;
import dev.riftevents.challenge.MiniBossChallenge;
import dev.riftevents.challenge.ObjectiveChallenge;
import dev.riftevents.challenge.ParkourChallenge;
import dev.riftevents.challenge.SurviveChallenge;
import dev.riftevents.model.Defs.ChallengeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Challenge completion logic, driven through a fake context. */
class ChallengesTest {
    private FakeContext ctx;
    private final UUID p1 = UUID.randomUUID();
    private final UUID p2 = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ctx = new FakeContext();
        ctx.players.add(p1);
    }

    @Test
    void factoryBuildsTheRightImplementation() {
        assertInstanceOf(KillChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.KILL, "enemies: { z: 1 }")));
        assertInstanceOf(MiniBossChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.MINIBOSS, "boss: b")));
        assertInstanceOf(SurviveChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.SURVIVE, "enemies: { z: 1 }")));
        assertInstanceOf(ObjectiveChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.FIND, "material: STONE")));
        assertInstanceOf(ObjectiveChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.ACTIVATE, "material: STONE")));
        assertInstanceOf(ObjectiveChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.COLLECT, "material: STONE")));
        assertInstanceOf(ParkourChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.PARKOUR, "platforms: 5")));
        assertInstanceOf(DefendChallenge.class, ChallengeFactory.create(TestSupport.def(ChallengeType.DEFEND, "enemies: { z: 1 }")));
    }

    @Test
    void killChallengeSpawnsWithinCapAndCompletes() {
        ctx.cap = 2;
        Challenge c = new KillChallenge(TestSupport.def(ChallengeType.KILL,
                "count: 4\nspawn-interval-ticks: 10\nbatch: 5\nmax-alive: 10\nenemies: { zed: 1 }"));
        c.start(ctx);
        c.tick(ctx, 10);
        assertEquals(2, ctx.enemies.size(), "spawning respects the cap");
        for (int i = 0; i < 4; i++) {
            if (ctx.enemies.isEmpty()) c.tick(ctx, 10);
            UUID id = ctx.enemies.keySet().iterator().next();
            ctx.enemies.remove(id);
            c.onEnemyKilled(ctx, p1, "zed", false);
            c.tick(ctx, 10);
        }
        assertTrue(c.isComplete());
        assertEquals(1.0, c.progress(), 1e-9);
        assertEquals("4", c.statusPlaceholders().get("done"));
        c.finish(ctx);
        assertTrue(ctx.enemies.isEmpty());
    }

    @Test
    void killChallengeRefundsEnemiesThatVanished() {
        Challenge c = new KillChallenge(TestSupport.def(ChallengeType.KILL,
                "count: 2\nspawn-interval-ticks: 10\nbatch: 5\nmax-alive: 10\nenemies: { zed: 1 }"));
        c.start(ctx);
        c.tick(ctx, 10);
        assertEquals(2, ctx.enemies.size());
        ctx.enemies.clear(); // despawned without dying
        c.tick(ctx, 10);
        assertEquals(2, ctx.enemies.size(), "budget is given back so the challenge cannot get stuck");
        assertFalse(c.isComplete());
    }

    @Test
    void surviveCompletesAfterDuration() {
        Challenge c = new SurviveChallenge(TestSupport.def(ChallengeType.SURVIVE,
                "duration-seconds: 5\nspawn-interval-ticks: 10\nbatch: 1\nmax-alive: 3\nenemies: { zed: 1 }"));
        c.start(ctx);
        for (int i = 0; i < 9; i++) c.tick(ctx, 10);
        assertFalse(c.isComplete());
        assertEquals(3, ctx.enemies.size(), "capped at max-alive");
        c.tick(ctx, 10);
        assertTrue(c.isComplete());
        assertEquals("0:00", c.statusPlaceholders().get("remaining"));
    }

    @Test
    void miniBossCompletesWhenBossDies() {
        Challenge c = new MiniBossChallenge(TestSupport.def(ChallengeType.MINIBOSS, "boss: warlord"));
        c.start(ctx);
        assertEquals(1, ctx.enemies.size());
        c.tick(ctx, 10);
        assertFalse(c.isComplete());
        c.onEnemyKilled(ctx, p1, "minion", false);
        assertFalse(c.isComplete(), "only the boss counts");
        ctx.enemies.clear();
        c.onEnemyKilled(ctx, p1, "warlord", true);
        assertTrue(c.isComplete());
    }

    @Test
    void miniBossRespawnsThenGivesUp() {
        Challenge c = new MiniBossChallenge(TestSupport.def(ChallengeType.MINIBOSS, "boss: warlord"));
        c.start(ctx);
        for (int i = 0; i < 3; i++) {
            ctx.enemies.clear(); // boss vanished without a death
            c.tick(ctx, 10);
            assertEquals(1, ctx.enemies.size(), "respawned " + (i + 1));
            assertFalse(c.isFailed());
        }
        ctx.enemies.clear();
        c.tick(ctx, 10);
        assertTrue(c.isFailed());
    }

    @Test
    void activateNeedsEveryDistinctObjective() {
        Challenge c = new ObjectiveChallenge(TestSupport.def(ChallengeType.ACTIVATE, "count: 3\nmaterial: LODESTONE"));
        c.start(ctx);
        assertEquals(3, ctx.objectivesPlaced);
        c.onObjective(ctx, p1, 0);
        c.onObjective(ctx, p1, 0); // duplicate
        c.onObjective(ctx, p1, 1);
        c.tick(ctx, 10);
        assertFalse(c.isComplete());
        assertEquals("2", c.statusPlaceholders().get("done"));
        c.onObjective(ctx, p1, 2);
        assertTrue(c.isComplete());
        assertEquals(java.util.Set.of(0, 1, 2), ctx.marked);
        c.finish(ctx);
        assertEquals(1, ctx.clearObjectivesCalls);
    }

    @Test
    void collectScattersMoreThanNeeded() {
        Challenge c = new ObjectiveChallenge(TestSupport.def(ChallengeType.COLLECT, "amount: 2\nscatter: 5\nmaterial: AMETHYST_SHARD"));
        c.start(ctx);
        assertEquals(5, ctx.objectivesPlaced);
        c.onObjective(ctx, p1, 4);
        c.onObjective(ctx, p1, 1);
        assertTrue(c.isComplete());
    }

    @Test
    void objectiveChallengeFailsWhenNothingCouldBePlaced() {
        FakeContext empty = new FakeContext() {
            @Override
            public int placeObjectives(dev.riftevents.challenge.ObjectiveKind kind, org.bukkit.Material material, int count) {
                return 0;
            }
        };
        Challenge c = new ObjectiveChallenge(TestSupport.def(ChallengeType.FIND, "count: 3\nmaterial: STONE"));
        c.start(empty);
        assertTrue(c.isFailed());
    }

    @Test
    void objectiveChallengeAdaptsWhenArenaIsTooSmall() {
        FakeContext small = new FakeContext() {
            @Override
            public int placeObjectives(dev.riftevents.challenge.ObjectiveKind kind, org.bukkit.Material material, int count) {
                return 2;
            }
        };
        Challenge c = new ObjectiveChallenge(TestSupport.def(ChallengeType.FIND, "count: 5\nmaterial: STONE"));
        c.start(small);
        c.onObjective(small, p1, 0);
        c.onObjective(small, p1, 1);
        assertTrue(c.isComplete());
    }

    @Test
    void parkourAnyCompletesOnFirstFinisher() {
        ctx.players.add(p2);
        Challenge c = new ParkourChallenge(TestSupport.def(ChallengeType.PARKOUR, "platforms: 8\nrequire: ANY"));
        c.start(ctx);
        assertTrue(ctx.parkourBuilt);
        c.onParkourFinish(ctx, p2);
        assertTrue(c.isComplete());
        c.finish(ctx);
        assertTrue(ctx.parkourCleared);
    }

    @Test
    void parkourAllWaitsForEveryone() {
        ctx.players.add(p2);
        Challenge c = new ParkourChallenge(TestSupport.def(ChallengeType.PARKOUR, "platforms: 8\nrequire: ALL"));
        c.start(ctx);
        c.onParkourFinish(ctx, p1);
        c.tick(ctx, 10);
        assertFalse(c.isComplete());
        ctx.players.remove(p2); // second player disconnects
        c.tick(ctx, 10);
        assertTrue(c.isComplete());
    }

    @Test
    void defendFailsWhenObjectiveIsDestroyed() {
        Challenge c = new DefendChallenge(TestSupport.def(ChallengeType.DEFEND,
                "duration-seconds: 5\nobjective-health: 10\ndamage-per-contact-second: 5\nenemies: { zed: 1 }\nspawn-interval-ticks: 10\nbatch: 1"));
        c.start(ctx);
        assertTrue(ctx.defendSpawned);
        ctx.contacts = 1;
        for (int i = 0; i < 4 && !c.isFailed(); i++) c.tick(ctx, 10); // 2.5 hp per half second
        assertTrue(c.isFailed());
        assertFalse(c.isComplete());
        assertEquals(0.0, ctx.lastDefendHealth, 1e-9);
        c.finish(ctx);
        assertTrue(ctx.defendRemoved);
    }

    @Test
    void defendCompletesWhenTimeRunsOutWithHealthLeft() {
        Challenge c = new DefendChallenge(TestSupport.def(ChallengeType.DEFEND,
                "duration-seconds: 5\nobjective-health: 100\ndamage-per-contact-second: 1\nenemies: { zed: 1 }"));
        c.start(ctx);
        ctx.contacts = 1;
        for (int i = 0; i < 10; i++) c.tick(ctx, 10);
        assertTrue(c.isComplete());
        assertFalse(c.isFailed());
        assertTrue(ctx.lastDefendHealth > 90);
    }
}
