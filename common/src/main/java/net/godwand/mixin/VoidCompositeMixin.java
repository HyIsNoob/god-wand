package net.godwand.mixin;

import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Order matters: Iris final color, then the arena, then deferred Purple and its bloom.
@Mixin(value=net.godwand.client.AtomicPostFx.class,remap=false)
abstract class VoidCompositeMixin {
    @Inject(method="renderAfterWorld",at=@At("HEAD"))
    private static void godwand$horizon(CallbackInfo ci){
        net.godwand.client.GodWandPrewarm.render(net.minecraft.client.Minecraft.getInstance());
        VoidClient.composite();
        net.godwand.neoforge.client.crimson.CrimsonClient.composite();
    }
}
