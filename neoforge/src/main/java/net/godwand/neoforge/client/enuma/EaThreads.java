package net.godwand.neoforge.client.enuma;

import net.godwand.client.enuma.EaFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.client.enuma.EaPaths;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;
import static net.godwand.client.enuma.Timing.turns;

final class EaThreads extends net.godwand.client.EaGeometryPass {
    private BufferBuilder buffer;
    EaThreads(Matrix4f view, EaFrame f, double far, boolean lite) {
        super(view,f,far,lite);
    }
    @Override protected void vertex(Vec3 v, int color) {
        buffer.addVertex(view, (float)v.x, (float)v.y, (float)v.z).setColor(color);
    }
    void draw(Matrix4f blade, boolean fallback, boolean sky, float bodyYaw, boolean first) {

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        var worldBlade = blade == null ? null : new Matrix4f(view).invert().mul(blade);
        effects(worldBlade,fallback,sky,bodyYaw,first,0);
        var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

}
