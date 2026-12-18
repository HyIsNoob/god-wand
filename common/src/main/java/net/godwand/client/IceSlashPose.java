package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The world slash's body work (owner, 2026-12-06: "animation player", "rút kiếm chém ngang", a sword "vừa tầm"): where the hands, the
 * sword and its sheath are {@code t} ticks into a slash, in the caster's frame (x right, y up, z forward, from the feet), and the arm
 * pose that puts the model's hands there. The sheath forms across the front of the hips, pointing left, the left hand on it and the right
 * on the hilt; the sword is drawn and swung flat left to right in one stroke (crossing the front at SLASH_CUT), held out on the right,
 * flicked, brought back and slid home, clicking in at SLASH_CLICK. Model arms are rigid, so every hand sits at arm's length from its
 * shoulder, pointed at where it should be.
 */
public final class IceSlashPose {
    private IceSlashPose() {}

    /** The player model's shoulder (height, side) and the shoulder-to-grip length, in blocks (the model is drawn at 15/16). */
    static final double SHOULDER_Y = 1.29, SHOULDER_X = 0.293, ARM = 0.56;
    /** The blade's length (a katana's, for a two-block figure) and the sheath's. */
    static final double BLADE = 1.15, SHEATH_LEN = 1.3;
    /** From the sheath's mouth toward its tip: across the front of the hips to the left, a little down and back. */
    static final Vec3 SHEATH = new Vec3(-1.0, -0.12, -0.3).normalize();
    /** Where the right hand reaches for the hilt, and where it gets to (at arm's length): the guard sits against the sheath's mouth. */
    static final Vec3 READY = new Vec3(0.0, 0.95, 0.45), READY_HAND = reach(shoulder(true), READY);
    /** How far the left hand pulls the sheath back on the draw, so the tip is clear as the blade turns. */
    static final double SAYA_PULL = 0.68;
    /** The swing (its own time, ticks), and how far through it the blade crosses the front at SLASH_CUT. */
    static final double SWING_TICKS = 6.0, SWING_AT_CUT = 0.36;
    /** How much of the swing (eased) is the draw itself, the blade sliding out before it turns. */
    static final double DRAW = 0.22;
    /** The blade's heading round the body (degrees from forward, toward the right) as it leaves the sheath and at the end of the follow-through. */
    static final double PSI_OUT = -107.0, PSI_END = 115.0;
    /** The hand's arc round the body during the swing: centre (x), radius, and its start and end angle (degrees from forward). */
    static final double ARC_X = 0.05, ARC_R = 0.73, ARC_FROM = 36.0, ARC_TO = 110.0;
    /** The return: from ZANSHIN_END the blade is brought back round, and slid home over the last ticks before SLASH_CLICK. */
    static final double ZANSHIN_END = 34.0, SLIDE = 3.0;
    /** (owner, 2026-12-08: "cái tay player cầm kiếm bị kì cục" - held out at shoulder height both arms read as a T) the hold after the
     *  swing: the hand lowered to the hip, out to the right, the blade low and forward, the sheath kept at the left hip. */
    static final Vec3 HOLD = new Vec3(0.55, 0.72, 0.32), HOLD_BLADE = heading(70.0, -0.6);

    /**
     * The rig {@code t} ticks in: right hand (grip, at the guard), blade direction (unit), left hand, sheath mouth, how solid the sword and
     * sheath are (0..1), and how much the pose holds the arms (0..1).
     */
    public record Rig(Vec3 hand, Vec3 blade, Vec3 left, Vec3 mouth, double solid, double weight) {}

    /** The swing's ease: from rest, fastest a third of the way, then a long slowing follow-through to rest (s' = 12u(1-u)^2). */
    static double swingEase(double u) {
        u = IceDomainDraw.clamp01(u);
        return 1.0 - Math.pow(1.0 - u, 3) * (1.0 + 3.0 * u);
    }

    /** When the swing starts (ticks into the slash). */
    static double swingStart() {
        return IceDomainSequence.SLASH_CUT - SWING_AT_CUT * SWING_TICKS;
    }

    static Vec3 shoulder(boolean right) {
        return new Vec3(right ? SHOULDER_X : -SHOULDER_X, SHOULDER_Y, 0);
    }

