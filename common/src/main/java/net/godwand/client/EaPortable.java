package net.godwand.client;

import net.godwand.api.client.GodWandClientApi;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.client.enuma.EaBlade;
import net.godwand.client.enuma.EaFrame;
import net.godwand.client.enuma.EaMotion;
import net.godwand.config.GodWandConfig;
import net.godwand.enuma.EaClient;
import net.godwand.enuma.EaView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import static java.lang.Math.*;
import static net.godwand.client.enuma.EaMotion.*;
import static net.godwand.client.enuma.Timing.ease;

/** Full-parity Enuma Elish renderer for all ported loaders/versions outside NeoForge 1.21.1 EaCinema. */
public final class EaPortable {
    private static boolean nativeRenderer;
    private static EaVolume volume;
    private static EaBlade blade;
    private static boolean volumeFailed, meshFailed;
    private static boolean directed, aimPainted;
    private static Long skip, leading;
    private static EaView embers;
    private static int emberTick;
    private static RenderLevelStageEvent pendingFrame;
    private static final Map<Integer, PoseSnapshot> posedArms = new HashMap<>();

    private record PoseSnapshot(float ax, float ay, float az, float rx, float ry, float rz) {}

    static Vec3 bladeHilt, bladeAxis;
    private static Vec3 bladeFeet;
    static double bladeRaw = -1;

    private EaPortable() {}

    private static java.util.function.BooleanSupplier nativeHud, nativeSkip;

    public static boolean hideToasts() {
        return nativeHud != null ? nativeHud.getAsBoolean() : hideHud();
    }

    private static java.util.function.Supplier<GodWandClientApi.CameraPose> nativeCamera;
    private static GodWandClientApi.CameraPose shown;

    /** The directed camera of the latest frame, or null while Ea leaves the camera alone. Reading it changes nothing. */
    public static GodWandClientApi.CameraPose cameraPose() {
        return nativeCamera != null ? nativeCamera.get() : shown;
    }

    public static void useNativeRenderer(java.util.function.BooleanSupplier hudHidden, java.util.function.BooleanSupplier skipCamera,
                                         java.util.function.Supplier<GodWandClientApi.CameraPose> camera) {
        nativeCamera = camera;
        nativeHud = hudHidden;
        nativeSkip = skipCamera;
        nativeRenderer = true;
    }

    public static void release() {
        if (volume != null) volume.close();
        volume = null;
        blade = null;
        volumeFailed = meshFailed = false;
        directed = aimPainted = false;
        embers = null;
        pendingFrame = null;
        posedArms.clear();
        EaDirector.lens = 1;
    }

    public static void disconnect() {
        directed = aimPainted = false;
        shown = null;
        EaDirector.lens = 1;
        leading = skip = null;
        embers = null;
        pendingFrame = null;
        posedArms.clear();
    }

    static boolean active() {
        return !nativeRenderer && !EaClient.casts().isEmpty();
    }

    public static boolean wantsRender() {
        return !nativeRenderer && (!EaClient.casts().isEmpty() || embers != null);
    }

    static EaView cast(int id) { return EaClient.cast(id); }

    private static EaView localCast() {
        var mc = Minecraft.getInstance();
        if (nativeRenderer || mc.player == null || mc.level == null || !mc.player.isAlive()) return null;
        return cast(mc.player.getId());
    }

    /** Leave a running cutscene only. The server still owns aiming, firing and cancellation. */
    public static boolean skipCamera() {
        if (nativeSkip != null) return nativeSkip.getAsBoolean();
        var view = localCast();
        if (view == null || !directed) return false;
        skip = view.seed();
        return true;
    }

    public static boolean hideHud() {
        var mc = Minecraft.getInstance();
        var view = localCast();
        if (view == null || mc.getCameraEntity() != mc.player || EaVolume.hasScreen() || view.cancelAge() >= 0) return false;
        boolean aiming = view.releaseAge() < 0 && view.age() >= EaView.READY_TICKS;
        return aiming || (GodWandConfig.CLIENT.enumaCamera && (skip == null || skip != view.seed()));
    }

