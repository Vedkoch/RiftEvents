package dev.riftevents.gui;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.core.RiftState;
import dev.riftevents.challenge.Challenge;
import dev.riftevents.model.Defs.RewardEntry;
import dev.riftevents.model.Defs.RewardSet;
import dev.riftevents.model.Defs.RewardSlot;
import dev.riftevents.model.Defs.RewardTable;
import dev.riftevents.model.Defs.RiftTypeDef;
import dev.riftevents.rift.RiftInstance;
import dev.riftevents.storage.PlayerStats;
import dev.riftevents.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Inventory GUIs. Titles, row counts, slots, icons and filler come from the {@code gui:} section of config.yml;
 * every screen falls back to sensible defaults when a key is missing.
 */
public final class GuiManager implements Listener {
    interface Screen {
        Component title();

        int size();

        void render(Inventory inv);

        void click(Player p, int slot, ClickType type);

        default boolean refreshable() {
            return false;
        }
    }

    private static final class Holder implements InventoryHolder {
        final Screen screen;
        Inventory inv;

        Holder(Screen screen) {
            this.screen = screen;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final List<Integer> DEFAULT_CONTENT = List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43);

    private final RiftEventsPlugin plugin;
    private final BukkitTask refreshTask;

    public GuiManager(RiftEventsPlugin plugin) {
        this.plugin = plugin;
        this.refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Inventory top = p.getOpenInventory().getTopInventory();
                if (top.getHolder() instanceof Holder h && h.screen.refreshable()) h.screen.render(top);
            }
        }, 20L, 20L);
    }

    public void closeAll() {
        refreshTask.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Holder) p.closeInventory();
        }
    }

    // ------------------------------------------------------------------ entry points

    public void openMain(Player p) {
        open(p, new MainScreen());
    }

    public void openActive(Player p) {
        open(p, new ActiveScreen());
    }

    public void openDetails(Player p, String riftId) {
        open(p, new DetailScreen(riftId));
    }

    public void openTypes(Player p) {
        open(p, new TypesScreen());
    }

    public void openRewards(Player p, String typeId) {
        open(p, new RewardsScreen(typeId));
    }

    public void openStats(Player p) {
        open(p, new StatsScreen(p));
    }

    private void open(Player p, Screen s) {
        Holder h = new Holder(s);
        Inventory inv = Bukkit.createInventory(h, s.size(), s.title());
        h.inv = inv;
        s.render(inv);
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != top || !(e.getWhoClicked() instanceof Player p)) return;
        h.screen.click(p, e.getRawSlot(), e.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ config helpers

    private String gs(String path, String def) {
        return plugin.cfg().raw.getString("gui." + path, def);
    }

    private int gi(String path, int def) {
        return plugin.cfg().raw.getInt("gui." + path, def);
    }

    private Material gm(String path, Material def) {
        Material m = Material.matchMaterial(gs(path, def.name()));
        return m == null ? def : m;
    }

    private List<String> gl(String path, List<String> def) {
        List<String> l = plugin.cfg().raw.getStringList("gui." + path);
        return l.isEmpty() ? def : l;
    }

    private List<Integer> slots(String path, List<Integer> def) {
        List<Integer> l = plugin.cfg().raw.getIntegerList("gui." + path);
        return l.isEmpty() ? def : l;
    }

    private int rows(String screen, int def) {
        return Math.max(1, Math.min(6, gi(screen + ".rows", def)));
    }

    private Component title(String screen, String def, Map<String, String> ph) {
        return Text.mm(gs(screen + ".title", def), ph);
    }

    private ItemStack icon(Material m, String name, List<String> lore, Map<String, String> ph) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        if (meta == null) return st;
        meta.displayName(Text.item(name, ph));
        List<Component> l = new ArrayList<>();
        for (String line : lore) l.add(Text.item(line, ph));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ENCHANTS);
        st.setItemMeta(meta);
        return st;
    }

    private ItemStack filler() {
        return icon(gm("filler", Material.BLACK_STAINED_GLASS_PANE), " ", List.of(), Map.of());
    }

    /** A configurable button: gui.&lt;path&gt;.slot / material / name / lore. */
    private record Button(int slot, ItemStack stack) {
    }

    private Button button(String path, int defSlot, Material defMat, String defName, List<String> defLore,
                          Map<String, String> ph) {
        return new Button(gi(path + ".slot", defSlot),
                icon(gm(path + ".material", defMat), gs(path + ".name", defName), gl(path + ".lore", defLore), ph));
    }

    private void fill(Inventory inv) {
        inv.clear();
        ItemStack f = filler();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, f);
    }

    private void put(Inventory inv, Button b) {
        if (b.slot() >= 0 && b.slot() < inv.getSize()) inv.setItem(b.slot(), b.stack());
    }

    private Button backButton(int rows) {
        return button("back", rows * 9 - 5, Material.ARROW, "<yellow>Back", List.of(), Map.of());
    }

    private String stateName(RiftState s) {
        return plugin.msg().text("state.name." + s.name().toLowerCase(Locale.ROOT), Map.of());
    }

    // ------------------------------------------------------------------ screens

    private final class MainScreen implements Screen {
        @Override
        public Component title() {
            return GuiManager.this.title("main", "<dark_purple>Rift Events", Map.of());
        }

        @Override
        public int size() {
            return rows("main", 3) * 9;
        }

        private Button active() {
            return button("main.active", 11, Material.ENDER_EYE, "<light_purple>Active Rifts",
                    List.of("<gray>See every open rift,", "<gray>its status and objectives.", "", "<yellow>Click to open"),
                    Map.of("count", String.valueOf(plugin.rifts().all().size())));
        }

        private Button types() {
            return button("main.types", 13, Material.NETHER_STAR, "<aqua>Rift Types & Rewards",
                    List.of("<gray>Difficulty, challenges", "<gray>and reward previews.", "", "<yellow>Click to open"), Map.of());
        }

        private Button stats() {
            return button("main.stats", 15, Material.BOOK, "<green>Your Statistics",
                    List.of("<gray>Your rift history.", "", "<yellow>Click to open"), Map.of());
        }

        private Button close() {
            return button("main.close", size() - 5, Material.BARRIER, "<red>Close", List.of(), Map.of());
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            put(inv, active());
            put(inv, types());
            put(inv, stats());
            put(inv, close());
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == active().slot()) openActive(p);
            else if (slot == types().slot()) openTypes(p);
            else if (slot == stats().slot()) openStats(p);
            else if (slot == close().slot()) p.closeInventory();
        }
    }

    private final class ActiveScreen implements Screen {
        private List<RiftInstance> shown = List.of();

        @Override
        public Component title() {
            return GuiManager.this.title("active", "<dark_purple>Active Rifts", Map.of());
        }

        @Override
        public int size() {
            return rows("active", 6) * 9;
        }

        @Override
        public boolean refreshable() {
            return true;
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            shown = plugin.rifts().all();
            List<Integer> slots = slots("active.content-slots", DEFAULT_CONTENT);
            if (shown.isEmpty()) {
                inv.setItem(22, icon(gm("active.empty.material", Material.BARRIER),
                        gs("active.empty.name", "<red>No active rifts"),
                        gl("active.empty.lore", List.of("<gray>The next rift opens in <white>{next}<gray>.")),
                        Map.of("next", Text.time(plugin.rifts().secondsUntilNextSpawn()))));
            }
            for (int i = 0; i < shown.size() && i < slots.size(); i++) {
                RiftInstance r = shown.get(i);
                RiftTypeDef t = r.type();
                inv.setItem(slots.get(i), icon(t.icon(), t.name(), gl("active.entry-lore", List.of(
                        "<gray>Rarity: {rarity}", "<gray>Difficulty: <white>{difficulty}",
                        "<gray>Status: <white>{state}", "<gray>Players: <white>{players}/{max}",
                        "<gray>Portal closes in: <white>{time}", "", "<yellow>Click for details")), r.placeholders()));
            }
            put(inv, backButton(size() / 9));
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == backButton(size() / 9).slot()) {
                openMain(p);
                return;
            }
            List<Integer> slots = slots("active.content-slots", DEFAULT_CONTENT);
            int idx = slots.indexOf(slot);
            if (idx >= 0 && idx < shown.size()) openDetails(p, shown.get(idx).id());
        }
    }

    private final class DetailScreen implements Screen {
        private final String riftId;

        DetailScreen(String riftId) {
            this.riftId = riftId;
        }

        @Override
        public Component title() {
            RiftInstance r = plugin.rifts().get(riftId);
            return GuiManager.this.title("details", "<dark_purple>Rift {id}", r == null ? Map.of("id", riftId) : r.placeholders());
        }

        @Override
        public int size() {
            return rows("details", 4) * 9;
        }

        @Override
        public boolean refreshable() {
            return true;
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            RiftInstance r = plugin.rifts().get(riftId);
            put(inv, backButton(size() / 9));
            if (r == null) {
                inv.setItem(13, icon(Material.BARRIER, "<red>This rift has closed", List.of(), Map.of()));
                return;
            }
            Map<String, String> ph = r.placeholders();
            RiftTypeDef t = r.type();
            List<String> info = new ArrayList<>(List.of("<gray>Rarity: {rarity}", "<gray>Status: <white>{state}"));
            info.addAll(t.description());
            inv.setItem(gi("details.slots.info", 4), icon(t.icon(), t.name(), info, ph));

            double hm = t.enemyHealthMultiplier();
            double dm = t.enemyDamageMultiplier();
            inv.setItem(gi("details.slots.difficulty", 10), icon(gm("details.icons.difficulty", Material.IRON_SWORD),
                    "<red>Difficulty: <white>{difficulty}", List.of(
                            "<gray>Enemy health: <white>x" + fmt(hm), "<gray>Enemy damage: <white>x" + fmt(dm),
                            "<gray>Max players: <white>{max}", "<gray>Time limit: <white>"
                                    + (t.timeLimitSeconds() <= 0 ? "none" : Text.time(t.timeLimitSeconds()))), ph));

            List<String> obj = new ArrayList<>();
            List<Challenge> list = r.session().challenges();
            int idx = r.session().challengeIndex();
            RiftState st = r.session().state();
            for (int i = 0; i < list.size(); i++) {
                Challenge c = list.get(i);
                boolean done = st == RiftState.COMPLETED || i < idx;
                boolean current = st == RiftState.ACTIVE && i == idx;
                String mark = done ? "<green>\u2714 " : current ? "<yellow>\u25b6 " : "<gray>\u25cb ";
                String line = mark + "<white>" + c.def().name();
                if (current) line += " <gray>- " + plugin.msg().text(c.statusKey(), c.statusPlaceholders());
                obj.add(line);
            }
            inv.setItem(gi("details.slots.objectives", 12), icon(gm("details.icons.objectives", Material.MAP),
                    "<gold>Challenge Objectives", obj, ph));

            List<String> names = new ArrayList<>();
            for (java.util.UUID u : r.session().participants()) {
                Player pl = Bukkit.getPlayer(u);
                if (pl != null && names.size() < 12) names.add("<white>" + pl.getName());
            }
            if (names.isEmpty()) names.add("<gray>Nobody inside yet");
            inv.setItem(gi("details.slots.participants", 14), icon(gm("details.icons.participants", Material.PLAYER_HEAD),
                    "<aqua>Players: <white>{players}/{max}", names, ph));

            long left = r.session().timeLeftSeconds();
            inv.setItem(gi("details.slots.time", 16), icon(gm("details.icons.time", Material.CLOCK), "<yellow>Time", List.of(
                    "<gray>Portal closes in: <white>{time}",
                    "<gray>Time left to finish: <white>" + (left < 0 ? "-" : Text.time(left))), ph));

            inv.setItem(gi("details.slots.rewards", 22), icon(gm("details.icons.rewards", Material.CHEST),
                    "<green>Reward Preview", List.of("<gray>See what this rift can drop.", "", "<yellow>Click to open"), ph));
            inv.setItem(gi("details.slots.locate", 24), icon(gm("details.icons.locate", Material.COMPASS),
                    "<light_purple>Locate", List.of("<gray>Location: <white>{location}"), ph));
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == backButton(size() / 9).slot()) {
                openActive(p);
                return;
            }
            RiftInstance r = plugin.rifts().get(riftId);
            if (r != null && slot == gi("details.slots.rewards", 22)) openRewards(p, r.type().id());
        }
    }

    private final class TypesScreen implements Screen {
        private List<RiftTypeDef> shown = List.of();

        @Override
        public Component title() {
            return GuiManager.this.title("types", "<dark_purple>Rift Types", Map.of());
        }

        @Override
        public int size() {
            return rows("types", 5) * 9;
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            shown = plugin.cfg().rifts.values().stream().filter(RiftTypeDef::enabled).toList();
            List<Integer> slots = slots("types.content-slots", List.of(11, 12, 13, 14, 15, 20, 21, 22, 23, 24));
            for (int i = 0; i < shown.size() && i < slots.size(); i++) {
                RiftTypeDef t = shown.get(i);
                List<String> lore = new ArrayList<>(List.of(
                        "<gray>Rarity: " + t.rarity().colored(t.rarity().label),
                        "<gray>Difficulty: <white>" + t.difficultyLabel(),
                        "<gray>Enemy health/damage: <white>x" + fmt(t.enemyHealthMultiplier()) + " / x" + fmt(t.enemyDamageMultiplier()),
                        "<gray>Challenges: <white>" + (t.mode().name().equals("RANDOM") ? t.pick() + " random" : String.valueOf(t.challengeIds().size())),
                        "<gray>Max players: <white>" + t.maxPlayers()));
                lore.addAll(t.description());
                lore.add("");
                lore.add("<yellow>Click to preview rewards");
                inv.setItem(slots.get(i), icon(t.icon(), t.name(), lore, Map.of()));
            }
            put(inv, backButton(size() / 9));
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == backButton(size() / 9).slot()) {
                openMain(p);
                return;
            }
            int idx = slots("types.content-slots", List.of(11, 12, 13, 14, 15, 20, 21, 22, 23, 24)).indexOf(slot);
            if (idx >= 0 && idx < shown.size()) openRewards(p, shown.get(idx).id());
        }
    }

    private final class RewardsScreen implements Screen {
        private final String typeId;

        RewardsScreen(String typeId) {
            this.typeId = typeId;
        }

        @Override
        public Component title() {
            RiftTypeDef t = plugin.cfg().rifts.get(typeId);
            return GuiManager.this.title("rewards", "<dark_purple>Rewards: {name}", Map.of("name", t == null ? typeId : t.name()));
        }

        @Override
        public int size() {
            return rows("rewards", 6) * 9;
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            RiftTypeDef t = plugin.cfg().rifts.get(typeId);
            put(inv, backButton(size() / 9));
            if (t == null) return;
            RewardSet set = plugin.cfg().rewardSets.get(t.rewardSetId());
            if (set == null) return;
            List<Integer> slots = slots("rewards.content-slots", DEFAULT_CONTENT);
            int[] next = {0};
            add(inv, slots, next, "participation", set.participation());
            add(inv, slots, next, "completion", set.completion());
            add(inv, slots, next, "first-completion", set.firstCompletion());
            add(inv, slots, next, "bonus", set.bonus());
        }

        private void add(Inventory inv, List<Integer> slots, int[] next, String kind, RewardSlot slot) {
            if (slot == null) return;
            RewardTable table = plugin.cfg().tables.get(slot.tableId());
            if (table == null) return;
            String kindLabel = plugin.msg().text("reward.kind." + kind, Map.of());
            for (RewardEntry e : table.entries()) {
                if (next[0] >= slots.size()) return;
                double chance = table.chance(e) * slot.chance() * 100.0;
                List<String> extra = new ArrayList<>();
                extra.add("");
                extra.add("<gray>Reward for: <white>" + kindLabel);
                extra.add("<gray>Chance per roll: <white>" + String.format(Locale.ROOT, "%.1f", chance) + "%");
                extra.add("<gray>Rolls: <white>" + slot.rolls());
                extra.add("<gray>Rarity: <white>" + e.rarity());
                ItemStack stack;
                if (e.item() != null) {
                    stack = plugin.rewards().buildItem(e.item(), e.item().min(), e.collectibleId());
                    ItemMeta meta = stack.getItemMeta();
                    if (meta != null) {
                        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                        extra.add("<gray>Amount: <white>" + (e.item().min() == e.item().max()
                                ? String.valueOf(e.item().min()) : e.item().min() + "-" + e.item().max()));
                        for (String line : extra) lore.add(Text.item(line));
                        meta.lore(lore);
                        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                        stack.setItemMeta(meta);
                    }
                } else {
                    stack = icon(Material.PAPER, e.label(), extra, Map.of());
                }
                inv.setItem(slots.get(next[0]++), stack);
            }
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == backButton(size() / 9).slot()) openTypes(p);
        }
    }

    private final class StatsScreen implements Screen {
        private final Player viewer;

        StatsScreen(Player viewer) {
            this.viewer = viewer;
        }

        @Override
        public Component title() {
            return GuiManager.this.title("stats", "<dark_purple>Your Rift Statistics", Map.of());
        }

        @Override
        public int size() {
            return rows("stats", 3) * 9;
        }

        @Override
        public boolean refreshable() {
            return true;
        }

        @Override
        public void render(Inventory inv) {
            fill(inv);
            put(inv, backButton(size() / 9));
            PlayerStats s = plugin.stats().snapshot(viewer.getUniqueId());
            if (s == null) {
                inv.setItem(13, icon(Material.CLOCK, "<gray>Loading...", List.of(), Map.of()));
                return;
            }
            List<String> completions = new ArrayList<>();
            for (Map.Entry<String, Integer> e : s.completions.entrySet()) {
                RiftTypeDef t = plugin.cfg().rifts.get(e.getKey());
                completions.add("<gray>" + (t == null ? e.getKey() : t.name()) + "<gray>: <white>" + e.getValue());
            }
            if (completions.isEmpty()) completions.add("<gray>None yet");
            List<String> collectibles = new ArrayList<>();
            for (Map.Entry<String, Integer> e : s.collectibles.entrySet()) collectibles.add("<gray>" + e.getKey() + ": <white>" + e.getValue());
            if (collectibles.isEmpty()) collectibles.add("<gray>None yet");

            inv.setItem(10, icon(Material.ENDER_PEARL, "<light_purple>Rifts entered", List.of("<white>" + s.entered), Map.of()));
            inv.setItem(11, icon(Material.EMERALD, "<green>Rifts completed", List.of("<white>" + s.completed), Map.of()));
            inv.setItem(12, icon(Material.REDSTONE, "<red>Rifts failed", List.of("<white>" + s.failed), Map.of()));
            inv.setItem(13, icon(Material.IRON_SWORD, "<gold>Enemies defeated", List.of("<white>" + s.kills, "<gray>Bosses: <white>" + s.bosses), Map.of()));
            inv.setItem(14, icon(Material.AMETHYST_SHARD, "<aqua>Objectives completed", List.of("<white>" + s.objectives), Map.of()));
            inv.setItem(15, icon(Material.CHEST, "<yellow>Rewards received", List.of("<white>" + s.rewards), Map.of()));
            inv.setItem(16, icon(Material.NETHER_STAR, "<gold>Completions by type", completions, Map.of()));
            inv.setItem(22, icon(Material.DIAMOND, "<aqua>Collectibles", collectibles, Map.of()));
        }

        @Override
        public void click(Player p, int slot, ClickType type) {
            if (slot == backButton(size() / 9).slot()) openMain(p);
        }
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
