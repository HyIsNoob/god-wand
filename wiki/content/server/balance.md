---
title: 'Spell balance settings'
---

Edit `config/godwand-server.json`, then restart the world or server. Older valid files automatically gain these options without losing existing choices. Server settings decide damage and cooldowns; K only changes your own graphics and wand appearance.

## Cooldowns

Values are in ticks: **20 ticks = 1 second**. Lists run from charge level 1 to the highest charge level. Set an entry to 0 for no cooldown. The existing cooldownMultiplier still scales each value.

| Setting                  | Default          | Applies to              |
| ------------------------ | ---------------- | ----------------------- |
| spatialPathCooldownTicks | 20               | Path on/off             |
| singularityCooldownTicks | [60,120,200]     | Singularity levels 1–3  |
| earthDrillCooldownTicks  | [80,140,220,320] | Earth Drill levels 1–4  |
| stoneCannonCooldownTicks | [40,80,140,220]  | Stone Cannon levels 1–4 |
| supernovaCooldownTicks   | 900              | Supernova               |
| atomicCooldownTicks      | 1200             | Atomic                  |
| fugaCooldownTicks        | 1200             | Fuga                    |
| gateCooldownTicks        | 1200             | Silent Gate             |

Each skill has its own cooldown per player. Changing skills lets you cast another ready skill; changing wands does not reset the timers. The skill wheel shows each cooldown separately. Singularity can still be collapsed while its cooldown is running. Charge durations and cinematic timing are unchanged.

On upgrade, values that exactly match the old stock cooldowns receive the new defaults once. Custom cooldowns, all damage settings and unknown modpack options stay untouched.

## Damage

Some spells hit repeatedly or lose damage with distance. Their settings multiply the existing damage instead of replacing all those hits with one fixed number. **1 keeps the current damage, 2 doubles it, 0 disables it.** The global damageMultiplier is applied once afterward. Physics and visual strength do not change when you adjust damage.

| Setting                             | Default   | Applies to                                                                                                |
| ----------------------------------- | --------- | --------------------------------------------------------------------------------------------------------- |
| singularityDamageMultipliers        | [1,1,1]   | Collapse and burial damage, levels 1–3                                                                    |
| earthDrillDamageMultipliers         | [1,1,1,1] | Gathering, drill and final slam damage, levels 1–4                                                        |
| stoneCannonDamageMultipliers        | [1,1,1,1] | Direct and nearby blast damage, levels 1–4                                                                |
| supernovaDamageMultiplier           | 1         | Core and explosion damage                                                                                 |
| supernovaInstantKillHealthThreshold | 50        | Enemies with this maximum health or less can be killed outright;0 disables this rule                      |
| atomicDamage                        | 9999      | Atomic center damage before distance falloff                                                              |
| atomicShockwaveDamage               | 15        | Each successful outer wave hit                                                                            |
| fugaDamage                          | 9999      | Fuga main blast damage, scaled by damageMultiplier                                                        |
| fugaShockwaveDamageMultiplier       | 0.08      | Shockwave damage multiplier applied to fugaDamage and damageMultiplier. Set 0 to disable shockwave damage |
| fugaIgniteEntities                  | true      | Whether the shockwave sets targets on fire                                                                |
| fugaShockwaveKnockback              | true      | Whether the shockwave pushes targets                                                                      |
| fugaSlowness                        | true      | Whether targets under the sphere are slowed                                                               |

Silent Gate:

| Setting          | Default   | Effect                                                                                                                     |
| ---------------- | --------- | -------------------------------------------------------------------------------------------------------------------------- |
| gateBeamDamage   | 80        | Each beam, scaled by damageMultiplier. The kill beam deals 6 times this                                                    |
| gateTargetMode   | "hostile" | "hostile" hits monsters only; "all" also hits animals and other players (not your pets, not creative players)              |
| gateTargetRadius | 160       | Range in blocks around the caster in which targets are found (8–256)                                                       |
| gateBarrageTicks | 400       | Length of the barrage after the command (60–600; 20 ticks = 1 second)                                                      |
| gateWaitTicks    | 139       | How long the opened gate waits for your command before it fires by itself (40–1200; 139 = 6.95 s, the length of the music) |
| gateSkyCircles   | 220       | Number of small circles that fire (8–256); fewer is lighter on slow computers                                              |

Fuga gameplay effects are capped by fugaTerrainRadius around the impact column. These settings control gameplay while its VFX remain available. See [terrain configuration](/server/terrain) for an entirely harmless Fuga preset.

Spatial Path has no separate spell damage to tune. Its shield keeps normal projectile behavior.

To reduce Supernova damage for all enemies, lower its multiplier **and set supernovaInstantKillHealthThreshold to 0**. Setting its multiplier to 0 also disables instant kills.

Example: this makes level 1 Singularity harmless, gives levels 2/3 half damage, and gives Earth Drill increasing cooldowns:

```json
{
  "singularityDamageMultipliers": [0, 0.5, 0.5],
  "earthDrillCooldownTicks": [20, 40, 60, 80],
  "supernovaDamageMultiplier": 0.5,
  "supernovaInstantKillHealthThreshold": 0
}
```

Merge those keys into your file; do not replace your other settings. Missing list entries keep their defaults. Invalid list lengths are corrected; damage multipliers are limited to 0–1000, cooldowns to 0–72000 ticks, and non-finite values fall back to defaults. Existing terrain options remain separate.

## Normal attacks

The wand deals **5 attack damage** at full attack charge before armor, enchantments and other modifiers. All three appearances have the same damage. The appearance menu stays cosmetic, so choosing a different look cannot change server combat rules.

## Supported versions

These settings are shared by all ten supported 1.4.0 builds: Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1, Fabric/NeoForge 1.21.11, Fabric/NeoForge 26.1.2 and Fabric/NeoForge 26.3. See the root README for the release matrix and docs/SHARED_SOURCES.md for source ownership.

Automated checks cover config migration, missing/invalid tier arrays, global and tier scaling, zero damage/cooldown, minimum positive cooldown, the five-damage melee attribute and damage/cooldown call-site parity. Build checks do not replace in-game or multiplayer testing.
