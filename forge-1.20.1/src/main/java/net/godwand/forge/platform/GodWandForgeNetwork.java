package net.godwand.forge.platform;

import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.GodWandMod;
import net.godwand.client.CannonPressureRenderer;
import net.godwand.client.DrillWindRenderer;
import net.godwand.client.EarthDrillSoundscape;
import net.godwand.client.GodWandCinematicEngine;
import net.godwand.client.GodWandPostFxManager;
import net.godwand.client.ImpactDebrisRenderer;
import net.godwand.client.SingularityThreadRenderer;
import net.godwand.client.SpatialAuraRenderer;
import net.godwand.client.SupernovaAccretionRenderer;
import net.godwand.client.SupernovaSoundscape;
import net.godwand.item.GodWandItem;
import net.godwand.network.CannonPressurePayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.DrillWindPayload;
import net.godwand.network.GodWandPacket;
import net.godwand.network.ImpactFxPayload;
import net.godwand.network.SelectSkillPayload;
import net.godwand.network.SingularityThreadsPayload;
import net.godwand.network.SpatialAuraPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class GodWandForgeNetwork {
    private static final String PROTOCOL_VERSION = "1.11.0";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GodWandMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private GodWandForgeNetwork() {}

    public static void register() {
        int id = 0;

        CHANNEL.messageBuilder(DrillWindPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DrillWindPayload::write)
                .decoder(DrillWindPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleDrillWind(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(SpatialAuraPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SpatialAuraPayload::write)
                .decoder(SpatialAuraPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleSpatialAura(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(CannonPressurePayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CannonPressurePayload::write)
                .decoder(CannonPressurePayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleCannonPressure(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(SingularityThreadsPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SingularityThreadsPayload::write)
                .decoder(SingularityThreadsPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleSingularityThreads(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(ImpactFxPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ImpactFxPayload::write)
                .decoder(ImpactFxPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleImpactFx(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(CinematicFxPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CinematicFxPayload::write)
                .decoder(CinematicFxPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleCinematicFx(payload);
                    ctx.get().setPacketHandled(true);
                })
                .add();

        CHANNEL.messageBuilder(net.godwand.network.AtomicFxPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.AtomicFxPayload::write)
                .decoder(net.godwand.network.AtomicFxPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleAtomic(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.FugaFxPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.FugaFxPayload::write)
                .decoder(net.godwand.network.FugaFxPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleFuga(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.SilentGatePayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.SilentGatePayload::write)
                .decoder(net.godwand.network.SilentGatePayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleSilentGate(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.EaFramePayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.EaFramePayload::write)
                .decoder(net.godwand.network.EaFramePayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleEa(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.BlueRedPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.BlueRedPayload::write)
                .decoder(net.godwand.network.BlueRedPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleBlueRed(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.BlockDominionStatePayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.BlockDominionStatePayload::write)
                .decoder(net.godwand.network.BlockDominionStatePayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleBlockDominion(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.SkillAccessPayload.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.SkillAccessPayload::write).decoder(net.godwand.network.SkillAccessPayload::read)
                .consumerMainThread((payload,ctx)->{handleSkillAccess(payload);ctx.get().setPacketHandled(true);}).add();
        CHANNEL.messageBuilder(net.godwand.network.SkillCooldownPayload.class,id++,NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.SkillCooldownPayload::write).decoder(net.godwand.network.SkillCooldownPayload::read)
                .consumerMainThread((payload,ctx)->{handleSkillCooldown(payload);ctx.get().setPacketHandled(true);}).add();
        CHANNEL.messageBuilder(SelectSkillPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SelectSkillPayload::write)
                .decoder(SelectSkillPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    if (player != null) {
                        ctx.get().enqueueWork(() -> {
                            if (!player.isAlive() || player.isSpectator() || player.isUsingItem()
                                    || !payload.matchesHeldSlot(player.getInventory().selected)) return;
                            InteractionHand hand = payload.slot() == 40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                            if (!player.getItemInHand(hand).is(GodWandMod.GOD_WAND_ITEM)) return;
                            if (GodWandItem.getSkillMode(player.getItemInHand(hand)) == payload.mode()) return;
                            GodWandItem.selectSkill(player, hand, payload.mode());
                        });
                    }
                    ctx.get().setPacketHandled(true);
                })
                .add();
        CHANNEL.messageBuilder(net.godwand.network.AtomicSkipPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.AtomicSkipPayload::write)
                .decoder(net.godwand.network.AtomicSkipPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.skill.AtomicManager.releaseMovement(player,payload.startedAt()));
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.EaInputPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.EaInputPayload::write)
                .decoder(net.godwand.network.EaInputPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.enuma.EaServer.input(player,payload));
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.BlueInputPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.BlueInputPayload::write)
                .decoder(net.godwand.network.BlueInputPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.skill.BlueRedManager.input(player,payload.held()));
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.BlockDominionInputPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.BlockDominionInputPayload::write)
                .decoder(net.godwand.network.BlockDominionInputPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.skill.BlockDominionManager.handleInput(player,payload));
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.SilentGateCancelPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.SilentGateCancelPayload::write)
                .decoder(net.godwand.network.SilentGateCancelPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.skill.SilentGateManager.cancelFromClient(player,payload.startedAt()));
                    ctx.get().setPacketHandled(true);
                }).add();
        // Sword Rain: the state to the clients near the caster, and the caster's cancel back (new ids after every older message).
        CHANNEL.messageBuilder(net.godwand.network.SwordRainPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.SwordRainPayload::write)
                .decoder(net.godwand.network.SwordRainPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleSwordRain(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.SwordRainCancelPayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.SwordRainCancelPayload::write)
                .decoder(net.godwand.network.SwordRainCancelPayload::read)
                .consumerMainThread((payload,ctx) -> {
                    var player=ctx.get().getSender();
                    if(player!=null)ctx.get().enqueueWork(() -> net.godwand.skill.SwordRainManager.cancelFromClient(player,payload.startedAt()));
                    ctx.get().setPacketHandled(true);
                }).add();
        // Ice Domain: its lifecycle, freezes, shatters, the lance, aura and slash to the clients near the caster.
        CHANNEL.messageBuilder(net.godwand.network.IceDomainPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.IceDomainPayload::write)
                .decoder(net.godwand.network.IceDomainPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleIceDomain(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.ServerConfigSyncPayload.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(net.godwand.network.ServerConfigSyncPayload::write)
                .decoder(net.godwand.network.ServerConfigSyncPayload::read)
                .consumerMainThread((payload, ctx) -> {
                    handleServerConfigSync(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(net.godwand.network.ServerConfigUpdatePayload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(net.godwand.network.ServerConfigUpdatePayload::write)
                .decoder(net.godwand.network.ServerConfigUpdatePayload::read)
                .consumerMainThread((payload, ctx) -> {
                    var player = ctx.get().getSender();
                    if (player != null) ctx.get().enqueueWork(() -> net.godwand.config.GodWandConfigSync.handleClientUpdate(player, payload));
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(CrimsonNet.Fx.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CrimsonNet.Fx::write)
                .decoder(CrimsonNet.Fx::read)
                .consumerMainThread((payload, ctx) -> {
                    net.godwand.neoforge.client.crimson.CrimsonClient.receive(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(VoidDomain.Sky.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VoidDomain.Sky::write)
                .decoder(VoidDomain.Sky::read)
                .consumerMainThread((payload, ctx) -> {
                    net.godwand.neoforge.client.voidsky.VoidClient.receive(payload);
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(VoidDomain.Stasis.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VoidDomain.Stasis::write)
                .decoder(VoidDomain.Stasis::read)
                .consumerMainThread((payload, ctx) -> {
                    net.godwand.neoforge.client.voidsky.VoidClient.stasis(payload.active());
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(CrimsonNet.Input.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(CrimsonNet.Input::write)
                .decoder(CrimsonNet.Input::read)
                .consumerMainThread((payload, ctx) -> {
                    var player = ctx.get().getSender();
                    if (player != null) net.godwand.neoforge.crimson.CrimsonServer.input(player, payload.keys(), payload.scroll());
                    ctx.get().setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(VoidDomain.Cast.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(VoidDomain.Cast::write)
                .decoder(VoidDomain.Cast::read)
                .consumerMainThread((payload, ctx) -> {
                    var player = ctx.get().getSender();
                    if (player != null) VoidDomain.cast(player);
                    ctx.get().setPacketHandled(true);
                }).add();
    }

    public static void sendToPlayer(ServerPlayer player, GodWandPacket packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToNearby(ServerLevel level, Vec3 pos, double radius, GodWandPacket packet) {
        CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(pos.x, pos.y, pos.z, radius, level.dimension())), packet);
    }

    public static void sendToServer(GodWandPacket packet) {
        CHANNEL.sendToServer(packet);
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleFuga(net.godwand.network.FugaFxPayload payload) { net.godwand.client.FugaRenderer.receive(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleSilentGate(net.godwand.network.SilentGatePayload payload) { net.godwand.client.SilentGateRenderer.receive(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleSwordRain(net.godwand.network.SwordRainPayload payload) { net.godwand.client.SwordRainRenderer.receive(payload); }
    private static void handleIceDomain(net.godwand.network.IceDomainPayload payload) { net.godwand.client.IceDomainCinematic.onPayload(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleEa(net.godwand.network.EaFramePayload payload) { net.godwand.enuma.EaClient.receive(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleBlueRed(net.godwand.network.BlueRedPayload payload) { net.godwand.client.BlueRedRenderer.receive(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleBlockDominion(net.godwand.network.BlockDominionStatePayload payload) { net.godwand.client.BlockDominionRenderer.receive(payload); }
    @OnlyIn(Dist.CLIENT)
    private static void handleServerConfigSync(net.godwand.network.ServerConfigSyncPayload payload) { net.godwand.client.ClientServerConfig.receive(payload); }
    private static void handleSkillAccess(net.godwand.network.SkillAccessPayload payload) {net.godwand.skill.SkillAccess.receive(payload);}
    private static void handleSkillCooldown(net.godwand.network.SkillCooldownPayload payload) {net.godwand.client.SkillCooldownClient.receive(payload);}

    @OnlyIn(Dist.CLIENT)
    private static void handleAtomic(net.godwand.network.AtomicFxPayload payload) { net.godwand.client.AtomicRenderer.receive(payload); }

    @OnlyIn(Dist.CLIENT)
    private static void handleDrillWind(DrillWindPayload payload) {
        DrillWindRenderer.receive(payload);
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleSpatialAura(SpatialAuraPayload payload) {
        SpatialAuraRenderer.receive(payload);
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleCannonPressure(CannonPressurePayload payload) {
        CannonPressureRenderer.receive(payload);
        ImpactDebrisRenderer.receive(payload);
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleSingularityThreads(SingularityThreadsPayload payload) {
        SingularityThreadRenderer.receive(payload);
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleImpactFx(ImpactFxPayload payload) {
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
    }

    @OnlyIn(Dist.CLIENT)
    private static void handleCinematicFx(CinematicFxPayload payload) {
        GodWandCinematicEngine.onCinematicEvent(payload);
    }
}
