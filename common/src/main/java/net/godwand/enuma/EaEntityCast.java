package net.godwand.enuma;

import net.godwand.api.GodWandApi;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.skill.IceDomainManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** A mob's cast through GodWandApi: the player's timeline, damage and digging, aimed at a target and fired on its own. */
public final class EaEntityCast {
    /** Ticks from the start to the release, and to the end of the recovery. */
    public static final int FIRE = EaClock.READY, DURATION = EaClock.READY + EaClock.WINDUP + EaClock.FINISH;
    // The blade leaves the gate and settles in the hand. Turning earlier would leave it behind.
    private static final int GRIPPED = 106;
    private static final float TURN = 10;

    private final ServerLevel level;
    private final LivingEntity caster, target;
    private final long seed;
    private final EaClock clock;
    private final EaCombat combat = new EaCombat();
    private final EaTerrain terrain = new EaTerrain();
    private final Set<ServerPlayer> viewers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Vec3 base;
    private Vec3 aim, anchor, releaseFeet;
    private EaGeometry shot;
    private int length = GodWandConfig.SERVER.enumaLength, width = GodWandConfig.SERVER.enumaWidth;
    private boolean dig, over;

    /** A player's own cast needs its input, wand and cooldown, so it never runs through here. */
    public static boolean canStart(LivingEntity caster) { return !(caster instanceof Player) && !held(caster); }

    public EaEntityCast(ServerLevel level, LivingEntity caster, Vec3 aim, LivingEntity target, boolean allowTerrain) {
        this.level = level;
        this.caster = caster;
        this.aim = aim;
        this.target = target;
        dig = allowTerrain;
        base = anchor = caster.position();
        seed = level.getRandom().nextLong();
        clock = new EaClock(now());
        face(direction(),360);
        broadcast(false);
    }

    private int now() { return (int)level.getGameTime(); }

    private static boolean held(LivingEntity e) {
        return e.isPassenger() || IceDomainManager.frozen(e) || VoidDomain.locked(e);
    }

    private boolean allowed() {
        var cfg = GodWandConfig.SERVER;
        return !cfg.skillDisabled(GodWandItem.MODE_ENUMA_ELISH)
                && (level.dimension() == HorizonRoom.KEY || cfg.isDimensionAllowed(GodWandApi.dimensionId(level)));
    }

    /** False once the cast is over. Death, unloading and a change of dimension all end it here. */
    public boolean tick() {
        if (over) return false;
        int now = now(), age = clock.age(now), r = clock.stormAge(now);
        if (clock.phase(now) == EaClock.Phase.DONE || !caster.isAlive() || caster.level() != level || held(caster)
                || !allowed() || caster.position().distanceToSqr(anchor) > 4) {
            stop();
            return false;
        }
        if (shot == null) {
            // A target that died or left keeps its last position.
            if (target != null && target.isAlive() && target.level() == level)
                aim = target.position().add(0,target.getBbHeight()*.5,0);
            hold(base.add(0,EaServer.lift(age),0));
            if (age >= EaClock.READY) fire(now);
            else if (age >= GRIPPED) face(direction(),TURN);
            EaCombat.charge(level,caster,age);
        } else {
            hold(EaServer.settle(shot,releaseFeet,base,r));
            face(shot.direction(),360);
            dig &= EaServer.canDig();
            if (r >= 4 && r < EaClock.COLLAPSE || r == EaClock.BURST)
                combat.tick(level,caster,r == EaClock.BURST ? shot.terrainEnvelope() : shot,r);
            if (r >= 4 && r <= EaClock.COLLAPSE && !over) terrain.tick(level,caster,shot,r,dig,1);
        }
        // A damage or break listener may have cancelled this cast.
        if (over) return false;
        if (age % 5 == 0 || r == 4 || r == EaClock.COLLAPSE || r == EaClock.BURST) broadcast(false);
        return true;
    }

    private void fire(int now) {
        clock.end(now,false);
        length = GodWandConfig.SERVER.enumaLength;
        width = GodWandConfig.SERVER.enumaWidth;
        releaseFeet = caster.position();
        shot = new EaGeometry(caster.getEyePosition(),direction(),length,width,seed);
        face(shot.direction(),360);
        broadcast(false);
    }

    /** Ends the cast at any stage and clears it from every viewer. */
    public void stop() {
        if (over) return;
        over = true;
        broadcast(true);
    }

    private Vec3 direction() {
        Vec3 d = aim.subtract(caster.getEyePosition());
        return (d.lengthSqr() < 1e-4 ? caster.getLookAngle() : d).normalize();
    }

    // No flag is left on the mob, so nothing has to be undone after an unload or a crash.
    private void hold(Vec3 next) {
        Vec3 delta = next.subtract(caster.position());
        var box = caster.getBoundingBox().expandTowards(delta);
        if (level.getWorldBorder().isWithinBounds(box) && level.noCollision(caster,box)) {
            if (delta.lengthSqr() > 1e-6) caster.setPos(next.x,next.y,next.z);
            anchor = next;
        }
        caster.setDeltaMovement(Vec3.ZERO);
        // Credit the lift in advance: however the cast ends, that part of the fall costs nothing.
        caster.fallDistance = (float)-Math.max(0,caster.getY()-base.y);
        if (caster instanceof Mob mob) mob.getNavigation().stop();
    }

    private void face(Vec3 d, float step) {
        float yaw = d.x*d.x+d.z*d.z < 1e-6 ? caster.getYRot() : (float)Math.toDegrees(Math.atan2(-d.x,d.z));
        yaw = Mth.approachDegrees(caster.getYRot(),yaw,step);
        caster.setYRot(yaw);
        caster.setYHeadRot(yaw);
        caster.setYBodyRot(yaw);
        caster.setXRot(Mth.approachDegrees(caster.getXRot(),(float)-Math.toDegrees(Math.asin(Mth.clamp(d.y,-1.,1.))),step));
    }

    private void broadcast(boolean stop) {
        EaServer.broadcast(level,caster,seed,clock,shot,direction(),length,width,viewers,stop);
    }
}
