package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.neoforge.client.crimson.DisintegrationClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the wand in the caster's hands during the Disintegration cutscene (uses hands only). */
@Mixin(ItemInHandLayer.class)
abstract class DisintegrationHandMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void godwand$hideWand(LivingEntity entity, ItemStack stack, ItemDisplayContext ctx,
                                  HumanoidArm arm, PoseStack pose, MultiBufferSource buffers,
                                  int light, CallbackInfo ci) {
        if (DisintegrationClient.hidingWand(entity)) {
            ci.cancel();
        }
    }
}
