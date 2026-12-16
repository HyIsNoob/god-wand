package net.godwand.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Skips vanilla's cloud pass when {@link net.godwand.neoforge.client.CloudOrder} already drew the clouds this frame. */
@Mixin(LevelRenderer.class)
abstract class CloudOrderMixin {
    @WrapWithCondition(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FDDD)V"),
            require = 0)
    private boolean godwand$lateClouds(LevelRenderer self, PoseStack pose, Matrix4f view, Matrix4f projection, float partial, double x, double y, double z) {
        return !net.godwand.neoforge.client.CloudOrder.skipVanilla();
    }
}
