package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.SwordRainPayload;
import net.godwand.platform.Services;
import net.godwand.skill.SwordRainSequence.Phase;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server owns the Sword Rain lifecycle (BUILD, WAIT, ATTACK, END), targeting, damage and the 開天 fissure. */
public final class SwordRainManager {
    interface Sender { void send(ServerLevel level, Vec3 pos, CustomPacketPayload payload); }
    /** Test seam: the real sender fans out to players near the anchor (the field is 160 blocks, the giant sword is seen from far off). */
    static Sender sender = (level, pos, payload) -> Services.NETWORK.sendToNearby(level, pos, 320, payload);
    private static final Map<UUID, Task> TASKS = new LinkedHashMap<>();
    private static final Map<ServerLevel, LongLinkedOpenHashSet> DIG = new java.util.IdentityHashMap<>();
    private static final Map<ServerLevel, ArrayDeque<Bowl>> BOWLS = new java.util.IdentityHashMap<>();
    static final int DIG_PER_TICK = 40_000;
    private static final long TERRAIN_NANOS_PER_TICK = 6_000_000L;
    private static final long PLAN_NANOS_PER_TICK = 2_000_000L;
    private static final int PLANNED_BLOCK_BUFFER = 4096;

    private record Strike(long at, LivingEntity target, float damage) {}

    private static final class Task {
        final ServerPlayer caster;
        final ServerLevel world;
        final long started, seed;
        final Vec3 anchor;
        final float yaw;
        /** Config snapshot taken at click 1: server and client keep agreeing after a reload. */
        final int skySwords = GodWandConfig.SERVER.swordSkySwords;
        final double radius = GodWandConfig.SERVER.swordTargetRadius;
        Phase phase = Phase.BUILD;
        long phaseAt, commandedAt = -1;
        boolean commanded, impacted, releasedCaster;
        List<LivingEntity> candidates = List.of();
        LivingEntity featured;
        Map<LivingEntity, Float> impactRetries;
        int impactRetryTicks;
        Vec3 finisher;
        final List<Strike> strikes = new ArrayList<>();
        Task(ServerPlayer player) {
            caster = player; world = player.serverLevel(); started = phaseAt = world.getGameTime();
            anchor = player.position(); yaw = player.getYRot();
            seed = started * 0x9E3779B97F4A7C15L ^ player.getUUID().getLeastSignificantBits();
        }
    }

    private SwordRainManager() {}

    /** age = ticks since click 1 for BUILD/WAIT, ticks since the command for ATTACK/END; null means finished. */
    static Phase next(Phase phase, long age, boolean commanded, int waitTicks) {
        return switch (phase) {
            case BUILD -> age >= SwordRainSequence.BUILD_TICKS ? Phase.WAIT : Phase.BUILD;
            case WAIT -> commanded || age >= SwordRainSequence.BUILD_TICKS + waitTicks ? Phase.ATTACK : Phase.WAIT;
            case ATTACK -> age >= SwordRainSequence.FINISH_TO ? Phase.END : Phase.ATTACK;
            case END -> age >= SwordRainSequence.FINISH_TO + SwordRainSequence.END_TICKS ? null : Phase.END;
        };
    }

