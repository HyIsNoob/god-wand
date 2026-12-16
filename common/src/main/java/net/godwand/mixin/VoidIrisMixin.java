package net.godwand.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Iris 1.8 compares shader dimension keys by identity on setLevel. The pocket
// uses the overworld type and supplies its own sky. Keep the exact outgoing
// shader key on entry, without changing the real ClientLevel or its packets.
@Pseudo
@Mixin(targets="net.irisshaders.iris.Iris",remap=false)
abstract class VoidIrisMixin {
    @Unique private static Object godwand$overworldKey;

    @Inject(method="getCurrentDimension()Lnet/irisshaders/iris/shaderpack/materialmap/NamespacedId;",
        at=@At("RETURN"),cancellable=true,require=0)
    private static void godwand$keepHorizonPipeline(CallbackInfoReturnable<Object> result){
        var world=Minecraft.getInstance().level;
        if(world!=null && world.dimension().location().toString().equals("godwand:horizon")){
            if(godwand$overworldKey!=null)result.setReturnValue(godwand$overworldKey);
        }else{
            godwand$overworldKey=world!=null && world.dimension()==Level.OVERWORLD ? result.getReturnValue() : null;
        }
    }
}
