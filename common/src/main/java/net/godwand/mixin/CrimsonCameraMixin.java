package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CrimsonCameraMixin {
    @Shadow private boolean detached;
    @Shadow public abstract Vec3 getPosition();
    @Shadow public abstract float getXRot();
    @Shadow public abstract float getYRot();
    @Shadow public abstract float getRoll();
    @Shadow protected abstract void setRotation(float yaw,float pitch,float roll);
    @Shadow protected abstract void setPosition(Vec3 pos);
    @Inject(method="setup",at=@At("TAIL"))
    private void crimson$view(BlockGetter level,Entity entity,boolean third,boolean mirrored,float delta,CallbackInfo ci){
        var v=CrimsonClient.camera(entity,delta,getPosition(),getYRot(),getXRot(),getRoll());
        if(v==null)return;
        if(v.detached())detached=true;
        else if(third && KiClient.castingWave() && v.pos().distanceToSqr(entity.getEyePosition(delta))<.001)
            detached=false;
        setPosition(v.pos());setRotation(v.yaw(),v.pitch(),v.roll());
    }
}
