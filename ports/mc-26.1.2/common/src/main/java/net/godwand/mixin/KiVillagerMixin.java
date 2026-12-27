package net.godwand.mixin;

import net.godwand.client.compat.KiGivers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerModel.class)
abstract class KiVillagerMixin {
    @Shadow @Final private ModelPart head;
    @Shadow @Final private ModelPart arms;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V", at = @At("TAIL"))
    private void godwand$give(VillagerRenderState state, CallbackInfo ci) {
        var gift = KiGivers.of(state);
        if (gift == null) return;
        KiGivers.rear(((VillagerModel) (Object) this).root(), gift.turn(), 0);
        arms.xRot = -.75f - 1.65f * gift.up() + gift.sway();
        head.xRot = -.45f * gift.up();
        head.yRot *= 1 - gift.up();
    }
}
