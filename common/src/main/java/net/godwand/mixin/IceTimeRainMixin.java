package net.godwand.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ice Domain's held time over the rain: under a shut dome it falls at the dome's speed, and not at all when time is stopped. */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class IceTimeRainMixin {
    @Shadow private int ticks;
    @Unique private int godwand$rainTicks;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void godwand$rainHeld(LightTexture light, float partial, double x, double y, double z, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.rainHeld(new net.minecraft.world.phys.Vec3(x, y, z))) ci.cancel();
    }

    @ModifyVariable(method = "renderSnowAndRain", at = @At("HEAD"), argsOnly = true)
    private float godwand$rainPartial(float partial) {
        // Five Celestial Pillars supplies both parts of the weather clock through its own hooks.
        if (net.godwand.platform.Services.PLATFORM.isModLoaded("tickinghours")) {
            godwand$rainTicks = ticks;
            return partial;
        }
        double v = net.godwand.client.IceDomainCinematic.rainClock(ticks, partial, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        godwand$rainTicks = (int) Math.floor(v);
        return (float) (v - Math.floor(v));
    }

    @ModifyExpressionValue(method = "renderSnowAndRain", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/LevelRenderer;ticks:I"), require = 0)
    private int godwand$rainTicks(int original) {
        // Preserve a clock already frozen by another mod, e.g. Ultimate Time Stop.
        return original == ticks ? godwand$rainTicks : original;
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void godwand$rainSplash(Camera camera, CallbackInfo ci) {
        if (net.godwand.client.IceDomainCinematic.rainHeld(camera.getPosition())) ci.cancel();
    }
}
