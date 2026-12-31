package net.godwand.mixin;

import net.godwand.skill.BlockDominionManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Intercepts real incoming damage for Block Dominion defense (costs 1 block only when real damage lands). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void godwand$recoverHeld(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide()) return;
        BlockDominionManager.recoverGravity(self);
        if (self instanceof net.minecraft.world.entity.Mob mob) net.godwand.skill.IceDomainManager.recoverAi(mob);
    }

    @Inject(method = "randomTeleport", at = @At("HEAD"), cancellable = true)
    private void godwand$holdMob(CallbackInfoReturnable<Boolean> ci) {
        if ((Object)this instanceof net.minecraft.world.entity.Mob mob
                && net.godwand.neoforge.voidsky.VoidDomain.locked(mob)) ci.setReturnValue(false);
    }

    @Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
    private void godwand$stride(CallbackInfoReturnable<Float> cir) {
        // A little over one block, so soul sand, mud, a path or farmland still leads onto the next block.
        if ((Object) this instanceof net.minecraft.world.entity.player.Player player && cir.getReturnValueF() < net.godwand.skill.KiServer.STRIDE
                && net.godwand.skill.KiServer.strides(player)) cir.setReturnValue(net.godwand.skill.KiServer.STRIDE);
    }

    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void godwand$shrugEffect(net.minecraft.world.effect.MobEffectInstance effect, net.minecraft.world.entity.Entity giver, CallbackInfoReturnable<Boolean> cir) {
        if (effect.getEffect().value().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL
                && net.godwand.skill.KiServer.shrugs((LivingEntity) (Object) this, giver)) cir.setReturnValue(false);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void godwand$blockDominionDefend(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player
                && (net.godwand.skill.SpatialPathWalker.tryBlockInfinityDamage(player, source, amount)
                || BlockDominionManager.tryAbsorbDamage(player, source, amount))) {
            cir.setReturnValue(false);
            return;
        }
        if (net.godwand.skill.IceDomainManager.onHurt((LivingEntity) (Object) this, source, amount)) {
            cir.setReturnValue(true);
        }
    }
}
