package net.godwand.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The client's side of Ice Domain's held time: the same ticks skipped, so animations and client motion hold too. */
@Mixin(ClientLevel.class)
public abstract class IceTimeClientMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void godwand$iceTime(Entity entity, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.timeHeld(entity)) {
            if (entity instanceof net.minecraft.world.entity.projectile.Projectile && entity.tickCount < 2) entity.tickCount = 2;
            ci.cancel();
        }
    }
}
