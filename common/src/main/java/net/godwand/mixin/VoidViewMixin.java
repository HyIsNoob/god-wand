package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class VoidViewMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setPosition(Vec3 p);
    @Shadow protected abstract void setRotation(float yaw,float pitch,float roll);
    @Inject(method="setup",at=@At("TAIL"))
    private void godwand$portrait(BlockGetter w,Entity e,boolean third,boolean mirror,float delta,CallbackInfo ci){
        var shot=VoidClient.portrait(e,delta);
        if(shot==null)return;
        detached=true;
        setPosition(shot.pos());
        setRotation(shot.yaw(),shot.pitch(),shot.roll());
    }
}
