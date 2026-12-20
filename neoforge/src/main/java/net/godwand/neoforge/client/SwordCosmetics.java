package net.godwand.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.client.render.GodWandItemRenderer;
import net.godwand.config.WandSkin;
import net.godwand.neoforge.client.enuma.EaHand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

@EventBusSubscriber(modid="godwand", value=Dist.CLIENT)
public final class SwordCosmetics {
    private static GodWandItemRenderer models;

    public static WandSkin skin(ItemStack stack) {
        if (!stack.is(Items.NETHERITE_SWORD)) return null;
        var name = stack.get(DataComponents.CUSTOM_NAME);
        return name == null ? null : WandSkin.cosmeticName(name.getString());
    }

    // Only Ea needs a custom swing. Let other weapons keep vanilla hand animation.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hand(RenderHandEvent event) {
        if (skin(event.getItemStack()) != WandSkin.EA) return;
        var player = Minecraft.getInstance().player;
        if (player == null || player.isScoping()) return;
        var arm = player.getMainArm();
        if (event.getHand() == InteractionHand.OFF_HAND) arm = arm.getOpposite();
        var mode = arm == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            EaHand.transform(pose, player, arm, event.getPartialTick(), event.getEquipProgress(), event.getSwingProgress());
            render(WandSkin.EA, event.getItemStack(), mode, pose, event.getMultiBufferSource(),
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        } finally {
            pose.popPose();
        }
        event.setCanceled(true);
    }

    public static void render(WandSkin skin, ItemStack stack, ItemDisplayContext mode, PoseStack pose,
                              MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        try {
            // Built-in renderers expect the half-block offset normally applied by ItemRenderer.
            pose.translate(-.5, -.5, -.5);
            if (skin == WandSkin.EA) {
                EaHand.instance().renderByItem(stack, mode, pose, buffers, light, overlay);
            } else {
                if (models == null) models = new GodWandItemRenderer();
                models.renderModel(stack, mode, pose, buffers, light, overlay, skin, 0, 0);
            }
        } finally {
            pose.popPose();
        }
    }
}
