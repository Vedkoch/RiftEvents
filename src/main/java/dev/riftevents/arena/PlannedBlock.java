package dev.riftevents.arena;

import org.bukkit.Material;

/** One block of an arena build plan. {@code lightLevel >= 0} means an invisible light block. */
public record PlannedBlock(int x, int y, int z, Material material, int lightLevel) {
}
