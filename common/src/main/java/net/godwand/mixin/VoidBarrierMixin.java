package net.godwand.mixin;

import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class VoidBarrierMixin {
    @Inject(method="teleportTo(DDD)V",at=@At("HEAD"),cancellable=true)
    private void godwand$teleportMob(double x,double y,double z,CallbackInfo ci){
        Entity e=(Entity)(Object)this;
        if(e instanceof Mob&&(VoidDomain.locked(e)||VoidDomain.blocked(e,new Vec3(x,y,z))))ci.cancel();
    }

    @Inject(method="move",at=@At("HEAD"),cancellable=true)
    private void godwand$barrier(MoverType type,Vec3 movement,CallbackInfo ci){
        Entity e=(Entity)(Object)this;
        if(VoidDomain.stunned(e)){e.setDeltaMovement(Vec3.ZERO);ci.cancel();return;}
        if(e.level().isClientSide||!VoidDomain.present())return;
        if(VoidDomain.blocked(e,e.position().add(movement))){
            e.setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }
}
