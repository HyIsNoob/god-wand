---
title: 'Crimson Shrine'
---

New in 1.10.0. Found on **Page 2 of the Skill Wheel**. A close-range slashing kit with its own open domain:

- **Rend (hold Right-click):** A combo of fast slashes that ends with a stronger finishing cut. `rendDamage` (12) per hit, `rendFinalDamage` (24) for the finisher and `rendDomainDamage` (16) inside the shrine. Cooldown: `rendCooldownTicks` (4 s / 80 ticks).
- **Cleave (Left-click, hold to dash):** A heavy cut with follow-up and chain hits. `cleaveDamage` (22), `pursuitDamage` (7) and `chainDamage` (9). Cooldown: `cleaveCooldownTicks` (6 s / 120 ticks).
- **World Slash (hold Left-click + Right-click):** Release at full charge for one huge slash. `worldSlashDamage` (1,500). Cooldown: `worldCooldownTicks` (`-1` uses the default 75 s / 1500 ticks).
- **Crimson Shrine (Sneak + Right-click):** Opens the shrine with its own cutscene and music. It is an open domain up to 100 blocks around you that fills the area with slashes for `shrineDomainTicks` (30 s / 600 ticks), dealing `shrineDamage` (6) per hit. Press it again to close it early. Cooldown: `shrineCooldownTicks` (`-1` uses the default 180 s / 3600 ticks).
- **Terrain:** `rendTerrain`, `cleaveTerrain`, `worldSlashTerrain` and `shrineTerrain` (all `true`) let each move cut blocks. Turning `terrainDamage` off stops all of them.
- **Music:** Set **Domain BGM** in `K`. At 0% the sound effects stay and the music is muted.
