package dev.riftevents.arena;

import dev.riftevents.model.Defs.ArenaTemplate;
import dev.riftevents.model.Defs.Shape;
import dev.riftevents.model.Defs.StructureOp;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Turns an arena template into a flat block plan. Pure geometry, no world access. */
public final class ArenaBuilder {
    private ArenaBuilder() {
    }

    /** (ox, oy, oz) is the feet level at the arena centre; a floor layer therefore uses y: -1. RING is one block high, WALL uses its height. */
    public static List<PlannedBlock> plan(ArenaTemplate t, int ox, int oy, int oz, Random rnd) {
        Map<Long, PlannedBlock> out = new LinkedHashMap<>();
        for (StructureOp op : t.ops()) {
            switch (op.shape()) {
                case DISK -> {
                    int r = op.radius();
                    for (int dx = -r; dx <= r; dx++) {
                        for (int dz = -r; dz <= r; dz++) {
                            if (dx * dx + dz * dz <= r * r) put(out, op, ox + dx, oy + op.y(), oz + dz, rnd);
                        }
                    }
                }
                case RING, WALL -> {
                    int r = op.radius();
                    double inner = (r - 0.5) * (r - 0.5);
                    double outer = (r + 0.5) * (r + 0.5);
                    int h = op.shape() == Shape.RING ? 1 : op.height();
                    for (int dx = -r - 1; dx <= r + 1; dx++) {
                        for (int dz = -r - 1; dz <= r + 1; dz++) {
                            double d = dx * dx + dz * dz;
                            if (d >= inner && d <= outer) {
                                for (int dy = 0; dy < h; dy++) put(out, op, ox + dx, oy + op.y() + dy, oz + dz, rnd);
                            }
                        }
                    }
                }
                case PILLARS -> {
                    for (int i = 0; i < op.count(); i++) {
                        double a = 2 * Math.PI * i / op.count();
                        int px = ox + (int) Math.round(Math.cos(a) * op.radius());
                        int pz = oz + (int) Math.round(Math.sin(a) * op.radius());
                        for (int dy = 0; dy < op.height(); dy++) put(out, op, px, oy + op.y() + dy, pz, rnd);
                    }
                }
                case BOX -> {
                    int[] a = op.min();
                    int[] b = op.max();
                    for (int x = Math.min(a[0], b[0]); x <= Math.max(a[0], b[0]); x++) {
                        for (int y = Math.min(a[1], b[1]); y <= Math.max(a[1], b[1]); y++) {
                            for (int z = Math.min(a[2], b[2]); z <= Math.max(a[2], b[2]); z++) {
                                put(out, op, ox + x, oy + y, oz + z, rnd);
                            }
                        }
                    }
                }
            }
        }
        if (t.lightLevel() > 0) {
            int r = t.radius() - 1;
            int sp = t.lightSpacing();
            for (int dx = -r; dx <= r; dx += sp) {
                for (int dz = -r; dz <= r; dz += sp) {
                    if (dx * dx + dz * dz > r * r) continue;
                    int x = ox + dx;
                    int y = oy + t.lightHeight();
                    int z = oz + dz;
                    out.put(BlockTracker.pack(x, y, z), new PlannedBlock(x, y, z, Material.LIGHT, t.lightLevel()));
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    private static void put(Map<Long, PlannedBlock> out, StructureOp op, int x, int y, int z, Random rnd) {
        Material m = op.materials().roll(rnd);
        if (m == null) return;
        out.put(BlockTracker.pack(x, y, z), new PlannedBlock(x, y, z, m, -1));
    }
}
