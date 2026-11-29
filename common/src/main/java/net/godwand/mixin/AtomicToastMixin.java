package net.godwand.mixin;

import net.godwand.client.AtomicCinematic;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ToastComponent.class)
public abstract class AtomicToastMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void godwand$atomicDeferToasts(CallbackInfo ci) { if(AtomicCinematic.active()||net.godwand.client.FugaCinematic.active()||net.godwand.client.SilentGateCinematic.active()||net.godwand.client.SwordRainCinematic.active()||net.godwand.client.IceDomainCinematic.active())ci.cancel(); }
}
