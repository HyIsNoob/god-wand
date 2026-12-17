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

    /**
     * In Fast/Fancy without a shader pack, draw after tripwire so Distant Horizons' transparent LOD pass
     * (including DH LOD clouds) finishes before God Wand VFX. Keep translucent stage for Fabulous/shaders.
     */
    public static RenderLevelStageEvent.Stage vfxStage() {
        Minecraft mc = Minecraft.getInstance();
        return (mc.levelRenderer.getCloudsTarget() != null || net.godwand.client.AtomicPostFx.shaderPackActive())
                ? RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                : RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) { drawn = false; return; }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS || drawn) return;
        Minecraft mc = Minecraft.getInstance();
        // Fabulous composites clouds from their own target and shader packs own the sky: keep vanilla order there.
        if (mc.options.getCloudsType() == CloudStatus.OFF || mc.levelRenderer.getCloudsTarget() != null
                || net.godwand.client.AtomicPostFx.shaderPackActive()) return;
        var cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            mc.levelRenderer.renderClouds(pose, event.getProjectionMatrix(), event.getPartialTick(), cam.x, cam.y, cam.z);
        } finally {
            pose.popPose();
        }
        drawn = true;
    }

    private CloudOrder() {}
}
