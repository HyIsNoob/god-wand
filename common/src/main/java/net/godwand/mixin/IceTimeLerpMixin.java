package net.godwand.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (owner, 2026-12-09: arrows "lag back" in slowed time) a projectile or item under the dome moves itself on this client on the same beat as on
 * the server; the server's position for it, a tick apart from ours, would snap it back. Ignored while time there is slowed.
 */
@Mixin({Entity.class, AbstractArrow.class})
public abstract class IceTimeLerpMixin {
    @Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true)
    private void godwand$iceTime(double x, double y, double z, float yaw, float pitch, int steps, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.timeSlowed((Entity) (Object) this)) ci.cancel();
    }
}
