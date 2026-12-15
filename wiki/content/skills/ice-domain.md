---
title: 'Ice Domain'
---

Found on **Page 2 of the Skill Wheel**. Unfolds a `iceDomainRadiusBlocks` (160-block) crystalline realm with its own cutscene, soundtrack, and looping ambience:

- **Time Dome (`Sneak + Right-click`):** Casts (or ends early) the 160-block dome lasting `iceDomainTicks` (60 s / 1200 ticks). Inside, `iceTimeScale` (`0.0` default full Time Stop .. `1.0` normal speed, tunable live in `K`) stops or slows mobs, other players (movement + turning), arrows, thrown projectiles, weather, and particles (`600` FIFO cap Full / `200` Lite). Held targets shiver with an ice-blue tint, dying mobs finish dying cleanly, and undead do not burn under the domain's night sky. Temporary frost thaws cleanly back to the original blocks via a crash-safe persistent journal; optional permanent ice clusters (`icePermanentClusters` = 5) remain when terrain damage is enabled.
- **Frost Lance (`Left-click`):** Forms an overhead crystal lance that plunges onto the target, dealing `iceDiveDamage` (24.0) AoE damage, raising frost spikes/crater when terrain damage is on, and freezing hit enemies for `iceFreezeTicks` (15 s / 300 ticks). Cooldown: `iceDiveCooldownTicks` (4 s / 80 ticks).
- **Slash (`Sneak + Left-click`, or `Left-click` while holding Frost Aura):** Draws an ice blade and sheath for a sweeping 100-block cut with a frozen rift and crimson ribbons (`iceSlashDamage` = 40.0), shattering already-frozen targets and slicing terrain cleanly when terrain damage is on (restoring frozen water on thaw). Cooldown: `iceSlashCooldownTicks` (20 s / 400 ticks).
- **Frost Aura (`Hold Right-click`):** Channels pulsing frost waves within `iceAuraRadius` (16 blocks), dealing `iceAuraDamage` (2.0) 5 times/sec, pushing enemies back, and freezing targets after 3 pulses (works midair too). Cooldown: `iceAuraCooldownTicks` (6 s / 120 ticks) on release.
- **Outside-Domain Moves:** By default (`iceMovesWithoutDomain: true`), Frost Lance, Slash, and Frost Aura can also be cast without an active Ice Domain.
- **Cooldown:** `iceCooldownTicks` (120 s / 2400 ticks) after Ice Domain ends.
