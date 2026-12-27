package net.godwand.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.godwand.fabric.DomainEvents;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A dodged projectile flies on. Fabric has no impact event to cancel, and every kind of projectile judges its own hit. */
@Mixin(FireworkRocketEntity.class)
abstract class KiRocketMissMixin {
    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/FireworkRocketEntity;onHit(Lnet/minecraft/world/phys/HitResult;)V"))
    private boolean godwand$miss(FireworkRocketEntity shot, HitResult result) {
        return !(result instanceof EntityHitResult hit) || !DomainEvents.dodged(shot, hit.getEntity());
    }
}
