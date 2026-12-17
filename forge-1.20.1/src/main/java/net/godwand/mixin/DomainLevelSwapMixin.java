package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the 1.20.1 {@code ProgressScreen} ("Joining world..." dirt screen) shown inside
 * {@link Minecraft#setLevel(ClientLevel)} before {@code updateLevelInEngines} runs (which can stall
 * noticeably with Distant Horizons) with {@link VoidClient.Crossing} when entering or leaving Event Horizon.
 */
@Mixin(Minecraft.class)
abstract class DomainLevelSwapMixin {
    @Shadow public ClientLevel level;
    @Unique private int godwand$swapMode;

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void godwand$captureSwap(ClientLevel next, CallbackInfo ci) {
        boolean entering = next != null && next.dimension() == HorizonRoom.KEY;
        boolean leaving = this.level != null && this.level.dimension() == HorizonRoom.KEY;
        this.godwand$swapMode = entering ? 1 : (leaving ? -1 : 0);
    }

    @ModifyArg(method = "setLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private Screen godwand$replaceProgressScreen(Screen vanilla) {
        int mode = this.godwand$swapMode;
        this.godwand$swapMode = 0;
        if (mode == 0) return vanilla;
        return new VoidClient.Crossing(mode > 0);
    }

    @Inject(method = "setLevel", at = @At("RETURN"))
    private void godwand$clearSwap(ClientLevel next, CallbackInfo ci) {
        this.godwand$swapMode = 0;
    }
}
