package net.godwand.mixin;

import net.godwand.neoforge.client.crimson.KiClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (owner, 2026-12-18) mobs between the Event Horizon close-up camera and the caster hid the caster. */
@Mixin(EntityRenderDispatcher.class)
abstract class VoidPortraitCullMixin {
    @Inject(method="shouldRender",at=@At("HEAD"),cancellable=true)
    private void godwand$clearPortrait(Entity entity,Frustum frustum,double x,double y,double z,CallbackInfoReturnable<Boolean> cir){
        if(VoidClient.hidesFromPortrait(entity)||KiClient.smeared(entity)||net.godwand.enuma.EaClient.hidesCaster(entity,x,y,z))cir.setReturnValue(false);
    }
}
