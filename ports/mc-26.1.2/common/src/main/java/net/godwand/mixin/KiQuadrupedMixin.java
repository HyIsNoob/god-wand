package net.godwand.mixin;

import net.godwand.client.compat.KiGivers;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(QuadrupedModel.class)
abstract class KiQuadrupedMixin {
    @Shadow @Final protected ModelPart rightHindLeg;
    @Shadow @Final protected ModelPart leftHindLeg;
    @Shadow @Final protected ModelPart rightFrontLeg;
    @Shadow @Final protected ModelPart leftFrontLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)V", at = @At("TAIL"))
    private void godwand$give(LivingEntityRenderState state, CallbackInfo ci) {
        var gift = KiGivers.of(state);
        if (gift == null) return;
        float up = gift.up(), sway = gift.sway(), lean = .72f * up + .5f * sway;
        KiGivers.rear(((QuadrupedModel<?>) (Object) this).root(), gift.turn(), lean);
        rightHindLeg.xRot = leftHindLeg.xRot = lean;
        rightFrontLeg.xRot = -1.15f * up + 3 * sway;
        leftFrontLeg.xRot = -1.15f * up - 3 * sway;
    }
}
