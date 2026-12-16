package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.world.entity.LivingEntity.class)
abstract class HorizonKnockbackMixin {
    @Inject(method="knockback",at=@At("HEAD"),cancellable=true)
    private void godwand$guard(CallbackInfo ci){
        if(net.godwand.neoforge.crimson.CrimsonServer.preventImpulse((net.minecraft.world.entity.LivingEntity)(Object)this))ci.cancel();
    }
}
