package net.godwand.skill;

import net.godwand.api.SpellMove;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.BlueRedPayload;
import net.godwand.platform.Services;
import net.godwand.skill.BlueRedRules.BlueState;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;

import java.util.*;

/** Server authority for Blue, Red and Purple (mode 8). Nothing here is saved: a server restart clears it. */
public final class BlueRedManager {
    interface Sender { void send(ServerLevel level, Vec3 pos, CustomPacketPayload payload); }
    interface Finder { List<Entity> find(ServerLevel level, AABB box); }
    interface Hurter { boolean hurt(Entity target, ServerPlayer caster, float amount); }

    /** Test seams: the real ones fan out to players within 256 blocks, scan the level and route through SpellDamage. */
    static Sender sender = (level, pos, payload) -> Services.NETWORK.sendToNearby(level, pos, 256, payload);
    static Finder finder = (level, box) -> level.getEntities((Entity) null, box, Entity::isAlive);
    static Hurter hurter = (target, caster, amount) ->
            SpellDamage.hurt(target, caster.serverLevel().damageSources().indirectMagic(caster, caster), amount);

    public static final class Blue {
        final ServerPlayer owner;
        final ServerLevel level;
        Vec3 pos, vel = Vec3.ZERO;
        BlueState state = BlueState.CHARGING;
        int age, anchoredAge;
        float credited;
        int kills;
        final List<BlueEater.Eaten> eaten = new ArrayList<>();
        Blue(ServerPlayer owner, ServerLevel level, Vec3 pos) { this.owner = owner; this.level = level; this.pos = pos; }
        boolean held() { return state != BlueState.ANCHORED; }
        public BlueState state() { return state; }
        public Vec3 pos() { return pos; }
    }

    static final class Red {
        final ServerPlayer shooter;
        final ServerLevel level;
        Vec3 origin = Vec3.ZERO, dir = Vec3.ZERO;
        int age, charged;
        double power = 1;
        boolean fired;
        final Set<UUID> struck = new HashSet<>();
        /** Blues whose owner was not allowed to fuse with this Red: it flies past them. */
        final Set<Blue> refused = new HashSet<>();
        Red(ServerPlayer shooter, ServerLevel level) { this.shooter = shooter; this.level = level; }
    }

    public static final class Purple {
        final ServerLevel level;
        final Vec3 center;
        final ServerPlayer owner, shooter;
        int age, cursor, stain;
        /** When the crater was dug and the land stained (ages), -1 until then. */
        public int dugAt = -1, stainedAt = -1;
        final List<BlueEater.Eaten> lifted = new ArrayList<>();
        final Set<UUID> released = new HashSet<>();
        Purple(ServerLevel level, Vec3 center, ServerPlayer owner, ServerPlayer shooter) { this.level = level; this.center = center; this.owner = owner; this.shooter = shooter; }
        public int age() { return age; }
        public Vec3 center() { return center; }
        boolean participant(Entity e) { return SpellDamage.isCaster(e, owner) || SpellDamage.isCaster(e, shooter); }
    }

    private static final List<Blue> BLUES = new ArrayList<>();
    private static final List<Purple> PURPLES = new ArrayList<>();
    private static final List<Red> REDS = new ArrayList<>();
    /** Mobs Red has just struck, held still for the hit-stop before their knockback. */
    private record HitStop(Entity entity, Vec3 at, Vec3 knock, int[] left) {
        HitStop(Entity entity, Vec3 at, Vec3 knock, int ticks) { this(entity, at, knock, new int[]{ticks}); }
    }
    private static final List<HitStop> HIT_STOPS = new ArrayList<>();

    private BlueRedManager() {}

    public static List<Blue> blues(ServerLevel level) {
        List<Blue> out = new ArrayList<>();
        for (Blue b : BLUES) if (b.level == level) out.add(b);
        return out;
    }

    private static Blue blueOf(ServerPlayer player) {
        for (Blue b : BLUES) if (SpellDamage.isCaster(b.owner, player)) return b;
        return null;
    }

    static boolean holdsBlueRed(ServerPlayer player) {
        var stack = player.getMainHandItem();
        return stack.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(stack) == GodWandItem.MODE_BLUE_RED;
    }

    private static Vec3 aim(ServerPlayer player) {
        return net.godwand.neoforge.voidsky.HorizonBlue.aim(player.level(),
                player.getEyePosition().add(player.getLookAngle().scale(BlueRedRules.BLUE_DISTANCE)));
    }

    private static Red chargingRedOf(ServerPlayer player) {
        for (Red r : REDS) if (!r.fired && SpellDamage.isCaster(r.shooter, player)) return r;
        return null;
    }

    private static void sendToOwnerIfOnline(ServerPlayer owner, BlueRedPayload payload) {
        if (Services.NETWORK != null && owner != null && owner.connection != null && !owner.hasDisconnected()) {
            Services.NETWORK.sendToPlayer(owner, payload);
        }
    }

    private static BlueRedPayload event(int kind, ServerPlayer who, Vec3 at, Vec3 dir) {
        return new BlueRedPayload(kind, who.getId(), -1, 0, at.x, at.y, at.z, dir.x, dir.y, dir.z, 0);
    }

