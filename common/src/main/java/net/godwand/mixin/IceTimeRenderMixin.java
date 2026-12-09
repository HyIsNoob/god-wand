package net.godwand.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A thing in Ice Domain's slowed time is drawn along its last tick at the slowed pace, not the world's (smooth slow motion). */
@Mixin(LevelRenderer.class)
public abstract class IceTimeRenderMixin {
    private static Entity godwand$drawing;

    @Inject(method = "renderEntity", at = @At("HEAD"))
    private void godwand$iceTimeEntity(Entity entity, double x, double y, double z, float partial,
                                       com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, CallbackInfo ci) {
        godwand$drawing = entity;
    }

    @ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
    private float godwand$iceTimePartial(float partial) {
        Entity e = godwand$drawing;
        return e == null ? partial : net.godwand.client.IceDomainCinematic.timePartial(e, partial);
    }
}
