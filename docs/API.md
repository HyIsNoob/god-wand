# God Wand 1.10.0 · Addon API 4

Install matching God Wand builds on server and clients. Use the matching loader and Minecraft version at compile time. The public types below live in `net.godwand.api`. `GodWandApi.API_VERSION` is 4.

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

The callback runs synchronously on commitment. A charged attack counts on fire. Individual activations such as Ice follow-ups report their parent skill. Damage ticks and denied inputs do not count. For player input, target is a point one unit along the eye direction. For entity casts it is the supplied target. Keep listeners short and handle your own exceptions.

## Client Block Wings state

Client-only addons can query `GodWandClientApi.getLocalBlockWingsState()` (in `net.godwand.api.client`) to inspect the local player's current synchronized Block Wings flight mode (`INACTIVE`, `HOVER`, or `GLIDE_MACH`) without touching internal renderers. Returns `INACTIVE` when grounded, in a cutscene, or without a recent state update.
