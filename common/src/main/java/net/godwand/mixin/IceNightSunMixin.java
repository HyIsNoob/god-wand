package net.godwand.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (owner, 2026-12-10: "trời đang tối mà zombie bị cháy") the domain's night is the clients' only; under it the undead do not burn. */
@Mixin(Mob.class)
public abstract class IceNightSunMixin {
    @Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
    private void godwand$iceNight(CallbackInfoReturnable<Boolean> cir) {
        if (net.godwand.skill.IceDomainManager.underNight((Mob) (Object) this)) cir.setReturnValue(false);
    }
}
