package net.godwand.mixin;

import net.godwand.skill.BlockDominionManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents high-speed sprint/jump/water hunger exhaustion while flying on Block Dominion wings,
 * lets players sneak smoothly atop their virtual Sky Pillar without vanilla edge-guard freezing them,
 * and suppresses vanilla Elytra gliding during Block Wings, Sky Pillar, and skill cutscenes.
 */
@Mixin(Player.class)
public abstract class BlockDominionFlightExhaustionMixin {
    @Inject(method = "causeFoodExhaustion", at = @At("HEAD"), cancellable = true)
    private void godwand$blockDominionNoFlightExhaustion(float exhaustion, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && BlockDominionManager.isWingFlying(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"), cancellable = true)
    private void godwand$allowPillarSneaking(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> cir) {
        boolean perched = (Object) this instanceof ServerPlayer sp
                ? BlockDominionManager.isPerchedOnPillar(sp)
                : ((Object) this instanceof Player p && BlockDominionManager.isClientPerchedOnPillar(p.getId()));
        if (perched) {
            cir.setReturnValue(movement);
        }
    }

    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void godwand$suppressTryElytra(CallbackInfoReturnable<Boolean> cir) {
        boolean suppress = (Object) this instanceof ServerPlayer sp
                ? BlockDominionManager.shouldSuppressElytraServer(sp)
                : ((Object) this instanceof Player p && BlockDominionManager.isClientElytraSuppressed(p.getId()));
        if (suppress) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startFallFlying", at = @At("HEAD"), cancellable = true)
    private void godwand$suppressStartElytra(CallbackInfo ci) {
        boolean suppress = (Object) this instanceof ServerPlayer sp
                ? BlockDominionManager.shouldSuppressElytraServer(sp)
                : ((Object) this instanceof Player p && BlockDominionManager.isClientElytraSuppressed(p.getId()));
        if (suppress) {
            ci.cancel();
        }
    }

    @Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
    private void godwand$suppressWingSwimming(CallbackInfo ci) {
        boolean flying = (Object) this instanceof ServerPlayer sp
                ? BlockDominionManager.isWingFlying(sp) || net.godwand.skill.KiServer.flies(sp)
                // The side check keeps a dedicated server from loading KiClient.
                : ((Object) this instanceof Player p && p.level().isClientSide()
                        && (BlockDominionManager.isClientWingFlying(p.getId()) || net.godwand.neoforge.client.crimson.KiClient.flies(p)));
        if (flying) {
            ((Player) (Object) this).setSwimming(false);
            ci.cancel();
        }
    }
}
