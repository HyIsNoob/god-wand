package net.godwand.neoforge.crimson;

import net.godwand.config.GodWandConfig;
import net.godwand.skill.SpellDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static java.lang.Math.*;
import static net.godwand.neoforge.crimson.CrimsonNet.*;
import static net.godwand.neoforge.crimson.CrimsonNet.Kind.*;

/**
 * Server-side companion / non-player {@link LivingEntity} runner for Crimson Shrine
 * (domain open, Rend combo, Cleave with collision-safe dash, and World Slash).
 * Reuses {@link CrimsonTerrain}, {@link CrimsonNet.Fx}, {@link CrimsonRules}, and {@link CrimsonServer}
 * damage/protection rules so nearby players see and hear every effect without camera hijack.
 */
public final class CrimsonEntitySupport {
    private static final int[] PLANES = {0, 30, -30, 60, -15, -60, 45, -45, 15, 90};
    private static final Map<UUID, EntityShrineDomain> DOMAINS = new LinkedHashMap<>();
    private static final Map<UUID, ComboState> COMBOS = new HashMap<>();
    private static final List<BackgroundTerrain> TERRAIN_JOBS = new ArrayList<>();
    private static final List<BackgroundPursuit> PURSUITS = new ArrayList<>();

    private static final class ComboState {
        int rendStep, rendExpires, planeIndex;
    }

    private record BackgroundTerrain(ServerLevel world, CrimsonTerrain terrain) {}

    private static final class BackgroundPursuit {
        final ServerLevel world;
        final LivingEntity caster;
        final Mob mob;
        final Vec3 away;
        final double launchY;
        final int start;
        int next, stalled;
        float health;

        BackgroundPursuit(ServerLevel world, LivingEntity caster, Mob mob, Vec3 away, int now) {
            this.world = world;
            this.caster = caster;
            this.mob = mob;
            this.away = away;
            this.launchY = mob.getY();
            this.start = now;
            this.next = now + PURSUIT_PERIOD;
            this.health = mob.getHealth();
        }
    }

    private CrimsonEntitySupport() {}

    public static void clearAll() {
        for (var dom : List.copyOf(DOMAINS.values())) dom.forceClose(true);
        DOMAINS.clear();
        COMBOS.clear();
        TERRAIN_JOBS.clear();
        PURSUITS.clear();
    }

    public static boolean hasActiveDomain(UUID casterId) {
        if (casterId == null) return false;
        EntityShrineDomain dom = DOMAINS.get(casterId);
        return dom != null && !dom.ended && dom.closing < 0;
    }

    public static boolean closeDomain(UUID casterId) {
        if (casterId == null) return false;
        EntityShrineDomain dom = DOMAINS.get(casterId);
        if (dom == null || dom.ended || dom.closing >= 0) return false;
        dom.closeNow(tickOf(dom.world));
        if (dom.ended) DOMAINS.remove(casterId, dom);
        return true;
    }

    public static void tick(ServerLevel world) {
        int now = tickOf(world);
        if (!DOMAINS.isEmpty()) {
            for (var it = DOMAINS.values().iterator(); it.hasNext(); ) {
                EntityShrineDomain dom = it.next();
                if (dom.world != world) continue;
                if (!dom.tick(now)) it.remove();
            }
        }
        if (!TERRAIN_JOBS.isEmpty()) {
            for (var it = TERRAIN_JOBS.iterator(); it.hasNext(); ) {
                BackgroundTerrain job = it.next();
                if (job.world != world) continue;
                job.terrain.tick(now);
                if (job.terrain.empty()) it.remove();
            }
        }
        if (!PURSUITS.isEmpty()) {
            for (var it = PURSUITS.iterator(); it.hasNext(); ) {
                BackgroundPursuit p = it.next();
                if (p.world != world) continue;
                if (!tickPursuit(p, now)) it.remove();
            }
        }
    }

    private static int tickOf(ServerLevel world) {
        return world.getServer() != null ? world.getServer().getTickCount() : (int) world.getGameTime();
    }

    private static Vec3 aimDir(LivingEntity caster, Vec3 from, Vec3 targetPos, LivingEntity targetEntity) {
        Vec3 dest = targetEntity != null && targetEntity.isAlive() && targetEntity.level() == caster.level()
                ? targetEntity.getBoundingBox().getCenter() : targetPos;
        Vec3 delta = dest == null ? Vec3.ZERO : dest.subtract(from);
        if (delta.lengthSqr() < 1.0e-6) {
            Vec3 look = caster.getLookAngle();
            return look.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : look.normalize();
        }
        return delta.normalize();
    }