    private static boolean usable(Vec3 p, Vec3 anchor, double radius) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z) && Math.hypot(p.x - anchor.x, p.z - anchor.z) <= radius;
    }

    /** How far from the aimed point the toughest creature is looked for, to be the close shot's and 開天's target. */
    static final double FEATURE_SNAP = 20, FINISHER_MIN = 32;
    private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> BOSSES =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    /** A boss: in the shared {@code c:bosses} tag (the Wither, the Ender Dragon, modded bosses that join it), or simply very tough. */
    static boolean boss(LivingEntity e) { return e.getType().is(BOSSES) || e.getMaxHealth() >= 150; }
    /** Where 開天 lands: what the crosshair found, else the featured target, else the field centre in front of the caster. */
    static Vec3 finisherPoint(Vec3 anchor, double radius, Vec3 aimed, Vec3 featured, Vec3 fieldCentre) {
        if (usable(aimed, anchor, radius)) return aimed;
        if (usable(featured, anchor, radius)) return featured;
        return fieldCentre;
    }

    static final float PVP_SWORD_DAMAGE_CAP = 16.0f;
    static final float PVP_FINISHER_DAMAGE_CAP = 240.0f;
    static final float PVP_FLANK_DAMAGE_CAP = 120.0f;

    static boolean spareFeaturedFromRain(LivingEntity featured) {
        return featured != null && !(featured instanceof net.minecraft.world.entity.player.Player);
    }

    static boolean executeAtCensorBeat(LivingEntity featured) {
        return featured != null && !(featured instanceof net.minecraft.world.entity.player.Player) && !boss(featured);
    }

    static float swordDamageFor(LivingEntity target, float rawDamage) {
        return target instanceof net.minecraft.world.entity.player.Player ? Math.min(rawDamage, PVP_SWORD_DAMAGE_CAP) : rawDamage;
    }

    static float finisherDamageFor(LivingEntity target, float rawDamage, boolean flank) {
        if (target instanceof net.minecraft.world.entity.player.Player) {
            return Math.min(rawDamage, flank ? PVP_FLANK_DAMAGE_CAP : PVP_FINISHER_DAMAGE_CAP);
        }
        return rawDamage;
    }

    public static boolean click(ServerPlayer player, InteractionHand hand) {
        if (!SkillAccess.request(player, GodWandItem.MODE_SWORD_RAIN)) return false;
        Task task = TASKS.get(player.getUUID());
        if (task != null) {
            if (task.phase != Phase.WAIT || invalid(task)) return false;
            if (denied(task)) { TASKS.remove(player.getUUID()); return false; }
            command(task);
            return true;
        }
        var world = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || player.isPassenger()
                || !GodWandConfig.SERVER.isDimensionAllowed(world.dimension().location().toString())
                || TASKS.values().stream().filter(t -> t.world == world).count() >= SwordRainSequence.MAX_TASKS_PER_WORLD
                || !holding(player)) return false;
        task = new Task(player);
        TASKS.put(player.getUUID(), task);
        broadcast(task, task.phase.ordinal(), new int[0], new double[0]);
        return true;
    }

    static boolean shouldLockMovement(Phase phase, boolean releasedCaster) {
        return !releasedCaster && phase != Phase.END;
    }

    public static boolean movementLocked(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        return task != null && shouldLockMovement(task.phase, task.releasedCaster)
                && player.isAlive() && !player.isSpectator() && task.world == player.serverLevel();
    }

    public static boolean invulnerable(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        return task != null && !invalid(task);
    }

    static void interrupt(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        if (task != null && (task.phase == Phase.BUILD || task.phase == Phase.WAIT))
            cancelFromClient(player, task.started);
    }

    public static void cancelFromClient(ServerPlayer player, long startedAt) {
        Task task = TASKS.get(player.getUUID());
        if (task == null || task.started != startedAt) return;
        if (task.phase == Phase.BUILD || task.phase == Phase.WAIT) {
            TASKS.remove(player.getUUID());
            cancelled(task);
        } else if ((task.phase == Phase.ATTACK || task.phase == Phase.END) && !task.releasedCaster) {
            releaseCaster(task);
        }
    }

    private static void releaseCaster(Task task) {
        task.releasedCaster = true;
        var p = task.caster;
        if (!p.hasDisconnected() && p.isAlive() && !p.isSpectator() && p.serverLevel() == task.world) {
            p.fallDistance = 0;
            if (p.getY() > task.anchor.y + 1.5) {
                p.setDeltaMovement(Vec3.ZERO);
                p.connection.teleport(task.anchor.x, task.anchor.y, task.anchor.z, p.getYRot(), p.getXRot());
            }
        }
    }

    public static void clearAllTasks() { TASKS.clear(); DIG.clear(); BOWLS.clear(); SCORCH.clear(); }

    private static boolean holding(ServerPlayer player) {
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(stack) == GodWandItem.MODE_SWORD_RAIN) return true;
        }
        return false;
    }

    private static boolean invalid(Task task) {
        return !task.caster.isAlive() || task.caster.hasDisconnected() || task.caster.isSpectator()
                || task.caster.serverLevel() != task.world
                || (task.phase == Phase.BUILD || task.phase == Phase.WAIT) && !holding(task.caster);
    }

    private static void cancelled(Task task) { cancelled(task, task.phase != Phase.BUILD); }

    /** Asked right before the rain starts. A denied one is called off like by the player, only without the cooldown; the caller drops the task. */
    private static boolean denied(Task task) {
        if (SpellCasts.allow(task.caster, net.godwand.api.SpellMove.SWORD_RAIN)) return false;
        cancelled(task, false);
        return true;
    }

    private static void cancelled(Task task, boolean cooldown) {
        broadcast(task, SwordRainPayload.CANCEL, new int[0], new double[0]);
        if (cooldown) cooldown(task);
        // Called off mid-air: set the caster back down where they cast from (owner, 2026-11-29), with no fall to take.
        var p = task.caster;
        if (!p.hasDisconnected() && p.isAlive() && !p.isSpectator() && p.serverLevel() == task.world) {
            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
            p.connection.teleport(task.anchor.x, task.anchor.y, task.anchor.z, p.getYRot(), p.getXRot());
        }
    }

    static boolean cooldownOnCancel(Phase phase, boolean switchedSlot) {
        return switchedSlot || phase != Phase.BUILD;
    }

    private static void cooldown(Task task) {
        if (!task.caster.hasDisconnected()) SkillCooldowns.start(task.caster, GodWandItem.MODE_SWORD_RAIN,
                SpellCasts.cooldown(task.caster, net.godwand.api.SpellMove.SWORD_RAIN, GodWandConfig.skillCooldownTicks(GodWandItem.MODE_SWORD_RAIN, 1)));
    }

    private static void enter(Task task, Phase phase) {
        task.phase = phase;
        task.phaseAt = task.world.getGameTime();
        broadcast(task, phase.ordinal(), new int[0], new double[0]);
    }

    private static void fx(Task task, Vec3 at, float intensity, int ticks) {
        sender.send(task.world, at, new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE, at.x, at.y, at.z, intensity, ticks));
    }

    private static void broadcast(Task task, int phase, int[] ids, double[] hits) {
        long at = phase == SwordRainPayload.CANCEL ? task.world.getGameTime() : task.phaseAt;
        Vec3 f = task.finisher == null ? task.anchor : task.finisher;
        sender.send(task.world, task.anchor, new SwordRainPayload(task.caster.getId(), task.started, at, phase,
                task.anchor.x, task.anchor.y, task.anchor.z, task.yaw, task.seed, task.skySwords, task.radius,
                f.x, f.y, f.z, task.featured == null ? SwordRainPayload.NO_FEATURED : task.featured.getId(), ids, hits));
    }

    /** Click 2 (or the wait ran out): pick where 開天 lands, then start the rain. */
    private static void command(Task task) {
        task.commanded = true;
        task.commandedAt = task.world.getGameTime();
        SkillAccess.cast(task.caster, GodWandItem.MODE_SWORD_RAIN);
        refreshCandidates(task);
        var cfg = GodWandConfig.SERVER;
        Vec3 eye = task.caster.getEyePosition(), end = eye.add(task.caster.getViewVector(1).scale(task.radius));
        Vec3 aimed = null;
        var entityHit = ProjectileUtil.getEntityHitResult(task.caster, eye, end, new AABB(eye, end).inflate(2),
                e -> {
                    LivingEntity resolved = SpellDamage.resolveLivingTarget(e);
                    return resolved != null && SilentGateTargets.eligible(resolved, task.caster, cfg.swordTargetMode);
                }, task.radius * task.radius);
        LivingEntity hitLiving = entityHit == null ? null : SpellDamage.resolveLivingTarget(entityHit.getEntity());
        if (hitLiving != null) { task.featured = hitLiving; aimed = hitLiving.position(); }
        else {
            var blockHit = task.world.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.SOURCE_ONLY, task.caster));
            if (blockHit.getType() == HitResult.Type.BLOCK) aimed = blockHit.getLocation();
        }
        if (task.featured == null) {
            // The toughest creature near where the caster aimed (or anywhere, aiming at nothing) is kept for the close shot (owner, 2026-11-24):
            // the rain spares it, the censor shot's swords kill it, and 開天 comes down on its spot.
            Vec3 near = aimed;
            var alive = task.candidates.stream().filter(e -> e.isAlive() && (near == null || SpellDamage.distanceToBox(e, near) <= FEATURE_SNAP)).toList();
            LivingEntity best = SilentGateTargets.featured(alive, LivingEntity::getMaxHealth, e -> e.position().distanceToSqr(near == null ? task.anchor : near),
                    e -> task.world.canSeeSky(e.blockPosition()));
            if (best != null) { task.featured = best; aimed = best.position(); }
        }
        Vec3 ahead = task.anchor.add(-Math.sin(Math.toRadians(task.yaw)) * 24, 0, Math.cos(Math.toRadians(task.yaw)) * 24);
        Vec3 centre = new Vec3(ahead.x, SwordRainSequence.localSurfaceY(task.world, (int) Math.floor(ahead.x), (int) Math.floor(ahead.z), task.anchor.y), ahead.z);
        task.finisher = finisherPoint(task.anchor, task.radius, aimed, task.featured == null ? null : task.featured.position(), centre);
        // 開天 lands on the ground under the point, so a flying target (a Wither, a Dragon) never leaves the blade hanging in the air.
        int fx = (int) Math.floor(task.finisher.x), fz = (int) Math.floor(task.finisher.z), gy = task.world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
        if (gy > task.world.getMinBuildHeight() && gy < task.finisher.y) task.finisher = new Vec3(task.finisher.x, gy, task.finisher.z);
        if (task.featured != null && SpellDamage.distanceToBox(task.featured, new Vec3(task.finisher.x, task.featured.getY(), task.finisher.z)) > 6.0) task.featured = null;
        // Never right at the caster's feet (owner, 2026-11-29: standing close, the shots of 開天 came out wrong): the blade lands at least
        // FINISHER_MIN out along the line to where they aimed, so every shot is framed the same; the featured creature keeps its close shot.
        if (task.world.dimensionType().hasCeiling()) {
            double localY = SwordRainSequence.localSurfaceY(task.world, fx, fz, task.finisher.y);
            if (localY < task.finisher.y) task.finisher = new Vec3(task.finisher.x, localY, task.finisher.z);
        }
        var finisherPos = net.minecraft.core.BlockPos.containing(task.finisher);
        if (task.world.isInWorldBounds(finisherPos) && !task.world.getFluidState(finisherPos).isEmpty()) {
            if (!task.world.dimensionType().hasCeiling() && gy > task.finisher.y) {
                task.finisher = new Vec3(task.finisher.x, gy, task.finisher.z);
            } else {
                var cur = new net.minecraft.core.BlockPos.MutableBlockPos(finisherPos.getX(), finisherPos.getY(), finisherPos.getZ());
                int topFluidY = finisherPos.getY();
                for (int step = 0; step < 32 && task.world.isInWorldBounds(cur) && !task.world.getFluidState(cur).isEmpty(); step++) {
                    topFluidY = cur.getY();
                    cur.setY(topFluidY + 1);
                }
                task.finisher = new Vec3(task.finisher.x, topFluidY + 1.0, task.finisher.z);
            }
        }
        Vec3 off = new Vec3(task.finisher.x - task.anchor.x, 0, task.finisher.z - task.anchor.z);
        if (off.length() < FINISHER_MIN) {
            Vec3 dir = off.lengthSqr() > 1 ? off.normalize() : new Vec3(-Math.sin(Math.toRadians(task.yaw)), 0, Math.cos(Math.toRadians(task.yaw)));
            int nx = (int) Math.floor(task.anchor.x + dir.x * FINISHER_MIN), nz = (int) Math.floor(task.anchor.z + dir.z * FINISHER_MIN);
            task.finisher = new Vec3(nx + .5, SwordRainSequence.localSurfaceY(task.world, nx, nz, task.anchor.y), nz + .5);
        }
        enter(task, Phase.ATTACK);
        fx(task, task.anchor, .6f, 12);
    }

    private static void refreshCandidates(Task task) {
        var cfg = GodWandConfig.SERVER;
        var box = new AABB(task.anchor, task.anchor).inflate(task.radius, 128, task.radius);
        task.candidates = SpellDamage.collectLivingTargets(task.world, box,
                e -> SilentGateTargets.eligible(e, task.caster, cfg.swordTargetMode)
                        && SpellDamage.horizontalDistanceToBox(e, task.anchor.x, task.anchor.z) <= task.radius);
    }

    public static void tick(ServerLevel world) {
        long now = world.getGameTime();
        for (var it = TASKS.values().iterator(); it.hasNext();) {
            Task task = it.next();
            if (task.world != world) continue;
            if (invalid(task)) {
                boolean switchedSlot = (task.phase == Phase.BUILD || task.phase == Phase.WAIT) && !holding(task.caster);
                it.remove();
                cancelled(task);
                if (switchedSlot && task.phase == Phase.BUILD) cooldown(task);
                continue;
            }
            boolean early = task.phase == Phase.BUILD || task.phase == Phase.WAIT;
            long age = now - (early ? task.started : task.commandedAt);
            double endAge = !early && age >= SwordRainSequence.DROP_AT ? age - SwordRainSequence.DROP_AT : -1;
            if (shouldLockMovement(task.phase, task.releasedCaster)) pin(task, now - task.started, endAge);
            if (task.phase == Phase.BUILD && age == SwordRainSequence.BANG) fx(task, task.anchor, .8f, 16);
            if (task.phase == Phase.ATTACK) attack(task, (int) age, now);
            retryBossImpacts(task);
            Phase next = next(task.phase, age, task.commanded, GodWandConfig.SERVER.swordWaitTicks);
            if (next == null) { it.remove(); cooldown(task); }
            else if (next != task.phase) {
                if (next == Phase.ATTACK) {
                    if (denied(task)) it.remove();
                    else command(task);
                } else {
                    if (next == Phase.END && !task.caster.hasDisconnected()) { task.caster.fallDistance = 0; GodWandAdvancements.award(task.caster, "use_10"); }
                    enter(task, next);
                }
            }
        }
        long terrainDeadline = System.nanoTime() + TERRAIN_NANOS_PER_TICK;
        dig(world, terrainDeadline);
        if (!DIG.containsKey(world) && !BOWLS.containsKey(world)) scorch(world, now, terrainDeadline);
    }

    /** Holds the caster in the air above the anchor (clamped beneath any ceiling): no falling, no fall damage. */
    private static void pin(Task task, long buildAge, double endAge) {
        Vec3 at = task.anchor.add(0, SwordRainSequence.hover(task.world, task.anchor, buildAge, endAge), 0);
        if (task.caster.isFallFlying()) task.caster.stopFallFlying();
        task.caster.setDeltaMovement(Vec3.ZERO);
        task.caster.fallDistance = 0;
        // The caster's own client moves them along the same line every tick (smooth); the server only puts them back if they drift.
        if (task.caster.position().distanceToSqr(at) > 1)  // a block of slack: a busy server must not drag the caster back every tick
            task.caster.connection.teleport(at.x, at.y, at.z, task.caster.getYRot(), task.caster.getXRot());
    }

    private static void attack(Task task, int age, long now) {
        var cfg = GodWandConfig.SERVER;
        if (age % 10 == 0) refreshCandidates(task);
        if (age >= SwordRainSequence.A2 && age < SwordRainSequence.A6 && task.finisher != null && cfg.terrain(cfg.swordTerrainDamage)) rainCraters(task, age);
        for (var it = task.strikes.iterator(); it.hasNext();) {
            var s = it.next();
            if (s.at() > now) continue;
            it.remove();
            if (s.target().isAlive() && s.damage() > 0 && !SpellTeams.protectedPlayer(s.target(), task.caster)) {
                // Each sword jolts the creature a little away from the wall (owner, 2026-11-23); 開天's own target stays where it is pinned.
                Vec3 away = s.target().position().subtract(task.anchor);
                away = new Vec3(away.x, 0, away.z);
                Vec3 nudge = s.target() == task.featured || away.lengthSqr() < 1e-6 ? Vec3.ZERO : away.normalize().scale(.08).add(0, .04, 0);
                hurtInPlace(s.target(), task.world.damageSources().indirectMagic(task.caster, task.caster), s.damage(), nudge);
            }
        }
        if (age == SwordRainSequence.IMPACTS[0] && !task.impacted) { impact(task); return; }
        if (age == SwordRainSequence.IMPACTS[1]) { flank(task, 1); return; }
        if (age == SwordRainSequence.IMPACTS[2]) { flank(task, 2); return; }
        // The second rain: every creature still standing in the field is struck again, each when its sword comes down.
        if (age == SwordRainSequence.FINALE) {
            refreshCandidates(task);
            int i = 0;
            for (var e : task.candidates)
                if (e.isAlive()) {
                    // When the wave out from the blades reaches it.
                    double r = Math.hypot(e.getX() - task.finisher.x, e.getZ() - task.finisher.z);
                    long hit = now + SwordRainSequence.FALL_LEAD + SwordRainSequence.FINALE_FALL + Math.round(SwordRainSequence.WAVE_TICKS * Math.min(1, r / 170)) + (i++ % 2);
                    task.strikes.add(new Strike(hit, e, swordDamageFor(e, cfg.swordDamage * 2 * cfg.damageMultiplier)));
                }
        }
        int falling = SwordRainSequence.volley(age, task.skySwords * SwordRainSequence.SHOTS);
        LivingEntity featured = task.featured != null && task.featured.isAlive() ? task.featured : null;
        var ids = new ArrayList<Integer>();
        var hits = new ArrayList<Double>();
        // The finisher's own target is spared by the rain; in the close-up (A4) swords strike PvP targets at deflectable cap, mobs for show.
        if (featured != null && age >= SwordRainSequence.A4 && age < SwordRainSequence.A5 && age % 3 == 0) {
            float censorDmg = featured instanceof net.minecraft.world.entity.player.Player
                    ? swordDamageFor(featured, cfg.swordDamage * cfg.damageMultiplier) : 0;
            add(task, featured, censorDmg, ids, hits, now);
        }
        // ... and the last of the censor shot's swords kills non-boss mobs (owner, 2026-11-24).
        // Bosses & PvP players are never scripted-instakilled here so Block Dominion / bosses clash through 開天!
        if (age == SwordRainSequence.A5 - 1 && executeAtCensorBeat(featured))
            SpellDamage.hurt(featured, task.world.damageSources().indirectMagic(task.caster, task.caster), cfg.swordFinisherDamage * cfg.damageMultiplier);
        if (falling > 0) {
            var pool = task.candidates.stream().filter(e -> (!spareFeaturedFromRain(featured) || e != featured) && e.isAlive() && !e.isRemoved()).toList();
            var picks = SilentGateTargets.pick(pool, task.anchor, Math.min(falling, SwordRainPayload.MAX_HITS - ids.size()), task.seed + age);
            float damage = cfg.swordDamage * cfg.damageMultiplier;
            Map<UUID, Integer> playerHits = null;
            for (var target : picks) {
                if (target instanceof net.minecraft.world.entity.player.Player) {
                    if (playerHits == null) playerHits = new java.util.HashMap<>();
                    int seen = playerHits.getOrDefault(target.getUUID(), 0);
                    if (seen >= 2) continue;
                    playerHits.put(target.getUUID(), seen + 1);
                }
                add(task, target, swordDamageFor(target, damage), ids, hits, now);
            }
        }
        if (!ids.isEmpty())
            broadcast(task, Phase.ATTACK.ordinal(), ids.stream().mapToInt(Integer::intValue).toArray(), hits.stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** One sword aimed at {@code target}: the client draws it from the sky; the damage lands when it would arrive. */
    private static void add(Task task, LivingEntity target, float damage, List<Integer> ids, List<Double> hits, long now) {
        Vec3 c = target.getBoundingBox().getCenter();
        ids.add(target.getId());
        hits.add(c.x); hits.add(c.y); hits.add(c.z);
        double height = task.anchor.y + SwordRainSequence.WALL_UP - c.y;
        task.strikes.add(new Strike(now + SwordRainSequence.fallTicks(height), target, damage));
    }

    /** Damage without the game's own knockback (owner, 2026-11-29: a creature struck by many swords was blown far away, one shove per hit):
     *  its motion is put back as it was, plus {@code nudge}. */
    static void hurtInPlace(LivingEntity e, net.minecraft.world.damagesource.DamageSource source, float amount, Vec3 nudge) {
        Vec3 before = e.getDeltaMovement();
        SpellDamage.hurt(e, source, amount);
        if (!e.isAlive()) return;
        if (KiServer.unmoved(e, source.getEntity())) return;
        e.setDeltaMovement(before.add(nudge));
        e.hurtMarked = true;
    }
    /** A blow's hop for whoever survives it near the blade: thrown a little up and out, more the nearer, never far. */
    private static Vec3 hop(LivingEntity e, Vec3 at, double d, double r) {
        Vec3 out = new Vec3(e.getX() - at.x, 0, e.getZ() - at.z);
        double k = Math.max(0, 1 - d / r);
        return (out.lengthSqr() < 1e-6 ? Vec3.ZERO : out.normalize().scale(.35 * k)).add(0, .25 + .2 * k, 0);
    }

    /** A flank blade of 開天 lands: half the finisher's damage round it, and a crater where it stands. */
    private static void flank(Task task, int k) {
        var cfg = GodWandConfig.SERVER;
        Vec3 p = SwordRainSequence.bladePoint(task.anchor, task.finisher, k);
        var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
        float half = cfg.swordFinisherDamage * cfg.damageMultiplier * .5f;
        double r = cfg.swordFinisherRadius * .8;
        if (r > 0) {
            AABB flankBox = new AABB(p, p).inflate(r);
            SpellDamage.hurtExtras(task.world, flankBox, source,
                    e -> {
                        double d = SpellDamage.distanceToBox(e, p);
                        return d <= r ? half * Math.max(.25, 1 - d / r) : 0;
                    });
            for (var e : SpellDamage.collectLivingTargets(task.world, flankBox, e -> SilentGateTargets.eligible(e, task.caster, cfg.swordTargetMode))) {
                double d = SpellDamage.distanceToBox(e, p);
                if (d <= r) hurtInPlace(e, source, finisherDamageFor(e, (float) (half * Math.max(.25, 1 - d / r)), true), hop(e, p, d, r));
            }
        }
        carveFlank(task.world, p, task.seed + k);
        fx(task, p, .9f, 24);
    }

    /** Shared flank-blade crater, fling debris and scorch pass for both players and entity/companion casters. */
    static void carveFlank(ServerLevel world, Vec3 point, long seed) {
        var cfg = GodWandConfig.SERVER;
        if (!cfg.terrain(cfg.swordTerrainDamage)) return;
        double gy = SwordRainSequence.localSurfaceY(world, (int) Math.floor(point.x), (int) Math.floor(point.z), point.y);
        Vec3 gp = new Vec3(point.x, gy, point.z);
        fling(world, gp, 4, 34, 45, seed);
        sphere(world, gp, 26);  // owner, 2026-11-28: wider
        scorchLater(world, gp, 26 * 1.7, world.getGameTime() + 5, seed);  // a clean bowl: the radial trenches left pillars standing between them (art review, 2026-11-26)
    }

    /** The rain breaks the land it falls on (owner, 2026-11-27: the spell left too little of the world broken): every tick of the rain a few small
     *  pits blown into the field round the target, each with the dust of its broken block. */
    private static void rainCraters(Task task, int age) {
        carveRainCraters(task.world, task.finisher, task.seed, age);
    }

    /** Shared rain-pit carving for both players and entity/companion casters, skipping unloaded chunks. */
    static void carveRainCraters(ServerLevel world, Vec3 finisher, long seed, int age) {
        if (finisher == null || !GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.swordTerrainDamage)) return;
        var rnd = new java.util.Random(seed * 31 + age);
        for (int i = 0; i < 4; i++) {
            double th = rnd.nextDouble() * Math.PI * 2, r = 4 + 72 * Math.sqrt(rnd.nextDouble());
            int x = (int) Math.floor(finisher.x + Math.cos(th) * r), z = (int) Math.floor(finisher.z + Math.sin(th) * r);
            if (!world.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
            int y = (int) Math.floor(SwordRainSequence.localSurfaceY(world, x, z, finisher.y)) - 1;
            var pos = new net.minecraft.core.BlockPos(x, y, z);
            var state = world.getBlockState(pos);
            if (!state.isAir()) world.levelEvent(2001, pos, net.minecraft.world.level.block.Block.getId(state));
            if (i == 0) fling(world, new Vec3(x + .5, y + .5, z + .5), 0, 2, 2, seed * 7 + age);  // a clod or two thrown up
            sphere(world, new Vec3(x + .5, y + .5, z + .5), 2 + rnd.nextInt(2));
        }
    }
    /** Land burnt by a blow, to be laid once its crater is cut. */
    private static final class Scorch {
        final ServerLevel world;
        final Vec3 at;
        final double radius;
        final long due;
        final java.util.Random random;
        int cursor;

        Scorch(ServerLevel world, Vec3 at, double radius, long due, long seed) {
            this.world = world;
            this.at = at;
            this.radius = radius;
            this.due = due;
            this.random = new java.util.Random(seed * 977 + 3);
        }
    }
    private static final List<Scorch> SCORCH = new ArrayList<>();
    private static void scorchLater(ServerLevel world, Vec3 at, double radius, long due, long seed) { SCORCH.add(new Scorch(world, at, radius, due, seed)); }
    /** The land round a crater burnt and broken (owner, 2026-11-28: the world more ravaged): its surface turned, more the nearer the centre, to
     *  cobbled deepslate and basalt near the middle, coarse dirt further out, and a scatter of magma round the centre that glows on after.
     *  Unbreakable blocks, block entities and fluids stay. */
    private static void scorch(ServerLevel world, long now, long deadline) {
        if (!GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.swordTerrainDamage)) {
            SCORCH.removeIf(s -> s.world == world);
            return;
        }
        for (var it = SCORCH.iterator(); it.hasNext();) {
            Scorch s = it.next();
            if (s.world != world || s.due > now) continue;
            var rnd = s.random;
            int radiusColumns = (int) Math.ceil(s.radius), width = 2 * radiusColumns + 1;
            var deepslate = net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            var basalt = net.minecraft.world.level.block.Blocks.BASALT.defaultBlockState();
            var coarse = net.minecraft.world.level.block.Blocks.COARSE_DIRT.defaultBlockState();
            var magma = net.minecraft.world.level.block.Blocks.MAGMA_BLOCK.defaultBlockState();
            while (s.cursor < width * width) {
                if ((s.cursor & 31) == 0 && System.nanoTime() >= deadline) return;
                int dx = s.cursor / width - radiusColumns, dz = s.cursor % width - radiusColumns;
                s.cursor++;
                double d = Math.hypot(dx, dz) / s.radius;
                if (d > 1 || rnd.nextDouble() > .9 * Math.pow(1 - d, .6)) continue;
                int x = (int) Math.floor(s.at.x) + dx, z = (int) Math.floor(s.at.z) + dz;
                if (!world.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
                var pos = new net.minecraft.core.BlockPos(x, (int) Math.floor(SwordRainSequence.localSurfaceY(world, x, z, s.at.y)) - 1, z);
                var state = world.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getDestroySpeed(world, pos) < 0) continue;
                double r = rnd.nextDouble();
                var to = d < .3 && r < .14 ? magma : d < .6 ? (r < .55 ? deepslate : basalt) : (r < .75 ? coarse : deepslate);
                world.setBlock(pos, to, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                if (d < .5 && rnd.nextDouble() < .5) {  // a second block down, so the burn has depth on the crater's walls
                    var below = pos.below();
                    var bs = world.getBlockState(below);
                    if (!bs.isAir() && !bs.hasBlockEntity() && bs.getFluidState().isEmpty() && bs.getDestroySpeed(world, below) >= 0)
                        world.setBlock(below, rnd.nextDouble() < .5 ? deepslate : basalt, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                }
            }
            it.remove();
        }
    }

    /** Throws {@code count} blocks of the land's surface between {@code rMin} and {@code rMax} from {@code at} up and out as falling blocks, which
     *  land as debris where they come down (owner, 2026-11-27: the destruction should be seen flying). Unbreakable blocks, block entities and
     *  fluids stay; nothing is dropped as an item. */
    static void fling(ServerLevel world, Vec3 at, double rMin, double rMax, int count, long seed) {
        var rnd = new java.util.Random(seed * 131 + 17);
        for (int i = 0; i < count; i++) {
            double th = rnd.nextDouble() * Math.PI * 2, r = rMin + (rMax - rMin) * Math.sqrt(rnd.nextDouble());
            int x = (int) Math.floor(at.x + Math.cos(th) * r), z = (int) Math.floor(at.z + Math.sin(th) * r);
            if (!world.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
            var pos = new net.minecraft.core.BlockPos(x, (int) Math.floor(SwordRainSequence.localSurfaceY(world, x, z, at.y)) - 1, z);
            var state = world.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getDestroySpeed(world, pos) < 0) continue;
            var block = net.minecraft.world.entity.item.FallingBlockEntity.fall(world, pos, state);
            block.dropItem = false;
            double out = .35 + .9 * rnd.nextDouble() * (1 - r / (rMax + 1) * .5), up = .7 + 1.1 * rnd.nextDouble();
            block.setDeltaMovement(Math.cos(th) * out, up, Math.sin(th) * out);
        }
    }

    /** Crater coordinates are generated a slice at a time so simultaneous impacts cannot monopolize a tick. */
    private static void sphere(ServerLevel world, Vec3 at, int radius) {
        BOWLS.computeIfAbsent(world, ignored -> new ArrayDeque<>()).add(new Bowl(net.minecraft.core.BlockPos.containing(at), radius));
    }

    static final double BOWL = .6;

    private static final class Bowl {
        final net.minecraft.core.BlockPos center;
        final int radius, width, lower, height;
        final double depth;
        int cursor;

        Bowl(net.minecraft.core.BlockPos center, int radius) {
            this.center = center;
            this.radius = radius;
            this.width = 2 * radius + 1;
            this.depth = radius * BOWL;
            this.lower = (int) Math.ceil(depth);
            this.height = lower + radius + 1;
        }

        boolean plan(LongLinkedOpenHashSet queue, long deadline) {
            int size = width * height * width;
            while (cursor < size && queue.size() < PLANNED_BLOCK_BUFFER) {
                if ((cursor & 31) == 0 && System.nanoTime() >= deadline) return false;
                int z = cursor % width - radius;
                int column = cursor++ / width;
                int y = column % height - lower, x = column / height - radius;
                double v = y < 0 ? y / depth : y / (double) radius;
                if ((x * x + z * z) / (double) (radius * radius) + v * v <= 1)
                    queue.add(net.minecraft.core.BlockPos.asLong(center.getX() + x, center.getY() + y, center.getZ() + z));
            }
            return cursor == size;
        }
    }

    private static void planBowls(ServerLevel world, long terrainDeadline) {
        var bowls = BOWLS.get(world);
        if (bowls == null) return;
        long deadline = Math.min(terrainDeadline, System.nanoTime() + PLAN_NANOS_PER_TICK);
        var queue = DIG.computeIfAbsent(world, ignored -> new LongLinkedOpenHashSet());
        while (!bowls.isEmpty() && System.nanoTime() < deadline && bowls.element().plan(queue, deadline)) bowls.remove();
        if (bowls.isEmpty()) BOWLS.remove(world);
    }

    /** Digs up to DIG_PER_TICK queued blocks: unbreakable blocks and unloaded chunks are skipped; water and lava go too; no drops and no neighbour
     *  update cascade (the same flags as the Gate's, Fuga's and Atomic's craters). */
    static void dig(ServerLevel world, long deadline) {
        if (!GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.swordTerrainDamage)) {
            DIG.remove(world);
            BOWLS.remove(world);
            return;
        }
        planBowls(world, deadline);
        var queue = DIG.get(world);
        if (queue == null) return;
        int budget = DIG_PER_TICK, scan = budget * 6;
        boolean displaced = false;
        for (var it = queue.iterator(); budget > 0 && scan-- > 0 && it.hasNext();) {
            if ((scan & 31) == 31 && System.nanoTime() >= deadline) break;
            var pos = net.minecraft.core.BlockPos.of(it.nextLong());
            it.remove();
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) continue;
            var state = world.getBlockState(pos);
            if (state.isAir() || state.is(net.minecraft.world.level.block.Blocks.DRAGON_EGG) || state.hasBlockEntity() || state.getDestroySpeed(world, pos) < 0) continue;
            var fluid = state.getFluidState();
            boolean hasFluid = fluid != null && !fluid.isEmpty();
            if (hasFluid && fluid.createLegacyBlock().equals(state)) continue;
            if (net.godwand.spatial.SpatialDisplacementManager.getActiveRecord(world.dimension(), pos) != null) {
                net.godwand.spatial.SpatialDisplacementManager.removeActiveRecord(world.dimension(), pos);
                displaced = true;
            }
            var replacement = hasFluid ? fluid.createLegacyBlock() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            world.setBlock(pos, replacement,
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
            if (replacement.isAir()) scheduleNeighborFluidReflow(world, pos);
            budget--;
        }
        if (queue.isEmpty()) DIG.remove(world);
        if (displaced) net.godwand.spatial.DisplacementPersistentState.getServerState(world).setDirty();
    }

    private static final net.minecraft.core.Direction[] REFLOW_DIRS = {
            net.minecraft.core.Direction.UP,
            net.minecraft.core.Direction.NORTH,
            net.minecraft.core.Direction.SOUTH,
            net.minecraft.core.Direction.EAST,
            net.minecraft.core.Direction.WEST
    };

    private static void scheduleNeighborFluidReflow(ServerLevel world, net.minecraft.core.BlockPos pos) {
        for (var dir : REFLOW_DIRS) {
            var nb = pos.relative(dir);
            if (!world.isInWorldBounds(nb) || !world.hasChunkAt(nb)) continue;
            var nbFluid = world.getFluidState(nb);
            if (nbFluid != null && !nbFluid.isEmpty()) {
                world.scheduleTick(nb, nbFluid.getType(), 1);
            }
        }
    }

    private static void retryBossImpacts(Task task) {
        if (task.impactRetryTicks <= 0 || task.impactRetries == null || task.impactRetries.isEmpty()) return;
        task.impactRetryTicks--;
        var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
        for (var it = task.impactRetries.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            LivingEntity target = entry.getKey();
            if (!target.isAlive() || target.isRemoved()) { it.remove(); continue; }
            if (SpellDamage.hurt(target, source, entry.getValue())) it.remove();
        }
    }

    private static void queueImpactRetry(Task task, LivingEntity target, float amount) {
        if (task.impactRetries == null) task.impactRetries = new LinkedHashMap<>();
        task.impactRetries.put(target, amount);
    }

    /** 開天 lands: the target and everything round it, then the fissure. */
    private static void impact(Task task) {
        task.impacted = true;
        var cfg = GodWandConfig.SERVER;
        Vec3 p = task.finisher;
        var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
        float full = cfg.swordFinisherDamage * cfg.damageMultiplier;
        if (task.impactRetries != null) task.impactRetries.clear();
        if (task.featured != null && task.featured.isAlive()) {
            float featuredDmg = finisherDamageFor(task.featured, full, false);
            if (!SpellDamage.hurt(task.featured, source, featuredDmg) && task.featured.isAlive()) {
                queueImpactRetry(task, task.featured, featuredDmg);
            }
        }
        double r = cfg.swordFinisherRadius;
        if (r > 0) {
            AABB impactBox = new AABB(p, p).inflate(r);
            SpellDamage.hurtExtras(task.world, impactBox, source,
                    e -> {
                        double d = SpellDamage.distanceToBox(e, p);
                        return d <= r ? full * Math.max(.25, 1 - d / r) : 0;
                    });
            for (var e : SpellDamage.collectLivingTargets(task.world, impactBox,
                    e -> e != task.featured && SilentGateTargets.eligible(e, task.caster, cfg.swordTargetMode))) {
                double d = SpellDamage.distanceToBox(e, p);
                if (d <= r) {
                    float amt = finisherDamageFor(e, (float) (full * Math.max(.25, 1 - d / r)), false);
                    Vec3 before = e.getDeltaMovement();
                    boolean hit = SpellDamage.hurt(e, source, amt);
                    if (KiServer.unmoved(e, task.caster)) continue;
                    if (e.isAlive()) {
                        if (hit) {
                            e.setDeltaMovement(before.add(hop(e, p, d, r)));
                            e.hurtMarked = true;
                        } else if (boss(e)) {
                            queueImpactRetry(task, e, amt);
                        }
                    }
                }
            }
        }
        if (task.impactRetries != null && !task.impactRetries.isEmpty()) task.impactRetryTicks = 15;
        carveImpact(task.world, task.anchor, p, task.seed);
        fx(task, p, 1f, 30);
    }

    /** Shared 開天 impact crater, fissure, fling debris and scorch pass for both players and entity/companion casters. */
    static void carveImpact(ServerLevel world, Vec3 anchor, Vec3 finisher, long seed) {
        var cfg = GodWandConfig.SERVER;
        if (!cfg.terrain(cfg.swordTerrainDamage)) return;
        fling(world, finisher, 6, 52, 90, seed);  // the land thrown up before the bowl is cut (owner, 2026-11-27: see it fly)
        sphere(world, finisher, 38);  // owner, 2026-11-27/28: far more destruction, and wider
        scorchLater(world, finisher, 38 * 1.7, world.getGameTime() + 5, seed);
        // Where the giant blade went in: a crater to match its size, then the fissure along its edge (owner: destroy far more of the world).
        var queue = DIG.computeIfAbsent(world, w -> new LongLinkedOpenHashSet());
        for (var cell : SwordRainSequence.fissure(anchor, finisher, cfg.swordFissureLength, seed)) queue.add(cell.asLong());
    }
}
