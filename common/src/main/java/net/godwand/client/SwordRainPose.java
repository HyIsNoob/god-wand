package net.godwand.client;

import net.godwand.client.GatePose.Joints;
import net.godwand.client.SwordRainRenderer.Frame;
import net.minecraft.client.model.geom.ModelPart;

import static net.godwand.skill.SwordRainSequence.*;

/** The caster's performance in Sword Rain (owner's script, 2026-11-22): arms loose while rising; flung wide with the head thrown back at the summon, the
 *  pose of someone who cannot lose; held a little lower while waiting, still looking up; both arms thrown down and the head bowed at the command. */
public final class SwordRainPose {
    private SwordRainPose() {}

    static final Joints HANG = new Joints(-.12f, 0, .22f, -.12f, 0, -.22f, 0),
            SPREAD = new Joints(-.3f, 0, 1.9f, -.3f, 0, -1.9f, -.65f),
            WAITING = new Joints(-.25f, 0, 1.45f, -.25f, 0, -1.45f, -.28f),
            COMMAND = new Joints(-.85f, 0, .3f, -.85f, 0, -.3f, .6f);

    /** Joints of {@code f} at its moment: each move eases in and lands with a small overshoot (GatePose's heavy ease). */
    static Joints joints(Frame f) {
        double a = f.age(), c = f.attackAge();
        if (c >= 0) {
            if (c >= FINISH_TO) return COMMAND.mix(HANG, GatePose.sm(c, FINISH_TO, FINISH_TO + 20));
            if (c < A3) return WAITING.mix(COMMAND, GatePose.heavy(c, 0, 6));
            return COMMAND.mix(WAITING, GatePose.sm(c, A3, A3 + 25));
        }
        if (a < B2) return HANG;
        if (a < BUILD_TICKS) return HANG.mix(SPREAD, GatePose.heavy(a, B2, BANG + 4));
        return SPREAD.mix(WAITING, GatePose.sm(a, BUILD_TICKS, BUILD_TICKS + 12));
    }

    public static boolean apply(int casterId, float partial, ModelPart rightArm, ModelPart leftArm, ModelPart body, ModelPart head) {
        Frame f = SwordRainRenderer.frame(casterId, partial);
        if (f == null || f.age() < 0) return false;
        Joints j = joints(f);
        rightArm.xRot = j.rp(); rightArm.yRot = j.ry(); rightArm.zRot = j.rr();
        leftArm.xRot = j.lp(); leftArm.yRot = j.ly(); leftArm.zRot = j.lr();
        head.xRot = j.head(); head.yRot = 0; head.zRot = 0;
        body.yRot = 0;
        CastPoseLock.capture(rightArm, leftArm, body, head);
        return true;
    }
}