    public static void renderHud(Object gui) {
        var mc = Minecraft.getInstance();
        var view = localCast();
        if (view == null || mc.getCameraEntity() != mc.player || EaVolume.hasScreen() || view.cancelAge() >= 0) return;
        boolean aiming = view.releaseAge() < 0 && view.age() >= EaView.READY_TICKS;
        if (aiming && !directed && !EaVolume.hudHidden()) {
            float delay = view.age() - EaView.READY_TICKS - 60;
            EaVolume.drawReadyHint(gui, aimPainted, delay);
        }
    }

    public static boolean hidesHand() {
        var mc = Minecraft.getInstance();
        return localCast() != null && mc.player != null && !meshFailed;
    }

    /** Computes the camera-space arm transform for RenderHandEvent (which already uses 70-degree hand projection). */
    public static Matrix4f firstPersonArmMatrix(AbstractClientPlayer p, float partial) {
        var v = localCast();
        if (v == null || EaVolume.cameraDetached() || p.isInvisible()) return null;
        var f = new EaFrame(v, partial, Vec3.ZERO, true);
        int sign = side(p);
        Matrix4f grip = firstPersonGrip(f, sign, 1.0f);
        boolean narrow = EaVolume.isSlim(p);
        // Cancel PlayerRenderer/AvatarRenderer's built-in shoulder offset (arm.x = -5*sign, arm.y = 2 in 1/16 blocks)
        // so the arm sits at the exact same camera-space grip as EaActor.arm.
        return grip.rotateY((float)(sign * .43)).rotateX(-1.07f)
                .rotateZ((float)(sign * .10))
                .translate(sign * (narrow ? .03125f : .0625f) + sign * (5f / 16f), -.50f - (2f / 16f), 0);
    }

    /** Minecraft draws the arm at a fixed 70 degrees. The blade is drawn at the player's own FOV, so widen it to meet the hand. */
    static float eyeScale(Matrix4f proj) {
        return 1.428f / max(.01f, abs(proj.m11()));
    }

    private static Matrix4f firstPersonGrip(EaFrame f, int sign, float fovScale) {
        double draw = ease(6, 34, f.heldAge);
        double up = lift(f);
        double forward = strike(f);
        double x = .49 + .11 * sin(PI * draw) + .153 * up + .04 * forward;
        double y = -.91 + .49 * draw - .162 * up - .028 * forward - .28 * f.lower;
        double z = -.72 - .24 * draw - .34 * up + .39 * forward;
        double hold = ease(260, 279, f.raw) * (1 - ease(0, 8, f.windup));
        x += hold * (.115 + .009 * sin(f.age * .14));
        y += hold * (-.093 + .014 * sin(f.age * .21));
        z -= hold * .09;
        return new Matrix4f().scale(fovScale, fovScale, 1)
                .translate((float)(sign * x), (float)y, (float)z);
    }

    private static Matrix4f firstPersonBlade(LivingEntity p, EaFrame f, float fovScale) {
        int sign = side(p);
        double draw = ease(6, 34, f.heldAge);
        double up = lift(f);
        double forward = strike(f);
        double hold = ease(260, 279, f.raw) * (1 - ease(0, 8, f.windup));
        double tilt = 2.86 - 2.54 * draw - .09 * up + 1.38 * forward + .63 * f.lower;
        return firstPersonGrip(f, sign, fovScale)
                .rotateY((float)(sign * (.06 + .21 * forward)))
                .rotateX((float)-tilt)
                .rotateZ((float)(sign * (.21 - .16 * forward - .12 * hold)))
                .rotateY((float)(sign * 2.92))
                .scale((float)(.83 + .04 * up * (1 - forward)));
    }

