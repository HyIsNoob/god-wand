package net.godwand.mixin;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (owner, 2026-12-08: "sao nhân vật tối thế") the Ice Domain caster is lit while casting, so their skin reads under the domain's night. */
@Mixin(EntityRenderDispatcher.class)
public abstract class IceCasterLightMixin {
    @Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("RETURN"), cancellable = true)
    private void godwand$iceCasterLight(Entity entity, float partial, CallbackInfoReturnable<Integer> cir) {
        if (!net.godwand.client.IceDomainCinematic.lit(entity.getId())) return;
        // (owner, same day: "sáng quá rồi, tối lại tí") lifted to a lantern's light, not full: the skin reads, the night still shades it
        int l = cir.getReturnValueI();
        cir.setReturnValue(net.minecraft.client.renderer.LightTexture.pack(Math.max(net.minecraft.client.renderer.LightTexture.block(l), 12), net.minecraft.client.renderer.LightTexture.sky(l)));
    }
}
