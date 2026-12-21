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
        var m = (PlayerModel<?>)(Object)this;
        float pt = time-entity.tickCount;
        if (KiClient.dodging(entity,pt)) {
            godwand$beforeSlip = new PartPose[]{m.body.storePose(),m.head.storePose(),
                    m.leftArm.storePose(),m.rightArm.storePose(),m.leftLeg.storePose(),m.rightLeg.storePose()};
        }
        CrimsonClient.pose(m,entity,pt);
    }
}
