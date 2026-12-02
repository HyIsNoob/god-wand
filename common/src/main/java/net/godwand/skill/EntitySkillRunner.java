package net.godwand.skill;

import net.godwand.api.CastOptions;
import net.godwand.api.GodWandSkill;
import net.godwand.config.GodWandConfig;
import net.godwand.network.AtomicFxPayload;
import net.godwand.network.BlueRedPayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.FugaFxPayload;
import net.godwand.network.SilentGatePayload;
import net.godwand.network.SwordRainPayload;
import net.godwand.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Runs {@link LivingEntity} (non-player / companion) God Wand casts invoked through {@link net.godwand.api.GodWandApi}.
 * Broadcasts God Wand's real VFX payloads using the casting entity's ID so nearby players see every shader, particle,
 * and sound effect without ever hijacking any player's camera.
 */
public final class EntitySkillRunner {
    private static final Map<UUID, ChanneledTask> ACTIVE = new LinkedHashMap<>();

    private interface ChanneledTask {
        ServerLevel world();
        boolean tick(ServerLevel world, long now);
        void cancel(ServerLevel world);
    }

    private EntitySkillRunner() {}

    public static boolean isCasting(UUID casterId) {
        return casterId != null && ACTIVE.containsKey(casterId);
    }

    public static boolean cancel(UUID casterId) {
        if (casterId == null) return false;
        ChanneledTask task = ACTIVE.remove(casterId);
        if (task == null) return false;
        task.cancel(task.world());
        return true;
    }

    public static void clearAllTasks() {
        ACTIVE.clear();
    }

    public static void tick(ServerLevel world) {
        if (ACTIVE.isEmpty()) return;
        for (var it = ACTIVE.values().iterator(); it.hasNext(); ) {
            ChanneledTask task = it.next();
            if (task.world() != world) continue;
            if (!task.tick(world, world.getGameTime())) {
                it.remove();
            }
        }
    }

    public static boolean cast(ServerLevel world, LivingEntity caster, GodWandSkill skill,
                               Vec3 targetPos, LivingEntity targetEntity, CastOptions options) {
        return switch (skill) {
            case SINGULARITY -> {
                double radius = switch (options.chargeLevel()) {
                    case 4, 3 -> 14.0;
                    case 2 -> 9.0;
                    default -> 5.0;
                };
                ShockwaveSlicer.queueCalamityDetonationAsEntity(world, BlockPos.containing(targetPos), radius, caster, options.allowTerrainDamage());
                yield true;
            }
            case EARTH_DRILL -> {
                RatioCollapseManager.launchAsEntity(world, caster, BlockPos.containing(targetPos), options.chargeLevel(), options.allowTerrainDamage());
                yield true;
            }
            case SUPERNOVA -> SupernovaManager.castAsEntity(world, caster, BlockPos.containing(targetPos), options.allowTerrainDamage());
            case STONE_CANNON -> StoneCannonManager.fireAsEntity(world, caster, targetPos, options.chargeLevel(), options.allowTerrainDamage());
            case BLOCK_DOMINION -> BlockDominionManager.castAsEntity(world, caster, targetPos, options.subAction(), options.allowTerrainDamage());
            case ATOMIC -> startChanneled(caster, new EntityAtomicTask(world, caster, options.allowTerrainDamage()));
            case FUGA -> startChanneled(caster, new EntityFugaTask(world, caster, targetPos, options.allowTerrainDamage()));
            case SILENT_GATE -> startChanneled(caster, new EntitySilentGateTask(world, caster, targetPos, targetEntity, options.allowTerrainDamage()));
            case SWORD_RAIN -> startChanneled(caster, new EntitySwordRainTask(world, caster, targetPos, targetEntity, options.allowTerrainDamage()));
            case PURPLE -> startPurple(world, caster, targetPos, options);
            case SPATIAL_PATH, ICE_DOMAIN -> false;
        };
    }

    private static boolean startChanneled(LivingEntity caster, ChanneledTask task) {
        if (ACTIVE.containsKey(caster.getUUID())) return false;
        ACTIVE.put(caster.getUUID(), task);
        return true;
    }

    private static boolean startPurple(ServerLevel world, LivingEntity caster, Vec3 targetPos, CastOptions options) {
        return switch (options.subAction()) {
            case CastOptions.PURPLE_RED -> startChanneled(caster, new EntityRedTask(world, caster, targetPos, options.allowTerrainDamage()));
            case CastOptions.PURPLE_NUKE -> startChanneled(caster, new EntityPurpleNukeTask(world, caster, targetPos, options.allowTerrainDamage()));
            case CastOptions.PURPLE_SMALL -> startChanneled(caster, new EntitySmallPurpleTask(world, caster, targetPos, options.allowTerrainDamage()));
            case CastOptions.PURPLE_BLUE -> startChanneled(caster, new EntityBlueTask(world, caster, targetPos, options.allowTerrainDamage()));
            default -> startChanneled(caster, new EntityPurpleShotTask(world, caster, targetPos, options.allowTerrainDamage()));
        };
    }

