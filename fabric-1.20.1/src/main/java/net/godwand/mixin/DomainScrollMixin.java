package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.MouseHandler.class)
abstract class DomainScrollMixin {
    @Inject(method="onScroll",at=@At("HEAD"),cancellable=true)
    private void godwand$scroll(long window,double x,double y,CallbackInfo ci){
        if(window!=net.minecraft.client.Minecraft.getInstance().getWindow().getWindow())return;
        var event=new DomainEvents.InputEvent(false,y);
        CrimsonClient.wheel(event);
        if(event.canceled)ci.cancel();
    }
}