    private static boolean hurtEntity(ServerLevel level, LivingEntity caster, LivingEntity target, double raw) {
        if (!CrimsonServer.validEntityTarget(level, caster, target)) return false;
        float damage = (float) (raw * GodWandConfig.skillDamageMultiplier(CrimsonServer.MODE, 1)
                * (target instanceof Player ? CrimsonRules.PVP.get() : 1));
        return damage > 0 && CrimsonServer.applyEntityHit(level, target, caster, damage);
    }

    private static void strike(ServerLevel level, LivingEntity caster, Vec3 start, Vec3 dir, float angle,
                               float width, int stage, boolean worldSlash, boolean inDomain,
                               CrimsonTerrain terrain, int now) {
        Vec3 u = axis(dir, angle);
        Vec3 normal = u.cross(dir);
        double reach = worldSlash ? 192 : rendRange(stage);
        double half = width / 2.0;
        int contacts = 0;
        AABB box = new AABB(start, start.add(dir.scale(reach))).inflate(half + 2.0);
        CrimsonServer.strikeExtras(level,caster,box,start,dir,u,normal,reach,half,worldSlash,stage,inDomain,terrain);
        for (LivingEntity e : SpellDamage.collectLivingTargets(level, box, t -> CrimsonServer.validEntityTarget(level, caster, t))) {
            Vec3 rel = e.getBoundingBox().getCenter().subtract(start);
            double z = rel.dot(dir);
            double r = max(e.getBbWidth(), e.getBbHeight()) * 0.55;
            if (z < -r || z > reach + r || abs(rel.dot(u)) > half + r || abs(rel.dot(normal)) > r + (worldSlash ? 0.95 : 0.46)) continue;
            if (!worldSlash && !caster.hasLineOfSight(e)) continue;
            var cfg = GodWandConfig.SERVER;
            double raw = worldSlash ? cfg.worldSlashDamage
                    : stage == 4 ? cfg.rendFinalDamage : inDomain ? cfg.rendDomainDamage : cfg.rendDamage;
            boolean landed = hurtEntity(level, caster, e, raw);
            if (landed && contacts++ < 6) {
                CrimsonServer.broadcastFx(level, new Fx(CONTACT, caster.getId(), e.getBoundingBox().getCenter(), dir, angle,
                        Mth.clamp((float) max(e.getBbWidth(), e.getBbHeight() * 0.69f), 0.7f, 2.6f), e.getId(), 0));
            }
        }
        if (terrain != null) {
            terrain.line(start, dir, u, (int) reach, (int) half, worldSlash, now);
            terrain.tick(now);
            if (!terrain.empty()) TERRAIN_JOBS.add(new BackgroundTerrain(level, terrain));
        }
    }

    private static void startPursuit(ServerLevel level, LivingEntity caster, Mob mob, Vec3 away, int now) {
        CrimsonServer.juggle(mob, away, mob.getY(), 0);
        CrimsonServer.broadcastFx(level, new Fx(PURSUIT, caster.getId(), mob.getBoundingBox().getCenter(), away,
                Math.floorMod(now * 37 + mob.getId() * 79, 180),
                Mth.clamp(mob.getBbHeight(), 0.7f, 3.4f), mob.getId(), 0));
        PURSUITS.removeIf(p -> p.mob == mob);
        PURSUITS.add(new BackgroundPursuit(level, caster, mob, away, now));
    }