    private static float yawTowards(Vec3 from, Vec3 to, float fallbackYaw) {
        double dx = to.x - from.x, dz = to.z - from.z;
        if (dx * dx + dz * dz < 1.0e-4) return fallbackYaw;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    // =========================================================================
    // 1. I AM ATOMIC (Entity Caster)
    // =========================================================================
    private static final class EntityAtomicTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        long started, releasedAt = -1;
        Vec3 center;
        boolean armed, exploded;
        AtomicCrater crater;
        final Set<UUID> struck = new HashSet<>();
        final Map<UUID, Long> pressureHits = new HashMap<>();

        EntityAtomicTask(ServerLevel world, LivingEntity caster, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.started = world.getGameTime();
            this.center = caster.position();
            broadcast(AtomicFxPayload.CHARGE);
        }

        @Override public ServerLevel world() { return world; }

        private void broadcast(int phase) {
            Services.NETWORK.sendToNearby(world, center, 256,
                    new AtomicFxPayload(caster.getId(), started, center.x, center.y, center.z, phase, releasedAt));
        }

        @Override
        public void cancel(ServerLevel world) {
            broadcast(AtomicFxPayload.CANCEL);
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            if (!exploded && (!caster.isAlive() || caster.level() != world)) {
                broadcast(AtomicFxPayload.CANCEL);
                return false;
            }
            if (!armed) {
                center = caster.position();
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
                if (now - started >= AtomicSequence.CHARGE_TICKS) {
                    armed = true;
                    started = now - AtomicSequence.CHARGE_TICKS;
                    int r = allowTerrain && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.atomicTerrainDamage)
                            ? AtomicCrater.terrainRadius(GodWandConfig.SERVER.atomicTerrainRadius) : 0;
                    crater = new AtomicCrater(BlockPos.containing(center).below(), r);
                    broadcast(AtomicFxPayload.ARMED);
                    releasedAt = AtomicSequence.releaseTime(now, started);
                    broadcast(AtomicFxPayload.RELEASE);
                }
                return true;
            }
            long age = (long) AtomicSequence.castAge(now, started, releasedAt);
            if (age >= AtomicSequence.END) {
                broadcast(AtomicFxPayload.CANCEL);
                return false;
            }
            if (!exploded && caster.isAlive() && caster.level() == world) {
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
            }
            if (!exploded && age >= AtomicSequence.DETONATION) {
                exploded = true;
                broadcast(AtomicFxPayload.BURST);
            }
            if (exploded) {
                float radius = AtomicSequence.shockRadius(age);
                var area = new AABB(center.x - radius, center.y - 14, center.z - radius,
                        center.x + radius, center.y + AtomicSequence.BEAM_HEIGHT, center.z + radius);
                for (LivingEntity entity : world.getEntitiesOfClass(LivingEntity.class, area,
                        e -> AtomicSequence.beamRadius(age) > 0 && !SpellDamage.isCaster(e, caster) && e.isAlive()
                                && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
                    double distance = Math.hypot(entity.getX() - center.x, entity.getZ() - center.z);
                    float hit = AtomicManager.damage(distance);
                    if (distance > AtomicSequence.beamRadius(age) || hit <= 0 || struck.contains(entity.getUUID())) continue;
                    if (!SpellDamage.hurt(entity, world.damageSources().indirectMagic(caster, caster), hit)) continue;
                    struck.add(entity.getUUID());
                    Vec3 push = entity.position().subtract(center).normalize().scale(1.8 * (1 - distance / AtomicSequence.MAX_RADIUS));
                    entity.push(push.x, Math.min(.8, push.length() * .4), push.z);
                    entity.hurtMarked = true;
                }
                for (var part : SpellDamage.extraTargets(world, area)) {
                    double distance = Math.hypot(part.getX() - center.x, part.getZ() - center.z);
                    var id = SpellDamage.identity(part);
                    if (distance > AtomicSequence.beamRadius(age) || struck.contains(id)) continue;
                    if (SpellDamage.hurt(part, world.damageSources().indirectMagic(caster, caster), AtomicManager.damage(distance))) {
                        struck.add(id);
                    }
                }
                if (AtomicSequence.pressure(age) > .15f && GodWandConfig.SERVER.atomicShockwaveDamage > 0 && GodWandConfig.SERVER.damageMultiplier > 0) {
                    double reach = AtomicSequence.MAX_RADIUS + 32;
                    var groundFront = new AABB(center.x - reach, center.y - 2, center.z - reach,
                            center.x + reach, center.y + 3, center.z + reach);
                    for (LivingEntity entity : world.getEntitiesOfClass(Mob.class, groundFront, LivingEntity::isAlive)) {
                        if (age - pressureHits.getOrDefault(entity.getUUID(), -100L) < 10) continue;
                        double distance = Math.hypot(entity.getX() - center.x, entity.getZ() - center.z);
                        for (int wave = 0; wave < 4; wave++) {
                            if (AtomicSequence.pressureCrosses(age, wave, distance)) {
                                pressureHits.put(entity.getUUID(), age);
                                if (SpellDamage.hurt(entity, world.damageSources().indirectMagic(caster, caster),
                                        GodWandConfig.SERVER.atomicShockwaveDamage * GodWandConfig.SERVER.damageMultiplier)) {
                                    Vec3 outward = new Vec3(entity.getX() - center.x, 0, entity.getZ() - center.z).normalize().scale(.45);
                                    entity.push(outward.x, .12, outward.z);
                                    entity.hurtMarked = true;
                                }
                                break;
                            }
                        }
                    }
                }
                if (allowTerrain && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.atomicTerrainDamage)
                        && age < AtomicSequence.BEAM_RETRACTION && AtomicSequence.beamRadius(age) > 0 && crater != null) {
                    crater.carve(world, 6000, AtomicSequence.beamRadius(age), System.nanoTime() + 8_000_000L);
                }
            }
            return true;
        }
    }

    // =========================================================================
    // 2. FUGA (Entity Caster)
    // =========================================================================
    private static final class EntityFugaTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final long started;
        long phaseAt;
        int phase = FugaFxPayload.CHARGE;
        Vec3 origin, target, position;
        FugaCrater crater;
        final Set<UUID> struck = new HashSet<>();

        EntityFugaTask(ServerLevel world, LivingEntity caster, Vec3 aimTarget, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.started = this.phaseAt = world.getGameTime();
            this.origin = this.position = caster.getEyePosition();
            Vec3 dir = aimTarget.subtract(origin);
            dir = dir.lengthSqr() < 1e-4 ? caster.getLookAngle() : dir.normalize();
            this.target = aimTarget.distanceTo(origin) > 12 ? aimTarget : FugaSequence.launchTarget(origin, dir);
            broadcast(FugaFxPayload.CHARGE);
        }

        @Override public ServerLevel world() { return world; }

        private void broadcast(int p) {
            Services.NETWORK.sendToNearby(world, origin, 256,
                    new FugaFxPayload(caster.getId(), started, origin.x, origin.y, origin.z,
                            target.x, target.y, target.z, p,
                            p == FugaFxPayload.CANCEL || p == FugaFxPayload.END ? world.getGameTime() : phaseAt));
        }

        @Override
        public void cancel(ServerLevel world) {
            broadcast(FugaFxPayload.CANCEL);
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            if (phase == FugaFxPayload.CHARGE) {
                if (!caster.isAlive() || caster.level() != world) {
                    broadcast(FugaFxPayload.CANCEL);
                    return false;
                }
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
                origin = position = caster.getEyePosition();
                if (FugaSequence.ready(now, started)) {
                    phase = FugaFxPayload.FIRE;
                    phaseAt = now;
                    broadcast(FugaFxPayload.FIRE);
                }
                return true;
            }
            if (phase == FugaFxPayload.FIRE) {
                long flightAge = now - phaseAt;
                Vec3 travel = target.subtract(origin);
                double total = Math.max(1e-4, travel.length());
                double dist = Math.min(total, FugaSequence.flightDistance(flightAge + 1));
                Vec3 nextPos = origin.add(travel.scale(dist / total));
                var hit = world.clip(new ClipContext(position, nextPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (hit.getType() == HitResult.Type.BLOCK || dist >= total - 0.5 || flightAge >= 45) {
                    position = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : nextPos;
                    origin = target = position;
                    phase = FugaFxPayload.IMPACT;
                    phaseAt = now;
                    int r = allowTerrain && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage)
                            ? GodWandConfig.SERVER.fugaTerrainRadius : 0;
                    crater = r > 0 ? new FugaCrater(BlockPos.containing(position), r) : null;
                    broadcast(FugaFxPayload.IMPACT);
                } else {
                    position = nextPos;
                }
                return true;
            }
            long age = now - phaseAt;
            if (age >= FugaSequence.END_TICK) {
                broadcast(FugaFxPayload.END);
                return false;
            }
            if (age >= FugaSequence.ORB_TICKS) {
                double reach = Math.min(FugaSequence.RADIUS, Math.max(12, GodWandConfig.SERVER.fugaTerrainRadius));
                var box = new AABB(position.x - reach, position.y - 12, position.z - reach,
                        position.x + reach, position.y + FugaSequence.COLUMN_HEIGHT, position.z + reach);
                float dmg = GodWandConfig.SERVER.fugaDamage * GodWandConfig.SERVER.damageMultiplier;
                for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, box,
                        ent -> ent.isAlive() && !SpellDamage.isCaster(ent, caster)
                                && !(ent instanceof Player p && (p.isCreative() || p.isSpectator())))) {
                    if (Math.hypot(e.getX() - position.x, e.getZ() - position.z) > reach || !struck.add(e.getUUID())) continue;
                    if (SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg) && GodWandConfig.SERVER.fugaIgniteEntities) {
                        e.setRemainingFireTicks(Math.max(e.getRemainingFireTicks(), 160));
                    }
                }
                for (var part : SpellDamage.extraTargets(world, box)) {
                    if (Math.hypot(part.getX() - position.x, part.getZ() - position.z) > reach) continue;
                    var id = SpellDamage.identity(part);
                    if (struck.add(id)) SpellDamage.hurt(part, world.damageSources().indirectMagic(caster, caster), dmg);
                }
            }
            if (allowTerrain && crater != null && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage)) {
                long deadline = System.nanoTime() + 8_000_000L;
                if (age >= 8 && age < FugaSequence.ORB_TICKS - 8) crater.upheave(world, 4000, age);
                if (FugaSequence.terrainActive(age)) crater.carve(world, 6000, deadline, age);
            }
            return true;
        }
    }

    // =========================================================================
    // 3. SILENT GATE (Entity Caster — auto skips WAIT)
    // =========================================================================
    private static final class EntitySilentGateTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final long started, seed;
        final Vec3 anchor, aimCenter;
        final float yaw;
        final int skyCircles, barrageTicks;
        SilentGateSequence.Phase phase = SilentGateSequence.Phase.BUILD;
        long phaseAt, commandedAt = -1;
        LivingEntity featured;

        EntitySilentGateTask(ServerLevel world, LivingEntity caster, Vec3 targetPos, LivingEntity targetEntity, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.started = this.phaseAt = world.getGameTime();
            this.anchor = caster.position();
            this.aimCenter = targetPos;
            this.yaw = yawTowards(anchor, targetPos, caster.getYRot());
            this.seed = started * 0x9E3779B97F4A7C15L ^ caster.getUUID().getLeastSignificantBits();
            this.skyCircles = GodWandConfig.SERVER.gateSkyCircles;
            this.barrageTicks = GodWandConfig.SERVER.gateBarrageTicks;
            this.featured = targetEntity;
            broadcast(phase.ordinal(), new int[0], new double[0]);
        }

        @Override public ServerLevel world() { return world; }

        private void broadcast(int p, int[] shots, double[] hits) {
            long at = p == SilentGatePayload.CANCEL ? world.getGameTime() : phaseAt;
            Services.NETWORK.sendToNearby(world, anchor, 256,
                    new SilentGatePayload(caster.getId(), started, at, p,
                            anchor.x, anchor.y, anchor.z, yaw, seed, skyCircles, barrageTicks,
                            shots, hits, featured == null ? SilentGatePayload.NO_FEATURED : featured.getId()));
        }

        @Override
        public void cancel(ServerLevel world) {
            broadcast(SilentGatePayload.CANCEL, new int[0], new double[0]);
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            if (phase == SilentGateSequence.Phase.BUILD) {
                if (!caster.isAlive() || caster.level() != world) {
                    broadcast(SilentGatePayload.CANCEL, new int[0], new double[0]);
                    return false;
                }
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
                if (now - started >= SilentGateSequence.BUILD_TICKS) {
                    phase = SilentGateSequence.Phase.BARRAGE;
                    phaseAt = commandedAt = now;
                    broadcast(phase.ordinal(), new int[0], new double[0]);
                    Services.NETWORK.sendToNearby(world, anchor, 256,
                            new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE, anchor.x, anchor.y, anchor.z, 0.7f, 12));
                }
                return true;
            }
            long age = now - commandedAt;
            if (phase == SilentGateSequence.Phase.BARRAGE) {
                int bAge = (int) age - SilentGateSequence.ACTIVATE_TICKS;
                if (bAge >= 0 && bAge % 4 == 0) {
                    fireVolley(bAge);
                }
                if (age >= SilentGateSequence.ACTIVATE_TICKS + barrageTicks) {
                    phase = SilentGateSequence.Phase.END;
                    phaseAt = now;
                    broadcast(phase.ordinal(), new int[0], new double[0]);
                }
                return true;
            }
            return age < SilentGateSequence.endTick(barrageTicks) + SilentGateSequence.RETURN_TICKS;
        }

        private void fireVolley(int bAge) {
            var cfg = GodWandConfig.SERVER;
            double scanR = Math.min(cfg.gateTargetRadius, 64);
            var box = new AABB(aimCenter, aimCenter).inflate(scanR, 32, scanR);
            List<LivingEntity> targets = world.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !SpellDamage.isCaster(e, caster) && SpellDamage.affects(e, caster));
            if (featured != null && (!featured.isAlive() || !SpellDamage.affects(featured, caster))) featured = null;
            if (featured == null && !targets.isEmpty()) featured = targets.get(0);
            int count = Math.min(4, Math.max(2, targets.size()));
            int[] shots = new int[count];
            double[] hits = new double[count * 3];
            float dmg = cfg.gateBeamDamage * cfg.damageMultiplier;
            var rand = world.getRandom();
            for (int i = 0; i < count; i++) {
                int circle = Math.floorMod((bAge * 7 + i * 19), Math.max(1, skyCircles));
                Vec3 at;
                if (i < targets.size()) {
                    LivingEntity t = targets.get((bAge + i) % targets.size());
                    at = t.position();
                    SpellDamage.hurt(t, world.damageSources().indirectMagic(caster, caster), dmg);
                } else {
                    double ang = rand.nextDouble() * Math.PI * 2.0;
                    double rad = 2.0 + rand.nextDouble() * 14.0;
                    double hx = aimCenter.x + Math.cos(ang) * rad;
                    double hz = aimCenter.z + Math.sin(ang) * rad;
                    int hy = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(hx), Mth.floor(hz));
                    at = new Vec3(hx, hy, hz);
                }
                shots[i] = circle;
                hits[3 * i] = at.x;
                hits[3 * i + 1] = at.y;
                hits[3 * i + 2] = at.z;
                if (allowTerrain && cfg.terrain(cfg.gateTerrainDamage)) {
                    SilentGateManager.queueEntityCrater(world, at);
                }
            }
            broadcast(phase.ordinal(), shots, hits);
        }
    }

    // =========================================================================
    // 4. SWORD RAIN (Entity Caster — auto skips WAIT, never hijacks player cam)
    // =========================================================================
    private static final class EntitySwordRainTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final long started, seed;
        final Vec3 anchor, finisher;
        final float yaw;
        final int skySwords;
        final double radius;
        SwordRainSequence.Phase phase = SwordRainSequence.Phase.BUILD;
        long phaseAt, commandedAt = -1;
        LivingEntity featured;
        boolean finisherStruck, flank1Struck, flank2Struck;

        EntitySwordRainTask(ServerLevel world, LivingEntity caster, Vec3 targetPos, LivingEntity targetEntity, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.started = this.phaseAt = world.getGameTime();
            this.anchor = caster.position();
            this.yaw = yawTowards(anchor, targetPos, caster.getYRot());
            this.seed = started * 0x9E3779B97F4A7C15L ^ caster.getUUID().getLeastSignificantBits();
            this.skySwords = GodWandConfig.SERVER.swordSkySwords;
            this.radius = GodWandConfig.SERVER.swordTargetRadius;
            this.featured = targetEntity;
            int fx = Mth.floor(targetPos.x), fz = Mth.floor(targetPos.z);
            double gy = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
            this.finisher = new Vec3(targetPos.x, Math.min(targetPos.y, gy), targetPos.z);
            broadcast(phase.ordinal(), new int[0], new double[0]);
        }

        @Override public ServerLevel world() { return world; }

        private void broadcast(int p, int[] ids, double[] hits) {
            long at = p == SwordRainPayload.CANCEL ? world.getGameTime() : phaseAt;
            Services.NETWORK.sendToNearby(world, anchor, 256,
                    new SwordRainPayload(caster.getId(), started, at, p,
                            anchor.x, anchor.y, anchor.z, yaw, seed, skySwords, radius,
                            finisher.x, finisher.y, finisher.z,
                            featured == null ? SwordRainPayload.NO_FEATURED : featured.getId(), ids, hits));
        }

        @Override
        public void cancel(ServerLevel world) {
            broadcast(SwordRainPayload.CANCEL, new int[0], new double[0]);
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            if (phase == SwordRainSequence.Phase.BUILD) {
                if (!caster.isAlive() || caster.level() != world) {
                    broadcast(SwordRainPayload.CANCEL, new int[0], new double[0]);
                    return false;
                }
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
                if (now - started >= SwordRainSequence.BUILD_TICKS) {
                    phase = SwordRainSequence.Phase.ATTACK;
                    phaseAt = commandedAt = now;
                    broadcast(phase.ordinal(), new int[0], new double[0]);
                }
                return true;
            }
            long age = now - commandedAt;
            if (phase == SwordRainSequence.Phase.ATTACK) {
                if (allowTerrain && age >= SwordRainSequence.A2 && age < SwordRainSequence.A6
                        && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.swordTerrainDamage)) {
                    SwordRainManager.carveRainCraters(world, finisher, seed, (int) age);
                }
                if (age >= SwordRainSequence.RAIN_FROM && age <= SwordRainSequence.A6 && age % 5 == 0) {
                    strikeRainTargets();
                }
                if (!finisherStruck && age >= SwordRainSequence.IMPACTS[0]) {
                    finisherStruck = true;
                    strikeFinisher();
                }
                if (!flank1Struck && age >= SwordRainSequence.IMPACTS[1]) {
                    flank1Struck = true;
                    strikeFlank(1);
                }
                if (!flank2Struck && age >= SwordRainSequence.IMPACTS[2]) {
                    flank2Struck = true;
                    strikeFlank(2);
                }
                if (age >= SwordRainSequence.FINISH_TO) {
                    phase = SwordRainSequence.Phase.END;
                    phaseAt = now;
                    broadcast(phase.ordinal(), new int[0], new double[0]);
                }
                return true;
            }
            return age < SwordRainSequence.FINISH_TO + SwordRainSequence.END_TICKS;
        }

        private void strikeRainTargets() {
            var cfg = GodWandConfig.SERVER;
            var box = new AABB(finisher, finisher).inflate(Math.min(48, radius), 24, Math.min(48, radius));
            List<LivingEntity> targets = world.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !SpellDamage.isCaster(e, caster) && SpellDamage.affects(e, caster));
            if (targets.isEmpty()) return;
            int n = Math.min(6, targets.size());
            int[] ids = new int[n];
            double[] hits = new double[n * 3];
            float dmg = cfg.swordDamage * cfg.damageMultiplier;
            for (int i = 0; i < n; i++) {
                LivingEntity t = targets.get(i);
                SpellDamage.hurt(t, world.damageSources().indirectMagic(caster, caster), dmg);
                ids[i] = t.getId();
                hits[3 * i] = t.getX();
                hits[3 * i + 1] = t.getY();
                hits[3 * i + 2] = t.getZ();
            }
            broadcast(phase.ordinal(), ids, hits);
        }

        private void strikeFinisher() {
            var cfg = GodWandConfig.SERVER;
            double blastR = Math.max(12, cfg.swordFinisherRadius * 1.2);
            var box = new AABB(finisher, finisher).inflate(blastR, 28, blastR);
            float dmg = cfg.swordFinisherDamage * cfg.damageMultiplier;
            for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent.isAlive() && !SpellDamage.isCaster(ent, caster) && SpellDamage.affects(ent, caster))) {
                if (e.position().distanceTo(finisher) <= blastR) {
                    SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg);
                }
            }
            SpellDamage.hurtExtras(world, box, world.damageSources().indirectMagic(caster, caster), e -> dmg);
            if (allowTerrain && cfg.terrain(cfg.swordTerrainDamage)) {
                SwordRainManager.carveImpact(world, anchor, finisher, seed);
            }
            Services.NETWORK.sendToNearby(world, finisher, 256,
                    new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE, finisher.x, finisher.y, finisher.z, 1.0f, 30));
        }

        private void strikeFlank(int k) {
            var cfg = GodWandConfig.SERVER;
            Vec3 p = SwordRainSequence.bladePoint(anchor, finisher, k);
            float half = cfg.swordFinisherDamage * cfg.damageMultiplier * 0.5f;
            double r = cfg.swordFinisherRadius * 0.8;
            if (r > 0) {
                var box = new AABB(p, p).inflate(r, 28, r);
                for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, box,
                        ent -> ent.isAlive() && !SpellDamage.isCaster(ent, caster) && SpellDamage.affects(ent, caster))) {
                    double d = e.position().distanceTo(p);
                    if (d <= r) {
                        SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster),
                                (float) (half * Math.max(0.25, 1.0 - d / r)));
                    }
                }
                SpellDamage.hurtExtras(world, box, world.damageSources().indirectMagic(caster, caster), e -> half);
            }
            if (allowTerrain && cfg.terrain(cfg.swordTerrainDamage)) {
                SwordRainManager.carveFlank(world, p, seed + k);
            }
            Services.NETWORK.sendToNearby(world, p, 256,
                    new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE, p.x, p.y, p.z, 0.9f, 24));
        }
    }

    // =========================================================================
    // 5. BLUE / RED / HOLLOW PURPLE (Entity Caster — all 5 subActions)
    // =========================================================================
    private static final class EntityPurpleShotTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final Vec3 target;
        int age;
        boolean fired;
        Vec3 pos, dir;
        double flown;
        final Set<UUID> struck = new HashSet<>();

        EntityPurpleShotTask(ServerLevel world, LivingEntity caster, Vec3 target, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.target = target;
            this.allowTerrain = allowTerrain;
            Vec3 eye = caster.getEyePosition();
            Services.NETWORK.sendToNearby(world, eye, 256,
                    new BlueRedPayload(BlueRedPayload.SHOT_START, caster.getId(), -1, 0, eye.x, eye.y, eye.z, 0, 0, 0, 0));
        }

        @Override public ServerLevel world() { return world; }

        @Override
        public void cancel(ServerLevel world) {
            Vec3 at = pos != null ? pos : caster.getEyePosition();
            Services.NETWORK.sendToNearby(world, at, 256,
                    new BlueRedPayload(BlueRedPayload.SHOT_END, caster.getId(), -1, 0, at.x, at.y, at.z, 0, 0, 0, 1));
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            var cfg = GodWandConfig.SERVER;
            if (!fired) {
                if (!caster.isAlive() || caster.level() != world) { cancel(world); return false; }
                age++;
                if (age >= BlueRedRules.SHOT_FORM) {
                    fired = true;
                    Vec3 eye = caster.getEyePosition();
                    Vec3 delta = target.subtract(eye);
                    dir = delta.lengthSqr() < 1e-4 ? caster.getLookAngle().normalize() : delta.normalize();
                    pos = eye.add(dir.scale(BlueRedRules.SHOT_AHEAD));
                    Services.NETWORK.sendToNearby(world, pos, 256,
                            new BlueRedPayload(BlueRedPayload.SHOT_FIRE, caster.getId(), -1, 0, pos.x, pos.y, pos.z, dir.x, dir.y, dir.z, 0));
                }
                return true;
            }
            Vec3 from = pos, to = from.add(dir.scale(BlueRedRules.SHOT_SPEED));
            if (world.getChunkSource().getChunkNow(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4) == null) {
                finish(from);
                return false;
            }
            float damage = (float) (cfg.purpleDamage * cfg.damageMultiplier * 0.25 * Math.max(0.5, cfg.smallPurpleStrength));
            double reach = BlueRedRules.SHOT_RADIUS + 1.0;
            for (Entity e : world.getEntities((Entity) null, new AABB(from, to).inflate(reach + 1), Entity::isAlive)) {
                if (SpellDamage.isCaster(e, caster) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, caster)) continue;
                Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
                if (BlueRedRules.distanceToSegment(mid, from, to) > reach + e.getBbWidth() * 0.5 || !struck.add(e.getUUID())) continue;
                if (e instanceof LivingEntity) SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), damage);
                e.push(dir.x * 2.0, dir.y * 2.0 + 0.45, dir.z * 2.0);
                e.hurtMarked = true;
            }
            if (allowTerrain && cfg.terrain(cfg.purpleTerrainDamage)) {
                long deadline = System.nanoTime() + 6_000_000L;
                for (double step = 0; step <= BlueRedRules.SHOT_SPEED; step += 0.8) {
                    BlueEater.carve(world, from.add(dir.scale(step)), BlueRedRules.SHOT_CARVE, 6000, deadline, Integer.MAX_VALUE, null, true);
                }
            }
            pos = to;
            flown += BlueRedRules.SHOT_SPEED;
            if (flown >= BlueRedRules.SHOT_RANGE) {
                finish(to);
                return false;
            }
            return true;
        }

        private void finish(Vec3 at) {
            Services.NETWORK.sendToNearby(world, at, 256,
                    new BlueRedPayload(BlueRedPayload.SHOT_END, caster.getId(), -1, 0, at.x, at.y, at.z, 0, 0, 0, 0));
        }
    }

    private static final class EntityRedTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final Vec3 target;
        int chargeAge, flightAge;
        boolean fired;
        Vec3 origin, dir;
        final Set<UUID> struck = new HashSet<>();

        EntityRedTask(ServerLevel world, LivingEntity caster, Vec3 target, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.target = target;
            this.allowTerrain = allowTerrain;
            Vec3 eye = caster.getEyePosition();
            Services.NETWORK.sendToNearby(world, eye, 256,
                    new BlueRedPayload(BlueRedPayload.RED_CHARGE, caster.getId(), -1, 0, eye.x, eye.y, eye.z, 0, 0, 0, 0));
        }

        @Override public ServerLevel world() { return world; }

        @Override
        public void cancel(ServerLevel world) {
            Vec3 eye = caster.getEyePosition();
            Services.NETWORK.sendToNearby(world, eye, 256,
                    new BlueRedPayload(BlueRedPayload.RED_CANCEL, caster.getId(), -1, 0, eye.x, eye.y, eye.z, 0, 0, 0, 0));
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            var cfg = GodWandConfig.SERVER;
            if (!fired) {
                if (!caster.isAlive() || caster.level() != world) { cancel(world); return false; }
                chargeAge++;
                if (chargeAge >= Math.max(10, BlueRedRules.RED_MIN_CHARGE + 6)) {
                    fired = true;
                    Vec3 eye = caster.getEyePosition();
                    Vec3 delta = target.subtract(eye);
                    dir = delta.lengthSqr() < 1e-4 ? caster.getLookAngle().normalize() : delta.normalize();
                    origin = eye.add(dir.scale(1.5));
                    Services.NETWORK.sendToNearby(world, origin, 256,
                            new BlueRedPayload(BlueRedPayload.RED_FIRE, caster.getId(), -1, 0, origin.x, origin.y, origin.z, dir.x, dir.y, dir.z, 100));
                }
                return true;
            }
            double range = cfg.redRange;
            Vec3 from = BlueRedRules.redAt(origin, dir, BlueRedRules.RED_SPEED, flightAge);
            flightAge++;
            boolean last = flightAge * BlueRedRules.RED_SPEED >= range;
            Vec3 to = last ? origin.add(dir.scale(range)) : BlueRedRules.redAt(origin, dir, BlueRedRules.RED_SPEED, flightAge);
            if (world.getChunkSource().getChunkNow(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4) == null) {
                endRed(from);
                return false;
            }
            var ground = world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (ground.getType() == HitResult.Type.BLOCK) { to = ground.getLocation(); last = true; }
            float dmg = (float) (cfg.redDamage * cfg.damageMultiplier);
            for (Entity e : world.getEntities((Entity) null, new AABB(from, to).inflate(BlueRedRules.RED_HIT_RADIUS + 1), Entity::isAlive)) {
                if (!(e instanceof LivingEntity) || SpellDamage.isCaster(e, caster) || e.isSpectator() || !SpellDamage.affects(e, caster)) continue;
                Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
                if (BlueRedRules.distanceToSegment(mid, from, to) <= BlueRedRules.RED_HIT_RADIUS + e.getBbWidth() * 0.5 && struck.add(e.getUUID())) {
                    SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg);
                    e.push(dir.x * 1.8, 0.45, dir.z * 1.8);
                    e.hurtMarked = true;
                    Services.NETWORK.sendToNearby(world, mid, 256,
                            new BlueRedPayload(BlueRedPayload.RED_HIT, caster.getId(), -1, 0, mid.x, mid.y, mid.z, dir.x, dir.y, dir.z, 0));
                }
            }
            if (allowTerrain && cfg.terrain(cfg.redTerrainDamage)) {
                long deadline = System.nanoTime() + 6_000_000L;
                double len = from.distanceTo(to);
                for (double s = 0; s <= len; s += 1.0) {
                    BlueEater.carve(world, from.add(dir.scale(s)), cfg.redTunnelRadius, 4000, deadline, Integer.MAX_VALUE, null, true);
                }
            }
            if (last) {
                double radius = Math.max(cfg.redCraterRadius, 2);
                for (Entity e : world.getEntities((Entity) null, new AABB(to, to).inflate(radius), Entity::isAlive)) {
                    if (SpellDamage.isCaster(e, caster) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, caster)) continue;
                    if (e.position().distanceTo(to) > radius) continue;
                    if (e instanceof LivingEntity) SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg);
                }
                if (allowTerrain && cfg.terrain(cfg.redTerrainDamage) && cfg.redCraterRadius > 0) {
                    BlueEater.carve(world, to, Math.max(2, cfg.redCraterRadius), 12000, System.nanoTime() + 8_000_000L, Integer.MAX_VALUE, null, true);
                }
                endRed(to);
                return false;
            }
            return true;
        }

        private void endRed(Vec3 at) {
            Services.NETWORK.sendToNearby(world, at, 256,
                    new BlueRedPayload(BlueRedPayload.RED_END, caster.getId(), -1, 0, at.x, at.y, at.z, dir.x, dir.y, dir.z, 0));
        }
    }

    private static final class EntityPurpleNukeTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final Vec3 center;
        final boolean allowTerrain;
        int age;

        EntityPurpleNukeTask(ServerLevel world, LivingEntity caster, Vec3 target, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.center = target.add(0, BlueRedRules.PURPLE_LIFT, 0);
            this.allowTerrain = allowTerrain;
            BlueEater.prepare(GodWandConfig.SERVER.purpleRadius);
            Services.NETWORK.sendToNearby(world, center, 256,
                    new BlueRedPayload(BlueRedPayload.PURPLE, caster.getId(), caster.getId(), 0, center.x, center.y, center.z, 0, 0, 0, 0));
        }

        @Override public ServerLevel world() { return world; }
        @Override public void cancel(ServerLevel world) {}

        @Override
        public boolean tick(ServerLevel world, long now) {
            age++;
            var cfg = GodWandConfig.SERVER;
            if (age == BlueRedRules.PURPLE_DETONATE) {
                double reach = Math.max(16, cfg.purpleRadius * 1.4);
                float dmg = (float) (cfg.purpleDamage * cfg.damageMultiplier);
                for (Entity e : world.getEntities((Entity) null, new AABB(center, center).inflate(reach), Entity::isAlive)) {
                    if (SpellDamage.isCaster(e, caster) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, caster)) continue;
                    if (e.position().distanceTo(center) > reach) continue;
                    if (e instanceof LivingEntity) SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg);
                }
            }
            if (allowTerrain && cfg.terrain(cfg.purpleTerrainDamage)
                    && age >= BlueRedRules.PURPLE_DETONATE && age <= BlueRedRules.PURPLE_DETONATE + 24) {
                BlueEater.carve(world, center, cfg.purpleRadius, 6000, System.nanoTime() + 8_000_000L, 4500, null, true);
            }
            return age < BlueRedRules.PURPLE_CINEMATIC;
        }
    }

    private static final class EntitySmallPurpleTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final Vec3 at;
        final boolean allowTerrain;
        int age;

        EntitySmallPurpleTask(ServerLevel world, LivingEntity caster, Vec3 at, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.at = at;
            this.allowTerrain = allowTerrain;
            Services.NETWORK.sendToNearby(world, at, 256,
                    new BlueRedPayload(BlueRedPayload.PURPLE_SMALL, caster.getId(), caster.getId(), 0, at.x, at.y, at.z, 0, 0, 0, 80));
        }

        @Override public ServerLevel world() { return world; }
        @Override public void cancel(ServerLevel world) {}

        @Override
        public boolean tick(ServerLevel world, long now) {
            if (++age >= BlueRedRules.SMALL_END) return false;
            if (age != BlueRedRules.SMALL_DETONATE) return true;
            var cfg = GodWandConfig.SERVER;
            int crater = Math.max(4, (int) Math.round(cfg.purpleRadius * 0.30 * Math.max(0.5, cfg.smallPurpleStrength)));
            double reach = crater * 1.5;
            float dmg = (float) (cfg.purpleDamage * cfg.damageMultiplier * 0.25 * Math.max(0.5, cfg.smallPurpleStrength));
            for (Entity e : world.getEntities((Entity) null, new AABB(at, at).inflate(reach), Entity::isAlive)) {
                if (SpellDamage.isCaster(e, caster) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, caster)) continue;
                if (e.position().distanceTo(at) > reach) continue;
                if (e instanceof LivingEntity) SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster), dmg);
            }
            if (allowTerrain && cfg.terrain(cfg.purpleTerrainDamage)) {
                BlueEater.carve(world, at, crater, 12000, System.nanoTime() + 8_000_000L, Integer.MAX_VALUE, null, true);
            }
            return true;
        }
    }

    private static final class EntityBlueTask implements ChanneledTask {
        final ServerLevel world;
        final LivingEntity caster;
        final Vec3 pos;
        final boolean allowTerrain;
        int age;

        EntityBlueTask(ServerLevel world, LivingEntity caster, Vec3 pos, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.pos = pos.add(0, 2.0, 0);
            this.allowTerrain = allowTerrain;
            Services.NETWORK.sendToNearby(world, this.pos, 256,
                    new BlueRedPayload(BlueRedPayload.BLUE, caster.getId(), -1, BlueRedRules.BlueState.READY.ordinal(),
                            this.pos.x, this.pos.y, this.pos.z, 0, 0, 0, 0));
        }

        @Override public ServerLevel world() { return world; }

        @Override
        public void cancel(ServerLevel world) {
            Services.NETWORK.sendToNearby(world, pos, 256,
                    new BlueRedPayload(BlueRedPayload.BLUE_GONE, caster.getId(), -1, 0, pos.x, pos.y, pos.z, 0, 0, 0, 0));
        }

        @Override
        public boolean tick(ServerLevel world, long now) {
            age++;
            var cfg = GodWandConfig.SERVER;
            if (age % 2 == 0) {
                Services.NETWORK.sendToNearby(world, pos, 256,
                        new BlueRedPayload(BlueRedPayload.BLUE, caster.getId(), -1, BlueRedRules.BlueState.READY.ordinal(),
                                pos.x, pos.y, pos.z, 0, 0, 0, 0));
            }
            double pullR = Math.max(8, cfg.bluePullRadius);
            for (Entity e : world.getEntities((Entity) null, new AABB(pos, pos).inflate(pullR), Entity::isAlive)) {
                if (!(e instanceof LivingEntity) || SpellDamage.isCaster(e, caster) || e.isSpectator() || !SpellDamage.affects(e, caster)) continue;
                Vec3 toCenter = pos.subtract(e.position());
                double dist = toCenter.length();
                if (dist > pullR) continue;
                if (dist > 0.6) {
                    Vec3 pull = toCenter.scale(0.18 / dist);
                    e.push(pull.x, pull.y, pull.z);
                    e.hurtMarked = true;
                }
                if (age % 10 == 0 && dist <= BlueRedRules.BLUE_RADIUS + 2.0) {
                    SpellDamage.hurt(e, world.damageSources().indirectMagic(caster, caster),
                            (float) (cfg.blueCoreDamage * cfg.damageMultiplier));
                }
            }
            if (allowTerrain && cfg.terrain(cfg.blueTerrainDamage) && age % 4 == 0) {
                BlueEater.carve(world, pos, Math.max(2, cfg.blueEatRadius), 600, System.nanoTime() + 4_000_000L, 6, null, true);
            }
            if (age >= 100) {
                cancel(world);
                return false;
            }
            return true;
        }
    }
}
