package dev.riftevents.rift;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.Settings;
import dev.riftevents.model.Defs.RiftTypeDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/** Finds safe random surface locations for new portals, loading chunks asynchronously. */
public final class RiftSpawner {
    private final RiftEventsPlugin plugin;
    private final RiftManager manager;
    private final Random rnd = new Random();

    public RiftSpawner(RiftEventsPlugin plugin, RiftManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void find(RiftTypeDef type, Consumer<Location> found, Runnable failed) {
        Settings s = plugin.cfg().settings;
        List<String> names = type.worlds().isEmpty() ? s.spawnWorlds : type.worlds();
        List<World> worlds = new ArrayList<>();
        for (String n : names) {
            World w = Bukkit.getWorld(n);
            if (w != null && !plugin.arenas().isArenaWorld(w)) worlds.add(w);
        }
        if (worlds.isEmpty()) {
            failed.run();
            return;
        }
        attempt(worlds, s, 0, found, failed);
    }

    private void attempt(List<World> worlds, Settings s, int n, Consumer<Location> found, Runnable failed) {
        if (n >= s.spawnAttempts) {
            failed.run();
            return;
        }
        World w = worlds.get(rnd.nextInt(worlds.size()));
        Location center = w.getSpawnLocation();
        double angle = rnd.nextDouble() * Math.PI * 2;
        double min = s.spawnMinRadius;
        double max = s.spawnMaxRadius;
        double radius = Math.sqrt(rnd.nextDouble() * (max * max - min * min) + min * min);
        int x = center.getBlockX() + (int) Math.round(Math.cos(angle) * radius);
        int z = center.getBlockZ() + (int) Math.round(Math.sin(angle) * radius);
        if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) {
            attempt(worlds, s, n + 1, found, failed);
            return;
        }
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            Location loc = evaluate(w, x, z, s);
            if (loc == null) attempt(worlds, s, n + 1, found, failed);
            else found.accept(loc);
        })).exceptionally(ex -> {
            Bukkit.getScheduler().runTask(plugin, () -> attempt(worlds, s, n + 1, found, failed));
            return null;
        });
    }

    private Location evaluate(World w, int x, int z, Settings s) {
        int y = w.getHighestBlockYAt(x, z);
        if (y < w.getMinHeight() + 2 || y > w.getMaxHeight() - 6) return null;
        Block ground = w.getBlockAt(x, y, z);
        if (ground.isLiquid()) return null;
        String biome = ground.getBiome().getKey().getKey();
        if (s.blockedBiomes.contains(biome)) return null;
        Location loc = new Location(w, x + 0.5, y + 1, z + 0.5);
        if (manager.tooCloseToOtherRift(loc, s.minRiftDistance)) return null;
        return loc;
    }
}
