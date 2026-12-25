package dev.riftevents.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/** Finds a standable spot at or near a location. */
public final class SafeLocation {
    private SafeLocation() {
    }

    public static Location safe(Location base) {
        World w = base.getWorld();
        if (w == null) return base;
        int x = base.getBlockX();
        int z = base.getBlockZ();
        int minY = w.getMinHeight();
        int maxY = w.getMaxHeight() - 2;
        int y0 = Math.max(minY + 1, Math.min(maxY, base.getBlockY()));
        for (int d = 0; d <= 6; d++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                if (d == 0 && sign == -1) continue;
                int y = y0 + d * sign;
                if (y <= minY || y > maxY) continue;
                if (isSafe(w, x, y, z)) return at(w, x, y, z, base);
            }
        }
        int top = w.getHighestBlockYAt(x, z);
        return at(w, x, Math.min(top + 1, maxY), z, base);
    }

    private static boolean isSafe(World w, int x, int y, int z) {
        Block feet = w.getBlockAt(x, y, z);
        Block head = w.getBlockAt(x, y + 1, z);
        Block floor = w.getBlockAt(x, y - 1, z);
        if (!feet.isPassable() || feet.isLiquid() || feet.getType() == Material.FIRE) return false;
        if (!head.isPassable() || head.isLiquid()) return false;
        Material fm = floor.getType();
        return fm.isSolid() && fm != Material.MAGMA_BLOCK && fm != Material.CACTUS;
    }

    private static Location at(World w, int x, int y, int z, Location base) {
        return new Location(w, x + 0.5, y, z + 0.5, base.getYaw(), base.getPitch());
    }
}
