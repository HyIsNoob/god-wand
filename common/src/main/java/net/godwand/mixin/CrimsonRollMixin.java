package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
abstract class CrimsonRollMixin {
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",at=@At("TAIL"))
    private void crimson$flip(AbstractClientPlayer player,PoseStack stack,float age,float yaw,float partial,float scale,CallbackInfo ci){
        CrimsonClient.flip(player,stack,partial);
    }
}
