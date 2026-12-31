package net.godwand.enuma;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.EaFramePayload;
import net.godwand.network.EaInputPayload;
import net.godwand.platform.Services;
import net.godwand.skill.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

/** Authoritative cast. Packet serials pair edges, never define aim, location or elapsed time. */
public final class EaServer {
    // A cold renderer can stall the integrated client for a second. Silence can only cancel.
    private static final int TIMEOUT = 40;
    private static final int MODE = GodWandItem.MODE_ENUMA_ELISH;
    private static final Map<UUID,EaServer> active = new LinkedHashMap<>();
    private static final Map<ServerPlayer,Inputs> inputs = new WeakHashMap<>();
    private static Predicate<ServerPlayer> eligible = p -> true;
    public static void setPermission(Predicate<ServerPlayer> test) { eligible = test; }
    private static final class Inputs {
        int serial, tick, count;
        boolean seen;
    }
    private final ServerLevel level;
    private final ServerPlayer owner;
    private final int serial;
    private final long seed;
    private final ItemStack wand;
    private final float drawYaw, drawPitch;
    private float fireYaw, firePitch;
    private final EaClock clock;
    private final EaCombat combat = new EaCombat();
    private final EaTerrain terrain = new EaTerrain();
    private final Set<ServerPlayer> viewers = Collections.newSetFromMap(new IdentityHashMap<>());
    private int last;
    private long heard;
    private int length, width;
    private boolean dig, free;
    private Vec3 base, anchor, releaseFeet;
    private EaGeometry shot;

    /** Far below zero, so no drop out of the air adds up to damage. Landing resets it. */
    private static final int SOFT_FALL = -100_000;

