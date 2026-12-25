package dev.riftevents.reward;

import dev.riftevents.model.Defs.RewardEntry;
import dev.riftevents.model.Defs.RewardSlot;
import dev.riftevents.model.Defs.RewardTable;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** Rolls reward tables for players and hands the results to a sink. Contains no Bukkit calls. */
public final class RewardDistributor {
    @FunctionalInterface
    public interface Sink {
        void give(UUID player, RewardEntry entry, String kind);
    }

    private final ClaimLedger ledger;
    private final Map<String, RewardTable> tables;
    private final RandomGenerator rnd;

    public RewardDistributor(ClaimLedger ledger, Map<String, RewardTable> tables, RandomGenerator rnd) {
        this.ledger = ledger;
        this.tables = tables;
        this.rnd = rnd;
    }

    /** Returns the number of rewards handed out. A player can only claim each kind once per rift. */
    public int distribute(String riftId, String kind, Collection<UUID> players, RewardSlot slot, Sink sink) {
        if (slot == null) return 0;
        RewardTable table = tables.get(slot.tableId());
        if (table == null) return 0;
        int given = 0;
        for (UUID p : players) {
            if (!ledger.tryClaim(riftId, p, kind)) continue;
            if (slot.chance() < 1.0 && rnd.nextDouble() >= slot.chance()) continue;
            for (int i = 0; i < slot.rolls(); i++) {
                RewardEntry e = table.table().roll(rnd);
                if (e == null) continue;
                sink.give(p, e, kind);
                given++;
            }
        }
        return given;
    }
}
