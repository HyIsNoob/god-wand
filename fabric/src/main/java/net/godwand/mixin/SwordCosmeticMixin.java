package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.item.CosmeticSwords;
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
    @org.spongepowered.asm.mixin.Unique private static net.godwand.client.render.GodWandItemRenderer godwand$models;
    @Inject(method="render", at=@At("HEAD"), cancellable=true)
    private void godwand$cosmetic(ItemStack stack, ItemDisplayContext mode, boolean left, PoseStack pose,
                                  MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        var skin = CosmeticSwords.skin(stack);
        if (skin == null || stack.isEmpty()) return;
        if (godwand$models == null) godwand$models = new net.godwand.client.render.GodWandItemRenderer();
        pose.pushPose();
        try {
            pose.translate(-.5,-.5,-.5);
            godwand$models.render(stack, mode, pose, buffers, light, overlay);
        } finally { pose.popPose(); }
        ci.cancel();
    }
}
