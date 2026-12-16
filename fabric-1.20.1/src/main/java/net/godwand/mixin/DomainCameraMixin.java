package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.godwand.client.DomainRoll;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;

@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class DomainCameraMixin {
    @Inject(method="renderLevel",at=@At("HEAD"))
    private void godwand$prepare(CallbackInfo ci){
        DomainRoll.degrees=0;
        VoidClient.beginFrame();
    }
    @Inject(method="renderLevel",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",shift=At.Shift.AFTER))
    private void godwand$angle(float tick,long end,PoseStack pose,CallbackInfo ci){
        var view=new DomainEvents.ViewportEvent(0,0,DomainRoll.degrees);
        VoidClient.arrivalShake(view);
        if(view.roll!=0)pose.mulPose(Axis.ZP.rotationDegrees(view.roll));
        if(view.pitch!=0)pose.mulPose(Axis.XP.rotationDegrees(view.pitch));
        if(view.yaw!=0)pose.mulPose(Axis.YP.rotationDegrees(view.yaw));
    }
    @Inject(method="getFov",at=@At("RETURN"),cancellable=true)
    private void godwand$zoom(net.minecraft.client.Camera camera,float partial,boolean configured,CallbackInfoReturnable<Double> ci){
        var fov=ci.getReturnValue();
        double next=CrimsonClient.lens(fov,configured);
        if(next!=fov)ci.setReturnValue(next);
    }
}
