package net.godwand.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.GodWandMod;
import net.godwand.client.ArcaneOrbChargeRenderer;
import net.godwand.client.ArcaneOrbEntityRenderer;
import net.godwand.client.CannonPressureRenderer;
import net.godwand.client.CustomImpactFrameOverlay;
import net.godwand.client.DrillWindRenderer;
import net.godwand.client.EarthDrillSoundscape;
import net.godwand.client.GodWandCinematicEngine;
import net.godwand.client.GodWandPostFxManager;
import net.godwand.client.ImpactDebrisRenderer;
import net.godwand.client.SingularityThreadRenderer;
import net.godwand.client.SkillWheelScreen;
import net.godwand.client.SpatialAuraRenderer;
import net.godwand.client.StoneCannonChargeRenderer;
import net.godwand.client.StoneCannonEntityRenderer;
import net.godwand.client.StoneCannonWindSound;
import net.godwand.client.SupernovaAccretionRenderer;
import net.godwand.client.render.GodWandItemRenderer;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLPaths;

public class GodWandForgeClientMod {
    public static void init(IEventBus modBus) {
        GodWandConfig.loadClient(FMLPaths.CONFIGDIR.get());
        net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(
                net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory(
                        (mc, parent) -> new net.godwand.client.gui.GodWandConfigScreen(parent)
                )
        );
        modBus.register(ModBusEvents.class);
        modBus.addListener(DomainHooks::shaders);
        MinecraftForge.EVENT_BUS.register(DomainHooks.class);
        MinecraftForge.EVENT_BUS.register(GameBusEvents.class);
    }

