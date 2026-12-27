---
title: 'Controls and commands'
---

## Controls

- Summon Ea with [Enuma Elish](/skills/enuma-elish). Right-click once to draw, aim when ready, then right-click again to fire.
- [Radiant Ki](/skills/radiant-ki): hold LMB to aim Flash Step, hold RMB to charge Ki Wave, press LMB + RMB for Silver Sense, or Shift + RMB for World Sphere (RMB throws it).

- **Hold V:** Open the 2-page Skill Wheel (Page 2 holds **Sword Rain**, **Ice Domain**, **Crimson Shrine**, **Enuma Elish**, and **Radiant Ki**; scroll, click `< / >`, or press `A`/`D`/`←`/`→`/`Tab` to switch pages). You can also bind **Next skill** and **Previous skill** in Minecraft Controls.
- **Primary / Secondary skill key (optional):** Bind these in Minecraft Controls to use keys instead of the mouse while holding the wand. Primary acts as Left-click, Secondary as Right-click, and holding both works for two-button skills.
- **Right-click:** Cast or charge the selected skill (command Silent Gate or Sword Rain while waiting; hold for **Red** in Purple; shoot or hold for a volley in Block Dominion; hold for **Frost Aura** in Ice Domain; hold for the **Rend** combo in Crimson Shrine).
- **Left-click:**
  - **Crimson Shrine:** **Cleave** (hold to dash); hold **Left-click + Right-click** and release at full charge for **World Slash**.
  - **Ice Domain:** **Frost Lance**; **Sneak + Left-click** for **Slash** (or Left-click while holding Frost Aura).
  - **Purple:** Hold for **Blue**; hold **Left-click + Right-click** for **Hollow Purple**.
  - **Block Dominion:** **Shift + Left-click** toggles it on/off; Left-click lifts a block, pulls up to 24 nearby blocks (aiming at air), or traps a mob in a **Monolith Cage** (8 blocks).
  - **Other skills:** Normal melee attack (5 damage).
- **Sneak + Right-click:** Open or close **Crimson Shrine**, **Event Horizon** (in Purple), or **Ice Domain**; rain blocks down while flying with Block Wings.
- **Double-tap Space (Block Dominion, 6+ blocks):** Spread or fold **Block Wings** (`Shift + Space` toggles Hover/Glide, `Ctrl` or `Space` boosts, look straight down while flying for **Meteor Dive**).
- **Double-tap Shift (Block Dominion, 4+ blocks):** Raise, pause, or recall a **Sky Pillar** (press `Space` to vault off, or **Double-tap Space** to turn it straight into Block Wings).
- **K:** Open the 4-tab settings menu (wand skins, **VFX Quality: Full / Lite**, cutscenes, **Domain BGM** & skill sounds, HUD, controls guide, and live server settings for admins).
- **Shift:** Build a temporary bridge in Spatial Path; cancel Silent Gate while forming, Sword Rain while waiting, Enuma Elish during the summoning (it flies you down once ready), or charging Red.
- **Esc or F5:** Skip the active cutscene camera (`Esc` also cancels Sword Rain while waiting).

## Admin Commands

- `/godwand lock <skill>` (OP 2): Lock the held wand to one skill (`spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`, `enuma_elish`, `ki`).
- `/godwand unlock` (OP 2): Unlock the held wand.
- `/godwand reset_cooldowns [players]` (OP 4): Clear all skill cooldowns immediately.
- `/godwand config status` / `/godwand config reload` (OP 4): View live server settings or reload `config/godwand-server.json` without restarting.
- `/godwand config <terrainDamage|pvp|allowUnbreakable|landingCooldown> <true|false>` (OP 4): Toggle key server options live.
- `/godwand config spellTargets <no_pets|all|hostile>` | `damageMultiplier <0..100>` | `cooldownMultiplier <0..100>` | `wingMaxSeconds <0..3600>` | `wingMaxSpeed <20..100>` | `skill <enable|disable> <skill>` (OP 4): Adjust targeting, multipliers, Block Wings limits, or enabled skills live.
