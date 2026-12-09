# Ice Domain: the time dome (handoff notes)

Owner request (2026-12-09): after the cutscene, a dome shaped like an upturned bowl closes over the domain. Under it, everything except
players runs on slowed time. A config slider sets the speed: 0 is a full time stop and 1 is normal speed.

## How it works

- `skill/IceTimeDome` holds the shared rules:
  - The dome closes at `startedAt + CUTSCENE_TICKS + DOME_RISE`.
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
- **Visual:** `IceDomainDraw.emitDome` draws a faceted hemisphere that rises from the rim to the crown over `DOME_RISE`. A bright line
  runs along its closing edge, and the dome fades out over the first half of the thaw.

## Not done yet / next

- **Rain** inside the dome still falls. Vanilla weather is drawn per column from the level's tick count, so it needs a weather-render
  mixin, or our own frozen streaks drawn with the vanilla rain kept out of the dome.
- **Block entities** (furnaces, hoppers), fluids, and random ticks are not held.
- **Ports:** the mixins are registered only in the 1.21.1 Fabric and NeoForge jsons. On 1.21.11 and 26.x, the renderer moved to render
  states and `ParticleEngine` changed, so each port needs its own hooks before the mixins are added to its json.
- **Cutscene:** the dome has no camera shot of its own yet. It rises in the player's own view right after the cutscene.

## QA

`tools/ice-qa/IceDomainProbe` throws a diamond and an arrow in under the dome at domain tick 60. It logs
`ICE_QA TIME d=60/120 ... item=... arrow=...`. With scale 0, both positions must be the same at d=60 and d=120.
