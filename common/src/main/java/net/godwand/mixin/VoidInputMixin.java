package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class VoidInputMixin {
    @Inject(method="handleKeybinds",at=@At("HEAD"),cancellable=true)
    private void godwand$lock(CallbackInfo ci){
        net.godwand.client.WandKeys.mirror((net.minecraft.client.Minecraft)(Object)this);
        if(VoidClient.heldStill()){
            // Discard queued clicks instead of firing them all when time resumes.
            net.minecraft.client.KeyMapping.releaseAll();
            ci.cancel();
        }
    }
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void godwand$domain(CallbackInfo ci){
        if(VoidClient.heldStill()||VoidClient.intercept())ci.cancel();
    }
}
