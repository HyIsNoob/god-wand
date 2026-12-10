package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ice Domain's slowed time (after Sandevistan's EntityMixin): under the dome a thing moves {@code factor} as far each tick, and falls slower. */
@Mixin(Entity.class)
public abstract class IceTimeMoveMixin {
    @Shadow public abstract double getGravity();
    @Shadow public abstract Vec3 getDeltaMovement();
    @Shadow public abstract void setDeltaMovement(Vec3 v);

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 godwand$iceTimeMove(Vec3 movement) {
        Entity self = (Entity) (Object) this;
        if (self instanceof Projectile) return movement;   // flown at a slowed speed instead (IceTimeProjectileMixin)
        double f = IceTimeDome.factor(self);
        return f < 1.0 ? movement.scale(f) : movement;
    }

    /** Velocity kept in the thing's own time gains gravity at the slowed pace; a projectile's, already slowed, at its square (an unbent arc). */
    /** (owner, 2026-12-10) a player under the slowed dome turns slowly too: the mouse's turn cut to the factor (the client's own player). */
    @ModifyVariable(method = "turn", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double godwand$iceTimeTurnY(double d) {
        return d * net.godwand.skill.IceTimeDome.factor((Entity) (Object) this);
    }

    @ModifyVariable(method = "turn", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private double godwand$iceTimeTurnX(double d) {
        return d * net.godwand.skill.IceTimeDome.factor((Entity) (Object) this);
    }

    @Inject(method = "applyGravity", at = @At("HEAD"), cancellable = true)
    private void godwand$iceTimeGravity(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        double g = getGravity();
        if (g == 0.0) return;
        double raw = IceTimeDome.factor(self);
        if (raw <= 0.0 || raw >= 1.0) return;
        double f = self instanceof Projectile ? Math.max(0.02, raw) : raw;
        double k = self instanceof Projectile ? f * f : f;
        setDeltaMovement(getDeltaMovement().add(0.0, -g * k, 0.0));
        ci.cancel();
    }

    @Inject(method = "lerpMotion", at = @At("TAIL"))
    private void godwand$iceTimeClientMotion(double x, double y, double z, CallbackInfo ci) {
        if ((Object) this instanceof IceTimeDome.Paced p) p.godwand$syncApplied();
    }
}
