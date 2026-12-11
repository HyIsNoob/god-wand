package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 1.20.1 ThrowableProjectile.tick() subtracts getGravity() inline instead of calling Entity.applyGravity(): scale by f^2 under the slowed dome. */
@Mixin(ThrowableProjectile.class)
public abstract class IceTimeThrowableMixin {
    @Shadow protected abstract float getGravity();

    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ThrowableProjectile;getGravity()F"))
    private float godwand$iceTimeThrowableGravity(ThrowableProjectile self) {
        float g = this.getGravity();
        double raw = IceTimeDome.factor(self);
        if (raw > 0.0 && raw < 1.0) {
            double f = Math.max(0.02, raw);
            return (float) (g * f * f);
        }
        return g;
    }
}
