---
title: 'Block Dominion'
---

Lift and command up to `blockDominionCapacity` (48 default, 4–96) nearby blocks (AUTO skin: **Command Staff**, requested by PiuPiu2097):

- **Turn on & gather:** Press **Shift + Left-click** to activate or deactivate. Left-click a block to lift it into orbit, or left-click the air to pull up to 24 exposed blocks from surrounding ground, walls, or pillars at once.
- **Sky Pillar (`2x Shift`):** Double-tap **Shift** on the ground with 4+ blocks to raise a temporary stone column beneath your feet (up to 48 blocks high). Double-tap **Shift** again to pause or recall, press **Space** to vault off, or **Double-tap Space** to pull all pillar blocks straight into **Block Wings**.
- **Block Wings & Flyby Wing Slash:** **Double-tap Space** (with 6+ blocks) to form Block Wings. Press **Shift + Space** to switch between **Hover** and **Glide**, hold **Ctrl** or **Space** to boost, or hold **Shift + Right-click** to rain blocks down on enemies below. Flying past mobs at high speed slashes right through them. Adjust top flight speed with **Wing Max Speed** (`blockDominionWingMaxSpeedBps`, `20–100 blocks/s`, default `62`) in **K** or `/godwand config wingMaxSpeed`.
- **Hero Landing & 3-Tier Meteor Dive:** Landing from flight sends a shockwave that launches nearby ground blocks into the air. Looking straight down while flying enters a dive — building through three impact tiers up to a volcanic **Cataclysm** crash. By default (`blockDominionLandingCooldown: true`), slamming down from wings triggers cooldown; server owners can also cap flight time via `blockDominionWingMaxTicks`.
- **Monolith Cage:** Left-click a mob (uses 8 blocks) to lift and lock it in mid-air inside a stone cage (scales for large mobs and bosses), then skewer it from six sides with stone lances.
- **Block Shots, Volley & Passive Shield:** Right-click to fire a single block, or hold right-click for a rapid volley (`blockDominionDamage` = 45.0, `blockDominionBlastRadius` = 2.5, `blockDominionCraterRadius` = 1.8, `blockDominionProjectileSpeed` = 3.2). Orbiting blocks automatically shield you and reflect projectiles back at the attacker.
- **Safe Mode:** When `terrainDamage: false` or `blockDominionTerrainDamage: false`, Block Dominion summons temporary blocks instead of taking or breaking world blocks, deals damage with no craters, and vanishes cleanly when turned off.
- **Cooldown:** `blockDominionCooldownTicks` (4 s / 80 ticks) after turning Block Dominion off, dive-landing, or reaching the wing flight limit.