    private EaServer(ServerPlayer p, int serial) {
        owner = p;
        level = (ServerLevel)p.level();
        wand = p.getMainHandItem();
        this.serial = serial;
        base = anchor = p.position();
        drawYaw = p.getYRot();
        drawPitch = p.getXRot();
        seed = level.getRandom().nextLong();
        last = now();
        heard = System.nanoTime();
        dig = canDig();
        clock = new EaClock(last);
        length = GodWandConfig.SERVER.enumaLength;
        width = GodWandConfig.SERVER.enumaWidth;
    }
    /** The player whose build and PvP rights a cast uses: the caster, or the online owner of a companion. */
    static ServerPlayer player(LivingEntity caster) {
        if (caster instanceof ServerPlayer p) return p;
        return caster instanceof OwnableEntity pet && pet.getOwner() instanceof ServerPlayer p ? p : null;
    }
    static boolean canDig() {
        var cfg = GodWandConfig.SERVER;
        return cfg.terrain(cfg.enumaTerrain) && cfg.enumaTerrainBudget > 0;
    }
    private int now() { return (int)level.getGameTime(); }
    private static boolean allowed(ServerPlayer p) {
        var cfg = GodWandConfig.SERVER;
        return p.isAlive() && !p.hasDisconnected() && !p.isSpectator() && !p.isPassenger()
                && !cfg.skillDisabled(MODE) && cfg.isDimensionAllowed(p.level().dimension().location().toString())
                && eligible.test(p) && net.godwand.skill.SkillAccess.allows(p, MODE) && !IceDomainManager.frozen(p) && !IceDomainManager.movementLocked(p)
                && !AtomicManager.movementLocked(p) && !FugaManager.movementLocked(p)
                && !SilentGateManager.movementLocked(p) && !SwordRainManager.movementLocked(p)
                && !BlueRedManager.movementLocked(p);
    }
    private static boolean holding(ServerPlayer p) {
        var hand = p.getMainHandItem();
        return !p.isUsingItem() && (hand.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(hand) == MODE);
    }
    public static boolean locked(ServerPlayer p) {
        EaServer s = active.get(p.getUUID());
        return s != null && s.owner == p && s.level == p.level() && s.clock.cancelAge(s.now()) < 0;
    }
    /** Held in place, until the caster's camera is back and they fly on their own, and again from the shot on. */
    public static boolean rooted(ServerPlayer p) { return locked(p) && !active.get(p.getUUID()).free; }
    /** While the film plays. Waiting for the shot has no time limit, so it gives no protection. */
    public static boolean invulnerable(ServerPlayer p) {
        EaServer s = active.get(p.getUUID());
        return s != null && locked(p) && (s.shot != null || !s.free && s.clock.age(s.now()) < EaClock.READY + EaClock.RETURN);
    }
    public static void input(ServerPlayer p, EaInputPayload msg) {
        int action = msg.action();
        if (action < 0 || action > 4) return;
        var in = inputs.computeIfAbsent(p,k -> new Inputs());
        int now = (int)p.level().getGameTime();
        if (in.tick != now) { in.tick = now; in.count = 0; }
        if (++in.count > 6) return;
        EaServer s = active.get(p.getUUID());
        if (action == 0) {
            if (in.seen && msg.serial() - in.serial <= 0) return;
            in.serial = msg.serial();
            in.seen = true;
            if (s != null || !holding(p) || !allowed(p) || !SkillCooldowns.ready(p,MODE)) return;
            s = new EaServer(p,msg.serial());
            active.put(p.getUUID(),s);
            s.broadcast(false);
        } else if (s != null && s.owner == p && s.level == p.level() && s.serial == msg.serial()
                && s.shot == null && s.clock.cancelAge(now) < 0) {
            if (lost(now - s.last,System.nanoTime() - s.heard) || !allowed(p) || !holding(p) || p.getMainHandItem() != s.wand
                    || !s.free && gone(p.position(),s.anchor)) {
                s.end(true);
            } else if (action == 1 || action == 4) {
                s.last = now;
                s.heard = System.nanoTime();
                s.free |= action == 4 && s.clock.age(now) >= EaClock.READY;
            } else if (action == 3) s.end(true);
            else if (s.clock.age(now) >= EaClock.READY) {
                if (!s.free) s.place(s.anchor);
                s.end(false);
            }
        }
    }
    /** A server that was stuck runs dozens of ticks in a moment to catch up. The caster is only silent if real time passed too. */
    static boolean lost(int ticks, long nanos) { return ticks > TIMEOUT && nanos > TIMEOUT*50_000_000L; }
    /** A boss that drags the caster is undone every tick. Only a real teleport, far in a single tick, ends the cast. */
    public static boolean gone(Vec3 at, Vec3 anchor) { return at.distanceToSqr(anchor) > 16*16; }
    private void end(boolean abort) {
        int now = now();
        Vec3 dir = owner.getLookAngle().normalize();
        boolean aims = dir.lengthSqr() > .99;
        boolean denied = !abort && aims && clock.fires(now) && !net.godwand.skill.SpellCasts.allow(owner,net.godwand.api.SpellMove.ENUMA_ELISH);
        if (!clock.end(now,abort || denied || !aims)) return;
        if (clock.releaseAge(now) == 0) {
            net.godwand.skill.SkillAccess.cast(owner, MODE);
            var cfg = GodWandConfig.SERVER;
            length = cfg.enumaLength;
            width = cfg.enumaWidth;
            free = false;
            releaseFeet = anchor = owner.position();
            base = releaseFeet.add(0,-room(owner,-5),0);
            fireYaw = owner.getYRot();
            firePitch = owner.getXRot();
            shot = new EaGeometry(owner.getEyePosition(),dir,length,width,seed);
            dig &= canDig();
        }
        else owner.fallDistance = SOFT_FALL;
        // A client that gave up on a stuck server sends the summon and the cancel together. Nothing was cast.
        if (!denied && (!abort || clock.age(now) > 0)) SkillCooldowns.start(owner,MODE,
                net.godwand.skill.SpellCasts.cooldown(owner,net.godwand.api.SpellMove.ENUMA_ELISH,GodWandConfig.skillCooldownTicks(MODE,1)));
        broadcast(false);
    }
    private void broadcast(boolean stop) {
        broadcast(level,owner,seed,clock,shot,owner.getLookAngle(),length,width,viewers,stop);
    }
    static void broadcast(ServerLevel level, LivingEntity owner, long seed, EaClock clock, EaGeometry shot, Vec3 look,
                          int length, int width, Set<ServerPlayer> viewers, boolean stop) {
        int now = (int)level.getGameTime();
        Vec3 o = shot == null ? owner.getEyePosition() : shot.origin();
        Vec3 d = shot == null ? look : shot.direction();
        var packet = new EaFramePayload(owner.getId(),seed,stop ? -1 : clock.age(now),clock.releaseAge(now),
                clock.cancelAge(now),length,width,o.x,o.y,o.z,(float)d.x,(float)d.y,(float)d.z);
        if (!stop) for (ServerPlayer q : level.players()) {
            double s = shot == null ? 0 : Math.min(length,Math.max(0,q.position().subtract(o).dot(d)));
            if (q == owner || q.distanceToSqr(o.add(d.scale(s))) <= 192 * 192) viewers.add(q);
            else if (viewers.remove(q)) Services.NETWORK.sendToPlayer(q,new EaFramePayload(owner.getId(),seed,
                    -1,-1,-1,length,width,o.x,o.y,o.z,(float)d.x,(float)d.y,(float)d.z));
        }
        viewers.removeIf(q -> q.hasDisconnected() || q.level() != level);
        for (var q : viewers) Services.NETWORK.sendToPlayer(q,packet);
        if (stop) viewers.clear();
    }
    private static double smooth(double x) {
        x = Math.min(1,Math.max(0,x));
        return x*x*(3-2*x);
    }
    /** How far a caster can move straight up, or down when negative, before a block stops them. */
    public static double room(net.minecraft.world.entity.Entity e, double reach) {
        double low = 0, high = 1;
        if (e.level().noCollision(e,e.getBoundingBox().expandTowards(0,reach,0))) return Math.abs(reach);
        for (int i = 0; i < 10; i++) {
            double mid = (low+high)/2;
            if (e.level().noCollision(e,e.getBoundingBox().expandTowards(0,reach*mid,0))) low = mid; else high = mid;
        }
        return low*Math.abs(reach);
    }
    public static double lift(double age) { return 5*smooth((age-190)/128.0); }
    /** Recoil of the shot, then the way back down, up to the five blocks of the lift. */
    static Vec3 settle(EaGeometry shot, Vec3 rest, Vec3 base, int r) {
        // A firm shove back (about 3 b/s) and a damped settle; a 3-tick snap read as a camera pop.
        double recoil = (.95*smooth((r-4)/6.0)-.3*smooth((r-10)/14.0))*(1-smooth((r-65-EaClock.HOLD)/30.0));
        return rest.lerp(base,smooth((EaView.visualAge(r)-94-EaClock.HOLD)/25.0)).subtract(shot.direction().scale(recoil));
    }
    private boolean move(Vec3 next) {
        Vec3 delta = next.subtract(owner.position());
        if (delta.lengthSqr() > .000001) {
            var box = owner.getBoundingBox().expandTowards(delta);
            if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(owner,box)) return false;
        }
        place(next);
        anchor = next;
        owner.setDeltaMovement(Vec3.ZERO);
        owner.fallDistance = 0;
        return true;
    }
    private void place(Vec3 next) {
        if (next.distanceToSqr(owner.position()) > .000001) {
            // 1.21.1 accepts absolute destinations, then subtracts the player's angles
            // for relative packet fields. Preserve both axes (zero delta on the wire).
            owner.connection.teleport(next.x,next.y,next.z,owner.getYRot(),owner.getXRot(),Set.of(
                    net.minecraft.world.entity.RelativeMovement.Y_ROT, net.minecraft.world.entity.RelativeMovement.X_ROT));
        }
    }
    private boolean advance(int concurrent) {
        int now = now(), age = clock.age(now), r = clock.stormAge(now);
        if (clock.phase(now) == EaClock.Phase.DONE || owner.level() != level || !owner.isAlive()
                || owner.hasDisconnected()) return false;
        if (clock.cancelAge(now) >= 0) return true;
        if (!allowed(owner) || !free && gone(owner.position(),anchor)) {
            if (shot != null) return false;
            end(true);
            return true;
        }
        if (free) {
            owner.fallDistance = 0;
            // Gravity still adds up here, and the next hit would send it to the client as a throw to the ground.
            if (!owner.hurtMarked) owner.setDeltaMovement(Vec3.ZERO);
            // The client flies down on this key. Here it would crouch and lower the eyes the shot leaves from.
            owner.setShiftKeyDown(false);
        } else place(anchor);
        ((net.godwand.mixin.ServerGamePacketListenerAccessor)owner.connection).godwand$setAboveGroundTickCount(0);
        if (shot != null || age < EaClock.READY) {
            owner.setYRot(shot == null ? drawYaw : fireYaw);
            owner.setXRot(shot == null ? drawPitch : firePitch);
            owner.setYHeadRot(owner.getYRot());
            owner.setYBodyRot(owner.getYRot());
        }
        dig &= canDig();
        if (shot == null) {
            if (lost(now-last,System.nanoTime()-heard) || !holding(owner) || owner.getMainHandItem() != wand) {
                end(true);
                return true;
            }
            if (!free && !move(base.add(0,lift(age),0))) move(anchor);
            EaCombat.charge(level,owner,age);
        } else {
            if (!move(settle(shot,releaseFeet,base,r))) move(anchor);
            if (r >= 4 && r < EaClock.COLLAPSE || r == EaClock.BURST) combat.tick(level,owner,r == EaClock.BURST ? shot.terrainEnvelope() : shot,r);
            if (r >= 4 && r <= EaClock.COLLAPSE && owner.isAlive() && active.get(owner.getUUID()) == this)
                terrain.tick(level,owner,shot,r,dig,concurrent);
        }
        if (age % 5 == 0 || r == 4 || r == EaClock.COLLAPSE || r == EaClock.BURST) broadcast(false);
        return true;
    }
    public static void tick(ServerLevel level) {
        if (active.isEmpty()) return;
        var tasks = new ArrayList<EaServer>();
        int count = 0;
        for (var s : active.values()) if (s.level == level) {
            tasks.add(s);
            int r = s.clock.stormAge(s.now());
            if (s.dig && r >= 4 && r < EaClock.COLLAPSE) count++;
        }
        if (tasks.size() > 1) Collections.rotate(tasks,(int)level.getGameTime());
        for (var s : tasks) {
            var key = s.owner.getUUID();
            if (active.get(key) == s && !s.advance(Math.max(1,count)) && active.remove(key,s)) {
                if (s.shot == null && s.clock.cancelAge(s.now()) < 0 && s.owner.isAlive()) s.end(true);
                if (s.shot != null) {
                    s.owner.fallDistance = SOFT_FALL;
                    net.godwand.skill.GodWandAdvancements.award(s.owner,"use_13");
                }
                s.broadcast(true);
            }
        }
    }
    public static void onLeave(ServerPlayer p) {
        EaServer s = active.get(p.getUUID());
        if (s != null && s.owner == p) {
            active.remove(p.getUUID());
            if (s.shot == null && p.isAlive()) s.end(true);
            s.broadcast(true);
        }
        inputs.remove(p);
    }
    public static void clearAll() { active.clear(); inputs.clear(); }
}
