---
title: 'Release notes'
---

## 1.12.2

- Flying with Silver Sense no longer throws you forward on take-off. Press Ctrl when you want the boost.
- Minecraft 1.20.1: Flash Step no longer crashes the game with Sodium when a name tag shows above a player, for example with Essential.
- Minecraft 1.21.11 on Fabric: Flash Step no longer crashes the game while you wear armor.
- Fabric with Iris: the Flash Step landing figure and body streaks show in the right place.
- Fixed a server crash when an Ice Domain move killed another Ice Domain user.
- Mobs no longer stay frozen or floating after Ice Domain or Monolith Cage.
- You no longer rejoin weightless after quitting in mid-flight.
- Addons that used the old Block Wings flight checks need an update.

## 1.12.1

- I am Atomic and Fuga now take two right-clicks instead of holding the button: one to start, one to fire.
- World Sphere: press Shift while it gathers to cancel it.
- You now walk slowly, with a walking animation, while charging or firing Ki Wave.
- New server option `worldSlashUnbreakable` lets World Slash cut bedrock (off by default).
- Silver Sense stays active after a Nether or End portal.
- Silver Sense no longer carries you up to the ceiling in a flowing lava fall.
- Flying underwater no longer flips you into the swimming pose.
- You can step up from soul sand and mud.
- Update the server and clients together.

## 1.12.0

- New skill: **Radiant Ki**, on page two of the skill wheel.
- **Flash Step:** hold LMB to aim, release to teleport.
- **Ki Wave:** hold RMB to charge, release to fire a beam that breaks terrain.
- **Silver Sense:** press LMB + RMB to dodge almost all damage, fly and walk up ledges. Boost straight down with Ctrl to strike the ground.
- **World Sphere:** press Shift + RMB to gather a giant sphere, then throw it with RMB.
- Creating a world no longer crashes with some world generation mods (thanks to Somnath553).
- Ice Domain can't be cast again until it has finished closing, even with no cooldown set.
- Update the server and clients together.

## 1.11.2

- Fly freely while Enuma Elish is ready, then fire whenever you want. Space goes up and Sneak goes down.
- To cancel Enuma Elish while it is ready, switch to another hotbar slot. Sneak still cancels it during the summoning.
- Bosses can no longer pull you out of the Enuma Elish cutscene.
- No fall damage after firing or cancelling Enuma Elish.
- Update the server and clients together.

## 1.11.1

- Fixed the Enuma Elish cutscene, sword and camera jerking back and forth when the game or server runs slowly.
- Smoother landing after the shot, also in multiplayer.

## 1.11.0

- Summon Ea with **Enuma Elish**. Right-click once to draw, aim when ready, then right-click again to fire.
- Choose Ea as your wand skin or rename a Netherite Sword in an anvil to display one of seven models.
- **Protect Teammates** is on by default for Minecraft teams and FTB Teams.
- Addons can now let companions cast Enuma Elish. Touhou Little Maid needs an updated compat addon.
- Fixed the aiming zoom of other mods, such as TACZ, not working on Fabric.
- Crimson Shrine no longer shows the wand in third person when bare hands are on.

## 1.10.6

- Fixed Cataclysm bosses disappearing after Event Horizon.
- Fixed a false Block Dominion lock message when joining a world.

## 1.10.5

- Fixed clouds showing through Supernova and the Crimson Shrine intro.
- Fixed a startup crash with Legends Mod on Forge 1.20.1.
- Improved Cleave, Rend and domain visuals on 1.21.11. Fixed the camera clipping into your head after Rend.
- Added German translations and updated the wand description to include all 13 spells.

## 1.10.4

- Fixed Cleave and Rend turning the screen grey, Event Horizon freezing on an old frame, and mobs or surrounding blocks disappearing inside both domains in modpacks with Create or other stencil-enabled mods.
- Fixed Blue, Red, and Hollow Purple clashing with or vanishing behind Event Horizon when using shader packs on 1.21.11, 26.1.2, and 26.3.
- Fixed Hollow Purple staying stuck in midair forever when fired across very long distances or into unloaded chunks.

## 1.10.3