    private static boolean tickPursuit(BackgroundPursuit p, int now) {
        if (now - p.start >= PURSUIT_LIMIT || !p.caster.isAlive() || p.caster.level() != p.world
                || !CrimsonServer.validEntityTarget(p.world, p.caster, p.mob) || p.mob.isRemoved()
                || p.caster.distanceToSqr(p.mob) > 48 * 48) {
            return false;
        }
        if (now < p.next) {
            if (now != p.start) CrimsonServer.juggle(p.mob, p.away, p.launchY, now - p.start);
            return true;
        }
        int inv = CrimsonServer.invulnTime(p.mob);
        if (inv > 10 && p.stalled < 5) {
            CrimsonServer.broadcastFx(p.world, new Fx(PURSUIT, p.caster.getId(), p.mob.getBoundingBox().getCenter(), p.away,
                    Math.floorMod(now * 37 + p.mob.getId() * 79, 180),
                    Mth.clamp(p.mob.getBbHeight(), 0.7f, 3.4f), p.mob.getId(), 0));
            p.next = now + min(5, inv - 10);
            p.stalled++;
            return true;
        }
        if (!hurtEntity(p.world, p.caster, p.mob, GodWandConfig.SERVER.pursuitDamage) || !p.mob.isAlive()) {
            return false;
        }
        p.stalled = p.mob.getHealth() < p.health ? 0 : p.stalled + 1;
        p.health = p.mob.getHealth();
        if (p.stalled >= 5) return false;
        CrimsonServer.juggle(p.mob, p.away, p.launchY, now - p.start);
        CrimsonServer.broadcastFx(p.world, new Fx(PURSUIT, p.caster.getId(), p.mob.getBoundingBox().getCenter(), p.away,
                Math.floorMod(now * 37 + p.mob.getId() * 79, 180),
                Mth.clamp(p.mob.getBbHeight(), 0.7f, 3.4f), p.mob.getId(), 0));
        p.next = now + PURSUIT_PERIOD;
        return true;
    }

    // =========================================================================
    // 1. CRIMSON DOMAIN (Open + Active Lifecycle)
    // =========================================================================
    public static final class EntityShrineDomain {
        public final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final Vec3 centre, facing;
        final int started, domainEnd, radius;
        final CrimsonTerrain terrain;
        int closing = -1, outside;
        boolean extra = true, ended;

        EntityShrineDomain(ServerLevel world, LivingEntity caster, Vec3 targetPos, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.centre = caster.position();
            Vec3 flat = targetPos == null ? Vec3.ZERO : targetPos.subtract(centre).multiply(1, 0, 1);
            this.facing = flat.lengthSqr() > 1.0e-4 ? flat.normalize() : Vec3.directionFromRotation(0, caster.getYRot());
            this.started = tickOf(world);
            this.domainEnd = ACTIVE + GodWandConfig.SERVER.shrineDomainTicks;
            this.radius = CrimsonRules.RADIUS.get();
            this.terrain = CrimsonTerrain.forEntity(world, caster, allowTerrain);
            CrimsonServer.broadcastFx(world, new Fx(OPEN, caster.getId(), centre, facing, 0, radius, 0, 0, domainEnd));
        }

        boolean opening(int now) {
            return !ended && closing < 0 && now - started < ACTIVE;
        }

        boolean active(int now) {
            return !ended && closing < 0 && now - started >= ACTIVE;
        }

        void closeNow(int now) {
            if (ended || closing >= 0) return;
            if (opening(now)) {
                ended = true;
                extra = false;
                terrain.clear();
                CrimsonServer.broadcastFx(world, new Fx(CLEAR, caster.getId(), centre, facing, 0, radius, 0, 0));
            } else {
                extra = false;
                closing = now;
                terrain.clearDomain();
                CrimsonServer.broadcastFx(world, new Fx(CLOSE, caster.getId(), centre, facing, 0, radius, 0, 0));
            }
        }

        void forceClose(boolean sendClear) {
            if (ended) return;
            ended = true;
            extra = false;
            terrain.clear();
            if (sendClear) {
                CrimsonServer.broadcastFx(world, new Fx(CLEAR, caster.getId(), centre, facing, 0, radius, 0, 0));
            }
        }

        boolean tick(int now) {
            if (ended) return false;
            if (!caster.isAlive() || caster.isRemoved() || caster.level() != world) {
                forceClose(true);
                return false;
            }
            if (closing >= 0) {
                terrain.tick(now);
                if (now - closing >= 26) {
                    ended = true;
                    terrain.clear();
                    return false;
                }
                return true;
            }
            int t = now - started;
            if (t < ACTIVE) {
                terrain.tick(now);
                return true;
            }
            if (!CrimsonNet.inside(caster.position(), centre, radius)) {
                if (++outside > 100) {
                    closeNow(now);
                    return !ended;
                }
            } else {
                outside = 0;
            }
            int a = t - ACTIVE;
            if (t >= domainEnd) {
                closeNow(now);
                return !ended;
            }
            if (a % 20 == 0 && CrimsonNet.inside(caster.position(), centre, radius)) {
                CrimsonServer.applyShrineBuffs(caster);
            }
            if (a % 10 == 0) {
                cutTargets(now);
            }
            if (allowTerrain) {
                terrain.domain(centre, radius, a);
            }
            terrain.tick(now);
            if (a % 60 == 0) {
                CrimsonServer.broadcastFx(world, new Fx(SYNC, caster.getId(), centre, facing, 0, radius, extra ? 1 : 0, t, domainEnd));
            }
            return true;
        }

