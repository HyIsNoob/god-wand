package net.godwand.mixin;

import net.godwand.client.BlueRedHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=BlueRedHud.class,remap=false)
abstract class VoidGuideMixin {
    @Inject(method="guideRows",at=@At("RETURN"),cancellable=true)
    private static void godwand$horizon(int state,CallbackInfoReturnable<String[][]> ci){
        var old=ci.getReturnValue();
        var rows=java.util.Arrays.copyOf(old,old.length+1);
        rows[old.length]=new String[]{"§bShift + RMB","Event Horizon"};
        ci.setReturnValue(rows);
    }
}
