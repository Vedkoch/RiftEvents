package dev.riftevents.core;

import dev.riftevents.challenge.Challenge;
import dev.riftevents.challenge.ChallengeContext;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure state machine for one rift: lifecycle, participants and the challenge sequence. It has no Bukkit
 * dependency beyond the abstractions it is given, so it can be exercised in plain unit tests.
 * All public methods are synchronized.
 */
public final class RiftSession {
    public record Settings(int portalTicks, int startDelayTicks, int joinWindowTicks, int timeLimitTicks,
                           int maxPlayers, int emptyGraceTicks) {
    }

    private final String id;
    private final String typeId;
    private final List<Challenge> challenges;
    private final Settings settings;
    private final ChallengeContext ctx;
    private final SessionListener listener;

    private RiftState state = RiftState.OPEN;
    private int challengeIndex;
    private boolean challengeStarted;
    private long stateTicks;
    private long activeTicks;
    private long emptyTicks;
    private String endReason = "";

    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> everJoined = new LinkedHashSet<>();
    private final Map<UUID, Contribution> contributions = new HashMap<>();

    public RiftSession(String id, String typeId, List<Challenge> challenges, Settings settings,
                       ChallengeContext ctx, SessionListener listener) {
        if (challenges.isEmpty()) throw new IllegalArgumentException("a rift needs at least one challenge");
        this.id = id;
        this.typeId = typeId;
        this.challenges = List.copyOf(challenges);
        this.settings = settings;
        this.ctx = ctx;
        this.listener = listener;
    }

    public String id() {
        return id;
    }

    public String typeId() {
        return typeId;
    }

    public synchronized RiftState state() {
        return state;
    }

    public synchronized String endReason() {
        return endReason;
    }

    public synchronized List<Challenge> challenges() {
        return challenges;
    }

    public synchronized int challengeIndex() {
        return challengeIndex;
    }

    public synchronized Challenge currentChallenge() {
        if (state != RiftState.ACTIVE || challengeIndex >= challenges.size()) return null;
        return challenges.get(challengeIndex);
    }

    public synchronized boolean isParticipant(UUID u) {
        return participants.contains(u);
    }