    /** Right click on Blue/Red: Red starts charging in front of the caster. Refused while the caster still holds Blue. */
    public static boolean beginRed(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_BLUE_RED)) return false;
        Blue own = blueOf(player);
        // Right click while holding Blue: both buttons, the Purple shot (owner, 2026-11-20).
        if (own != null && own.held()) return startShot(player);
        if (own != null && own.held() || chargingRedOf(player) != null || !player.isAlive() || player.isSpectator()) return false;
        ServerLevel level = player.serverLevel();
        if (!GodWandConfig.SERVER.isDimensionAllowed(level.dimension().location().toString())) return false;
        if (!SkillCooldowns.ready(player, SkillCooldownState.RED_SLOT)) return false;
        REDS.add(new Red(player, level));
        send(level, player.getEyePosition(), event(BlueRedPayload.RED_CHARGE, player, player.getEyePosition(), Vec3.ZERO));
        return true;
    }

    /** Called every use tick (owner, 2026-11-19): Red is held as long as the player likes, gathering power; sneaking calls it off. */
    public static void chargeTick(ServerPlayer player, int usedTicks) {
        if (shotOf(player) != null) return;
        Red red = chargingRedOf(player);
        if (red == null) return;
        if (player.isShiftKeyDown()) { cancelRed(player); player.stopUsingItem(); return; }
        red.charged = usedTicks;
    }

    /** Right click let go: Red fires with the power it has built (BlueRedRules.redPower); a tap is called off with no cooldown. */
    public static void releaseRed(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_BLUE_RED)) return;
        if (shotOf(player) != null) { releaseShot(player); return; }
        Red red = chargingRedOf(player);
        if (red == null) return;
        if (red.charged < BlueRedRules.RED_MIN_CHARGE) { cancelRed(player); return; }
        double power = BlueRedRules.redPower(red.charged, GodWandConfig.SERVER.redChargeTicks);
        if (!SpellCasts.allow(player, SpellMove.RED, 0, power, false)) { cancelRed(player); return; }
        red.power = power;
        red.fired = true;
        SkillAccess.cast(player, GodWandItem.MODE_BLUE_RED);
        GodWandAdvancements.award(red.shooter, "red");
        red.dir = player.getLookAngle().normalize();
        red.origin = player.getEyePosition().add(red.dir.scale(1.5));
        send(red.level, red.origin, new BlueRedPayload(BlueRedPayload.RED_FIRE, player.getId(), -1, 0, red.origin.x, red.origin.y, red.origin.z,
                red.dir.x, red.dir.y, red.dir.z, (int) Math.round(red.power * 100)));
        SkillCooldowns.start(player, SkillCooldownState.RED_SLOT,
                SpellCasts.cooldown(player, SpellMove.RED, GodWandConfig.skillCooldownTicks(SkillCooldownState.RED_SLOT, 1)));
    }

    /** Called off (sneak, a tap, or switching skill): an unfired Red goes with no cooldown; a fired one flies on. */
    public static void cancelRed(ServerPlayer player) {
        Red red = chargingRedOf(player);
        if (red == null) return;
        REDS.remove(red);
        var payload = event(BlueRedPayload.RED_CANCEL, player, player.getEyePosition(), Vec3.ZERO);
        send(red.level, player.getEyePosition(), payload);
        sendToOwnerIfOnline(player, payload);
    }

    /** One tick of Red's flight; returns terrain inspections used. */
    private static int fly(Red red, int budget, long deadline) {
        var cfg = GodWandConfig.SERVER;
        double range = cfg.redRange;
        Vec3 from = BlueRedRules.redAt(red.origin, red.dir, BlueRedRules.RED_SPEED, red.age);
        red.age++;
        boolean last = red.age * BlueRedRules.RED_SPEED >= range;
        Vec3 to = last ? red.origin.add(red.dir.scale(range)) : BlueRedRules.redAt(red.origin, red.dir, BlueRedRules.RED_SPEED, red.age);
        // Never load terrain: Red stops where loaded chunks stop.
        if (red.level.getChunkSource().getChunkNow(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4) == null) { endRed(red, from); return 0; }
        // It goes off where it meets the ground and stops there (owner, 2026-11-19: no second blast far off at the end of its range).
        var ground = red.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, red.shooter));
        if (ground != null && ground.getType() == HitResult.Type.BLOCK) { to = ground.getLocation(); last = true; }
        Blue hit = null;
        double first = 2;
        for (Blue b : blues(red.level)) {
            if (red.refused.contains(b)) continue;
            // A ready Blue pulls in a Red that misses it by up to two blocks (owner, 2026-11-20: Blue is a pull, so it reads right).
            double reach = BlueRedRules.BLUE_RADIUS + 1 + (BlueRedRules.meet(b.state) == BlueRedRules.RedMeetsBlue.PURPLE ? Math.max(0, cfg.purpleAssist) : 0);
            double t = BlueRedRules.segmentSphere(from, to, b.pos, reach);
            if (t >= 0 && t < first) { first = t; hit = b; }
        }
        if (hit != null) {
            // The full Purple (cutscene) needs a ready Blue and a fully charged Red (owner, 2026-11-20); anything less makes the small one.
            // Both are server settings; with the small one off, Red passes the Blue by.
            boolean full = BlueRedRules.meet(hit.state) == BlueRedRules.RedMeetsBlue.PURPLE && (red.power >= 1 - 1e-6 || !cfg.purpleNeedsFullRed);
            if ((full || cfg.smallPurple) && !fusionAllowed(red, hit, full)) red.refused.add(hit);
            else if (full || cfg.smallPurple) {
                REDS.remove(red);
                if (full) startPurple(red.level, hit, red.shooter);
                else smallPurple(red.level, hit, red.shooter);
                return 0;
            }
        }
        float damage = (float) (cfg.redDamage * cfg.damageMultiplier * red.power);
        for (Entity e : finder.find(red.level, new AABB(from, to).inflate(BlueRedRules.RED_HIT_RADIUS + 1))) {
            LivingEntity resolved = SpellDamage.resolveLivingTarget(e);
            if (resolved == null || SpellDamage.isCaster(resolved, red.shooter) || resolved.isSpectator() || !SpellDamage.affects(resolved, red.shooter)) continue;
            Vec3 middle = e.position().add(0, e.getBbHeight() / 2, 0);
            if (BlueRedRules.distanceToSegment(middle, from, to) <= BlueRedRules.RED_HIT_RADIUS + e.getBbWidth() / 2 && red.struck.add(resolved.getUUID())) {
                hurter.hurt(resolved, red.shooter, damage);
                // Owner, 2026-11-18: the target is visibly blown away along the shot. Owner, 2026-11-20: after a hit-stop: it hangs where it was
                // struck for a few ticks, then flies.
                if (!KiServer.unmoved(resolved, red.shooter)) {
                resolved.setDeltaMovement(Vec3.ZERO);
                resolved.hurtMarked = true;
                HIT_STOPS.add(new HitStop(resolved, resolved.position(), red.dir.scale(1.8).add(0, 0.45, 0), BlueRedRules.HIT_STOP_TICKS));
                }
                // The blast shows where it struck, in the same tick as the knockback.
                send(red.level, middle, event(BlueRedPayload.RED_HIT, red.shooter, middle, red.dir));
            }
        }
        int used = 0;
        double length = from.distanceTo(to);
        for (double step = 0; step <= length && used < budget; step += 1)
            used += BlueEater.carve(red.level, from.add(red.dir.scale(step)), cfg.redTunnelRadius, budget - used, deadline, Integer.MAX_VALUE, null, cfg.terrain(cfg.redTerrainDamage));
        if (last) { used += explode(red, to, budget - used, deadline); endRed(red, to); }
        return used;
    }

    /** Asks the owner of the Blue, but only where a Purple really comes of it: inside Event Horizon that takes the caster's own Blue. */
    private static boolean fusionAllowed(Red red, Blue blue, boolean full) {
        if (!full) return SpellCasts.allow(blue.owner, SpellMove.SMALL_PURPLE, 0, smallPower(blue), false);
        if (red.level.dimension() == net.godwand.neoforge.voidsky.HorizonRoom.KEY
                && (blue.owner != red.shooter || !net.godwand.neoforge.voidsky.VoidDomain.canReleaseNuke(red.shooter, blue.pos))) return true;
        return SpellCasts.allow(blue.owner, SpellMove.HOLLOW_NUKE);
    }

    private static int explode(Red red, Vec3 at, int budget, long deadline) {
        var cfg = GodWandConfig.SERVER;
        double radius = Math.max(cfg.redCraterRadius, 2);
        for (Entity e : finder.find(red.level, new AABB(at, at).inflate(radius))) {
            if (SpellDamage.isCaster(e, red.shooter) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, red.shooter)) continue;
            Vec3 out = e.position().subtract(at);
            if (out.length() > radius) continue;
            if (e instanceof LivingEntity) hurter.hurt(e, red.shooter, (float) (cfg.redDamage * cfg.damageMultiplier * red.power));
            if (KiServer.unmoved(e, red.shooter)) continue;
            e.setDeltaMovement(e.getDeltaMovement().add(out.normalize().scale(1.0)).add(red.dir.scale(1.4)).add(0, 0.5, 0));
            e.hurtMarked = true;
        }
        int crater = cfg.redCraterRadius <= 0 ? 0 : Math.max(2, (int) Math.round(cfg.redCraterRadius * (.5 + .5 * red.power)));
        return BlueEater.carve(red.level, at, crater, budget, deadline, Integer.MAX_VALUE, null, cfg.terrain(cfg.redTerrainDamage));
    }

    private static void endRed(Red red, Vec3 at) {
        REDS.remove(red);
        var payload = event(BlueRedPayload.RED_END, red.shooter, at, red.dir);
        send(red.level, at, payload);
        if (red.shooter.level() != red.level || red.shooter.position().distanceToSqr(at) > 250.0 * 250.0) {
            sendToOwnerIfOnline(red.shooter, payload);
        }
    }

    /** Red through an unready Blue: Blue bursts outward and is gone; Red flies on. */
    /** A small Purple (Red met an unready Blue, owner 2026-11-20): it bursts where the Blue was, no cutscene. */
    private static final class SmallPurple {
        final ServerLevel level; final Vec3 at; final ServerPlayer owner, shooter; final double power; int age;
        SmallPurple(ServerLevel level, Vec3 at, ServerPlayer owner, ServerPlayer shooter, double power) {
            this.level = level; this.at = at; this.owner = owner; this.shooter = shooter; this.power = power;
        }
    }
    private static final List<SmallPurple> SMALLS = new ArrayList<>();

    /** Red met an unready Blue: a small Purple, scaled by how far the Blue had charged; a short cooldown for both. */
    static void smallPurple(ServerLevel level, Blue blue, ServerPlayer shooter) {
        var cfg = GodWandConfig.SERVER;
        double power = smallPower(blue);
        // "Imaginary Mass" (owner, 2026-11-20): the first small Purple, which has no cutscene to interrupt.
        GodWandAdvancements.award(blue.owner, "purple");
        GodWandAdvancements.award(shooter, "purple");
        BLUES.remove(blue);
        BlueEater.retireAll(blue.eaten);
        SMALLS.add(new SmallPurple(level, blue.pos, blue.owner, shooter, power));
        send(level, blue.pos, new BlueRedPayload(BlueRedPayload.PURPLE_SMALL, blue.owner.getId(), shooter.getId(), 0, blue.pos.x, blue.pos.y, blue.pos.z, 0, 0, 0, (int) Math.round(power * 100)));
        lockBoth(blue.owner, shooter, SpellMove.SMALL_PURPLE, GodWandConfig.cooldownTicks(cfg.purpleCooldownTicks) / 4);
    }

    private static double smallPower(Blue blue) {
        var cfg = GodWandConfig.SERVER;
        return BlueRedRules.smallPower(blue.credited, cfg.blueReadyDamage, blue.kills, cfg.blueReadyKills);
    }

    /** Blue and Red both cool down, for each of the one or two players a Purple belongs to. */
    private static void lockBoth(ServerPlayer owner, ServerPlayer shooter, SpellMove move, int configured) {
        for (ServerPlayer p : SpellDamage.isCaster(owner, shooter) ? List.of(shooter) : List.of(owner, shooter)) {
            int lock = SpellCasts.cooldown(p, move, configured);
            SkillCooldowns.start(p, GodWandItem.MODE_BLUE_RED, lock);
            SkillCooldowns.start(p, SkillCooldownState.RED_SLOT, lock);
        }
    }

    /** Crater radius of a small Purple. */
    static int smallRadius(double power) { return Math.max(4, (int) Math.round(GodWandConfig.SERVER.purpleRadius * .34 * power * Math.max(0, GodWandConfig.SERVER.smallPurpleStrength))); }

    private static int tickSmall(SmallPurple s, int budget, long deadline) {
        if (++s.age >= BlueRedRules.SMALL_END) { SMALLS.remove(s); return 0; }
        if (s.age != BlueRedRules.SMALL_DETONATE) return 0;
        var cfg = GodWandConfig.SERVER;
        int crater = smallRadius(s.power);
        double reach = crater * 1.5;
        for (Entity e : finder.find(s.level, new AABB(s.at, s.at).inflate(reach))) {
            if (SpellDamage.isCaster(e, s.owner) || SpellDamage.isCaster(e, s.shooter) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, s.shooter)) continue;
            Vec3 out = e.position().subtract(s.at);
            if (out.length() > reach) continue;
            if (e instanceof LivingEntity) hurter.hurt(e, s.shooter, (float) (cfg.purpleDamage * cfg.damageMultiplier * s.power * .25 * Math.max(0, cfg.smallPurpleStrength)));
            if (KiServer.unmoved(e, s.shooter)) continue;
            if (out.lengthSqr() > 1e-6) { e.setDeltaMovement(e.getDeltaMovement().add(out.normalize().scale(2 * s.power + .5)).add(0, .6, 0)); e.hurtMarked = true; }
        }
        return BlueEater.carve(s.level, s.at, crater, Math.max(budget, 20_000), Math.max(deadline, System.nanoTime() + 10_000_000L), Integer.MAX_VALUE, null, cfg.terrain(cfg.purpleTerrainDamage));
    }

    /** The Purple shot (owner, 2026-11-20): gathering in front of its caster until let go, then flying. */
    private static final class Shot {
        final ServerPlayer owner; final ServerLevel level; int age; boolean fired, blueUsed; Vec3 pos, dir; double flown, power = 1.0;
        final java.util.Set<java.util.UUID> struck = new java.util.HashSet<>();
        Shot(ServerPlayer owner, ServerLevel level) { this.owner = owner; this.level = level; }
    }
    private static final List<Shot> SHOTS = new ArrayList<>();

    static Shot shotOf(ServerPlayer player) {
        for (Shot s : SHOTS) if (!s.fired && s.owner == player) return s;
        return null;
    }

    /** Both buttons held: the player's Blue and unfired Red go quietly and the shot starts gathering. */
    static boolean startShot(ServerPlayer player) {
        if (shotOf(player) != null || !player.isAlive() || player.isSpectator() || !holdsBlueRed(player)) return false;
        ServerLevel level = player.serverLevel();
        if (!GodWandConfig.SERVER.isDimensionAllowed(level.dimension().location().toString())) return false;
        if (!SkillCooldowns.ready(player, GodWandItem.MODE_BLUE_RED) || !SkillCooldowns.ready(player, SkillCooldownState.RED_SLOT)) return false;
        Blue own = blueOf(player);
        if (own != null) { BLUES.remove(own); BlueEater.retireAll(own.eaten); }
        REDS.removeIf(r -> r.shooter == player && !r.fired);
        Shot shot = new Shot(player, level);
        // A Blue already at work past the input grace was really cast: calling the shot off must not hand it back for free.
        shot.blueUsed = own != null && own.age > BlueRedRules.INPUT_GRACE;
        SHOTS.add(shot);
        send(level, player.getEyePosition(), event(BlueRedPayload.SHOT_START, player, player.getEyePosition(), Vec3.ZERO));
        return true;
    }

    /** Let go: fired once past SHOT_MERGE (scaled by hold time up to full at SHOT_FORM); before SHOT_MERGE it is called off cleanly. */
    static void releaseShot(ServerPlayer player) {
        Shot s = shotOf(player);
        if (s == null) return;
        Vec3 eye = player.getEyePosition();
        double power = BlueRedRules.shotPower(s.age);
        if (power <= 0) { endShot(s, eye, true); return; }
        if (!SpellCasts.allow(player, SpellMove.HOLLOW_PURPLE, 0, power, false)) {
            s.blueUsed = false; // a denied cast costs no cooldown, not even its Blue's
            endShot(s, eye, true);
            return;
        }
        s.power = power;
        s.fired = true;
        SkillAccess.cast(player, GodWandItem.MODE_BLUE_RED);
        s.dir = player.getLookAngle().normalize();
        s.pos = eye.add(s.dir.scale(BlueRedRules.SHOT_AHEAD));
        GodWandAdvancements.award(player, "purple");
        int powerPct = Math.max(1, (int) Math.round(power * 100.0));
        send(s.level, s.pos, new BlueRedPayload(BlueRedPayload.SHOT_FIRE, player.getId(), -1, 0, s.pos.x, s.pos.y, s.pos.z, s.dir.x, s.dir.y, s.dir.z, powerPct));
        int configured = GodWandConfig.cooldownTicks(GodWandConfig.SERVER.purpleCooldownTicks) / 4;
        int fullLock = SpellCasts.cooldown(player, SpellMove.HOLLOW_PURPLE, configured);
        // The ten ticks belong to the animation: only a server that configured no cooldown goes without them.
        int lock = configured <= 0 && fullLock <= 0 ? 0 : Math.max(10, (int) Math.round(fullLock * (0.45 + 0.55 * power)));
        SkillCooldowns.start(player, GodWandItem.MODE_BLUE_RED, lock);
        SkillCooldowns.start(player, SkillCooldownState.RED_SLOT, lock);
    }

    private static void endShot(Shot s, Vec3 at, boolean calledOff) {
        SHOTS.remove(s);
        if (!s.fired && s.blueUsed) SkillCooldowns.start(s.owner, GodWandItem.MODE_BLUE_RED, blueCooldown(s.owner));
        var payload = new BlueRedPayload(BlueRedPayload.SHOT_END, s.owner.getId(), -1, 0, at.x, at.y, at.z, 0, 0, 0, calledOff ? 1 : 0);
        send(s.level, at, payload);
        if (calledOff || s.owner.level() != s.level || s.owner.position().distanceToSqr(at) > 250.0 * 250.0) {
            sendToOwnerIfOnline(s.owner, payload);
        }
    }

    /** One tick of the shot: gathering (called off if its caster can no longer hold it), or flying: it erases a tunnel and hurts and throws
     *  what it passes, each once, until its range or unloaded ground. */
    private static int tickShot(Shot s, int budget, long deadline) {
        var cfg = GodWandConfig.SERVER;
        if (!s.fired) {
            s.age++;
            if (!s.owner.isAlive() || s.owner.hasDisconnected() || s.owner.serverLevel() != s.level || !holdsBlueRed(s.owner)) {
                if (s.age >= BlueRedRules.SHOT_MERGE) s.blueUsed = true;
                endShot(s, s.owner.getEyePosition(), true);
            }
            return 0;
        }
        double radius = BlueRedRules.shotRadius(s.power), maxRange = BlueRedRules.shotRange(s.power);
        int carveR = BlueRedRules.shotCarveRadius(s.power);
        Vec3 from = s.pos, to = from.add(s.dir.scale(BlueRedRules.SHOT_SPEED));
        if (s.level.getChunkSource().getChunkNow(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4) == null) { endShot(s, from, false); return 0; }
        float damage = (float) (cfg.purpleDamage * cfg.damageMultiplier * BlueRedRules.shotDamageScale(s.power) * Math.max(0, cfg.smallPurpleStrength));
        double reach = radius + 1.4;
        for (Entity e : finder.find(s.level, new AABB(from, to).inflate(reach + 1))) {
            LivingEntity resolved = SpellDamage.resolveLivingTarget(e);
            Entity victim = resolved != null ? resolved : e;
            if (SpellDamage.isCaster(victim, s.owner) || victim.isSpectator() || e instanceof Display || !SpellDamage.affects(victim, s.owner)) continue;
            Vec3 middle = e.position().add(0, e.getBbHeight() / 2, 0);
            if (BlueRedRules.distanceToSegment(middle, from, to) > reach + e.getBbWidth() / 2 || !s.struck.add(victim.getUUID())) continue;
            if (victim instanceof LivingEntity || victim instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal) hurter.hurt(victim, s.owner, damage);
            if (KiServer.unmoved(victim, s.owner)) continue;
            victim.setDeltaMovement(victim.getDeltaMovement().add(s.dir.scale(2.2 + 1.4 * s.power)).add(0, .55, 0));
            victim.hurtMarked = true;
        }
        int used = 0;
        int shotBudget = Math.min(5500, Math.max(budget, 4500));
        long shotDeadline = Math.min(deadline + 4_000_000L, System.nanoTime() + 10_000_000L);
        if (cfg.terrain(cfg.purpleTerrainDamage)) {
            for (double step = 0; step <= BlueRedRules.SHOT_SPEED && used < shotBudget && System.nanoTime() < shotDeadline; step += .9)
                used += BlueEater.carve(s.level, from.add(s.dir.scale(step)), carveR, shotBudget - used, shotDeadline,
                        Integer.MAX_VALUE, null, true);
        }
        s.pos = to;
        s.flown += BlueRedRules.SHOT_SPEED;
        if (s.flown >= maxRange) {
            double endReach = radius * 2.2;
            for (Entity e : finder.find(s.level, new AABB(to, to).inflate(endReach + 1))) {
                if (SpellDamage.isCaster(e, s.owner) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, s.owner)) continue;
                if (!s.struck.add(e.getUUID())) continue;
                if (e instanceof LivingEntity || e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal) hurter.hurt(e, s.owner, damage * 0.65f);
                Vec3 out = e.position().subtract(to);
                Vec3 dirOut = out.lengthSqr() > 1e-4 ? out.normalize() : s.dir;
                if (KiServer.unmoved(e, s.owner)) continue;
                e.setDeltaMovement(e.getDeltaMovement().add(dirOut.scale(1.6 * s.power)).add(0, .6, 0));
                e.hurtMarked = true;
            }
            if (cfg.terrain(cfg.purpleTerrainDamage) && used < shotBudget && System.nanoTime() < shotDeadline) {
                used += BlueEater.carve(s.level, to, carveR + 1, shotBudget - used, shotDeadline,
                        Integer.MAX_VALUE, null, true);
            }
            endShot(s, to, false);
        }
        return used;
    }

    /** Red met a ready Blue: Purple at the Blue. Both players watch it and both lose the whole skill for purpleCooldownTicks. */
    static void startPurple(ServerLevel level, Blue blue, ServerPlayer shooter) {
        // No toast here (owner, 2026-11-20: not in the middle of the cutscene); the full Purple's own is "purple_kill", after the blast.
        BLUES.remove(blue);
        BlueEater.retireAll(blue.eaten);
        if(level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY){
            if(blue.owner!=shooter)return;
            Vec3 home=net.godwand.neoforge.voidsky.VoidDomain.releaseNuke(shooter,blue.pos);
            if(home==null)return;
            // Let the respawn and chunk packets precede the cinematic.
            returns.add(new NukeReturn(shooter,shooter.serverLevel(),home,level.getServer().getTickCount()+12));
            return;
        }
        playNuke(level,blue,shooter);
    }

    private record NukeReturn(ServerPlayer caster,ServerLevel home,Vec3 point,int due){}
    private static final java.util.List<NukeReturn> returns=new java.util.ArrayList<>();
    private static void playNuke(ServerLevel level,Blue blue,ServerPlayer shooter){
        Vec3 sky = blue.pos.add(0, BlueRedRules.PURPLE_LIFT, 0);
        if (blue.owner.isFallFlying()) blue.owner.stopFallFlying();
        if (shooter != blue.owner && shooter.isFallFlying()) shooter.stopFallFlying();
        PURPLES.add(new Purple(level, sky, blue.owner, shooter));
        BlueEater.prepare(GodWandConfig.SERVER.purpleRadius);
        send(level, sky, new BlueRedPayload(BlueRedPayload.PURPLE, blue.owner.getId(), shooter.getId(), 0, sky.x, sky.y, sky.z, 0, 0, 0, 0));
        int lock = GodWandConfig.SERVER.purpleCooldownTicks == 0 ? 0 : GodWandConfig.cooldownTicks(GodWandConfig.SERVER.purpleCooldownTicks);
        lockBoth(blue.owner, shooter, SpellMove.HOLLOW_NUKE, lock);
    }

    public static List<Purple> purples(ServerLevel level) {
        List<Purple> out = new ArrayList<>();
        for (Purple p : PURPLES) if (p.level == level) out.add(p);
        return out;
    }

    private static boolean inCinematic(ServerPlayer player) {
        for (Purple p : PURPLES) if (p.age < BlueRedRules.PURPLE_CINEMATIC && p.participant(player)) return true;
        return false;
    }
    /** Purple's two players cannot be hurt or move while their cutscene plays (unless they skipped the cutscene early). */
    public static boolean invulnerable(ServerPlayer player) { return inCinematic(player); }
    public static boolean movementLocked(ServerPlayer player) { if(returns.stream().anyMatch(r->r.caster()==player))return true;
        if (player == null) return false;
        for (Purple p : PURPLES) {
            if (p.age < BlueRedRules.PURPLE_CINEMATIC && p.participant(player) && !p.released.contains(player.getUUID())) {
                return true;
            }
        }
        return false;
    }

    /** Unlocks movement & Block Wings for a participant who skipped Purple's cutscene early; the blast continues in the world. */
    public static boolean releaseCutscene(ServerPlayer player) {
        if (player == null) return false;
        boolean unlocked = false;
        for (Purple p : PURPLES) {
            if (p.age < BlueRedRules.PURPLE_CINEMATIC && p.participant(player) && p.released.add(player.getUUID())) {
                unlocked = true;
            }
        }
        if (unlocked) player.fallDistance = 0;
        return unlocked;
    }

    private static int tickPurple(Purple p, int budget, long deadline) {
        var cfg = GodWandConfig.SERVER;
        p.age++;
        if (p.age < BlueRedRules.PURPLE_CINEMATIC) {
            if (!p.released.contains(p.owner.getUUID()) && p.owner.isFallFlying()) p.owner.stopFallFlying();
            if (p.shooter != p.owner && !p.released.contains(p.shooter.getUUID()) && p.shooter.isFallFlying()) p.shooter.stopFallFlying();
        }
        if (p.age == BlueRedRules.PURPLE_DETONATE) detonate(p);
        int used = 0;
        for (int k = 0; k < BlueRedRules.PURPLE_STRIKES; k++) if (p.age == BlueRedRules.strikeTick(k) && p.level.getChunkSource() != null) {
            double[] o = BlueRedRules.strikeOffset(k);
            int x = (int) Math.floor(p.center.x + o[0]), z = (int) Math.floor(p.center.z + o[1]);
            int y = p.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
            used += BlueEater.carve(p.level, new Vec3(x + .5, y - 1, z + .5), 4, budget, deadline, Integer.MAX_VALUE, null, cfg.terrain(cfg.purpleTerrainDamage));
        }
        // The ground round it charges and chunks of it tear loose and float, crackling, until the burst takes them (owner, 2026-11-19).
        if (p.age > BlueRedRules.PURPLE_MERGE && p.age < BlueRedRules.PURPLE_DETONATE && p.age % 2 == 0 && cfg.terrain(cfg.purpleTerrainDamage) && p.level.getChunkSource() != null)
            for (int i = 0; i < 3 && p.lifted.size() < BlueRedRules.LIFT_MAX && cfg.terrain(cfg.purpleTerrainDamage); i++) {
                double[] o = BlueRedRules.strikeOffset(100 + p.age * 3 + i);
                int x = (int) Math.floor(p.center.x + o[0]), z = (int) Math.floor(p.center.z + o[1]);
                int y = p.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                var chunk = BlueEater.lift(p.level, new net.minecraft.core.BlockPos(x, y, z));
                if (chunk != null) p.lifted.add(chunk);
            }
        BlueEater.hover(p.lifted);
        if (p.age >= BlueRedRules.PURPLE_DETONATE && !p.lifted.isEmpty()) { p.lifted.forEach(BlueEater::retire); p.lifted.clear(); }
        budget -= used;
        if (p.age > BlueRedRules.PURPLE_TERRAIN_END) { PURPLES.remove(p); return used; }
        if (p.age < BlueRedRules.PURPLE_DETONATE || cfg.purpleRadius <= 0) return used;
        // Owner, 2026-11-19: the crater must be dug while the blast is still going, not long after it. For the blast's first 40 ticks Purple
        // gets a much larger share of the tick (its own 30 ms and a bigger cap); the shared 8 ms after that.
        // Owner, 2026-11-19: the ground breaks from the impact frames on. Owner, 2026-11-20: without the 300 ms hitch: the blast's first twenty
        // ticks get 35 ms each (under a tick's 50), the cells go from the centre outward so the crater spreads out in about a second, the
        // next twenty finish it at 30 ms, then the shared allowance.
        boolean frames = p.age < BlueRedRules.PURPLE_DETONATE + 20, rush = p.age < BlueRedRules.PURPLE_DETONATE + 40;
        long until = frames ? System.nanoTime() + 35_000_000L : rush ? Math.max(deadline, System.nanoTime() + 30_000_000L) : deadline;
        int allowance = frames ? 1_000_000 : rush ? Math.max(budget, 120_000) : budget;
        int[][] cells = BlueEater.sphere(cfg.purpleRadius);
        if (p.cursor < cells.length) {
            int before = p.cursor;
            p.cursor = BlueEater.carveFrom(p.level, p.center, cells, p.cursor, allowance, until, cfg.terrain(cfg.purpleTerrainDamage), frames ? 40000 : rush ? 9000 : BlueEater.PURPLE_CLEAR_PER_TICK);
            if (!cfg.terrain(cfg.purpleTerrainDamage)) p.cursor = cells.length;
            if (p.cursor >= cells.length) p.dugAt = p.age;
            return Math.min(budget, p.cursor - before) + used;
        }
        // Once the crater is dug, the land round it is left stained violet.
        if (p.stain == Integer.MAX_VALUE || p.level.getChunkSource() == null) return used;
        int before = p.stain;
        p.stain = BlueEater.stainFrom(p.level, p.center, cfg.purpleRadius, p.stain, allowance, until, cfg.terrain(cfg.purpleTerrainDamage), rush ? 4000 : BlueEater.STAIN_PER_TICK);
        if (p.stain == Integer.MAX_VALUE) p.stainedAt = p.age;
        return Math.min(budget, p.stain == Integer.MAX_VALUE ? 0 : p.stain - before) + used;
    }

    private static void detonate(Purple p) {
        var cfg = GodWandConfig.SERVER;
        // Owner, 2026-11-18: the blast reaches half again further than the crater it digs.
        double radius = Math.max(cfg.purpleRadius, 2) * 1.5;
        for (Entity e : finder.find(p.level, new AABB(p.center, p.center).inflate(radius))) {
            if (p.participant(e) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, p.shooter)) continue;
            Vec3 out = e.position().subtract(p.center);
            if (out.length() > radius) continue;
            if (e instanceof LivingEntity living) {
                hurter.hurt(e, p.shooter, cfg.purpleDamage * cfg.damageMultiplier);
                if (!living.isAlive() || living.isDeadOrDying()) { GodWandAdvancements.award(p.owner, "purple_kill"); GodWandAdvancements.award(p.shooter, "purple_kill"); }
            }
            if (KiServer.unmoved(e, p.shooter)) continue;
            if (out.lengthSqr() > 1e-6) { e.setDeltaMovement(e.getDeltaMovement().add(out.normalize().scale(2.5)).add(0, 0.8, 0)); e.hurtMarked = true; }
        }
    }

    /** Left click started or stopped on the client. */
    public static void cancelDomainHolds(ServerPlayer player) {
        cancelRed(player);
        Shot pending = shotOf(player);
        if (pending != null && !pending.fired) endShot(pending, player.getEyePosition(), true);
        Blue blue = blueOf(player);
        if (blue != null && blue.held()) remove(blue);
    }

    public static void input(ServerPlayer player, boolean held) {
        // The same left-click message drives Ice Domain's dragon dive when the wand is on it.
        if (held && player != null && player.getMainHandItem().getItem() instanceof GodWandItem
                && GodWandItem.getSkillMode(player.getMainHandItem()) == GodWandItem.MODE_ICE_DOMAIN) {
            IceDomainManager.onLeftClick(player);
            return;
        }
        if (!SkillAccess.request(player, GodWandItem.MODE_BLUE_RED)) return;
        Blue existing = blueOf(player);
        if (!held) {
            if (shotOf(player) != null) { releaseShot(player); return; }
            if (existing != null && existing.held()) release(existing);
            return;
        }
        // Left click while Red gathers: both buttons, the Purple shot (owner, 2026-11-20). A Red already fired is no longer held, so firing
        // Red and calling Blue at once still makes the small Purple (owner's combo).
        if (chargingRedOf(player) != null) { startShot(player); return; }
        // One Blue each; an anchored one waiting for Red is never replaced by a stray click.
        if (existing != null || !player.isAlive() || player.isSpectator() || !holdsBlueRed(player)) return;
        ServerLevel level = player.serverLevel();
        if (!GodWandConfig.SERVER.isDimensionAllowed(level.dimension().location().toString())) return;
        if (!SkillCooldowns.ready(player, GodWandItem.MODE_BLUE_RED)) return;
        Blue blue = new Blue(player, level, aim(player));
        BLUES.add(blue);
        broadcast(blue);
    }

    private static void release(Blue blue) {
        BlueState next = BlueRedRules.onRelease(blue.state);
        if (next == null) { remove(blue); return; }
        blue.state = next;
        blue.anchoredAge = 0;
        // Let go, it is thrown on a little along the look on top of the speed it had.
        Vec3 look = blue.owner.isAlive() ? blue.owner.getViewVector(1) : null;
        if (look != null) blue.vel = blue.vel.add(look.scale(BlueRedRules.BLUE_THROW));
        broadcast(blue);
    }

    /** Blue is gone: tell clients and start the Blue cooldown for its owner. */
    static void remove(Blue blue) { remove(blue, true); }

    private static int blueCooldown(ServerPlayer player) {
        return SpellCasts.cooldown(player, SpellMove.BLUE, GodWandConfig.skillCooldownTicks(GodWandItem.MODE_BLUE_RED, 1));
    }

    private static void remove(Blue blue, boolean cooldown) {
        BLUES.remove(blue);
        BlueEater.retireAll(blue.eaten);
        var payload = new BlueRedPayload(BlueRedPayload.BLUE_GONE, blue.owner.getId(), -1, 0, blue.pos.x, blue.pos.y, blue.pos.z, 0, 0, 0, 0);
        send(blue.level, blue.pos, payload);
        sendToOwnerIfOnline(blue.owner, payload);
        if (cooldown && !blue.owner.hasDisconnected())
            SkillCooldowns.start(blue.owner, GodWandItem.MODE_BLUE_RED, blueCooldown(blue.owner));
    }

    public static void tick(ServerLevel level) {
        for(var pending:java.util.List.copyOf(returns)){
            if(level.getServer().getTickCount()<pending.due())continue;
            var caster=pending.caster();
            if(caster.hasDisconnected()||!caster.isAlive()||caster.serverLevel()!=pending.home()){
                returns.remove(pending);continue;
            }
            if(level==pending.home()&&returns.remove(pending))
                playNuke(level,new Blue(caster,level,pending.point()),caster);
        }
        GodWandAdvancements.tick(level.getServer());
        net.godwand.item.WandSkillLock.stampHeld(level);
        var cfg = GodWandConfig.SERVER;
        // Shared terrain allowance for every Blue in this level this tick, like Fuga and Atomic.
        int budget = 32768;
        long deadline = System.nanoTime() + 8_000_000L;
        for (Blue blue : blues(level)) {
            blue.age++;
            if (blue.held()) {
                if (!blue.owner.isAlive() || !holdsBlueRed(blue.owner)) { release(blue); if (!BLUES.contains(blue)) continue; }
                else { Vec3[] next = BlueRedRules.follow(blue.pos, blue.vel, aim(blue.owner)); blue.pos = next[0]; blue.vel = next[1]; }
            } else {
                blue.anchoredAge++;
                // Thrown (owner, 2026-11-20): it drifts on with its momentum, slowing, then hangs where it stopped.
                if (blue.vel.lengthSqr() > 1e-4) { blue.pos = blue.pos.add(blue.vel); blue.vel = blue.vel.scale(BlueRedRules.BLUE_DRIFT); }
                else blue.vel = Vec3.ZERO;
            }
            if (level.dimension() == net.godwand.neoforge.voidsky.HorizonRoom.KEY) {
                blue.pos = net.godwand.neoforge.voidsky.HorizonBlue.position(blue.pos);
                blue.vel = net.godwand.neoforge.voidsky.HorizonBlue.velocity(blue.pos, blue.vel);
            }
            BlueState before = blue.state;
            blue.state = BlueRedRules.atChargeLimit(blue.state, blue.age, cfg.blueChargeTicks);
            if (BlueRedRules.expired(blue.state, blue.age, blue.anchoredAge, cfg.blueChargeTicks, cfg.blueAnchorTicks)) { remove(blue); continue; }
            // Nothing pulled, eaten or awarded inside the input grace: both buttons together go straight into the Purple shot.
            if (blue.age == BlueRedRules.INPUT_GRACE) {
                if (!SpellCasts.allow(blue.owner, SpellMove.BLUE)) { remove(blue, false); continue; }
                GodWandAdvancements.award(blue.owner, "blue");
                SkillAccess.cast(blue.owner, GodWandItem.MODE_BLUE_RED);
            }
            if (blue.age >= BlueRedRules.INPUT_GRACE) {
                pullAndHurt(blue, blue.age % BlueRedRules.CORE_PERIOD == 0);
                budget -= BlueEater.eat(level, blue.pos, cfg.blueEatRadius, budget, deadline, blue.eaten);
            }
            BlueEater.animate(blue.eaten, blue.pos);
            // Owner, 2026-11-19: ready at the damage threshold, or after killing enough mobs, however weak (three chickens count).
            if (blue.state == BlueState.CHARGING && (blue.credited >= cfg.blueReadyDamage || blue.kills >= cfg.blueReadyKills)) blue.state = BlueState.READY;
            // Every tick while it moves, so the inertia and the smears behind it read smoothly; every other tick once it is still.
            if (blue.state != before || blue.age % 2 == 0 || blue.vel.lengthSqr() > 1e-4) broadcast(blue);
        }
        HIT_STOPS.removeIf(h -> {
            if (h.entity().level() != level) return false;
            if (!h.entity().isAlive()) return true;
            if (--h.left()[0] > 0) { h.entity().setDeltaMovement(Vec3.ZERO); h.entity().teleportTo(h.at().x, h.at().y, h.at().z); h.entity().hurtMarked = true; return false; }
            h.entity().setDeltaMovement(h.entity().getDeltaMovement().add(h.knock()));
            h.entity().hurtMarked = true;
            return true;
        });
        for (Red red : new ArrayList<>(REDS))
            if (red.fired && red.level == level && REDS.contains(red)) budget -= fly(red, budget, deadline);
        for (Purple p : purples(level)) budget -= tickPurple(p, budget, deadline);
        for (SmallPurple s : new ArrayList<>(SMALLS)) if (s.level == level) budget -= tickSmall(s, budget, deadline);
        for (Shot s : new ArrayList<>(SHOTS)) if (s.level == level) budget -= tickShot(s, budget, deadline);
        for (Red red : new ArrayList<>(REDS)) {
            if (!red.fired && red.level == level && (!red.shooter.isAlive() || red.shooter.hasDisconnected()
                    || red.shooter.level() != level || !holdsBlueRed(red.shooter))) {
                REDS.remove(red);
                var payload = event(BlueRedPayload.RED_CANCEL, red.shooter, red.shooter.getEyePosition(), Vec3.ZERO);
                send(red.level, red.shooter.getEyePosition(), payload);
                sendToOwnerIfOnline(red.shooter, payload);
            }
        }
    }

    private static void pullAndHurt(Blue blue, boolean strike) {
        double radius = GodWandConfig.SERVER.bluePullRadius;
        float damage = GodWandConfig.SERVER.blueCoreDamage * GodWandConfig.SERVER.damageMultiplier;
        for (Entity e : finder.find(blue.level, new AABB(blue.pos, blue.pos).inflate(radius))) {
            if (SpellDamage.isCaster(e, blue.owner) || e.isSpectator() || e instanceof Display || !SpellDamage.affects(e, blue.owner)) continue;
            Vec3 middle = e.position().add(0, e.getBbHeight() / 2, 0), toward = blue.pos.subtract(middle);
            double distance = toward.length();
            if (distance > radius) continue;
            if (distance > 0.3 && !KiServer.unmoved(e, blue.owner)) {
                double strength = 0.12 + 0.38 * (1 - distance / radius);
                // Drawn in on a spiral (owner, 2026-11-20): a sideways swirl round Blue's vertical axis on top of the pull.
                Vec3 flat = new Vec3(toward.x, 0, toward.z), swirl = flat.lengthSqr() < 1e-6 ? Vec3.ZERO : new Vec3(-flat.z, 0, flat.x).normalize().scale(strength * .85);
                e.setDeltaMovement(e.getDeltaMovement().scale(0.75).add(toward.scale(strength / distance)).add(swirl));
                e.hurtMarked = true;
            }
            if (strike && damage > 0 && e instanceof LivingEntity living && distance <= BlueRedRules.CORE_RADIUS + e.getBbWidth() / 2) {
                float healthBefore = living.getHealth();
                if (hurter.hurt(e, blue.owner, damage)) {
                    blue.credited += BlueRedRules.credit(healthBefore, living.getHealth());
                    if (healthBefore > 0 && !living.isAlive()) blue.kills++;
                }
            }
        }
    }

    private static void broadcast(Blue blue) {
        send(blue.level, blue.pos, new BlueRedPayload(BlueRedPayload.BLUE, blue.owner.getId(), -1, blue.age,
                blue.pos.x, blue.pos.y, blue.pos.z, 0, 0, 0, blue.state.ordinal()));
    }

    static void send(ServerLevel level, Vec3 pos, BlueRedPayload payload) { sender.send(level, pos, payload); }

    /** Owner disconnected, died or changed dimension: their Blue goes with them. */
    public static void onLeave(ServerPlayer player) {
        REDS.removeIf(r -> SpellDamage.isCaster(r.shooter, player));
        SHOTS.removeIf(s -> !s.fired && SpellDamage.isCaster(s.owner, player));
        Blue blue = blueOf(player);
        if (blue == null) return;
        BLUES.remove(blue);
        BlueEater.retireAll(blue.eaten);
        send(blue.level, blue.pos, new BlueRedPayload(BlueRedPayload.BLUE_GONE, blue.owner.getId(), -1, 0, blue.pos.x, blue.pos.y, blue.pos.z, 0, 0, 0, 0));
    }

    public static void clearAll() { returns.clear();
        for (Blue blue : BLUES) BlueEater.retireAll(blue.eaten);
        BLUES.clear();
        REDS.clear();
        HIT_STOPS.clear();
        SMALLS.clear();
        SHOTS.clear();
        PURPLES.clear();
    }
}
