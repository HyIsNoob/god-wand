package net.godwand.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Give vanilla and replacement cloud renderers the same per-view cloud mode. */
@Mixin(Options.class)
abstract class DomainCloudStatusMixin {
    @Inject(method = "getCloudsType", at = @At("RETURN"), cancellable = true)
    private void godwand$hideDomainClouds(CallbackInfoReturnable<CloudStatus> result) {
        // The video option is read separately and remains untouched.
        if (result.getReturnValue() != CloudStatus.OFF && RenderSystem.isOnRenderThread()
                && (VoidClient.hidesWorldClouds() || CrimsonClient.hidesWorldClouds())) {
            result.setReturnValue(CloudStatus.OFF);
        }
    }
}
