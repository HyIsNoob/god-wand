package net.godwand.mixin;

import net.godwand.client.DomainEvents;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.entity.player.PlayerRenderer.class)
abstract class DomainPlayerMixin {
    @Inject(method="render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD"),cancellable=true)
    private void godwand$model(net.minecraft.client.player.AbstractClientPlayer player,float yaw,float partial,
            com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,int light,CallbackInfo ci){
        var event=new DomainEvents.RenderPlayerEvent(player,partial);
        CrimsonClient.alignModel(event);
        CrimsonClient.waterInsert(event);
        if(event.canceled)ci.cancel();
    }
}
