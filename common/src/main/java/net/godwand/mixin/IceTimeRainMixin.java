package net.godwand.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ice Domain's held time over the rain: under a shut dome it falls at the dome's speed, and not at all when time is stopped. */
@Mixin(LevelRenderer.class)
public abstract class IceTimeRainMixin {
    @Shadow private int ticks;
    private static int godwand$rainTicks;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void godwand$rainHeld(LightTexture light, float partial, double x, double y, double z, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.rainHeld(new net.minecraft.world.phys.Vec3(x, y, z))) ci.cancel();
    }

    @ModifyVariable(method = "renderSnowAndRain", at = @At("HEAD"), argsOnly = true)
    private float godwand$rainPartial(float partial) {
        double v = net.godwand.client.IceDomainCinematic.rainClock(ticks, partial, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        godwand$rainTicks = (int) Math.floor(v);
        return (float) (v - Math.floor(v));
    }

    @Redirect(method = "renderSnowAndRain", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/LevelRenderer;ticks:I"))
    private int godwand$rainTicks(LevelRenderer self) {
        return godwand$rainTicks;
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void godwand$rainSplash(Camera camera, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.rainHeld(camera.getPosition())) ci.cancel();
    }
}
