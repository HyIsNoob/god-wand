package net.godwand.mixin;

import net.godwand.client.BlockDominionInput;
import net.godwand.client.BlueRedInput;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** On Blue/Red, Block Dominion and during an Ea cast, left click triggers skill input instead of attacking or mining. */
@Mixin(Minecraft.class)
public abstract class BlueRedAttackMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void godwand$eaUse(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (net.godwand.enuma.EaClient.armed(client)) {
            net.godwand.enuma.EaClient.tap();
            ci.cancel();
        } else if (godwand$sceneLocked()) {
            // A fresh press is the wand's second click and never reaches the block ahead. A held one is not a press.
            if (!BlueRedInput.useWasDown) {
                BlueRedInput.useWasDown = true;
                for (var hand : net.minecraft.world.InteractionHand.values()) {
                    var stack = client.player.getItemInHand(hand);
                    if (!(stack.getItem() instanceof net.godwand.item.GodWandItem)) continue;
                    int mode = net.godwand.item.GodWandItem.getSkillMode(stack);
                    if (mode != net.godwand.item.GodWandItem.MODE_FUGA && mode != net.godwand.item.GodWandItem.MODE_ATOMIC) continue;
                    client.gameMode.useItem(client.player, hand);
                    break;
                }
            }
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void godwand$useHeld(CallbackInfo ci) {
        BlueRedInput.useWasDown = ((Minecraft) (Object) this).options.keyUse.isDown();
    }

    private static boolean godwand$sceneLocked() {
        return net.godwand.client.AtomicCinematic.movementLocked() || net.godwand.client.FugaCinematic.movementLocked();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void godwand$blueInsteadOfAttack(CallbackInfoReturnable<Boolean> cir) {
        Minecraft client = (Minecraft) (Object) this;
        if (net.godwand.enuma.EaClient.locked() || godwand$sceneLocked() || BlueRedInput.eligible(client.player)) {
            cir.setReturnValue(false);
        } else if (BlockDominionInput.eligible(client.player)) {
            BlockDominionInput.onStartAttack(client);
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void godwand$blueInsteadOfMining(boolean leftClick, CallbackInfo ci) {
        BlueRedInput.attackHeld = leftClick; // controller mods (Controllable) feed the hold here, never through keyAttack
        Minecraft client = (Minecraft) (Object) this;
        if (net.godwand.enuma.EaClient.locked() || godwand$sceneLocked() || BlueRedInput.eligible(client.player) || BlockDominionInput.eligible(client.player)
                || net.godwand.skill.SkillAccess.allows(client.player, net.godwand.skill.KiServer.MODE) && net.godwand.skill.KiServer.equipped(client.player)) ci.cancel();
    }
}
