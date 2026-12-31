package net.godwand.skill;

import net.godwand.api.SpellMove;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Mode 13, the ki kit (1.12.0). Buttons as Crimson Shrine, through its input packet:
 * LMB aim and step, RMB hold/release beam, LMB+RMB dodge state, Shift+RMB gathered sphere.
 * The server decides everything; the client sends button bits only.
 */
public final class KiServer {
    public static final int MODE = GodWandItem.MODE_KI;
    /** Dodge-state activation cutscene, then the state, then the aura fade (cooldown starts after the fade). */
    public static final int CUTSCENE = 280, FADE = 40;
    /** Gathered sphere: hands up, energy gathers until THROW, flies for FLIGHT ticks. */
    public static final int BOMB_THROW = 190, BOMB_FLIGHT = 36, BOMB_IMPACT = BOMB_THROW + BOMB_FLIGHT;
    /** After the impact, until the caster has his own view back. */
    public static final int BOMB_RECOVERY = 119;
    public static final double BOMB_HEIGHT = 30, BOMB_SPHERE = 18;
    public static final int CHARGE_FULL = 60;
    /** Soul sand and mud are 14/16 high, so the block beside them is 1.125 up. */
    public static final float STRIDE = 1.13F;
    private static final Map<UUID, KiServer> states = new HashMap<>();

    private ServerPlayer p;
    private ServerLevel level;
    private int keys, lastPacket, rate, teleAt = -1;
    private boolean awaitUp;
    private int charge = -1;
    private boolean chargeBoost;
    private int beamStart = -1, beamEnd;
    private double beamPower, beamRadius, beamDamage;
    private int instinct = -1, instinctEnd;
    private List<BlockPos> loose = List.of();
    private int lastDodge = -100, dodgeIndex, sinceDuck = 9, blinkReady;
    private Vec3 pendingVelocity;
    private int lastShot = -1, lastShotTick = -100;
    private Vec3 anchor;
    public static final int BOMB_AIM = 164, AIM_LIMIT = 400;
    /** Added to a dodge type to swap its left and right. */
    public static final int MIRROR = 8;
    public static final float GATHERING = -1, DISMISSED = -2;
    /** Key packets that start and end flight. */
    public static final int FLY = 16, LAND = 32;
    /** Key packet that gives up a sphere still gathering. */
    public static final int CANCEL = 64;
    private boolean flying, falling;
    private int bomb = -1;
    private boolean gathering;
    private double liftHeight;
    private int craterRadius;
    private Vec3 bombCenter, bombTarget;
    private KiCrater crater, dent;
    private double plunge, sinking, height;
    private int landedAt = -100;

