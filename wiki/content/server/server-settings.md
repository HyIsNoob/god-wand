---
title: 'Server settings'
---

[Open the configuration builder](/server/config-builder).

On a server, lives in the server's `config/` folder; in single-player, in the game's `config/` folder (reopening a single-player world picks up edits). Existing files automatically receive new keys while preserving custom values.

## General (5 keys)

- `cooldownDefaultsVersion`: default `4`, range `int` - Internal migration version flag.
- `cooldownMultiplier`: default `1.0`, range `0.1` to `10.0` - Multiplies every skill cooldown at once.
- `damageMultiplier`: default `1.0`, range `0.0` to `100.0` - Multiplies spell damage for every skill at once.
- `dimensionBlacklist`: default `[]`, range `String[]` - Dimension IDs where the wand cannot be used.
- `disabledSkills`: default `[]`, range `String[]` (skill IDs: `spatial_path`, `singularity`, `earth_drill`, `supernova`, `stone_cannon`, `atomic`, `fuga`, `silent_gate`, `purple`, `block_dominion`, `sword_rain`, `ice_domain`, `crimson_shrine`, `enuma_elish`, `ki`; also accepts regular display names like `"I am Atomic"`, `"Block Dominion"`, `"Sword Rain"`, `"Ice Domain"`, case-insensitive) - Turns specific skills off server-wide (server config only, not in the K menu), e.g. `["fuga", "atomic"]` or `["Ice Domain"]`. Warns in the server log if a name is misspelled. Disabled skills are hidden from the skill wheel, cannot be selected or cast, and show a notice that the skill is turned off on the server. Wands currently set to a disabled skill automatically switch to an enabled skill (admin-locked wands keep their lock). Listing all 15 skills is ignored so wands never become unusable.

## Terrain and Safety (4 keys)

- `terrainDamage`: default `true`, range `boolean` - Master switch. When `false`, no skill breaks or lifts blocks (including Earth Drill/Supernova block lift and Singularity block pulling), and Block Dominion enters Safe Mode (summoning temporary blocks without breaking or taking world blocks). Spatial Path's auto-restoring path still works. When `true`, each skill's own switch decides.
- `protectTeammates` (`true`) — Skip teammates from Minecraft `/team` and FTB Teams for targeting and direct damage. Terrain can still break under allies. Turning this off still respects PvP and vanilla friendly fire. `/godwand config protectTeammates true|false` (OP 4)
- `pvp`: default `true`, range `boolean` - Whether spells can hurt or push other players. Caster is never hurt.
- `spellTargets`: default `"no_pets"`, values `"no_pets"` | `"all"` | `"hostile"` - Controls who spells hurt and push/pull. `"no_pets"` spares tamed animals and leashed mobs (named mobs, villagers, golems, armor stands and other mobs are still hit); `"all"` hits everything; `"hostile"` hits monsters only. Other players follow `pvp`.

## 1. Spatial Path (1 key)

- `spatialPathCooldownTicks`: default `20` (1.0 s), range `0` to `72000` ticks - Toggle cooldown.

## 2. Singularity (2 keys)

- `singularityCooldownTicks`: default `[60, 120, 200]` (3s, 6s, 10s), range `int[3]` each `0` to `72000` ticks - Cooldown per charge tier.
- `singularityDamageMultipliers`: default `[1.0, 1.0, 1.0]`, range `float[3]` each `0.0` to `1000.0` - Damage multiplier per tier.

## 3. Earth Drill (4 keys)

- `earthDrillCooldownTicks`: default `[80, 140, 220, 320]` (4s, 7s, 11s, 16s), range `int[4]` each `0` to `72000` ticks - Cooldown per charge tier.
- `earthDrillDamageMultipliers`: default `[1.0, 1.0, 1.0, 1.0]`, range `float[4]` each `0.0` to `1000.0` - Damage multiplier per tier.
- `earthDrillTerrainDamage`: default `true`, range `boolean` - Permanent crater and lava placement (requires `terrainDamage: true`).
- `earthDrillBlockLift`: default `true`, range `boolean` - Lift real blocks to form the spinning drill (requires `terrainDamage: true`).

