package dev.riftevents.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.HashMap;
import java.util.Map;

public final class Text {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Text() {
    }

    public static Component mm(String input) {
        return MM.deserialize(input == null ? "" : input);
    }

    public static Component mm(String input, Map<String, String> placeholders) {
        return mm(apply(input, placeholders));
    }

    /** MiniMessage component with italics disabled unless explicitly requested (for item names / lore). */
    public static Component item(String input, Map<String, String> placeholders) {
        return mm(apply(input, placeholders)).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static Component item(String input) {
        return item(input, Map.of());
    }

    public static String apply(String input, Map<String, String> placeholders) {
        if (input == null) return "";
        if (placeholders == null || placeholders.isEmpty()) return input;
        String out = input;
        for (Map.Entry<String, String> e : placeholders.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }

    public static Map<String, String> ph(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    public static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    public static String time(long seconds) {
        if (seconds < 0) seconds = 0;
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return String.format("%dh %02dm", h, m);
        return String.format("%d:%02d", m, s);
    }
}
