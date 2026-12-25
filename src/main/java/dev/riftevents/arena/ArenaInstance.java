package dev.riftevents.arena;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.model.Defs.ArenaTemplate;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * One temporary arena inside the void arena world. Every block placed is tracked and removed again on cleanup,
 * entities inside its bounds are removed, and the plugin chunk tickets it holds are released.
 */
public final class ArenaInstance {
    public record ParkourCourse(List<Location> stand, boolean[] checkpoint, double minY) {
    }

    private static final int PARKOUR_SPACING = 5;

    private final RiftEventsPlugin plugin;
    private final ArenaManager manager;
    private final ArenaTemplate template;
    private final World world;
    private final int slot;
    private final int ox;
    private final int oy;
    private final int oz;
    private final BoundingBox bounds;
    private final BlockTracker tracker = new BlockTracker();
    private final Set<Long> ticketChunks = new HashSet<>();
    private final Map<Material, BlockData> dataCache = new HashMap<>();
    private final List<Long> parkourBlocks = new ArrayList<>();
    private final Random rnd = new Random();

    private BukkitTask task;
    private volatile boolean ready;
    private boolean cleaning;

    ArenaInstance(RiftEventsPlugin plugin, ArenaManager manager, ArenaTemplate template, World world, int slot,
                  int ox, int oy, int oz) {
        this.plugin = plugin;
        this.manager = manager;
        this.template = template;
        this.world = world;
        this.slot = slot;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        int r = template.radius();
        this.bounds = BoundingBox.of(new Vector(ox - r - 12, oy - 40, oz - r - 12),
                new Vector(ox + r + 15 + PARKOUR_SPACING * 62 + 20, oy + 70, oz + r + 12));
    }

    public int slot() {
        return slot;
    }

    public ArenaTemplate template() {
        return template;
    }

    public World world() {
        return world;
    }

    public int originY() {
        return oy;
    }

    public boolean isReady() {
        return ready;
    }

    public Location center() {
        return new Location(world, ox + 0.5, oy, oz + 0.5);
    }

    public Location spawn() {
        int[] o = template.spawnOffset();
        return new Location(world, ox + 0.5 + o[0], oy + o[1], oz + 0.5 + o[2], 0f, 0f);
    }

    public boolean contains(Location l) {
        return l.getWorld() == world && bounds.contains(l.getX(), l.getY(), l.getZ());
    }

    // ------------------------------------------------------------------ building

