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
            /** Arms folded across the chest while rising (owner, 2026-11-23); the arm cubes cannot bend, so each reaches across in front. */
            /* Rising (owner, 2026-11-23: the crossed arms did not read): arms held down and out from the body, a little back, palms to the ground, chin up. */
            CROSSED = new Joints(.35f, 0, .55f, .35f, 0, -.55f, -.2f),
            /** Arms thrown up and out, head back. */
            RAISED = new Joints(-.25f, 0, 2.45f, -.25f, 0, -2.45f, -.6f),
            SPREAD = new Joints(-.3f, 0, 1.9f, -.3f, 0, -1.9f, -.45f),
            /** Holding (owner, 2026-11-23): the left arm hanging loose, the right raised straight up (not out to the side), looking down at the creatures. */
            WAITING = new Joints(-3.05f, 0, .08f, -.06f, 0, -.12f, .5f),
            /** The command: the raised arm slammed down across the body, a hard diagonal. */
            COMMAND = new Joints(-.55f, .45f, -.35f, -.1f, 0, -.15f, .6f);

    /** Joints of {@code f} at its moment: each move eases in and lands with a small overshoot (GatePose's heavy ease). */
    static Joints joints(Frame f) {
        double a = f.age(), c = f.attackAge();
        if (c >= 0) {
            if (c >= FINISH_TO) return COMMAND.mix(HANG, GatePose.sm(c, FINISH_TO, FINISH_TO + 20));
            if (c < A3) return WAITING.mix(COMMAND, GatePose.heavy(c, 0, 4));
            return COMMAND.mix(WAITING, GatePose.sm(c, A3, A3 + 25));
        }
        if (a < BANG - 6) return HANG.mix(CROSSED, GatePose.sm(a, 0, 20));
        if (a < B4) return CROSSED.mix(RAISED, GatePose.heavy(a, BANG - 6, BANG + 2));
        if (a < B5) return RAISED.mix(SPREAD, GatePose.sm(a, B4, B4 + 20));
        return SPREAD.mix(WAITING, GatePose.sm(a, B5, B5 + 20));
    }

    public static boolean apply(int casterId, float partial, ModelPart rightArm, ModelPart leftArm, ModelPart body, ModelPart head) {
        if (BlockDominionPose.shouldOverrideCutscenePose(casterId)) return false;
        if (net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPoseById(casterId)) return false;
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
