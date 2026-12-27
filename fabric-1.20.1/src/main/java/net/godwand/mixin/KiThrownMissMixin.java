package net.godwand.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.godwand.fabric.DomainEvents;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A dodged projectile flies on. Fabric has no impact event to cancel, and every kind of projectile judges its own hit. */
@Mixin(ThrowableProjectile.class)
abstract class KiThrownMissMixin {
    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ThrowableProjectile;onHit(Lnet/minecraft/world/phys/HitResult;)V"))
    private boolean godwand$miss(ThrowableProjectile shot, HitResult result) {
        return !(result instanceof EntityHitResult hit) || !DomainEvents.dodged(shot, hit.getEntity());
    }
}
