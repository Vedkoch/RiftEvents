package dev.riftevents.rift;

import dev.riftevents.RiftEventsPlugin;
import dev.riftevents.arena.ArenaInstance;
import dev.riftevents.arena.BlockTracker;
import dev.riftevents.challenge.Challenge;
import dev.riftevents.challenge.ChallengeContext;
import dev.riftevents.challenge.ChallengeFactory;
import dev.riftevents.challenge.ObjectiveKind;
import dev.riftevents.config.Messages;
import dev.riftevents.config.RiftConfig;
import dev.riftevents.config.Settings;
import dev.riftevents.core.JoinResult;
import dev.riftevents.core.LeaveReason;
import dev.riftevents.core.RiftSession;
import dev.riftevents.core.RiftState;
import dev.riftevents.core.SessionListener;
import dev.riftevents.enemy.AbilityRunner;
import dev.riftevents.enemy.TrackedEnemy;
import dev.riftevents.model.Defs.ArenaTemplate;
import dev.riftevents.model.Defs.ChallengeDef;
import dev.riftevents.model.Defs.ChallengeMode;
import dev.riftevents.model.Defs.ChallengeType;
import dev.riftevents.model.Defs.EffectDef;
import dev.riftevents.model.Defs.EnemyDef;
import dev.riftevents.model.Defs.ParticleDef;
import dev.riftevents.model.Defs.SoundDef;
import dev.riftevents.model.Defs.WeatherSetting;
import dev.riftevents.model.Defs.RiftTypeDef;
import dev.riftevents.util.SafeLocation;
import dev.riftevents.util.Text;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.SoundCategory;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * A live rift: portal, arena, enemies, bars and the bridge between the pure {@link RiftSession} and the world.
 * Everything runs on the main thread, driven by the manager's single repeating task.
 */
public final class RiftInstance implements SessionListener, ChallengeContext {
    private final RiftEventsPlugin plugin;
    private final RiftManager manager;
    private final RiftConfig cfg;
    private final String id;
    private final RiftTypeDef type;
    private final Location portal;
    private final double portalYaw;
    private final RiftSession session;
    private final Random rnd = new Random();
    private final NamespacedKey collectKey;

    private ArenaInstance arena;
    private boolean arenaReady;
    private final Map<UUID, TrackedEnemy> enemies = new LinkedHashMap<>();
    private final Map<UUID, ReturnData> returns = new HashMap<>();
    private final Set<UUID> pendingTeleports = new LinkedHashSet<>();
    private final Map<UUID, Integer> deaths = new HashMap<>();
    private final Map<UUID, Long> msgCooldown = new HashMap<>();

    private final BossBar portalBar;
    private final BossBar challengeBar;
    private final Set<UUID> portalViewers = new HashSet<>();
    private final Set<UUID> challengeViewers = new HashSet<>();
    private TextDisplay hologram;

    private ObjectiveKind objectiveKind;
    private final List<Location> objectiveLocs = new ArrayList<>();
    private final Map<Long, Integer> objectiveByBlock = new HashMap<>();
    private final Set<Integer> doneObjectives = new HashSet<>();
    private final Map<UUID, Integer> collectibleItems = new HashMap<>();
    private final List<Item> itemEntities = new ArrayList<>();

    private ArenaInstance.ParkourCourse course;
    private final Map<UUID, Integer> parkourProgress = new HashMap<>();

    private Location defendLoc;
    private TextDisplay defendHolo;

    private long ticks;
    private int closeCountdown = -1;
    private boolean closed;
    private int lastCountdownMark = Integer.MAX_VALUE;
    private final long createdAtMillis = System.currentTimeMillis();

    public RiftInstance(RiftEventsPlugin plugin, RiftManager manager, RiftConfig cfg, String id, RiftTypeDef type,
                        Location portal) {
        this.plugin = plugin;
        this.manager = manager;
        this.cfg = cfg;
        this.id = id;
        this.type = type;
        this.portal = portal.clone();
        this.portalYaw = rnd.nextDouble() * Math.PI;
        this.collectKey = new NamespacedKey(plugin, "collect");
        Settings s = cfg.settings;
        RiftSession.Settings ss = new RiftSession.Settings(type.portalSeconds() * 20, type.startDelaySeconds() * 20,
                type.joinWindowSeconds() * 20, type.timeLimitSeconds() * 20, type.maxPlayers(), s.emptyGraceSec * 20);
        this.session = new RiftSession(id, type.id(), buildChallenges(), ss, this, this);
        this.portalBar = BossBar.bossBar(Component.empty(), 1f, type.barColor(), BossBar.Overlay.PROGRESS);
        this.challengeBar = BossBar.bossBar(Component.empty(), 1f, type.barColor(), BossBar.Overlay.NOTCHED_10);
    }

    private List<Challenge> buildChallenges() {
        List<String> ids = new ArrayList<>(type.challengeIds());
        if (type.mode() == ChallengeMode.RANDOM) {
            Collections.shuffle(ids, rnd);
            ids = new ArrayList<>(ids.subList(0, Math.min(type.pick(), ids.size())));
        }
        List<Challenge> out = new ArrayList<>();
        for (String cid : ids) out.add(ChallengeFactory.create(cfg.challenges.get(cid)));
        return out;
    }

