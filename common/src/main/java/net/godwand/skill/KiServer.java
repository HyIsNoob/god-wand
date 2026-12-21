package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Mode 13, the ki kit (1.12.0). Buttons as Crimson Shrine, through its input packet:
 * LMB instant teleport, RMB hold/release beam, LMB+RMB dodge state, Shift+RMB gathered sphere.
 * The server decides everything; the client sends button bits only.
 */
public final class KiServer {
    public static final int MODE = GodWandItem.MODE_KI;
    /** Dodge-state activation cutscene, then the state, then the aura fade (cooldown starts after the fade). */
    public static final int CUTSCENE = 220, FADE = 40;
    /** Gathered sphere: hands up, energy gathers until THROW, flies for FLIGHT ticks. */
    public static final int BOMB_THROW = 190, BOMB_FLIGHT = 36, BOMB_IMPACT = BOMB_THROW + BOMB_FLIGHT;
    public static final double BOMB_HEIGHT = 30, BOMB_SPHERE = 14;
    public static final int CHARGE_FULL = 60;
    private static final Map<UUID, KiServer> states = new HashMap<>();

    private final ServerPlayer p;
    private final ServerLevel level;
    private int keys, lastPacket, rate, teleAt = -1;
    private boolean awaitUp;
    private int charge = -1;
    private boolean chargeBoost;
    private int beamStart = -1, beamEnd;
    private double beamPower, beamRadius, beamDamage;
    private int instinct = -1, instinctEnd;
    private int lastDodge = -100, dodgeIndex;
    private Vec3 pendingVelocity;
    private int lastShot = -1, lastShotTick = -100;
    private Vec3 anchor;
    public static final int BOMB_AIM = 164, AIM_LIMIT = 400;
    public static final float GATHERING = -1, DISMISSED = -2;
    private int bomb = -1;
    private boolean gathering;
    private double liftHeight;
    private int craterRadius;
    private Vec3 bombCenter, bombTarget;
    private KiCrater crater;

