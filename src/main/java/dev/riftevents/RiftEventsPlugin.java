package dev.riftevents;

import dev.riftevents.arena.ArenaManager;
import dev.riftevents.command.RiftCommand;
import dev.riftevents.config.ConfigIssues;
import dev.riftevents.config.ConfigManager;
import dev.riftevents.config.Messages;
import dev.riftevents.config.RiftConfig;
import dev.riftevents.enemy.EnemyManager;
import dev.riftevents.gui.GuiManager;
import dev.riftevents.listener.RiftListener;
import dev.riftevents.reward.RewardService;
import dev.riftevents.rift.RiftManager;
import dev.riftevents.storage.StatsService;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * RiftEvents - dimensional rift events for Paper. Copyright (c) 2026 Ifyouneedme_, MIT License. Not Folia-compatible (it uses the classic scheduler).
 */
public final class RiftEventsPlugin extends JavaPlugin {
    private ConfigManager configManager;
    private StatsService stats;
    private ArenaManager arenas;
    private EnemyManager enemies;
    private RewardService rewards;
    private RiftManager rifts;
    private GuiManager gui;
    private NamespacedKey returnKey;

    @Override
    public void onEnable() {
        returnKey = new NamespacedKey(this, "return");
        configManager = new ConfigManager(this);
        ConfigIssues issues = configManager.load();
        issues.report(getLogger());
        if (issues.hasErrors() || configManager.config() == null) {
            getLogger().severe("Invalid configuration - RiftEvents is disabled. Fix the errors above and restart.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        stats = new StatsService(this);
        arenas = new ArenaManager(this);
        enemies = new EnemyManager(this);
        rewards = new RewardService(this);
        rifts = new RiftManager(this);
        gui = new GuiManager(this);

        getServer().getPluginManager().registerEvents(new RiftListener(this), this);
        getServer().getPluginManager().registerEvents(gui, this);
        PluginCommand cmd = getCommand("rift");
        if (cmd != null) {
            RiftCommand handler = new RiftCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }
        // World creation and the first scheduler tick happen after the server finished starting.
        getServer().getScheduler().runTask(this, () -> {
            arenas.ensureWorld();
            rifts.start();
        });
        getServer().getScheduler().runTaskTimerAsynchronously(this, () -> stats.flushAll(), 6000L, 6000L);
        for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) stats.load(p.getUniqueId(), p.getName());
    }

    @Override
    public void onDisable() {
        if (rifts != null) rifts.shutdown();
        if (arenas != null) arenas.shutdown();
        if (gui != null) gui.closeAll();
        if (stats != null) stats.shutdown();
    }

    /** Re-reads every config file. A failed reload keeps the previous configuration. */
    public ConfigIssues reload() {
        ConfigIssues issues = configManager.load();
        issues.report(getLogger());
        if (!issues.hasErrors()) rifts.onReload();
        return issues;
    }

    public RiftConfig cfg() {
        return configManager.config();
    }

    public Messages msg() {
        return configManager.messages();
    }

    public StatsService stats() {
        return stats;
    }

    public ArenaManager arenas() {
        return arenas;
    }

    public EnemyManager enemies() {
        return enemies;
    }

    public RewardService rewards() {
        return rewards;
    }

    public RiftManager rifts() {
        return rifts;
    }

    public GuiManager gui() {
        return gui;
    }

    public NamespacedKey returnKey() {
        return returnKey;
    }
}
