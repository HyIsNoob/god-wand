package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.ItemInHandRenderer.class)
abstract class DomainHandMixin {
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void godwand$hand(net.minecraft.client.player.AbstractClientPlayer player,float partial,float pitch,
            net.minecraft.world.InteractionHand hand,float swing,net.minecraft.world.item.ItemStack stack,float equip,
            com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,int light,CallbackInfo ci){
        var event=new DomainEvents.RenderHandEvent(hand,pose,buffers,light,partial);
        VoidClient.hand(event);
        if(!event.canceled)CrimsonClient.hand(event);
        if(event.canceled)ci.cancel();
    }
}
