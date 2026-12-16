package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.world.item.BlockItem.class)
abstract class HorizonBlockMixin {
    @Inject(method="placeBlock",at=@At("HEAD"),cancellable=true)
    private void godwand$deny(net.minecraft.world.item.context.BlockPlaceContext context,
            net.minecraft.world.level.block.state.BlockState state,CallbackInfoReturnable<Boolean> ci){
        if(context.getLevel().dimension()==HorizonRoom.KEY)ci.setReturnValue(false);
    }
}
