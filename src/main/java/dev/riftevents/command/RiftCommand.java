package dev.riftevents.command;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.config.ConfigIssues;
import dev.riftevents.core.LeaveReason;
import dev.riftevents.model.Defs.RiftTypeDef;
import dev.riftevents.rift.RiftInstance;
import dev.riftevents.rift.RiftManager;
import dev.riftevents.storage.PlayerStats;
import dev.riftevents.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /rift ... with permission checks and tab completion. */
public final class RiftCommand implements CommandExecutor, TabCompleter {
    private static final String[] COMPASS = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};

    private final RiftEventsPlugin plugin;
    private final Map<UUID, Long> locateCooldown = new HashMap<>();

    public RiftCommand(RiftEventsPlugin plugin) {
        this.plugin = plugin;
    }

    private RiftManager rifts() {
        return plugin.rifts();
    }

    private void msg(CommandSender to, String key, Map<String, String> ph) {
        plugin.msg().send(to, key, ph);
    }

    private void msg(CommandSender to, String key) {
        plugin.msg().send(to, key);
    }

    private boolean perm(CommandSender s, String node) {
        if (s.hasPermission(node) || s.hasPermission("riftevents.admin")) return true;
        msg(s, "general.no-permission");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p && p.hasPermission("riftevents.use")) plugin.gui().openMain(p);
            else help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui", "menu" -> {
                if (!(sender instanceof Player p)) {
                    msg(sender, "general.player-only");
                } else if (perm(sender, "riftevents.use")) {
                    plugin.gui().openMain(p);
                }
            }
            case "start" -> start(sender, args);
            case "force" -> force(sender, args);
            case "stop" -> stop(sender, args);
            case "reload" -> reload(sender);
            case "list" -> list(sender);
            case "status" -> status(sender, args);
            case "locate" -> locate(sender);
            case "leave" -> leave(sender);
            case "admin" -> admin(sender, args);
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender s) {
        for (var line : plugin.msg().lines("help", Map.of())) s.sendMessage(line);
    }

    // ------------------------------------------------------------------ start / force / stop

    private RiftTypeDef typeArg(CommandSender s, String[] args) {
        if (args.length < 2) return null;
        RiftTypeDef t = plugin.cfg().rifts.get(args[1].toLowerCase(Locale.ROOT));
        if (t == null) msg(s, "rift.unknown-type", Text.ph("type", args[1]));
        return t;
    }

    private void start(CommandSender s, String[] args) {
        if (!perm(s, "riftevents.admin.start")) return;
        RiftTypeDef t = typeArg(s, args);
        if (args.length > 1 && t == null) return;
        rifts().spawn(t, null, false, res -> reportSpawn(s, res));
    }

    private void force(CommandSender s, String[] args) {
        if (!perm(s, "riftevents.admin.force")) return;
        RiftTypeDef t = typeArg(s, args);
        if (args.length > 1 && t == null) return;
        Location at = s instanceof Player p ? p.getLocation() : null;
        rifts().spawn(t, at, true, res -> reportSpawn(s, res));
    }

    private void reportSpawn(CommandSender s, RiftManager.SpawnResult res) {
        if (res.ok()) {
            RiftInstance r = res.rift();
            msg(s, "rift.started", r.placeholders());
        } else {
            msg(s, res.messageKey());
        }
    }

    private void stop(CommandSender s, String[] args) {
        if (!perm(s, "riftevents.admin.stop")) return;
        if (args.length > 1 && args[1].equalsIgnoreCase("all")) {
            int n = 0;
            for (RiftInstance r : rifts().all()) if (r.cancel("admin")) n++;
            if (n == 0) msg(s, "rift.stop-none");
            else msg(s, "rift.stopped-all", Text.ph("count", String.valueOf(n)));
            return;
        }
        RiftInstance r = args.length > 1 ? rifts().get(args[1]) : contextRift(s);
        if (r == null) {
            if (args.length > 1) msg(s, "rift.not-found", Text.ph("id", args[1]));
            else msg(s, "rift.stop-none");
            return;
        }
        if (r.cancel("admin")) msg(s, "rift.stopped", r.placeholders());
        else msg(s, "rift.stop-none");
    }

    /** The rift the player is in, else the nearest one in their world. */
    private RiftInstance contextRift(CommandSender s) {
        if (!(s instanceof Player p)) return null;
        RiftInstance r = rifts().instanceOf(p.getUniqueId());
        return r != null ? r : rifts().nearest(p.getLocation());
    }

    private void reload(CommandSender s) {
        if (!perm(s, "riftevents.admin.reload")) return;
        ConfigIssues issues = plugin.reload();
        if (issues.hasErrors()) {
            msg(s, "general.reload-failed", Text.ph("count", String.valueOf(issues.errors().size())));
            int shown = 0;
            for (String err : issues.errors()) {
                if (shown++ >= 6) break;
                s.sendMessage(Text.mm("<red>- " + err.replace("<", "\\<")));
            }
        } else {
            msg(s, "general.reloaded", Text.ph("warnings", String.valueOf(issues.warnings().size())));
        }
    }

    // ------------------------------------------------------------------ list / status / locate / leave

    private void list(CommandSender s) {
        if (!perm(s, "riftevents.use")) return;
        List<RiftInstance> all = rifts().all();
        if (all.isEmpty()) {
            msg(s, "list.empty", Text.ph("next", Text.time(rifts().secondsUntilNextSpawn())));
            return;
        }
        msg(s, "list.header", Text.ph("count", String.valueOf(all.size())));
        for (RiftInstance r : all) msg(s, "list.entry", r.placeholders());
    }

    private void status(CommandSender s, String[] args) {
        if (!perm(s, "riftevents.use")) return;
        RiftInstance r = args.length > 1 ? rifts().get(args[1]) : contextRift(s);
        if (r == null) {
            if (args.length > 1) {
                msg(s, "rift.not-found", Text.ph("id", args[1]));
            } else {
                msg(s, "status.none", Text.ph("count", String.valueOf(rifts().all().size()),
                        "next", Text.time(rifts().secondsUntilNextSpawn()), "paused", String.valueOf(rifts().isPaused())));
            }
            return;
        }
        Map<String, String> ph = r.placeholders();
        var c = r.session().currentChallenge();
        ph.put("challenge", c == null ? "-" : c.def().name());
        ph.put("progress", c == null ? "-" : plugin.msg().text(c.statusKey(), c.statusPlaceholders()));
        ph.put("step", String.valueOf(Math.min(r.session().challengeIndex() + 1, r.session().challenges().size())));
        ph.put("steps", String.valueOf(r.session().challenges().size()));
        ph.put("enemies", String.valueOf(r.enemyCount()));
        long left = r.session().timeLeftSeconds();
        ph.put("timeleft", left < 0 ? "-" : Text.time(left));
        for (var line : plugin.msg().lines("status.rift", ph)) s.sendMessage(line);
    }

    private void locate(CommandSender s) {
        if (!(s instanceof Player p)) {
            msg(s, "general.player-only");
            return;
        }
        if (!perm(s, "riftevents.locate")) return;
        var cfg = plugin.cfg().settings;
        if (!cfg.locateEnabled && !p.hasPermission("riftevents.admin")) {
            msg(s, "locate.disabled");
            return;
        }
        long now = System.currentTimeMillis();
        Long last = locateCooldown.get(p.getUniqueId());
        if (last != null && now - last < cfg.locateCooldownSec * 1000L && !p.hasPermission("riftevents.admin")) {
            long wait = (cfg.locateCooldownSec * 1000L - (now - last) + 999) / 1000;
            msg(s, "locate.cooldown", Text.ph("time", String.valueOf(wait)));
            return;
        }
        locateCooldown.put(p.getUniqueId(), now);
        RiftInstance r = rifts().nearest(p.getLocation());
        if (r == null) {
            msg(s, "locate.none");
            return;
        }
        Location t = r.portal();
        double dx = t.getX() - p.getLocation().getX();
        double dz = t.getZ() - p.getLocation().getZ();
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0) deg += 360;
        String dir = COMPASS[(int) Math.round(deg / 45.0) % 8];
        double dist = Math.sqrt(dx * dx + dz * dz);
        Map<String, String> ph = r.placeholders();
        ph.put("direction", dir);
        ph.put("x", String.valueOf(t.getBlockX()));
        ph.put("y", String.valueOf(t.getBlockY()));
        ph.put("z", String.valueOf(t.getBlockZ()));
        ph.put("distance", String.valueOf(Math.round(dist)));
        ph.put("approx", String.valueOf(Math.round(dist / 50.0) * 50));
        msg(s, "locate.result." + cfg.locateMode.toLowerCase(Locale.ROOT), ph);
    }

    private void leave(CommandSender s) {
        if (!(s instanceof Player p)) {
            msg(s, "general.player-only");
            return;
        }
        RiftInstance r = rifts().instanceOf(p.getUniqueId());
        if (r == null) {
            msg(s, "leave.not-in-rift");
            return;
        }
        r.eject(p, LeaveReason.LEFT, true);
        msg(s, "leave.left", r.placeholders());
    }

    // ------------------------------------------------------------------ admin

    private void admin(CommandSender s, String[] args) {
        if (!s.hasPermission("riftevents.admin")) {
            msg(s, "general.no-permission");
            return;
        }
        if (args.length < 2) {
            msg(s, "admin.usage");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "complete" -> {
                RiftInstance r = args.length > 2 ? rifts().get(args[2]) : contextRift(s);
                if (r == null) msg(s, "rift.not-found", Text.ph("id", args.length > 2 ? args[2] : "?"));
                else if (r.forceComplete()) msg(s, "admin.completed", r.placeholders());
                else msg(s, "admin.cannot-complete", r.placeholders());
            }
            case "tp" -> {
                if (!(s instanceof Player p)) {
                    msg(s, "general.player-only");
                    return;
                }
                RiftInstance r = args.length > 2 ? rifts().get(args[2]) : null;
                if (r == null) {
                    msg(s, "rift.not-found", Text.ph("id", args.length > 2 ? args[2] : "?"));
                    return;
                }
                p.teleport(r.portal().add(3, 0, 0));
                msg(s, "admin.teleported", r.placeholders());
            }
            case "kick" -> {
                Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : null;
                RiftInstance r = target == null ? null : rifts().instanceOf(target.getUniqueId());
                if (r == null) {
                    msg(s, "admin.not-in-rift", Text.ph("player", args.length > 2 ? args[2] : "?"));
                    return;
                }
                r.eject(target, LeaveReason.KICKED, true);
                msg(s, "admin.kicked", Text.ph("player", target.getName()));
            }
            case "pause" -> {
                rifts().setPaused(true);
                msg(s, "admin.paused");
            }
            case "resume" -> {
                rifts().setPaused(false);
                msg(s, "admin.resumed");
            }
            case "stats" -> {
                Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : (s instanceof Player p ? p : null);
                if (target == null) {
                    msg(s, "admin.not-in-rift", Text.ph("player", args.length > 2 ? args[2] : "?"));
                    return;
                }
                PlayerStats st = plugin.stats().snapshot(target.getUniqueId());
                if (st == null) {
                    msg(s, "admin.stats-loading");
                    return;
                }
                msg(s, "admin.stats", Text.ph("player", target.getName(), "entered", String.valueOf(st.entered),
                        "completed", String.valueOf(st.completed), "failed", String.valueOf(st.failed),
                        "kills", String.valueOf(st.kills), "bosses", String.valueOf(st.bosses),
                        "objectives", String.valueOf(st.objectives), "rewards", String.valueOf(st.rewards)));
            }
            default -> msg(s, "admin.usage");
        }
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            addIf(out, args[0], "gui", "list", "status", "locate", "leave");
            if (can(s, "riftevents.admin.start")) addIf(out, args[0], "start");
            if (can(s, "riftevents.admin.force")) addIf(out, args[0], "force");
            if (can(s, "riftevents.admin.stop")) addIf(out, args[0], "stop");
            if (can(s, "riftevents.admin.reload")) addIf(out, args[0], "reload");
            if (can(s, "riftevents.admin")) addIf(out, args[0], "admin");
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            switch (sub) {
                case "start", "force" -> {
                    if (can(s, "riftevents.admin." + sub)) addIf(out, args[1], plugin.cfg().rifts.keySet().toArray(new String[0]));
                }
                case "stop" -> {
                    if (can(s, "riftevents.admin.stop")) {
                        addIf(out, args[1], "all");
                        addIf(out, args[1], ids());
                    }
                }
                case "status" -> addIf(out, args[1], ids());
                case "admin" -> {
                    if (can(s, "riftevents.admin")) addIf(out, args[1], "complete", "tp", "kick", "pause", "resume", "stats");
                }
                default -> {
                }
            }
        } else if (args.length == 3 && sub.equals("admin") && can(s, "riftevents.admin")) {
            switch (args[1].toLowerCase(Locale.ROOT)) {
                case "complete", "tp" -> addIf(out, args[2], ids());
                case "kick", "stats" -> {
                    List<String> names = new ArrayList<>();
                    for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
                    addIf(out, args[2], names.toArray(new String[0]));
                }
                default -> {
                }
            }
        }
        return out;
    }

    private String[] ids() {
        List<String> ids = new ArrayList<>();
        for (RiftInstance r : rifts().all()) ids.add(r.id());
        return ids.toArray(new String[0]);
    }

    private static boolean can(CommandSender s, String node) {
        return s.hasPermission(node) || s.hasPermission("riftevents.admin");
    }

    private static void addIf(List<String> out, String typed, String... options) {
        String t = typed.toLowerCase(Locale.ROOT);
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(t)) out.add(o);
    }
}
