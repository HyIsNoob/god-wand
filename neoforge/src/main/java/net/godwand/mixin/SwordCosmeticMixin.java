package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.neoforge.client.SwordCosmetics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
abstract class SwordCosmeticMixin {
    @Inject(method="render", at=@At("HEAD"), cancellable=true)
    private void godwand$cosmetic(ItemStack stack, ItemDisplayContext mode, boolean left, PoseStack pose,
                                  MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        var skin = SwordCosmetics.skin(stack);
        if (skin == null || stack.isEmpty()) return;
        SwordCosmetics.render(skin, stack, mode, pose, buffers, light, overlay);
        ci.cancel();
    }
}
