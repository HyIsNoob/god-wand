package net.godwand.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * The caster's hand in Blue/Red mode (owner, 2026-11-20): in first person the wand is put away and the bare hand shows (no cursed-energy
 * effect on it: the owner prefers it bare); the hand reaches out while Blue is held, draws back while Red charges and punches forward on the shot. In third person the
 * arm points where they look while either is held. Light motions only.
 */
public final class BlueRedHand {
    private BlueRedHand() {}

    /** Whether this player's main hand holds the wand set to Blue/Red. */
    public static boolean holds(Player p) {
        var s = p.getMainHandItem();
        return s.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(s) == GodWandItem.MODE_BLUE_RED;
    }

    /** First person shows the bare hand instead of the wand: always when WandSkin.FIST is chosen, or for Purple, Fuga, and Sword Rain when bareHand is on. */
    public static boolean bareHand(Player p) {
        var s = p.getMainHandItem();
        if (!(s.getItem() instanceof GodWandItem)) return false;
        if (EaPortable.active() && EaPortable.cast(p.getId()) != null) return true;
        if (GodWandConfig.CLIENT.getActiveSkin(GodWandItem.getSkillMode(s)) == net.godwand.config.WandSkin.FIST) return true;
        if (!GodWandConfig.CLIENT.bareHand) return false;
        int mode = GodWandItem.getSkillMode(s);
        return mode == GodWandItem.MODE_BLUE_RED || mode == GodWandItem.MODE_FUGA || mode == GodWandItem.MODE_SWORD_RAIN;
    }

    /** How far into each motion the hand is: Blue held, Red charging (more as it fills), Blue/Red shot punch, Hollow Purple two-hand clasp, tightness, Hollow Purple shot punch, and the clock. */
    record Motion(double blue, double red, double punch, double clasp, double claspTight, double hpPunch, double now) {}

    /** Shown blue, shown red, shown clasp, shown claspTight, last clock: eased per player so hands never snap. */
    private static final Map<Integer, double[]> SHOWN = new HashMap<>();

    static Motion motion(int id, float partial) {
        double b = BlueRedRenderer.blueAge(id, partial), r = BlueRedRenderer.redChargeAge(id, partial), s = BlueRedRenderer.sinceShot(id, partial);
        double hp = BlueRedRenderer.shotChargeAge(id, partial), hps = BlueRedRenderer.sinceHollowPurple(id, partial);
        double now = BlueRedRenderer.now(partial), full = Math.max(1, GodWandConfig.SERVER.redChargeTicks);
        double tb = b < 0 ? 0 : 1;
        double tr = r >= 0 ? .5 + .5 * Math.min(1, r / full) : 0;
        double tc = hp >= 0 ? 1 : 0;
        double tt = hp < 0 ? 0 : 0.15 + 0.85 * Math.min(1.0, hp / (double) net.godwand.skill.BlueRedRules.SHOT_MERGE);
        double[] st = SHOWN.computeIfAbsent(id, k -> new double[]{0, 0, 0, 0, now});
        if (now < st[4]) st[4] = now;
        double k = 1 - Math.exp(-Math.min(5, now - st[4]) / 2.5);
        st[0] += (tb - st[0]) * k;
        st[1] += (tr - st[1]) * k;
        st[2] += (tc - st[2]) * k;
        st[3] += (tt - st[3]) * k;
        st[4] = now;
        if (tb == 0 && tr == 0 && tc == 0 && st[0] < 1e-3 && st[1] < 1e-3 && st[2] < 1e-3) SHOWN.remove(id);
        double punch = s < 0 ? 0 : Math.exp(-s / 3);
        double hpPunch = hps < 0 ? 0 : Math.exp(-hps / 5.5);
        return new Motion(st[0], st[1], punch, st[2], st[3], hpPunch, now);
    }

    /** The bare hand's offset in view space (x right, y up, z towards the camera), before vanilla draws the arm. */
    static Vec3 offset(Motion m, int side) {
        double t = m.now(), breathe = .012 * Math.sin(t * .07);
        double tremble = .004 * m.blue() + (.003 + .008 * m.red()) * m.red() + 0.005 * m.clasp() * m.claspTight();
        double cx = -side * (0.14 + 0.16 * m.claspTight()) * m.clasp();
        double cy = (0.04 + 0.08 * m.claspTight()) * m.clasp() + 0.05 * m.hpPunch();
        double cz = (-0.08 - 0.08 * m.claspTight()) * m.clasp() - 0.28 * m.hpPunch();
        double x = side * (-.10 * m.blue() + .04 * m.red() - .06 * m.punch()) + cx + tremble * BlueRedDraw.snoise(11, t * 1.7);
        double y = breathe + .10 * m.blue() - .05 * m.red() + .05 * m.punch() + cy + tremble * BlueRedDraw.snoise(12, t * 1.9);
        double z = -.18 * m.blue() + .10 * m.red() - .30 * m.punch() + cz;
        return new Vec3(x, y, z);
    }

