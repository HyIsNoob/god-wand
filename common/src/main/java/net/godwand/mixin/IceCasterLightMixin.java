package net.godwand.mixin;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (owner, 2026-12-08: "sao nhân vật tối thế") the Ice Domain caster is lit full while casting, so their skin reads under the domain's night. */
@Mixin(EntityRenderDispatcher.class)
public abstract class IceCasterLightMixin {
    @Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("RETURN"), cancellable = true)
    private void godwand$iceCasterLight(Entity entity, float partial, CallbackInfoReturnable<Integer> cir) {
        if (net.godwand.client.IceDomainCinematic.lit(entity.getId())) cir.setReturnValue(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }
}
