package net.godwand.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Auto-jump would hop before the higher step gets to carry the player up. */
@Mixin(LocalPlayer.class)
public abstract class KiStrideMixin {
    @Inject(method = "canAutoJump", at = @At("HEAD"), cancellable = true)
    private void godwand$noHop(CallbackInfoReturnable<Boolean> cir) {
        if (net.godwand.skill.KiServer.strides((LocalPlayer) (Object) this)) cir.setReturnValue(false);
    }
}
