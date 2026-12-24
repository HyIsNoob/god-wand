package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Local ki lighting after world composition. Never sample the bound color attachment. */
public final class KiLight implements KiClient.LightPass {
    private ShaderInstance shader;
    private TextureTarget copy;
    private boolean failed;

    public static void install() {
        if (KiClient.light == null) KiClient.light = new KiLight();
    }

    @Override public void close() {
        if (shader != null) shader.close();
        if (copy != null) copy.destroyBuffers();
        shader = null;
        copy = null;
        failed = false;
    }

    @Override public void prepare() {
        // Compile ahead of the cast. The large shader used to stall its first frame.
        if (failed || shader != null) return;
        try {
            shader = new ShaderInstance(Minecraft.getInstance().getResourceManager(),
                    "godwand_ki", DefaultVertexFormat.POSITION_TEX_COLOR);
        } catch (Exception error) {
            net.godwand.GodWandMod.LOGGER.warn("Ki lighting disabled", error);
            failed = true;
        }
    }

    @Override public boolean draw(RenderLevelStageEvent e, Vec3 actor, double age, double aura,
                                  Vec3 center, double radius, double time, int kind, Vec3 axis, double motion, KiClient.Flow flow) {
        var mc = Minecraft.getInstance();
        var target = mc.getMainRenderTarget();
        int w = target.width, h = target.height;
        if (failed || w <= 0 || h <= 0 || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId)
            return false;
        prepare();
        if (failed) return false;
        var old = RenderSystem.getShader();
        boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), blend = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            if (copy == null) copy = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            if (copy.width != w || copy.height != h) copy.resize(w, h, Minecraft.ON_OSX);
            int mask = GL11.GL_COLOR_BUFFER_BIT;
            boolean stencil = target.isStencilEnabled();
            if (!stencil) mask |= GL11.GL_DEPTH_BUFFER_BIT;
            CrimsonScene.copyScene(target, copy, mask);
            target.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            shader.setSampler("Scene", copy.getColorTextureId());
            shader.safeGetUniform("State").set((float)time, (float)kind, (float)aura, (stencil ? 0f : 1f) + (net.godwand.config.GodWandConfig.CLIENT.impactFrames ? .25f : 0f));
            shader.safeGetUniform("Vector").set((float)axis.x, (float)axis.y, (float)axis.z, (float)motion);
            var opaque = Minecraft.useShaderTransparency() && !net.godwand.client.BlueRedRenderer.shaderPackDeferred()
                    ? mc.levelRenderer.getTranslucentTarget() : null;
            shader.setSampler("Depth", stencil ? copy.getColorTextureId()
                    : opaque != null ? opaque.getDepthTextureId() : copy.getDepthTextureId());
            var clip = new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix());
            shader.safeGetUniform("Unclip").set(clip.invert());
            Vec3 eye = e.getCamera().getPosition();
            Vec3 a = actor.subtract(eye), b = center.subtract(eye);
            shader.safeGetUniform("Actor").set((float)a.x, (float)a.y, (float)a.z, (float)age);
            shader.safeGetUniform("Orb").set((float)b.x, (float)b.y, (float)b.z, (float)radius);
            Vec3 drag = flow.drag(), tilt = flow.tilt();
            shader.safeGetUniform("Wake").set((float)drag.x, (float)drag.y, (float)drag.z, (float)flow.landing());
            shader.safeGetUniform("Lean").set((float)tilt.x, (float)tilt.y, (float)tilt.z, (float)flow.spin());
            RenderSystem.setShader(() -> shader);
            var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            quad.addVertex(-1,-1,0).setUv(0,0).setColor(-1);
            quad.addVertex(1,-1,0).setUv(1,0).setColor(-1);
            quad.addVertex(1,1,0).setUv(1,1).setColor(-1);
            quad.addVertex(-1,1,0).setUv(0,1).setColor(-1);
            BufferUploader.drawWithShader(quad.buildOrThrow());
            return true;
        } finally {
            target.bindWrite(true);
            RenderSystem.setShader(() -> old);
            RenderSystem.depthMask(write);
            if (test) RenderSystem.enableDepthTest();
            if (blend) RenderSystem.enableBlend();
            if (cull) RenderSystem.enableCull();
        }
    }
}
