package net.godwand.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles under Ice Domain's dome hang where they are on the ticks its slowed clock holds back (rain splashes, smoke, sparks). */
@Mixin(ParticleEngine.class)
public abstract class IceTimeParticleMixin {
    @Inject(method = "tickParticle", at = @At("HEAD"), cancellable = true)
    private void godwand$iceTime(Particle particle, CallbackInfo ci) {
        int action = net.godwand.client.IceDomainCinematic.holdOrPruneParticle(particle.getBoundingBox().getCenter());
        if (action == 0) return;
        if (action == 2) {
            particle.remove();
            ci.cancel();
            return;
        }
        IceParticleAccessor a = (IceParticleAccessor) particle;
        a.godwand$setXo(a.godwand$x()); a.godwand$setYo(a.godwand$y()); a.godwand$setZo(a.godwand$z());
        ci.cancel();
    }
}
