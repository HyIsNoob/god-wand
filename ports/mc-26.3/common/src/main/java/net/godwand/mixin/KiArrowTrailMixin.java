package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client trail only. The server arrow keeps its critical damage. */
@Mixin(AbstractArrow.class)
abstract class KiArrowTrailMixin {
    @Inject(method = "isCritArrow", at = @At("RETURN"), cancellable = true)
    private void godwand$cleanDodge(CallbackInfoReturnable<Boolean> result) {
        var arrow = (AbstractArrow)(Object)this;
        if (result.getReturnValue() && arrow.level().isClientSide() && KiClient.slipping(arrow)) result.setReturnValue(false);
    }
}