    private static Vec3 normal(net.minecraft.core.Direction face) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
    }

    private static void syncVelocity(Entity entity) {
        entity.hurtMarked = true;
    }

    private KiServer(ServerPlayer player) { p = player; level = (ServerLevel) player.level(); }
    private int now() { return clock; }

    // Clients play every Ki scene in real time. On a server below 20 ticks a second a clock of server ticks falls behind,
    // and the caster is still held in place, and pulled back, long after the scene has let go.
    private static int clock;
    /** Ki ticks still to run in this server tick. The caster's place only counts at 0: until then their client is ahead. */
    private static int left;
    private static long lastTick;
    static double behind;

    /** Ki ticks to run in this server tick, which came this many tick lengths after the last one. */
    static int steps(double passed) {
        // A game paused in singleplayer looks like one endless tick.
        if (passed > 60) passed = 1;
        behind += passed - 1;
        // After a hitch the server runs ticks in quick succession. No time passes in those, so Ki sits them out.
        int extra = behind <= -1.5 ? -1 : Math.max(0, (int) behind);
        behind -= extra;
        return 1 + extra;
    }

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
        if (bits == 8) { var s = get(p); if (s != null) s.letGo(); return false; }
        if (bits == FLY || bits == LAND) { var s = get(p); if (s != null && bits == FLY && s.airworthy()) s.flying = true; else if (s != null) { s.touchDown(); s.land(); } return true; }
        if (bits == CANCEL) {
            var s = get(p);
            if (s != null && s.gathering) {
                s.dropBomb();
                // He may still be up in the air.
                s.softLanding = true;
                s.guardUntil = s.now();
            }
            return true;
        }
        if (bits > 7 || bits < 0 || !equipped(p)) return false;
        if (!p.isAlive() || p.isSpectator() || !SkillAccess.request(p, MODE)
                || !GodWandConfig.SERVER.isDimensionAllowed(p.level().dimension().location().toString())) return true;
        var s = states.computeIfAbsent(p.getUUID(), id -> new KiServer(p));
        if ((s.p != p || s.level != p.level()) && (!s.follow() || s.p != p || s.level != p.level())) {
            s.abandon();
            s = new KiServer(p);
            states.put(p.getUUID(), s);
        }
        s.accept(bits);
        return true;
    }

    /** A button still counted as held would swallow the first press after the wand comes back. */
    private void letGo() {
        dropCharge();
        keys = 0;
        dropStep();
        awaitUp = false;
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
                guardUntil = bomb + BOMB_IMPACT + BOMB_RECOVERY;
                softLanding = true;
            }
            awaitUp = true;
            return;
        }
        if (locked() || bomb >= 0 && t - bomb < BOMB_IMPACT || p.isPassenger() || IceDomainManager.frozen(p)) { awaitUp = keys != 0; dropCharge(); dropStep(); return; }
        if (keys == 3) {
            dropStep();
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
        // Held, the button aims. The caster leaves when it comes up.
        if (old == 0 && keys == 2 && stepAt < 0) { teleAt = t; fx(Kind.KI_STEP, p.position(), p.position(), 0, 0, 0, 0); return; }
        if (keys == 0 && teleAt >= 0) startStep();
    }

    /** The aura carries its owner, whatever he holds. */
    private boolean airworthy() {
        return instinctOn() && !locked() && p.isAlive() && !p.isSpectator() && !p.isPassenger() && !IceDomainManager.frozen(p)
                && !BlockDominionManager.isWingFlying(p) && GodWandConfig.SERVER.isDimensionAllowed(level.dimension().location().toString());
    }
    /** How hard a flyer hits the ground from this many blocks a tick straight down: 0 is a plain landing. Only a boosted dive gets past it. */
    public static double strike(double speed) { return Mth.clamp((speed - 1.5) / .9, 0, 1); }

    /** The speed comes from where the server saw them, held for a few ticks because the last step before the ground is short. */
    private void touchDown() {
        if (!flying || level.noCollision(p, p.getBoundingBox().expandTowards(0, -3, 0))) return;
        double force = strike(plunge);
        // Refused, the strike is a plain landing.
        if (force > 0 && !SpellCasts.allow(p, SpellMove.SILVER_STRIKE, 0, force, false)) force = 0;
        plunge = 0;
        landedAt = now();
        int radius = force == 0 ? 0 : (int) Math.round(3 + 3 * force);
        fx(Kind.KI_LAND, p.position(), Vec3.ZERO, (float) force, radius, 0, 0);
        if (force == 0) return;
        blast(p.position(), radius + 1.5, (float) (GodWandConfig.SERVER.kiBeamDamage * (1 + force) * GodWandConfig.skillDamageMultiplier(MODE, 1)), .5 + .5 * force);
        // Raised by half its radius, so it is a bowl under him and not a pit.
        if (GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBeamTerrain))
            dent = new KiCrater(BlockPos.containing(p.position().add(0, radius * .5, 0)), radius);
    }

    private void blast(Vec3 at, double radius, float damage, double push) {
        var src = level.damageSources().indirectMagic(p, p);
        for (Entity e : level.getEntities(p, new AABB(at, at).inflate(radius * 1.4), Entity::isAlive)) {
            double d = e.position().distanceTo(at);
            if (d > radius * 1.4) continue;
            if (SpellDamage.hurt(e, src, damage * (float) (d < radius ? 1 : .5))) {
                if (unmoved(e, p)) continue;
                Vec3 away = e.position().subtract(at);
                e.setDeltaMovement(away.lengthSqr() < 1e-3 ? new Vec3(0, 1.5 * push, 0) : away.normalize().scale(1.6 * push).add(0, .8 * push, 0));
                syncVelocity(e);
            }
        }
    }

    private void land() {
        if (!flying) return;
        flying = false;
        falling = true;
        if (!BlockDominionManager.isWingFlying(p)) p.setNoGravity(false);
    }
    private void flight() {
        if (flying && !airworthy()) land();
        if (flying) {
            // No gravity is saved with the player and seen by every client, which is how watchers know he flies.
            p.setNoGravity(true);
            if (p.isFallFlying()) p.stopFallFlying();
        }
        // A dedicated server kicks whoever hangs in the air for four seconds, and the World Sphere takes longer.
        if (flying || bomb >= 0 || locked()) ((net.godwand.mixin.ServerGamePacketListenerAccessor) p.connection).godwand$setAboveGroundTickCount(0);
        if (left == 0) {
            // A step down of one tick is a teleport, not a dive.
            double drop = Math.max(0, height - p.getY());
            plunge = Math.max(plunge - .2, flying ? Math.min(drop, sinking) : 0);
            sinking = drop;
            height = p.getY();
        }
        if (dent != null && dent.advance(level, System.nanoTime() + 6_000_000L)) dent = null;
        if (flying || falling || now() - landedAt < 20) p.fallDistance = 0;
        if (p.onGround() || p.isInWater() || p.getAbilities().flying) falling = false;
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
        // An ending also goes to those who walked away, or the aura would still burn when they come back.
        boolean ending = k == Kind.KI_CANCEL || k == Kind.KI_END;
        for (var q : level.players()) if ((ending || nearby(q, at)) && !(q == p && p.hasDisconnected())) {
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

    /** Ticks between letting go and leaving: long enough to read the stance, and shorter in the dodge state. */
    public static final int STEP_WAIT = 5, STEP_WAIT_INSTINCT = 3;
    private int stepAt = -1;
    private Landing stepTo;

    /** Where a step sets the caster down, and the way they face there. */
    public record Landing(Vec3 at, LivingEntity target, float yaw, float pitch) {}

    /** Letting go of LMB. The place is settled here, so the caster arrives where the figure stood. */
    private void startStep() {
        teleAt = -1;
        Landing to = SkillCooldowns.ready(p, SkillCooldownState.KI_TELEPORT) ? landing(p, p.getEyePosition(), p.getLookAngle()) : null;
        if (to == null) { fx(Kind.KI_STEP, p.position(), p.position(), 0, 0, -1, 0); return; }
        int wait = instinctOn() ? STEP_WAIT_INSTINCT : STEP_WAIT;
        // A short gap between steps stays even without a cooldown.
        SkillCooldowns.start(p, SkillCooldownState.KI_TELEPORT, Math.max(instinctOn() ? 4 : 8,
                SpellCasts.cooldown(p, SpellMove.FLASH_STEP, cooldown(GodWandConfig.SERVER.kiTeleportCooldownTicks))));
        stepTo = to;
        stepAt = now() + wait;
        fx(Kind.KI_STEP, to.at, p.position(), to.yaw, 0, wait, 0);
    }

    private void dropStep() {
        if (teleAt < 0 && stepAt < 0) return;
        teleAt = stepAt = -1;
        fx(Kind.KI_STEP, p.position(), p.position(), 0, 0, -1, 0);
    }

    private void step() {
        Landing to = stepTo;
        // A target that walked on is still met from behind.
        if (to.target != null && to.target.isAlive() && to.target.level() == level && to.target.distanceToSqr(to.at) < 16 * 16) {
            Landing now = behind(p, to.target);
            if (now != null) to = now;
        }
        if (!level.noCollision(p, p.getBoundingBox().move(to.at.subtract(p.position())))) to = landing(p, p.getEyePosition(), p.getLookAngle());
        if (to == null) return;
        if (!SpellCasts.allow(p, SpellMove.FLASH_STEP)) {
            // The wait already started the cooldown.
            SkillCooldowns.start(p, SkillCooldownState.KI_TELEPORT, 0);
            fx(Kind.KI_STEP, p.position(), p.position(), 0, 0, -1, 0);
            return;
        }
        // The mouse kept moving during the wait.
        if (to.target == null) to = new Landing(to.at, null, p.getYRot(), p.getXRot());
        SkillAccess.cast(p, MODE);
        // Sent before the move, so those around the old place see the caster leave.
        fx(Kind.KI_TELEPORT, to.at, p.position(), to.yaw, p.getYRot(), to.target != null ? to.target.getId() : -1, 0);
        // Sent as a turn, not as a heading: the client counts full circles, and a heading spun its hand round once.
        p.connection.teleport(to.at.x, to.at.y, to.at.z, p.getYRot() + Mth.wrapDegrees(to.yaw - p.getYRot()), to.pitch,
                EnumSet.of(net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        syncVelocity(p);
    }

    /** Same search on both sides: the client draws the figure with it, the server recomputes it on release. */
    public static Landing landing(Player p, Vec3 eye, Vec3 look) {
        var level = p.level();
        double range = loaded(level, eye, look, GodWandConfig.SERVER.kiTeleportRange);
        Vec3 far = eye.add(look.scale(range));
        var block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        boolean solid = block.getType() == HitResult.Type.BLOCK;
        Vec3 reach = solid ? block.getLocation() : far;
        var hit = ProjectileUtil.getEntityHitResult(p, eye, reach, new AABB(eye, reach).inflate(2),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != p, range * range);
        if (hit != null) {
            Landing to = behind(p, (LivingEntity) hit.getEntity());
            if (to != null) return to;
        }
        Vec3 spot = solid ? reach.add(normal(block.getDirection()).scale(.6)) : reach;
        Vec3 to = free(p, spot.subtract(0, solid ? 0 : p.getEyeHeight(), 0));
        for (double back = 1; to == null && back < range; back += 1.5) to = free(p, spot.subtract(look.scale(back)));
        return to == null ? null : new Landing(to, null, p.getYRot(), p.getXRot());
    }

    private static Landing behind(Player p, LivingEntity target) {
        Vec3 face = Vec3.directionFromRotation(0, target.getYRot());
        double back = target.getBbWidth() * .5 + p.getBbWidth() * .5 + .9;
        Vec3 to = free(p, target.position().subtract(face.scale(back)));
        if (to == null) to = free(p, target.position().add(target.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(back)));
        if (to == null) return null;
        Vec3 d = target.getEyePosition().subtract(to.add(0, p.getEyeHeight(), 0));
        return new Landing(to, target, (float) Math.toDegrees(Math.atan2(-d.x, d.z)),
                (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    /** The nearest standing spot at {@code at}: lifted up to 3 blocks, dropped onto the ground up to 6. */
    private static Vec3 free(Player p, Vec3 at) {
        var level = p.level();
        for (int up = 0; up <= 3; up++) {
            Vec3 c = at.add(0, up, 0);
            var box = p.getBoundingBox().move(c.subtract(p.position()));
            if (!level.hasChunkAt(BlockPos.containing(c)) || !level.noCollision(p, box)) continue;
            // The whole body comes down, not a ray from its middle. Started level with the floor, the ray hit a hair inside it,
            // and feet a hair inside a block fall through.
            double drop = Entity.collideBoundingBox(p, new Vec3(0, -6, 0), box, level, List.of()).y;
            return drop <= -6 ? c : c.add(0, drop, 0);
        }
        return null;
    }

    // ---------------------------------------------------------------- RMB: beam

    private int chargeFull() { return chargeBoost ? CHARGE_FULL / 2 : CHARGE_FULL; }
    private void startCharge() {
        if (beamStart >= 0 || !SkillCooldowns.ready(p, SkillCooldownState.KI_BEAM)) return;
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
        if (!SpellCasts.allow(p, SpellMove.KI_WAVE, 0, power, false)) { fx(Kind.KI_CANCEL, p.position(), p.getLookAngle(), 0, 0, 0, 0); return; }
        double boost = chargeBoost ? 2 : 1;
        beamPower = power;
        beamRadius = (.6 + 2.4 * power) * boost;
        beamDamage = GodWandConfig.SERVER.kiBeamDamage * (.4 + .6 * power) * boost * GodWandConfig.skillDamageMultiplier(MODE, 1);
        beamStart = now();
        beamEnd = beamStart + 16 + (int) Math.round(34 * power);
        // Counted from the end of the beam.
        int configured = cooldown(GodWandConfig.SERVER.kiBeamCooldownTicks), cd = SpellCasts.cooldown(p, SpellMove.KI_WAVE, configured);
        if (cd > 0 || configured > 0) SkillCooldowns.start(p, SkillCooldownState.KI_BEAM,
                cd == 0 ? 0 : Math.min(SkillCooldownState.MAX_TICKS, cd + beamEnd - beamStart));
        SkillAccess.cast(p, MODE);
        fx(Kind.KI_BEAM, p.position(), p.getLookAngle(), (float) power, (float) beamRadius, beamEnd - beamStart, chargeBoost ? 1 : 0);
    }
    private void beamTick(int t) {
        int age = t - beamStart;
        if (t >= beamEnd || !p.isAlive()) { beamStart = -1; return; }
        Vec3 dir = p.getLookAngle(), from = p.getEyePosition().add(0, -.25, 0).add(dir.scale(.8));
        double range = loaded(level, from, dir, chargeBoost ? 240 : 160);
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
                    if (unmoved(e, p)) continue;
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

    /** Lets the aura fade early. The awakening itself cannot be cut short. */
    private boolean endInstinct() {
        if (!instinctOn()) return false;
        instinctEnd = now();
        fx(Kind.KI_END, p.position(), p.getLookAngle(), 0, 0, FADE, 0);
        return true;
    }
    public static boolean endInstinct(ServerPlayer player) {
        var s = get(player);
        return s != null && s.endInstinct();
    }

    private void toggleInstinct() {
        int t = now();
        if (instinct >= 0) {
            // A second press during the state lets the aura fade early.
            endInstinct();
            return;
        }
        if (!SkillCooldowns.ready(p, MODE) || bomb >= 0 || beamStart >= 0) return;
        if (!SpellCasts.allow(p, SpellMove.SILVER_SENSE)) return;
        instinct = t;
        int lasts = span(GodWandConfig.SERVER.instinctTicks);
        instinctEnd = t + CUTSCENE + lasts;
        anchor = p.position();
        loose = new ArrayList<>(uprooted(level, anchor));
        SkillAccess.cast(p, MODE);
        fx(Kind.KI_INSTINCT, anchor, Vec3.directionFromRotation(0, p.getYRot()), 0, 0, lasts, FADE);
    }

    /** Permanent (0) is far enough that nobody reaches it, and adding CUTSCENE and FADE cannot overflow. */
    static int span(int ticks) { return ticks == 0 ? 1 << 30 : ticks; }

    /** Surface blocks the awakening lifts around the caster. Both sides pick them from the same world, so nothing is sent. */
    public static List<BlockPos> uprooted(BlockGetter level, Vec3 anchor) {
        var out = new LinkedHashSet<BlockPos>();
        BlockPos foot = BlockPos.containing(anchor);
        for (int i = 0; i < 150 && out.size() < 64; i++) {
            // Spread over the whole clearing, so the column itself stays open.
            double a = i * 2.39996, r = 5 + 17 * Math.sqrt(i * .618034 % 1);
            var pos = foot.offset((int) Math.round(Math.cos(a) * r), 6, (int) Math.round(Math.sin(a) * r)).mutable();
            for (int y = 0; y < 15 && open(level, pos); y++) pos.move(0, -1, 0);
            if (liftable(level, pos)) out.add(pos.immutable());
        }
        return List.copyOf(out);
    }
    private static boolean open(BlockGetter level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
    }
    /** A plain cube of ground. Nothing may hang on it, stand on it or flow into its place: a torch, a rail, a portal, water. */
    private static boolean liftable(BlockGetter level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                || state.getDestroySpeed(level, pos) < 0 || !state.isCollisionShapeFullBlock(level, pos) || !open(level, pos.above())) return false;
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (!open(level, next) && !level.getBlockState(next).isCollisionShapeFullBlock(level, next)) return false;
        }
        return true;
    }
    /** Tick of the awakening at which this block comes away. It spreads outwards from the caster. */
    public static double looseAt(Vec3 anchor, BlockPos pos) {
        return 12 + 2 * Vec3.atCenterOf(pos).subtract(anchor).horizontalDistance();
    }
    private void uproot(int age) {
        if (!GodWandConfig.SERVER.terrainDamage) { loose = List.of(); return; }
        loose.removeIf(pos -> {
            if (age < looseAt(anchor, pos)) return false;
            // The world may have changed since. Grass on top goes with its ground.
            if (liftable(level, pos)) for (int up = 0; up < 3 && (up == 0 || open(level, pos.above(up))); up++) BlueEater.clear(level, pos.above(up).mutable());
            return true;
        });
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
        // Bending the body is enough for anything narrower than the shoulders. The hit itself is cancelled in flight.
        if (shot.getBbWidth() < .9) {
            Vec3 line = shot.getDeltaMovement().normalize();
            Vec3 pass = shot.position().add(line.scale(Math.max(0, p.position().subtract(shot.position()).dot(line))));
            Vec3 rel = pass.subtract(p.position());
            weave(rel.dot(right), Math.abs(line.dot(right)) > .7, shot.position().subtract(p.getEyePosition()));
            return;
        }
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
        if (s == null || source.is(DamageTypes.FELL_OUT_OF_WORLD)) return false;
        if (source.is(DamageTypes.GENERIC_KILL)) {
            // Shrugged off from the first tick of the awakening. The PvP option is not about /kill.
            if (s.instinct < 0 || s.now() >= s.instinctEnd || !GodWandConfig.SERVER.instinctDodgeKill) return false;
            if (s.instinctOn() && !s.locked()) s.dodge(source);
            return true;
        }
        // Keep the existing cutscene protection. An active Instinct also catches
        // incoming attacks tagged to bypass ordinary invulnerability.
        if (!s.instinctOn() && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (s.locked()) return true;
        if (!s.instinctOn()) return false;
        if (source.getEntity() instanceof Player attacker && attacker != player && !GodWandConfig.SERVER.instinctDodgePlayers) return false;
        s.dodge(source);
        return true;
    }

    /** Evade where the player stands. Only an explosion or something wider than the body still moves the feet. */
    private void weave(double lateral, boolean flank, Vec3 look) {
        Vec3 right = Vec3.directionFromRotation(0, p.getYRot() + 90);
        boolean left = roomFor(right.reverse()), open = roomFor(right);
        int type = evasion(lateral, flank, left, open, dodgeIndex++);
        // Two ducks close together look like one stuck pose. A tunnel may offer nothing else.
        for (int n = 0; n < 3 && (type == 3 || type == 6) && sinceDuck < 2; n++) type = evasion(lateral, flank, left, open, dodgeIndex++);
        sinceDuck = type == 3 || type == 6 ? 0 : sinceDuck + 1;
        // The mirrored half doubles the vocabulary without new poses.
        fx(Kind.KI_DODGE, p.position(), look, p.getYRot(), 0, mirrored(type, dodgeIndex), 0);
    }

    /** The two slips already name their side. Mirrored, a slip left leaned right, into the shot. */
    static int mirrored(int type, int index) {
        return type == 1 || type == 2 || index / 2 % 2 == 0 ? type : type | MIRROR;
    }

    /** Shoulder room beside the caster, so a tunnel gets the narrow moves instead of a torso through the wall. */
    private boolean roomFor(Vec3 dir) {
        AABB box = p.getBoundingBox();
        return level.noCollision(p, new AABB(box.minX, box.minY + 1, box.minZ, box.maxX, box.maxY, box.maxZ).move(dir.scale(.6)));
    }

    /**
     * lateral: where a shot passes, positive on the right, or NaN for a blow aimed at the body.
     * Swaying back or turning side-on leaves the centre line covered, so only blows and wide shots get those.
     */
    static int evasion(double lateral, boolean flank, boolean left, boolean right, int index) {
        boolean blow = Double.isNaN(lateral);
        int lean = blow || Math.abs(lateral) < .08 ? 1 + (index & 1) : lateral > 0 ? 1 : 2;
        int[] moves = flank ? blow ? new int[]{0, 7, 3, 4} : new int[]{0, 3}
                : blow ? new int[]{lean, 3, 0, 4, 7, lean, 6, 0}
                : Math.abs(lateral) > .22 ? new int[]{lean, 4, lean, 7}
                : new int[]{lean, 3, lean, lean, 6, lean};
        for (int n = 0; n < moves.length; n++) {
            int type = moves[Math.floorMod(index + n, moves.length)];
            if (type == 1 && !left || type == 2 && !right || type > 5 && !(left && right)) continue;
            return type;
        }
        return 3;
    }

    /** True when attackers, with walls counted in, leave no open way out. Angles in radians. */
    static boolean ringed(List<Double> attackers, List<Double> walls) {
        if (attackers.size() < (walls.isEmpty() ? 4 : 2)) return false;
        var all = new ArrayList<>(attackers);
        all.addAll(walls);
        Collections.sort(all);
        double gap = all.get(0) + 2 * Math.PI - all.get(all.size() - 1);
        for (int i = 1; i < all.size(); i++) gap = Math.max(gap, all.get(i) - all.get(i - 1));
        return gap < 2.4;
    }

    private boolean surrounded() {
        var attackers = new ArrayList<Double>();
        var walls = new ArrayList<Double>();
        for (var mob : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(3.4, 2, 3.4),
                m -> m.isAlive() && (m.getTarget() == p || m instanceof net.minecraft.world.entity.monster.Enemy)))
            attackers.add(Math.atan2(mob.getZ() - p.getZ(), mob.getX() - p.getX()));
        if (attackers.size() < 2) return false;
        for (int i = 0; i < 8; i++) {
            double a = -Math.PI + i * Math.PI / 4;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            if (!level.noCollision(p, p.getBoundingBox().move(0, 1.1, 0).move(dir.scale(1.2)))) walls.add(a);
        }
        return ringed(attackers, walls);
    }

    /** Vanish from a spot no dodge can save. The view keeps its direction, and the danger should end up in front of it. */
    private boolean blink(Vec3 danger, double clearance) {
        if (now() < blinkReady || charge >= 0 || beamStart >= 0 || bomb >= 0 || p.isPassenger() || IceDomainManager.frozen(p)) return false;
        Vec3 from = p.position(), eye = p.getEyePosition(), best = null;
        Vec3 back = Vec3.directionFromRotation(0, p.getYRot()).reverse();
        double score = Double.NEGATIVE_INFINITY;
        for (double reach : new double[]{8, 10.5, 14, 6}) {
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 to = free(p, from.add(dir.scale(reach)));
                if (to == null || Math.abs(to.y - from.y) > 5 || to.distanceTo(danger) < clearance) continue;
                double mark = dir.dot(back) - .12 * Math.abs(to.y - from.y);
                if (mark <= score) continue;
                var box = p.getBoundingBox().move(to.subtract(from));
                if (level.noCollision(p, box.move(0, -.2, 0)) || level.containsAnyLiquid(box)
                        || !level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box.inflate(2.2), Entity::isAlive).isEmpty()
                        || level.clip(new ClipContext(eye, to.add(0, p.getEyeHeight(), 0), ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
                score = mark;
                best = to;
            }
            if (best != null) break;
        }
        if (best == null) return false;
        vanish(best);
        return true;
    }

    private void vanish(Vec3 to) {
        Vec3 from = p.position();
        blinkReady = now() + 25;
        lastDodge = now();
        moveCaster(to);
        syncVelocity(p);
        fx(Kind.KI_TELEPORT, to, from, p.getYRot(), 0, -1, 0);
    }

    /** Buried under gravel or walled in: out to the nearest dry spot with ground under it, if there is one. */
    private void digOut() {
        if (now() < blinkReady || charge >= 0 || beamStart >= 0 || bomb >= 0 || p.isPassenger() || IceDomainManager.frozen(p)) return;
        // Deep inside a mountain the whole search comes up empty, so it does not run every tick.
        blinkReady = now() + 20;
        Vec3 to = surface(p);
        if (to != null) vanish(to);
    }

    /** Vanilla walks these cells from the nearest outward. */
    static Vec3 surface(Player p) {
        var level = p.level();
        for (BlockPos cell : BlockPos.withinManhattan(p.blockPosition(), 8, 8, 8)) {
            if (!level.hasChunkAt(cell) || !hollow(level, cell) || !hollow(level, cell.above())) continue;
            Vec3 at = Vec3.atBottomCenterOf(cell);
            var box = p.getBoundingBox().move(at.subtract(p.position()));
            if (!level.noCollision(p, box) || level.containsAnyLiquid(box)) continue;
            double drop = Entity.collideBoundingBox(p, new Vec3(0, -1.1, 0), box, level, List.of()).y;
            if (drop > -1.1) return at.add(0, drop, 0);
        }
        return null;
    }
    private static boolean hollow(BlockGetter level, BlockPos pos) { return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(); }

    /** Harm that comes from the place itself, over and over. There is nothing to dodge, so the body stays calm. */
    private static boolean ambient(DamageSource source) {
        return source.getEntity() == null && source.getDirectEntity() == null && source.getSourcePosition() == null
                && !source.is(DamageTypeTags.IS_FALL) && !source.is(DamageTypeTags.IS_EXPLOSION)
                && !source.is(DamageTypeTags.IS_LIGHTNING) && !source.is(DamageTypes.GENERIC_KILL);
    }

    /** Potions and other harmful effects find no hold on an awakened caster. */
    public static boolean shrugs(Entity target, Entity giver) {
        var s = get(target);
        return s != null && s.instinct >= 0 && s.now() < s.instinctEnd
                && (!(giver instanceof Player) || giver == target || GodWandConfig.SERVER.instinctDodgePlayers);
    }

    /** Wait for the last tick of the fuse. Leaving earlier lets a creeper calm down again. */
    private void leaveBlast() {
        for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(7), Entity::isAlive)) {
            // getSwelling reaches 1 two ticks before the blast and passes it on the last one.
            boolean last = e instanceof net.minecraft.world.entity.monster.Creeper creeper ? creeper.getSwelling(1) > 1.001f
                    : e instanceof net.minecraft.world.entity.item.PrimedTnt tnt && tnt.getFuse() == 1;
            if (last && blink(e.position(), e instanceof net.minecraft.world.entity.monster.Creeper c && c.isPowered() ? 13 : 7.5)) return;
        }
    }

    /**
     * Dodge types: 0 sway back, 1 slip left, 2 slip right, 3 duck, 4 turn side-on, 5 diagonal slide,
     * 6 weave under from one side to the other, 7 full turn on the spot.
     */
    private void dodge(DamageSource source) {
        int t = now();
        if (p.isOnFire()) p.clearFire();
        if (source.is(DamageTypes.IN_WALL)) digOut();
        if (ambient(source) && !p.isInLava()) return;
        if (t - lastDodge < 3) return;
        if (source.getDirectEntity() instanceof LivingEntity && surrounded() && blink(p.position(), 5)) return;
        lastDodge = t;
        Vec3 pos = p.position(), face = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 right = new Vec3(-face.z, 0, face.x);
        Vec3 from = source.getSourcePosition();
        int type;
        Vec3 velocity = Vec3.ZERO;
        if (source.is(DamageTypeTags.IS_FALL)) type = 3;
        else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            Vec3 away = from == null ? face.reverse() : pos.subtract(from).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? face.reverse() : away.normalize();
            type = 5;
            Vec3 tangent = away.cross(new Vec3(0, 1, 0));
            velocity = away.scale(.32).add(tangent.scale(.37));
        } else if (from == null || source.is(DamageTypeTags.IS_FIRE) && source.getEntity() == null) {
            type = 1 + (dodgeIndex++ & 1);
            if (p.isInLava()) {
                if (falls(p.blockPosition()) || falls(BlockPos.containing(p.getEyePosition()))) {
                    // Rising in a lava fall rides it to the ceiling, so leave it sideways.
                    BlockPos cell = p.blockPosition();
                    Direction out = outOfFlow(pos.x - cell.getX() - .5, pos.z - cell.getZ() - .5,
                            d -> level.getFluidState(cell.relative(d)).isEmpty()
                                    && level.noCollision(p, p.getBoundingBox().move(d.getStepX(), 0, d.getStepZ())));
                    if (out != null) velocity = new Vec3(out.getStepX(), 0, out.getStepZ()).scale(.55);
                } else velocity = right.scale(type == 1 ? -.55 : .55).add(0, .72, 0);
            }
        } else {
            Vec3 rel = from.subtract(pos).multiply(1, 0, 1);
            rel = rel.lengthSqr() < 1e-4 ? face : rel.normalize();
            double side = rel.dot(right);
            weave(Double.NaN, Math.abs(side) > .7, from.subtract(p.getEyePosition()));
            return;
        }
        if (velocity.lengthSqr() > 0) {
            pendingVelocity = velocity;
            p.setDeltaMovement(velocity);
            syncVelocity(p);
        }
        Vec3 look = from == null ? face : from.subtract(p.getEyePosition());
        fx(Kind.KI_DODGE, pos, look, p.getYRot(), 0, type, 0);
    }

    private boolean falls(BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.hasProperty(FlowingFluid.FALLING) && fluid.getValue(FlowingFluid.FALLING);
    }

    /** The open side of the cell to leave by, the one already leaned towards first. Null when all are shut. */
    static Direction outOfFlow(double dx, double dz, java.util.function.Predicate<Direction> open) {
        return Direction.Plane.HORIZONTAL.stream()
                .sorted(Comparator.comparingDouble((Direction d) -> -(dx * d.getStepX() + dz * d.getStepZ())))
                .filter(open).findFirst().orElse(null);
    }

    /** True while the aura carries them. */
    public static boolean flies(Entity e) {
        var s = get(e);
        return s != null && s.flying;
    }

    /** No knockback while the dodge state or a cutscene of this kit holds the player. */
    public static boolean steady(Entity e) {
        var s = get(e);
        return s != null && (s.locked() || s.instinctOn());
    }

    /** The dodge state is running, as {@code KiClient.evading} tells it on a client. */
    static boolean evading(Entity e) {
        var s = get(e);
        return s != null && s.instinctOn();
    }

    /**
     * Full blocks are walked up. Sneaking keeps the vanilla step so the edge guard still holds. The server always
     * allows the higher step, because the client moves the player and the server would otherwise pull them back.
     */
    public static boolean strides(Player p) {
        if (p.isShiftKeyDown()) return false;
        return p.level().isClientSide()
                ? GodWandConfig.CLIENT.instinctStepUp && net.godwand.neoforge.client.crimson.KiClient.evading(p)
                : evading(p);
    }

    /** Pulls, throws and freezing of another caster slide off an active Instinct, as their damage does. */
    public static boolean unmoved(Entity target, Entity caster) {
        var s = get(target);
        return s != null && slides(s.locked(), s.instinctOn(), target == caster, caster instanceof Player, GodWandConfig.SERVER.instinctDodgePlayers);
    }
    static boolean slides(boolean locked, boolean instinct, boolean self, boolean byPlayer, boolean dodgePlayers) {
        return !self && (locked || instinct && (!byPlayer || dodgePlayers));
    }

    // ---------------------------------------------------------------- Shift+RMB: gathered sphere

    /** Blocks a ray runs through loaded chunks. On the server a clip past them loads or generates terrain inside the tick. */
    private static int loaded(net.minecraft.world.level.Level level, Vec3 from, Vec3 look, int range) {
        int far = 0;
        while (far < range && level.hasChunkAt(BlockPos.containing(from.add(look.scale(far + 1))))) far++;
        return far;
    }

    /** Same block ray on both sides. The server always recomputes it on confirmation. */
    public static Vec3 bombAim(Player player, Vec3 launch, double radius) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        int range = loaded(player.level(), eye, look, 200);
        var hit = player.level().clip(new ClipContext(eye, eye.add(look.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        boolean miss = hit.getType() == HitResult.Type.MISS;
        Vec3 at = hit.getLocation();
        // Looking down it lands where he aims, his own feet included.
        if (!miss && (look.y < 0 || eye.distanceToSqr(at) >= 24 * 24 && launch.distanceToSqr(at) > (radius + 2) * (radius + 2))) return at;
        // Looking up under a tree every ray ends in the leaves, so throw ahead along the yaw instead.
        Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot());
        double reach = bombReach(radius, miss ? Double.NaN : Math.hypot(at.x - launch.x, at.z - launch.z),
                loaded(player.level(), launch, ahead, (int) Math.ceil(Math.max(120, radius + 3))));
        if (reach < 0) return null;
        Vec3 flat = launch.add(ahead.x * reach, 0, ahead.z * reach);
        Vec3 top = flat.add(0, 24, 0);
        var ground = player.level().clip(new ClipContext(top, top.add(0, -80, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return ground.getType() == HitResult.Type.MISS ? flat : ground.getLocation();
    }

    /** Flat blocks from the launch point to the fallback target, or -1 when even the nearest safe one is not loaded. */
    static double bombReach(double radius, double hit, int loaded) {
        double near = radius + 3;
        return loaded < near ? -1 : Math.max(near, Math.min(Double.isNaN(hit) ? 120 : hit, loaded));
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
            if (q == p && p.hasDisconnected() || !nearby(q, bombCenter) && (prior == null || !prior.viewers.contains(q.getId()))) continue;
            net.godwand.platform.Services.NETWORK.sendToPlayer(q, cue);
            active.viewers.add(q.getId());
        }
    }

    private int guardUntil;
    private boolean softLanding;

    /** Nothing hurts the caster from the first gathering until the camera is his again. */
    public static boolean invulnerable(Player player) {
        var s = states.get(player.getUUID());
        return s != null && s.p == player && (s.gathering || s.now() < s.guardUntil);
    }

    private void startBomb() {
        if (bomb >= 0 || beamStart >= 0 || instinct >= 0 && now() - instinct < CUTSCENE || !SkillCooldowns.ready(p, SkillCooldownState.KI_BOMB)) return;
        if (!SpellCasts.allow(p, SpellMove.WORLD_SPHERE)) return;
        dropCharge();
        dropStep();
        bomb = now();
        anchor = p.position();
        gathering = true;
        liftHeight = headroom(p, anchor);
        bombTarget = anchor.add(Vec3.directionFromRotation(0, p.getYRot()).scale(80));
        bombCenter = anchor.add(0, BOMB_HEIGHT, 0);
        craterRadius = terrainRadius(GodWandConfig.SERVER.kiBombRadius);
        crater = null;
        SkillCooldowns.start(p, SkillCooldownState.KI_BOMB, SpellCasts.cooldown(p, SpellMove.WORLD_SPHERE, cooldown(GodWandConfig.SERVER.kiBombCooldownTicks)));
        SkillAccess.cast(p, MODE);
        sendBomb(GATHERING, 0);
    }
    /** How far the caster can rise from here, in half blocks. */
    public static double headroom(Player p, Vec3 from) {
        double height = 0;
        while (height < 12 && p.level().noCollision(p, p.getBoundingBox().move(from.subtract(p.position())).move(0, height + .5, 0)))
            height += .5;
        return height;
    }

    /** Where the caster floats: up while the sphere gathers, back down before it lands. */
    public static Vec3 seat(Vec3 anchor, double height, boolean gathering, double age) {
        double u = Mth.clamp(gathering ? (age - 10) / 64. : (BOMB_IMPACT - age) / 30., 0, 1);
        return anchor.add(0, height * u * u * (3 - 2 * u), 0);
    }

    private void moveCaster(Vec3 seat) {
        // Preserve mouse look even when a correction arrives during targeting.
        p.connection.teleport(seat.x, seat.y, seat.z, p.getYRot(), p.getXRot(),
                EnumSet.of(net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    /** How far around the caster creatures give their strength to the sphere. */
    public static final int GIVERS = 42;

    /** Villagers and tame-hearted animals. Everyone else keeps their strength. */
    public static boolean gives(Entity e) {
        return e instanceof LivingEntity l && l.isAlive() && !l.isSleeping() && !l.isInvisible() && !l.isInWater() && !l.isPassenger() && !l.isVehicle()
                && (l instanceof net.minecraft.world.entity.npc.AbstractVillager
                || l instanceof net.minecraft.world.entity.animal.Animal && !(l instanceof net.minecraft.world.entity.monster.Enemy));
    }

    private void dropBomb() {
        sendBomb(DISMISSED, 0);
        gathering = false;
        bomb = -1;
        if (p.isAlive() && !p.isPassenger() && p.distanceToSqr(anchor) < 16 * 16
                && level.noCollision(p, p.getBoundingBox().move(anchor.subtract(p.position()))))
            moveCaster(anchor);
    }

    private void bombTick(int t) {
        int age = t - bomb;
        // Whoever gives stands still. The effect runs out by itself, so nothing can leave a creature frozen.
        if (age >= 30 && (gathering || age < BOMB_THROW) && age % 10 == 0)
            for (LivingEntity giver : level.getEntitiesOfClass(LivingEntity.class, new AABB(anchor, anchor).inflate(GIVERS, 60, GIVERS), KiServer::gives))
                giver.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 16, 9, false, false, false));
        if (gathering && (!equipped(p) || age >= BOMB_AIM + AIM_LIMIT || p.isPassenger() || p.isSpectator())) {
            dropBomb();
            return;
        }
        if (gathering || age < BOMB_IMPACT) {
            Vec3 seat = seat(anchor, liftHeight, gathering, age);
            // The caster's own client does the floating. A teleport every tick shows each hitch of the server as a jump.
            if (left == 0 && p.distanceToSqr(seat) > 16) {
                if (level.noCollision(p, p.getBoundingBox().move(seat.subtract(p.position())))) moveCaster(seat);
            }
            p.fallDistance = 0;
            if (gathering) return;
        }
        if (age == BOMB_IMPACT) {
            blast(bombTarget, GodWandConfig.SERVER.kiBombRadius, (float) (GodWandConfig.SERVER.kiBombDamage * GodWandConfig.skillDamageMultiplier(MODE, 1)), 1);
            if (GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBombTerrain))
                crater = new KiCrater(BlockPos.containing(bombTarget), craterRadius);
            fx(Kind.KI_BOMB_HIT, bombTarget, Vec3.ZERO, 0, craterRadius, 0, 0);
            GodWandAdvancements.award(p, "use_14");
        }
        if (crater != null && left >= 4) {
            // Digging has a time budget. A long hitch must not multiply it.
        } else if (crater != null) {
            if (!GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.kiBombTerrain)
                    || crater.advance(level, System.nanoTime() + 20_000_000L)) {
                crater = null;
                bomb = -1;
            }
        } else if (age > BOMB_IMPACT) bomb = -1;
    }

    // ---------------------------------------------------------------- tick

    public static void tick(MinecraftServer server) {
        long now = System.nanoTime();
        int steps = steps((now - lastTick) / (double) server.tickRateManager().nanosecondsPerTick());
        lastTick = now;
        for (left = steps - 1; left >= 0; left--) {
            clock++;
            states.values().removeIf(s -> !s.update());
        }
    }
    /** The caster left this world mid-cast. Watchers here must see it end, and the dodge state still costs its cooldown. */
    private void abandon() {
        leave();
        // A respawned or returning player is a new object and starts with clean cooldowns, as for every other skill.
        if (instinct >= 0 && !p.hasDisconnected() && !p.isRemoved()) instinctCooldown();
    }
    /** Ends everything that belongs to the world being left, for those still in it. */
    private void leave() {
        land();
        dropCharge();
        dropStep();
        if (bomb >= 0 && (gathering || now() - bomb < BOMB_IMPACT)) sendBomb(DISMISSED, 0);
        if (instinct >= 0) fx(Kind.KI_END, anchor, Vec3.ZERO, 0, 0, FADE, 0);
    }
    /** Silver Sense goes through a portal. True when the state moved with its player, or is waiting for them. */
    private boolean follow() {
        if (!instinctOn() || p.hasDisconnected() || p.isDeadOrDying()) return false;
        var next = level.getServer().getPlayerList().getPlayer(p.getUUID());
        if (next == null) return false;
        // Leaving The End, they are out of every world until the credits are closed.
        if (next.isRemoved()) return true;
        if (!GodWandConfig.SERVER.isDimensionAllowed(next.level().dimension().location().toString())) return false;
        leave();
        beamStart = bomb = -1;
        gathering = false;
        crater = null;
        dent = null;
        pendingVelocity = null;
        softLanding = false;
        p = next;
        level = (ServerLevel) next.level();
        keys = 0;
        awaitUp = false;
        anchor = p.position();
        // Not List.of(): uproot() calls removeIf on it, which an immutable list refuses.
        loose = new ArrayList<>();
        running.clear();
        // Their client dropped every effect with the old world, and syncObservers never replays to the caster.
        var cue = new Fx(Kind.KI_INSTINCT, p.getId(), anchor, Vec3.directionFromRotation(0, p.getYRot()), 0, 0,
                instinctEnd - instinct - CUTSCENE, 0, FADE);
        running.put(Kind.KI_INSTINCT, new Broadcast(cue, instinct));
        net.godwand.platform.Services.NETWORK.sendToPlayer(p, new Fx(cue.kind(), cue.source(), cue.pos(), cue.look(),
                cue.angle(), cue.width(), cue.data(), now() - instinct, cue.end()));
        return true;
    }
    private static int cooldown(int ticks) {
        return ticks == 0 ? 0 : Math.min(SkillCooldownState.MAX_TICKS, GodWandConfig.cooldownTicks(ticks));
    }
    private void instinctCooldown() {
        instinct = -1;
        SkillCooldowns.start(p, MODE, SpellCasts.cooldown(p, SpellMove.SILVER_SENSE, cooldown(GodWandConfig.SERVER.instinctCooldownTicks)));
    }

    /** False drops the state. */
    private boolean update() {
        if (p.hasDisconnected() || p.isRemoved() || p.level() != level) {
            if (!follow()) { abandon(); return false; }
            if (p.isRemoved()) return true;
        }
        int t = now();
        if (!p.isAlive()) { charge = -1; beamStart = -1; if (instinct >= 0 && t < instinctEnd) instinctEnd = t; if (bomb >= 0 && (gathering || t - bomb < BOMB_IMPACT)) {
                sendBomb(DISMISSED, 0);
                gathering = false;
                bomb = -1;
            } }
        if (!equipped(p) || !p.isAlive() || p.isPassenger() || IceDomainManager.frozen(p)) dropStep();
        if (stepAt >= 0 && t >= stepAt) { stepAt = -1; step(); }
        flight();
        if (softLanding) {
            // Thrown at his own feet, the ground he stood on is gone.
            p.fallDistance = 0;
            if (t >= guardUntil && (p.onGround() || p.isInWater())) softLanding = false;
        }
        if (charge >= 0 && (!equipped(p) || t - charge > 20 * 30)) dropCharge();
        if (beamStart >= 0) beamTick(t);
        if (instinct >= 0 && p.isAlive()) uproot(t - instinct); else loose = List.of();
        if (left == 0 && bomb < 0 && locked() && anchor != null && p.position().distanceToSqr(anchor) > .04) {
            p.connection.teleport(anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
            p.setDeltaMovement(Vec3.ZERO);
        }
        if (p.isAlive() && instinctOn() && !locked()) { leaveBlast(); anticipate(t); }
        if (pendingVelocity != null) {
            // Override the explosion push that lands after the cancelled hurt in the same tick.
            p.setDeltaMovement(pendingVelocity);
            syncVelocity(p);
            pendingVelocity = null;
        }
        if (instinct >= 0 && t >= instinctEnd + FADE) instinctCooldown();
        if (bomb >= 0) bombTick(t);
        syncObservers(t);
        return charge >= 0 || beamStart >= 0 || instinct >= 0 || bomb >= 0 || falling || softLanding || dent != null || equipped(p) || keys != 0;
    }

    public static void logout(ServerPlayer player) {
        var s = states.remove(player.getUUID());
        if (s != null) s.abandon();
    }
    public static void stopped() { states.clear(); }
}
