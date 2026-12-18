# God Wand 1.10.1

One wand with thirteen skills — open the **Crimson Shrine**, trap enemies in **Event Horizon**, freeze time in **Ice Domain**, rain 1,200 golden swords in **Sword Rain**, soar on **Block Wings**, unleash **Hollow Purple**, or tunnel straight through mountains.

[Wiki and guides](https://god-wand-wiki.vercel.app/) · [Discord](https://discord.gg/YdGpmXz7zu) · [Suggest your ideas](https://hyisnoob.featurebase.app) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/god-wand) · [Full mod description](DESCRIPTION.md) · [Changelog](CHANGELOG.md)

| Minecraft | Loader | Java | Installable file |
| --- | --- | --- | --- |
| 1.21.1 | Fabric + Fabric API | 21 | `godwand-fabric-1.10.1.jar` |
| 1.21.1 | NeoForge | 21 | `godwand-neoforge-1.10.1.jar` |
| 1.20.1 | Fabric + Fabric API | 17 | `godwand-fabric-1.20.1-1.10.1.jar` |
| 1.20.1 | Forge | 17 | `godwand-forge-1.20.1-1.10.1.jar` |
| 1.21.11 | Fabric + Fabric API | 21 | `godwand-fabric-1.21.11-1.10.1.jar` |
| 1.21.11 | NeoForge | 21 | `godwand-neoforge-1.21.11-1.10.1.jar` |
| 26.1.2 | Fabric + Fabric API | 25 | `godwand-fabric-26.1.2-1.10.1.jar` |
| 26.1.2 | NeoForge | 25 | `godwand-neoforge-26.1.2-1.10.1.jar` |
| 26.3 | Fabric + Fabric API | 25 | `godwand-fabric-26.3-1.10.1.jar` |
| 26.3 | NeoForge | 25 | `godwand-neoforge-26.3-1.10.1.jar` |

Install the JAR matching your exact Minecraft version and loader on both client and server (Fabric on `1.21.11`, `26.1.2`, and `26.3` supports Fabric Loader `>=0.19.3`).

## Skills & Controls

Hold **V** to open the 2-page Skill Wheel (scroll, `< / >`, `A`/`D`, or `Tab`; or bind **Next / Previous skill** in Controls). Press **K** for the 4-tab settings menu (**Client**, **Server**, **Terrain**, **Skills**, including **VFX Quality: Full / Lite** and live OP-4 server sync).

13. **Crimson Shrine *(Page 2)*:** Hold `RMB` for a **Rend** combo, `LMB` for **Cleave** (hold to dash), or hold `LMB + RMB` and release at full charge for **World Slash**. `Sneak + RMB` opens (or closes) the shrine, a 100-block open domain that fills the area with slashes for 30 s, with its own cutscene and music (**Domain BGM** volume in **K**).
12. **Ice Domain *(Page 2)*:** `Sneak + RMB` unfolds (or ends) a 160-block Time Dome with its own cutscene & soundtrack, freezing or slowing mobs, players, projectiles, weather, and particles (`iceTimeScale` `0.0–1.0` in **K**) before smoothly thawing. Moves (usable outside the domain too): **Frost Lance** (`LMB`), **Slash** (`Sneak + LMB`), **Frost Aura** (`Hold RMB`).
11. **Sword Rain *(Page 2)*:** Summon up to 1,200 golden spirit swords, fire a blade storm (`RMB`), and finish with **開天** carving craters and a blazing fissure (`Shift` / `Esc` cancels while waiting).
10. **Block Dominion:** `Shift + LMB` to toggle and control up to 48 blocks (`LMB` block/air/mob Monolith Cage, `RMB` shots/volley, `2x Shift` Sky Pillar, `2x Space` Block Wings + 3-tier Meteor Dive; auto Safe Mode when terrain damage is off; supports controllers).
9. **Purple:** Hold `LMB` for **Blue**, `RMB` for **Red**, collide charged Red into ready Blue for **Hollow Nuke** (works across players), or hold `LMB + RMB` for a **Hollow Purple** beam. `Sneak + RMB` opens **Event Horizon**, a closed domain that holds nearby enemies still for 20 s while you keep using Blue, Red and Hollow Purple.
8. **Silent Gate:** Open a sky circle & winged gate, then `RMB` (or wait) to rain light beams and a golden finisher (`Shift` cancels while forming).
7. **Fuga:** Draw a flame bow and loose a phoenix arrow calling a meteor and fire pillar.
6. **I am Atomic:** Hold in an invulnerable stance until the dark pause, then release to detonate a 98-block light column (`Esc`/`F5` skips camera).
5. **Stone Cannon:** Charge and fire a 4-tier piercing stone blast.
4. **Supernova:** Hold 7 s for a black hole and 120-block blast.
3. **Earth Drill:** Charge a 4-tier spinning drill of blocks into the ground.
2. **Singularity:** Launch a 3-tier gravity orb; `RMB` again mid-air to collapse early (terrain restores).
1. **Spatial Path:** Toggle a self-restoring terrain tunnel and Infinity barrier (blocks projectiles, Creepers, Guardians, and Warden blasts); tap `Shift` for a bridge.

AUTO selects thematic wand styles per skill (Aqua Heartia, Shadow Blade, Silent Witch Staff, Command Staff, Eclipse); manual models in **K** also include **Alastor Wand** and **Fist** (bare-hand casting).

## Terrain, Commands & Modpacks

* **Crafting & Melee:** Craft with Echo Shards, **Dragon Egg** (top-center), Amethyst Shards, Nether Star, Netherite Ingots, and Blaze Rod. All skins deal 5 melee damage.
* **Server Config & Presets:** Edit `config/godwand-server.json` or tune live via `/godwand config` (OP 4: `terrainDamage`, `pvp`, `spellTargets`, `damageMultiplier`, `cooldownMultiplier`, `wingMaxSeconds`, `wingMaxSpeed`, `landingCooldown`, `allowUnbreakable`, `skill enable/disable`, `status`, `reload`). See [Balance](docs/BALANCE_CONFIG.md), [Terrain](docs/TERRAIN_CONFIG.md), and [Dedicated Server](docs/DEDICATED_SERVER.md).
* **Single-Skill Wands:** `/godwand lock <skill>` / `/godwand unlock` (OP 2) and `/godwand reset_cooldowns [players]` (OP 4). Valid IDs: `spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`.
* **[Addon API 4 for 1.10.0](docs/API.md)** covers per-player gates and server cast events.
* **Client & Addon API:** Client settings live in `config/godwand-client.json` (`Full / Lite` VFX, cutscenes, HUD, sound). Cutscenes work alongside Emotecraft, Better Combat, and Not Enough Animations, and a public addon API (`net.godwand.api` / `net.godwand.api.client`) is included for companion and compat mods.

## Official Addon

* **[God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat)** *(Forge 1.20.1 & NeoForge 1.21.1)* — Let your Touhou Little Maid wield a God Wand with Escalate, Chaos, and Follow wand modes, chat bubbles, optional PvP retaliation, and terrain damage off by default.

## Build

Canonical sources live in `common/` plus per-version adapters in `compat/` (see [shared source ownership](docs/SHARED_SOURCES.md) and [development](docs/DEVELOPMENT.md)). Requires JDK 17, 21, and 25 for the full 10-target matrix:

```powershell
.\gradlew.bat releaseJars   # Check and collect all 10 jars in build/release/
.\gradlew.bat build         # Build Fabric/NeoForge 1.21.1 only
.\gradlew.bat :fabric:runClient
```

## Release status

1.10.1 restores missing spell visuals, fixes issues in both domains, and improves Block Wings add-on compatibility. See the [changelog](CHANGELOG.md) for the full list.

1.10.0 adds **Crimson Shrine** (Rend, Cleave, World Slash and an open shrine domain), the **Event Horizon** domain for Purple, a **Domain BGM** volume slider in **K**, and Public Addon API 4 (per-player skill gates and server cast events). It includes every 1.9.3 fix. Update server and clients together; see the [changelog](CHANGELOG.md) and [boss compatibility](docs/BOSS_COMPATIBILITY.md).
