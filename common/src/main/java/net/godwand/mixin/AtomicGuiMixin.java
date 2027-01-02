package net.godwand.mixin;

import net.godwand.client.AtomicCinematic;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Priority 500 ensures we cancel the entire HUD pass BEFORE default-priority (1000) third-party HUD mods
 * (such as Xaero's Minimap) and loader HUD layer hooks render during God Wand cutscenes, while still drawing
 * God Wand's own cinematic bars, impact frames, and skip hints.
 */
@Mixin(value = Gui.class, priority = 500)
public abstract class AtomicGuiMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void godwand$atomicHideHud(GuiGraphics graphics, DeltaTracker timer, CallbackInfo ci) {
        if (AtomicCinematic.active()
                || net.godwand.client.FugaCinematic.active()
                || net.godwand.client.SilentGateCinematic.active()
                || net.godwand.client.SwordRainCinematic.active()
                || net.godwand.client.IceDomainCinematic.hidesHand()
                || net.godwand.client.PurpleCinematic.active()
                || net.godwand.client.EaPortable.hideHud()
                || net.godwand.neoforge.client.crimson.DisintegrationClient.cutscene()) {
            net.godwand.client.CustomImpactFrameOverlay.render(graphics, timer);
            AtomicCinematic.render(graphics, timer);
            net.godwand.client.FugaCinematic.render(graphics, timer);
            net.godwand.client.SilentGateCinematic.render(graphics, timer);
            net.godwand.client.SwordRainCinematic.render(graphics, timer);
            // (owner, 2026-12-06: "kết hợp blackbar nữa") its bars were never drawn: the HUD event it hangs on is cancelled here
            net.godwand.client.IceDomainCinematic.render(graphics, timer);
            net.godwand.client.EaPortable.renderHud(graphics);
            if (net.godwand.neoforge.client.crimson.DisintegrationClient.cutscene()) {
                net.godwand.neoforge.client.crimson.DisintegrationClient.hud(graphics);
            }
            ci.cancel();
        }
    }
}
