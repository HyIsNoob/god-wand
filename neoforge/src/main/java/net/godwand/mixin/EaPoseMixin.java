package net.godwand.mixin;

import net.godwand.neoforge.client.enuma.EaCinema;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerModel.class,priority=2100)
abstract class EaPoseMixin {
    @org.spongepowered.asm.mixin.Unique private boolean enuma$stepping;
    @org.spongepowered.asm.mixin.Unique private float enuma$flutter;

    // Vanilla calls renderCloak after its own 180 degree yaw. Apply the torso
    // offset in that basis and preserve the normal cape swing and texture.
    @Inject(method="renderCloak", at=@At("HEAD"))
    private void enuma$cloak(com.mojang.blaze3d.vertex.PoseStack poses, com.mojang.blaze3d.vertex.VertexConsumer buf,
                             int light, int overlay, CallbackInfo ci) {
        if (!enuma$stepping) return;
        var body=((PlayerModel<?>)(Object)this).body;
        poses.pushPose();
        poses.translate(-body.x/16f,body.y/16f,-body.z/16f);
        poses.mulPose(new org.joml.Quaternionf().rotationZYX(-body.zRot,body.yRot,-body.xRot-enuma$flutter));
    }

    @Inject(method="renderCloak", at=@At("RETURN"))
    private void enuma$cloakEnd(com.mojang.blaze3d.vertex.PoseStack poses, com.mojang.blaze3d.vertex.VertexConsumer buf,
                                int light, int overlay, CallbackInfo ci) {
        if (enuma$stepping) poses.popPose();
    }
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void enuma$restore(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        if(!enuma$stepping) return;
        var m=(PlayerModel<?>)(Object)this;
        m.body.y=m.head.y=0;
        m.body.z=m.head.z=m.leftArm.z=m.rightArm.z=m.leftLeg.z=m.rightLeg.z=0;
        m.leftLeg.x=1.9f;
        m.rightLeg.x=-1.9f;
        m.leftLeg.y=m.rightLeg.y=12;
        enuma$stepping=false;
    }

    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void enuma$arms(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        enuma$flutter=EaCinema.cape(entity,time-entity.tickCount);
        enuma$stepping=EaCinema.pose((PlayerModel<?>)(Object)this,entity,time-entity.tickCount);
    }
}
