package dev.riftevents.config;

import dev.riftevents.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** messages.yml accessor. Values are MiniMessage strings with {placeholder} tokens. */
public final class Messages {
    private final FileConfiguration cfg;

    public Messages(FileConfiguration cfg) {
        this.cfg = cfg;
    }

    public String raw(String key) {
        String s = cfg.getString(key);
        if (s == null) {
            List<String> list = cfg.getStringList(key);
            if (!list.isEmpty()) s = String.join("\n", list);
        }
        return s;
    }

    public String text(String key, Map<String, String> ph) {
        String raw = raw(key);
        return raw == null ? key : Text.apply(raw, ph);
    }

    public Component component(String key, Map<String, String> ph) {
        String raw = raw(key);
        if (raw == null) return Text.mm("<red>[missing message: " + key + "]");
        return Text.mm(raw, ph);
    }

    public Component prefixed(String key, Map<String, String> ph) {
        String prefix = cfg.getString("prefix", "");
        return Text.mm(prefix).append(component(key, ph));
    }

    public List<Component> lines(String key, Map<String, String> ph) {
        List<Component> out = new ArrayList<>();
        String raw = raw(key);
        if (raw == null) return out;
        for (String line : raw.split("\n")) out.add(Text.mm(line, ph));
        return out;
    }

    public void send(CommandSender to, String key, Map<String, String> ph) {
        to.sendMessage(prefixed(key, ph));
    }

    public void send(CommandSender to, String key) {
        send(to, key, Map.of());
    }
}
