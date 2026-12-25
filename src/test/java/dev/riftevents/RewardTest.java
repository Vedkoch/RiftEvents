package dev.riftevents;

import dev.riftevents.model.Defs.RewardEntry;
import dev.riftevents.model.Defs.RewardSlot;
import dev.riftevents.model.Defs.RewardTable;
import dev.riftevents.model.Defs.RewardType;
import dev.riftevents.reward.ClaimLedger;
import dev.riftevents.reward.RewardDistributor;
import dev.riftevents.util.WeightedTable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reward distribution and duplicate-claim prevention. */
class RewardTest {
    private static RewardEntry cmd(double weight, String label) {
        return new RewardEntry(RewardType.COMMAND, weight, null, "say " + label, label, "common", null);
    }

    private static Map<String, RewardTable> tables(RewardEntry... entries) {
        List<RewardEntry> list = List.of(entries);
        return Map.of("t", new RewardTable("t", list, new WeightedTable<>(list, RewardEntry::weight)));
    }

    @Test
    void everyPlayerReceivesTheConfiguredRolls() {
        RewardDistributor d = new RewardDistributor(new ClaimLedger(null), tables(cmd(1, "A")), new Random(1));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        Map<UUID, Integer> got = new HashMap<>();
        int given = d.distribute("r1", "completion", List.of(a, b), new RewardSlot("t", 3, 1.0),
                (p, e, kind) -> got.merge(p, 1, Integer::sum));
        assertEquals(6, given);
        assertEquals(3, got.get(a));
        assertEquals(3, got.get(b));
    }

    @Test
    void secondClaimOfTheSameKindIsRejected() {
        RewardDistributor d = new RewardDistributor(new ClaimLedger(null), tables(cmd(1, "A")), new Random(1));
        UUID a = UUID.randomUUID();
        RewardSlot slot = new RewardSlot("t", 2, 1.0);
        AtomicInteger sink = new AtomicInteger();
        assertEquals(2, d.distribute("r1", "completion", List.of(a), slot, (p, e, k) -> sink.incrementAndGet()));
        assertEquals(0, d.distribute("r1", "completion", List.of(a), slot, (p, e, k) -> sink.incrementAndGet()));
        assertEquals(0, d.distribute("r1", "completion", List.of(a, a), slot, (p, e, k) -> sink.incrementAndGet()));
        assertEquals(2, sink.get());
        // another kind and another rift are independent claims
        assertEquals(2, d.distribute("r1", "participation", List.of(a), slot, (p, e, k) -> sink.incrementAndGet()));
        assertEquals(2, d.distribute("r2", "completion", List.of(a), slot, (p, e, k) -> sink.incrementAndGet()));
    }

    @Test
    void duplicatePlayersInOneCallOnlyGetOneClaim() {
        RewardDistributor d = new RewardDistributor(new ClaimLedger(null), tables(cmd(1, "A")), new Random(1));
        UUID a = UUID.randomUUID();
        AtomicInteger n = new AtomicInteger();
        d.distribute("r1", "completion", List.of(a, a, a), new RewardSlot("t", 1, 1.0), (p, e, k) -> n.incrementAndGet());
        assertEquals(1, n.get());
    }

    @Test
    void failedBonusRollStillConsumesTheClaim() {
        ClaimLedger ledger = new ClaimLedger(null);
        RewardDistributor d = new RewardDistributor(ledger, tables(cmd(1, "A")), new Random(1));
        UUID a = UUID.randomUUID();
        AtomicInteger n = new AtomicInteger();
        d.distribute("r1", "bonus", List.of(a), new RewardSlot("t", 1, 0.0), (p, e, k) -> n.incrementAndGet());
        assertEquals(0, n.get());
        assertTrue(ledger.hasClaimed("r1", a, "bonus"), "no re-rolling the bonus");
        d.distribute("r1", "bonus", List.of(a), new RewardSlot("t", 1, 1.0), (p, e, k) -> n.incrementAndGet());
        assertEquals(0, n.get());
    }

    @Test
    void unknownTableGivesNothing() {
        RewardDistributor d = new RewardDistributor(new ClaimLedger(null), tables(cmd(1, "A")), new Random(1));
        assertEquals(0, d.distribute("r1", "completion", List.of(UUID.randomUUID()), new RewardSlot("missing", 1, 1.0), (p, e, k) -> {
        }));
        assertEquals(0, d.distribute("r1", "completion", List.of(UUID.randomUUID()), null, (p, e, k) -> {
        }));
    }

    @Test
    void weightedRollsFollowTheTable() {
        RewardDistributor d = new RewardDistributor(new ClaimLedger(null), tables(cmd(9, "common"), cmd(1, "rare")), new Random(5));
        Map<String, Integer> counts = new HashMap<>();
        List<UUID> players = new ArrayList<>();
        for (int i = 0; i < 2000; i++) players.add(UUID.randomUUID());
        d.distribute("r1", "completion", players, new RewardSlot("t", 1, 1.0), (p, e, k) -> counts.merge(e.label(), 1, Integer::sum));
        double rare = counts.getOrDefault("rare", 0) / 2000.0;
        assertTrue(rare > 0.07 && rare < 0.13, "rare share was " + rare);
    }

    @Test
    void ledgerWritesAnAuditRecordOncePerClaim() {
        List<String> audit = new ArrayList<>();
        ClaimLedger ledger = new ClaimLedger((rift, player, kind) -> audit.add(rift + ":" + kind));
        UUID a = UUID.randomUUID();
        assertTrue(ledger.tryClaim("r1", a, "completion"));
        assertFalse(ledger.tryClaim("r1", a, "completion"));
        assertEquals(List.of("r1:completion"), audit);
        ledger.forget("r1");
        assertFalse(ledger.hasClaimed("r1", a, "completion"));
    }

    @Test
    void concurrentClaimsOnlySucceedOnce() throws Exception {
        ClaimLedger ledger = new ClaimLedger(null);
        UUID a = UUID.randomUUID();
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            fs.add(pool.submit(() -> {
                go.await();
                if (ledger.tryClaim("r1", a, "completion")) wins.incrementAndGet();
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : fs) f.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertEquals(1, wins.get());
    }
}
