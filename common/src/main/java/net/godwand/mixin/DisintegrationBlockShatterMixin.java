package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.DisintegrationClient;
import net.godwand.neoforge.client.crimson.ShatterConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Lifted {@link Display.BlockDisplay} blocks inside Disintegration shatter tile-by-tile
 *  using their real block-atlas textures, matching the mob disintegration effect. */
@Mixin(DisplayRenderer.class)
abstract class DisintegrationBlockShatterMixin {
    @ModifyVariable(
            method = "render(Lnet/minecraft/world/entity/Display;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            argsOnly = true)
    private MultiBufferSource godwand$shatterBlock(MultiBufferSource buffers, Display entity, float yaw, float pt) {
        if (!(entity instanceof Display.BlockDisplay bd)) return buffers;
        double d = DisintegrationClient.dissolveBlock(bd, pt);
        if (d <= 0.0) return buffers;
        return ShatterConsumer.wrap(buffers, InventoryMenu.BLOCK_ATLAS, bd, (float) d, 0.5, 0.5, 1.0f, 1.0f);
    }
}
