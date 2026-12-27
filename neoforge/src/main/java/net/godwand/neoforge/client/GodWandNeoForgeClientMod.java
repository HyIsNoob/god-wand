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
import net.godwand.item.GodWandItem;
import net.godwand.client.SkillCooldownClient;
import net.godwand.config.GodWandConfig;
import net.godwand.config.WandSkin;
import net.godwand.neoforge.client.enuma.EaHand;
import net.godwand.neoforge.GodWandNeoForgeMod;
import net.godwand.network.CannonPressurePayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.DrillWindPayload;
import net.godwand.network.ImpactFxPayload;
import net.godwand.network.SingularityThreadsPayload;
import net.godwand.network.SpatialAuraPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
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
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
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
        net.godwand.enuma.EaClient.setPermission(() ->
                (net.godwand.skill.SkillAccess.clientDomain() & (1 << net.godwand.item.GodWandItem.MODE_ENUMA_ELISH)) != 0);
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

    @EventBusSubscriber(modid = GodWandMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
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
        public static void horizonTransition(net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent event){
            var key=net.godwand.neoforge.voidsky.HorizonRoom.KEY;
            event.registerIncomingEffect(key,(ready,reason)->new net.godwand.neoforge.client.voidsky.VoidClient.Crossing(ready,reason,true));
            event.registerOutgoingEffect(key,(ready,reason)->new net.godwand.neoforge.client.voidsky.VoidClient.Crossing(ready,reason,false));
        }

        @SubscribeEvent
        public static void onHorizonShader(net.neoforged.neoforge.client.event.RegisterShadersEvent event) {
            net.godwand.neoforge.client.crimson.KiLight.install();
            net.godwand.neoforge.client.voidsky.VoidClient.register(new net.godwand.client.DomainEvents.RegisterShadersEvent(event.getResourceProvider(),event::registerShader));
        }

        @SubscribeEvent
        public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                net.godwand.neoforge.client.crimson.CrimsonClient.reload();
                net.godwand.neoforge.client.voidsky.VoidClient.reload();
                GodWandPostFxManager.reloadShaders();
                AtomicPostFx.reload();
                net.godwand.client.DominionPostFx.close();
                net.godwand.client.BlueRedShader.reload();
                net.godwand.client.DominionShader.reload();
            });
        }

        @SubscribeEvent
        public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
            event.registerItem(new IClientItemExtensions() {
                private BlockEntityWithoutLevelRenderer customRenderer;

                @Override
                public boolean applyForgeHandTransform(PoseStack pose, net.minecraft.client.player.LocalPlayer player,
                        net.minecraft.world.entity.HumanoidArm arm, ItemStack stack, float partial, float equip, float swing) {
                    if (GodWandConfig.CLIENT.wandSkin != WandSkin.EA) return false;
                    EaHand.transform(pose, player, arm, partial, equip, swing);
                    return true;
                }

                @Override
                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    if (customRenderer == null) {
                        customRenderer = new BlockEntityWithoutLevelRenderer(
                                Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                                Minecraft.getInstance().getEntityModels()) {
                            private final GodWandItemRenderer itemRenderer = new GodWandItemRenderer();

                            @Override
                            public void renderByItem(ItemStack stack, ItemDisplayContext mode, PoseStack matrices,
                                                    MultiBufferSource vertexConsumers, int light, int overlay) {
                                if (GodWandConfig.CLIENT.wandSkin == WandSkin.EA) {
                                    if (!GodWandItemRenderer.hidesWand(stack, mode))
                                        EaHand.instance().renderByItem(stack, mode, matrices, vertexConsumers, light, overlay);
                                } else {
                                    itemRenderer.render(stack, mode, matrices, vertexConsumers, light, overlay);
                                }
                            }
                        };
                    }
                    return customRenderer;
                }
            }, GodWandNeoForgeMod.GOD_WAND.get());
        }
    }

    @EventBusSubscriber(modid = GodWandMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static class GameBusEvents {
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                float tickDelta = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                net.godwand.client.BlockDominionRenderer.renderBlocks(
                        event.getPoseStack(), event.getCamera(), Minecraft.getInstance().renderBuffers().bufferSource(), tickDelta);
            } else if (event.getStage() == CloudOrder.vfxStage()) {
                PoseStack matrices = event.getPoseStack();
                Camera camera = event.getCamera();
                float tickDelta = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                CannonPressureRenderer.render(matrices, camera, tickDelta);
                DrillWindRenderer.render(matrices, camera, tickDelta);
                ImpactDebrisRenderer.render(matrices, camera, tickDelta);
                SingularityThreadRenderer.render(matrices, camera, tickDelta);
                SpatialAuraRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.BlockDominionRenderer.deferForShaderPack(matrices, camera, tickDelta)) {
                    net.godwand.client.BlockDominionRenderer.renderVolumetric(matrices, camera, tickDelta);
                }
                StoneCannonChargeRenderer.render(matrices, camera, tickDelta);
                ArcaneOrbChargeRenderer.render(matrices, camera, tickDelta);
                SupernovaAccretionRenderer.render(matrices, camera, tickDelta);
                AtomicRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.FugaRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.FugaRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.SilentGateRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SilentGateRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.SwordRainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SwordRainRenderer.render(matrices, camera, tickDelta);
                if (!net.godwand.client.IceDomainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.IceDomainRenderer.render(matrices, camera, tickDelta);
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
            } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                float tickDelta = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                if (!net.godwand.client.BlueRedRenderer.shaderPackDeferred()) {
                    var mvStack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
                    mvStack.pushMatrix();
                    mvStack.set(event.getModelViewMatrix());
                    com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
                    try {
                        net.godwand.client.BlueRedRenderer.renderOverlay();
                    } finally {
                        mvStack.popMatrix();
                        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
                    }
                }
                GodWandPostFxManager.onWorldRender(event.getModelViewMatrix(), event.getProjectionMatrix(), tickDelta);
                AtomicPostFx.capture(event.getModelViewMatrix(), event.getProjectionMatrix(), tickDelta);
            }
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
                renderCooldown(event.getGuiGraphics());
                net.godwand.client.BlueRedHud.render(event.getGuiGraphics(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
                net.godwand.client.BlockDominionRenderer.renderHud(event.getGuiGraphics());
            }
        }

        // Leave the first-person charge and the beam clear of the cooldown timer.
        private static void renderCooldown(net.minecraft.client.gui.GuiGraphics gui) {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            var stack = player.getMainHandItem();
            if (!(stack.getItem() instanceof GodWandItem)) stack = player.getOffhandItem();
            if (!(stack.getItem() instanceof GodWandItem) || GodWandItem.getSkillMode(stack) != GodWandItem.MODE_KI) {
                SkillCooldownClient.render(gui);
                return;
            }
            var pose = gui.pose();
            pose.pushPose();
            try {
                pose.translate(68 - gui.guiWidth() / 2, 94 - gui.guiHeight(), 0);
                SkillCooldownClient.render(gui);
            } finally {
                pose.popPose();
            }
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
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
