package net.godwand.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.GodWandMod;
import net.godwand.client.ArcaneOrbChargeRenderer;
import net.godwand.client.ArcaneOrbEntityRenderer;
import net.godwand.client.CannonPressureRenderer;
import net.godwand.client.CustomImpactFrameOverlay;
import net.godwand.client.AtomicRenderer;
import net.godwand.client.AtomicCinematic;
import net.godwand.client.AtomicPostFx;
import net.godwand.network.AtomicFxPayload;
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
import net.godwand.client.SupernovaSoundscape;
import net.godwand.client.render.GodWandItemRenderer;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.GodWandNeoForgeMod;
import net.godwand.network.CannonPressurePayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.DrillWindPayload;
import net.godwand.network.ImpactFxPayload;
import net.godwand.network.SingularityThreadsPayload;
import net.godwand.network.SpatialAuraPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;


import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class GodWandNeoForgeClientMod {

    public static void init(net.neoforged.fml.ModContainer container) {
        GodWandConfig.loadClient(FMLPaths.CONFIGDIR.get());
        net.godwand.neoforge.client.crimson.KiLight.install();
        net.godwand.neoforge.DomainEvents.evading = net.godwand.neoforge.client.crimson.KiClient::evading;
        container.registerExtensionPoint(
                net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                (net.neoforged.neoforge.client.gui.IConfigScreenFactory) (modContainer, parent) -> new net.godwand.client.gui.GodWandConfigScreen(parent)
        );
    }

    public static void registerClientPayloads(PayloadRegistrar registrar) {
        registrar.playToClient(net.godwand.network.SkillAccessPayload.ID,net.godwand.network.SkillAccessPayload.CODEC,
                (payload,context)->context.enqueueWork(()->net.godwand.skill.SkillAccess.receive(payload)));
        registrar.playToClient(net.godwand.network.SkillCooldownPayload.ID,net.godwand.network.SkillCooldownPayload.CODEC,
                (payload,context)->context.enqueueWork(()->net.godwand.client.SkillCooldownClient.receive(payload)));
        registrar.playToClient(AtomicFxPayload.ID, AtomicFxPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> AtomicRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.FugaFxPayload.ID, net.godwand.network.FugaFxPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.FugaRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.SilentGatePayload.ID, net.godwand.network.SilentGatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.SilentGateRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.SwordRainPayload.ID, net.godwand.network.SwordRainPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.SwordRainRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.IceDomainPayload.ID, net.godwand.network.IceDomainPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.IceDomainCinematic.onPayload(payload)));
        registrar.playToClient(net.godwand.network.EaFramePayload.ID, net.godwand.network.EaFramePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.enuma.EaClient.receive(payload)));
        registrar.playToClient(net.godwand.network.BlueRedPayload.ID, net.godwand.network.BlueRedPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.BlueRedRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.BlockDominionStatePayload.ID, net.godwand.network.BlockDominionStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.BlockDominionRenderer.receive(payload)));
        registrar.playToClient(net.godwand.network.ServerConfigSyncPayload.ID, net.godwand.network.ServerConfigSyncPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> net.godwand.client.ClientServerConfig.receive(payload)));
        registrar.playToClient(
                DrillWindPayload.ID,
                DrillWindPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> DrillWindRenderer.receive(payload))
        );
        registrar.playToClient(
                SpatialAuraPayload.ID,
                SpatialAuraPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> SpatialAuraRenderer.receive(payload))
        );
        registrar.playToClient(
                CannonPressurePayload.ID,
                CannonPressurePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    CannonPressureRenderer.receive(payload);
                    ImpactDebrisRenderer.receive(payload);
                })
        );
        registrar.playToClient(
                SingularityThreadsPayload.ID,
                SingularityThreadsPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> SingularityThreadRenderer.receive(payload))
        );
        registrar.playToClient(
                ImpactFxPayload.ID,
                ImpactFxPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (payload.fxType() == ImpactFxPayload.TYPE_BLACK_HOLE) {
                        SupernovaSoundscape.start(new Vec3(payload.x(), payload.y(), payload.z()));
                    }
                    if (payload.fxType() == ImpactFxPayload.TYPE_GRAVITY_CORE) {
                        EarthDrillSoundscape.start(new Vec3(payload.x(), payload.y(), payload.z()));
                    }
                    SupernovaAccretionRenderer.receive(payload);
                    ImpactDebrisRenderer.receive(payload);
                    GodWandPostFxManager.triggerImpact(
                            payload.x(), payload.y(), payload.z(),
                            payload.fxType(), payload.durationTicks(), payload.intensity()
                    );
                })
        );
        registrar.playToClient(
                CinematicFxPayload.ID,
                CinematicFxPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> GodWandCinematicEngine.onCinematicEvent(payload))
        );
    }

    @EventBusSubscriber(modid = GodWandMod.MOD_ID, value = Dist.CLIENT)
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
            event.registerEntityRenderer(GodWandMod.ARCANE_ORB_ENTITY_TYPE, ArcaneOrbEntityRenderer::new);
            event.registerEntityRenderer(GodWandMod.STONE_CANNON_ENTITY_TYPE, StoneCannonEntityRenderer::new);
            event.registerEntityRenderer(GodWandMod.DOMINION_BLOCK_ENTITY_TYPE, net.godwand.client.DominionBlockEntityRenderer::new);
        }

        @SubscribeEvent
        public static void onRegisterClientReloadListeners(AddClientReloadListenersEvent event) {
            event.addListener(net.minecraft.resources.Identifier.fromNamespaceAndPath("godwand","post_effects"),(ResourceManagerReloadListener) resourceManager -> {
                GodWandPostFxManager.reloadShaders(); AtomicPostFx.reload();
                net.godwand.client.DomainEvents.reload();
            });
        }

        @SubscribeEvent
        public static void onRegisterItemModels(net.neoforged.neoforge.client.event.RegisterItemModelsEvent event) {
            event.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("godwand","wand"),net.godwand.client.render.GodWandItemModel.Unbaked.CODEC);
        }
        @SubscribeEvent
        public static void onRegisterPipelines(net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) {
            net.godwand.client.compat.GodWandGeometry.initialize(event::registerPipeline);
        }

    }

    @EventBusSubscriber(modid = GodWandMod.MOD_ID, value = Dist.CLIENT)
    public static class GameBusEvents {
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent.AfterLevel event) {
            net.godwand.client.GatePostFx.captureView(event.getModelViewMatrix());
            PoseStack matrices=event.getPoseStack();
            Camera camera=Minecraft.getInstance().gameRenderer.getMainCamera();
            float tickDelta=Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
            CannonPressureRenderer.render(matrices,camera,tickDelta);
            DrillWindRenderer.render(matrices,camera,tickDelta);
            ImpactDebrisRenderer.render(matrices,camera,tickDelta);
            SingularityThreadRenderer.render(matrices,camera,tickDelta);
            SpatialAuraRenderer.render(matrices,camera,tickDelta);
            StoneCannonChargeRenderer.render(matrices,camera,tickDelta);
            ArcaneOrbChargeRenderer.render(matrices,camera,tickDelta);
            SupernovaAccretionRenderer.render(matrices,camera,tickDelta);
            AtomicRenderer.render(matrices,camera,tickDelta);
            net.godwand.client.FugaRenderer.render(matrices,camera,tickDelta);
            net.godwand.client.SilentGateRenderer.render(matrices,camera,tickDelta);
            net.godwand.client.SwordRainRenderer.render(matrices,camera,tickDelta);
            net.godwand.client.IceDomainRenderer.render(matrices,camera,tickDelta);
            net.godwand.client.BlueRedRenderer.render(matrices, camera, tickDelta);
            net.godwand.client.BlueRedRenderer.renderOverlay();
            var mvStack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
            mvStack.pushMatrix();
            mvStack.set(event.getModelViewMatrix());
            try {
                var domBuf = Minecraft.getInstance().renderBuffers().bufferSource();
                net.godwand.client.BlockDominionRenderer.renderBlocks(new PoseStack(), camera, domBuf, tickDelta);
                domBuf.endBatch();
            } finally {
                mvStack.popMatrix();
            }
            net.godwand.client.BlockDominionRenderer.renderVolumetric(matrices, camera, tickDelta);
            net.godwand.client.DomainEvents.world(camera, tickDelta, event.getModelViewMatrix());
            net.godwand.client.compat.GodWandGeometry.deferFlush(event.getModelViewMatrix());
        }

        @SubscribeEvent
        public static void onRenderGuiLayer(RenderGuiLayerEvent.Post event) {
            if (VanillaGuiLayers.CAMERA_OVERLAYS.equals(event.getName())) {
                CustomImpactFrameOverlay.render(event.getGuiGraphics(), event.getPartialTick());
                AtomicCinematic.render(event.getGuiGraphics(), event.getPartialTick());
                net.godwand.client.FugaCinematic.render(event.getGuiGraphics(), event.getPartialTick());
                net.godwand.client.SilentGateCinematic.render(event.getGuiGraphics(), event.getPartialTick());
                net.godwand.client.SwordRainCinematic.render(event.getGuiGraphics(), event.getPartialTick());
                net.godwand.client.IceDomainCinematic.render(event.getGuiGraphics(), event.getPartialTick());
                net.godwand.client.SkillCooldownClient.render(event.getGuiGraphics());
                net.godwand.client.DomainEvents.hud(event.getGuiGraphics());
                net.godwand.client.BlueRedHud.render(event.getGuiGraphics(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
                net.godwand.client.BlockDominionRenderer.renderHud(event.getGuiGraphics());
            }
        }

        @SubscribeEvent
        public static void onDomainTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
            net.godwand.neoforge.client.voidsky.VoidClient.hint(new net.godwand.client.DomainEvents.ItemTooltipEvent(event.getItemStack(),event.getToolTip()));
        }
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            net.godwand.client.DomainEvents.tick();
            Minecraft client = Minecraft.getInstance();
            SkillWheelScreen.handleKeyInput(client);
            AtomicRenderer.tick(client);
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
            net.godwand.client.DomainEvents.disconnect();
            net.godwand.client.compat.GodWandGeometry.reset();
            AtomicRenderer.reset();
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
