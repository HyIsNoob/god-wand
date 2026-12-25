package net.godwand.mixin;

import net.godwand.fabric.DomainEvents;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dodged projectile flies on. Fabric has no impact event to cancel. */
@Mixin(Projectile.class)
abstract class KiProjectileMixin {
    @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
    private void godwand$miss(HitResult result, CallbackInfoReturnable<ProjectileDeflection> cir) {
        if (result instanceof EntityHitResult hit && DomainEvents.dodged((Projectile)(Object)this, hit.getEntity()))
            cir.setReturnValue(ProjectileDeflection.NONE);
    }
}
