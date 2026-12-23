package net.godwand.neoforge.client.enuma;

import net.godwand.client.enuma.EaFrame;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;
import static net.godwand.client.enuma.EaMotion.*;
import static net.godwand.client.enuma.Timing.ease;

/** The world mesh follows the actual sleeve, including the slim hand offset. */
final class EaActor {
    private static PlayerModel<AbstractClientPlayer> slim, wide, insert;
    static void reload() { slim = wide = insert = null; }

    // The arm braces while the three cylinders engage. Server release is unchanged.
    static double lift(EaFrame f) { return LIFT.at(f.raw-64); }
    // Solemn guard after the draw: the blade upright before the face.
    static double guard(EaFrame f) { return ease(92,103,f.raw)*(1-ease(208,228,f.raw)); }
    static double strike(EaFrame f) { return f.swing; }

    static int side(LivingEntity player) {
        return player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
    }

    // In model space the arm points along +Y and the front is -Z.
    // Aim each rigid Minecraft sleeve at its own point on the handle.
    private static void reach(net.minecraft.client.model.geom.ModelPart arm, Vec3 end, double weight) {
        double dx=end.x-arm.x, dy=end.y-arm.y, dz=end.z-arm.z;
        arm.xRot+=(float)(weight*(-atan2(hypot(dx,dz),dy)-arm.xRot));
        arm.yRot+=(float)(weight*(atan2(-dx,-dz)-arm.yRot));
        arm.zRot*=(float)(1-weight);
    }

    static double lock(double a) {
        return ease(104,105.25,a)-1.24*ease(105.25,107.6,a)+.24*ease(107.6,110.2,a);
    }

    static double hilt(double a) {
        return -.37+1.45*ease(23,49,a)-.066*ease(74,84,a)+.80*ease(84,97,a);
    }

