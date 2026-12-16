package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.Minecraft.class)
abstract class DomainInteractionMixin {
    @Inject(method="startAttack",at=@At("HEAD"),cancellable=true)
    private void godwand$attack(CallbackInfoReturnable<Boolean> ci){
        var event=new DomainEvents.InputEvent(true,0);
        CrimsonClient.interact(event);
        if(event.canceled)ci.setReturnValue(false);
    }
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void godwand$use(CallbackInfo ci){
        var event=new DomainEvents.InputEvent(false,0);
        CrimsonClient.interact(event);
        if(event.canceled)ci.cancel();
    }
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void godwand$hold(CallbackInfo ci){
        var player=net.minecraft.client.Minecraft.getInstance().player;
        if(player!=null&&net.godwand.neoforge.crimson.CrimsonServer.equipped(player))ci.cancel();
    }
}
