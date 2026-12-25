# RiftEvents

Dimensional rift events for **Paper**. Portals tear open at random places in the world; players walk in, are
teleported to a temporary challenge arena, fight enemies, complete objectives and receive rewards. Everything is
configurable from seven YAML files.

Copyright (c) 2026 Ifyouneedme_ - released under the MIT License (see `LICENSE`).

> **Status: the source has not been compiled or run yet.** It was written without access to a Java compiler or the
> Paper API jar. Build it yourself (below); the unit tests cover the pure game logic. If the build prints errors,
> send them back and they are quick to fix. Treat the first real-server run as a test run.

## Build

Requirements: JDK 21 and Gradle 8.x (a wrapper jar is not bundled; run `gradle wrapper` once, or just use your Gradle).

```
gradle build          # compiles, runs the tests, writes build/libs/RiftEvents.jar
gradle test           # tests only
```

Target: **Paper 1.21.4** (`paper-api:1.21.4-R0.1-SNAPSHOT`, `api-version: '1.21'`).
To target another 1.21.x version change the version in `build.gradle.kts`. The code uses the 1.21.3+ API names
(`Attribute.MAX_HEALTH`, `Particle.EXPLOSION`, `PotionEffectType.SLOWNESS`, ...), so versions older than 1.21.3 need
those renamed. If a newer Paper release renames something again, the compiler will point at the exact line.

Install: drop `RiftEvents.jar` into `plugins/`, start the server once, edit the generated files in
`plugins/RiftEvents/`, then `/rift reload`.

## How it plays

1. The scheduler (or an admin) opens a rift of a weighted-random type at a safe random surface location
   (`spawn.*` in config.yml). It is announced globally, shows a particle portal with a hologram and a boss bar
   countdown, and can be found with `/rift locate`.
2. Walking into the portal teleports you into a **temporary arena** in a void world the plugin creates
   (`rift_arenas`). The first player to enter triggers the arena build and the start delay.
3. The rift's challenges run in sequence (or a random pick): kill enemies, mini-boss, survive, find hidden relics,
   activate pylons, collect items, parkour, defend an objective.
4. On completion players get participation, completion, first-completion and bonus rewards (weighted tables, items,
   commands, collectibles). The arena is torn down block by block and every entity is removed.

## Configuration files

| File | Contents |
| --- | --- |
| `config.yml` | scheduler, spawn rules, portal, announcements, arena world, lives, performance caps, scaling, storage (SQLite/MySQL), locate, GUI layout |
| `rifts.yml` | the rift types (Common, Ancient, Chaos, Void, Legendary): rarity/weight, timers, difficulty, arena, challenge list, reward set, effects |
| `challenges.yml` | reusable challenge definitions; combine them freely in `rifts.yml` |
| `enemies.yml` | enemy types: entity, health, damage, equipment, scale, abilities, bosses |
| `rewards.yml` | weighted reward tables and the reward sets (participation / completion / first-completion / bonus) |
| `arenas.yml` | arena templates built from layers (disk, ring, wall, pillars, box), light, particles, sounds, effects |
| `messages.yml` | all text (MiniMessage) |

Each file explains its own keys in comments. **Validation:** every reference (arena, reward set, challenge, enemy,
table...) and every number is checked on startup and on `/rift reload`. Errors are listed in the console and to the
sender; a failed reload keeps the previous working configuration.

### Custom challenge combinations

Add a challenge to `challenges.yml`, then list it in a rift:

```yaml
challenges:
  my_gauntlet:
    type: SURVIVE
    name: "Gauntlet"
    description: "Last two minutes."
    duration-seconds: 120
    enemies: { rift_zombie: 3, ancient_wraith: 1 }

rifts:
  my_rift:
    arena: crystal_cavern
    reward-set: common
    weight: 5
    challenges: { mode: SEQUENCE, list: [find_relics, my_gauntlet, boss_brute] }
```

## Commands and permissions

| Command | Permission | |
| --- | --- | --- |
| `/rift` , `/rift gui` | `riftevents.use` (default: everyone) | menus: active rifts, details, rift types, reward preview, statistics |
| `/rift list`, `/rift status [id]` | `riftevents.use` | |
| `/rift locate` | `riftevents.locate` (default: everyone) | direction / approximate / exact, per `locate.mode` |
| `/rift leave` | `riftevents.use` | leave the rift you are in |
| `/rift start [type]` | `riftevents.admin.start` | open a rift at a random location (respects the cap) |
| `/rift force [type]` | `riftevents.admin.force` | open a rift at your position, ignoring the cap |
| `/rift stop [id\|all]` | `riftevents.admin.stop` | cancel rifts |
| `/rift reload` | `riftevents.admin.reload` | |
| `/rift admin complete\|tp\|kick\|pause\|resume\|stats` | `riftevents.admin` | |

Other permissions: `riftevents.enter` (use portals, default true), `riftevents.bypass` (ignore arena command
restrictions / game mode handling, default op). All commands tab-complete.

## Design notes

* **One scheduler task** drives every rift (`performance.tick-interval`). Portal visuals only render when a player
  is within 48 blocks, enemy abilities run in one loop per rift, and there are per-rift and global enemy caps.
* **Arenas** live in a plugin-created void world. Every block placed is recorded and removed on cleanup (in batches,
  `arena.blocks-per-tick`); entities in the arena bounds are removed; chunk tickets are released. Players cannot
  break/place blocks, explosions do not damage blocks, and the world has mob spawning disabled. On startup the
  arena world folder is deleted only if it contains the `.riftevents-arena` marker file.
* **Safe teleportation:** players arrive on a built platform; the return point is stored in memory *and* in the
  player's persistent data, so a crash or disconnect can never strand someone (they are returned on next join).
  Game mode is restored on exit; potion effects, per-player time and weather are cleared.
* **Disconnects:** the player is removed from the rift and returned; the rift continues for the others and is closed
  after `arena.empty-grace-seconds` if nobody is left.
* **Rewards:** claims are tracked per (rift, player, kind), so a reward can never be granted twice; first-completion
  is stored persistently per player and rift type.
* **Statistics:** cached in memory, saved asynchronously on a single IO thread (SQLite by default, MySQL optional with
  automatic fallback to SQLite). Paper ships both JDBC drivers.
* **Folia is not supported** (classic Bukkit scheduler, world creation and cross-region teleports).

## Tests

`src/test/java` covers: event creation/cancellation and the full session lifecycle, challenge completion for every
challenge type, reward distribution and duplicate-claim prevention (in memory, concurrent, and in SQLite), player
disconnects, arena cleanup bookkeeping, concurrent rift registration against the cap, and invalid configuration files.
The tests need no running server.

What the tests cannot cover (needs a real server): actual block placement, entity spawning, GUIs and teleports. Test
these manually: `/rift force common`, walk into the portal, finish the challenges, then check that the arena is
gone (`/rift admin` tools and the console are your friends).
