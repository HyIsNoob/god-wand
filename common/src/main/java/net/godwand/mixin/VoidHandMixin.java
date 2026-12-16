package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerModel.class,priority=2100)
abstract class VoidHandMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void godwand$voidPalm(LivingEntity entity,float walk,float stride,float time,float yaw,float pitch,CallbackInfo ci){
        VoidClient.pose((PlayerModel<?>)(Object)this,entity,time-entity.tickCount);
    }
}
