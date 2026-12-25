package dev.riftevents;

import dev.riftevents.arena.ArenaBuilder;
import dev.riftevents.arena.BlockTracker;
import dev.riftevents.arena.PlannedBlock;
import dev.riftevents.model.Defs.ArenaTemplate;
import dev.riftevents.model.Defs.Shape;
import dev.riftevents.model.Defs.StructureOp;
import dev.riftevents.model.Defs.WeatherSetting;
import dev.riftevents.util.WeightedTable;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Arena cleanup is driven by the BlockTracker: everything that was placed must be drained again. */
class ArenaCleanupTest {
    @Test
    void packUnpackRoundTripsIncludingNegatives() {
        int[][] samples = {{0, 0, 0}, {-1, -64, -1}, {123456, 319, -987654}, {-33554432, 100, 33554431}, {512, 100, 4096}};
        for (int[] s : samples) {
            long p = BlockTracker.pack(s[0], s[1], s[2]);
            assertEquals(s[0], BlockTracker.unpackX(p));
            assertEquals(s[1], BlockTracker.unpackY(p));
            assertEquals(s[2], BlockTracker.unpackZ(p));
        }
    }

    @Test
    void drainReturnsEveryTrackedBlockExactlyOnce() {
        BlockTracker tracker = new BlockTracker();
        Set<Long> expected = new HashSet<>();
        for (int x = -50; x < 50; x++) {
            for (int z = -50; z < 50; z++) {
                tracker.track(x + 512, 99, z - 1024);
                expected.add(BlockTracker.pack(x + 512, 99, z - 1024));
            }
        }
        // duplicates must not be counted twice
        assertFalse(tracker.track(512, 99, -1024));
        assertEquals(expected.size(), tracker.size());

        Set<Long> drained = new HashSet<>();
        int batches = 0;
        while (tracker.size() > 0) {
            long[] batch = tracker.drain(3000);
            assertTrue(batch.length <= 3000);
            for (long p : batch) assertTrue(drained.add(p), "position drained twice");
            batches++;
        }
        assertEquals(expected, drained);
        assertEquals(4, batches);
        assertEquals(0, tracker.drain(10).length);
    }

    @Test
    void plannedArenaBlocksAreAllCleanable() {
        StructureOp floor = new StructureOp(Shape.DISK, new WeightedTable<>(List.of(Material.STONE), m -> 1.0), 6, -1, 1, 4, new int[3], new int[3]);
        StructureOp pillars = new StructureOp(Shape.PILLARS, new WeightedTable<>(List.of(Material.STONE_BRICKS), m -> 1.0), 4, 0, 3, 4, new int[3], new int[3]);
        ArenaTemplate t = new ArenaTemplate("t", "t", 6, new int[]{0, 0, 4}, List.of(floor, pillars), 12, 5, 4, 18000,
                WeatherSetting.CLEAR, List.of(), List.of(), List.of());
        List<PlannedBlock> plan = ArenaBuilder.plan(t, 1000, 100, 2000, new Random(7));

        BlockTracker tracker = new BlockTracker();
        for (PlannedBlock b : plan) tracker.track(b.x(), b.y(), b.z());
        assertEquals(plan.size(), tracker.size(), "plan must not contain duplicate positions");
        assertTrue(plan.stream().anyMatch(b -> b.material() == Material.LIGHT && b.lightLevel() == 12));
        assertTrue(plan.stream().anyMatch(b -> b.x() == 1000 && b.y() == 99 && b.z() == 2000), "floor centre");

        int removed = 0;
        while (tracker.size() > 0) removed += tracker.drain(100).length;
        assertEquals(plan.size(), removed);
    }
}
