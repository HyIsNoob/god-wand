package net.godwand.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.neoforge.client.crimson.DisintegrationClient;
import net.godwand.neoforge.client.crimson.KiClient;
import net.godwand.neoforge.client.crimson.ShatterConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Villagers lift their arms and animals rear up while the Spirit Bomb gathers strength above them,
 *  and mobs inside Disintegration actually shatter tile-by-tile using their real UV-mapped model geometry. */
@Mixin(LivingEntityRenderer.class)
abstract class KiGiverMixin {
    @Shadow protected EntityModel<?> model;
    @Unique private ModelPart godwand$raised;

    @SuppressWarnings({"unchecked", "rawtypes"})
    @ModifyVariable(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            argsOnly = true)
    private MultiBufferSource godwand$shatterBuffers(MultiBufferSource buffers, LivingEntity mob, float yaw, float pt) {
        double d = DisintegrationClient.dissolve(mob, pt);
        if (d <= 0.0) return buffers;
        ResourceLocation mobTex = ((LivingEntityRenderer) (Object) this).getTextureLocation(mob);
        return ShatterConsumer.wrap(buffers, mobTex, mob, (float) d, 0.0, 0.0, mob.getBbWidth(), mob.getBbHeight());
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V", shift = At.Shift.AFTER))
    private void godwand$give(LivingEntity mob, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        float up = (float) Math.max(KiClient.giving(mob, pt), DisintegrationClient.trapped(mob, pt));
        if (up <= 0) return;
        if (model instanceof VillagerModel<?> || model instanceof QuadrupedModel<?>)
            pose.mulPose(Axis.YP.rotationDegrees(up * (KiClient.giving(mob, pt) > 0 ? KiClient.turnToSphere(mob, pt) : DisintegrationClient.turnToCenter(mob, pt))));
        float sway = .07f * up * (float) Math.sin((mob.tickCount + pt) * .35f + mob.getId());
        if (model instanceof VillagerModel<?> villager) {
            godwand$raised = villager.root().getChild("arms");
            godwand$raised.xRot = -.75f - 1.65f * up + sway;
            villager.getHead().xRot = -.45f * up;
            villager.getHead().yRot *= 1 - up;
        } else if (model instanceof QuadrupedModel<?>) {
            var legs = (KiQuadrupedAccessor) model;
            float lean = .72f * up + .5f * sway;
            pose.translate(0, 1.5, .35);
            pose.mulPose(Axis.XP.rotation(-lean));
            pose.translate(0, -1.5, -.35);
            legs.godwand$rightHindLeg().xRot = legs.godwand$leftHindLeg().xRot = lean;
            legs.godwand$rightFrontLeg().xRot = -1.15f * up + 3 * sway;
            legs.godwand$leftFrontLeg().xRot = -1.15f * up - 3 * sway;
        }
    }

    // The sphere darkens the sky, but it shines on whoever stands under it. The aura lights a flyer, who can enter chunks that have no light yet.
    @ModifyVariable(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), argsOnly = true)
    private int godwand$glow(int light, LivingEntity mob, float yaw, float pt) {
        int block = (int) Math.max(Math.max(15 * KiClient.giving(mob, pt), 15 * DisintegrationClient.trapped(mob, pt)), 13 * KiClient.gliding(mob, pt));
        return block == 0 ? light : LightTexture.pack(Math.max(block, LightTexture.block(light)), LightTexture.sky(light));
    }

    // Every villager shares this model, and vanilla never resets the folded arms.
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("RETURN"))
    private void godwand$lower(LivingEntity mob, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (godwand$raised == null) return;
        godwand$raised.resetPose();
        godwand$raised = null;
    }
}