        private void cutTargets(int now) {
            int sent = 0;
            AABB box = new AABB(centre.add(-radius, -50, -radius), centre.add(radius, 100, radius));
            CrimsonServer.extras(world,caster,box,GodWandConfig.SERVER.shrineDamage,terrain!=null&&terrain.enabled(3),e->CrimsonNet.inside(e.position(),centre,radius));
            for (LivingEntity e : SpellDamage.collectLivingTargets(world, box,
                    x -> CrimsonNet.inside(x.position(), centre, radius) && CrimsonServer.validEntityTarget(world, caster, x))) {
                if (!hurtEntity(world, caster, e, GodWandConfig.SERVER.shrineDamage)) continue;
                Vec3 away = e.position().subtract(centre).multiply(1, 0, 1);
                if (away.lengthSqr() < 0.01) away = facing;
                away = away.normalize();
                if (e.isAlive() && !e.isPassenger() && (!(e instanceof Mob m) || !CrimsonServer.protectedAI(m))
                        && !net.godwand.skill.KiServer.unmoved(e, caster)) {
                    e.push(away.x * 0.34, 0.08, away.z * 0.34);
                    CrimsonServer.markVelocity(e);
                }
                if (sent++ < 24) {
                    CrimsonServer.broadcastFx(world, new Fx(BARRAGE, caster.getId(), e.getBoundingBox().getCenter(), away,
                            Math.floorMod(now * 41 + e.getId() * 73, 180), Mth.clamp(e.getBbHeight(), 0.8f, 3.4f), e.getId(), 0));
                }
            }
        }
    }

    public static EntityShrineDomain startDomain(ServerLevel world, LivingEntity caster, Vec3 targetPos, boolean allowTerrain) {
        if (hasActiveDomain(caster.getUUID()) || CrimsonServer.hasActiveDomain(caster.getUUID())) return null;
        EntityShrineDomain dom = new EntityShrineDomain(world, caster, targetPos, allowTerrain);
        DOMAINS.put(caster.getUUID(), dom);
        return dom;
    }

    public static boolean tickOpen(EntityShrineDomain dom) {
        int now = tickOf(dom.world);
        if (dom.ended || dom.closing >= 0 || !dom.caster.isAlive() || dom.caster.level() != dom.world) return false;
        if (now - dom.started < ACTIVE) {
            dom.caster.setDeltaMovement(Vec3.ZERO);
            dom.caster.fallDistance = 0;
            return true;
        }
        return false;
    }

    public static void cancelOpen(EntityShrineDomain dom) {
        if (dom == null) return;
        dom.closeNow(tickOf(dom.world));
        if (dom.ended) DOMAINS.remove(dom.caster.getUUID(), dom);
    }

    // =========================================================================
    // 2. REND COMBO (Entity Caster)
    // =========================================================================
    public static final class RendTask {
        public final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain, inDomain;
        final Vec3 origin, dir;
        final float angle, width;
        final int step, cutAt, endAt;
        boolean struck;

        public RendTask(ServerLevel world, LivingEntity caster, Vec3 targetPos, LivingEntity targetEntity, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            int now = tickOf(world);
            EntityShrineDomain dom = DOMAINS.get(caster.getUUID());
            this.inDomain = dom != null && dom.active(now);
            ComboState combo = COMBOS.computeIfAbsent(caster.getUUID(), k -> new ComboState());
            if (now > combo.rendExpires) combo.rendStep = 0;
            this.step = combo.rendStep;
            combo.rendStep = (step + 1) % 5;
            int delay = max(1, round(8 * (step == 4 ? 1.5f : inDomain ? 0.75f : 1f)));
            combo.rendExpires = max(now + 24, now + delay + 8);
            this.angle = new float[]{28, -31, 4, 87, 16}[step];
            this.width = new float[]{8, 8.8f, 9.4f, 10, 20}[step];
            this.origin = caster.getEyePosition().add(0, -0.17, 0);
            this.dir = aimDir(caster, origin, targetPos, targetEntity);
            this.cutAt = now + 3;
            this.endAt = now + max(5, delay - 2);
            CrimsonServer.broadcastFx(world, new Fx(REND, caster.getId(), origin, dir, angle, width, step + (inDomain ? 10 : 0), 0));
        }

