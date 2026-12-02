package net.godwand.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.entity.DominionBlockProjectileEntity;
import net.godwand.skill.BlockDominionPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Cinematic 3D renderer for DominionBlockProjectileEntity:
 * - Main tumbling 3D block + trailing 3D motion-smear block echoes along velocity
 * - True 3D Fresnel aerodynamic Mach cone wrapping the speeding meteor (colored by its Material Resonance!)
 * - Gossamer vapor contrail ribbon (zero flat floating rings or stiff black sticks!).
 */
public class DominionBlockEntityRenderer extends EntityRenderer<DominionBlockProjectileEntity> {
    public DominionBlockEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(DominionBlockProjectileEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
    }

    @Override
    public void render(DominionBlockProjectileEntity entity, float entityYaw, float tickDelta, PoseStack matrices,
                       MultiBufferSource vertexConsumers, int light) {
        float time = entity.tickCount + tickDelta;
        float scale = entity.isVolley() ? 0.88f : 0.78f;
        var blockRenderer = Minecraft.getInstance().getBlockRenderer();
        var state = entity.getBlockState();
        BlockDominionPalette pal = BlockDominionPalette.resolveStates(java.util.List.of(state));

        // 1. Main spinning 3D block
        matrices.pushPose();
        matrices.mulPose(Axis.YP.rotationDegrees(time * 38f));
        matrices.mulPose(Axis.XP.rotationDegrees(time * 27f));
        matrices.scale(scale, scale, scale);
        matrices.translate(-0.5, -0.5, -0.5);
        blockRenderer.renderSingleBlock(state, matrices, vertexConsumers, light, OverlayTexture.NO_OVERLAY);
        matrices.popPose();

        Vec3 vel = entity.getDeltaMovement();
        if (vel.lengthSqr() > 0.01) {
            Vec3 dir = vel.normalize();

            // 2. 3D Block Motion-Smear Echoes trailing behind the speeding block (pure 3D physical weight!)
            for (int echo = 1; echo <= 2; echo++) {
                double lag = echo * (entity.isVolley() ? 0.68 : 0.52);
                float echoScale = scale * (1.0f - echo * 0.24f);
                matrices.pushPose();
                matrices.translate(-dir.x * lag, -dir.y * lag, -dir.z * lag);
                matrices.mulPose(Axis.YP.rotationDegrees((time - echo * 1.4f) * 38f));
                matrices.mulPose(Axis.XP.rotationDegrees((time - echo * 1.4f) * 27f));
                matrices.scale(echoScale, echoScale, echoScale);
                matrices.translate(-0.5, -0.5, -0.5);
                blockRenderer.renderSingleBlock(state, matrices, vertexConsumers, light, OverlayTexture.NO_OVERLAY);
                matrices.popPose();
            }

            // 3. True 3D Volumetric Fresnel Mach Cone + Gossamer Vapor Wake (Material-Resonant!)
            // Always render via BlockDominionRenderer's camera-relative volumetric pass so 3D Fresnel,
            // ribbon billboarding, and Iris/Oculus shadow-pass isolation stay exact from every angle.
            BlockDominionRenderer.queueProjectileWake(entity.getPosition(tickDelta), dir, entity.isVolley(), entity.getId(), pal);
        }

        super.render(entity, entityYaw, tickDelta, matrices, vertexConsumers, light);
    }
}
