package net.godwand.mixin;

import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class VoidMotionMixin {
    @Inject(method="move",at=@At("HEAD"),cancellable=true)
    private void godwand$wall(MoverType type,Vec3 step,CallbackInfo ci){
        if((Object)this instanceof net.minecraft.client.player.LocalPlayer p&&
            (net.godwand.neoforge.client.crimson.CrimsonClient.casting()||net.godwand.neoforge.client.voidsky.VoidClient.stop(p,step))){
            p.setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }
    @Inject(method="turn",at=@At("HEAD"),cancellable=true)
    private void godwand$noTurn(double x,double y,CallbackInfo ci){
        if((Object)this instanceof net.minecraft.client.player.LocalPlayer&&
            (net.godwand.neoforge.client.crimson.CrimsonClient.casting()||net.godwand.neoforge.client.voidsky.VoidClient.heldStill()))ci.cancel();
    }
}
