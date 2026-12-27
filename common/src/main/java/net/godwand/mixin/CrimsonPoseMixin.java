package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.PartPose;
import net.godwand.neoforge.client.crimson.KiClient;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerModel.class,priority=2100)
abstract class CrimsonPoseMixin {
    @org.spongepowered.asm.mixin.Unique private boolean eaPort$stepping;
    @org.spongepowered.asm.mixin.Unique private float eaPort$flutter;
    @org.spongepowered.asm.mixin.Unique private boolean eaPort$ki;

    // Vanilla calls renderCloak after its own 180 degree yaw. Apply the torso
    // offset in that basis and preserve the normal cape swing and texture.
    @Inject(method="renderCloak", at=@At("HEAD"))
    private void eaPort$cloak(com.mojang.blaze3d.vertex.PoseStack poses, com.mojang.blaze3d.vertex.VertexConsumer buf,
                             int light, int overlay, CallbackInfo ci) {
        if (!eaPort$stepping) return;
        var body=((PlayerModel<?>)(Object)this).body;
        poses.pushPose();
        poses.translate(-body.x/16f,body.y/16f,-body.z/16f);
        // It hangs a little behind the neck, and that point has to swing with a deep bow.
        if (eaPort$ki) poses.translate(0,0,.125f);
        poses.mulPose(new org.joml.Quaternionf().rotationZYX(-body.zRot,body.yRot,-body.xRot-eaPort$flutter));
        if (eaPort$ki) poses.translate(0,0,-.125f);
    }

    @Inject(method="renderCloak", at=@At("RETURN"))
    private void eaPort$cloakEnd(com.mojang.blaze3d.vertex.PoseStack poses, com.mojang.blaze3d.vertex.VertexConsumer buf,
                                int light, int overlay, CallbackInfo ci) {
        if (eaPort$stepping) poses.popPose();
    }

    // Vanilla reuses the model and does not reset every pivot in setupAnim.
    @Unique private PartPose[] godwand$beforeSlip;

    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void godwand$clearSlip(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        var poses = godwand$beforeSlip;
        if (poses == null) return;
        var m = (PlayerModel<?>)(Object)this;
        m.body.loadPose(poses[0]);
        m.head.loadPose(poses[1]);
        m.leftArm.loadPose(poses[2]);
        m.rightArm.loadPose(poses[3]);
        m.leftLeg.loadPose(poses[4]);
        m.rightLeg.loadPose(poses[5]);
        godwand$beforeSlip = null;
    }

    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void crimson$arms(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        eaPort$flutter = net.godwand.client.EaPortable.cape(entity, time - entity.tickCount);
        var m = (PlayerModel<?>)(Object)this;
        float pt = time-entity.tickCount;
        float ki = KiClient.cape(entity, pt);
        eaPort$ki = ki >= 0;
        if (eaPort$ki) eaPort$flutter = ki;
        eaPort$stepping = eaPort$flutter > 0 || eaPort$ki;
        if (KiClient.dodging(entity,pt)) {
            godwand$beforeSlip = new PartPose[]{m.body.storePose(),m.head.storePose(),
                    m.leftArm.storePose(),m.rightArm.storePose(),m.leftLeg.storePose(),m.rightLeg.storePose()};
        }
        CrimsonClient.pose(m,entity,pt);
        // Vanilla lifts the cloak by speed as if he stood upright. Lying flat, that stood it up over his head.
        float flat = net.godwand.client.BlockDominionPose.glideWeight(entity.getId(), pt);
        if (flat > 0 && entity instanceof net.minecraft.world.entity.player.Player p) {
            p.xCloakO += (p.xo - p.xCloakO) * flat; p.xCloak += (p.getX() - p.xCloak) * flat;
            p.yCloakO += (p.yo - p.yCloakO) * flat; p.yCloak += (p.getY() - p.yCloak) * flat;
            p.zCloakO += (p.zo - p.zCloakO) * flat; p.zCloak += (p.getZ() - p.zCloak) * flat;
        }
    }
}