    static void pose(PlayerModel<?> model, LivingEntity player, EaFrame f, float partial) {
        int sign = side(player);
        var arm = sign > 0 ? model.rightArm : model.leftArm;
        var free = sign > 0 ? model.leftArm : model.rightArm;
        double t = f.heldAge;
        double weight = ease(0, 5, t) * (1 - ease(1, 12, f.cancel)) * (1 - ease(109+net.godwand.enuma.EaView.HOLD_TICKS, 120+net.godwand.enuma.EaView.HOLD_TICKS, f.release));
        double draw = ease(58, 77, f.raw);
        double swing = ARM.at(f.windup);
        double lift = lift(f);
        double pitch = asin(clamp(-f.z.y, -1., 1.));
        double bodyYaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        double relative = atan2(-f.z.x, f.z.z) - bodyYaw;
        // Resolve the grip into a planted stance before the storm builds.
        // From here only the sword arm descends. No lunge or anticipation.
        double a=f.raw;
        double reach=sin(PI*draw), take=exp(-abs(a-86)*.24)*sin((a-86)*.84);
        double settle=ease(95,106,a);
        double bend=.05*LOAD.at(a)+.085*reach;
        // Advance the sword shoulder, leaving the hips and free arm quiet.
        double seat=ease(8,16.8,f.windup)*(1-f.lower);
        double recoil=seat*spring(f.windup-RESUME,.39,1.04);
        double torso=sign*(.26*draw*(1-ease(95,106,a))-.195*seat+.083*recoil);
        double roll=sign*.045*reach;
        double raised=-.18-1.15*draw-1.62*lift-.17*take;
        // The hand sits just below the shoulder. The wrist levels Ea independently.
        double x=raised+(-PI/2+pitch-raised)*swing+.128*seat*cos(pitch)-.054*recoil;
        x+=(-.19-x)*f.lower;
        arm.xRot+=(float)(weight*(x-arm.xRot));
        arm.yRot+=(float)(weight*(sign*(.18+.22*reach)*(1-settle)
                -swing*(1-f.lower)*sin(relative)-arm.yRot));
        arm.zRot+=(float)(weight*(sign*((.13+.18*reach)*(1-settle)-.24*lift*(1-swing)*(1-f.lower)-.068*seat)-arm.zRot));
        free.xRot+=(float)(weight*(.09+.12*reach+.045*lift+.055*seat-free.xRot));
        free.yRot+=(float)(weight*(sign*.08*reach-free.yRot));
        free.zRot+=(float)(weight*(-sign*(.11+.05*lift)-free.zRot));
        model.body.yRot=(float)(torso*weight);
        model.body.xRot+=(float)(weight*(bend-model.body.xRot));
        model.body.zRot=(float)(weight*roll);
        model.head.xRot+=(float)(weight*((.58*(1-draw)-.12*lift-model.head.xRot)
                *(1-ease(70,97,t))));
        model.head.zRot=(float)(weight*roll*.43);
        model.leftArm.x=(float)(5*cos(torso*weight));
        model.leftArm.z=(float)(-5*sin(torso*weight));
        model.leftArm.y=(float)(2+4.5*roll*weight);
        model.rightArm.y=(float)(2-4.5*roll*weight);
        model.rightArm.x=-model.leftArm.x;
        model.rightArm.z=-model.leftArm.z;
        float split=(float)(weight*.079);
        model.leftLeg.xRot*=1-weight;
        model.rightLeg.xRot*=1-weight;
        model.leftLeg.zRot=-split;
        model.rightLeg.zRot=split;
        model.leftLeg.yRot=(float)(.19*torso*weight);
        model.rightLeg.yRot=(float)(.31*torso*weight);
        if(a<106) {
            double plant=(1-ease(92,103,a))*weight;
            double stride=STEP.at(a);
            double step=sin(2*PI*stride)*sin(PI*stride);
            double retreat=14.4*(1-stride)*ease(7,15,a)*weight;
            float sink=(float)(weight*(1.21*LOAD.at(a)+.58*step*step));
            model.body.y+=sink;
            model.head.y+=sink;
            model.leftArm.y+=sink;
            model.rightArm.y+=sink;
            model.body.z=model.head.z=(float)retreat;
            model.leftArm.z+=retreat;
            model.rightArm.z+=retreat;
            model.leftLeg.xRot+=.61*step;
            model.rightLeg.xRot-=.61*step;
            model.leftArm.xRot-=.38*step;
            model.rightArm.xRot+=.38*step;
            model.body.yRot*=1-plant;
            model.body.zRot*=1-plant;
            model.head.xRot+=(float)(plant*(.34-model.head.xRot));
            double contact=ease(51,71,a)*plant;
            arm.z*=1-contact;
            // Origin of the player model is 1.501 blocks above the feet.
            Vec3 relativeHilt=f.cast.pedestal().subtract(player.getPosition(partial))
                    .add(0,hilt(a),0).yRot((float)bodyYaw);
            Vec3 handle=new Vec3(relativeHilt.x*16,(1.501-relativeHilt.y)*16,-relativeHilt.z*16);
            reach(arm,handle,weight*ease(55,69,a)*(1-ease(94,103,a)));
        }
        double guard=guard(f)*weight;
        if(guard>0) {
            // Keep the wrist on its own side of the chest. The other arm stays at rest.
            Vec3 chin=new Vec3(-3.4*sign,3.0,-9.4);
            reach(arm,chin,guard);
            model.head.xRot+=(float)(guard*(.04-model.head.xRot));
        }
        // The torso pivots at the collar. Seat the legs on its transformed
        // lower edge, including the sideways offset at full extension.
        var hipPivot = new org.joml.Vector3f(0,12,0)
                .rotateX(model.body.xRot).rotateY(model.body.yRot).rotateZ(model.body.zRot);
        model.leftLeg.z=model.rightLeg.z=model.body.z+hipPivot.z;
        model.leftLeg.x+=hipPivot.x;
        model.rightLeg.x+=hipPivot.x;
        model.leftLeg.y+=hipPivot.y-12;
        model.rightLeg.y+=hipPivot.y-12;
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
    }