## 4. Supernova (7 keys)

- `supernovaCooldownTicks`: default `900` (45.0 s), range `0` to `72000` ticks - Cooldown.
- `supernovaDamageMultiplier`: default `1.0`, range `0.0` to `1000.0` - Damage multiplier.
- `supernovaInstantKillHealthThreshold`: default `50.0`, range `0.0` to `1,000,000.0` - Mobs with max HP <= this are executed (0 disables).
- `supernovaTerrainDamage`: default `true`, range `boolean` - Permanent crater carving (requires `terrainDamage: true`).
- `supernovaBlockLift`: default `true`, range `boolean` - Peel ground blocks into black hole (requires `terrainDamage: true`).
- `supernovaTerrainRadius`: default `120`, range `16` to `180` blocks - Horizontal crater radius.
- `supernovaMaxDisplays`: default `1800`, range `0` to `1800` - Max orbiting floating blocks (0 disables for max FPS).

## 5. Stone Cannon (3 keys)

- `stoneCannonCooldownTicks`: default `[40, 80, 140, 220]` (2s, 4s, 7s, 11s), range `int[4]` each `0` to `72000` ticks - Cooldown per charge tier.
- `stoneCannonDamageMultipliers`: default `[1.0, 1.0, 1.0, 1.0]`, range `float[4]` each `0.0` to `1000.0` - Damage multiplier per tier.
- `stoneCannonTerrainDamage`: default `true`, range `boolean` - Impact block destruction (requires `terrainDamage: true`).

## 6. I am Atomic (5 keys)

- `atomicCooldownTicks`: default `1200` (60.0 s), range `0` to `72000` ticks - Cooldown starting at detonation.
- `atomicDamage`: default `9999.0`, range `0.0` to `1,000,000.0` - Center damage.
- `atomicShockwaveDamage`: default `15.0`, range `0.0` to `1,000,000.0` - Outer ground shockwave damage.
- `atomicTerrainDamage`: default `true`, range `boolean` - Crater excavation and fluid clearing (requires `terrainDamage: true`).
- `atomicTerrainRadius`: default `98`, range `0` to `98` blocks - Maximum crater radius.

## 7. Fuga (8 keys)

- `fugaCooldownTicks`: default `1200` (60.0 s), range `0` to `72000` ticks - Cooldown starting at arrow release.
- `fugaDamage`: default `9999.0`, range `0.0` to `1,000,000.0` - Core meteor and fire pillar damage.
- `fugaShockwaveDamageMultiplier`: default `0.08`, range `0.0` to `1000.0` - Shockwave damage share of `fugaDamage`.
- `fugaIgniteEntities`: default `true`, range `boolean` - Whether blast and shockwave ignite entities.
- `fugaShockwaveKnockback`: default `true`, range `boolean` - Whether shockwave pushes enemies back.
- `fugaSlowness`: default `true`, range `boolean` - Whether enemies under the falling meteor are slowed.
- `fugaTerrainDamage`: default `true`, range `boolean` - Crater excavation (requires `terrainDamage: true`).
- `fugaTerrainRadius`: default `48`, range `0` to `64` blocks - Maximum crater and effect radius.

## 8. Silent Gate (9 keys)

- `gateCooldownTicks`: default `1200` (60.0 s), range `0` to `72000` ticks - Cooldown after barrage ends.
- `gateBeamDamage`: default `80.0`, range `0.0` to `1,000,000.0` - Damage per light beam (final golden beam deals 6x).
- `gateTargetMode`: default `"hostile"`, values `"hostile"` | `"all"` - Which creatures the gate aims at.
- `gateTargetRadius`: default `160`, range `8` to `256` blocks - Target search radius around caster.
- `gateBarrageTicks`: default `400` (20.0 s), range `60` to `600` ticks - Barrage duration.
- `gateWaitTicks`: default `139` (~7.0 s), range `40` to `1200` ticks - Standby wait time for right-click command.
- `gateSkyCircles`: default `220`, range `8` to `256` - Number of sky magic circles.
- `gateTerrainDamage`: default `true`, range `boolean` - Small craters on beam hits (requires `terrainDamage: true`).
- `gateCraterRadius`: default `3`, range `0` to `6` blocks - Crater radius per beam.

