package net.godwand.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (owner, 2026-12-18) Embeddium/Sodium + Fast graphics still drew clouds inside Event Horizon: a grey band at the
 * horizon that the room shader keeps because cloud pixels carry partial alpha. Stop the pass itself,
 * ahead of the Embeddium/Sodium HEAD hook (priority below its default 1000).
 */
@Mixin(value = LevelRenderer.class, priority = 500)
abstract class DomainCloudPassMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void godwand$noRoomClouds(CallbackInfo ci) {
        if (net.godwand.neoforge.client.voidsky.VoidClient.hidesWorldClouds()
                || net.godwand.neoforge.client.crimson.CrimsonClient.hidesWorldClouds()) ci.cancel();
    }
}
