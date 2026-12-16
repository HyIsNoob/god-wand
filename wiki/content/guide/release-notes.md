---
title: 'Release notes'
---

## 1.10.0

- **New Skill #13: Crimson Shrine (Page 2):** Hold Right-click for a Rend combo, Left-click for Cleave, or hold both and release at full charge for World Slash. Sneak + Right-click opens the shrine, a huge open domain full of slashes.
- **New Domain: Event Horizon (Purple):** Sneak + Right-click pulls nearby enemies into a closed void where they can't move or fight back. Finish them with Blue, Red or Hollow Purple.
- **Domain music:** Both domains have their own cutscene and music. Set **Domain BGM** in `K` (0% keeps the sound effects).
- **Wing Max Speed:** Added a **Wing Max Speed** slider (`20–100 blocks/s`) in `K` for Block Wings, plus an updated grounded Crimson Shrine model.
- **Smoother Lite mode** for Purple and Ice Domain on 26.3, plus every fix from 1.9.3.
- Clouds no longer cover skill effects on Forge 1.20.1 and NeoForge 1.21.1, your character stays visible in the Event Horizon cutscene with Distant Horizons, and UI shader resource packs (such as Immersive Interface) no longer fail to reload on 1.21.11 and 26.x.

## 1.9.3

- Fixed visual glitches with Distant Horizons on Forge 1.20.1.
- Fixed Ice Domain abilities becoming unusable after switching worlds.
- Fixed the Alastor Wand displaying the wrong model.
- Added an on-screen controls guide for Ice Domain.

## 1.9.0 and 1.8.x

- **1.9.0 — New Skill #12: Ice Domain (Page 2):** Unfold a 160-block crystalline dome with its own cutscene, soundtrack, and looping ambience. Inside the **Time Dome** (`iceTimeScale` default `0.0` full Time Stop, tunable `0.0-1.0` live in `K` -> Server), mobs, other players (movement + turning), arrows, thrown projectiles, rain/snow, and particles (FIFO-capped at `600` Full / `200` Lite) freeze or crawl while held targets shiver with an ice-blue tint, dying mobs finish dying cleanly, and undead do not burn under the domain's night sky. Includes three combat moves usable both inside and outside the domain by default (`iceMovesWithoutDomain: true`): **Frost Lance** (`LMB`), **Slash** (`Sneak + LMB`), and **Frost Aura** (`Hold RMB`), plus crash-safe smooth thawing back to original blocks when ended (`Sneak + RMB` ends early). Adds 18 server config keys (`ice*`), 3 client keys (`liteVfx`, `iceCutscene`, `iceMoveCameras`), and **Public Addon API v3**.
- **1.9.0 — VFX Quality (`Full` / `Lite`), Fabric Loader >=0.19.3 & Fixes:** Added realtime **VFX Quality (`Full` / `Lite`)** in `K` -> Client (`liteVfx`) plus GPU static caches and budgeted server frost queues; lowered Fabric Loader requirement on `1.21.11`, `26.1.2`, and `26.3` to `>=0.19.3` (issue #9); boosted **Meteor Dive** damage & safe landings, expanded modded boss & multipart hitbox support, preserved water in **Sword Rain** craters & improved PvP Sword Rain vs. Block Dominion shielding, clarified Hollow Nuke & Block Dominion guides, and fixed Hollow Purple's dark-vortex Voronoi square & respawn issue, arrow/snowball momentum & near-camera visibility under slowed time, steep-mountain Ice Domain ground sheet cutoff, 1.20.1 cutscene HUD & Slash sword visibility, and Supernova creative/totem checks.
- **1.8.4 Highlights:** Added **Alastor Wand** skin (`ALASTOR_WAND`), 4-tab `K` Config Screen with live OP Level 4 server sync and addon settings, Hollow Purple overhaul (partial-charge firing, 120b beam, dark-vortex VFX, two-handed clasped pose), and `dominionAutoDefense` / `dominionCutsceneWings` toggles.
- **1.8.3 Companion Sword Rain & Silent Gate Parity:** Entity/companion casts (including Touhou Little Maid when terrain damage is enabled in addon settings) now deal full player-scale Sword Rain destruction (rain craters, main 開天 crater + 160-block fissure + ground scorching, and both flank blades) and full Silent Gate barrages + crater radii using the server's time-budgeted crater queues.
- **1.8.2 Official Addon — God Wand: Touhou Little Maid Compat:** Released on CurseForge (`https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat`) for Forge 1.20.1 & NeoForge 1.21.1 (requires God Wand 1.8.1+ and Touhou Little Maid).
- **1.8.2 Multiplayer & Shader Performance:** Time-budgeted server carving and isolated per-cast client caching make overlapping **Sword Rain**, **Fuga**, and **Supernova** casts smoother on dedicated servers and with shaderpacks; Fuga chunks are reference-counted across concurrent casts and active casts sync to players arriving mid-cast.
- **1.8.2 Spatial Path "Infinity" & Safe Landings:** Spatial Path now defuses nearby Creepers, blocks incoming attacks from Guardians, Elder Guardians, Creepers, and Wardens (including Sonic Boom), and stops carving the landing block beneath your feet while falling.
- **1.8.2 Block Dominion Controllers, Wingbeats & Fixes:** Full controller mod support (Controlify / Controllable) with wider double-tap timing; stronger Active Wingbeats with synchronized vertical body bobbing when Idle Hover Perch is off; fixed 2nd-layer scalp/hat (3D Skin Layers) alignment across all versions; suppressed vanilla Elytra gliding during Block Wings, Sky Pillar, and cutscenes; fixed Sky Pillar edge sneaking; and hardened Addon API projectile/companion rules.
- **1.8.1 Fist (Bare Hand) Wand Style & `/godwand config` Commands:** Cast all 12 skills bare-handed while keeping the wand visible in inventory (`wandSkin: "FIST"`); live OP Level 4 `/godwand config` toggles/reload without restarting; Idle Hover Perch & Active Wingbeats (`dominionWingPerch`); optional `blockDominionAllowUnbreakable`; Purple Controls Guide HUD (`dominionGuide`); Dragon Egg crafting recipe; and smooth Iris/Oculus & 1.21.11 / 26.x shaders.
- **1.8.0 New Skill #11 - Sword Rain (100K Downloads Milestone!):** Up to 1,200 golden spirit swords, **開天** finisher & fissure, Block Wings PvP balance (`blockDominionWingMaxTicks`, `blockDominionLandingCooldown`), and multi-page Skill Wheel.
- **Discord & Community Feedback Board:** Join the Discord at https://discord.gg/YdGpmXz7zu or suggest and vote on new ideas at https://hyisnoob.featurebase.app.

[View the full upstream changelog](https://github.com/HyIsNoob/god-wand/blob/main/CHANGELOG.md).
