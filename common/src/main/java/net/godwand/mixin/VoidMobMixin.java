package net.godwand.mixin;

import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class VoidMobMixin {
    // Keep normal damage, death and effect clocks. Stop only navigation, goals and AI.
    @Inject(method="serverAiStep",at=@At("HEAD"),cancellable=true)
    private void godwand$stasis(CallbackInfo ci){
        if(VoidDomain.locked((Mob)(Object)this))ci.cancel();
    }
}