    // A tight shot can cull the caster's bounding box while Ea is still on screen.
    // Rebuild just the upright grip using the same pose and vanilla player transform.
    static Vec3 insertGrip(LivingEntity player, EaFrame frame, float partial, Vec3 camera) {
        if (insert == null) insert = new PlayerModel<>(Minecraft.getInstance().getEntityModels()
                .bakeLayer(ModelLayers.PLAYER), false);
        pose(insert, player, frame, partial);
        // Vanilla draws a crouching player two pixels lower.
        Vec3 base = EaCinema.feet(player, partial).subtract(camera).add(0, player.isCrouching() ? -.125 * player.getScale() : 0, 0);
        var stack = new PoseStack();
        stack.translate(base.x, base.y, base.z);
        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - yaw));
        // The arm is a player's. Fit it to the height of a mob that casts.
        float size = player instanceof net.minecraft.world.entity.player.Player ? player.getScale() : player.getBbHeight() / 1.8f;
        float scale = .9375f * size;
        stack.scale(-scale, -scale, scale);
        stack.translate(0, -1.501, 0);
        return EaCinema.handPosition(insert, player, stack);
    }

    static Matrix4f world(EaFrame f, LivingEntity player, float partial, Vec3 grip, Matrix4f view) {
        double yaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        double aimYaw = abs(f.z.y) > .9999 ? yaw : atan2(-f.z.x, f.z.z);
        double twist = atan2(sin(aimYaw - yaw), cos(aimYaw - yaw));
        double draw = ease(10, 29, f.heldAge);
        double swing = strike(f);
        double tilt = 2.97 - draw * 2.37 - .60 * lift(f);
        double lean = .10 + .47 * sin(PI * draw) - .1 * lift(f);
        // Pivot about the grip only once the tip is free of the floor.
        // The wrist and the guard finish their arcs at the same instant.
        if (f.raw < 103) {
            Vec3 fixed=f.gate.add(0,hilt(f.raw),0);
            grip=fixed.lerp(grip,ease(94,103,f.raw));
        }
        double guard=guard(f);
        if(f.raw<104) {
            tilt=PI*(1-ease(89,104,f.raw));
            lean=0;
        } else {
            tilt*=1-guard;
        }
        // Short detent on the spindle, then settle without rotating the grip off its pivot.
        tilt+=.065*lock(f.raw);
        lean *= 1-guard;
        tilt += (acos(clamp(f.z.y, -1., 1.)) - tilt) * swing;
        tilt = tilt * (1 - f.lower) + 2.45 * f.lower;
        return new Matrix4f(view).translate((float)grip.x, (float)grip.y, (float)grip.z)
                .rotateY((float)(-yaw - twist * swing))
                .rotateX((float)tilt).rotateZ((float)(side(player) * lean * (1 - swing)))
                .rotateY((float)(-side(player) * (.67-.36*swing))).scale(.94f);
    }

    // Camera-space hand with the same local grip at (0,0,0). The shoulder trails
    // the wrist. Bake a separate model so vanilla and other mods never inherit a pose.
    static Matrix4f firstPerson(AbstractClientPlayer p, EaFrame f, float fovScale, boolean drawArm) {
        int sign = side(p);
        double draw = ease(6, 34, f.heldAge);
        double up = lift(f);
        double forward = strike(f);

        double x = .49 + .11 * sin(PI * draw) + .153 * up + .04 * forward;
        double y = -.91 + .49 * draw - .162 * up - .028 * forward - .28 * f.lower;
        double z = -.72 - .24 * draw - .34 * up + .39 * forward;
        double hold=ease(260,279,f.raw)*(1-ease(0,8,f.windup));
        x+=hold*(.115+.009*sin(f.age*.14));
        y+=hold*(-.093+.014*sin(f.age*.21));
        z-=hold*.09;
        double tilt = 2.86 - 2.54 * draw - .09 * up + 1.38 * forward + .63 * f.lower;
        var grip = new Matrix4f().scale(fovScale, fovScale, 1)
                .translate((float)(sign * x), (float)y, (float)z);
        if (drawArm && !p.isInvisible()) arm(p, grip, sign, f);
        // Match the held item roll in camera space, keeping the guard clear of the wrist.
        return grip.rotateY((float)(sign * (.06 + .21 * forward)))
                .rotateX((float)-tilt).rotateZ((float)(sign * (.21 - .16 * forward - .12*hold)))
                .rotateY((float)(sign * 2.92))
                .scale((float)(.83 + .04 * up * (1 - forward)));
    }

    private static void arm(AbstractClientPlayer player, Matrix4f grip, int sign, EaFrame f) {
        var mc = Minecraft.getInstance();
        boolean narrow = player.getSkin().model() == PlayerSkin.Model.SLIM;
        if (narrow && slim == null) slim = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
        if (!narrow && wide == null) wide = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        var model = narrow ? slim : wide;
        var arm = sign > 0 ? model.rightArm : model.leftArm;
        var sleeve = sign > 0 ? model.rightSleeve : model.leftSleeve;
        arm.setPos(0, 0, 0);
        sleeve.setPos(0, 0, 0);
        var stack = new PoseStack();
        // Model +Y points down the arm toward the grip.
        stack.mulPose(new Matrix4f(grip).rotateY((float)(sign * .43)).rotateX(-1.07f)
                .rotateZ((float)(sign * .10)).translate(sign * (narrow ? .03125f : .0625f), -.50f, 0));
        var type = RenderType.entityTranslucent(player.getSkin().texture());
        var src = mc.renderBuffers().bufferSource();
        var buf = src.getBuffer(type);
        int red = (int)(42 * f.power * f.opacity);
        int tint = 0xffff0000 | (255 - red) << 8 | (255 - red);
        arm.render(stack, buf, 0xf000f0, OverlayTexture.NO_OVERLAY, tint);
        if (player.isModelPartShown(sign > 0 ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE))
            sleeve.render(stack, buf, 0xf000f0, OverlayTexture.NO_OVERLAY, tint);
        src.endBatch(type);
    }
}