## 9. Purple (27 keys)

- `blueCooldownTicks`: default `60` (3.0 s), range `0` to `72000` ticks - Blue cooldown starting when Blue disappears.
- `redCooldownTicks`: default `80` (4.0 s), range `0` to `72000` ticks - Red cooldown starting when Red fires.
- `purpleCooldownTicks`: default `1200` (60.0 s), range `0` to `72000` ticks - Full Purple locks Blue and Red for this entire time; Small Purple and Purple sphere lock both for 1/4 of this value (default 300 ticks / 15 s).
- `blueReadyDamage`: default `50.0`, range `1.0` to `1,000,000.0` - Real damage Blue must deal (overkill excluded) to turn ready.
- `blueReadyKills`: default `3`, range `1` to `1000` - Mob kills Blue needs to turn ready.
- `blueCoreDamage`: default `20.0`, range `0.0` to `1,000,000.0` - Damage every 5 ticks (0.25 s) inside Blue's 3-block core.
- `bluePullRadius`: default `8`, range `2` to `16` blocks - Pull radius for creatures.
- `blueEatRadius`: default `5`, range `0` to `8` blocks - Terrain block eating radius.
- `blueChargeTicks`: default `160` (8.0 s), range `20` to `600` ticks - Max hold time for Blue.
- `blueAnchorTicks`: default `160` (8.0 s), range `20` to `1200` ticks - Time an anchored ready Blue floats in place.
- `redChargeTicks`: default `50` (2.5 s), range `10` to `200` ticks - Hold time for Red to reach full charge.
- `redDamage`: default `500.0`, range `0.0` to `1,000,000.0` - Full-charge Red damage (partial charge scales 20%-100%).
- `redRange`: default `100`, range `8` to `160` blocks - Max flight range of Red.
- `redTunnelRadius`: default `2`, range `0` to `4` blocks - Radius of Red's flight tunnel.
- `redCraterRadius`: default `5`, range `0` to `8` blocks - Radius of Red's impact/end crater.
- `purpleRadius`: default `48`, range `0` to `64` blocks - Full Purple crater sphere radius (damage reaches 1.5x = 72 blocks).
- `purpleDamage`: default `9999.0`, range `0.0` to `1,000,000.0` - Full Purple detonation damage (and base for Small Purple / Purple sphere).
- `blueTerrainDamage`: default `true`, range `boolean` - Lets Blue eat terrain blocks (requires `terrainDamage: true`).
- `redTerrainDamage`: default `true`, range `boolean` - Lets Red carve tunnel and crater (requires `terrainDamage: true`).
- `purpleTerrainDamage`: default `true`, range `boolean` - Lets Purple, Small Purple and Purple sphere erase terrain, lift ground chunks and stain the crater (requires `terrainDamage: true`).
- `smallPurple`: default `true`, range `boolean` - Enables Small Purple when Red hits an unready Blue or partial Red hits Blue; off means Red passes by.
- `smallPurpleStrength`: default `1.0`, range `>= 0.0` (float) - Scales Small Purple crater/damage and Purple sphere damage.
- `purpleAssist`: default `2.0`, range `>= 0.0` blocks (float) - Extra catch distance a ready Blue reaches out for a passing Red.
- `purpleNeedsFullRed`: default `true`, range `boolean` - Full Purple requires a fully charged Red (false allows any Red into a ready Blue).
- `horizonCooldownTicks` [New in 1.10.0]: default `1800` (90.0 s), range `0` to `72000` ticks - Event Horizon cooldown.
- `horizonDomainTicks` [New in 1.10.0]: default `400` (20.0 s), range `100` to `7200` ticks - How long Event Horizon holds enemies after it opens.
- `horizonDamage` [New in 1.10.0]: default `0.0`, range `0.0` to `5000.0` - Damage per second to held enemies inside Event Horizon (`0` = none).