    // ------------------------------------------------------------------ accessors

    public String id() {
        return id;
    }

    public RiftTypeDef type() {
        return type;
    }

    public Location portal() {
        return portal.clone();
    }

    public RiftSession session() {
        return session;
    }

    public ArenaInstance arena() {
        return arena;
    }

    public boolean isClosed() {
        return closed;
    }

    public int enemyCount() {
        return enemies.size();
    }

    public long ageSeconds() {
        return (System.currentTimeMillis() - createdAtMillis) / 1000;
    }

    public long joinRemainingSeconds() {
        return (session.joinRemainingTicks() + 19) / 20;
    }

    public boolean isParticipant(UUID u) {
        return session.isParticipant(u);
    }

    public boolean isArenaPlayer(Player p) {
        return arena != null && session.isParticipant(p.getUniqueId()) && p.getWorld() == arena.world();
    }

    private Messages msg() {
        return plugin.msg();
    }

    private Map<String, String> ph(String... extra) {
        Map<String, String> m = Text.ph("name", type.name(), "id", id,
                "rarity", type.rarity().colored(type.rarity().label), "difficulty", type.difficultyLabel(),
                "players", String.valueOf(session.participants().size()),
                "max", String.valueOf(type.maxPlayers()), "location", locationText(),
                "time", Text.time(joinRemainingSeconds()));
        for (int i = 0; i + 1 < extra.length; i += 2) m.put(extra[i], extra[i + 1]);
        return m;
    }

    /** Placeholders describing this rift, for GUIs and commands. */
    public Map<String, String> placeholders() {
        Map<String, String> m = ph();
        m.put("state", msg().text("state.name." + session.state().name().toLowerCase(), Map.of()));
        return m;
    }

    public String locationText() {
        String world = portal.getWorld() == null ? "?" : portal.getWorld().getName();
        return switch (cfg.settings.revealMode) {
            case "EXACT" -> world + " " + portal.getBlockX() + ", " + portal.getBlockY() + ", " + portal.getBlockZ();
            case "REGION" -> world + " ~" + Math.round(portal.getX() / 100.0) * 100 + ", ~" + Math.round(portal.getZ() / 100.0) * 100;
            default -> "???";
        };
    }

    private List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (UUID u : session.participants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------------ lifecycle

    public void open() {
        spawnHologram();
        announceSpawn();
        updateBars();
    }

    /** Called by the manager every performance.tick-interval ticks. */
    public void tick(int dt) {
        ticks += dt;
        if (closed) return;
        if (session.state().isTerminal()) {
            closeCountdown -= dt;
            if (closeCountdown <= 0) closeNow(false);
            return;
        }
        checkStrays();
        session.tick(dt);
        if (closed || session.state().isTerminal()) return;

        drawPortal();
        checkPortalEntries();
        checkCountdown();
        updateBars();
        if (ticks % 20 < dt) updateHologram();

        if (arena != null && arenaReady) {
            ambience(dt);
            if (ticks % 40 < dt) applyEffects();
            sweepEnemies();
            if (ticks % cfg.settings.abilityInterval < dt) {
                AbilityRunner.run(new ArrayList<>(enemies.values()), online(), ticks, this::summonMinion);
            }
            if (ticks % cfg.settings.retargetInterval < dt) retarget();
            tickParkour();
            tickActionBar();
        }
    }

    private void summonMinion(String enemyId) {
        spawnEnemy(enemyId, false);
    }

    private void checkStrays() {
        if (arena == null || !arenaReady) return;
        for (UUID u : session.participants()) {
            if (pendingTeleports.contains(u)) continue;
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            if (p.getWorld() != arena.world()) {
                eject(p, LeaveReason.LEFT, false);
                msg().send(p, "leave.left", ph());
            }
        }
    }

    // ------------------------------------------------------------------ entering / leaving

    private void checkPortalEntries() {
        World w = portal.getWorld();
        if (w == null) return;
        double r = cfg.settings.portalRadius;
        for (Player p : w.getPlayers()) {
            if (Math.abs(p.getLocation().getY() - portal.getY()) > 3.5) continue;
            if (p.getLocation().distanceSquared(portal) > r * r) continue;
            tryEnter(p);
        }
    }

    public void tryEnter(Player p) {
        UUID u = p.getUniqueId();
        if (session.isParticipant(u) || closed) return;
        if (manager.instanceOf(u) != null) {
            cooldownMsg(p, "enter.in-rift");
            return;
        }
        if (!p.hasPermission("riftevents.enter")) {
            cooldownMsg(p, "enter.no-permission");
            return;
        }
        if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return;
        if (session.state().isTerminal()) return;
        if (arena == null) {
            arena = plugin.arenas().allocate(cfg.arenas.get(type.arenaId()));
            if (arena == null) {
                cooldownMsg(p, "enter.arena-unavailable");
                return;
            }
            arena.build(this::onArenaReady);
        }
        JoinResult r = session.join(u);
        switch (r) {
            case FULL -> {
                cooldownMsg(p, "enter.full");
                return;
            }
            case CLOSED -> {
                cooldownMsg(p, "enter.closed");
                return;
            }
            case ALREADY -> {
                return;
            }
            default -> {
            }
        }
        manager.bind(u, this);
        plugin.stats().load(u, p.getName());
        plugin.stats().edit(u, p.getName(), s -> s.entered++);
        if (arenaReady) {
            teleportIn(p);
        } else {
            pendingTeleports.add(u);
            msg().send(p, "enter.preparing", ph());
        }
    }

    private void cooldownMsg(Player p, String key) {
        long now = System.currentTimeMillis();
        Long last = msgCooldown.get(p.getUniqueId());
        if (last != null && now - last < 5000) return;
        msgCooldown.put(p.getUniqueId(), now);
        msg().send(p, key, ph());
    }

    private void onArenaReady() {
        arenaReady = true;
        for (UUID u : new ArrayList<>(pendingTeleports)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && session.isParticipant(u)) teleportIn(p);
        }
        pendingTeleports.clear();
    }