    private static Vec3 normal(net.minecraft.core.Direction face) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
    }

    private static void syncVelocity(Entity entity) {
        entity.hurtMarked = true;
    }

    private KiServer(ServerPlayer player) { p = player; level = (ServerLevel) player.level(); }
    private int now() { return level.getServer().getTickCount(); }

    public static boolean equipped(Player p) {
        var wand = p.getMainHandItem();
        return wand.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(wand) == MODE;
    }
    private static KiServer get(Entity e) {
        if (!(e instanceof ServerPlayer sp)) return null;
        var s = states.get(sp.getUUID());
        return s != null && s.p == sp && s.level == sp.level() ? s : null;
    }

    // ---------------------------------------------------------------- input

    /** True when the packet belonged to this kit. Bit 1 RMB, bit 2 LMB, bit 4 shift; 8 = buttons released on deselect. */
    public static boolean input(ServerPlayer p, int bits) {
        if (bits == 8) { var s = get(p); if (s != null) s.dropCharge(); return false; }
        if (bits > 7 || bits < 0 || !equipped(p)) return false;
        if (!p.isAlive() || p.isSpectator() || !SkillAccess.request(p, MODE)
                || !GodWandConfig.SERVER.isDimensionAllowed(p.level().dimension().location().toString())) return true;
        var s = states.computeIfAbsent(p.getUUID(), id -> new KiServer(p));
        if (s.p != p || s.level != p.level()) { states.remove(p.getUUID()); s = new KiServer(p); states.put(p.getUUID(), s); }
        s.accept(bits);
        return true;
    }

    private void accept(int bits) {
        int t = now();
        if (t != lastPacket) { lastPacket = t; rate = 0; }
        if (++rate > 6) { dropCharge(); return; }
        int old = keys;
        keys = bits & 3;
        boolean shift = (bits & 4) != 0;
        if (awaitUp) { if (keys == 0) awaitUp = false; return; }
        if (gathering && t - bomb >= BOMB_AIM && old == 0 && keys == 1
                && !p.isPassenger() && !IceDomainManager.frozen(p)) {
            Vec3 target = bombAim(p, anchor, craterRadius);
            if (target != null) {
                gathering = false;
                bombTarget = target;
                bomb = t - BOMB_AIM;
                sendBomb(0, BOMB_AIM);
            }
            awaitUp = true;
            return;
        }
        if (locked() || bomb >= 0 && t - bomb < BOMB_IMPACT || p.isPassenger() || IceDomainManager.frozen(p)) { awaitUp = keys != 0; dropCharge(); return; }
        if (keys == 3) {
            teleAt = -1;
            dropCharge();
            toggleInstinct();
            awaitUp = true;
            return;
        }
        if (charge >= 0) { if ((keys & 1) == 0) release(); return; }
        if (keys == old) return;
        if (old == 0 && keys == 1) {
            if (shift) { startBomb(); awaitUp = true; } else startCharge();
            return;
        }
        if (old == 0 && keys == 2) { teleAt = t; return; }
        if (keys == 0 && teleAt >= 0) { teleAt = -1; teleport(); }
    }

    /** No input while a cutscene of this kit plays. */
    private boolean locked() {
        int t = now();
        return instinct >= 0 && t - instinct < CUTSCENE || bomb >= 0 && (gathering || t - bomb < BOMB_THROW);
    }
    private boolean instinctOn() {
        int t = now();
        return instinct >= 0 && t - instinct >= CUTSCENE && t < instinctEnd;
    }

    // ---------------------------------------------------------------- fx

    // Keep the original cue (including its facing and anchor) independent of later casts.
    // Entity IDs change on reconnect. Only a new observer needs a replay.
    private static final class Broadcast {
        final Fx cue;
        final int start;
        final Set<Integer> viewers = new HashSet<>();
        Broadcast(Fx cue, int start) { this.cue = cue; this.start = start; }
    }
    private final Map<Kind, Broadcast> running = new EnumMap<>(Kind.class);

    private boolean nearby(ServerPlayer viewer, Vec3 at) {
        return viewer == p || viewer.distanceToSqr(at) < 160 * 160 || viewer.distanceToSqr(p) < 160 * 160;
    }

    private void fx(Kind k, Vec3 at, Vec3 look, float angle, float width, int data, int end) {
        var f = new Fx(k, p.getId(), at, look, angle, width, data, 0, end);
        if (k == Kind.KI_CANCEL || k == Kind.KI_BEAM) running.remove(Kind.KI_CHARGE);
        if (k == Kind.KI_BOMB_HIT) running.remove(Kind.KI_BOMB);
        Broadcast active = switch (k) {
            case KI_CHARGE, KI_BEAM, KI_INSTINCT, KI_BOMB -> new Broadcast(f, now());
            default -> null;
        };
        if (active != null) running.put(k, active);
        for (var q : level.players()) if (nearby(q, at)) {
            net.godwand.platform.Services.NETWORK.sendToPlayer(q, f);
            if (active != null) active.viewers.add(q.getId());
        }
    }

    private void syncObservers(int t) {
        if (running.isEmpty() || t % 5 != 0) return;
        if (charge < 0) running.remove(Kind.KI_CHARGE);
        if (beamStart < 0) running.remove(Kind.KI_BEAM);
        if (instinct < 0) running.remove(Kind.KI_INSTINCT);
        if (bomb < 0) running.remove(Kind.KI_BOMB);
        for (var b : running.values()) {
            Fx f = b.cue;
            for (var q : level.players()) {
                if (q == p) continue;
                if (!nearby(q, f.pos())) { b.viewers.remove(q.getId()); continue; }
                if (!b.viewers.add(q.getId())) continue;
                int data = f.kind() == Kind.KI_INSTINCT ? instinctEnd - b.start - CUTSCENE : f.data();
                var replay = new Fx(f.kind(), f.source(), f.pos(), f.look(), f.angle(), f.width(),
                        data, t - b.start, f.end());
                net.godwand.platform.Services.NETWORK.sendToPlayer(q, replay);
            }
        }
    }

    // ---------------------------------------------------------------- LMB: teleport

    private void teleport() {
        if (!SkillCooldowns.ready(p, SkillCooldownState.KI_TELEPORT)) return;
        double range = GodWandConfig.SERVER.kiTeleportRange;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), far = eye.add(look.scale(range));
        var block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 reach = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p, eye, reach, new AABB(eye, reach).inflate(2),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != p, range * range);
        Vec3 from = p.position(), to = null;
        float yaw = p.getYRot(), pitch = p.getXRot();
        if (hit != null) {
            Entity target = hit.getEntity();
            Vec3 face = Vec3.directionFromRotation(0, target.getYRot());
            double back = target.getBbWidth() * .5 + p.getBbWidth() * .5 + .9;
            to = free(target.position().subtract(face.scale(back)));
            if (to == null) to = free(target.position().add(target.position().subtract(from).multiply(1, 0, 1).normalize().scale(back)));
            if (to != null) {
                Vec3 d = target.getEyePosition().subtract(to.add(0, p.getEyeHeight(), 0));
                yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
                pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
            }
        }
        if (to == null) {
            Vec3 spot = block.getType() == HitResult.Type.BLOCK
                    ? block.getLocation().add(normal(((net.minecraft.world.phys.BlockHitResult) block).getDirection()).scale(.6))
                    : reach;
            to = free(spot.subtract(0, block.getType() == HitResult.Type.BLOCK ? 0 : p.getEyeHeight(), 0));
            for (double back = 1; to == null && back < range; back += 1.5) to = free(spot.subtract(look.scale(back)));
        }
        if (to == null) return;
        SkillAccess.cast(p, MODE);
        p.connection.teleport(to.x, to.y, to.z, yaw, pitch);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        syncVelocity(p);
        SkillCooldowns.start(p, SkillCooldownState.KI_TELEPORT, instinctOn() ? 4 : 8);
        fx(Kind.KI_TELEPORT, to, from, yaw, 0, hit != null ? hit.getEntity().getId() : -1, 0);
    }

    /** The nearest standing spot at {@code at}: lifted up to 3 blocks, dropped onto the ground up to 6. */
    private Vec3 free(Vec3 at) {
        for (int up = 0; up <= 3; up++) {
            Vec3 c = at.add(0, up, 0);
            var box = p.getBoundingBox().move(c.subtract(p.position()));
            if (!level.noCollision(p, box) || !level.hasChunkAt(BlockPos.containing(c))) continue;
            var ground = level.clip(new ClipContext(c, c.subtract(0, 6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            return ground.getType() == HitResult.Type.MISS ? c : ground.getLocation();
        }
        return null;
    }

    // ---------------------------------------------------------------- RMB: beam

    private int chargeFull() { return chargeBoost ? CHARGE_FULL / 2 : CHARGE_FULL; }
    private void startCharge() {
        if (beamStart >= 0) return;
        charge = now();
        chargeBoost = instinctOn();
        fx(Kind.KI_CHARGE, p.position(), p.getLookAngle(), 0, chargeBoost ? 1 : 0, chargeFull(), 0);
    }
    private void dropCharge() {
        if (charge < 0) return;
        charge = -1;
        fx(Kind.KI_CANCEL, p.position(), p.getLookAngle(), 0, 0, 0, 0);
    }
    private void release() {
        int held = now() - charge;
        charge = -1;
        if (held < 5) { fx(Kind.KI_CANCEL, p.position(), p.getLookAngle(), 0, 0, 0, 0); return; }
        double power = Mth.clamp(held / (double) chargeFull(), .15, 1);
        double boost = chargeBoost ? 2 : 1;
        beamPower = power;
        beamRadius = (.6 + 2.4 * power) * boost;
        beamDamage = GodWandConfig.SERVER.kiBeamDamage * (.4 + .6 * power) * boost * GodWandConfig.skillDamageMultiplier(MODE, 1);
        beamStart = now();
        beamEnd = beamStart + 16 + (int) Math.round(34 * power);
        SkillAccess.cast(p, MODE);
        fx(Kind.KI_BEAM, p.position(), p.getLookAngle(), (float) power, (float) beamRadius, beamEnd - beamStart, chargeBoost ? 1 : 0);
    }
    private void beamTick(int t) {
        int age = t - beamStart;
        if (t >= beamEnd || !p.isAlive()) { beamStart = -1; return; }
        Vec3 dir = p.getLookAngle(), from = p.getEyePosition().add(0, -.25, 0).add(dir.scale(.8));
        double range = 160 * (chargeBoost ? 1.5 : 1);
        var hit = level.clip(new ClipContext(from, from.add(dir.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? from.add(dir.scale(range)) : hit.getLocation();
        double r = beamRadius * Math.min(1, age / 3.);
        if (age % 2 == 0) {
            var src = level.damageSources().indirectMagic(p, p);
            for (Entity e : level.getEntities(p, new AABB(from, end).inflate(r + 1), Entity::isAlive)) {
                Vec3 c = e.getBoundingBox().getCenter();
                double along = Mth.clamp(c.subtract(from).dot(dir), 0, end.subtract(from).length());
                if (c.distanceTo(from.add(dir.scale(along))) > r + e.getBbWidth() * .5 + .3) continue;
                if (SpellDamage.hurt(e, src, (float) beamDamage)) {
                    e.setDeltaMovement(e.getDeltaMovement().add(dir.scale(.6 + beamPower)));
                    syncVelocity(e);
                }
            }
            if (hit.getType() == HitResult.Type.BLOCK) {
                int carve = (int) Math.ceil(r * 1.3);
                BlueEater.carve(level, end.add(dir.scale(r * .5)), carve, 6000, System.nanoTime() + 6_000_000L, Integer.MAX_VALUE, null,
                        GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBeamTerrain));
            }
        }
    }

    // ---------------------------------------------------------------- LMB+RMB: dodge state

    private void toggleInstinct() {
        int t = now();
        if (instinct >= 0) {
            // A second press during the state lets the aura fade early.
            if (instinctOn()) { instinctEnd = t; fx(Kind.KI_END, p.position(), p.getLookAngle(), 0, 0, FADE, 0); }
            return;
        }
        if (!SkillCooldowns.ready(p, MODE) || bomb >= 0) return;
        instinct = t;
        instinctEnd = t + CUTSCENE + GodWandConfig.SERVER.instinctTicks;
        anchor = p.position();
        SkillAccess.cast(p, MODE);
        fx(Kind.KI_INSTINCT, anchor, Vec3.directionFromRotation(0, p.getYRot()), 0, 0, GodWandConfig.SERVER.instinctTicks, FADE);
    }

    // Intercept the projected flight before vanilla calls hurt. A cancelled
    // arrow hit in hurt alone would instead reverse its velocity.
    private boolean canEvade(Projectile shot) {
        Entity owner = shot.getOwner();
        return shot.isAlive() && owner != p && !shot.noPhysics
                && (!(owner instanceof Player) || GodWandConfig.SERVER.instinctDodgePlayers);
    }

    public static boolean miss(ServerPlayer player, Projectile shot) {
        var s = get(player);
        if (s == null || !s.instinctOn() || !s.canEvade(shot)) return false;
        if (!s.locked() && !player.isPassenger()) s.slip(shot);
        return true;
    }

    static double intercept(AABB box, Vec3 origin, Vec3 velocity, double gravity) {
        if (velocity.lengthSqr() < .0025 || velocity.dot(box.getCenter().subtract(origin)) <= 0)
            return Double.POSITIVE_INFINITY;
        for (int tick = 0; tick < 4; tick++) {
            if (box.contains(origin)) return tick;
            Vec3 next = origin.add(velocity);
            var hit = box.clip(origin, next);
            if (hit.isPresent()) return tick + origin.distanceTo(hit.get()) / velocity.length();
            origin = next;
            velocity = velocity.scale(.99).subtract(0, gravity, 0);
        }
        return Double.POSITIVE_INFINITY;
    }

    private void anticipate(int t) {
        if (t - lastDodge < 3 || p.isPassenger()) return;
        AABB body = p.getBoundingBox().inflate(.26);
        double first = 4.01;
        Projectile threat = null;
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, body.inflate(14), this::canEvade)) {
            if (shot.getId() == lastShot && t - lastShotTick < 8) continue;
            // Embedded arrows retain their last velocity. Their position, not
            // getDeltaMovement(), tells us whether they actually flew this tick.
            if (shot.tickCount > 1 && shot.distanceToSqr(shot.xo,shot.yo,shot.zo) < 1.e-8) continue;
            Vec3 dir = shot.getDeltaMovement();
            double eta = intercept(body, shot.position(), dir,
                    shot instanceof net.minecraft.world.entity.projectile.AbstractArrow ? .05 : 0);
            if (eta >= first) continue;
            var wall = level.clip(new ClipContext(shot.position(), shot.position().add(dir.scale(eta)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot));
            if (wall.getType() != HitResult.Type.MISS) continue;
            threat = shot;
            first = eta;
        }
        if (threat != null) slip(threat);
    }

    private void slip(Projectile shot) {
        int t = now();
        if (t-lastDodge < 3 || (lastShot == shot.getId() && t-lastShotTick < 8)) return;
        lastShot = shot.getId();
        lastShotTick = lastDodge = t;
        Vec3 right = Vec3.directionFromRotation(0, p.getYRot()+90);
        Vec3 side = shot.getDeltaMovement().cross(new Vec3(0,1,0)).normalize();
        if (side.lengthSqr() < .5) side = right;
        double offset = p.position().subtract(shot.position()).dot(side);
        if (Math.abs(offset) > .08 ? offset < 0 : (dodgeIndex++ & 1) == 0) side = side.reverse();
        for (int pass = 0; pass < 2; pass++, side = side.reverse()) {
            Vec3 delta = side.scale(1.16);
            AABB path = p.getBoundingBox().expandTowards(delta);
            if (!level.hasChunkAt(BlockPos.containing(p.position().add(delta))) || !level.noCollision(p,path)) continue;
            if (p.onGround() && level.noCollision(p,p.getBoundingBox().move(delta).move(0,-1.1,0))) continue;
            pendingVelocity = side.scale(.63).add(0,p.getDeltaMovement().y,0);
            p.setDeltaMovement(pendingVelocity);
            syncVelocity(p);
            int type = Math.abs(side.dot(right)) < .4 ? 4 : side.dot(right) < 0 ? 1 : 2;
            fx(Kind.KI_DODGE,p.position(),shot.position().subtract(p.getEyePosition()),p.getYRot(),0,type,0);
            return;
        }
        // Pinned against terrain. Dip in place rather than pushing through it.
        fx(Kind.KI_DODGE,p.position(),shot.position().subtract(p.getEyePosition()),p.getYRot(),0,3,0);
    }

    /** True cancels the damage. */
    public static boolean damage(ServerPlayer player, DamageSource source) {
        var s = get(player);
        if (s == null || source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypes.FELL_OUT_OF_WORLD)) return false;
        // Keep the existing cutscene protection. An active Instinct also catches
        // incoming attacks tagged to bypass ordinary invulnerability.
        if (!s.instinctOn() && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (s.locked()) return true;
        if (!s.instinctOn()) return false;
        if (source.getEntity() instanceof Player attacker && attacker != player && !GodWandConfig.SERVER.instinctDodgePlayers) return false;
        s.dodge(source);
        return true;
    }

    /** Dodge types: 0 sway back, 1 step left, 2 step right, 3 duck, 4 pivot, 5 diagonal slide. */
    private void dodge(DamageSource source) {
        int t = now();
        if (p.isOnFire()) p.clearFire();
        if (t - lastDodge < 3) return;
        lastDodge = t;
        Vec3 pos = p.position(), face = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 right = new Vec3(-face.z, 0, face.x);
        Vec3 from = source.getSourcePosition();
        int type;
        Vec3 velocity;
        if (source.is(DamageTypeTags.IS_FALL)) { type = 3; velocity = Vec3.ZERO; }
        else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            Vec3 away = from == null ? face.reverse() : pos.subtract(from).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? face.reverse() : away.normalize();
            type = 5;
            Vec3 tangent = away.cross(new Vec3(0, 1, 0));
            velocity = away.scale(.32).add(tangent.scale(.37));
        } else if (from == null || source.is(DamageTypeTags.IS_FIRE) && source.getEntity() == null) {
            type = 1 + (dodgeIndex++ & 1);
            velocity = right.scale(type == 1 ? -.55 : .55).add(0, .12, 0);
            if (p.isInLava()) velocity = velocity.add(0, .6, 0);
        } else {
            Vec3 rel = from.subtract(pos).multiply(1, 0, 1);
            rel = rel.lengthSqr() < 1e-4 ? face : rel.normalize();
            double front = rel.dot(face), side = rel.dot(right);
            boolean shot = source.getDirectEntity() instanceof Projectile;
            if (front < -.4) { type = 4; velocity = right.scale(side >= 0 ? -.4 : .4); }
            else if (Math.abs(side) > .55) { type = side > 0 ? 1 : 2; velocity = right.scale(side > 0 ? -.55 : .55); }
            else {
                int pick = dodgeIndex++ % 4;
                type = shot ? new int[]{3, 4, 1, 2}[pick] : new int[]{0, 1, 2, 3}[pick];
                velocity = switch (type) {
                    case 0 -> rel.scale(-.35);
                    case 1 -> right.scale(-.55);
                    case 2 -> right.scale(.55);
                    case 4 -> right.scale(.4);
                    default -> Vec3.ZERO;
                };
            }
        }
        if (velocity.lengthSqr() > 0) {
            pendingVelocity = velocity;
            p.setDeltaMovement(velocity);
            syncVelocity(p);
        }
        Vec3 look = from == null ? face : from.subtract(p.getEyePosition());
        fx(Kind.KI_DODGE, pos, look, p.getYRot(), 0, type, 0);
    }

    /** No knockback while the dodge state or a cutscene of this kit holds the player. */
    public static boolean steady(Entity e) {
        var s = get(e);
        return s != null && (s.locked() || s.instinctOn());
    }

    // ---------------------------------------------------------------- Shift+RMB: gathered sphere

    /** Same block ray on both sides. The server always recomputes it on confirmation. */
    public static Vec3 bombAim(Player player, Vec3 launch, double radius) {
        Vec3 eye = player.getEyePosition();
        // Do not generate distant chunks when aiming at the horizon.
        Vec3 look = player.getLookAngle();
        int range = 0;
        while (range < 200 && player.level().hasChunkAt(BlockPos.containing(eye.add(look.scale(range + 1))))) range++;
        var hit = player.level().clip(new ClipContext(eye, eye.add(look.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || eye.distanceToSqr(hit.getLocation()) < 24 * 24
                || launch.distanceToSqr(hit.getLocation()) <= (radius + 2) * (radius + 2)
                ? null : hit.getLocation();
    }

    public static int terrainRadius(int radius) {
        return (int) Math.round(radius * Math.cbrt(25));
    }

    private void sendBomb(float phase, int age) {
        var cue = new Fx(Kind.KI_BOMB, p.getId(), bombCenter, bombTarget, phase, craterRadius,
                BOMB_IMPACT, age, BOMB_THROW);
        var active = new Broadcast(cue, now() - age);
        var prior = running.remove(Kind.KI_BOMB);
        if (phase != DISMISSED) running.put(Kind.KI_BOMB, active);
        for (var q : level.players()) {
            if (!nearby(q, bombCenter) && (prior == null || !prior.viewers.contains(q.getId()))) continue;
            net.godwand.platform.Services.NETWORK.sendToPlayer(q, cue);
            active.viewers.add(q.getId());
        }
    }

    private void startBomb() {
        if (bomb >= 0 || instinct >= 0 && now() - instinct < CUTSCENE || !SkillCooldowns.ready(p, SkillCooldownState.KI_BOMB)) return;
        dropCharge();
        bomb = now();
        anchor = p.position();
        gathering = true;
        liftHeight = 0;
        while (liftHeight < 12 && level.noCollision(p, p.getBoundingBox().move(0, liftHeight + .5, 0)))
            liftHeight += .5;
        bombTarget = anchor.add(Vec3.directionFromRotation(0, p.getYRot()).scale(80));
        bombCenter = anchor.add(0, BOMB_HEIGHT, 0);
        craterRadius = terrainRadius(GodWandConfig.SERVER.kiBombRadius);
        crater = null;
        int cd = GodWandConfig.SERVER.kiBombCooldownTicks;
        SkillCooldowns.start(p, SkillCooldownState.KI_BOMB, cd == 0 ? 0 : Math.min(SkillCooldownState.MAX_TICKS, GodWandConfig.cooldownTicks(cd)));
        SkillAccess.cast(p, MODE);
        sendBomb(GATHERING, 0);
    }
    private void moveCaster(Vec3 seat) {
        // Preserve mouse look even when a correction arrives during targeting.
        p.connection.teleport(seat.x, seat.y, seat.z, p.getYRot(), p.getXRot(),
                EnumSet.of(net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    private void bombTick(int t) {
        int age = t - bomb;
        if (gathering && (!equipped(p) || age >= BOMB_AIM + AIM_LIMIT || p.isPassenger() || p.isSpectator())) {
            sendBomb(DISMISSED, 0);
            gathering = false;
            bomb = -1;
            if (p.isAlive() && !p.isPassenger() && p.distanceToSqr(anchor) < 16 * 16
                    && level.noCollision(p, p.getBoundingBox().move(anchor.subtract(p.position()))))
                moveCaster(anchor);
            return;
        }
        if (gathering || age < BOMB_IMPACT) {
            double u = gathering ? (age - 10) / 64. : (BOMB_IMPACT - age) / 30.;
            u = Mth.clamp(u, 0, 1);
            Vec3 seat = anchor.add(0, liftHeight * u * u * (3 - 2 * u), 0);
            if (p.distanceToSqr(seat) > .0025 || age % 24 == 0) {
                if (level.noCollision(p, p.getBoundingBox().move(seat.subtract(p.position())))) moveCaster(seat);
            }
            p.fallDistance = 0;
            if (gathering) return;
        }
        if (age == BOMB_IMPACT) {
            int radius = GodWandConfig.SERVER.kiBombRadius;
            var src = level.damageSources().indirectMagic(p, p);
            float damage = (float) (GodWandConfig.SERVER.kiBombDamage * GodWandConfig.skillDamageMultiplier(MODE, 1));
            for (Entity e : level.getEntities(p, new AABB(bombTarget, bombTarget).inflate(radius * 1.4), Entity::isAlive)) {
                double d = e.position().distanceTo(bombTarget);
                if (d > radius * 1.4) continue;
                if (SpellDamage.hurt(e, src, damage * (float) (d < radius ? 1 : .5))) {
                    Vec3 away = e.position().subtract(bombTarget);
                    e.setDeltaMovement(away.lengthSqr() < 1e-3 ? new Vec3(0, 1.5, 0) : away.normalize().scale(1.6).add(0, .8, 0));
                    syncVelocity(e);
                }
            }
            if (GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBombTerrain))
                crater = new KiCrater(BlockPos.containing(bombTarget), craterRadius);
            fx(Kind.KI_BOMB_HIT, bombTarget, Vec3.ZERO, 0, craterRadius, 0, 0);
        }
        if (crater != null) {
            if (!GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBombTerrain)
                    || crater.advance(level, System.nanoTime() + 12_000_000L)) {
                crater = null;
                bomb = -1;
            }
        } else if (age > BOMB_IMPACT) bomb = -1;
    }

    // ---------------------------------------------------------------- tick

    public static void tick(MinecraftServer server) {
        states.values().removeIf(s -> !s.update());
    }
    /** False drops the state. */
    private boolean update() {
        if (p.hasDisconnected() || p.isRemoved() || p.level() != level) return false;
        int t = now();
        if (!p.isAlive()) { charge = -1; beamStart = -1; if (instinct >= 0 && t < instinctEnd) instinctEnd = t; if (bomb >= 0 && (gathering || t - bomb < BOMB_IMPACT)) {
                sendBomb(DISMISSED, 0);
                gathering = false;
                bomb = -1;
            } }
        if (teleAt >= 0 && keys == 2 && t - teleAt >= 3) { teleAt = -1; awaitUp = true; teleport(); }
        if (charge >= 0 && (!equipped(p) || t - charge > 20 * 30)) dropCharge();
        if (beamStart >= 0) beamTick(t);
        if (bomb < 0 && locked() && anchor != null && p.position().distanceToSqr(anchor) > .04) {
            p.connection.teleport(anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
            p.setDeltaMovement(Vec3.ZERO);
        }
        if (p.isAlive() && instinctOn() && !locked()) anticipate(t);
        if (pendingVelocity != null) {
            // Override the explosion push that lands after the cancelled hurt in the same tick.
            p.setDeltaMovement(pendingVelocity);
            syncVelocity(p);
            pendingVelocity = null;
        }
        if (instinct >= 0 && t >= instinctEnd + FADE) {
            instinct = -1;
            int cd = GodWandConfig.SERVER.instinctCooldownTicks;
            SkillCooldowns.start(p, MODE, cd == 0 ? 0 : Math.min(SkillCooldownState.MAX_TICKS, GodWandConfig.cooldownTicks(cd)));
        }
        if (bomb >= 0) bombTick(t);
        syncObservers(t);
        return charge >= 0 || beamStart >= 0 || instinct >= 0 || bomb >= 0 || equipped(p) || keys != 0;
    }

    public static void logout(ServerPlayer player) { states.remove(player.getUUID()); }
    public static void stopped() { states.clear(); }
}
