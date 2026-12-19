package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

/** 1.20.1 ThrowableProjectile.tick() subtracts getGravity() inline instead of calling Entity.applyGravity(): scale by f^2 under the slowed dome. */
@Mixin(ThrowableProjectile.class)
public abstract class IceTimeThrowableMixin {
    // Preserve other gravity modifiers, including Legends perception.
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ThrowableProjectile;getGravity()F"))
    private float godwand$iceTimeThrowableGravity(float g) {
        return IceTimeDome.throwableGravity(g, IceTimeDome.factor((ThrowableProjectile) (Object) this));
    }
}
