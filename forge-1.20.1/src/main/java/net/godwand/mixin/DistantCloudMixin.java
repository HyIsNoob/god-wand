package net.godwand.mixin;

import net.godwand.client.IceDomainCinematic;
import net.godwand.client.SilentGateRenderer;
import net.godwand.client.SwordRainRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** DH renders its own cloud groups even while vanilla clouds are hidden. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.renderer.CloudRenderHandler", remap = false)
abstract class DistantCloudMixin {
    // DH recomputes this flag for each group every frame. Never force a hidden group on
    // or edit DH settings. Older DH builds without this hook can still load.
    @ModifyArg(method = "preRender", at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/api/interfaces/render/IDhApiRenderableBoxGroup;setActive(Z)V"),
            index = 0, require = 0, remap = false)
    private boolean godwand$cloudVisibility(boolean visible) {
        return visible && !SwordRainRenderer.hidesClouds()
                && !SilentGateRenderer.hidesClouds() && !IceDomainCinematic.hidesClouds();
    }
}
