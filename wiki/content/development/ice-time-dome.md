---
title: 'Ice Domain: the time dome (handoff notes)'
---

Owner request (2026-12-09): after the cutscene, a dome shaped like an upturned bowl closes over the domain. Under it, everything except
players runs on slowed time. A config slider sets the speed: 0 is a full time stop and 1 is normal speed.

## How it works

- `skill/IceTimeDome` holds the shared rules:
  - The dome is built from the ground up in cutscene shot 8 ("S8 the dome built", `CURTAIN_START`..`CURTAIN_END`; cut to on a white flash, gliding on into the pass), and time is
    held from `startedAt + CURTAIN_END`. The pass (shot 9) glides on from it with no cut.
  - Slowed time (0 < speed < 1) works the Sandevistan way: everything still ticks. `IceTimeMoveMixin` scales `Entity.move` and gravity, and
    `IceTimeProjectileMixin` scales a projectile's speed on entering and gives it back on leaving. `IceTimeArrowMixin` restores the speed
    on hit, for damage. Only a full stop skips ticks.
  - Dying creatures are exempt, so they die instead of hanging there.
  - The region is the bowl above the cast site's height plus the column straight down from its rim, and a skirt wall is drawn there.
  - `due(closed, now, s)` says whether a held thing moves on a given tick. `partial(...)` says how far along its last tick it is drawn.
  - The server and every client count the same game ticks, so they agree without sending packets.
- The slider is `GodWandConfig.SERVER.iceTimeScale`, default 0. It is in the Server tab as `gui.godwand.config.ice_time_scale`.
- **Server:** `IceTimeServerMixin` (`ServerLevel.tickNonPassenger` HEAD) cancels the tick when `IceDomainManager.timeHeld(entity)` is true.
- **Client:**
  - `IceTimeClientMixin` (`ClientLevel.tickNonPassenger`) skips the same ticks.
  - `IceTimeRenderMixin` (`LevelRenderer.renderEntity`) swaps in the slowed partial tick, so slow motion stays smooth.
  - `IceTimeParticleMixin` and `IceParticleAccessor` hold particles in place.
- **Exempt:** players, and any entity that carries a player.
- **Old proximity freeze:** `tickDomainAura` (the slowness effect and the freeze near the caster) now runs only when the scale is 1.
- **Visual:** `IceDomainDraw.emitDome` draws a faceted hemisphere let down from the crown (`curtainDrop`), with a bright falling edge,
  glinting faces, light running up the seams and twinkling corners. It fades out over the first half of the thaw.

## Not done yet / next

- **Rain** inside the dome still falls. Vanilla weather is drawn per column from the level's tick count, so it needs a weather-render
  mixin, or our own frozen streaks drawn with the vanilla rain kept out of the dome.
- **Mob AI** runs at full speed in slowed time (attacks, turning). Sandevistan's MobEntityMixin and LookControlMixin slow those.
- **Block entities** (furnaces, hoppers), fluids, and random ticks are not held.
- **Ports:** the mixins are registered only in the 1.21.1 Fabric and NeoForge jsons. On 1.21.11 and 26.x, the renderer moved to render
  states and `ParticleEngine` changed, so each port needs its own hooks before the mixins are added to its json.
- **Cutscene:** the dome has no camera shot of its own yet. It rises in the player's own view right after the cutscene.

## QA

`tools/ice-qa/IceDomainProbe` throws a diamond and an arrow in under the dome at domain tick 60. It logs
`ICE_QA TIME d=60/120 ... item=... arrow=...`. With scale 0, both positions must be the same at d=60 and d=120.
