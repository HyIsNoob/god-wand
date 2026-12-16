---
title: 'Controls and commands'
---

## Controls

- **Hold V:** Open the multi-page Skill Wheel (10 skills per page - Page 2 includes **Sword Rain**, **Ice Domain** and **Crimson Shrine**; scroll, click `< / >`, or press `A`/`D`/`←`/`→`/`Tab` to switch pages). You can also bind **Next skill** and **Previous skill** in Options -> Controls -> Key Binds -> God Wand (for keyboard or gamepad).
- **Right-Click:** Use selected skill (tap/hold to charge; command Silent Gate or Sword Rain while waiting; hold for Red in Purple mode; fire blocks or hold for a rapid volley in Block Dominion; hold for **Frost Aura** in Ice Domain; **Sneak + Right-click** casts or ends Ice Domain).
- **Left-Click:**
  - In **Purple**: hold for Blue; hold together with Right-Click for Purple sphere.
  - In **Block Dominion**: `Shift + Left-Click` toggles it on/off; Left-Click lifts a block, pulls up to 24 blocks from the ground/walls/pillars (aiming at air), or traps a mob in a Monolith Cage (8 blocks).
  - In **Ice Domain**: Left-Click launches **Frost Lance**; `Sneak + Left-Click` triggers **Slash** (or Left-Click while holding Frost Aura).
  - In **Crimson Shrine**: Left-Click for **Cleave** (hold to dash); hold Right-Click for the **Rend** combo; hold both and release at full charge for **World Slash**; `Sneak + Right-Click` opens or closes the shrine.
  - In **Purple**: `Sneak + Right-Click` opens or closes **Event Horizon**.
  - In all other modes: normal melee attack dealing 5 damage.
- **Double-tap Space (Block Dominion, 6+ blocks):** Spread or fold Block Wings (`Shift + Space` switches Hover/Glide, `Ctrl` or `Space` boosts, `Shift + Right-Click` rains blocks down, look straight down while flying for Meteor Dive).
- **Double-tap Shift (Block Dominion, 4+ blocks):** Raise, stop, or recall a temporary **Sky Pillar** (4–48 blocks). Press `Space` to vault off, or `Double-tap Space` to recall all pillar blocks straight into Block Wings.
- **K:** Open 4-tab settings menu (wand appearance, **VFX Quality Full/Lite**, Cutscenes, Ice Move Cameras, Skill Sounds volume, Skill HUD, Controls Guide, Bare Hand, Red Recoil, Purple: Third Person, visual effects, plus live OP Level 4 server tuning).
- **Shift:** Form temporary bridge in Spatial Path; cancel Silent Gate while forming, Sword Rain while waiting, or charging Red; combine with Right-Click to cast/end Ice Domain or Left-Click for Slash.
- **Esc or F5 during a cutscene:** Skip the cutscene camera (`Esc` also cancels Sword Rain while waiting).

## Admin Commands

- `/godwand lock <skill>` (OP Level 2): Lock held wand to one skill (`spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`).
- `/godwand unlock` (OP Level 2): Unlock held wand.
- `/godwand reset_cooldowns [players]` (OP Level 4): Clear all skill cooldowns immediately.
- `/godwand config status` / `/godwand config reload` (OP Level 4): Show current live server settings or reload `config/godwand-server.json` without restarting.
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>` (OP Level 4): Toggle key server switches live and save to `godwand-server.json`.
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `skill <enable|disable> <skill>` (OP Level 4): Adjust targeting, multipliers, Block Wings timer, or enabled skills live.