    /** Places the template in batches over several ticks, then runs {@code onReady}. */
    public void build(Runnable onReady) {
        List<PlannedBlock> plan = ArenaBuilder.plan(template, ox, oy, oz, rnd);
        int perTick = plugin.cfg().settings.blocksPerTick;
        task = new BukkitRunnable() {
            private int idx;

            @Override
            public void run() {
                int end = Math.min(plan.size(), idx + perTick);
                for (; idx < end; idx++) {
                    PlannedBlock b = plan.get(idx);
                    BlockData data = b.lightLevel() >= 0
                            ? Bukkit.createBlockData("minecraft:light[level=" + b.lightLevel() + "]")
                            : data(b.material());
                    place(b.x(), b.y(), b.z(), data);
                }
                if (idx >= plan.size()) {
                    cancel();
                    task = null;
                    ready = true;
                    onReady.run();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private BlockData data(Material m) {
        return dataCache.computeIfAbsent(m, Material::createBlockData);
    }

    private void ensureChunk(int x, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        if (ticketChunks.add(key)) {
            world.loadChunk(cx, cz, true);
            world.addPluginChunkTicket(cx, cz, plugin);
        }
    }

    public void place(int x, int y, int z, BlockData data) {
        ensureChunk(x, z);
        world.getBlockAt(x, y, z).setBlockData(data, false);
        tracker.track(x, y, z);
    }

    public void place(int x, int y, int z, Material m) {
        place(x, y, z, data(m));
    }

    public void setAir(int x, int y, int z) {
        world.getBlockAt(x, y, z).setType(Material.AIR, false);
    }

    // ------------------------------------------------------------------ points

    /** Random standable point on the arena floor between the given fractions of the radius. */
    public Location randomFloorPoint(double minFrac, double maxFrac) {
        double r = template.radius();
        for (int i = 0; i < 12; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = r * (minFrac + rnd.nextDouble() * (maxFrac - minFrac));
            int x = ox + (int) Math.round(Math.cos(a) * d);
            int z = oz + (int) Math.round(Math.sin(a) * d);
            if (standable(x, z)) return new Location(world, x + 0.5, oy, z + 0.5);
        }
        return spawn();
    }

    private boolean standable(int x, int z) {
        return world.getBlockAt(x, oy, z).getType().isAir() && world.getBlockAt(x, oy + 1, z).getType().isAir()
                && world.getBlockAt(x, oy - 1, z).getType().isSolid();
    }

    /** Distinct free floor positions for objectives (never near the spawn point or the exact centre). */
    public List<Location> pickPoints(int count, double minFrac, double maxFrac, double minSeparation) {
        List<Location> out = new ArrayList<>();
        Location spawn = spawn();
        double r = template.radius();
        for (int attempt = 0; attempt < count * 60 && out.size() < count; attempt++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = r * (minFrac + rnd.nextDouble() * (maxFrac - minFrac));
            int x = ox + (int) Math.round(Math.cos(a) * d);
            int z = oz + (int) Math.round(Math.sin(a) * d);
            if (!standable(x, z)) continue;
            Location l = new Location(world, x + 0.5, oy, z + 0.5);
            if (l.distanceSquared(spawn) < 9 || l.distanceSquared(center()) < 6.25) continue;
            boolean close = false;
            for (Location o : out) {
                if (o.distanceSquared(l) < minSeparation * minSeparation) {
                    close = true;
                    break;
                }
            }
            if (!close) out.add(l);
        }
        return out;
    }

    // ------------------------------------------------------------------ parkour

    public ParkourCourse buildParkour(int platforms, Material material, int checkpointEvery) {
        clearParkour();
        int startX = ox + template.radius() + 15;
        int py = oy - 1;
        int pz = oz;
        List<Location> stand = new ArrayList<>();
        boolean[] checkpoint = new boolean[platforms];
        int minPy = py;
        for (int i = 0; i < platforms; i++) {
            int cx = startX + i * PARKOUR_SPACING;
            if (i > 0) {
                int[] dys = {-1, 0, 0, 1};
                py = Math.max(oy - 4, Math.min(oy + 4, py + dys[rnd.nextInt(dys.length)]));
                pz = Math.max(oz - 6, Math.min(oz + 6, pz + rnd.nextInt(3) - 1));
            }
            boolean first = i == 0;
            boolean last = i == platforms - 1;
            boolean cp = !first && !last && i % checkpointEvery == 0;
            checkpoint[i] = cp;
            Material m = first ? Material.EMERALD_BLOCK : last ? Material.GOLD_BLOCK : cp ? Material.SEA_LANTERN : material;
            int half = first || last ? 2 : 1;
            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    place(cx + dx, py, pz + dz, m);
                    parkourBlocks.add(BlockTracker.pack(cx + dx, py, pz + dz));
                }
            }
            stand.add(new Location(world, cx + 0.5, py + 1, pz + 0.5));
            minPy = Math.min(minPy, py);
        }
        return new ParkourCourse(stand, checkpoint, minPy - 12.0);
    }

    public void clearParkour() {
        for (long p : parkourBlocks) {
            setAir(BlockTracker.unpackX(p), BlockTracker.unpackY(p), BlockTracker.unpackZ(p));
        }
        parkourBlocks.clear();
    }

    // ------------------------------------------------------------------ cleanup

    /** Gradual cleanup (a few thousand blocks per tick). Participants must already be out. */
    public void cleanup(Runnable done) {
        if (cleaning) return;
        cleaning = true;
        if (task != null) {
            task.cancel();
            task = null;
        }
        removeEntities();
        int perTick = plugin.cfg().settings.blocksPerTick;
        task = new BukkitRunnable() {
            @Override
            public void run() {
                clearBatch(perTick);
                if (tracker.size() == 0) {
                    cancel();
                    task = null;
                    finishCleanup();
                    if (done != null) done.run();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Synchronous cleanup, used on shutdown. */
    public void cleanupNow() {
        cleaning = true;
        if (task != null) {
            task.cancel();
            task = null;
        }
        removeEntities();
        while (tracker.size() > 0) clearBatch(20000);
        finishCleanup();
    }

    private void clearBatch(int max) {
        for (long p : tracker.drain(max)) {
            setAir(BlockTracker.unpackX(p), BlockTracker.unpackY(p), BlockTracker.unpackZ(p));
        }
    }

    private void removeEntities() {
        for (Entity e : world.getNearbyEntities(bounds)) {
            if (!(e instanceof Player)) e.remove();
        }
    }

    private void finishCleanup() {
        removeEntities();
        for (long key : ticketChunks) {
            world.removePluginChunkTicket((int) (key >> 32), (int) key, plugin);
        }
        ticketChunks.clear();
        manager.release(this);
    }
}
