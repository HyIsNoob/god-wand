package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.server.level.ServerLevel.class)
abstract class HorizonLevelMixin {
    @Inject(method="tickNonPassenger",at=@At("HEAD"),cancellable=true)
    private void godwand$check(Entity entity,CallbackInfo ci){
        if(VoidDomain.before(entity))ci.cancel();
    }
}
