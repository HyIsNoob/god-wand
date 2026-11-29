package net.godwand.mixin;

import net.godwand.client.AtomicCinematic;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class AtomicGuiMixin {
    @Inject(method={"renderCrosshair","renderHotbarAndDecorations","renderChat","renderScoreboardSidebar","renderTabList","renderEffects","renderOverlayMessage","renderTitle"},at=@At("HEAD"),cancellable=true)
    private void godwand$atomicHideCrosshair(CallbackInfo ci) { if(AtomicCinematic.active()||net.godwand.client.FugaCinematic.active()||net.godwand.client.SilentGateCinematic.active()||net.godwand.client.SwordRainCinematic.active()||net.godwand.client.IceDomainCinematic.active()||net.godwand.client.PurpleCinematic.active())ci.cancel(); }
}
