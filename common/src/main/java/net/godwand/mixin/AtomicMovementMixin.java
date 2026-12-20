package net.godwand.mixin;

import net.godwand.skill.AtomicManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class AtomicMovementMixin {
    @Shadow public ServerPlayer player;
    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER),cancellable=true)
    private void godwand$atomicAnchor(ServerboundMovePlayerPacket packet,CallbackInfo ci) {
        // Ice Domain: a caster who left the cutscene with Esc walks off; the first step away lets them go (it was cancelled below, unseen)
        if(packet.hasPosition()) net.godwand.skill.IceDomainManager.noteStep(player,packet.getX(player.getX()),packet.getZ(player.getZ()));
        if(net.godwand.enuma.EaServer.locked(player)||net.godwand.skill.FugaManager.movementLocked(player)||net.godwand.skill.SilentGateManager.movementLocked(player)||net.godwand.skill.SwordRainManager.movementLocked(player)||net.godwand.skill.BlueRedManager.movementLocked(player)||net.godwand.skill.IceDomainManager.movementLocked(player)) {
            if(packet.hasRotation()) {
                float yaw=packet.getYRot(player.getYRot()),pitch=packet.getXRot(player.getXRot());
                if(Float.isFinite(yaw)&&Float.isFinite(pitch)) {player.setYRot(net.minecraft.util.Mth.wrapDegrees(yaw));player.setXRot(net.minecraft.util.Mth.clamp(pitch,-90,90));}
            }
            ci.cancel();return;
        }
        if(AtomicManager.movementLocked(player))ci.cancel();
    }

    @Inject(method="handleAnimate",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER))
    private void godwand$iceThawSwing(net.minecraft.network.protocol.game.ServerboundSwingPacket packet,CallbackInfo ci) {
        if(net.godwand.skill.IceDomainManager.frozen(player)) net.godwand.skill.IceDomainManager.onAttackKey(player);
    }

    @Inject(method="handleUseItem",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER),cancellable=true)
    private void godwand$iceBlockUseItem(net.minecraft.network.protocol.game.ServerboundUseItemPacket packet,CallbackInfo ci) {
        if(net.godwand.skill.IceDomainManager.frozen(player)) ci.cancel();
    }

    @Inject(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER),cancellable=true)
    private void godwand$iceBlockUseItemOn(net.minecraft.network.protocol.game.ServerboundUseItemOnPacket packet,CallbackInfo ci) {
        if(net.godwand.skill.IceDomainManager.frozen(player)) ci.cancel();
    }

    @Inject(method="handleInteract",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER),cancellable=true)
    private void godwand$iceBlockInteract(net.minecraft.network.protocol.game.ServerboundInteractPacket packet,CallbackInfo ci) {
        if(net.godwand.skill.IceDomainManager.frozen(player)) {
            net.godwand.skill.IceDomainManager.onAttackKey(player);
            ci.cancel();
        }
    }

    @Inject(method="handlePlayerAction",at=@At(value="INVOKE",target="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",shift=At.Shift.AFTER),cancellable=true)
    private void godwand$iceBlockAction(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket packet,CallbackInfo ci) {
        if(net.godwand.skill.IceDomainManager.frozen(player)) {
            if(packet.getAction()==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK)
                net.godwand.skill.IceDomainManager.onAttackKey(player);
            ci.cancel();
        }
    }
}
