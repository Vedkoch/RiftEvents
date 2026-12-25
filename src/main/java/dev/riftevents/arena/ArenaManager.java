package dev.riftevents.arena;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.Settings;
import dev.riftevents.model.Defs.ArenaTemplate;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Owns the void arena world and hands out non-overlapping arena slots. */
public final class ArenaManager {
    private static final String MARKER = ".riftevents-arena";
    private static final int COLUMNS = 8;
    private static final int FLOOR_Y = 100;

    private final RiftEventsPlugin plugin;
    private final Set<Integer> usedSlots = new HashSet<>();
    private final List<ArenaInstance> active = new ArrayList<>();
    private World world;

    public ArenaManager(RiftEventsPlugin plugin) {
        this.plugin = plugin;
    }

    public World world() {
        return world;
    }

    public boolean isArenaWorld(World w) {
        return world != null && w != null && w.getUID().equals(world.getUID());
    }

    /** Creates (or reuses) the arena world. Stale blocks from a crashed run are removed by deleting our own world folder. */
    public void ensureWorld() {
        if (world != null) return;
        Settings s = plugin.cfg().settings;
        String name = s.arenaWorld;
        World existing = Bukkit.getWorld(name);
        if (existing == null) {
            if (!Bukkit.getWorlds().isEmpty() && Bukkit.getWorlds().get(0).getName().equals(name)) {
                plugin.getLogger().severe("arena.world-name must not be the main world. Rifts cannot start.");
                return;
            }
            File folder = new File(Bukkit.getWorldContainer(), name);
            if (s.purgeOnStartup && new File(folder, MARKER).exists()) deleteRecursively(folder.toPath());
            WorldCreator creator = new WorldCreator(name);
            creator.generator(new VoidGenerator());
            creator.environment(World.Environment.NORMAL);
            creator.generateStructures(false);
            existing = creator.createWorld();
        }
        if (existing == null) {
            plugin.getLogger().severe("Could not create the arena world '" + name + "'. Rifts cannot start.");
            return;
        }
        world = existing;
        try {
            File marker = new File(Bukkit.getWorldContainer(), name + File.separator + MARKER);
            if (!marker.exists()) marker.createNewFile();
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not write arena marker file", e);
        }
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        world.setTime(18000);
        world.setStorm(false);
        world.setThundering(false);
        world.setSpawnFlags(false, false);
    }

    /** Returns a ready-to-build arena, or null if the world is missing or all slots are in use. */
    public ArenaInstance allocate(ArenaTemplate template) {
        ensureWorld();
        if (world == null) return null;
        Settings s = plugin.cfg().settings;
        int slot = -1;
        for (int i = 0; i < s.maxSlots; i++) {
            if (!usedSlots.contains(i)) {
                slot = i;
                break;
            }
        }
        if (slot < 0) return null;
        usedSlots.add(slot);
        int ox = (slot % COLUMNS) * s.slotSpacing;
        int oz = (slot / COLUMNS) * s.slotSpacing;
        ArenaInstance a = new ArenaInstance(plugin, this, template, world, slot, ox, FLOOR_Y, oz);
        active.add(a);
        return a;
    }

    void release(ArenaInstance a) {
        usedSlots.remove(a.slot());
        active.remove(a);
    }

    public int activeCount() {
        return active.size();
    }

    public void shutdown() {
        for (ArenaInstance a : new ArrayList<>(active)) a.cleanupNow();
    }

    private void deleteRecursively(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    plugin.getLogger().warning("Could not delete " + p + ": " + e.getMessage());
                }
            });
        } catch (IOException e) {
            plugin.getLogger().warning("Could not purge old arena world: " + e.getMessage());
        }
    }
}
