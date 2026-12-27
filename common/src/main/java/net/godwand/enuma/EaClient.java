package net.godwand.enuma;

import net.godwand.client.SkillCooldownClient;

import net.godwand.item.GodWandItem;
import net.godwand.network.EaFramePayload;
import net.godwand.network.EaInputPayload;
import net.godwand.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Local controls and remote casts share no camera state. Snapshots also work without entity tracking. */
public final class EaClient {
    private static final Map<Integer,Live> live = new HashMap<>();
    private static final List<EaView> views = new ArrayList<>();
    private static final Collection<EaView> visible = Collections.unmodifiableList(views);
    private static Object level, player;
    private static int ticks, serial, sent;
    /** Client tick counter, advanced in step with the view's age (camera clock). */
    public static int ticks() { return ticks; }
    private static boolean charging, consumed, tapped, firing, sneaking, cancelTap;
    public static void cancelTap() { if (charging) cancelTap = true; }
    private static int started;

    // A complete tap may occur between two client ticks.
    public static void tap() { tapped = true; }

    public static boolean rotationLocked() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != player) return false;
        Live liveCast = live.get(mc.player.getId());
        if (liveCast == null) return charging;
        var f = liveCast.frame;
        return f.cancel() < 0 && (firing || f.release() >= 0 || f.age() < EaClock.READY);
    }
    private EaClient() {}
    private static java.util.function.BooleanSupplier available = () -> (net.godwand.skill.SkillAccess.clientDomain() & (1 << GodWandItem.MODE_ENUMA_ELISH)) != 0;
    public static void setPermission(java.util.function.BooleanSupplier test) { available = test; }
    // Keep the view 76 ticks past the cast so the storm pass can finish its authored
    // fades (sky tint, dusk grade, Fade 180-196) instead of snapping to daylight.
    static final int TAIL = 76;
    public static Collection<EaView> casts() { return visible; }
    public static EaView cast(int owner) {
        for (var v : visible) if (v.ownerId() == owner) return v;
        return null;
    }
    /** The closing shot flies into the caster's eyes. Drop the body before the head fills the lens. */
    public static boolean hidesCaster(net.minecraft.world.entity.Entity e, double x, double y, double z) {
        if (e != player || e.getEyePosition().distanceToSqr(x, y, z) > 1.5 * 1.5) return false;
        for (var v : visible) if (v.ownerId() == e.getId())
            return v.releaseAge() >= EaClock.WINDUP + EaClock.COLLAPSE && v.releaseAge() <= EaClock.WINDUP + EaClock.FINISH;
        return false;
    }
    public static boolean locked() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != player) return false;
        Live state = live.get(mc.player.getId());
        return state != null && state.frame.cancel() < 0;
    }
    /** The camera is back and the shot is still to come: the caster flies like in Creative. */
    private static boolean free() {
        var state = player == null ? null : live.get(((net.minecraft.world.entity.Entity)player).getId());
        return locked() && state.ready && !firing && net.godwand.client.EaPortable.cameraPose() == null;
    }
    public static boolean rooted() { return locked() && !free(); }
    private static boolean airborne, flying, flewBefore;
    /** Only this client flies. The server keeps no flight right that could outlive the cast. */
    private static void fly(net.minecraft.client.player.LocalPlayer p) {
        boolean free = free();
        if (free && !airborne) send(4);
        airborne = free;
        boolean fly = free && !net.godwand.skill.BlockDominionManager.isClientWingFlying(p.getId());
        var abilities = p.getAbilities();
        if (fly) {
            if (!flying) flewBefore = abilities.flying;
            abilities.flying = true;
        } else if (flying) {
            abilities.flying = flewBefore;
            p.onUpdateAbilities();
        }
        flying = fly;
    }
    public static boolean armed(Minecraft mc) {
        if (mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return false;
        var wand = mc.player.getMainHandItem();
        return (wand.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(wand) == GodWandItem.MODE_ENUMA_ELISH)
                && available.getAsBoolean()
                && (net.godwand.item.WandSkillLock.disabledMask(wand) & (1 << GodWandItem.MODE_ENUMA_ELISH)) == 0;
    }
    private static class Live {
        EaFramePayload frame;
        int received;
        EaPlayback clock;
        final EaAudio sound = new EaAudio();
        boolean ready;
        Vec3 pedestal;
        EaView view(Minecraft mc) {
            var f = frame;
            double age = clock.age;
            Vec3 origin = new Vec3(f.x(),f.y(),f.z());
            Vec3 dir = new Vec3(f.dx(),f.dy(),f.dz()).normalize();
            var actor = mc.level.getEntity(f.owner());
            if (f.release() < 0 && actor != null) {
                origin = actor.getEyePosition();
                dir = actor.getLookAngle();
            }
            if(pedestal==null) {
                // A mob snaps to its aim as the cast starts and its turned body may reach us a tick later.
                double yaw=actor instanceof net.minecraft.world.entity.player.Player p ?
                        Math.toRadians(p == mc.player ? p.getYRot() : p.yBodyRot) : Math.atan2(-f.dx(),f.dz());
                // From the feet: a sneaking caster's eyes are lower and would sink the gate into the ground.
                Vec3 feet=actor==null ? origin.add(0,-1.62,0) : actor.position();
                pedestal=feet.add(-.48*Math.sin(yaw),.08,.48*Math.cos(yaw));
            }
            return new EaView(f.owner(),f.seed(),origin,dir,f.length(),f.width(),(float)age,
                    f.release()<0 ? -1 : (float)Math.max(0,f.release()+age-f.age()), f.cancel()<0 ? -1 : (float)Math.max(0,f.cancel()+age-f.age()),pedestal,clock.rate);
        }
    }
    private static void ensureWorld(Minecraft mc) {
        if (mc.level != level || mc.player != player) {
            reset();
            level = mc.level;
            player = mc.player;
            consumed = mc.options.keyUse.isDown();
        }
    }
    public static void receive(EaFramePayload packet) {
        var mc = Minecraft.getInstance();
        ensureWorld(mc);
        if (level == null || player == null) return;
        int id = packet.owner();
        var state = live.get(id);
        if (packet.age() < 0) {
            if (state != null && state.frame.seed() == packet.seed()) {
                live.remove(id);
                if (id == mc.player.getId()) charging = firing = false;
                state.sound.stop();
                views.removeIf(v -> v.ownerId() == id);
            }
            return;
        }
        if (state == null || state.frame.seed() != packet.seed()) {
            if (state != null) state.sound.stop();
            state = new Live();
            live.put(id,state);
        }
        // Never delay a server edge.
        if (state.frame == null) state.clock = new EaPlayback(packet.age(),ticks);
        else state.clock.report(packet.age(),(packet.release()>=0)!=(state.frame.release()>=0) ||
                (packet.cancel()>=0)!=(state.frame.cancel()>=0),ticks);
        state.frame = packet;
        state.received = ticks;
        if (id == mc.player.getId()) {
            state.ready = packet.age() >= EaClock.READY && packet.release() < 0 && packet.cancel() < 0;
            if (packet.release() >= 0 || packet.cancel() >= 0) charging = firing = false;
        }
    }
    private static void send(int action) {
        Services.NETWORK.sendToServer(new EaInputPayload(serial,action));
        sent = ticks;
    }
    public static void tick(Minecraft mc) {
        ensureWorld(mc);
        if (mc.player == null || mc.level == null || mc.getConnection() == null) { reset(); return; }
        if (!mc.isPaused()) ticks++;
        boolean down = mc.options.keyUse.isDown();
        boolean sneak = mc.options.keyShift.isDown();
        // While flying, sneak goes down.
        boolean cancel = (cancelTap || (sneak && !sneaking)) && !free();
        sneaking = sneak;
        cancelTap = false;
        boolean valid = mc.screen == null && mc.isWindowActive() && !mc.isPaused() && armed(mc);
        boolean click = !consumed && (tapped || down);
        tapped = false;
        Live local = live.get(mc.player.getId());
        // Once the shot has left, sneaking cannot cancel it but still ends the cutscene.
        if (cancel && local != null && local.frame.release() >= 0) net.godwand.client.EaPortable.skipCamera();
        if (charging) {
            if (cancel || !valid || local == null && ticks-started > 40) {
                send(3);
                charging = false;
            } else if (click && local != null && local.ready) {
                send(2);
                charging = false;
                firing = true;
            } else if (ticks-sent >= 5) send(1);
        } else if (click && valid && local == null && SkillCooldownClient.canUse(GodWandItem.MODE_ENUMA_ELISH)) {
            serial++;
            charging = true;
            firing = false;
            started = ticks;
            send(0);
        }
        consumed = down;
        fly(mc.player);
        views.clear();
        for (var iterator = live.values().iterator(); iterator.hasNext();) {
            Live s = iterator.next();
            if (!mc.isPaused()) s.clock.advance(ticks);
            EaView view = s.view(mc);
            // The server always announces the end. This only clears a cast whose server never came back.
            if (ticks-s.received > 200 || view.cancelAge() >= 12 || view.releaseAge() >= EaClock.FINISH+EaClock.WINDUP+TAIL ||
                    view.ownerId() == mc.player.getId() && !mc.player.isAlive()) {
                s.sound.stop();
                iterator.remove();
                if (view.ownerId() == mc.player.getId()) charging = firing = false;
            } else {
                if (view.ownerId()==mc.player.getId() && view.cancelAge()<0) {
                    // A standing player can normally turn the head independently of
                    // the torso. The sword socket and the gate use body yaw.
                    mc.player.yBodyRot = mc.player.getYRot();
                    mc.player.yBodyRotO = mc.player.yRotO;
                }
                views.add(view);
                if (!mc.isPaused()) s.sound.update(view);
            }
        }
    }
    public static void reset() {
        live.values().forEach(s -> s.sound.stop());
        live.clear();
        views.clear();
        level = player = null;
        charging = consumed = tapped = firing = sneaking = cancelTap = airborne = flying = false;
    }
}
