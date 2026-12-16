package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.player.KeyboardInput.class)
abstract class DomainMovementMixin {
    @Inject(method="tick",at=@At("TAIL"))
    private void godwand$stop(CallbackInfo ci){
        VoidClient.movement(new DomainEvents.MovementInputUpdateEvent((net.minecraft.client.player.Input)(Object)this));
    }
}