    /** The hand at arm's length from {@code shoulder}, pointed at {@code target}. */
    static Vec3 reach(Vec3 shoulder, Vec3 target) {
        Vec3 d = target.subtract(shoulder);
        return d.lengthSqr() < 1e-6 ? shoulder.add(0, -ARM, 0) : shoulder.add(d.normalize().scale(ARM));
    }

    static Vec3 heading(double psiDeg, double y) {
        double a = Math.toRadians(psiDeg);
        return new Vec3(Math.sin(a), y, Math.cos(a)).normalize();
    }

    /** The hand's place on the swing's arc, {@code v} (0..1) of the way round. */
    static Vec3 arc(double v) {
        double a = Math.toRadians(ARC_FROM + (ARC_TO - ARC_FROM) * v);
        return new Vec3(ARC_X + ARC_R * Math.sin(a), 1.01 + 0.22 * IceDomainDraw.smooth(v), ARC_R * Math.cos(a));
    }

    /** The blade's heading {@code v} of the way round after the draw: fast out of the sheath, crossing the front at the cut, easing out. */
    static double psi(double v) {
        // 1-(1-v)^k with k chosen so the blade points straight ahead where the swing (eased) is at the cut
        double vCut = (swingEase(SWING_AT_CUT) - DRAW) / (1.0 - DRAW), share = -PSI_OUT / (PSI_END - PSI_OUT);
        double k = Math.log(1.0 - share) / Math.log(1.0 - vCut);
        return PSI_OUT + (PSI_END - PSI_OUT) * (1.0 - Math.pow(1.0 - IceDomainDraw.clamp01(v), k));
    }

    public static Rig rig(double t) {
        double click = IceDomainSequence.SLASH_CLICK, start = swingStart();
        double weight = IceDomainDraw.smooth(t / 5.0) * (1.0 - IceDomainDraw.smooth((t - click - 12.0) / 10.0));
        double solid = IceDomainDraw.smooth((t - 2.0) / 5.0) * (1.0 - IceDomainDraw.smooth((t - click - 10.0) / 12.0));
        Vec3 drawn = READY.subtract(SHEATH.scale(0.5));          // the hand as the tip leaves the mouth
        Vec3 target, blade;
        double pull;                                              // how far the left hand has pulled the sheath back (saya-biki)
        if (t < start) {
            // reaching for the hilt, then still; a thumb's push frees the blade a finger's width (koiguchi) before the draw
            double reachIn = IceDomainDraw.smooth((t - 1.0) / 6.0), push = IceDomainDraw.smooth((t - 13.0) / 2.0);
            target = new Vec3(0.34, 0.72, 0.12).lerp(READY, reachIn).subtract(SHEATH.scale(0.06 * push));
            target = target.add(0, 0.012 * Math.sin(t * 2.3) * push, 0);   // the tremble of a held breath
            blade = SHEATH;
            pull = 0;
        } else if (t < ZANSHIN_END) {
            // the draw and the swing, then held out on the right; a flick of the blade (chiburi) halfway through the hold
            double sw = swingEase((t - start) / SWING_TICKS);
            if (sw < DRAW) {
                double d = sw / DRAW;
                target = READY.subtract(SHEATH.scale(0.06)).lerp(drawn, d);
                blade = SHEATH;
                pull = d;
            } else {
                double v = (sw - DRAW) / (1.0 - DRAW);
                double flick = Math.sin(Math.PI * IceDomainDraw.clamp01((t - 28.0) / 4.0));
                target = arc(v).add(0, 0.1 * flick, 0);
                blade = heading(psi(v) + 10.0 * flick,
                        -0.115 * (1.0 - IceDomainDraw.smooth(v / 0.4)) + 0.22 * IceDomainDraw.smooth((v - 0.6) / 0.4) - 0.45 * flick);
                pull = 1.0 - 0.3 * IceDomainDraw.smooth((t - start - SWING_TICKS) / 6.0);
            }
        } else if (t < click - SLIDE) {
            // brought back round, slowly, the sheath back in place to take it
            double r = IceDomainDraw.smooth((t - ZANSHIN_END) / (click - SLIDE - ZANSHIN_END)), v = 1.0 - r;
            target = arc(v);
            blade = heading(psi(v), 0.22 * IceDomainDraw.smooth((v - 0.6) / 0.4));
            pull = 0.7 * (1.0 - r) + 0.25 * r;
        } else {
            // slid home, faster and faster, and clicked in
            double s = IceDomainDraw.clamp01((t - (click - SLIDE)) / SLIDE);
            s = s * s;
            target = t < click ? drawn.lerp(READY, s) : READY;
            blade = SHEATH;
            pull = 0.25 * (1.0 - s);
        }
        double low = IceDomainDraw.smooth((t - start - SWING_TICKS) / 7.0) * (1.0 - IceDomainDraw.smooth((t - (click - SLIDE - 6.0)) / 6.0));
        if (low > 0) {
            target = target.lerp(HOLD, low);
            blade = blade.lerp(HOLD_BLADE, low).normalize();
            pull *= 1.0 - 0.65 * low;
        }
        Vec3 hand = reach(shoulder(true), target);
        Vec3 mouth = READY_HAND.add(SHEATH.scale(0.05 + SAYA_PULL * pull));
        Vec3 left = reach(shoulder(false), mouth.add(SHEATH.scale(0.2)));
        return new Rig(hand, blade, left, mouth, solid, weight);
    }

