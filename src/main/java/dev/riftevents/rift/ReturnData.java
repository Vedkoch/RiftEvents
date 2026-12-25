package dev.riftevents.rift;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/** Where a player came from (and their game mode). Mirrored into the player's persistent data so a crash cannot strand them. */
public record ReturnData(Location location, GameMode mode) {

    public String encode() {
        World w = location.getWorld();
        return w.getUID() + "|" + location.getX() + "|" + location.getY() + "|" + location.getZ() + "|"
                + location.getYaw() + "|" + location.getPitch() + "|" + mode.name();
    }

    public static ReturnData decode(String s) {
        try {
            String[] p = s.split("\\|");
            World w = Bukkit.getWorld(UUID.fromString(p[0]));
            if (w == null) return null;
            Location l = new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]), Float.parseFloat(p[5]));
            return new ReturnData(l, GameMode.valueOf(p[6]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void store(NamespacedKey key, Player p) {
        p.getPersistentDataContainer().set(key, PersistentDataType.STRING, encode());
    }

    public static ReturnData load(NamespacedKey key, Player p) {
        String s = p.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return s == null ? null : decode(s);
    }

    public static void clear(NamespacedKey key, Player p) {
        p.getPersistentDataContainer().remove(key);
    }
}
