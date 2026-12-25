package dev.riftevents.rift;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.RiftConfig;
import dev.riftevents.config.Settings;
import dev.riftevents.core.RiftRegistry;
import dev.riftevents.model.Defs.RiftTypeDef;
import dev.riftevents.util.WeightedTable;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/** Registry, scheduler and spawn pipeline for all live rifts. One repeating task drives every rift. */
public final class RiftManager {
    public record SpawnResult(boolean ok, String messageKey, RiftInstance rift) {
    }

    private final RiftEventsPlugin plugin;
    private final RiftRegistry<RiftInstance> registry;
    private final RiftSpawner spawner;
    private final Map<UUID, RiftInstance> byPlayer = new HashMap<>();
    private BukkitTask task;
    private long nextSpawnTicks;
    private boolean paused;
    private boolean spawning;

    public RiftManager(RiftEventsPlugin plugin) {
        this.plugin = plugin;
        this.registry = new RiftRegistry<>(() -> plugin.cfg().settings.maxConcurrent);
        this.spawner = new RiftSpawner(plugin, this);
    }

    // ------------------------------------------------------------------ lifecycle

    public void start() {
        scheduleNext();
        restartTask();
    }

    public void onReload() {
        scheduleNext();
        restartTask();
    }

    private void restartTask() {
        if (task != null) task.cancel();
        int interval = plugin.cfg().settings.tickInterval;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(interval), interval, interval);
    }

    private void scheduleNext() {
        Settings s = plugin.cfg().settings;
        int sec = s.minIntervalSec + ThreadLocalRandom.current().nextInt(s.maxIntervalSec - s.minIntervalSec + 1);
        nextSpawnTicks = sec * 20L;
    }

    private void tick(int dt) {
        for (RiftInstance r : registry.values()) {
            try {
                r.tick(dt);
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Rift " + r.id() + " crashed and is being closed", e);
                r.closeNow(false);
            }
        }
        Settings s = plugin.cfg().settings;
        if (!s.schedulerEnabled || paused) return;
        nextSpawnTicks -= dt;
        if (nextSpawnTicks > 0) return;
        scheduleNext();
        if (Bukkit.getOnlinePlayers().size() < s.minOnline) return;
        spawn(null, null, false, result -> {
            if (!result.ok()) plugin.getLogger().fine("Scheduled rift skipped: " + result.messageKey());
        });
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (RiftInstance r : registry.values()) r.closeNow(true);
    }

    // ------------------------------------------------------------------ spawning

    public RiftTypeDef pickType() {
        RiftConfig cfg = plugin.cfg();
        List<RiftTypeDef> enabled = new ArrayList<>();
        for (RiftTypeDef t : cfg.rifts.values()) if (t.enabled() && t.weight() > 0) enabled.add(t);
        return new WeightedTable<>(enabled, RiftTypeDef::weight).roll(ThreadLocalRandom.current());
    }

    /**
     * @param type  null for a weighted random type
     * @param fixed null to find a random surface location
     */
    public void spawn(RiftTypeDef type, Location fixed, boolean ignoreCap, Consumer<SpawnResult> callback) {
        if (!ignoreCap && registry.size() >= plugin.cfg().settings.maxConcurrent) {
            callback.accept(new SpawnResult(false, "rift.cap-reached", null));
            return;
        }
        RiftTypeDef chosen = type != null ? type : pickType();
        if (chosen == null) {
            callback.accept(new SpawnResult(false, "rift.no-types", null));
            return;
        }
        if (fixed != null) {
            callback.accept(create(chosen, fixed, ignoreCap));
            return;
        }
        if (spawning) {
            callback.accept(new SpawnResult(false, "rift.busy", null));
            return;
        }
        spawning = true;
        spawner.find(chosen, loc -> {
            spawning = false;
            callback.accept(create(chosen, loc, ignoreCap));
        }, () -> {
            spawning = false;
            callback.accept(new SpawnResult(false, "rift.no-location", null));
        });
    }

    private SpawnResult create(RiftTypeDef type, Location loc, boolean ignoreCap) {
        String id = newId();
        RiftInstance inst = new RiftInstance(plugin, this, plugin.cfg(), id, type, loc);
        if (!registry.tryRegister(id, inst, ignoreCap)) return new SpawnResult(false, "rift.cap-reached", null);
        inst.open();
        return new SpawnResult(true, "rift.started", inst);
    }

    private String newId() {
        String id;
        do {
            id = UUID.randomUUID().toString().substring(0, 6);
        } while (registry.contains(id));
        return id;
    }

    // ------------------------------------------------------------------ lookups

    public List<RiftInstance> all() {
        return registry.values();
    }

    public RiftInstance get(String id) {
        return id == null ? null : registry.get(id.toLowerCase());
    }

    public RiftInstance instanceOf(UUID player) {
        return byPlayer.get(player);
    }

    void bind(UUID player, RiftInstance inst) {
        byPlayer.put(player, inst);
    }

    void unbind(UUID player) {
        byPlayer.remove(player);
    }

    void remove(RiftInstance inst) {
        registry.remove(inst.id());
        byPlayer.values().removeIf(r -> r == inst);
    }

    public int totalEnemies() {
        int n = 0;
        for (RiftInstance r : registry.values()) n += r.enemyCount();
        return n;
    }

    public boolean tooCloseToOtherRift(Location loc, int minDistance) {
        if (minDistance <= 0) return false;
        for (RiftInstance r : registry.values()) {
            Location p = r.portal();
            if (p.getWorld() == loc.getWorld() && p.distanceSquared(loc) < (double) minDistance * minDistance) return true;
        }
        return false;
    }

    public RiftInstance nearest(Location from) {
        RiftInstance best = null;
        double bestD = Double.MAX_VALUE;
        for (RiftInstance r : registry.values()) {
            Location p = r.portal();
            if (p.getWorld() != from.getWorld() || r.session().state().isTerminal()) continue;
            double d = p.distanceSquared(from);
            if (d < bestD) {
                bestD = d;
                best = r;
            }
        }
        return best;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public long secondsUntilNextSpawn() {
        return Math.max(0, nextSpawnTicks / 20);
    }

    /** Players that rejoin while standing in the arena world (e.g. after a crash) are sent back safely. */
    public void rescue(Player p) {
        if (!plugin.arenas().isArenaWorld(p.getWorld()) || instanceOf(p.getUniqueId()) != null) return;
        ReturnData rd = ReturnData.load(plugin.returnKey(), p);
        Location dest = rd != null ? rd.location() : Bukkit.getWorlds().get(0).getSpawnLocation();
        p.teleport(dev.riftevents.util.SafeLocation.safe(dest));
        if (rd != null) p.setGameMode(rd.mode());
        ReturnData.clear(plugin.returnKey(), p);
        p.resetPlayerTime();
        p.resetPlayerWeather();
    }
}
