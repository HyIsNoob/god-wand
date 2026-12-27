package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.neoforge.client.enuma.EaCinema;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class EaGripMixin {
    // Read the model pose before vanilla checks for empty stacks. Ea stays in hand even
    // when the caster changes slot after releasing. Never mutate either held stack.
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at=@At("HEAD"), cancellable=true)
    private void enuma$grip(PoseStack poses, MultiBufferSource src, int light, LivingEntity entity,
                            float walk, float stride, float partial, float age, float yaw, float pitch, CallbackInfo ci) {
        if (((ItemInHandLayer<?,?>)(Object)this).getParentModel() instanceof PlayerModel<?> model
                && EaCinema.grip(model, entity, poses)) ci.cancel();
    }
}
