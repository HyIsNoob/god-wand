package net.godwand.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (owner, 2026-12-10: "để biết mob nó bị ảnh hưởng ... bị xanh xanh ... hay run run") what the slowed or stopped dome holds - creatures
 * and the players other than its caster - shivers as one stuck in powder snow does, and is drawn tinted ice blue. Made by hand, not by
 * freezing ticks, so it does no harm and reads the same on every version.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class IceTimeChillMixin {
    @Unique private static LivingEntity godwand$drawn;
    @Unique private static final String RENDER = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void godwand$chillFor(LivingEntity e, float yaw, float partial, com.mojang.blaze3d.vertex.PoseStack pose,
                                  net.minecraft.client.renderer.MultiBufferSource buffers, int light, CallbackInfo ci) {
        godwand$drawn = e;
    }

    @Inject(method = "isShaking", at = @At("HEAD"), cancellable = true)
    private void godwand$chillShake(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        if (net.godwand.client.IceDomainCinematic.chilled(e)) cir.setReturnValue(true);
    }

    @ModifyArg(method = RENDER,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"),
            index = 4)
    private int godwand$chillTint(int argb) {
        LivingEntity e = godwand$drawn;
        if (e == null || !net.godwand.client.IceDomainCinematic.chilled(e)) return argb;
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        return (argb & 0xFF000000) | (r * 150 / 255) << 16 | (g * 205 / 255) << 8 | b;
    }
}
