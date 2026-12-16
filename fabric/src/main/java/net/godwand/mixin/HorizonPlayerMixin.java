package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.server.level.ServerPlayer.class)
abstract class HorizonPlayerMixin {
    @Inject(method="changeDimension",at=@At("HEAD"),cancellable=true)
    private void godwand$travel(net.minecraft.world.level.portal.DimensionTransition transition,CallbackInfoReturnable<?> ci){
        Entity e=(Entity)(Object)this;
        if(e.level()!=transition.newLevel()?HorizonRoom.denyTravel(e,transition.newLevel().dimension()):
            (VoidDomain.locked(e)||VoidDomain.blocked(e,transition.pos())))ci.setReturnValue(null);
    }
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true)
    private void godwand$teleport(net.minecraft.server.level.ServerLevel target,double x,double y,double z,
            java.util.Set<?> flags,float yaw,float pitch,CallbackInfoReturnable<Boolean> ci){
        Entity e=(Entity)(Object)this;
        if(e.level()!=target?HorizonRoom.denyTravel(e,target.dimension()):
            VoidDomain.locked(e)||VoidDomain.blocked(e,new net.minecraft.world.phys.Vec3(x,y,z)))ci.setReturnValue(false);
    }
}
