package dev.riftevents;

import dev.riftevents.challenge.Challenge;
import dev.riftevents.challenge.KillChallenge;
import dev.riftevents.challenge.SurviveChallenge;
import dev.riftevents.core.JoinResult;
import dev.riftevents.core.LeaveReason;
import dev.riftevents.core.RiftSession;
import dev.riftevents.core.RiftState;
import dev.riftevents.model.Defs.ChallengeType;
import dev.riftevents.TestSupport.FakeContext;
import dev.riftevents.TestSupport.Recording;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Event creation / cancellation, challenge sequencing, disconnects and time limits. */
class RiftSessionTest {
    private FakeContext ctx;
    private Recording rec;
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ctx = new FakeContext();
        rec = new Recording();
    }

    private Challenge kill(int count) {
        return new KillChallenge(TestSupport.def(ChallengeType.KILL,
                "count: " + count + "\nspawn-interval-ticks: 10\nbatch: 5\nmax-alive: 10\nenemies: { zed: 1 }"));
    }

    private Challenge survive(int seconds) {
        return new SurviveChallenge(TestSupport.def(ChallengeType.SURVIVE,
                "duration-seconds: " + seconds + "\nspawn-interval-ticks: 10\nbatch: 1\nmax-alive: 3\nenemies: { zed: 1 }"));
    }

    private RiftSession session(int maxPlayers, Challenge... challenges) {
        return new RiftSession("abc123", "common", List.of(challenges), TestSupport.settings(maxPlayers), ctx, rec);
    }

    private void join(RiftSession s, UUID... ids) {
        for (UUID id : ids) {
            ctx.players.add(id);
            assertEquals(JoinResult.JOINED, s.join(id));
        }
    }

    private void tick(RiftSession s, int ticks) {
        for (int i = 0; i < ticks; i += 10) s.tick(10);
    }

    @Test
    void newRiftIsOpenAndHasPortalTimer() {
        RiftSession s = session(4, kill(3));
        assertEquals(RiftState.OPEN, s.state());
        assertEquals(200, s.joinRemainingTicks());
        assertNull(s.currentChallenge());
        assertTrue(rec.states.isEmpty());
    }

    @Test
    void requiresAtLeastOneChallenge() {
        assertThrows(IllegalArgumentException.class, () -> session(4));
    }

    @Test
    void unusedPortalExpires() {
        RiftSession s = session(4, kill(3));
        tick(s, 200);
        assertEquals(RiftState.EXPIRED, s.state());
        assertEquals("portal-closed", s.endReason());
        assertEquals(List.of(RiftState.EXPIRED), rec.states);
        assertEquals(JoinResult.CLOSED, s.join(a));
    }

    @Test
    void fullLifecycleCompletesAfterKills() {
        RiftSession s = session(4, kill(3));
        join(s, a);
        assertEquals(RiftState.STARTING, s.state());
        tick(s, 40);
        assertEquals(RiftState.ACTIVE, s.state());
        tick(s, 10); // challenge starts and spawns enemies
        assertEquals(List.of(0), rec.started);
        assertEquals(3, ctx.enemies.size());

        for (int i = 0; i < 3; i++) ctx.kill(s, a);
        tick(s, 10);
        assertEquals(RiftState.COMPLETED, s.state());
        assertEquals(List.of(RiftState.STARTING, RiftState.ACTIVE, RiftState.COMPLETED), rec.states);
        assertEquals(List.of(0), rec.completed);
        assertEquals(3, s.contribution(a).kills);
        assertTrue(ctx.enemies.isEmpty(), "enemies are removed when the challenge finishes");
    }

    @Test
    void challengesRunInSequence() {
        RiftSession s = session(4, kill(1), survive(5));
        join(s, a);
        tick(s, 50);
        ctx.kill(s, a);
        tick(s, 10);
        assertEquals(1, s.challengeIndex());
        assertEquals(List.of(0), rec.completed);
        tick(s, 20);
        assertEquals(List.of(0, 1), rec.started);
        tick(s, 110); // survive 5s = 100 ticks
        assertEquals(RiftState.COMPLETED, s.state());
        assertEquals(List.of(0, 1), rec.completed);
    }

    @Test
    void cancelEndsRiftAndCleansCurrentChallenge() {
        RiftSession s = session(4, kill(5));
        join(s, a);
        tick(s, 60);
        assertFalse(ctx.enemies.isEmpty());
        assertTrue(s.cancel("admin"));
        assertEquals(RiftState.CANCELLED, s.state());
        assertTrue(ctx.enemies.isEmpty());
        assertEquals(1, ctx.clearEnemiesCalls);
        assertFalse(s.cancel("again"), "cannot cancel twice");
        tick(s, 100);
        assertEquals(RiftState.CANCELLED, s.state());
        assertEquals(List.of(RiftState.STARTING, RiftState.ACTIVE, RiftState.CANCELLED), rec.states);
    }

    @Test
    void cancelBeforeAnyoneEnters() {
        RiftSession s = session(4, kill(2));
        assertTrue(s.cancel("admin"));
        assertEquals(List.of(RiftState.CANCELLED), rec.states);
        assertEquals(JoinResult.CLOSED, s.join(a));
    }

    @Test
    void playerLimitAndDuplicateJoin() {
        RiftSession s = session(2, kill(2));
        join(s, a, b);
        assertEquals(JoinResult.ALREADY, s.join(a));
        assertEquals(JoinResult.FULL, s.join(c));
        assertEquals(2, s.participants().size());
    }

    @Test
    void joinWindowClosesAfterStart() {
        RiftSession s = session(4, kill(50));
        join(s, a);
        tick(s, 40 + 100);
        assertEquals(RiftState.ACTIVE, s.state());
        assertEquals(JoinResult.JOINED, s.join(b)); // still inside the window
        tick(s, 20);
        assertEquals(JoinResult.CLOSED, s.join(c));
        assertEquals(0, s.joinRemainingTicks());
    }

    @Test
    void timeLimitFailsTheRift() {
        RiftSession s = session(4, kill(100));
        join(s, a);
        tick(s, 40);
        tick(s, 1000);
        assertEquals(RiftState.FAILED, s.state());
        assertEquals("time-limit", s.endReason());
        assertEquals(-1, s.timeLeftSeconds());
    }

    @Test
    void disconnectOfOnePlayerKeepsRiftRunning() {
        RiftSession s = session(4, kill(100));
        join(s, a, b);
        tick(s, 60);
        ctx.players.remove(a);
        assertTrue(s.leave(a, LeaveReason.DISCONNECT));
        assertFalse(s.leave(a, LeaveReason.DISCONNECT), "second leave is a no-op");
        tick(s, 500);
        assertEquals(RiftState.ACTIVE, s.state());
        assertEquals(1, s.participants().size());
        assertTrue(s.everJoined().contains(a), "stats / participation rewards still know about the player");
    }

    @Test
    void riftIsAbandonedWhenEveryoneDisconnects() {
        RiftSession s = session(4, kill(100));
        join(s, a);
        tick(s, 60);
        ctx.players.clear();
        s.leave(a, LeaveReason.DISCONNECT);
        tick(s, 50);
        assertEquals(RiftState.ACTIVE, s.state(), "grace period");
        tick(s, 20);
        assertEquals(RiftState.EXPIRED, s.state());
        assertEquals("abandoned", s.endReason());
        assertTrue(ctx.enemies.isEmpty());
    }

    @Test
    void abandonedBeforeStartExpires() {
        RiftSession s = session(4, kill(5));
        join(s, a);
        ctx.players.clear();
        s.leave(a, LeaveReason.DISCONNECT);
        tick(s, 70);
        assertEquals(RiftState.EXPIRED, s.state());
    }

    @Test
    void forceCompleteOnlyWorksOnceInside() {
        RiftSession s = session(4, kill(5));
        assertFalse(s.forceComplete());
        join(s, a);
        assertTrue(s.forceComplete());
        assertEquals(RiftState.COMPLETED, s.state());
        assertEquals("forced", s.endReason());
        assertFalse(s.forceComplete());
    }

    @Test
    void eventsFromNonParticipantsAreIgnored() {
        RiftSession s = session(4, kill(2));
        join(s, a);
        tick(s, 60);
        s.onObjective(c, 1);
        s.onParkourFinish(c);
        assertNotNull(s.currentChallenge());
        assertEquals(0, s.contribution(c).objectives);
    }
}
