package net.godwand.client.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import java.util.*;

/** Captures model vertices during extraction; vanilla submits each material in its drawing stage. */
public final class ExtractedModelVertices implements VertexConsumer {
    private static final class Vertex {
        float x,y,z,u,v,nx,ny,nz,uv3x,uv3y,lineWidth;
        int color = -1, overlay, light;
    }
    private final List<Vertex> vertices = new ArrayList<>();
    private Vertex current;
    public VertexConsumer addVertex(float x,float y,float z) {
        current = new Vertex(); current.x=x;current.y=y;current.z=z; vertices.add(current); return this;
    }
    public VertexConsumer setColor(int r,int g,int b,int a) { return setColor(a<<24|r<<16|g<<8|b); }
    public VertexConsumer setColor(int color) { current.color=color;return this; }
    public VertexConsumer setUv(float u,float v) { current.u=u;current.v=v;return this; }
    public VertexConsumer setUv1(int u,int v) { current.overlay=(u&65535)|(v<<16);return this; }
    public VertexConsumer setUv2(int u,int v) { current.light=(u&65535)|(v<<16);return this; }
    public VertexConsumer setUv3(float x,float y) { current.uv3x=x;current.uv3y=y;return this; }
    public VertexConsumer setNormal(float x,float y,float z) { current.nx=x;current.ny=y;current.nz=z;return this; }
    public VertexConsumer setLineWidth(float width) { current.lineWidth=width;return this; }
    public void submit(SubmitNodeCollector collector, RenderType type) {
        if(vertices.isEmpty()) return;
        var snapshot = List.copyOf(vertices);
        collector.submitCustomGeometry(new PoseStack(),type,(pose,out) -> {
            for(Vertex vertex:snapshot)
                out.addVertex(vertex.x,vertex.y,vertex.z,vertex.color,vertex.u,vertex.v,
                        vertex.overlay,vertex.light,vertex.nx,vertex.ny,vertex.nz);
        });
    }
    /** Queues captured model quads onto GodWandGeometry (used by Silent Gate's world-space floating wand). */
    public void flushToGeometry(net.minecraft.resources.Identifier texture, boolean emissive) {
        if (vertices.isEmpty()) return;
        GodWandGeometry.enableBlend();
        GodWandGeometry.enableDepthTest();
        GodWandGeometry.depthMask(!emissive);
        GodWandGeometry.disableCull();
        GodWandGeometry.colorWrite(true);
        GodWandGeometry.setShaderColor(1f, 1f, 1f, 1f);
        GodWandGeometry.textured();
        GodWandGeometry.setShaderTexture(0, texture);
        if (emissive) GodWandGeometry.additiveBlend(); else GodWandGeometry.defaultBlendFunc();
        var builder = GodWandGeometry.begin(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Vertex vertex : vertices) {
            int a = (vertex.color >>> 24) & 0xFF;
            int r = (vertex.color >>> 16) & 0xFF;
            int g = (vertex.color >>> 8) & 0xFF;
            int b = vertex.color & 0xFF;
            if (!emissive) {
                float shade = Math.min(1f, Math.max(0.62f, 0.72f + 0.28f * Math.abs(vertex.ny) + 0.08f * Math.max(0f, vertex.nx)));
                r = Math.round(r * shade);
                g = Math.round(g * shade);
                b = Math.round(b * shade);
            }
            builder.addVertex(vertex.x, vertex.y, vertex.z).setUv(vertex.u, vertex.v).setColor(r, g, b, a);
        }
        var mesh = builder.build();
        if (mesh != null) GodWandGeometry.draw(mesh);
        GodWandGeometry.depthMask(true);
        GodWandGeometry.enableCull();
        GodWandGeometry.defaultBlendFunc();
        GodWandGeometry.disableBlend();
    }
}