        public boolean tick() {
            int now = tickOf(world);
            if (!caster.isAlive() || caster.level() != world) return false;
            if (!struck && now >= cutAt) {
                struck = true;
                CrimsonTerrain terrain = allowTerrain ? CrimsonTerrain.forEntity(world, caster, true) : null;
                strike(world, caster, origin, dir, angle, width, step, false, inDomain, terrain, now);
            }
            return now < endAt;
        }
    }

    // =========================================================================
    // 3. CLEAVE (Collision-checked Dash + Shot + Chain + Pursuit)
    // =========================================================================
    public static final class CleaveTask {
        public final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain;
        final Vec3 targetPos;
        LivingEntity locked;
        final int startTick;
        boolean launched, landed;
        int landAt, endAt;
        Vec3 shotOrigin, shotAt, shotFace;
        boolean shotBlock;
        int shotSize;

        public CleaveTask(ServerLevel world, LivingEntity caster, Vec3 targetPos, LivingEntity targetEntity, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.targetPos = targetPos;
            this.startTick = tickOf(world);
            if (targetEntity != null && CrimsonServer.validEntityTarget(world, caster, targetEntity)
                    && caster.distanceTo(targetEntity) <= CrimsonServer.CLEAVE_RANGE) {
                this.locked = targetEntity;
            } else {
                this.locked = findTarget(world, caster, targetPos);
            }
            // If no dash needed (no target, already close, or protected boss), fire immediately
            if (!shouldDash()) {
                launch(startTick);
            }
        }

        private static LivingEntity findTarget(ServerLevel world, LivingEntity caster, Vec3 aimPos) {
            Vec3 at = caster.getEyePosition();
            Vec3 d = aimDir(caster, at, aimPos, null);
            double best = Double.MAX_VALUE;
            LivingEntity found = null;
            for (LivingEntity e : SpellDamage.collectLivingTargets(world, caster.getBoundingBox().inflate(CrimsonServer.CLEAVE_RANGE),
                    t -> CrimsonServer.validEntityTarget(world, caster, t))) {
                Vec3 rel = e.getBoundingBox().getCenter().subtract(at);
                double z = rel.dot(d);
                double off = rel.subtract(d.scale(z)).length();
                if (z < 0 || z > CrimsonServer.CLEAVE_RANGE || off > e.getBbWidth() * 0.6 + 1.1 + z * 0.08 || !caster.hasLineOfSight(e)) continue;
                if (z + off * 3 < best) {
                    best = z + off * 3;
                    found = e;
                }
            }
            return found;
        }

        private boolean shouldDash() {
            if (locked == null || !CrimsonServer.validEntityTarget(world, caster, locked)) return false;
            if (locked instanceof Mob m && CrimsonServer.protectedAI(m)) return false;
            double dist = caster.distanceTo(locked);
            return dist >= 3.0 && dist <= CrimsonServer.CLEAVE_RANGE && caster.hasLineOfSight(locked);
        }

