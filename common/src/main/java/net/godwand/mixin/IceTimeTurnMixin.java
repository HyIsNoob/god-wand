package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (owner, 2026-12-10: at 0.1 time "mob xoay tốc độ bình thường") slowed time slows a creature's turning too: what its tick turned it
 * by (body, head, look) is cut to the dome's factor, as its moving already is. Server side only: the client follows the server's turns.
 */
@Mixin(LivingEntity.class)
public abstract class IceTimeTurnMixin {
    @Unique private float godwand$yRot, godwand$xRot, godwand$head, godwand$body;

    @Inject(method = "tick", at = @At("HEAD"))
    private void godwand$turnFrom(CallbackInfo ci) {
        LivingEntity e = (LivingEntity) (Object) this;
        godwand$yRot = e.getYRot();
        godwand$xRot = e.getXRot();
        godwand$head = e.yHeadRot;
        godwand$body = e.yBodyRot;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void godwand$turnSlowed(CallbackInfo ci) {
        LivingEntity e = (LivingEntity) (Object) this;
        if (e.level().isClientSide || e instanceof net.minecraft.world.entity.player.Player) return;   // a player turns on their own client
        double f = IceTimeDome.factor(e);
        if (f >= 1.0) return;
        e.setYRot(godwand$turn(godwand$yRot, e.getYRot(), f));
        e.setXRot((float) (godwand$xRot + (e.getXRot() - godwand$xRot) * f));
        e.setYHeadRot(godwand$turn(godwand$head, e.yHeadRot, f));
        e.yBodyRot = godwand$turn(godwand$body, e.yBodyRot, f);
    }

    @Unique
    private static float godwand$turn(float from, float to, double f) {
        return (float) (from + Mth.wrapDegrees(to - from) * f);
    }
}