    public static void firstPerson(PoseStack pose, Player p, float partial) {
        Motion m = motion(p.getId(), partial);
        int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 o = offset(m, side);
        pose.translate(o.x, o.y, o.z);
        if (m.clasp() > 1e-3) {
            pose.mulPose(com.mojang.math.Axis.YP.rotation((float) (side * 0.20 * m.claspTight() * m.clasp())));
            pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) (side * 0.14 * m.claspTight() * m.clasp())));
        }
    }

    /** True while Hollow Purple is clasping and first person should also render the opposite bare arm. */
    public static boolean hasOffhandClasp(Player p, float partial) {
        return holds(p) && motion(p.getId(), partial).clasp() > 0.02;
    }

    static boolean isFirstPersonClaspActive(boolean firstPerson, boolean invisible, boolean holdsBlueRed, boolean chargingShot) {
        return firstPerson && !invisible && holdsBlueRed && chargingShot;
    }

    /** True while the local player is rendering the Hollow Purple two-hand clasp in first person. */
    public static boolean isLocalFirstPersonClaspActive() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.options == null) return false;
        var p = mc.player;
        return isFirstPersonClaspActive(mc.options.getCameraType().isFirstPerson(), p.isInvisible(), holds(p),
                BlueRedRenderer.isChargingShot(p.getId()));
    }

    /** Off-hand transform for the two-handed Hollow Purple clasp in first person. */
    public static void firstPersonOffhand(PoseStack pose, Player p, float partial) {
        Motion m = motion(p.getId(), partial);
        int offSide = p.getMainArm() == HumanoidArm.RIGHT ? -1 : 1;
        double c = m.clasp(), t = m.claspTight(), now = m.now();
        double tremble = 0.005 * c * t;
        double tx = -offSide * (0.14 + 0.16 * t) * c + offSide * 0.22 * (1 - c) + tremble * BlueRedDraw.snoise(31, now * 1.7);
        double ty = (0.04 + 0.08 * t) * c - 0.30 * (1 - c) + 0.012 * Math.sin(now * .07) + tremble * BlueRedDraw.snoise(32, now * 1.9);
        double tz = (-0.08 - 0.08 * t) * c;
        pose.translate(tx, ty, tz);
        pose.mulPose(com.mojang.math.Axis.YP.rotation((float) (offSide * 0.20 * t * c)));
        pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) (offSide * 0.14 * t * c)));
    }

    /** Auto third person (option, owner 2026-11-20): the view type the player had before, while we hold them in third person. */
    private static net.minecraft.client.CameraType before, cut;
    private static int idle;

    /** Once a tick: while the local player casts Blue or Red (and a little after the shot), third person; then back to what they had. */
    static void tickCamera() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var me = mc.player;
        if (me == null) { before = null; cut = null; return; }
        // Purple's cutscene camera starts at the eye: in third person their own head would fill the screen, so first person while it runs,
        // then back to the view they had before casting (or before the cutscene).
        if (PurpleCinematic.active()) {
            if (cut == null) {
                cut = before != null ? before : mc.options.getCameraType();
                before = null;
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            }
            return;
        }
        if (cut != null) {
            if (mc.options.getCameraType().isFirstPerson()) mc.options.setCameraType(cut);
            cut = null;
        }
        double shot = BlueRedRenderer.sinceShot(me.getId(), 0), hpShot = BlueRedRenderer.sinceHollowPurple(me.getId(), 0);
        boolean casting = GodWandConfig.CLIENT.blueRedThirdPerson
                && (BlueRedRenderer.blueAge(me.getId(), 0) >= 0 || BlueRedRenderer.redChargeAge(me.getId(), 0) >= 0
                || BlueRedRenderer.shotChargeAge(me.getId(), 0) >= 0
                || shot >= 0 && shot < 25 || hpShot >= 0 && hpShot < 35);
        if (casting) {
            idle = 0;
            if (before == null) {
                before = mc.options.getCameraType();
                if (before.isFirstPerson()) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            }
        } else if (before != null && ++idle > 15) {
            if (mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(before);
            before = null;
        }
    }

    /** Third-person two-handed clasp arm rotations and blend weight for Hollow Purple. */
    record ClaspPose(float rightX, float rightY, float rightZ, float leftX, float leftY, float leftZ, float weight) {}

    /** Normalizes an angle in radians to [-pi, pi). */
    static float wrapRadians(float rad) {
        if (!Float.isFinite(rad)) return 0f;
        float pi = (float) Math.PI;
        if (rad >= -pi && rad < pi) return rad;
        double twoPi = Math.PI * 2.0;
        double wrapped = ((rad + Math.PI) % twoPi + twoPi) % twoPi - Math.PI;
        float result = (float) wrapped;
        if (result >= pi) result = -pi;
        return result;
    }

    /** Computes third-person two-handed clasped pose (charging) and one-hand thrust + follow-through (firing) for Hollow Purple. */
    static ClaspPose thirdPersonClasp(double clasp, double tight, double hpPunch, double now,
                                      float headPitch, float headYaw, boolean rightMain) {
        float yaw = wrapRadians(headYaw);
        float hpWeight = (float) Math.min(1.0, clasp + hpPunch * 0.95);
        float t = (float) Math.max(0.0, Math.min(1.0, tight));
        float breath = (float) (0.014 * Math.sin(now * 0.14));
        float tremble = (float) (0.012 * t * BlueRedDraw.snoise(23, now * 1.9));
        float pitch = Mth.lerp(t, -1.28f, -1.48f) + headPitch * 0.60f + breath + tremble;
        float inward = Mth.lerp(t, 0.24f, 0.60f);
        float roll = Mth.lerp(t, 0.08f, 0.24f);
        float cRightX = pitch;
        float cRightY = yaw * 0.65f - inward;
        float cRightZ = -roll;
        float cLeftX = pitch;
        float cLeftY = yaw * 0.65f + inward;
        float cLeftZ = roll;

        float rel = (float) (hpPunch / Math.max(1e-4, clasp + hpPunch));
        float aimX = headPitch - (float) (Math.PI / 2);
        float aimY = yaw - (rightMain ? 0.06f : -0.06f);
        float offX = -0.85f + headPitch * 0.35f;
        float offY = yaw + (rightMain ? 0.25f : -0.25f);
        float offZ = rightMain ? 0.22f : -0.22f;

        float targetRightX = rightMain ? aimX : offX;
        float targetRightY = rightMain ? aimY : offY;
        float targetRightZ = rightMain ? 0f : offZ;
        float targetLeftX = rightMain ? offX : aimX;
        float targetLeftY = rightMain ? offY : aimY;
        float targetLeftZ = rightMain ? offZ : 0f;

        float rightX = Mth.lerp(rel, cRightX, targetRightX);
        float rightY = Mth.lerp(rel, cRightY, targetRightY);
        float rightZ = Mth.lerp(rel, cRightZ, targetRightZ);
        float leftX = Mth.lerp(rel, cLeftX, targetLeftX);
        float leftY = Mth.lerp(rel, cLeftY, targetLeftY);
        float leftZ = Mth.lerp(rel, cLeftZ, targetLeftZ);
        return new ClaspPose(rightX, rightY, rightZ, leftX, leftY, leftZ, hpWeight);
    }

    /** Third person: Hollow Purple clasps both hands together in front of the chest then thrusts forward; Blue/Red points the main arm. */
    public static void thirdPerson(LivingEntity e, float partial, ModelPart rightArm, ModelPart leftArm, ModelPart head) {
        if (EaPortable.active() && EaPortable.animate(e, partial, rightArm, leftArm)) return;
        IceSlashPose.apply(e, partial, rightArm, leftArm, head);   // the ice slash's draw and cut (shares this hook: no new mixin)
        if (!(e instanceof Player p) || !holds(p) || net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(e)) return;
        Motion m = motion(e.getId(), partial);
        ClaspPose cp = thirdPersonClasp(m.clasp(), m.claspTight(), m.hpPunch(), m.now(), head.xRot, head.yRot, p.getMainArm() == HumanoidArm.RIGHT);
        if (cp.weight() >= 1e-3f) {
            float hw = cp.weight();
            rightArm.xRot = Mth.lerp(hw, rightArm.xRot, cp.rightX());
            rightArm.yRot = Mth.lerp(hw, rightArm.yRot, cp.rightY());
            rightArm.zRot = Mth.lerp(hw, rightArm.zRot, cp.rightZ());
            leftArm.xRot = Mth.lerp(hw, leftArm.xRot, cp.leftX());
            leftArm.yRot = Mth.lerp(hw, leftArm.yRot, cp.leftY());
            leftArm.zRot = Mth.lerp(hw, leftArm.zRot, cp.leftZ());
            CastPoseLock.capture(rightArm, leftArm);
            return;
        }
        double w = Math.min(1, Math.max(m.blue(), m.red()) + m.punch());
        if (w < 1e-3) return;
        ModelPart arm = p.getMainArm() == HumanoidArm.RIGHT ? rightArm : leftArm;
        float side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float aim = head.xRot - (float) (Math.PI / 2) + (float) (.35 * m.red() * (1 - m.punch()));
        arm.xRot = Mth.lerp((float) w, arm.xRot, aim);
        arm.yRot = Mth.lerp((float) w, arm.yRot, head.yRot - .1f * side);
    }
}
