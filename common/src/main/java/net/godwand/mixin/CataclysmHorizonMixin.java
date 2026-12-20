package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Cataclysm moves to HomePos even when the dimension change was denied.
// This runs outside serverAiStep and can strand the boss in an unloaded pocket chunk.
@Pseudo
@Mixin(targets = {
    "com.github.L_Ender.cataclysm.entity.AnimationMonster.BossMonsters.LLibrary_Boss_Monster",
    "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.IABoss_monster"
}, remap = false)
abstract class CataclysmHorizonMixin {
    @Inject(method = "ReturnToHome()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void godwand$deferHome(CallbackInfo ci) {
        if (HorizonRoom.deferBossHome((Entity)(Object)this)) ci.cancel();
    }
}
