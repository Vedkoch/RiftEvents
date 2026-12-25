package dev.riftevents.reward;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.RiftConfig;
import dev.riftevents.model.Defs.ItemSpec;
import dev.riftevents.model.Defs.RewardEntry;
import dev.riftevents.model.Defs.RewardSet;
import dev.riftevents.model.Defs.RewardType;
import dev.riftevents.model.Defs.RiftTypeDef;
import dev.riftevents.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Grants end-of-rift rewards and records the outcome in the player statistics. */
public final class RewardService {
    private final RiftEventsPlugin plugin;
    private final ClaimLedger ledger;
    private final NamespacedKey collectibleKey;

    public RewardService(RiftEventsPlugin plugin) {
        this.plugin = plugin;
        this.ledger = new ClaimLedger((rift, player, kind) -> plugin.stats().logClaim(rift, player, kind));
        this.collectibleKey = new NamespacedKey(plugin, "collectible");
    }

    public void forgetRift(String riftId) {
        ledger.forget(riftId);
    }

    /**
     * @param present players still inside the rift when it ended
     * @param joined  everybody who entered at some point (online only)
     */
    public void onRiftEnd(RiftConfig cfg, String riftId, RiftTypeDef type, boolean completed,
                          Collection<Player> present, Collection<Player> joined) {
        RewardSet set = cfg.rewardSets.get(type.rewardSetId());
        RewardDistributor dist = new RewardDistributor(ledger, cfg.tables, ThreadLocalRandom.current());
        RewardDistributor.Sink sink = (uuid, entry, kind) -> deliver(uuid, entry, kind);

        if (set != null) dist.distribute(riftId, "participation", ids(joined), set.participation(), sink);

        Collection<Player> winners = completed ? (cfg.settings.requirePresence ? present : joined) : List.of();
        if (completed && set != null) {
            List<UUID> all = ids(winners);
            List<UUID> first = new ArrayList<>();
            for (UUID id : all) {
                if (!plugin.stats().hasCompleted(id, type.id())) first.add(id);
            }
            dist.distribute(riftId, "first-completion", first, set.firstCompletion(), sink);
            dist.distribute(riftId, "completion", all, set.completion(), sink);
            dist.distribute(riftId, "bonus", all, set.bonus(), sink);
        }
        for (Player p : joined) {
            boolean won = completed && winners.contains(p);
            plugin.stats().edit(p.getUniqueId(), p.getName(), s -> {
                if (won) {
                    s.completed++;
                    s.completions.merge(type.id(), 1, Integer::sum);
                } else {
                    s.failed++;
                }
            });
        }
    }

    private static List<UUID> ids(Collection<Player> players) {
        List<UUID> out = new ArrayList<>();
        for (Player p : players) out.add(p.getUniqueId());
        return out;
    }

    private void deliver(UUID uuid, RewardEntry entry, String kind) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return;
        if (entry.type() == RewardType.ITEM && entry.item() != null) {
            int amount = ThreadLocalRandom.current().nextInt(entry.item().min(), entry.item().max() + 1);
            ItemStack stack = buildItem(entry.item(), amount, entry.collectibleId());
            for (ItemStack left : p.getInventory().addItem(stack).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        } else if (entry.type() == RewardType.COMMAND && entry.command() != null) {
            String cmd = entry.command().replace("{player}", p.getName()).replace("{uuid}", p.getUniqueId().toString());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
        if (entry.collectibleId() != null) {
            plugin.stats().edit(uuid, p.getName(), s -> s.collectibles.merge(entry.collectibleId(), 1, Integer::sum));
        }
        plugin.stats().edit(uuid, p.getName(), s -> s.rewards++);
        String kindLabel = plugin.msg().text("reward.kind." + kind, Map.of());
        plugin.msg().send(p, "reward.received", Text.ph("label", entry.label(), "kind", kindLabel, "rarity", entry.rarity()));
    }

    /** Builds the item for a reward entry; also used by the reward preview GUI (amount = min). */
    public ItemStack buildItem(ItemSpec spec, int amount, String collectibleId) {
        ItemStack stack = new ItemStack(spec.material(), Math.max(1, Math.min(amount, spec.material().getMaxStackSize())));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        if (spec.name() != null) meta.displayName(Text.item(spec.name()));
        if (!spec.lore().isEmpty()) {
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String line : spec.lore()) lore.add(Text.item(line));
            meta.lore(lore);
        }
        for (Map.Entry<String, Integer> e : spec.enchants().entrySet()) {
            Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(e.getKey()));
            if (ench != null) meta.addEnchant(ench, e.getValue(), true);
        }
        if (spec.glow()) meta.setEnchantmentGlintOverride(true);
        if (spec.customModelData() > 0) meta.setCustomModelData(spec.customModelData());
        if (collectibleId != null) meta.getPersistentDataContainer().set(collectibleKey, PersistentDataType.STRING, collectibleId);
        stack.setItemMeta(meta);
        return stack;
    }
}
