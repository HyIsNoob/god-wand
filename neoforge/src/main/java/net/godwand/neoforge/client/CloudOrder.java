package net.godwand.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Vanilla draws clouds after the translucent stage, so they painted over every God Wand effect drawn
 * there (Purple charge under Fast/Fancy clouds, QA 2026-12-16). Draw the clouds first, right before those
 * effects, and skip vanilla's later pass for that frame. Same fix as Forge 1.20.1's CloudOrder.
 */
@EventBusSubscriber(modid = "godwand", value = Dist.CLIENT)
public final class CloudOrder {
    private static boolean drawn;

    public static boolean skipVanilla() { return drawn; }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) { drawn = false; return; }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || drawn) return;
        Minecraft mc = Minecraft.getInstance();
        // Fabulous composites clouds from their own target and shader packs own the sky: keep vanilla order there.
        if (mc.options.getCloudsType() == CloudStatus.OFF || mc.levelRenderer.getCloudsTarget() != null
                || net.godwand.client.AtomicPostFx.shaderPackActive()) return;
        var cam = event.getCamera().getPosition();
        mc.levelRenderer.renderClouds(new PoseStack(), event.getModelViewMatrix(), event.getProjectionMatrix(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false), cam.x, cam.y, cam.z);
        drawn = true;
    }

    private CloudOrder() {}
}