    public static net.godwand.neoforge.client.crimson.CrimsonClient.View camera(Entity entity, float partial, Vec3 vanilla, float yaw, float pitch, float roll) {
        directed = aimPainted = false;
        shown = null;
        EaDirector.lens = 1;
        EaDirector.cutFlash = 0;
        var mc = Minecraft.getInstance();
        if (!active() || mc.player == null || entity != mc.player) return null;
        var v = cast(entity.getId());
        if (v == null) return null;
        // Vanilla placed this camera before the lift was smoothed, so carry the correction over.
        Vec3 before = entity.getPosition(partial);
        if (v.cancelAge() < 0) smoothLift(entity, v, partial);
        Vec3 moved = entity.getPosition(partial).subtract(before);
        vanilla = vanilla.add(moved);
        var plain = moved.lengthSqr() < 1e-12 ? null
                : new net.godwand.neoforge.client.crimson.CrimsonClient.View(vanilla, yaw, pitch, roll, false);
        if (EaVolume.hasScreen() || !GodWandConfig.CLIENT.enumaCamera || meshFailed
                || (skip != null && skip == v.seed())) return plain;
        if (bladeHilt != null) {
            // The blade was last placed a frame ago. Carry it along with the caster, or a close shot
            // trails the lift by one frame and shivers with the frame rate.
            Vec3 feet = entity.getPosition(partial);
            bladeHilt = bladeHilt.add(feet.subtract(bladeFeet));
            bladeFeet = feet;
        }
        var f = new EaFrame(v, partial, vanilla, true);
        var result = EaDirector.frame(mc.player, f, partial, vanilla, yaw, pitch, roll);
        directed = result != null;
        if (directed) shown = new GodWandClientApi.CameraPose(result.pos(), result.yaw(), result.pitch());
        return directed ? result : plain;
    }

    private static final net.godwand.client.enuma.EaGlide glide = new net.godwand.client.enuma.EaGlide();

    // Body, blade, shadow and camera all lerp from the old position, so correcting it here
    // moves them together. The next client tick overwrites these fields.
    private static void smoothLift(Entity e, EaView v, float partial) {
        Vec3 now = e.position(), shown = glide.follow(e, v, partial, EaClient.ticks() + partial);
        if (shown.equals(now)) return;
        e.xo = e.xOld = net.godwand.client.enuma.EaGlide.previous(now.x, shown.x, partial);
        e.yo = e.yOld = net.godwand.client.enuma.EaGlide.previous(now.y, shown.y, partial);
        e.zo = e.zOld = net.godwand.client.enuma.EaGlide.previous(now.z, shown.z, partial);
    }

    public static double lens(double fov) {
        if (!active() || !directed) return fov;
        double authored = Mth.clamp(70. * EaDirector.lens, 24., 122.);
        return authored + (fov - authored) * EaDirector.playerLens;
    }

    // Full EaActor.pose implementation: stepping forward, reaching for the rising hilt,
    // solemn guard, torso bend/twist/roll, leg split/hipPivot, and skin overlay sync.
    private static void reach(ModelPart arm, Vec3 end, double weight) {
        double dx = end.x - arm.x, dy = end.y - arm.y, dz = end.z - arm.z;
        arm.xRot += (float)(weight * (-atan2(hypot(dx, dz), dy) - arm.xRot));
        arm.yRot += (float)(weight * (atan2(-dx, -dz) - arm.yRot));
        arm.zRot *= (float)(1 - weight);
    }

    public static float cape(LivingEntity player,float partial) {
        if (nativeRenderer) return 0;
        var v=cast(player.getId());
        if (v==null) return 0;
        partial*=v.rate();
        double t=v.age()+partial, r=v.releaseAge()+partial-EaView.THRUST_TICKS;
        double gust=v.releaseAge()<0 ? 0 : exp(-max(0,r)/15)*Mth.clamp(r/3,0.,1.);
        double fade=v.cancelAge()>=0 ? 1-Mth.clamp((v.cancelAge()+partial)/12,0.,1.) :
                1-Mth.clamp((r-EaView.HOLD_TICKS-78)/34,0.,1.);
        return (float)(fade*(Mth.clamp(t/36,0.,1.)*(.11+.035*sin(t*.24))
                +Mth.clamp((t-90)/170,0.,1.)*(.32+.07*sin(t*.42))+.78*gust));
    }

