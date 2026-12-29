package net.godwand.mixin;

import net.godwand.client.AtomicCinematic;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class AtomicKeyboardMixin {
    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true)
    private void godwand$skipAtomic(long window,int key,int scan,int action,int modifiers,CallbackInfo ci) {
        var client=Minecraft.getInstance();
        if (window==client.getWindow().getWindow() && action==GLFW.GLFW_PRESS && client.screen==null
                && (key==GLFW.GLFW_KEY_ESCAPE || client.options.keyTogglePerspective.matches(key,scan)))
            if(net.godwand.client.EaPortable.skipCamera()||net.godwand.neoforge.client.crimson.KiClient.skipCamera()||net.godwand.neoforge.client.crimson.DisintegrationClient.skipCamera()) { ci.cancel(); return; }
        if(window==client.getWindow().getWindow()&&key==GLFW.GLFW_KEY_ESCAPE&&action==GLFW.GLFW_PRESS&&client.screen==null&&(net.godwand.client.SwordRainCinematic.escape()||net.godwand.client.IceDomainCinematic.escape()||net.godwand.neoforge.client.crimson.CrimsonClient.escapeShoulder())) { ci.cancel(); return; }
        if(window==client.getWindow().getWindow()&&key==GLFW.GLFW_KEY_ESCAPE&&action==GLFW.GLFW_PRESS
                &&client.screen==null&&(AtomicCinematic.active()||net.godwand.client.FugaCinematic.active()||net.godwand.client.SilentGateCinematic.active())) {
            AtomicCinematic.skip();
            net.godwand.client.FugaCinematic.skip();
            net.godwand.client.SilentGateCinematic.escape();
            ci.cancel();
        }
    }
}
