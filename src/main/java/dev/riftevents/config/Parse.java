package dev.riftevents.config;

import dev.riftevents.model.Defs.EffectDef;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Small parsing helpers shared by the config classes. They only use pure Bukkit enums (no running server needed). */
final class Parse {
    static final Pattern KEY = Pattern.compile("[a-z0-9_./-]+");

    private Parse() {
    }

    static <E extends Enum<E>> E enumVal(Class<E> type, String raw, E def, String path, ConfigIssues issues) {
        if (raw == null || raw.isBlank()) return def;
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_'));
        } catch (IllegalArgumentException ex) {
            issues.error(path, "unknown value '" + raw + "' (expected one of " + Arrays.toString(type.getEnumConstants()) + ")");
            return null;
        }
    }

    static Material material(String raw, String path, ConfigIssues issues) {
        if (raw == null || raw.isBlank()) {
            issues.error(path, "material is required");
            return null;
        }
        Material m = Material.matchMaterial(raw.trim());
        if (m == null) issues.error(path, "unknown material '" + raw + "'");
        return m;
    }

    static Particle particle(String raw, Particle def, String path, ConfigIssues issues) {
        Particle p = enumVal(Particle.class, raw, def, path, issues);
        if (p != null && p.getDataType() != Void.class) {
            issues.error(path, "particle " + p + " needs extra data and is not supported here");
            return null;
        }
        return p;
    }

    /** Converts a map (from getMapList) into a section so the normal getters can be used. */
    static ConfigurationSection sectionOf(Map<?, ?> map) {
        MemoryConfiguration mc = new MemoryConfiguration();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            String key = String.valueOf(e.getKey());
            if (e.getValue() instanceof Map<?, ?> nested) mc.createSection(key, nested);
            else mc.set(key, e.getValue());
        }
        return mc;
    }

    static int[] triple(ConfigurationSection s, String key, int[] def) {
        List<Integer> l = s.getIntegerList(key);
        if (l.size() != 3) return def;
        return new int[]{l.get(0), l.get(1), l.get(2)};
    }

    /** Accepts 5 or "4-8". Returns {min,max} or null when invalid. */
    static int[] range(Object raw, int defMin, int defMax) {
        if (raw == null) return new int[]{defMin, defMax};
        if (raw instanceof Number n) {
            int v = n.intValue();
            return v < 1 ? null : new int[]{v, v};
        }
        String s = raw.toString().trim();
        try {
            int dash = s.indexOf('-', 1);
            if (dash > 0) {
                int a = Integer.parseInt(s.substring(0, dash).trim());
                int b = Integer.parseInt(s.substring(dash + 1).trim());
                if (a < 1 || b < a) return null;
                return new int[]{a, b};
            }
            int v = Integer.parseInt(s);
            return v < 1 ? null : new int[]{v, v};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static List<EffectDef> effects(List<? extends Map<?, ?>> raw, String path, ConfigIssues issues) {
        List<EffectDef> out = new ArrayList<>();
        int i = 0;
        for (Map<?, ?> m : raw) {
            ConfigurationSection s = sectionOf(m);
            String key = s.getString("effect", "").toLowerCase(Locale.ROOT);
            if (!KEY.matcher(key).matches()) {
                issues.error(path + "[" + i + "]", "invalid effect key '" + key + "'");
            } else {
                int amp = Math.max(0, Math.min(10, s.getInt("amplifier", 0)));
                out.add(new EffectDef(key, amp));
            }
            i++;
        }
        return out;
    }
}
