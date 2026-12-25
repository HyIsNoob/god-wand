package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.client.compat.DomainGpu;
import net.godwand.client.compat.GodWandGeometry;
import net.godwand.config.GodWandConfig;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Local ki lighting after world composition. Never sample the bound color attachment. */
public final class KiLight implements KiClient.LightPass {
    private final DomainGpu.Program shader = new DomainGpu.Program("godwand_ki");
    private TextureTarget copy;

    public static void install() {
        if (KiClient.light == null) KiClient.light = new KiLight();
    }

    @Override public void close() {
        shader.close();
        if (copy != null) copy.destroyBuffers();
        copy = null;
    }

    private void set(String name, Vec3 v, double w) {
        shader.safeGetUniform(name).set((float) v.x, (float) v.y, (float) v.z, (float) w);
    }

    /** The slots of DomainData that the head of godwand_ki.fsh renames for this version. */
    @Override public boolean draw(RenderLevelStageEvent e, Vec3 actor, double age, double aura,
                                  Vec3 center, double radius, double time, int kind, Vec3 axis, double motion, KiClient.Flow flow) {
        if (!DomainGpu.ready()) return false;
        var target = DomainGpu.main();
        if (copy == null) copy = DomainGpu.target(target.width, target.height, true);
        if (copy.width != target.width || copy.height != target.height) copy.resize(target.width, target.height);
        DomainGpu.copy(target, copy, true);
        try {
            DomainGpu.bind(target);
            DomainGpu.use(shader);
            shader.setSampler("Scene", copy.getColorTextureView());
            shader.setSampler("Depth", copy.getDepthTextureView());
            shader.safeGetUniform("Unclip").set(new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert());
            Vec3 eye = e.getCamera().position();
            set("Origin", actor.subtract(eye), age);
            set("Emitter", center.subtract(eye), radius);
            set("Params", new Vec3(time, kind, aura), GodWandConfig.CLIENT.impactFrames ? 1.25 : 1);
            set("Axis", axis, motion);
            set("Base", flow.drag(), flow.landing());
            set("Stroke", flow.tilt(), flow.spin());
            var quad = GodWandGeometry.begin(PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            quad.addVertex(-1, -1, 0).setUv(0, 0).setColor(-1);
            quad.addVertex(1, -1, 0).setUv(1, 0).setColor(-1);
            quad.addVertex(1, 1, 0).setUv(1, 1).setColor(-1);
            quad.addVertex(-1, 1, 0).setUv(0, 1).setColor(-1);
            DomainGpu.draw(quad.buildOrThrow());
            return true;
        } finally {
            DomainGpu.reset();
        }
    }
}