    public synchronized Set<UUID> participants() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(participants));
    }

    public synchronized Set<UUID> everJoined() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(everJoined));
    }

    public synchronized Contribution contribution(UUID u) {
        return contributions.computeIfAbsent(u, k -> new Contribution());
    }

    public synchronized long activeTicks() {
        return activeTicks;
    }

    /** Seconds until the time limit, or -1 when there is none / not active. */
    public synchronized long timeLeftSeconds() {
        if (settings.timeLimitTicks() <= 0 || state != RiftState.ACTIVE) return -1;
        return Math.max(0, (settings.timeLimitTicks() - activeTicks + 19) / 20);
    }

    /** Ticks during which new players can still enter. */
    public synchronized long joinRemainingTicks() {
        long left = switch (state) {
            case OPEN -> settings.portalTicks() - stateTicks;
            case STARTING -> settings.startDelayTicks() - stateTicks + settings.joinWindowTicks();
            case ACTIVE -> settings.joinWindowTicks() - activeTicks;
            default -> 0;
        };
        return Math.max(0, left);
    }

    public synchronized JoinResult join(UUID player) {
        if (state.isTerminal()) return JoinResult.CLOSED;
        if (state == RiftState.ACTIVE && activeTicks > settings.joinWindowTicks()) return JoinResult.CLOSED;
        if (participants.contains(player)) return JoinResult.ALREADY;
        if (participants.size() >= settings.maxPlayers()) return JoinResult.FULL;
        participants.add(player);
        everJoined.add(player);
        contributions.computeIfAbsent(player, k -> new Contribution());
        emptyTicks = 0;
        if (state == RiftState.OPEN) transition(RiftState.STARTING);
        return JoinResult.JOINED;
    }

    /** Removes a participant (disconnect, death elimination, leaving...). Returns false if they were not inside. */
    public synchronized boolean leave(UUID player, LeaveReason reason) {
        return participants.remove(player);
    }

    /** Advances timers. Called by the rift scheduler. */
    public synchronized void tick(int dt) {
        if (state.isTerminal()) return;
        stateTicks += dt;
        switch (state) {
            case OPEN -> {
                if (stateTicks >= settings.portalTicks()) {
                    endReason = "portal-closed";
                    transition(RiftState.EXPIRED);
                }
            }
            case STARTING -> {
                if (participants.isEmpty()) {
                    emptyTicks += dt;
                    if (emptyTicks >= settings.emptyGraceTicks()) abandon();
                } else {
                    emptyTicks = 0;
                    if (stateTicks >= settings.startDelayTicks()) transition(RiftState.ACTIVE);
                }
            }
            case ACTIVE -> tickActive(dt);
            default -> {
            }
        }
    }

    private void tickActive(int dt) {
        activeTicks += dt;
        if (settings.timeLimitTicks() > 0 && activeTicks >= settings.timeLimitTicks()) {
            fail("time-limit");
            return;
        }
        if (participants.isEmpty()) {
            emptyTicks += dt;
            if (emptyTicks >= settings.emptyGraceTicks()) abandon();
            return;
        }
        emptyTicks = 0;
        Challenge current = challenges.get(challengeIndex);
        if (!challengeStarted) {
            challengeStarted = true;
            current.start(ctx);
            listener.onChallengeStarted(this, challengeIndex, current);
        }
        current.tick(ctx, dt);
        if (current.isFailed()) {
            fail("challenge-failed");
        } else if (current.isComplete()) {
            advance(current);
        }
    }

    private void advance(Challenge current) {
        current.finish(ctx);
        challengeStarted = false;
        listener.onChallengeCompleted(this, challengeIndex, current);
        challengeIndex++;
        if (challengeIndex >= challenges.size()) {
            endReason = "completed";
            transition(RiftState.COMPLETED);
        }
    }

    public synchronized void onEnemyKilled(UUID killer, String enemyId, boolean boss) {
        Challenge c = currentChallenge();
        if (c == null || !challengeStarted) return;
        if (killer != null && participants.contains(killer)) {
            Contribution k = contribution(killer);
            k.kills++;
            if (boss) k.bossKills++;
        }
        c.onEnemyKilled(ctx, killer, enemyId, boss);
    }

    public synchronized void onObjective(UUID player, int index) {
        Challenge c = currentChallenge();
        if (c == null || !challengeStarted || !participants.contains(player)) return;
        c.onObjective(ctx, player, index);
    }

    public synchronized void onParkourFinish(UUID player) {
        Challenge c = currentChallenge();
        if (c == null || !challengeStarted || !participants.contains(player)) return;
        c.onParkourFinish(ctx, player);
    }

    /** Admin cancel: no completion, no failure. */
    public synchronized boolean cancel(String reason) {
        if (state.isTerminal()) return false;
        endReason = reason;
        transition(RiftState.CANCELLED);
        return true;
    }

    /** Admin force-complete. Only meaningful once players are inside. */
    public synchronized boolean forceComplete() {
        if (state != RiftState.STARTING && state != RiftState.ACTIVE) return false;
        endReason = "forced";
        challengeIndex = challenges.size();
        transition(RiftState.COMPLETED);
        return true;
    }

    private void abandon() {
        endReason = "abandoned";
        transition(RiftState.EXPIRED);
    }

    private void fail(String reason) {
        endReason = reason;
        transition(RiftState.FAILED);
    }

    private void transition(RiftState to) {
        RiftState from = state;
        if (from == to) return;
        state = to;
        stateTicks = 0;
        if (to.isTerminal() && challengeStarted && challengeIndex < challenges.size()) {
            challenges.get(challengeIndex).finish(ctx);
            challengeStarted = false;
        }
        listener.onStateChanged(this, from, to);
    }
}
