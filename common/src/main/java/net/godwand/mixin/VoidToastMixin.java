package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ToastComponent.class)
abstract class VoidToastMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void godwand$defer(CallbackInfo ci){
        if (VoidClient.hideToasts() || net.godwand.neoforge.client.crimson.CrimsonClient.framing() || net.godwand.client.EaPortable.hideToasts()
                || net.godwand.neoforge.client.crimson.KiClient.cutscene()) ci.cancel();
    }
}
