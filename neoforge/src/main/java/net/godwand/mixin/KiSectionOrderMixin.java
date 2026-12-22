package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Build the crater walls before the forest that enters the wide shot. The queue is sorted by this distance. */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection")
abstract class KiSectionOrderMixin {
    @Shadow private AABB bb;

    @Inject(method = "getDistToPlayerSqr", at = @At("RETURN"), cancellable = true, require = 0)
    private void godwand$craterFirst(CallbackInfoReturnable<Double> result) {
        // Worker threads sort too. The client thread may clear the field in between.
        var crater = KiClient.opening;
        if (crater != null) result.setReturnValue(crater.rank(bb.getCenter(), result.getReturnValue()));
    }
}