## 10. Block Dominion (11 keys)

- `blockDominionCooldownTicks`: default `80` (4.0 s), range `0` to `72000` ticks - Cooldown after turning Block Dominion off, dive-landing, or wing flight expiry.
- `blockDominionCapacity`: default `48`, range `4` to `96` blocks - Maximum number of orbiting blocks you can control at once.
- `blockDominionDamage`: default `45.0`, range `0.0` to `1,000,000.0` - Base damage for fired blocks, Hero Landing, Meteor Dive, wing slashes, and Monolith Cage.
- `blockDominionBlastRadius`: default `2.5`, range `0.0` to `16.0` blocks - Splash damage radius when fired blocks hit.
- `blockDominionCraterRadius`: default `1.8`, range `0.0` to `8.0` blocks - Crater radius when fired blocks hit (requires `terrainDamage` and `blockDominionTerrainDamage` enabled).
- `blockDominionProjectileSpeed`: default `3.2`, range `0.5` to `10.0` - Flight speed of fired blocks.
- `blockDominionTerrainDamage`: default `true`, range `boolean` - When `false`, enters Safe Mode: summons temporary blocks without taking or breaking any world blocks, leaves no craters, and vanishes cleanly when turned off.
- `blockDominionWingMaxTicks` [New in 1.8.0]: default `0` (unlimited), range `0` to `72000` ticks - Max continuous Block Wings flight duration before auto-folding wings and triggering cooldown.
- `blockDominionWingMaxSpeedBps` [New in 1.10.0]: default `62.0`, range `20.0` to `100.0` blocks/s - Scales Block Wings top hover, boost, and glide flight speed (also tunable via `/godwand config wingMaxSpeed`).
- `blockDominionLandingCooldown` [New in 1.8.0]: default `true`, range `boolean` - Starts Block Dominion cooldown immediately when slamming down from Block Wings (Meteor Dive or Hero Landing).
- `blockDominionAllowUnbreakable` [New in 1.8.1]: default `false`, range `boolean` - Allows Block Dominion to lift and throw Bedrock, Barriers, and other unbreakable full blocks (off by default to keep normal Survival worlds safe).

## 11. Sword Rain (10 keys - New in 1.8.0)

- `swordCooldownTicks` [New in 1.8.0]: default `1200` (60.0 s), range `0` to `72000` ticks - Cooldown after Sword Rain finishes.
- `swordDamage` [New in 1.8.0]: default `40.0`, range `0.0` to `1,000,000.0` - Damage per spirit sword during the storm barrage.
- `swordFinisherDamage` [New in 1.8.0]: default `9999.0`, range `0.0` to `1,000,000.0` - Damage of the colossal 開天 (Heaven-Cleaving Blade) finisher.
- `swordFinisherRadius` [New in 1.8.0]: default `24`, range `0` to `48` blocks - Impact blast and crater radius of the finisher.
- `swordTargetMode` [New in 1.8.0]: default `"hostile"`, values `"hostile"` | `"all"` - Which creatures the sword storm aims at (still respects `spellTargets` and `pvp` on hit).
- `swordTargetRadius` [New in 1.8.0]: default `224`, range `8` to `256` blocks - Target search radius around the caster.
- `swordWaitTicks` [New in 1.8.0]: default `139` (~7.0 s), range `40` to `1200` ticks - Standby wait time for your right-click command before launching automatically.
- `swordSkySwords` [New in 1.8.0]: default `1200`, range `500` to `1300` - Total golden spirit swords summoned in the sky (lower for smoother FPS).
- `swordTerrainDamage` [New in 1.8.0]: default `true`, range `boolean` - Allows Sword Rain craters and the blazing ground fissure (requires `terrainDamage: true`).
- `swordFissureLength` [New in 1.8.0]: default `160`, range `8` to `160` blocks - Length of the blazing ground fissure carved by the finisher.