    private void teleportIn(Player p) {
        UUID u = p.getUniqueId();
        ReturnData rd = new ReturnData(p.getLocation().clone(), p.getGameMode());
        returns.put(u, rd);
        rd.store(plugin.returnKey(), p);
        p.eject();
        p.leaveVehicle();
        if (!p.teleport(arena.spawn())) {
            session.leave(u, LeaveReason.LEFT);
            manager.unbind(u);
            returns.remove(u);
            ReturnData.clear(plugin.returnKey(), p);
            msg().send(p, "enter.teleport-failed", ph());
            return;
        }
        if (cfg.settings.forceSurvival && !p.hasPermission("riftevents.bypass") && p.getGameMode() != GameMode.SURVIVAL) {
            p.setGameMode(GameMode.SURVIVAL);
        }
        p.setFallDistance(0f);
        p.setFireTicks(0);
        applyAtmosphere(p);
        challengeViewers.add(u);
        p.showBossBar(challengeBar);
        p.hideBossBar(portalBar);
        portalViewers.remove(u);
        msg().send(p, "enter.success", ph());
        p.playSound(p.getLocation(), "block.portal.travel", SoundCategory.MASTER, 0.5f, 1.2f);
    }

    /** Removes a player from the rift, restoring their previous state. */
    public void eject(Player p, LeaveReason reason, boolean teleport) {
        UUID u = p.getUniqueId();
        session.leave(u, reason);
        pendingTeleports.remove(u);
        parkourProgress.remove(u);
        manager.unbind(u);
        if (challengeViewers.remove(u)) p.hideBossBar(challengeBar);
        clearAtmosphere(p);
        removeEffects(p);
        ReturnData rd = returns.remove(u);
        if (rd == null) rd = ReturnData.load(plugin.returnKey(), p);
        if (teleport) {
            Location dest = rd != null ? rd.location() : portal;
            p.eject();
            p.teleport(SafeLocation.safe(dest));
        }
        if (rd != null && cfg.settings.forceSurvival && !p.hasPermission("riftevents.bypass")) p.setGameMode(rd.mode());
        ReturnData.clear(plugin.returnKey(), p);
        p.setFallDistance(0f);
    }

    public void onQuit(Player p) {
        eject(p, LeaveReason.DISCONNECT, true);
    }

