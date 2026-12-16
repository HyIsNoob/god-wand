package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.server.level.ServerPlayer.class)
abstract class HorizonPlayerMixin {
    @Inject(method="teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;",at=@At("HEAD"),cancellable=true)
    private void godwand$travel(net.minecraft.world.level.portal.TeleportTransition transition,CallbackInfoReturnable<?> ci){
        Entity e=(Entity)(Object)this;
        if(e.level()!=transition.newLevel()?HorizonRoom.denyTravel(e,transition.newLevel().dimension()):
            (VoidDomain.locked(e)||VoidDomain.blocked(e,transition.position())))ci.setReturnValue(null);
    }
}
