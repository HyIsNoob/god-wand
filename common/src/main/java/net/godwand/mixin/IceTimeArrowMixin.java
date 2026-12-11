package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A slowed arrow still strikes as hard as it was shot: its speed given back as it hits. */
@Mixin(AbstractArrow.class)
public abstract class IceTimeArrowMixin {
    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void godwand$iceTimeHit(EntityHitResult hit, CallbackInfo ci) {
        ((IceTimeDome.Paced) this).godwand$restore();
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"), require = 0)
    private void godwand$iceTimeArrowCrit(net.minecraft.world.level.Level level, net.minecraft.core.particles.ParticleOptions particle,
                                          double x, double y, double z, double vx, double vy, double vz) {
        if (particle == net.minecraft.core.particles.ParticleTypes.CRIT) {
            AbstractArrow self = (AbstractArrow) (Object) this;
            double raw = IceTimeDome.factor(self);
            if (raw > 0.0 && raw < 1.0) {
                double f = Math.max(0.02, raw);
                int stride = Math.max(1, (int) Math.round(1.0 / f));
                if (self.tickCount % stride != 0) return;
                level.addParticle(particle, x, y, z, vx, (vy - 0.2) + 0.2 * f, vz);
                return;
            }
        }
        level.addParticle(particle, x, y, z, vx, vy, vz);
    }
}
