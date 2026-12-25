package dev.riftevents.listener;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.rift.RiftInstance;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Locale;

/** Bukkit event glue: routes events to the rift the player/entity belongs to and protects the arena world. */
public final class RiftListener implements Listener {
    private final RiftEventsPlugin plugin;

    public RiftListener(RiftEventsPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean inArenaWorld(World w) {
        return plugin.arenas().isArenaWorld(w);
    }

    private RiftInstance riftOf(Player p) {
        return plugin.rifts().instanceOf(p.getUniqueId());
    }

    // ---------------------------------------------------------------- players

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.stats().load(p.getUniqueId(), p.getName());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) plugin.rifts().rescue(p);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        RiftInstance r = riftOf(p);
        if (r != null) r.onQuit(p);
        plugin.stats().unload(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        RiftInstance r = riftOf(p);
        if (r != null && r.isArenaPlayer(p)) r.onPlayerDeath(p, e);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        RiftInstance r = riftOf(p);
        if (r != null) r.onPlayerRespawn(p, e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (riftOf(p) == null || p.hasPermission("riftevents.bypass")) return;
        String msg = e.getMessage();
        if (msg.startsWith("/")) msg = msg.substring(1);
        String label = msg.split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) label = label.substring(colon + 1);
        if (plugin.cfg().settings.allowedCommands.contains(label)) return;
        e.setCancelled(true);
        plugin.msg().send(p, "arena.command-blocked");
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        PlayerTeleportEvent.TeleportCause c = e.getCause();
        if (c != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && c != PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) return;
        if (riftOf(e.getPlayer()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        RiftInstance r = riftOf(p);
        if (r != null && r.onBlockInteract(p, e.getClickedBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        RiftInstance r = riftOf(p);
        if (r != null && r.onItemPickup(p, e.getItem())) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- enemies

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDeath(EntityDeathEvent e) {
        LivingEntity entity = e.getEntity();
        String riftId = plugin.enemies().riftIdOf(entity);
        if (riftId == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        RiftInstance r = plugin.rifts().get(riftId);
        if (r != null) r.onEnemyDeath(entity, entity.getKiller());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (plugin.cfg().settings.pvp || !(e.getEntity() instanceof Player victim) || !inArenaWorld(victim.getWorld())) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) damager = shooter;
        if (damager instanceof Player) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- arena protection

    private boolean protectedFor(Player p) {
        return inArenaWorld(p.getWorld()) && !p.hasPermission("riftevents.bypass");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (protectedFor(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (protectedFor(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (protectedFor(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (protectedFor(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        if (inArenaWorld(e.getEntity().getWorld())) e.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (inArenaWorld(e.getBlock().getWorld())) e.blockList().clear();
    }
}