    /** The caster-frame point {@code local} in the world, for a caster at {@code o} facing {@code fw} (flat, unit). */
    public static Vec3 world(Vec3 o, Vec3 fw, Vec3 local) {
        return o.add(-fw.z * local.x, local.y, fw.x * local.x).add(fw.scale(local.z));
    }

    /** A caster-frame direction in the world. */
    public static Vec3 worldDir(Vec3 fw, Vec3 local) {
        return new Vec3(-fw.z * local.x + fw.x * local.z, local.y, fw.x * local.x + fw.z * local.z);
    }

    /** Set while the model being drawn now (posed just before its held items) is a caster holding the ice sword. */
    private static boolean hideHeld;

    /** True while the held wand should not be drawn in the hands of the figure being rendered: it holds the ice sword. */
    public static boolean hidesHeld() {
        return hideHeld;
    }

    /** Poses the slashing caster's arms (from BlueRedHand.thirdPerson's hook, which every version already has). */
    public static void apply(LivingEntity e, float partial, ModelPart rightArm, ModelPart leftArm, ModelPart head) {
        hideHeld = false;
        var level = Minecraft.getInstance().level;
        if (level == null || net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(e)) return;
        IceDomainCinematic.Slash sl = null;
        for (var s : IceDomainCinematic.slashes()) if (s.casterId() == e.getId() && (sl == null || s.startedAt() > sl.startedAt())) sl = s;
        if (sl == null) return;
        double t = IceDomainCinematic.steadyAge(sl.startedAt(), partial);
        Rig rig = rig(t);
        float w = (float) rig.weight();
        if (w <= 1e-3) return;
        hideHeld = rig.solid() > 0.2;
        // the slash's heading in the body's frame (yaw turns right as it grows; facing = (-sin yaw, cos yaw))
        double body = Math.toRadians(Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)), heading = Math.atan2(-sl.fx(), sl.fz());
        double rel = heading - body;
        point(rightArm, toBody(rig.hand().subtract(shoulder(true)), rel), w);
        point(leftArm, toBody(rig.left().subtract(shoulder(false)), rel), w);
        // eyes down on the hilt while readying, up for the cut
        double ready = IceDomainDraw.smooth((t - 6.0) / 5.0) * (1.0 - IceDomainDraw.smooth((t - swingStart() + 1.0) / 1.0));
        head.xRot += (float) (0.3 * ready * w);
        CastPoseLock.capture(rightArm, leftArm, head);
    }

    static Vec3 toBody(Vec3 v, double rel) {
        double c = Math.cos(rel), s = Math.sin(rel);
        return new Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
    }

    /** Points a model arm (hanging along +y in model space; x is the player's left, z their back) along {@code d} (right, up, forward). */
    static void point(ModelPart arm, Vec3 d, float w) {
        Vec3 n = d.normalize();
        float pitch = (float) -Math.acos(Mth.clamp(-n.y, -1.0, 1.0));
        float yaw = (float) Math.atan2(n.x, n.z);
        arm.xRot = Mth.lerp(w, arm.xRot, pitch);
        arm.yRot = Mth.lerp(w, arm.yRot, yaw);
        arm.zRot = Mth.lerp(w, arm.zRot, 0f);
    }
}
