package net.godwand.mixin;

import net.godwand.client.compat.KiGivers;
import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Villagers lift their arms and animals rear up while the Spirit Bomb gathers strength above them. */
@Mixin(LivingEntityRenderer.class)
abstract class KiGiverMixin {
    // The sphere darkens the sky, but it shines on whoever stands under it. The aura lights a flyer, who can enter chunks that have no light yet.
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("RETURN"))
    private void godwand$give(LivingEntity mob, LivingEntityRenderState state, float pt, CallbackInfo ci) {
        KiGivers.capture(mob, state, pt);
        int block = (int) Math.max(15 * KiClient.giving(mob, pt), 13 * KiClient.gliding(mob, pt));
        if (block > 0) state.lightCoords = LightTexture.pack(Math.max(block, LightTexture.block(state.lightCoords)), LightTexture.sky(state.lightCoords));
    }
}
