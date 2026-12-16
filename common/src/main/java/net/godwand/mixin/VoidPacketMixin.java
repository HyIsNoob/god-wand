package net.godwand.mixin;

import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.server.network.ServerGamePacketListenerImpl.class)
abstract class VoidPacketMixin {
    @Shadow public ServerPlayer player;
    private static final String THREAD="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";
    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void godwand$step(net.minecraft.network.protocol.game.ServerboundMovePlayerPacket packet,CallbackInfo ci){
        if(!VoidDomain.present())return;
        // Client movement also reports server-applied impulses. Keep the boundary check.
        if(!packet.hasPosition())return;
        Vec3 p=player.position();
        Vec3 end=new Vec3(packet.getX(p.x),packet.getY(p.y),packet.getZ(p.z));
        if(VoidDomain.blocked(player,end)){
            player.connection.teleport(p.x,p.y,p.z,player.getYRot(),player.getXRot());
            ci.cancel();
        }
    }
    @Inject(method={"handlePlayerAction","handleUseItem","handleUseItemOn","handleInteract",
        "handleAnimate","handleSetCarriedItem","handlePlayerCommand","handleContainerClick",
        "handleContainerButtonClick","handleMoveVehicle","handlePlayerInput","handlePlayerAbilities"},
        at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void godwand$denyAction(CallbackInfo ci){
        if(VoidDomain.locked(player))ci.cancel();
    }
}
