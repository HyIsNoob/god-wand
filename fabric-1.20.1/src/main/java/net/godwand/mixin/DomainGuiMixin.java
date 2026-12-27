package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.gui.Gui.class)
abstract class DomainGuiMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void godwand$hide(net.minecraft.client.gui.GuiGraphics graphics,float partial,CallbackInfo ci){
        if(net.godwand.neoforge.client.crimson.KiClient.cutscene()){
            net.godwand.neoforge.client.crimson.KiClient.hud(graphics);
            ci.cancel();
            return;
        }
        var event=new DomainEvents.Cancel();
        VoidClient.hud(event);
        CrimsonClient.cinematic(event);
        if(event.canceled)ci.cancel();
    }
}
