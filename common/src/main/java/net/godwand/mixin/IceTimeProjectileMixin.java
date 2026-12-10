package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ice Domain's slowed time for projectiles (after Sandevistan's ProjectileEntityMixin): on entering the dome its speed is scaled down, on
 * leaving given back; server and client do the same, so the client's own flight matches the server's and nothing snaps back. (An arrow
 * runs Projectile.tick first, before it moves.) A stop holds it by skipping ticks instead.
 */
@Mixin(Projectile.class)
public abstract class IceTimeProjectileMixin implements IceTimeDome.Paced {
    @Unique private double godwand$applied = 1.0;
    @Unique private double godwand$speed;

    @Inject(method = "tick", at = @At("HEAD"))
    private void godwand$iceTimeTick(CallbackInfo ci) {
        godwand$pace();
    }

    @Override
    public void godwand$pace() {
        Projectile self = (Projectile) (Object) this;
        double f = Math.max(0.02, IceTimeDome.factor(self));
        if (f == godwand$applied) {
            // the air slows it as much a tick as it would at full speed; given back so it loses speed at the slowed pace (0.99: an arrow's)
            if (f < 1.0) self.setDeltaMovement(self.getDeltaMovement().scale(Math.pow(0.99, f - 1.0)));
            return;
        }
        Vec3 v = self.getDeltaMovement();
        if (godwand$applied >= 1.0) godwand$speed = v.length();
        if (f >= 1.0) {
            // out of the dome (or time let go): its old speed back, along the way it now flies
            if (v.lengthSqr() > 1e-8 && godwand$speed > 0) self.setDeltaMovement(v.normalize().scale(godwand$speed));
        } else {
            self.setDeltaMovement(v.scale(f / godwand$applied));
        }
        godwand$applied = f;
        self.hasImpulse = true;
    }

    @Override
    public void godwand$restore() {
        Projectile self = (Projectile) (Object) this;
        Vec3 v = self.getDeltaMovement();
        if (godwand$applied < 1.0 && v.lengthSqr() > 1e-8) self.setDeltaMovement(v.normalize().scale(godwand$speed));
    }
}