## 12. Ice Domain (18 keys - New in 1.9.0)

- `iceCooldownTicks` [New in 1.9.0]: default `2400` (120.0 s), range `0` to `72000` ticks - Cooldown after Ice Domain ends.
- `iceDomainRadiusBlocks` [New in 1.9.0]: default `160`, range `32` to `256` blocks - Radius of the crystalline Ice Domain and Time Dome.
- `iceDomainTicks` [New in 1.9.0]: default `1200` (60.0 s), range `100` to `7200` ticks - Maximum active duration of Ice Domain.
- `iceFreezeTicks` [New in 1.9.0]: default `300` (15.0 s), range `40` to `2400` ticks - Duration targets stay frozen when hit by Ice Domain moves.
- `iceNearFreezeBlocks` [New in 1.9.0]: default `4`, range `0` to `16` blocks - Close-range frost radius around the caster inside the domain (`0` disables).
- `iceTimeScale` [New in 1.9.0]: default `0.0`, range `0.0` to `1.0` - Time speed inside the Time Dome (`0.0` = full Time Stop, `1.0` = normal speed; tunable live in K).
- `iceThawTicks` [New in 1.9.0]: default `60` (3.0 s), range `10` to `600` ticks - Smooth thaw duration when the domain ends.
- `iceWeakTicks` [New in 1.9.0]: default `200` (10.0 s), range `0` to `2400` ticks - Weakness duration applied after a target thaws (`0` disables).
- `iceTerrainDamage` [New in 1.9.0]: default `true`, range `boolean` - Allows Frost Lance craters, Slash cuts, and permanent crystal clusters (requires `terrainDamage: true`).
- `icePermanentClusters` [New in 1.9.0]: default `5`, range `0` to `12` - Number of permanent crystal clusters left behind after the domain ends (when terrain damage is on).
- `iceMovesWithoutDomain` [New in 1.9.0]: default `true`, range `boolean` - Allows Frost Lance, Slash, and Frost Aura to be cast outside an active Ice Domain.
- `iceDiveCooldownTicks` [New in 1.9.0]: default `80` (4.0 s), range `0` to `1200` ticks - Cooldown for Frost Lance (Left-click).
- `iceDiveDamage` [New in 1.9.0]: default `24.0`, range `0.0` to `1,000,000.0` - AoE impact damage of Frost Lance.
- `iceAuraRadius` [New in 1.9.0]: default `16`, range `4` to `48` blocks - Reach radius of Frost Aura waves (Hold Right-click).
- `iceAuraDamage` [New in 1.9.0]: default `2.0`, range `0.0` to `1,000,000.0` - Damage per Frost Aura pulse (5 pulses/sec).
- `iceAuraCooldownTicks` [New in 1.9.0]: default `120` (6.0 s), range `0` to `1200` ticks - Cooldown after releasing Frost Aura.
- `iceSlashCooldownTicks` [New in 1.9.0]: default `400` (20.0 s), range `0` to `2400` ticks - Cooldown for Slash (Sneak + Left-click).
- `iceSlashDamage` [New in 1.9.0]: default `40.0`, range `0.0` to `1,000,000.0` - Damage dealt by Slash (shatters already-frozen targets).

## 13. Crimson Shrine (17 keys - New in 1.10.0)