        private boolean safeDashStep() {
            Vec3 cur = caster.position();
            Vec3 dest = locked.position();
            Vec3 delta = dest.subtract(cur);
            double dist = delta.length();
            if (dist < 2.8) return false;
            Vec3 stepDir = delta.scale(1.0 / dist);
            double stepLen = min(1.2, max(0.0, dist - 2.4));
            Vec3 probe = cur.add(0, caster.getBbHeight() * 0.5, 0);
            var hit = world.clip(new ClipContext(probe, probe.add(stepDir.scale(stepLen + 0.5)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (hit.getType() == HitResult.Type.BLOCK) return false;
            Vec3 nextPos = cur.add(stepDir.scale(stepLen));
            BlockPos below = BlockPos.containing(nextPos.x, nextPos.y - 1.0, nextPos.z);
            if (!world.hasChunkAt(below) || !world.getFluidState(below).isEmpty()) return false;
            caster.setDeltaMovement(stepDir.scale(1.15));
            CrimsonServer.markVelocity(caster);
            return true;
        }

        private void launch(int now) {
            launched = true;
            Vec3 origin = caster.getEyePosition().add(0, -0.12, 0);
            boolean aimed = locked != null && CrimsonServer.validEntityTarget(world, caster, locked)
                    && caster.distanceTo(locked) <= CrimsonServer.CLEAVE_RANGE && caster.hasLineOfSight(locked);
            Vec3 dir = aimDir(caster, origin, targetPos, aimed ? locked : null);
            Vec3 fallbackEnd = origin.add(dir.scale(CrimsonServer.CLEAVE_RANGE));
            var ray = world.clip(new ClipContext(origin, aimed ? locked.getBoundingBox().getCenter() : fallbackEnd,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            boolean block = !aimed && ray.getType() == HitResult.Type.BLOCK;
            shotOrigin = origin;
            shotAt = aimed ? locked.getBoundingBox().getCenter() : block ? ray.getLocation() : fallbackEnd;
            shotBlock = block;
            shotFace = block
                    ? new Vec3(-ray.getDirection().getStepX(), -ray.getDirection().getStepY(), -ray.getDirection().getStepZ())
                    : dir;
            shotSize = 5 + 2 * min(6, max(0, now - startTick));
            Vec3 delta = shotAt.subtract(origin);
            Vec3 sendDir = delta.lengthSqr() < 1e-6 ? dir : delta.normalize();
            int flight = Mth.clamp((int) ceil(delta.length() / 3.6), 3, 9);
            CrimsonServer.broadcastFx(world, new Fx(CLEAVE_SHOT, caster.getId(), origin, sendDir, 0, (float) delta.length(), flight, 0));
            landAt = now + CLEAVE_LAUNCH + flight;
            endAt = landAt + 2;
            if (!aimed) locked = null;
        }

        private void land(int now) {
            landed = true;
            CrimsonTerrain terrain = allowTerrain ? CrimsonTerrain.forEntity(world, caster, true) : null;
            var obstacle = world.clip(new ClipContext(shotOrigin, shotAt, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (obstacle.getType() == HitResult.Type.BLOCK && obstacle.getLocation().distanceToSqr(shotAt) > 0.04) {
                if (terrain != null) {
                    Vec3 face = new Vec3(-obstacle.getDirection().getStepX(), -obstacle.getDirection().getStepY(), -obstacle.getDirection().getStepZ());
                    terrain.grid(obstacle.getLocation(), face, shotSize, now);
                    terrain.tick(now);
                    if (!terrain.empty()) TERRAIN_JOBS.add(new BackgroundTerrain(world, terrain));
                }
                CrimsonServer.broadcastFx(world, new Fx(CLEAVE, caster.getId(), obstacle.getLocation(), shotFace, 23, 2, -1, 0));
                return;
            }
            if (terrain != null) {
                terrain.grid(shotAt, shotFace, shotSize, now);
                terrain.tick(now);
                if (!terrain.empty()) TERRAIN_JOBS.add(new BackgroundTerrain(world, terrain));
            }
            CrimsonServer.cleaveExtras(world,caster,shotOrigin,shotAt,terrain);
            LivingEntity hit = locked;
            if (hit == null || !CrimsonServer.validEntityTarget(world, caster, hit)
                    || !hit.getBoundingBox().inflate(1.35).contains(shotAt)) {
                CrimsonServer.broadcastFx(world, new Fx(CLEAVE, caster.getId(), shotAt, shotFace, 23, shotBlock ? shotSize : 2, -1, 0));
                return;
            }
            CrimsonServer.broadcastFx(world, new Fx(CLEAVE, caster.getId(), hit.getBoundingBox().getCenter(), shotFace, 23,
                    max(0.8f, hit.getBbWidth() * 1.3f), hit.getId(), 0));
            if (hurtEntity(world, caster, hit, GodWandConfig.SERVER.cleaveDamage) && hit instanceof Mob mob && mob.isAlive()) {
                Vec3 away = shotAt.subtract(shotOrigin).multiply(1, 0, 1);
                away = away.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, caster.getYRot()) : away.normalize();
                startPursuit(world, caster, mob, away, now);
            }
            EntityShrineDomain dom = DOMAINS.get(caster.getUUID());
            if (dom != null && dom.active(now)) {
                int n = 0;
                for (LivingEntity e : SpellDamage.collectLivingTargets(world, hit.getBoundingBox().inflate(10),
                        t -> CrimsonServer.validEntityTarget(world, caster, t))) {
                    if (e == hit || !CrimsonNet.inside(e.position(), dom.centre, dom.radius) || !hit.hasLineOfSight(e)) continue;
                    CrimsonServer.broadcastFx(world, new Fx(TARGET, caster.getId(), e.getBoundingBox().getCenter(), shotFace, 23,
                            max(0.8f, e.getBbWidth() * 1.3f), e.getId(), 0));
                    hurtEntity(world, caster, e, GodWandConfig.SERVER.chainDamage);
                    if (++n == 6) break;
                }
            }
        }

        public boolean tick() {
            int now = tickOf(world);
            if (!caster.isAlive() || caster.level() != world) return false;
            if (!launched) {
                if (now - startTick >= 10 || !shouldDash() || !safeDashStep()) {
                    caster.setDeltaMovement(Vec3.ZERO);
                    CrimsonServer.markVelocity(caster);
                    launch(now);
                }
                return true;
            }
            if (!landed && now >= landAt) {
                land(now);
            }
            return now < endAt;
        }
    }

    // =========================================================================
    // 4. WORLD SLASH (Self-charged + Release)
    // =========================================================================
    public static final class WorldSlashTask {
        public final ServerLevel world;
        final LivingEntity caster;
        final boolean allowTerrain, boosted;
        final Vec3 targetPos;
        final LivingEntity targetEntity;
        final int chargeStart, timeout, angle;
        final float width;
        boolean released;
        int endAt;

        public WorldSlashTask(ServerLevel world, LivingEntity caster, Vec3 targetPos, LivingEntity targetEntity, boolean allowTerrain) {
            this.world = world;
            this.caster = caster;
            this.allowTerrain = allowTerrain;
            this.targetPos = targetPos;
            this.targetEntity = targetEntity;
            int now = tickOf(world);
            EntityShrineDomain dom = DOMAINS.get(caster.getUUID());
            this.boosted = dom != null && dom.active(now) && dom.extra;
            this.timeout = worldCharge(boosted);
            this.width = boosted ? 100f : 80f;
            ComboState combo = COMBOS.computeIfAbsent(caster.getUUID(), k -> new ComboState());
            this.angle = PLANES[combo.planeIndex % PLANES.length];
            this.chargeStart = now;
            Vec3 dir = aimDir(caster, caster.getEyePosition(), targetPos, targetEntity);
            CrimsonServer.broadcastFx(world, new Fx(CHARGE, caster.getId(), caster.position(), dir, angle, width, timeout, 0));
        }

        public void cancel() {
            if (!released) {
                CrimsonServer.broadcastFx(world, new Fx(CANCEL, caster.getId(), caster.position(), caster.getLookAngle(), 0, 0, 0, 0));
            }
        }

        public boolean tick() {
            int now = tickOf(world);
            if (!released) {
                if (!caster.isAlive() || caster.level() != world) {
                    cancel();
                    return false;
                }
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0;
                if (now - chargeStart >= timeout) {
                    released = true;
                    EntityShrineDomain dom = DOMAINS.get(caster.getUUID());
                    if (boosted && dom != null && dom.active(now)) dom.extra = false;
                    ComboState combo = COMBOS.computeIfAbsent(caster.getUUID(), k -> new ComboState());
                    combo.planeIndex = (combo.planeIndex + 1) % PLANES.length;
                    Vec3 from = caster.getEyePosition();
                    Vec3 dir = aimDir(caster, from, targetPos, targetEntity);
                    CrimsonServer.broadcastFx(world, new Fx(RELEASE, caster.getId(), from, dir, angle, width, boosted ? 1 : 0, 0));
                    CrimsonTerrain terrain = allowTerrain ? CrimsonTerrain.forEntity(world, caster, true) : null;
                    strike(world, caster, from, dir, angle, width, 5, true, dom != null && dom.active(now), terrain, now);
                    endAt = now + 12;
                }
                return true;
            }
            return now < endAt;
        }
    }
}
