package net.godwand.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ice Domain's held time: a thing under a closed dome skips the ticks its slowed clock does not let through. */
@Mixin(ServerLevel.class)
public abstract class IceTimeServerMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void godwand$iceTime(Entity entity, CallbackInfo ci) {
        if (net.godwand.skill.IceDomainManager.timeHeld(entity)) ci.cancel();
    }

    @Inject(method = "addFreshEntity", at = @At("HEAD"))
    private void godwand$iceTimeSpawn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof net.godwand.skill.IceTimeDome.Paced p) p.godwand$pace();
    }
}