- Event Horizon reaches much farther: 48 blocks around you, 40 above and 16 below. Withers and bosses from other mods are pulled in too.
- The opening cutscene no longer lets nearby mobs block your view of the caster.
- Fixed a grey band of clouds inside both domains with Embeddium/Sodium on Fast graphics.
- New optional **Primary / Secondary skill keys** in Controls: use them instead of Left/Right-click while holding the wand. Hold both for two-button skills.

## 1.10.2

- Fixed clouds showing through Event Horizon and Crimson Shrine.
- Event Horizon now shatters on expiry without briefly exposing the bedrock floor.

## 1.10.1

- Restored missing spell effects with shader packs and fixed wrong colors, stuck impact flashes, and black screens in the End.
- Fixed mobs vanishing inside both domains. Loyalty tridents return properly, and enemies stay frozen for five seconds after Event Horizon ends.
- Crimson Shrine can break End Crystals and carve more natural cuts into terrain. Chests, machines and the dragon egg stay protected.
- Fixed the world warning caused by Event Horizon and improved Block Wings support for animation and camera add-ons.

## 1.10.0

- **New Skill #13 — Crimson Shrine (Page 2):** Hold **Right-click** for a Rend combo, **Left-click** for Cleave, or hold both and release at full charge for World Slash. **Sneak + Right-click** opens the shrine, a huge open domain full of slashes.
- **New Domain — Event Horizon (Purple):** **Sneak + Right-click** pulls nearby enemies into a closed void where they can't move or fight back. Finish them with Blue, Red, or Hollow Purple.
- **Domain Music:** Both domains have their own opening cutscene and music. Adjust **Domain BGM** in **K** (0% keeps the sound effects).
- **Block Wings Speed & Shrine Model:** Added a **Wing Max Speed** slider (`20–100 blocks/s`) in **K**, and updated the Crimson Shrine model so it looks solid and grounded from every angle.
- **Fixes & Performance:** Smoother **Lite** mode for Purple and Ice Domain on 26.3; clouds no longer cover skill effects on Forge 1.20.1 and NeoForge 1.21.1; your character stays visible in Event Horizon with Distant Horizons; resource packs like Immersive Interface no longer fail to load on 1.21.11 and 26.x; includes every fix from 1.9.3.

## 1.9.3

- Fixed visual glitches with Distant Horizons on Forge 1.20.1.
- Fixed Ice Domain abilities becoming unusable after switching worlds.
- Fixed the Alastor Wand displaying the wrong model.
- Added an on-screen controls guide for Ice Domain.

## 1.9.0 and 1.8.x

- **1.9.0 — New Skill #12: Ice Domain (Page 2):** Unfold a 160-block frozen dome with its own cutscene and soundtrack that stops or slows enemies, projectiles, weather, and particles before melting cleanly back. Includes **Frost Lance** (`LMB`), **Slash** (`Sneak + LMB`), and **Frost Aura** (`Hold RMB`), plus **VFX Quality: Full / Lite** in **K**, Fabric Loader `0.19.3+` support, stronger **Meteor Dive**, and new advancements.
- **1.8.4:** Added the **Alastor Wand** skin, redesigned **K** into 4 tabs (**Client**, **Server**, **Terrain**, **Skills**), overhauled **Hollow Purple**, and added Block Wings defense & cutscene toggles.
- **1.8.2–1.8.3:** Released the official **[God Wand: Touhou Little Maid Compat](https://www.curseforge.com/minecraft/mc-mods/god-wand-touhou-little-maid-compat)** addon (Forge 1.20.1 & NeoForge 1.21.1), improved multiplayer & shader performance, added controller support for Block Dominion, and expanded Spatial Path's barrier against Creepers, Guardians, and Wardens.
- **1.8.0–1.8.1:** Added **Sword Rain** (up to 1,200 golden spirit swords and the **開天** finisher), the **Fist (Bare Hand)** casting style, **Sky Pillar**, **Block Wings**, and `/godwand config` commands.
- **Community:** Join our [Discord](https://discord.gg/YdGpmXz7zu) or suggest and vote on ideas at [hyisnoob.featurebase.app](https://hyisnoob.featurebase.app).

[View the full changelog](https://github.com/HyIsNoob/god-wand/blob/main/CHANGELOG.md).