    public static boolean pose(ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
                               ModelPart rightLeg, ModelPart leftLeg, Object modelObj, LivingEntity player, float partial) {
        if (nativeRenderer) return false;
        var v = cast(player.getId());
        if (v == null || meshFailed || GodWandClientApi.shouldSuppressVanillaPose(player)) return false;
        partial = Mth.clamp(partial, 0f, 1f);
        var mc = Minecraft.getInstance();
        var f = new EaFrame(v, partial, Vec3.ZERO, player == mc.player);
        int sign = side(player);
        var arm = sign > 0 ? rightArm : leftArm;
        var free = sign > 0 ? leftArm : rightArm;
        double t = f.heldAge;
        double weight = ease(0, 5, t) * (1 - ease(1, 12, f.cancel)) * (1 - ease(109 + EaView.HOLD_TICKS, 120 + EaView.HOLD_TICKS, f.release));
        double draw = ease(58, 77, f.raw);
        double swing = ARM.at(f.windup);
        double lift = lift(f);
        double pitch = asin(Mth.clamp(-f.z.y, -1., 1.));
        double bodyYaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        double relative = atan2(-f.z.x, f.z.z) - bodyYaw;
        double a = f.raw;
        double reachPhase = sin(PI * draw), take = exp(-abs(a - 86) * .24) * sin((a - 86) * .84);
        double settle = ease(95, 106, a);
        double bend = .05 * LOAD.at(a) + .085 * reachPhase;
        double seat = ease(8, 16.8, f.windup) * (1 - f.lower);
        double recoil = seat * spring(f.windup - RESUME, .39, 1.04);
        double torso = sign * (.26 * draw * (1 - ease(95, 106, a)) - .195 * seat + .083 * recoil);
        double roll = sign * .045 * reachPhase;
        double raised = -.18 - 1.15 * draw - 1.62 * lift - .17 * take;
        double x = raised + (-PI / 2 + pitch - raised) * swing + .128 * seat * cos(pitch) - .054 * recoil;
        x += (-.19 - x) * f.lower;
        arm.xRot += (float)(weight * (x - arm.xRot));
        arm.yRot += (float)(weight * (sign * (.18 + .22 * reachPhase) * (1 - settle)
                - swing * (1 - f.lower) * sin(relative) - arm.yRot));
        arm.zRot += (float)(weight * (sign * ((.13 + .18 * reachPhase) * (1 - settle) - .24 * lift * (1 - swing) * (1 - f.lower) - .068 * seat) - arm.zRot));
        free.xRot += (float)(weight * (.09 + .12 * reachPhase + .045 * lift + .055 * seat - free.xRot));
        free.yRot += (float)(weight * (sign * .08 * reachPhase - free.yRot));
        free.zRot += (float)(weight * (-sign * (.11 + .05 * lift) - free.zRot));
        body.yRot = (float)(torso * weight);
        body.xRot += (float)(weight * (bend - body.xRot));
        body.zRot = (float)(weight * roll);
        head.xRot += (float)(weight * ((.58 * (1 - draw) - .12 * lift - head.xRot)
                * (1 - ease(70, 97, t))));
        head.zRot = (float)(weight * roll * .43);
        leftArm.x = (float)(5 * cos(torso * weight));
        leftArm.z = (float)(-5 * sin(torso * weight));
        leftArm.y = (float)(2 + 4.5 * roll * weight);
        rightArm.y = (float)(2 - 4.5 * roll * weight);
        rightArm.x = -leftArm.x;
        rightArm.z = -leftArm.z;
        float split = (float)(weight * .079);
        leftLeg.xRot *= (float)(1 - weight);
        rightLeg.xRot *= (float)(1 - weight);
        leftLeg.zRot = -split;
        rightLeg.zRot = split;
        leftLeg.yRot = (float)(.19 * torso * weight);
        rightLeg.yRot = (float)(.31 * torso * weight);
        if (a < 106) {
            double plant = (1 - ease(92, 103, a)) * weight;
            double stride = STEP.at(a);
            double step = sin(2 * PI * stride) * sin(PI * stride);
            double retreat = 14.4 * (1 - stride) * ease(7, 15, a) * weight;
            float sink = (float)(weight * (1.21 * LOAD.at(a) + .58 * step * step));
            body.y += sink;
            head.y += sink;
            leftArm.y += sink;
            rightArm.y += sink;
            body.z = head.z = (float)retreat;
            leftArm.z += (float)retreat;
            rightArm.z += (float)retreat;
            leftLeg.xRot += (float)(.61 * step);
            rightLeg.xRot -= (float)(.61 * step);
            leftArm.xRot -= (float)(.38 * step);
            rightArm.xRot += (float)(.38 * step);
            body.yRot *= (float)(1 - plant);
            body.zRot *= (float)(1 - plant);
            head.xRot += (float)(plant * (.34 - head.xRot));
            double contact = ease(51, 71, a) * plant;
            arm.z *= (float)(1 - contact);
            Vec3 relativeHilt = f.cast.pedestal().subtract(player.getPosition(partial))
                    .add(0, hilt(a), 0).yRot((float)bodyYaw);
            Vec3 handle = new Vec3(relativeHilt.x * 16, (1.501 - relativeHilt.y) * 16, -relativeHilt.z * 16);
            reach(arm, handle, weight * ease(55, 69, a) * (1 - ease(94, 103, a)));
        }
        double guard = guard(f) * weight;
        if (guard > 0) {
            Vec3 chin = new Vec3(-3.4 * sign, 3.0, -9.4);
            reach(arm, chin, guard);
            head.xRot += (float)(guard * (.04 - head.xRot));
        }
        var hipPivot = new Vector3f(0, 12, 0)
                .rotateX(body.xRot).rotateY(body.yRot).rotateZ(body.zRot);
        leftLeg.z = rightLeg.z = body.z + hipPivot.z;
        leftLeg.x += hipPivot.x;
        rightLeg.x += hipPivot.x;
        leftLeg.y += hipPivot.y - 12;
        rightLeg.y += hipPivot.y - 12;
        EaVolume.copySkinLayers(modelObj);
        posedArms.put(player.getId(), new PoseSnapshot(arm.x, arm.y, arm.z, arm.xRot, arm.yRot, arm.zRot));
        return true;
    }

