---
title: 'Crimson Shrine'
---

New in 1.10.0. Found on **Page 2 of the Skill Wheel**. A close-range slashing kit with its own open domain:

- **Rend (hold Right-click):** A fast combo of slashes that ends with a stronger finishing cut. Deals more damage while your shrine is open. Cooldown: `rendCooldownTicks` (4 s).
- **Cleave (Left-click, hold to dash):** A heavy targeted slash. If the mob survives, automatic follow-up cuts keep juggling and slashing it; while your shrine is open, Cleave also chains to up to 6 nearby enemies within 10 blocks. Cooldown: `cleaveCooldownTicks` (6 s).
- **World Slash (hold Left-click + Right-click):** Release at full charge to unleash one massive slash up to 192 blocks forward. Cooldown: `worldCooldownTicks` (75 s default).
- **Crimson Shrine (Sneak + Right-click):** Opens an open domain (up to 100 blocks wide) with its own cutscene and music, continuously slashing every enemy inside for `shrineDomainTicks` (30 s). Press **Sneak + Right-click** again to close it early. Cooldown: `shrineCooldownTicks` (180 s default).
- **Terrain:** `rendTerrain`, `cleaveTerrain`, `worldSlashTerrain`, and `shrineTerrain` (all `true`) control whether each move cuts blocks. Turning off **Terrain Damage** blocks all of them. `worldSlashUnbreakable` (off by default) lets World Slash cut bedrock; with it on, a cut through the bottom of the world can drop you into the void.
- **Music & Cameras:** Adjust **Domain BGM** in **K** (`0%` mutes the music while keeping sound effects). Toggle **Crimson Shrine camera**, **Cleave camera**, and **World Slash camera** in **K** → Client.

## Damage Settings in `K`

| Menu name (`K`) | Config key | Default | What it affects |
| --- | --- | --- | --- |
| **Rend / hit** | `rendDamage` | `12` | Opening slashes of the Rend combo when outside the shrine. |
| **Rend in Shrine** | `rendDomainDamage` | `16` | Replaces **Rend / hit** while your Crimson Shrine is open. |
| **Rend finisher** | `rendFinalDamage` | `24` | Final heavy slash at the end of the Rend combo (inside or outside). |
| **Cleave** | `cleaveDamage` | `22` | Main initial hit of Cleave. |
| **Cleave / follow-up** | `pursuitDamage` | `7` | Each automatic follow-up cut that keeps slashing a surviving mob after Cleave. |
| **Cleave / chain** | `chainDamage` | `9` | Chain slash onto up to 6 nearby enemies (within 10 blocks) — **only while the shrine is open**. |
| **World Slash** | `worldSlashDamage` | `1500` | Full-charge World Slash hit. |
| **Shrine / hit** | `shrineDamage` | `6` | Each automatic slash hitting enemies inside the open shrine. |
