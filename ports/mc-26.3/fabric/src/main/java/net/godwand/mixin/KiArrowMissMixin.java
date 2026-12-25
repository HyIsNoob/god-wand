package net.godwand.mixin;

import net.godwand.fabric.DomainEvents;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** An arrow stops at whatever it finds before the hit is judged, so a dodged body must leave the list. */
@Mixin(AbstractArrow.class)
abstract class KiArrowMissMixin {
    @Inject(method = "findHitEntities", at = @At("RETURN"), cancellable = true)
    private void godwand$miss(Vec3 from, Vec3 to, CallbackInfoReturnable<Collection<EntityHitResult>> cir) {
        var hits = cir.getReturnValue();
        if (!hits.isEmpty())
            cir.setReturnValue(hits.stream().filter(hit -> !DomainEvents.dodged((AbstractArrow)(Object)this, hit.getEntity())).toList());
    }
}
