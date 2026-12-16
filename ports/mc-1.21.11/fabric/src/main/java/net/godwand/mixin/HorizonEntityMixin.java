package net.godwand.mixin;

import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Entity.class)
abstract class HorizonEntityMixin implements net.godwand.fabric.DomainEvents.Data {
    @org.spongepowered.asm.mixin.Unique private net.minecraft.nbt.CompoundTag godwand$data;
    public net.minecraft.nbt.CompoundTag godwand$domainData(){
        if(godwand$data==null)godwand$data=new net.minecraft.nbt.CompoundTag();
        return godwand$data;
    }
    @Inject(method="saveWithoutId",at=@At("RETURN"))
    private void godwand$save(net.minecraft.world.level.storage.ValueOutput out,CallbackInfo ci){
        if(godwand$data!=null&&!godwand$data.isEmpty())out.store("godwand:domain",net.minecraft.nbt.CompoundTag.CODEC,godwand$data);
    }
    @Inject(method="load",at=@At("TAIL"))
    private void godwand$load(net.minecraft.world.level.storage.ValueInput in,CallbackInfo ci){
        godwand$data=in.read("godwand:domain",net.minecraft.nbt.CompoundTag.CODEC).orElse(null);
    }
    @Inject(method="teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/world/entity/Entity;",at=@At("HEAD"),cancellable=true)
    private void godwand$travel(net.minecraft.world.level.portal.TeleportTransition transition,CallbackInfoReturnable<?> ci){
        Entity e=(Entity)(Object)this;
        if(e.level()!=transition.newLevel()?HorizonRoom.denyTravel(e,transition.newLevel().dimension()):
            (VoidDomain.locked(e)||VoidDomain.blocked(e,transition.position())))ci.setReturnValue(null);
    }
}