    /** Exact analytic world-space hand grip position (relative to camera), matching EaCinema.handPosition. */
    private static Vec3 handGrip(LivingEntity player, EaFrame f, float partial, Vec3 camera) {
        int sign = side(player);
        // Another mod's model never reports its arm, and an old snapshot would leave the blade behind.
        PoseSnapshot snap = GodWandClientApi.shouldSuppressVanillaPose(player) ? null : posedArms.get(player.getId());
        if (snap == null) {
            // Compute analytic arm snapshot even when player entity is frustum-culled!
            double t = f.heldAge;
            double weight = ease(0, 5, t) * (1 - ease(1, 12, f.cancel)) * (1 - ease(109 + EaView.HOLD_TICKS, 120 + EaView.HOLD_TICKS, f.release));
            double draw = ease(58, 77, f.raw);
            double swing = ARM.at(f.windup);
            double lift = lift(f);
            double pitch = asin(Mth.clamp(-f.z.y, -1., 1.));
            double bodyYaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
            double relative = atan2(-f.z.x, f.z.z) - bodyYaw;
            double a = f.raw;
            double reachPhase = sin(PI * draw), take = exp(-abs(a - 86) * .24) * sin((a - 86) * .84);
            double settle = ease(95, 106, a);
            double seat = ease(8, 16.8, f.windup) * (1 - f.lower);
            double recoil = seat * spring(f.windup - RESUME, .39, 1.04);
            double torso = sign * (.26 * draw * (1 - ease(95, 106, a)) - .195 * seat + .083 * recoil);
            double roll = sign * .045 * reachPhase;
            double raised = -.18 - 1.15 * draw - 1.62 * lift - .17 * take;
            double x = raised + (-PI / 2 + pitch - raised) * swing + .128 * seat * cos(pitch) - .054 * recoil;
            x += (-.19 - x) * f.lower;
            float ax = (float)(-sign * 5 * cos(torso * weight));
            float az = (float)(sign * 5 * sin(torso * weight));
            float ay = (float)(2 - sign * 4.5 * roll * weight);
            float rx = (float)(weight * x);
            float ry = (float)(weight * (sign * (.18 + .22 * reachPhase) * (1 - settle) - swing * (1 - f.lower) * sin(relative)));
            float rz = (float)(weight * sign * ((.13 + .18 * reachPhase) * (1 - settle) - .24 * lift * (1 - swing) * (1 - f.lower) - .068 * seat));
            double guard = guard(f) * weight;
            if (guard > 0) {
                double dx = -3.4 * sign - ax, dy = 3.0 - ay, dz = -9.4 - az;
                rx += (float)(guard * (-atan2(hypot(dx, dz), dy) - rx));
                ry += (float)(guard * (atan2(-dx, -dz) - ry));
                rz *= (float)(1 - guard);
            }
            snap = new PoseSnapshot(ax, ay, az, rx, ry, rz);
        }
        // The arm is a player's. Fit it to the height of a mob that casts.
        float scale = player instanceof net.minecraft.world.entity.player.Player ? player.getScale() : player.getBbHeight() / 1.8f;
        // Vanilla draws a crouching player two pixels lower.
        Vec3 base = player.getPosition(partial).subtract(camera).add(0, player.isCrouching() ? -.125 * scale : 0, 0);
        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        var m = new Matrix4f()
                .translate((float)base.x, (float)base.y, (float)base.z)
                .rotateY((float)toRadians(180 - yaw))
                .scale(-.9375f * scale, -.9375f * scale, .9375f * scale)
                .translate(0, -1.501f, 0)
                .translate(snap.ax / 16f, snap.ay / 16f, snap.az / 16f)
                .rotateZ(snap.rz).rotateY(snap.ry).rotateX(snap.rx)
                .translate(-sign / 16f, .50f, 0);
        return new Vec3(m.m30(), m.m31(), m.m32());
    }

