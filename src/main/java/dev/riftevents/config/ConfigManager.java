package dev.riftevents.config;

import dev.riftevents.RiftEventsPlugin;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Loads the seven YAML files. A failed (re)load keeps the previously active configuration. */
public final class ConfigManager {
    public static final List<String> FILES = List.of("config.yml", "rifts.yml", "challenges.yml", "enemies.yml",
            "rewards.yml", "messages.yml", "arenas.yml");

    private final RiftEventsPlugin plugin;
    private volatile RiftConfig current;
    private volatile Messages messages;

    public ConfigManager(RiftEventsPlugin plugin) {
        this.plugin = plugin;
    }

    public RiftConfig config() {
        return current;
    }

    public Messages messages() {
        return messages;
    }

    public ConfigIssues load() {
        ConfigIssues issues = new ConfigIssues();
        File dir = plugin.getDataFolder();
        if (!dir.exists() && !dir.mkdirs()) {
            issues.error("plugin folder", "cannot create " + dir);
            return issues;
        }
        Map<String, YamlConfiguration> yaml = new HashMap<>();
        for (String name : FILES) {
            File f = new File(dir, name);
            if (!f.exists()) plugin.saveResource(name, false);
            YamlConfiguration y = new YamlConfiguration();
            try {
                y.load(f);
            } catch (IOException | InvalidConfigurationException e) {
                issues.error(name, "cannot be read: " + e.getMessage());
            }
            if (name.equals("config.yml") || name.equals("messages.yml")) attachDefaults(y, name);
            yaml.put(name, y);
        }
        if (issues.hasErrors()) return issues;

        RiftConfig cfg = RiftConfig.parse(yaml.get("config.yml"), yaml.get("rifts.yml"), yaml.get("challenges.yml"),
                yaml.get("enemies.yml"), yaml.get("rewards.yml"), yaml.get("arenas.yml"), issues);
        if (!issues.hasErrors()) RuntimeChecks.run(cfg, issues);
        if (!issues.hasErrors()) {
            current = cfg;
            messages = new Messages(yaml.get("messages.yml"));
        }
        return issues;
    }

    /** Bundled files act as fallbacks so keys added in later versions never break an older config. */
    private void attachDefaults(YamlConfiguration target, String name) {
        try (InputStream in = plugin.getResource(name)) {
            if (in == null) return;
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            target.setDefaults(defaults);
        } catch (IOException | InvalidConfigurationException ignored) {
            // defaults are optional
        }
    }
}
