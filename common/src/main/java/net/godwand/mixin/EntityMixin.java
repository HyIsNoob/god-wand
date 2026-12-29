package net.godwand.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method="isInvulnerableTo",at=@At("HEAD"),cancellable=true)
    private void godwand$atomicProtection(net.minecraft.world.damagesource.DamageSource source,CallbackInfoReturnable<Boolean> cir) {
        if((Object)this instanceof net.minecraft.server.level.ServerPlayer player && (net.godwand.enuma.EaServer.invulnerable(player)||net.godwand.skill.KiServer.invulnerable(player)||net.godwand.skill.DisintegrationServer.invulnerable(player)||net.godwand.skill.AtomicManager.invulnerable(player)||net.godwand.skill.FugaManager.invulnerable(player)||net.godwand.skill.SilentGateManager.invulnerable(player)||net.godwand.skill.SwordRainManager.invulnerable(player)||net.godwand.skill.BlueRedManager.invulnerable(player)||net.godwand.skill.IceDomainManager.invulnerable(player)))
            cir.setReturnValue(true);
    }

    /**
     * Vô hiệu hóa hiệu ứng phát sáng outline cho toàn bộ khối BlockDisplay
     */
    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    private void godwand$preventDisplacedIsGlowing(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.getTags().contains("godwand_displaced")) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hasGlowingTag", at = @At("HEAD"), cancellable = true)
    private void godwand$preventDisplacedHasGlowingTag(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.getTags().contains("godwand_displaced")) {
            cir.setReturnValue(false);
        }
    }

    /** Boss mods grab a player by making them a passenger, which would end the Enuma Elish cutscene. */
    @Inject(method="startRiding(Lnet/minecraft/world/entity/Entity;Z)Z",at=@At("HEAD"),cancellable=true)
    private void godwand$enumaGrab(Entity vehicle,boolean force,CallbackInfoReturnable<Boolean> cir) {
        if((Object)this instanceof net.minecraft.server.level.ServerPlayer player && net.godwand.enuma.EaServer.locked(player)) cir.setReturnValue(false);
    }
}
