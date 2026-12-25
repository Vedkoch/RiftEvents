package dev.riftevents.storage;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.Settings;

import java.io.File;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Caches player stats in memory and persists them on a single IO thread; the main thread never touches JDBC.
 * If no database can be opened, stats stay in memory only and a warning is logged.
 */
public final class StatsService {
    private final RiftEventsPlugin plugin;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "RiftEvents-IO");
        t.setDaemon(true);
        return t;
    });
    private final Map<UUID, CompletableFuture<PlayerStats>> cache = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    private SqlStorage storage;

    public StatsService(RiftEventsPlugin plugin) {
        this.plugin = plugin;
        open(plugin.cfg().settings);
    }

    private void open(Settings s) {
        SqlStorage candidate = null;
        if (s.storageType.equals("mysql")) {
            candidate = tryInit(SqlStorage.mysql(s.mysqlHost, s.mysqlPort, s.mysqlDb, s.mysqlUser, s.mysqlPass, s.mysqlSsl), "MySQL");
            if (candidate == null) plugin.getLogger().warning("MySQL unavailable - falling back to SQLite.");
        }
        if (candidate == null) {
            File f = new File(plugin.getDataFolder(), s.sqliteFile);
            candidate = tryInit(SqlStorage.sqlite(f), "SQLite");
        }
        storage = candidate;
        if (storage == null) plugin.getLogger().severe("No database available: statistics will not be saved.");
    }

    private SqlStorage tryInit(SqlStorage st, String label) {
        try {
            st.init();
            plugin.getLogger().info("Using " + label + " storage.");
            return st;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, label + " storage failed: " + e.getMessage());
            st.close();
            return null;
        }
    }

    private CompletableFuture<PlayerStats> future(UUID id, String name) {
        return cache.computeIfAbsent(id, k -> CompletableFuture.supplyAsync(() -> loadOrNew(id, name), io));
    }

    private PlayerStats loadOrNew(UUID id, String name) {
        if (storage == null) return new PlayerStats(id, name);
        try {
            return storage.load(id, name);
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Could not load stats for " + name, e);
            return new PlayerStats(id, name);
        }
    }

    /** Starts loading in the background (call on join). */
    public void load(UUID id, String name) {
        future(id, name);
    }

    /** Applies a change once the stats are loaded and marks them for saving. */
    public void edit(UUID id, String name, Consumer<PlayerStats> change) {
        future(id, name).thenAccept(s -> {
            synchronized (s) {
                change.accept(s);
                s.name = name;
            }
            dirty.add(id);
        });
    }

    /** Copy of the loaded stats, or null while still loading / unknown. */
    public PlayerStats snapshot(UUID id) {
        CompletableFuture<PlayerStats> f = cache.get(id);
        if (f == null || !f.isDone() || f.isCompletedExceptionally()) return null;
        PlayerStats s = f.getNow(null);
        if (s == null) return null;
        synchronized (s) {
            return s.copy();
        }
    }

    /** True only when the stats are loaded and show a previous completion of the rift type. */
    public boolean hasCompleted(UUID id, String typeId) {
        PlayerStats s = snapshot(id);
        return s != null && s.hasCompleted(typeId);
    }

    public boolean isLoaded(UUID id) {
        return snapshot(id) != null;
    }

    /** Audit log of a reward claim (duplicate prevention itself is the in-memory ledger). */
    public void logClaim(String riftId, UUID player, String kind) {
        if (storage == null) return;
        io.execute(() -> {
            try {
                storage.recordClaim(riftId, player, kind);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "Could not record reward claim", e);
            }
        });
    }

    public void flush(UUID id) {
        if (!dirty.remove(id)) return;
        PlayerStats copy = snapshot(id);
        if (copy == null || storage == null) return;
        io.execute(() -> save(copy));
    }

    public void flushAll() {
        for (UUID id : new ArrayList<>(dirty)) flush(id);
    }

    public void unload(UUID id) {
        flush(id);
        cache.remove(id);
    }

    private void save(PlayerStats s) {
        try {
            storage.save(s);
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Could not save stats for " + s.name, e);
        }
    }

    public void shutdown() {
        flushAll();
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) plugin.getLogger().warning("Stats saving timed out.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (storage != null) storage.close();
    }
}
