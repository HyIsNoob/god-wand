# God Wand · Addon API 8

Install matching God Wand builds on server and clients. Use the matching loader and Minecraft version at compile time. Server public types live in `net.godwand.api`, client-only types in `net.godwand.api.client`. `GodWandApi.API_VERSION` is `8`. API 6 adds Enuma Elish entity casts and `CastPose.ENUMA_ELISH`, API 7 adds `CastPose.KI`. API 8 adds [spell costs and cooldowns](#spell-costs-and-cooldowns-api-8). It is **not** backwards-compatible on the client: see [Flight state](#flight-state-api-8).

## Per-player access

Register a **server-only** predicate once and retain the same instance for removal. This example restricts Purple to the UUIDs in an in-memory set.

```java
private final Set<UUID> permitted = new HashSet<>();
private final SkillGate gate = (player, skill) ->
    skill != GodWandSkill.PURPLE || permitted.contains(player.getUUID());

void start() { GodWandApi.registerSkillGate(gate); }
void stop()  { GodWandApi.unregisterSkillGate(gate); }
```

Update the set on the server thread. A gate runs for every player and skill every tick and also on input. Keep it cheap and side-effect free. Avoid disk, network, world scans and recursive calls to `isSkillAllowed`. A throwing gate allows that check and logs once per registration. Other restrictions still apply.

Use `GodWandApi.isSkillAllowed(player, skill)` on the server thread for the current decision. Server config, the domain filter and **all** registered gates must allow the skill. Equipment, admin wand selection locks, cooldowns and cast prerequisites are checked separately. No gate is required. Entity casts via `castAsEntity` bypass player gates.

Changes take effect on server input immediately. At the next player tick God Wand updates held wands, interrupts newly blocked holds and sends a snapshot only when it changes. The wheel distinguishes locked skills from server-disabled skills. Do not write wand masks directly. Ice follow-ups share `ICE_DOMAIN`. Query `GodWandSkill.values()` on the installed target for available modes.

## Enuma Elish

`GodWandSkill.ENUMA_ELISH` uses mode `13` and the config ID `enuma_elish`. The server checks permission when summoning Ea and throughout the cast. A successful second press emits one cast event. Charging, cancellation and blocked input emit none. If a listener consumes an item used to grant access, maintain permission until the effect finishes or the server can interrupt it.

Progression 1.0.1 and earlier have no card for this ID. Cosmetic swords never invoke the skill.

## Radiant Ki

`GodWandSkill.KI` uses mode `14` and the config ID `ki`. It has no entity cast. Each teleport, beam, Silver Sense activation and World Sphere counts as a cast.

`GodWandClientApi` reports `CastPose.KI` (API 7). The phase is 0 for teleport, 1 beam charge, 2 beam, 3 Silver Sense awakening, 4 dodge, 5 World Sphere and 6 flight. The state is not a cast while Silver Sense only glows, so the character keeps its normal animation. A pose suppressor also turns off the built-in Ki poses.

Progression 1.1.0 and earlier have no card for this ID.

## Cast events

```java
private final GodWandApi.SkillCastListener listener = (level, caster, skill, target) -> {
    if (caster instanceof ServerPlayer player) countCast(player.getUUID(), skill);
};
// On server start
GodWandApi.registerCastListener(listener);
// On server stop
GodWandApi.unregisterCastListener(listener);
```

The callback runs synchronously on commitment. A charged attack counts on fire. Individual activations such as Ice, Purple, and Crimson Shrine sub-actions report their parent skill. Damage ticks and denied inputs do not count. For player input, target is a point one unit along the eye direction. For entity casts it is the supplied target. Keep listeners short and handle your own exceptions.

## Spell costs and cooldowns (API 8)

Everything a mana addon needs: ask before each move, charge for it, end moves that drain over time, and replace the cooldowns. All of it is server-side, runs on the server thread and applies to player casts only. `castAsEntity` ignores these hooks. Without a registered hook nothing changes.

```java
private final CastCheck check = (player, cast) ->
    mana(player) >= cost(cast) ? CastCheck.Result.allow()
                               : CastCheck.Result.deny(Component.literal("Not enough mana"));
private final SpellCastListener listener = (player, cast) -> take(player, cost(cast));
private final CooldownModifier cooldowns = (player, move, configuredTicks) -> 0;

void start() {
    GodWandApi.registerCastCheck(check);
    GodWandApi.registerSpellCastListener(listener);
    GodWandApi.registerCooldownModifier(cooldowns);
}
void stop() {
    GodWandApi.unregisterCastCheck(check);
    GodWandApi.unregisterSpellCastListener(listener);
    GodWandApi.unregisterCooldownModifier(cooldowns);
}

// Every player tick: moves that drain mana while they are on
for (SustainedMove move : SustainedMove.values())
    if (GodWandApi.isActive(player, move) && !drain(player, move)) GodWandApi.stop(player, move);
```

| Hook | When | Rules |
|---|---|---|
| `CastCheck` | The last condition before a move changes anything. | No side effects: another check may still deny, and a held button can ask every tick. All checks must allow. |
| `SpellCastListener` | Once per cast, directly after the check allowed it, in the same tick. | Take the mana here. |
| `CooldownModifier` | Where a configured cooldown is read. | Return the ticks to use, `0` for none. Limited to `0..720000`. Several run in order, each on the last result. |

A hook that throws is logged once and ignored, and so is a check that returns `null`.

**A denied cast** ends as if the player had cancelled it: effects are cleared, nobody stays locked or invulnerable, and no cooldown starts. The optional message goes to the action bar, at most once a second per move. Turning something off is never asked.

**`SkillCastListener` stays as it was** and reports only the skill. Some moves below never fire it. For costs, use `SpellCastListener` alone, or casts are counted twice.

### `SpellCast`

| Field | Meaning |
|---|---|
| `skill`, `move` | What is cast. `move.skill()` is the same skill. |
| `level` | Tier from `1`, or `0` for moves without tiers. |
| `charge` | Strength `0..1`, or `0` for moves that cannot be charged. |
| `boosted` | World Slash with the free token inside the Shrine. |

### Moves

| Skill | `SpellMove` |
|---|---|
| `SPATIAL_PATH` | `SPATIAL_PATH`, `SPATIAL_BRIDGE` |
| `SINGULARITY` | `SINGULARITY` (level 1–3) |
| `EARTH_DRILL` | `EARTH_DRILL` (level 1–4) |
| `SUPERNOVA` | `SUPERNOVA` |
| `STONE_CANNON` | `STONE_CANNON` (level 1–4) |
| `ATOMIC`, `FUGA`, `SILENT_GATE`, `SWORD_RAIN` | one move each, same name |
| `PURPLE` | `BLUE`, `RED` (charge), `HOLLOW_PURPLE` (charge), `HOLLOW_NUKE`, `SMALL_PURPLE` (charge), `EVENT_HORIZON` |
| `BLOCK_DOMINION` | `DOMINION_ON`, `BLOCK_LIFT`, `EARTHEN_SURGE`, `SINGLE_SHOT`, `VOLLEY` (charge), `MONOLITH_CAGE`, `SKY_PILLAR`, `BLOCK_WINGS`, `METEOR_DIVE` (level 1–3, charge), `WING_SLASH` |
| `ICE_DOMAIN` | `TIME_DOME`, `FROST_LANCE`, `ICE_SLASH`, `FROST_AURA` |
| `CRIMSON_SHRINE` | `CRIMSON_SHRINE`, `REND`, `CLEAVE`, `WORLD_SLASH` (boosted) |
| `ENUMA_ELISH` | `ENUMA_ELISH` |
| `KI` | `FLASH_STEP`, `KI_WAVE` (charge), `SILVER_SENSE`, `SILVER_STRIKE` (charge), `WORLD_SPHERE` |

Later versions may add moves, so give a `switch` a `default` branch.

- **Two-step skills** (Atomic, Fuga, Silent Gate, Sword Rain, Enuma Elish) ask when they are loosed, not when their scene opens.
- **`SPATIAL_BRIDGE`** brings the path along if it was off. That is one cast.
- **`HOLLOW_NUKE` and `SMALL_PURPLE`** are asked while a Red flies into a Blue. The player is the owner of the Blue. Denied, the Red passes that Blue and hits as a normal Red.
- **`REND`, `SINGLE_SHOT` and `BLOCK_LIFT`** are asked for every cut, shot and lift. A denied shot ends the burst.
- **`METEOR_DIVE`** is asked at the impact, because its level still grows during the fall. Denied, it is a safe landing.
- **`WING_SLASH`** is asked once per target hit.
- **`FLASH_STEP`** is asked when the player leaves, a few ticks after letting go of the button.

### Cooldowns

The modifier gets the ticks from the server configuration, `cooldownMultiplier` included. For Volley and Meteor Dive the game scales or starts the cooldown from your result as usual. Short locks that belong to an animation stay, even at `0`: 10 ticks after Volley and Hollow Purple, 8 or 4 ticks between Flash Steps, Frost Lance after Ice Slash, the closing of the Time Dome, and the delay after a cancelled World Slash.

### Sustained moves

`GodWandApi.isActive(player, move)` and `GodWandApi.stop(player, move)` take a `SustainedMove`: `SPATIAL_PATH`, `SPATIAL_BRIDGE`, `WING_GLIDE`, `WING_BOOST`, `FROST_AURA`, `TIME_DOME`, `SILVER_SENSE`, `CRIMSON_SHRINE`, `EVENT_HORIZON`.

`stop` ends the move the normal way, without asking gate, check or cooldown, and returns `true` if it was on. The cooldown a move starts when it ends still starts, through the modifier.

- Stopping `SPATIAL_PATH` also ends the bridge. Stopping the bridge keeps the path.
- Stopping `WING_GLIDE` returns to hovering. The wings stay open.
- Stopping `WING_BOOST` lasts until the player lets go of the boost key. The wings stay open.
- `SILVER_SENSE` counts as active after its awakening scene, which cannot be cut short.

## Companion / LivingEntity Cast API

Any server-side `LivingEntity` (such as a Touhou Little Maid or custom companion) can invoke God Wand skills through `GodWandApi.castAsEntity(...)`. All skills except `SPATIAL_PATH` support entity casting (`skill.supportsEntityCast() == true`), including **`CRIMSON_SHRINE`** and **`PURPLE`** (with **Event Horizon**).

### Sub-Action IDs (`CastOptions`)

| Skill | Constant | ID | Notes |
|---|---|---:|---|
| `CRIMSON_SHRINE` | `CastOptions.CRIMSON_DOMAIN_CAST` | `0` | Opens Crimson Shrine (ultimate). Rejected (`false`) if already active. |
| `CRIMSON_SHRINE` | `CastOptions.CRIMSON_REND` | `1` | 5-step Rend combo toward target; works inside and outside Shrine. |
| `CRIMSON_SHRINE` | `CastOptions.CRIMSON_CLEAVE` | `2` | Collision-checked dash + Cleave shot (+ pursuit / domain chain). |
| `CRIMSON_SHRINE` | `CastOptions.CRIMSON_WORLD_SLASH` | `3` | Self-charged World Slash then 192-block release; uses Shrine token when active. |
| `PURPLE` | `CastOptions.PURPLE_SHOT` | `0` | Hollow Purple beam shot (unchanged). |
| `PURPLE` | `CastOptions.PURPLE_RED` | `1` | Reversal Red projectile + blast (unchanged). |
| `PURPLE` | `CastOptions.PURPLE_NUKE` | `2` | Full Hollow Purple detonation (unchanged). |
| `PURPLE` | `CastOptions.PURPLE_SMALL` | `3` | Small Purple burst (unchanged). |
| `PURPLE` | `CastOptions.PURPLE_BLUE` | `4` | Lapse Blue gravity orb (unchanged). |
| `PURPLE` | `CastOptions.PURPLE_EVENT_HORIZON` | `5` | Opens Event Horizon (ultimate). Rejected (`false`) if already active or overlapping. |
| `ICE_DOMAIN` | `CastOptions.ICE_DOMAIN_CAST` / `ICE_LANCE` / `ICE_AURA` / `ICE_SLASH` | `0..3` | Unchanged from API v4. |

### Enuma Elish (API 6)

`castAsEntity(caster, GodWandSkill.ENUMA_ELISH, target, options)` runs the whole spell and returns `true` only if it started. It refuses players, passengers, casters frozen or held by another skill, and a caster that is already casting.

| Tick | What happens |
|---:|---|
| `0` | The sword rises. The aim follows the target. If the target dies or leaves, its last position is used. |
| `190–318` | The caster is lifted up to 5 blocks where there is room. |
| `294–354` | Eligible targets within 21 blocks are pulled in. |
| `360` | Fires on its own. The direction is fixed from here. `chargeLevel`, `skipWaitPhase` and `subAction` have no effect. |
| `383` | The beam leaves the sword. The final burst lands 166 ticks later. |
| `601` | The caster is back on the ground and the cast ends (30 seconds in all). |

- `isEntityCasting(caster)` is `true` from tick `0` to `601`. `cancelEntityCast(caster)` works at any point and clears the sword, beam and sound for every viewer at once.
- The cast also ends when the caster dies, unloads, changes dimension, mounts something, is moved more than 2 blocks by something else, or when the skill or dimension gets disabled. No `NoGravity` flag is left behind and the lift causes no fall damage. Pause follow, wander and teleport-to-owner behavior while `isEntityCasting` is `true`.
- Damage, kills and the charge pull belong to the caster. `DamageFilter`, `spellTargets`, PvP and Protect Teammates apply to both damage and pull. An `OwnableEntity` follows its owner's PvP rules.
- Blocks break only if `options.allowTerrainDamage()`, `terrainDamage` and `enumaTerrain` are all on **and** the caster is an `OwnableEntity` whose owner is a player in the same level. Claims, `mayInteract` and break events are then checked as that owner. With no such player nothing is broken.
- Viewers see the sword and beam and hear the sound. A mob's cast never takes their camera, controls or HUD.

### Domain Lifecycle & Closing

- `GodWandApi.hasActiveCrimsonShrine(LivingEntity caster)` — `true` from successful Shrine opening until the Shrine finishes/closes.
- `GodWandApi.hasActiveEventHorizon(LivingEntity caster)` — `true` from successful Event Horizon opening until the domain finishes/closes.
- `GodWandApi.isEntityCasting(LivingEntity caster)` — `true` only while opening/channeling or executing an individual sub-move. Once opening finishes, `isEntityCasting` returns `false` while `hasActiveCrimsonShrine` / `hasActiveEventHorizon` stays `true`, allowing follow-up casts.
- `GodWandApi.cancelEntityCast(LivingEntity caster)` cancels the current channeling task (including an in-progress domain opening). To **actively close an already-open domain**, call `GodWandApi.closeCrimsonShrine(caster)` or `GodWandApi.closeEventHorizon(caster)`.

### Event Horizon Cross-Dimension Routing (Modded Companions)

Some modded companions (such as Touhou Little Maid) override `Entity#changeDimension` and may return `null`. God Wand never assumes a companion enters `HorizonRoom` and never casts to `ServerPlayer`:

1. Eligible hostile targets (filtered by `DamageFilter`, PvP, team/ally, and owner protection **before** transfer) are moved into `HorizonRoom` and locked in stasis.
2. If the companion stays outside in its home dimension, the domain remains active and `GodWandApi.getEventHorizonTargets(caster)` returns the live targets held inside its room.
3. Pass any returned target directly to `GodWandApi.castAsEntity(caster, GodWandSkill.PURPLE, roomTarget, opts)` (or pass its position inside the room). God Wand automatically routes the `PURPLE` sub-action into `caster`'s `HorizonRoom` and permits `caster`'s damage across the room boundary while keeping outsiders blocked.

```java
// Crimson Shrine: open domain (no terrain griefing), then follow up with Rend/Cleave/World Slash
CastOptions noTerrain = CastOptions.safeDefaults();
if (!GodWandApi.hasActiveCrimsonShrine(maid) && !GodWandApi.isEntityCasting(maid)) {
    GodWandApi.castAsEntity(maid, GodWandSkill.CRIMSON_SHRINE, enemy,
            noTerrain.withSubAction(CastOptions.CRIMSON_DOMAIN_CAST));
} else if (!GodWandApi.isEntityCasting(maid)) {
    GodWandApi.castAsEntity(maid, GodWandSkill.CRIMSON_SHRINE, enemy,
            noTerrain.withSubAction(CastOptions.CRIMSON_WORLD_SLASH));
}

// Event Horizon: open domain, then route Purple follow-ups onto trapped room targets
if (!GodWandApi.hasActiveEventHorizon(maid) && !GodWandApi.isEntityCasting(maid)) {
    GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, enemy,
            noTerrain.withSubAction(CastOptions.PURPLE_EVENT_HORIZON));
} else if (GodWandApi.hasActiveEventHorizon(maid) && !GodWandApi.isEntityCasting(maid)) {
    List<LivingEntity> trapped = GodWandApi.getEventHorizonTargets(maid);
    if (!trapped.isEmpty()) {
        GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, trapped.get(0),
                noTerrain.withSubAction(CastOptions.PURPLE_SHOT));
    }
}
```

## Client Animation, Camera & Flight API (`GodWandClientApi`)

Client-only addons can query `net.godwand.api.client.GodWandClientApi`:

### `CastPose` Additions (Ordinals 0–20 Unchanged)

| `CastPose` | Ordinal | `GodWandSkill` | `phase` |
|---|---:|---|---|
| `CRIMSON_SHRINE_OPEN` | `21` | `CRIMSON_SHRINE` | `0` raising hands/seal (`< 17t`), `1` holding seal (`17–93t`), `2` opening & lowering hands (`93–100t`) |
| `CRIMSON_SHRINE_ATTACK` | `22` | `CRIMSON_SHRINE` | `0` Rend, `1` Cleave, `2` World Slash charge, `3` World Slash release (`ageTicks` resets on `2 → 3`) |
| `EVENT_HORIZON_OPEN` | `23` | `PURPLE` | `0` raising hand (`< 16t`), `1` holding sign (`16–78t`), `2` lowering hand (`78–112t`) |
| `ENUMA_ELISH` | `24` | `ENUMA_ELISH` | `0` draw & charge (`< 360t`), `1` ready, aiming (players only), `2` fired. `ageTicks` runs on through all phases. `casting` is `false` while a cancelled sword dissolves (12t). |

### Camera & Visibility Flags

- `isCameraHijacked()` — `true` while any cutscene or directed shoulder/skill camera (including Crimson Shrine open/pullback, Cleave shoulder, World Slash camera, and Event Horizon portrait) controls the local camera. `isThirdPersonAimActive()` always returns `false` while `isCameraHijacked()` is `true`.
- `EntityCastState#cutsceneForLocalPlayer()` — reflects local camera ownership; poses still report when cutscenes are disabled or skipped while the animation continues.
- `shouldHideFirstPersonBody()` / `shouldHideFirstPersonHand()` — matches vanilla/mod first-person body and hand hiding (including Event Horizon framing/reveal and Crimson Shrine detached/bare-hand states).
- `shouldHideHeldItem(LivingEntity entity)` — per-caster third-person held item hiding during Ice Slash katana, Ea and Crimson Shrine / Event Horizon bare-hand seals.
- `getActiveCutsceneCamera(partialTick)` — the directed camera, or `null`. Ea reports the camera of the latest frame, and `null` when its cutscene is skipped or turned off.
- `registerPoseSuppressor(...)` stops the vanilla `PlayerModel` pose only. The Ea sword is still drawn, held where the vanilla arm would be, so an animation addon should follow `CastPose.ENUMA_ELISH`. Mobs that cast it get the same sword, fitted to their height.

### Flight state (API 8)

`getFlightState(LivingEntity entity)` returns a `FlightState(source, mode)` for any entity on the client.

| Field | Values |
|---|---|
| `source` | `NONE`, `BLOCK_WINGS`, `RADIANT_KI` |
| `mode` | `INACTIVE`, `HOVER`, `GLIDE_MACH` |

It returns `FlightState.NONE` for `null`, a dead or grounded entity, or without a recent synchronized state. Radiant Ki stays reported while its caster beams or dodges. Its mode is updated once per client tick. Later flying skills add `FlightSource` values, so give a `switch` on it a `default` branch.

```java
var flight = GodWandClientApi.getFlightState(entity);
if (flight.flying()) playFlyingAnimation(entity, flight.mode() == GodWandClientApi.FlightMode.GLIDE_MACH);
```

API 8 removes these members:

| Removed | Use instead |
|---|---|
| `getLocalBlockWingsState()` | `getFlightState(player)`, check `source() == BLOCK_WINGS` |
| `BlockWingsState` | `FlightMode` |
| `isBlockDominionWingFlying(entity)` | `getFlightState(entity).source() == BLOCK_WINGS` |