    public void onPlayerDeath(Player p, PlayerDeathEvent e) {
        if (cfg.settings.keepInventory) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);
        }
        deaths.merge(p.getUniqueId(), 1, Integer::sum);
    }

    public void onPlayerRespawn(Player p, PlayerRespawnEvent e) {
        UUID u = p.getUniqueId();
        int lives = cfg.settings.lives;
        int died = deaths.getOrDefault(u, 0);
        if (lives > 0 && died >= lives && arena != null) {
            ReturnData rd = returns.get(u);
            Location dest = rd != null ? rd.location() : portal;
            e.setRespawnLocation(SafeLocation.safe(dest));
            msg().send(p, "death.eliminated", ph());
            Bukkit.getScheduler().runTask(plugin, () -> eject(p, LeaveReason.ELIMINATED, false));
        } else if (arena != null) {
            e.setRespawnLocation(arena.spawn());
            if (lives > 0) msg().send(p, "death.respawn", ph("lives", String.valueOf(Math.max(0, lives - died))));
            Bukkit.getScheduler().runTask(plugin, () -> p.setFallDistance(0f));
        }
    }

    // ------------------------------------------------------------------ atmosphere

    private ArenaTemplate template() {
        return arena != null ? arena.template() : cfg.arenas.get(type.arenaId());
    }

    private void applyAtmosphere(Player p) {
        ArenaTemplate t = template();
        p.setPlayerTime(t.time(), false);
        p.setPlayerWeather(t.weather() == WeatherSetting.RAIN ? WeatherType.DOWNFALL : WeatherType.CLEAR);
    }

    private void clearAtmosphere(Player p) {
        p.resetPlayerTime();
        p.resetPlayerWeather();
    }

    private static PotionEffectType effectType(String key) {
        return Registry.EFFECT.get(NamespacedKey.minecraft(key));
    }

    private List<EffectDef> allEffects() {
        List<EffectDef> out = new ArrayList<>(type.effects());
        out.addAll(template().effects());
        return out;
    }

    private void applyEffects() {
        List<EffectDef> effects = allEffects();
        if (effects.isEmpty()) return;
        for (Player p : online()) {
            if (p.getWorld() != arena.world()) continue;
            for (EffectDef e : effects) {
                PotionEffectType t = effectType(e.key());
                if (t != null) p.addPotionEffect(new PotionEffect(t, 100, e.amplifier(), true, false, true));
            }
        }
    }

    private void removeEffects(Player p) {
        for (EffectDef e : allEffects()) {
            PotionEffectType t = effectType(e.key());
            if (t != null) p.removePotionEffect(t);
        }
    }

    private void ambience(int dt) {
        ArenaTemplate t = template();
        for (ParticleDef d : t.particles()) {
            if (ticks % d.intervalTicks() >= dt) continue;
            for (Player p : online()) {
                if (p.getWorld() != arena.world()) continue;
                Location l = p.getLocation().add((rnd.nextDouble() - 0.5) * 2 * d.offsetX(),
                        rnd.nextDouble() * d.offsetY(), (rnd.nextDouble() - 0.5) * 2 * d.offsetZ());
                p.spawnParticle(d.particle(), l, d.count(), 0.3, 0.3, 0.3, d.speed());
            }
        }
        for (SoundDef s : t.sounds()) {
            if (ticks % s.intervalTicks() >= dt) continue;
            for (Player p : online()) p.playSound(p.getLocation(), s.key(), SoundCategory.AMBIENT, s.volume(), s.pitch());
        }
    }

    // ------------------------------------------------------------------ portal visuals, bars, hologram

    private void drawPortal() {
        World w = portal.getWorld();
        if (w == null) return;
        boolean near = false;
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(portal) < 48 * 48) {
                near = true;
                break;
            }
        }
        if (near) {
            double rx = Math.cos(portalYaw);
            double rz = Math.sin(portalYaw);
            Location center = portal.clone().add(0, 1.7, 0);
            for (int i = 0; i < 28; i++) {
                double a = Math.PI * 2 * i / 28;
                double h = Math.cos(a) * 1.1;
                double v = Math.sin(a) * 1.6;
                w.spawnParticle(type.portalParticle(), center.getX() + rx * h, center.getY() + v, center.getZ() + rz * h, 1, 0, 0, 0, 0.0);
            }
            w.spawnParticle(Particle.END_ROD, center, 3, 0.5, 0.8, 0.5, 0.01);
        }
        if (cfg.settings.beamEnabled && ticks % 40 < cfg.settings.tickInterval) {
            for (int i = 0; i < 40; i += 2) {
                w.spawnParticle(Particle.END_ROD, portal.clone().add(0, 3 + i, 0), 1, 0, 0, 0, 0.0, null, true);
            }
        }
    }

    private void spawnHologram() {
        World w = portal.getWorld();
        if (w == null) return;
        hologram = w.spawn(portal.clone().add(0, 3.6, 0), TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.setSeeThrough(false);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.text(Component.empty());
        });
        updateHologram();
    }

    private void updateHologram() {
        World w = portal.getWorld();
        if (w == null) return;
        if (hologram == null || !hologram.isValid()) {
            boolean near = false;
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(portal) < 64 * 64) {
                    near = true;
                    break;
                }
            }
            if (!near || !w.isChunkLoaded(portal.getBlockX() >> 4, portal.getBlockZ() >> 4)) return;
            hologram = w.spawn(portal.clone().add(0, 3.6, 0), TextDisplay.class, td -> {
                td.setBillboard(Display.Billboard.CENTER);
                td.setPersistent(false);
                td.setAlignment(TextDisplay.TextAlignment.CENTER);
            });
        }
        String key = joinRemainingSeconds() > 0 ? "hologram.open" : "hologram.closed";
        hologram.text(msg().component(key, ph()));
    }

    private void removeHologram() {
        if (hologram != null) {
            hologram.remove();
            hologram = null;
        }
    }

    private void updateBars() {
        long remain = session.joinRemainingTicks();
        boolean showPortal = !session.state().isTerminal() && remain > 0;
        Set<UUID> want = new HashSet<>();
        if (showPortal && cfg.settings.barMode != Settings.BarMode.NONE) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (session.isParticipant(p.getUniqueId())) continue;
                if (cfg.settings.barMode == Settings.BarMode.NEARBY) {
                    if (p.getWorld() != portal.getWorld()
                            || p.getLocation().distanceSquared(portal) > cfg.settings.barNearbyRadius * cfg.settings.barNearbyRadius) continue;
                }
                want.add(p.getUniqueId());
            }
        }
        for (UUID u : new ArrayList<>(portalViewers)) {
            if (!want.contains(u)) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.hideBossBar(portalBar);
                portalViewers.remove(u);
            }
        }
        for (UUID u : want) {
            if (portalViewers.add(u)) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) p.showBossBar(portalBar);
            }
        }
        if (showPortal) {
            portalBar.name(msg().component("bar.portal", ph()));
            double total = Math.max(20, type.portalSeconds() * 20.0);
            portalBar.progress((float) Math.max(0, Math.min(1, remain / total)));
        }

        Challenge c = session.currentChallenge();
        if (session.state() == RiftState.ACTIVE && c != null) {
            Map<String, String> status = new HashMap<>(c.statusPlaceholders());
            challengeBar.name(msg().component("bar.challenge", ph("challenge", c.def().name(),
                    "status", msg().text(c.statusKey(), status))));
            challengeBar.progress((float) Math.max(0, Math.min(1, c.progress())));
        } else if (session.state() == RiftState.STARTING) {
            challengeBar.name(msg().component("bar.starting", ph()));
            challengeBar.progress(1f);
        }
    }

    private void checkCountdown() {
        if (!cfg.settings.announceGlobal) return;
        long sec = joinRemainingSeconds();
        for (int mark : cfg.settings.countdownMarks) {
            if (sec <= mark && mark < lastCountdownMark) {
                lastCountdownMark = mark;
                if (sec > 0 && session.state() == RiftState.OPEN) {
                    Bukkit.broadcast(msg().prefixed("announce.countdown", ph("time", Text.time(mark))));
                }
                break;
            }
        }
    }

    private void tickActionBar() {
        Challenge c = session.currentChallenge();
        if (c == null) return;
        String status = msg().text(c.statusKey(), c.statusPlaceholders());
        long left = session.timeLeftSeconds();
        String time = left < 0 ? "\u221e" : Text.time(left);
        int lives = cfg.settings.lives;
        boolean hints = c.def().type() == ChallengeType.FIND && objectiveKind == ObjectiveKind.FIND;
        for (Player p : online()) {
            if (p.getWorld() != arena.world()) continue;
            String livesText = lives > 0 ? String.valueOf(Math.max(0, lives - deaths.getOrDefault(p.getUniqueId(), 0))) : "\u221e";
            if (hints) {
                p.sendActionBar(msg().component("challenge.hint." + hintLevel(p), ph("time", time, "lives", livesText)));
            } else {
                p.sendActionBar(msg().component("actionbar.running", ph("challenge", c.def().name(), "status", status,
                        "time", time, "lives", livesText)));
            }
        }
    }

    private String hintLevel(Player p) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < objectiveLocs.size(); i++) {
            if (doneObjectives.contains(i)) continue;
            Location l = objectiveLocs.get(i);
            if (l.getWorld() != p.getWorld()) continue;
            best = Math.min(best, l.distance(p.getLocation()));
        }
        if (best < 8) return "hot";
        if (best < 20) return "warm";
        return "cold";
    }

    // ------------------------------------------------------------------ announcements / end

    private void announceSpawn() {
        if (cfg.settings.announceGlobal) {
            Bukkit.broadcast(msg().prefixed("announce.spawn", ph()));
            boolean title = type.rarity().ordinal() >= cfg.settings.titleMinRarity.ordinal();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (title) {
                    p.showTitle(Title.title(msg().component("title.spawn.title", ph()), msg().component("title.spawn.subtitle", ph()),
                            Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(800))));
                }
                p.playSound(p.getLocation(), cfg.settings.announceSound, SoundCategory.MASTER, 0.7f, 1f);
            }
        }
    }

    @Override
    public void onStateChanged(RiftSession s, RiftState from, RiftState to) {
        switch (to) {
            case STARTING -> message("state.starting", ph("time", Text.time(type.startDelaySeconds())));
            case ACTIVE -> message("state.active", ph());
            case COMPLETED, FAILED, EXPIRED, CANCELLED -> handleEnd(to);
            default -> {
            }
        }
    }

    @Override
    public void onChallengeStarted(RiftSession s, int index, Challenge c) {
        Map<String, String> p = ph("challenge", c.def().name(), "description", c.def().description(),
                "index", String.valueOf(index + 1), "total", String.valueOf(s.challenges().size()));
        for (Player pl : online()) {
            pl.showTitle(Title.title(msg().component("title.challenge.title", p), msg().component("title.challenge.subtitle", p),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
        }
        message("challenge.start", p);
    }

    @Override
    public void onChallengeCompleted(RiftSession s, int index, Challenge c) {
        message("challenge.complete", ph("challenge", c.def().name()));
        for (Player p : online()) p.playSound(p.getLocation(), "entity.player.levelup", SoundCategory.MASTER, 0.7f, 1f);
    }

    private void handleEnd(RiftState to) {
        clearEnemies();
        clearObjectives();
        removeDefendObjective();
        removeHologram();
        for (UUID u : new ArrayList<>(portalViewers)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(portalBar);
        }
        portalViewers.clear();

        boolean completed = to == RiftState.COMPLETED;
        List<Player> present = online();
        List<Player> joined = new ArrayList<>();
        for (UUID u : session.everJoined()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) joined.add(p);
        }
        if (to == RiftState.COMPLETED || to == RiftState.FAILED) {
            plugin.rewards().onRiftEnd(cfg, id, type, completed, present, joined);
        }
        long seconds = session.activeTicks() / 20;
        for (UUID u : session.everJoined()) {
            var c = session.contribution(u);
            String name = nameOf(u);
            plugin.stats().edit(u, name, s -> {
                s.kills += c.kills;
                s.bosses += c.bossKills;
                s.objectives += c.objectives;
                s.playSeconds += seconds;
            });
        }
        switch (to) {
            case COMPLETED -> {
                StringBuilder names = new StringBuilder();
                for (Player p : present) {
                    if (names.length() > 0) names.append(", ");
                    names.append(p.getName());
                }
                if (cfg.settings.announceGlobal) {
                    Bukkit.broadcast(msg().prefixed("announce.completed", ph("names", names.toString())));
                } else {
                    message("announce.completed", ph("names", names.toString()));
                }
                for (Player p : present) {
                    p.showTitle(Title.title(msg().component("title.completed.title", ph()), msg().component("title.completed.subtitle", ph()),
                            Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofSeconds(1))));
                    p.playSound(p.getLocation(), "ui.toast.challenge_complete", SoundCategory.MASTER, 1f, 1f);
                    p.spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0, 1, 0), 60, 0.6, 0.8, 0.6, 0.3);
                }
                closeCountdown = cfg.settings.closeDelaySec * 20;
            }
            case FAILED -> {
                message("announce.failed", ph("reason", msg().text("end-reason." + session.endReason(), Map.of())));
                closeCountdown = cfg.settings.failCloseDelaySec * 20;
            }
            case EXPIRED -> {
                if (session.everJoined().isEmpty() && cfg.settings.announceGlobal) {
                    Bukkit.broadcast(msg().prefixed("announce.expired", ph()));
                }
                closeCountdown = 0;
            }
            case CANCELLED -> {
                if (cfg.settings.announceGlobal) Bukkit.broadcast(msg().prefixed("announce.cancelled", ph()));
                closeCountdown = 0;
            }
            default -> closeCountdown = 0;
        }
        if (closeCountdown > 0) message("state.closing", ph("time", Text.time(closeCountdown / 20)));
    }

    private String nameOf(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) return p.getName();
        String n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "unknown" : n;
    }

    /** Ends the rift now (everyone is ejected, arena cleaned). */
    public void closeNow(boolean sync) {
        if (closed) return;
        closed = true;
        for (UUID u : new ArrayList<>(session.participants())) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) eject(p, LeaveReason.CLOSED, true);
            else {
                session.leave(u, LeaveReason.DISCONNECT);
                manager.unbind(u);
            }
        }
        clearEnemies();
        clearObjectives();
        removeDefendObjective();
        removeHologram();
        for (UUID u : new ArrayList<>(portalViewers)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(portalBar);
        }
        portalViewers.clear();
        ArenaInstance a = arena;
        arena = null;
        if (a != null) {
            if (sync) a.cleanupNow();
            else a.cleanup(null);
        }
        plugin.rewards().forgetRift(id);
        manager.remove(this);
    }

    public boolean cancel(String reason) {
        boolean ok = session.cancel(reason);
        return ok;
    }

    public boolean forceComplete() {
        return session.forceComplete();
    }

    // ------------------------------------------------------------------ world events from listeners

    public void onEnemyDeath(LivingEntity entity, Player killer) {
        TrackedEnemy te = enemies.remove(entity.getUniqueId());
        if (te == null) return;
        UUID k = killer != null && session.isParticipant(killer.getUniqueId()) ? killer.getUniqueId() : null;
        entity.getWorld().spawnParticle(Particle.SOUL, entity.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.02);
        session.onEnemyKilled(k, te.def().id(), te.boss());
    }

    /** Returns true when the click hit an objective block (event should be cancelled). */
    public boolean onBlockInteract(Player p, Block b) {
        if (arena == null || b.getWorld() != arena.world()) return false;
        Integer idx = objectiveByBlock.get(BlockTracker.pack(b.getX(), b.getY(), b.getZ()));
        if (idx == null || doneObjectives.contains(idx)) return false;
        if (!session.isParticipant(p.getUniqueId())) return false;
        session.contribution(p.getUniqueId()).objectives++;
        session.onObjective(p.getUniqueId(), idx);
        return true;
    }

    /** Returns true when the item was a rift collectible. */
    public boolean onItemPickup(Player p, Item item) {
        Integer idx = collectibleItems.get(item.getUniqueId());
        if (idx == null) return false;
        if (!session.isParticipant(p.getUniqueId())) return true;
        collectibleItems.remove(item.getUniqueId());
        item.remove();
        session.contribution(p.getUniqueId()).objectives++;
        session.onObjective(p.getUniqueId(), idx);
        return true;
    }

    // ------------------------------------------------------------------ enemies

    private void sweepEnemies() {
        enemies.values().removeIf(te -> !te.entity().isValid());
    }

    private void retarget() {
        List<Player> players = online();
        if (players.isEmpty()) return;
        for (TrackedEnemy te : enemies.values()) {
            if (!(te.entity() instanceof Mob mob) || !mob.isValid()) continue;
            if (defendLoc != null) {
                mob.getPathfinder().moveTo(defendLoc, 1.1);
                continue;
            }
            if (mob.getTarget() != null && mob.getTarget().isValid()) continue;
            Player best = null;
            double bestD = 48 * 48;
            for (Player p : players) {
                if (p.getWorld() != mob.getWorld() || p.isDead()) continue;
                double d = p.getLocation().distanceSquared(mob.getLocation());
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            if (best != null) mob.setTarget(best);
        }
    }

    // ------------------------------------------------------------------ ChallengeContext

    @Override
    public Collection<UUID> participants() {
        return session.participants();
    }

    @Override
    public int aliveEnemies() {
        return enemies.size();
    }

    @Override
    public int maxAlive() {
        Settings s = cfg.settings;
        return Math.max(0, Math.min(s.maxEnemiesPerRift, s.maxEnemiesTotal - (manager.totalEnemies() - enemies.size())));
    }

    @Override
    public UUID spawnEnemy(String enemyId, boolean boss) {
        if (!arenaReady || arena == null) return null;
        EnemyDef def = cfg.enemies.get(enemyId);
        if (def == null) return null;
        if (!boss && aliveEnemies() >= maxAlive()) return null;
        List<Player> players = online();
        Location at = null;
        for (int i = 0; i < 6; i++) {
            Location candidate = boss ? arena.randomFloorPoint(0.2, 0.5) : arena.randomFloorPoint(0.55, 0.92);
            boolean tooClose = false;
            for (Player p : players) {
                if (p.getWorld() == candidate.getWorld() && p.getLocation().distanceSquared(candidate) < 64) {
                    tooClose = true;
                    break;
                }
            }
            at = candidate;
            if (!tooClose || boss) break;
        }
        int n = Math.max(1, players.size());
        double hm = type.enemyHealthMultiplier() * (1 + cfg.settings.scalingHealth * (n - 1));
        double dm = type.enemyDamageMultiplier() * (1 + cfg.settings.scalingDamage * (n - 1));
        TrackedEnemy te = plugin.enemies().spawn(def, at, hm, dm, id, boss, ticks);
        if (te == null) return null;
        enemies.put(te.entity().getUniqueId(), te);
        return te.entity().getUniqueId();
    }

    @Override
    public boolean isEnemyAlive(UUID uuid) {
        TrackedEnemy te = enemies.get(uuid);
        return te != null && te.entity().isValid();
    }

    @Override
    public double enemyHealthFraction(UUID uuid) {
        TrackedEnemy te = enemies.get(uuid);
        if (te == null) return 0;
        var max = te.entity().getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double m = max == null ? 20 : max.getValue();
        return Math.max(0, Math.min(1, te.entity().getHealth() / m));
    }

    @Override
    public void clearEnemies() {
        for (TrackedEnemy te : enemies.values()) te.entity().remove();
        enemies.clear();
    }

    @Override
    public int placeObjectives(ObjectiveKind kind, Material material, int count) {
        if (arena == null) return 0;
        clearObjectives();
        objectiveKind = kind;
        double minSep = kind == ObjectiveKind.FIND ? 6 : 5;
        List<Location> pts = arena.pickPoints(count, kind == ObjectiveKind.FIND ? 0.45 : 0.5, 0.9, minSep);
        for (int i = 0; i < pts.size(); i++) {
            Location l = pts.get(i);
            objectiveLocs.add(l);
            if (kind == ObjectiveKind.COLLECT) {
                spawnCollectible(l, material, i);
            } else {
                arena.place(l.getBlockX(), l.getBlockY(), l.getBlockZ(), material);
                objectiveByBlock.put(BlockTracker.pack(l.getBlockX(), l.getBlockY(), l.getBlockZ()), i);
            }
        }
        return pts.size();
    }

    private void spawnCollectible(Location l, Material material, int index) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.item("<yellow>Rift Relic"));
            meta.getPersistentDataContainer().set(collectKey, PersistentDataType.STRING, id + ":" + index);
            stack.setItemMeta(meta);
        }
        Item item = l.getWorld().dropItem(l.clone().add(0, 0.6, 0), stack);
        item.setVelocity(new Vector(0, 0, 0));
        item.setGravity(false);
        item.setPickupDelay(5);
        item.setUnlimitedLifetime(true);
        item.setPersistent(false);
        item.setGlowing(true);
        item.setInvulnerable(true);
        item.setCanMobPickup(false);
        item.setCustomNameVisible(true);
        item.customName(Text.mm("<yellow>Rift Relic"));
        collectibleItems.put(item.getUniqueId(), index);
        itemEntities.add(item);
    }

    @Override
    public void markObjective(int index, boolean done) {
        if (index < 0 || index >= objectiveLocs.size() || arena == null) return;
        doneObjectives.add(index);
        Location l = objectiveLocs.get(index);
        if (objectiveKind == ObjectiveKind.ACTIVATE) {
            Challenge c = session.currentChallenge();
            Material m = Material.matchMaterial(c == null ? "EMERALD_BLOCK" : c.def().s("activated-material", "EMERALD_BLOCK"));
            arena.place(l.getBlockX(), l.getBlockY(), l.getBlockZ(), m == null ? Material.EMERALD_BLOCK : m);
        } else if (objectiveKind == ObjectiveKind.FIND) {
            arena.setAir(l.getBlockX(), l.getBlockY(), l.getBlockZ());
        }
        l.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, l.clone().add(0, 0.8, 0), 25, 0.3, 0.5, 0.3, 0.2);
        l.getWorld().playSound(l, "entity.experience_orb.pickup", SoundCategory.MASTER, 1f, 1.2f);
    }

    @Override
    public void clearObjectives() {
        if (arena != null && objectiveKind != ObjectiveKind.COLLECT) {
            for (Location l : objectiveLocs) arena.setAir(l.getBlockX(), l.getBlockY(), l.getBlockZ());
        }
        for (Item i : itemEntities) i.remove();
        itemEntities.clear();
        collectibleItems.clear();
        objectiveLocs.clear();
        objectiveByBlock.clear();
        doneObjectives.clear();
    }

    @Override
    public void buildParkour(int platforms, Material material, int checkpointEvery) {
        if (arena == null) return;
        course = arena.buildParkour(platforms, material, checkpointEvery);
        parkourProgress.clear();
        for (Player p : online()) {
            parkourProgress.put(p.getUniqueId(), 0);
            p.teleport(course.stand().get(0));
            p.setFallDistance(0f);
        }
    }

    @Override
    public void clearParkour() {
        if (course == null || arena == null) {
            course = null;
            return;
        }
        arena.clearParkour();
        course = null;
        parkourProgress.clear();
        for (Player p : online()) {
            if (p.getWorld() == arena.world()) {
                p.teleport(arena.spawn());
                p.setFallDistance(0f);
            }
        }
    }

    private void tickParkour() {
        if (arena == null) return;
        double fallY = course != null ? course.minY() : arena.originY() - 25;
        for (Player p : online()) {
            if (p.getWorld() != arena.world()) continue;
            Location l = p.getLocation();
            if (course == null) {
                if (l.getY() < fallY) {
                    p.teleport(arena.spawn());
                    p.setFallDistance(0f);
                }
                continue;
            }
            UUID u = p.getUniqueId();
            int progress = parkourProgress.getOrDefault(u, 0);
            List<Location> stand = course.stand();
            for (int i = progress + 1; i < stand.size(); i++) {
                Location s = stand.get(i);
                double dx = s.getX() - l.getX();
                double dz = s.getZ() - l.getZ();
                if (dx * dx + dz * dz < 2.25 && Math.abs(s.getY() - l.getY()) < 2.5) {
                    if (i == stand.size() - 1) {
                        session.onParkourFinish(u);
                    } else if (course.checkpoint()[i]) {
                        parkourProgress.put(u, i);
                        p.sendActionBar(msg().component("challenge.checkpoint", ph()));
                    }
                }
            }
            if (l.getY() < fallY) {
                p.teleport(stand.get(parkourProgress.getOrDefault(u, 0)));
                p.setFallDistance(0f);
            }
        }
    }

    @Override
    public void spawnDefendObjective(Material material, double health) {
        if (arena == null) return;
        defendLoc = arena.center();
        arena.place(defendLoc.getBlockX(), defendLoc.getBlockY(), defendLoc.getBlockZ(), material);
        defendHolo = defendLoc.getWorld().spawn(defendLoc.clone().add(0, 2.4, 0), TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
        });
        updateDefendObjective(health, health);
    }

    @Override
    public void updateDefendObjective(double health, double max) {
        if (defendHolo != null && defendHolo.isValid()) {
            defendHolo.text(msg().component("defend.hologram",
                    Text.ph("health", String.valueOf(Math.round(health)), "max", String.valueOf(Math.round(max)))));
        }
    }

    @Override
    public int enemiesNearObjective(double radius) {
        if (defendLoc == null) return 0;
        int n = 0;
        for (TrackedEnemy te : enemies.values()) {
            Location l = te.entity().getLocation();
            if (l.getWorld() == defendLoc.getWorld() && l.distanceSquared(defendLoc) <= radius * radius) n++;
        }
        return n;
    }

    @Override
    public void removeDefendObjective() {
        if (defendHolo != null) {
            defendHolo.remove();
            defendHolo = null;
        }
        if (defendLoc != null && arena != null) {
            arena.setAir(defendLoc.getBlockX(), defendLoc.getBlockY(), defendLoc.getBlockZ());
        }
        defendLoc = null;
    }

    @Override
    public void message(String key, Map<String, String> placeholders) {
        Map<String, String> merged = ph();
        merged.putAll(placeholders);
        for (Player p : online()) msg().send(p, key, merged);
    }
}