    public static class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(SkillWheelScreen.OPEN);
            event.register(SkillWheelScreen.OPEN_CONFIG);
            event.register(SkillWheelScreen.NEXT_SKILL);
            event.register(SkillWheelScreen.PRIMARY);
            event.register(SkillWheelScreen.SECONDARY);
            event.register(SkillWheelScreen.PREV_SKILL);
        }

        @SubscribeEvent
        public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
            GodWandMod.ARCANE_ORB_ENTITY_TYPE = net.godwand.forge.GodWandForgeMod.ARCANE_ORB.get();
            GodWandMod.STONE_CANNON_ENTITY_TYPE = net.godwand.forge.GodWandForgeMod.STONE_CANNON.get();
            GodWandMod.DOMINION_BLOCK_ENTITY_TYPE = net.godwand.forge.GodWandForgeMod.DOMINION_BLOCK.get();
            event.registerEntityRenderer(net.godwand.forge.GodWandForgeMod.ARCANE_ORB.get(), ArcaneOrbEntityRenderer::new);
            event.registerEntityRenderer(net.godwand.forge.GodWandForgeMod.STONE_CANNON.get(), StoneCannonEntityRenderer::new);
            event.registerEntityRenderer(net.godwand.forge.GodWandForgeMod.DOMINION_BLOCK.get(), net.godwand.client.DominionBlockEntityRenderer::new);
        }

        @SubscribeEvent
        public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                GodWandPostFxManager.reloadShaders();
                net.godwand.client.AtomicPostFx.reload();
                net.godwand.client.DominionPostFx.close();
                net.godwand.client.BlueRedShader.reload();
                net.godwand.client.DominionShader.reload();
            });
        }

        @SubscribeEvent
        public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("atomic_cinematic", (gui, graphics, partialTick, width, height) -> {net.godwand.client.AtomicCinematic.render(graphics, partialTick);net.godwand.client.SkillCooldownClient.render(graphics);});
            event.registerAboveAll("fuga_cinematic", (gui, graphics, partialTick, width, height) -> net.godwand.client.FugaCinematic.render(graphics, partialTick));
            event.registerAboveAll("silent_gate_cinematic", (gui, graphics, partialTick, width, height) -> net.godwand.client.SilentGateCinematic.render(graphics, partialTick));
            event.registerAboveAll("sword_rain_cinematic", (gui, graphics, partialTick, width, height) -> net.godwand.client.SwordRainCinematic.render(graphics, partialTick));
            event.registerAboveAll("ice_domain_cinematic", (gui, graphics, partialTick, width, height) -> net.godwand.client.IceDomainCinematic.render(graphics, partialTick));
            event.registerAboveAll("blue_red_hud", (gui, graphics, partialTick, width, height) -> net.godwand.client.BlueRedHud.render(graphics, partialTick));
            event.registerAboveAll("block_dominion_hud", (gui, graphics, partialTick, width, height) -> net.godwand.client.BlockDominionRenderer.renderHud(graphics));
            event.registerAbove(VanillaGuiOverlay.VIGNETTE.id(), "impact_frame",
                    (gui, guiGraphics, partialTick, screenWidth, screenHeight) ->
                            CustomImpactFrameOverlay.render(guiGraphics, partialTick));
        }
    }

    public static class GameBusEvents {
        @SubscribeEvent
        public static void onGuiOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
            boolean cutscene = net.godwand.client.AtomicCinematic.active()
                    || net.godwand.client.FugaCinematic.active()
                    || net.godwand.client.SilentGateCinematic.active()
                    || net.godwand.client.SwordRainCinematic.active()
                    || net.godwand.client.IceDomainCinematic.hidesHand()
                    || net.godwand.client.PurpleCinematic.active()
                    || net.godwand.client.EaPortable.hideHud()
                    || net.godwand.neoforge.client.crimson.DisintegrationClient.cutscene();
            if (cutscene && !event.getOverlay().id().getNamespace().equals(GodWandMod.MOD_ID)) {
                event.setCanceled(true);
            }
        }

        // The cinematic camera owns the view: no first-person hand, as on the other loaders.
        @SubscribeEvent
        public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
            if(net.godwand.client.AtomicCinematic.active()||net.godwand.client.FugaCinematic.active()||net.godwand.client.SilentGateCinematic.active()||net.godwand.client.PurpleCinematic.active()||net.godwand.neoforge.client.crimson.DisintegrationClient.cutscene())event.setCanceled(true);
            if(net.godwand.client.SwordRainCinematic.hidesHand())event.setCanceled(true);  // its WAIT and aftermath too, as the mixin does on the other loaders
            if(net.godwand.client.IceDomainCinematic.hidesHand())event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                net.godwand.client.BlockDominionRenderer.renderBlocks(
                        event.getPoseStack(), event.getCamera(), Minecraft.getInstance().renderBuffers().bufferSource(), event.getPartialTick());
            } else if (event.getStage() == CloudOrder.vfxStage()) {
                PoseStack matrices = event.getPoseStack();
                Camera camera = event.getCamera();
                float tickDelta = event.getPartialTick();
                net.godwand.client.AtomicRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.FugaRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.FugaRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.SilentGateRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SilentGateRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.SwordRainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SwordRainRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.IceDomainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.IceDomainRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.BlockDominionRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.BlockDominionRenderer.renderVolumetric(matrices, camera, tickDelta);
                net.godwand.client.BlueRedRenderer.deferForShaderPack(
                        matrices,
                        new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()),
                        new org.joml.Matrix4f(event.getProjectionMatrix()),
                        camera, tickDelta);
                if (!net.godwand.client.BlueRedRenderer.shaderPackDeferred()) {
                    org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
                    org.lwjgl.opengl.GL11.glDepthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
                    net.godwand.client.BlueRedRenderer.render(matrices, camera, tickDelta);
                }
                net.godwand.client.AtomicPostFx.capture(matrices.last().pose(), event.getProjectionMatrix(), tickDelta);
                CannonPressureRenderer.render(matrices, camera, tickDelta);
                DrillWindRenderer.render(matrices, camera, tickDelta);
                ImpactDebrisRenderer.render(matrices, camera, tickDelta);
                SingularityThreadRenderer.render(matrices, camera, tickDelta);
                SpatialAuraRenderer.render(matrices, camera, tickDelta);
                StoneCannonChargeRenderer.render(matrices, camera, tickDelta);
                ArcaneOrbChargeRenderer.render(matrices, camera, tickDelta);
                SupernovaAccretionRenderer.render(matrices, camera, tickDelta);
                GodWandPostFxManager.onWorldRender(matrices.last().pose(), event.getProjectionMatrix(), tickDelta);
            } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                if (!net.godwand.client.BlueRedRenderer.shaderPackDeferred()) {
                    net.godwand.client.BlueRedRenderer.renderOverlay();
                }
            }
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft client = Minecraft.getInstance();
            net.godwand.client.AtomicRenderer.tick(client);
            net.godwand.client.FugaRenderer.tick(client);
            net.godwand.client.SilentGateRenderer.tick(client);
            net.godwand.client.SwordRainRenderer.tick(client);
            net.godwand.client.FugaCinematic.tick(client);
            net.godwand.client.SilentGateCinematic.tick(client);
            net.godwand.client.SwordRainCinematic.tick(client);
            net.godwand.client.IceDomainCinematic.tick(client);
            net.godwand.enuma.EaClient.tick(client);
            net.godwand.client.BlueRedInput.tick(client);
            net.godwand.client.BlueRedRenderer.tick(client);
            net.godwand.client.BlockDominionInput.tick(client);
            net.godwand.client.BlockDominionRenderer.tick(client);
            net.godwand.client.PurpleCinematic.tick(client);
            net.godwand.client.SkillCooldownClient.tick(client);
            SkillWheelScreen.handleKeyInput(client);
            SupernovaAccretionRenderer.tickCharge(client);
            StoneCannonWindSound.update(client);
            EarthDrillSoundscape.tick(client);
            GodWandItemRenderer.tick(client);
            GodWandPostFxManager.onClientTick();
            GodWandCinematicEngine.onClientTick();
            CustomImpactFrameOverlay.onClientTick();
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            net.godwand.client.AtomicRenderer.reset();
            net.godwand.client.FugaRenderer.reset();
            net.godwand.client.SilentGateRenderer.reset();
            net.godwand.client.SwordRainRenderer.reset();
            net.godwand.client.IceDomainRenderer.reset();
            net.godwand.client.FugaCinematic.reset();
            net.godwand.client.SilentGateCinematic.reset();
            net.godwand.client.SwordRainCinematic.reset();
            net.godwand.client.IceDomainCinematic.reset();
            net.godwand.enuma.EaClient.reset();
            net.godwand.client.BlueRedInput.reset();
            net.godwand.client.BlueRedRenderer.reset();
            net.godwand.client.BlockDominionInput.reset();
            net.godwand.client.ClientServerConfig.reset();
            net.godwand.client.BlockDominionRenderer.reset();
            net.godwand.client.PurpleCinematic.reset();
            DrillWindRenderer.reset();
            CannonPressureRenderer.reset();
            SingularityThreadRenderer.reset();
            SpatialAuraRenderer.reset();
            StoneCannonWindSound.reset();
            EarthDrillSoundscape.reset();
            SupernovaAccretionRenderer.reset();
            ImpactDebrisRenderer.reset();
            GodWandPostFxManager.reset();
            GodWandCinematicEngine.reset();
            CustomImpactFrameOverlay.reset();
        }
    }
}