    /** Called by CrimsonClient at AFTER_LEVEL. On modern GPU loaders (1.21.11/26.x), defers until post-clouds composite. */
    public static void render(RenderLevelStageEvent e) {
        if (nativeRenderer || meshFailed) return;
        load();
        if (!wantsRender()) {
            leading = skip = null;
            pendingFrame = null;
            return;
        }
        if (EaVolume.deferred() || BlueRedRenderer.shaderPackDeferred()) {
            pendingFrame = new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL, e.getCamera(),
                    new Matrix4f(e.getModelViewMatrix()), new Matrix4f(e.getProjectionMatrix()), e.partial());
            return;
        }
        draw(e);
    }

    /** Called by CrimsonClient.composite() after vanilla clouds & Iris composite. */
    public static void composite() {
        var frame = pendingFrame;
        pendingFrame = null;
        if (frame == null || nativeRenderer || meshFailed) return;
        draw(frame);
    }

    /**
     * Compiles the storm with the first world frame, before any cast. A driver that has never seen the shader can
     * freeze for seconds, and the server drops a summon (on full cooldown) after two silent ones.
     */
    private static void load() {
        if (volume != null || volumeFailed || !GodWandConfig.CLIENT.postEffects || !EaVolume.ready()) return;
        try {
            volume = new EaVolume(Minecraft.getInstance().getResourceManager());
        } catch (Exception ex) {
            volumeFailed = true;
            net.godwand.GodWandMod.LOGGER.warn("Ea storm pass unavailable. Using world geometry.", ex);
        }
    }

    private static boolean drawVolume(EaFrame f, Matrix4f vp, Matrix4f worldBlade, double far) {
        if (volume == null || !GodWandConfig.CLIENT.postEffects || !EaVolume.ready()
                || f.raw < 1 || (f.opacity < .001 && f.release < 112 + EaView.HOLD_TICKS)) return false;
        try {
            boolean drawn = volume.draw(EaVolume.mainTarget(), vp, f, worldBlade, far);
            if (drawn && EaVolume.aiming(f)) aimPainted = true;
            return drawn;
        } catch (Exception ex) {
            volumeFailed = true;
            volume.close();
            volume = null;
            net.godwand.GodWandMod.LOGGER.warn("Ea storm pass unavailable. Using world geometry.", ex);
            return false;
        }
    }

    private static void draw(RenderLevelStageEvent e) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var casts = EaClient.casts();
        float partial = e.partial();
        Vec3 camPos = EaVolume.cameraPos(e.getCamera());
        var view = new Matrix4f(e.getModelViewMatrix());
        var proj = new Matrix4f(e.getProjectionMatrix());
        var vp = new Matrix4f(proj).mul(view);
        double far = max(32, mc.options.getEffectiveRenderDistance() * 16);

        if (casts.isEmpty()) {
            leading = skip = null;
            var v = embers;
            if (v == null) return;
            int dt = mc.player.tickCount - emberTick;
            if (dt < 0 || dt > 52 || v.ownerId() != mc.player.getId()) {
                embers = null;
                return;
            }
            var tail = new EaView(v.ownerId(), v.seed(), v.origin(), v.direction(), v.length(), v.width(),
                    v.age() + dt, v.releaseAge() + dt, -1, v.pedestal());
            drawVolume(new EaFrame(tail, partial, camPos, true), vp, null, far);
            return;
        }
        embers = null;
        for (var v : casts) {
            if (v.ownerId() == mc.player.getId() && v.cancelAge() < 0
                    && v.releaseAge() >= EaView.THRUST_TICKS + 112 + EaView.HOLD_TICKS) {
                embers = v;
                emberTick = mc.player.tickCount;
            }
        }
        var frames = new ArrayList<EaFrame>();
        for (var v : casts) {
            var owner = mc.level.getEntity(v.ownerId());
            if (owner != null) v = v.at(owner.getEyePosition(partial), owner.getViewVector(partial));
            var f = new EaFrame(v, partial, camPos, v.ownerId() == mc.player.getId());
            if (f.distance < far) frames.add(f);
        }
        if (frames.isEmpty()) return;
        frames.sort(Comparator.comparingDouble(f -> f.mine ? -1000 :
                f.distance - (leading != null && f.cast.seed() == leading ? 8 : 0)));
        var main = frames.get(0);
        leading = main.cast.seed();
        boolean eyeView = main.mine && !EaVolume.cameraDetached() && mc.getCameraEntity() == mc.player;

        if (main.mine && !eyeView && mc.level.getEntity(main.cast.ownerId()) instanceof LivingEntity localActor) {
            Vec3 grip = handGrip(localActor, main, partial, camPos);
            EaDirector.observe(mc.player, grip, camPos, main, partial);
        }

        for (int i = 0; i < frames.size(); i++) {
            var f = frames.get(i);
            if (f.swing > 0 && mc.level.getEntity(f.cast.ownerId()) instanceof LivingEntity actor) {
                Matrix4f pose = i == 0 && eyeView
                        ? new Matrix4f(view).invert().mul(firstPersonBlade(actor, f, eyeScale(proj)))
                        : world(f, actor, partial, handGrip(actor, f, partial, camPos), new Matrix4f());
                var tip = pose.transformPosition(new Vector3f(0, 1.64f, 0));
                frames.set(i, new EaFrame(f.cast, partial, camPos, f.mine, new Vec3(tip.x, tip.y, tip.z)));
            }
        }
        main = frames.get(0);

        // Compute world-relative blade matrix for EaVolume lighting (null after release >= 11, matching EaCinema.lightSource!).
        Matrix4f lightBlade = null;
        if (main.release < 11 && main.raw >= 1 && mc.level.getEntity(main.cast.ownerId()) instanceof LivingEntity actor) {
            if (eyeView) {
                float scale = eyeScale(proj);
                lightBlade = new Matrix4f(view).invert().mul(firstPersonBlade(actor, main, scale));
            } else {
                Vec3 grip = handGrip(actor, main, partial, camPos);
                lightBlade = world(main, actor, partial, grip, new Matrix4f());
            }
        }
        boolean shaded = drawVolume(main, vp, lightBlade, far);

        if (blade == null && !meshFailed) {
            try {
                blade = new EaBlade(mc.getResourceManager());
            } catch (Exception ex) {
                meshFailed = true;
                net.godwand.GodWandMod.LOGGER.warn("Cannot load Ea mesh. Restoring vanilla hand.", ex);
                return;
            }
        }
        try {
            for (int i = min(frames.size(), 8) - 1; i >= 0; i--) {
                var f = frames.get(i);
                boolean first = f.mine && !EaVolume.cameraDetached() && mc.getCameraEntity() == mc.player;
                Matrix4f bladePose = null;
                var actor = mc.level.getEntity(f.cast.ownerId());
                if (actor instanceof LivingEntity living) {
                    if (first) {
                        float scale = eyeScale(proj);
                        bladePose = firstPersonBlade(living, f, scale);
                    } else {
                        Vec3 grip = handGrip(living, f, partial, camPos);
                        if (grip.lengthSqr() < 56 * 56) {
                            bladePose = world(f, living, partial, grip, view);
                        }
                    }
                    if (bladePose != null) {
                        if (f.mine) {
                            var wb = new Matrix4f(view).invert().mul(bladePose);
                            var h = wb.transformPosition(new Vector3f());
                            var tip = wb.transformPosition(new Vector3f(0, 1.64f, 0));
                            bladeHilt = camPos.add(h.x, h.y, h.z);
                            bladeAxis = new Vec3(tip.x - h.x, tip.y - h.y, tip.z - h.z).normalize();
                            bladeRaw = f.raw;
                            bladeFeet = living.getPosition(partial);
                        }
                        if (f.mine && !first && EaDirector.solo(f) && f.raw < 188) EaVolume.clearDepth();
                        EaVolume.drawBlade(blade, bladePose, proj, f);
                    }
                }
                boolean lite = GodWandConfig.CLIENT.liteVfx || i > 0;
                float bodyYaw = actor instanceof LivingEntity body
                        ? Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot) : 0;
                EaVolume.drawThreads(view, proj, f, far, lite, bladePose, i > 0 || !shaded, i == 0, bodyYaw, first);
            }
        } catch (RuntimeException ex) {
            meshFailed = true;
            net.godwand.GodWandMod.LOGGER.warn("Ea portable render failed.", ex);
        }
    }

    static double lift(EaFrame f) { return LIFT.at(f.raw - 64); }
    static double guard(EaFrame f) { return ease(92, 103, f.raw) * (1 - ease(208, 228, f.raw)); }
    static double strike(EaFrame f) { return f.swing; }

    static int side(LivingEntity player) {
        return player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
    }

    static double lock(double a) {
        return ease(104, 105.25, a) - 1.24 * ease(105.25, 107.6, a) + .24 * ease(107.6, 110.2, a);
    }


    static Matrix4f world(EaFrame f, LivingEntity player, float partial, Vec3 grip, Matrix4f view) {
        double yaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        double aimYaw = abs(f.z.y) > .9999 ? yaw : atan2(-f.z.x, f.z.z);
        double twist = atan2(sin(aimYaw - yaw), cos(aimYaw - yaw));
        double draw = ease(10, 29, f.heldAge);
        double swing = strike(f);
        double tilt = 2.97 - draw * 2.37 - .60 * lift(f);
        double lean = .10 + .47 * sin(PI * draw) - .1 * lift(f);
        if (f.raw < 103) {
            Vec3 fixed = f.gate.add(0, hilt(f.raw), 0);
            grip = fixed.lerp(grip, ease(94, 103, f.raw));
        }
        double guard = guard(f);
        if (f.raw < 104) {
            tilt = PI * (1 - ease(89, 104, f.raw));
            lean = 0;
        } else {
            tilt *= 1 - guard;
        }
        tilt += .065 * lock(f.raw);
        lean *= 1 - guard;
        tilt += (acos(Mth.clamp(f.z.y, -1., 1.)) - tilt) * swing;
        tilt = tilt * (1 - f.lower) + 2.45 * f.lower;
        return new Matrix4f(view).translate((float)grip.x, (float)grip.y, (float)grip.z)
                .rotateY((float)(-yaw - twist * swing))
                .rotateX((float)tilt).rotateZ((float)(side(player) * lean * (1 - swing)))
                .rotateY((float)(-side(player) * (.67 - .36 * swing))).scale(.94f);
    }
}
