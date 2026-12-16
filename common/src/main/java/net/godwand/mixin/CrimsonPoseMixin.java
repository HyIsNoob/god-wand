package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerModel.class,priority=2100)
abstract class CrimsonPoseMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void crimson$arms(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        CrimsonClient.pose((PlayerModel<?>)(Object)this,entity,time-entity.tickCount);
    }
}
