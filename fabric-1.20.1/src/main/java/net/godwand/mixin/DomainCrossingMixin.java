package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ClientPacketListener.class)
abstract class DomainCrossingMixin {
    @ModifyArg(method="handleRespawn", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private Screen godwand$crossing(Screen vanilla) {
        var mc=Minecraft.getInstance();
        if(!(vanilla instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen)||mc.level==null||mc.player==null)return vanilla;
        boolean entering=mc.level.dimension()==HorizonRoom.KEY;
        boolean leaving=mc.player.level().dimension()==HorizonRoom.KEY;
        return entering||leaving?new VoidClient.Crossing(entering):vanilla;
    }
}
