package net.godwand.mixin;

import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.projectile.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ThrownTrident.class)
abstract class HorizonTridentMixin implements VoidDomain.Returnable {
    @Shadow private boolean dealtDamage;

    @Override public void godwand$recall(){
        dealtDamage=true;
    }
}