- `rendDamage` (**Rend / hit**): default `12.0`, range `0.0` to `5000.0` - Opening slashes of the Rend combo outside the shrine.
- `rendDomainDamage` (**Rend in Shrine**): default `16.0`, range `0.0` to `5000.0` - Replaces `rendDamage` for the opening Rend slashes while your shrine is open.
- `rendFinalDamage` (**Rend finisher**): default `24.0`, range `0.0` to `5000.0` - Final heavy slash at the end of the Rend combo (inside or outside the shrine).
- `rendCooldownTicks`: default `80` (4.0 s), range `0` to `1200` ticks - Rend combo cooldown.
- `cleaveDamage` (**Cleave**): default `22.0`, range `0.0` to `5000.0` - Main initial Cleave slash damage.
- `pursuitDamage` (**Cleave / follow-up**): default `7.0`, range `0.0` to `5000.0` - Each automatic follow-up cut that keeps juggling and slashing a surviving mob after Cleave.
- `chainDamage` (**Cleave / chain**): default `9.0`, range `0.0` to `5000.0` - Chain slash onto up to 6 nearby enemies within 10 blocks (**only triggers while your shrine is open**).
- `cleaveCooldownTicks`: default `120` (6.0 s), range `0` to `1200` ticks - Cleave cooldown.
- `worldSlashDamage` (**World Slash**): default `1500.0`, range `0.0` to `50000.0` - Full-charge World Slash damage (reaches up to 192 blocks).
- `worldCooldownTicks`: default `-1` (75.0 s), range `-1` to `72000` ticks - World Slash cooldown (`-1` uses the built-in 75 s default).
- `shrineDamage` (**Shrine / hit**): default `6.0`, range `0.0` to `5000.0` - Each automatic slash hitting every enemy inside the open shrine.
- `shrineDomainTicks`: default `600` (30.0 s), range `100` to `7200` ticks - How long the shrine stays open.
- `shrineCooldownTicks`: default `-1` (180.0 s), range `-1` to `72000` ticks - Shrine cooldown (`-1` uses the built-in 180 s default).
- `rendTerrain`: default `true`, range `boolean` - Rend can cut blocks.
- `cleaveTerrain`: default `true`, range `boolean` - Cleave can cut blocks.
- `worldSlashTerrain`: default `true`, range `boolean` - World Slash can cut blocks.
- `worldSlashUnbreakable`: default `false`, range `boolean` - World Slash also cuts bedrock and other unbreakable blocks.
- `shrineTerrain`: default `true`, range `boolean` - Shrine slashes can cut blocks.

## Enuma Elish

- `enumaCooldownTicks` (`1800`) — Cooldown in ticks (90 s)
- `enumaLength` (`240`) — Range in blocks
- `enumaWidth` (`112`) — Maximum width in blocks
- `enumaDamage` (`84`) — Damage per hit
- `enumaFinalDamage` (`360`) — Collapse damage
- `enumaTerrain` (`true`) — Allow terrain destruction when `terrainDamage` is enabled
- `enumaTerrainBudget` (`8192`) — Block budget per tick. Zero disables carving

## Radiant Ki

- `kiTeleportRange` (`192`, `8` to `256`) — Flash Step range in blocks
- `kiBeamDamage` (`60`, `0` to `50000`) — Ki Wave damage per hit
- `kiBeamTerrain` (`true`) — Ki Wave breaks terrain when `terrainDamage` is enabled
- `kiTeleportCooldownTicks` (`0`, `0` to `72000`) — Flash Step cooldown
- `kiBeamCooldownTicks` (`0`, `0` to `72000`) — Ki Wave cooldown, counted from the end of the beam
- `instinctTicks` (`1200`) — How long Silver Sense lasts (60 s). `0` keeps it on until you press LMB + RMB again. Other values are kept between `100` and `72000`
- `instinctCooldownTicks` (`1200`, `0` to `72000`) — Silver Sense cooldown (60 s)
- `instinctDodgePlayers` (`true`) — Silver Sense also dodges other players. When `false`, their hits and skills can affect you
- `instinctDodgeKill` (`true`) — Silver Sense also dodges `/kill`, from the start of the awakening
- `kiBombDamage` (`1200`, `0` to `50000`) — World Sphere damage
- `kiBombRadius` (`20`, `4` to `48`) — World Sphere damage radius in blocks. The crater is wider, about 58 blocks by default
- `kiBombTerrain` (`true`) — World Sphere breaks terrain when `terrainDamage` is enabled
- `kiBombCooldownTicks` (`1800`, `0` to `72000`) — World Sphere cooldown (90 s)
