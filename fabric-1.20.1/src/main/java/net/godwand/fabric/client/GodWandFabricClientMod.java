package net.godwand.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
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
import net.godwand.client.SupernovaSoundscape;
import net.godwand.client.render.GodWandItemRenderer;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.CannonPressurePayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.DrillWindPayload;
import net.godwand.network.ImpactFxPayload;
import net.godwand.network.SingularityThreadsPayload;
import net.godwand.network.SpatialAuraPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public class GodWandFabricClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        net.godwand.neoforge.client.crimson.KiLight.install();
        net.godwand.fabric.DomainEvents.evading = net.godwand.neoforge.client.crimson.KiClient::evading;
        GodWandConfig.loadClient(FabricLoader.getInstance().getConfigDir());

        DomainHooks.install();
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public ResourceLocation getFabricId() {
                        return new ResourceLocation(GodWandMod.MOD_ID, "post_effects");
                    }

                    @Override
                    public void onResourceManagerReload(ResourceManager resourceManager) {
                        GodWandPostFxManager.reloadShaders();
                        net.godwand.client.AtomicPostFx.reload();
                        net.godwand.client.DominionPostFx.close();
                        net.godwand.client.BlueRedShader.reload();
                        net.godwand.client.DominionShader.reload();
                    }
                });

        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.OPEN);
        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.OPEN_CONFIG);
        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.NEXT_SKILL);
        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.PRIMARY);
        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.SECONDARY);
        KeyBindingHelper.registerKeyBinding(SkillWheelScreen.PREV_SKILL);
        GodWandItemRenderer itemRenderer = new GodWandItemRenderer();
        BuiltinItemRendererRegistry.INSTANCE.register(GodWandMod.GOD_WAND_ITEM, itemRenderer::render);
        EntityRendererRegistry.register(GodWandMod.ARCANE_ORB_ENTITY_TYPE, ArcaneOrbEntityRenderer::new);
        EntityRendererRegistry.register(GodWandMod.STONE_CANNON_ENTITY_TYPE, StoneCannonEntityRenderer::new);
        EntityRendererRegistry.register(GodWandMod.DOMINION_BLOCK_ENTITY_TYPE, net.godwand.client.DominionBlockEntityRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(CrimsonNet.Fx.ID, (client, handler, buf, sender) -> {
            var payload = CrimsonNet.Fx.read(buf);
            client.execute(() -> net.godwand.neoforge.client.crimson.CrimsonClient.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(VoidDomain.Sky.ID, (client, handler, buf, sender) -> {
            var payload = VoidDomain.Sky.read(buf);
            client.execute(() -> net.godwand.neoforge.client.voidsky.VoidClient.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(VoidDomain.Stasis.ID, (client, handler, buf, sender) -> {
            var payload = VoidDomain.Stasis.read(buf);
            client.execute(() -> net.godwand.neoforge.client.voidsky.VoidClient.stasis(payload.active()));
        });
        ClientPlayNetworking.registerGlobalReceiver(DrillWindPayload.ID, (client, handler, buf, responseSender) -> {
            DrillWindPayload payload = DrillWindPayload.read(buf);
            client.execute(() -> DrillWindRenderer.receive(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(SpatialAuraPayload.ID, (client, handler, buf, responseSender) -> {
            SpatialAuraPayload payload = SpatialAuraPayload.read(buf);
            client.execute(() -> SpatialAuraRenderer.receive(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(CannonPressurePayload.ID, (client, handler, buf, responseSender) -> {
            CannonPressurePayload payload = CannonPressurePayload.read(buf);
            client.execute(() -> {
                CannonPressureRenderer.receive(payload);
                ImpactDebrisRenderer.receive(payload);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SingularityThreadsPayload.ID, (client, handler, buf, responseSender) -> {
            SingularityThreadsPayload payload = SingularityThreadsPayload.read(buf);
            client.execute(() -> SingularityThreadRenderer.receive(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(ImpactFxPayload.ID, (client, handler, buf, responseSender) -> {
            ImpactFxPayload payload = ImpactFxPayload.read(buf);
            client.execute(() -> {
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
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(CinematicFxPayload.ID, (client, handler, buf, responseSender) -> {
            CinematicFxPayload payload = CinematicFxPayload.read(buf);
            client.execute(() -> GodWandCinematicEngine.onCinematicEvent(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.SkillAccessPayload.ID,(client,handler,buf,sender)->{
            var payload=net.godwand.network.SkillAccessPayload.read(buf);
            client.execute(()->net.godwand.skill.SkillAccess.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.SkillCooldownPayload.ID,(client,handler,buf,sender)->{
            var payload=net.godwand.network.SkillCooldownPayload.read(buf);
            client.execute(()->net.godwand.client.SkillCooldownClient.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.AtomicFxPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.AtomicFxPayload.read(buf);
            client.execute(() -> net.godwand.client.AtomicRenderer.receive(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.FugaFxPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.FugaFxPayload.read(buf);
            client.execute(() -> net.godwand.client.FugaRenderer.receive(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.EaFramePayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.EaFramePayload.read(buf);
            client.execute(() -> net.godwand.enuma.EaClient.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.BlueRedPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.BlueRedPayload.read(buf);
            client.execute(() -> net.godwand.client.BlueRedRenderer.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.BlockDominionStatePayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.BlockDominionStatePayload.read(buf);
            client.execute(() -> net.godwand.client.BlockDominionRenderer.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.ServerConfigSyncPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.ServerConfigSyncPayload.read(buf);
            client.execute(() -> net.godwand.client.ClientServerConfig.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.SilentGatePayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.SilentGatePayload.read(buf);
            client.execute(() -> net.godwand.client.SilentGateRenderer.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.SwordRainPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.SwordRainPayload.read(buf);
            client.execute(() -> net.godwand.client.SwordRainRenderer.receive(payload));
        });
        ClientPlayNetworking.registerGlobalReceiver(net.godwand.network.IceDomainPayload.ID, (client, handler, buf, responseSender) -> {
            var payload = net.godwand.network.IceDomainPayload.read(buf);
            client.execute(() -> net.godwand.client.IceDomainCinematic.onPayload(payload));
        });

        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            net.godwand.client.BlockDominionRenderer.renderBlocks(context.matrixStack(), context.camera(), context.consumers(), context.tickDelta());
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            PoseStack matrices = context.matrixStack();
            Camera camera = context.camera();
            float tickDelta = context.tickDelta();
            net.godwand.client.AtomicRenderer.render(matrices,camera,tickDelta);
            if (!net.godwand.client.FugaRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.FugaRenderer.render(matrices, camera, tickDelta);
            if (!net.godwand.client.SilentGateRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SilentGateRenderer.render(matrices, camera, tickDelta);
            if (!net.godwand.client.SwordRainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.SwordRainRenderer.render(matrices, camera, tickDelta);
            if (!net.godwand.client.IceDomainRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.IceDomainRenderer.render(matrices, camera, tickDelta);
            if (!net.godwand.client.BlockDominionRenderer.deferForShaderPack(matrices, camera, tickDelta)) net.godwand.client.BlockDominionRenderer.renderVolumetric(matrices, camera, tickDelta);
            net.godwand.client.BlueRedRenderer.deferForShaderPack(
                    matrices,
                    new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()),
                    new org.joml.Matrix4f(context.projectionMatrix()),
                    camera, tickDelta);
            CannonPressureRenderer.render(matrices, camera, tickDelta);
            DrillWindRenderer.render(matrices, camera, tickDelta);
            ImpactDebrisRenderer.render(matrices, camera, tickDelta);
            SingularityThreadRenderer.render(matrices, camera, tickDelta);
            SpatialAuraRenderer.render(matrices, camera, tickDelta);
            StoneCannonChargeRenderer.render(matrices, camera, tickDelta);
            ArcaneOrbChargeRenderer.render(matrices, camera, tickDelta);
            SupernovaAccretionRenderer.render(matrices, camera, tickDelta);
        });

        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hitResult) -> {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) {
                ItemStack main = client.player.getMainHandItem();
                ItemStack off = client.player.getOffhandItem();
                ItemStack stack = main.getItem() instanceof GodWandItem ? main : (off.getItem() instanceof GodWandItem ? off : null);
                if (stack != null && GodWandItem.getSkillMode(stack) == GodWandItem.MODE_SUPERNOVA) {
                    return false;
                }
            }
            return true;
        });

        WorldRenderEvents.LAST.register(context -> {
            float tickDelta = context.tickDelta();
            if (!net.godwand.client.BlueRedRenderer.shaderPackDeferred()) {
                net.godwand.client.BlueRedRenderer.render(context.matrixStack(), context.camera(), tickDelta);
                net.godwand.client.BlueRedRenderer.renderOverlay();
            }
            net.godwand.client.AtomicPostFx.capture(context.matrixStack().last().pose(), context.projectionMatrix(), tickDelta);
            GodWandPostFxManager.onWorldRender(context.matrixStack().last().pose(), context.projectionMatrix(), tickDelta);
        });

        HudRenderCallback.EVENT.register(CustomImpactFrameOverlay::render);
        HudRenderCallback.EVENT.register(net.godwand.client.AtomicCinematic::render);
        HudRenderCallback.EVENT.register((graphics,timer)->net.godwand.client.SkillCooldownClient.render(graphics));
        HudRenderCallback.EVENT.register(net.godwand.client.FugaCinematic::render);
        HudRenderCallback.EVENT.register(net.godwand.client.SilentGateCinematic::render);
        HudRenderCallback.EVENT.register(net.godwand.client.SwordRainCinematic::render);
        HudRenderCallback.EVENT.register(net.godwand.client.IceDomainCinematic::render);
        HudRenderCallback.EVENT.register((graphics,partial)->net.godwand.client.BlueRedHud.render(graphics,partial));
        HudRenderCallback.EVENT.register((graphics,partial)->net.godwand.client.BlockDominionRenderer.renderHud(graphics));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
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
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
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
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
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
            StoneCannonWindSound.reset();
            EarthDrillSoundscape.reset();
            SupernovaAccretionRenderer.reset();
            ImpactDebrisRenderer.reset();
            GodWandPostFxManager.reset();
            GodWandCinematicEngine.reset();
            CustomImpactFrameOverlay.reset();
        });
    }
}
