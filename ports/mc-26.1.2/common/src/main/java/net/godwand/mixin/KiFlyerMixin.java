package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fast flight outruns the terrain builder, and vanilla hides whoever is inside a section it has not built. */
@Mixin(LevelRenderer.class)
abstract class KiFlyerMixin {
    @Inject(method = "isSectionCompiledAndVisible", at = @At("HEAD"), cancellable = true)
    private void godwand$keepFlyer(BlockPos pos, long now, CallbackInfoReturnable<Boolean> cir) {
        if (KiClient.outruns(pos)) cir.setReturnValue(true);
    }
}
