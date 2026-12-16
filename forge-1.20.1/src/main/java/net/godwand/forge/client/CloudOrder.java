package net.godwand.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Vanilla (and Embeddium) draw clouds after the translucent stage, so they painted over every God Wand
 * effect drawn there (owner's play-test, 2026-12-16: Purple charge under Fast/Fancy clouds).
 * Draw the clouds first, right before those effects, and skip vanilla's later pass for that frame.
 */
@Mod.EventBusSubscriber(modid = "godwand", value = Dist.CLIENT)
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
        PoseStack pose = event.getPoseStack();
        mc.levelRenderer.renderClouds(pose, event.getProjectionMatrix(), event.getPartialTick(), cam.x, cam.y, cam.z);
        drawn = true;
    }

    private CloudOrder() {}
}
