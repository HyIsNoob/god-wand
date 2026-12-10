package net.godwand.mixin;

import net.godwand.skill.IceTimeDome;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A slowed arrow still strikes as hard as it was shot: its speed given back as it hits. */
@Mixin(AbstractArrow.class)
public abstract class IceTimeArrowMixin {
    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void godwand$iceTimeHit(EntityHitResult hit, CallbackInfo ci) {
        ((IceTimeDome.Paced) this).godwand$restore();
    }
}
