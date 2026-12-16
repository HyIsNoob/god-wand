package net.godwand.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.*;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.*;

/** Extracts authored meshes, then uploads and submits them on the world drawing stage. */
public final class GodWandGeometry {
    private record Key(VertexFormat.Mode topology, boolean texture, boolean blend,
                       int func, boolean depth, boolean writeDepth, boolean cull, boolean colorWrite, boolean bluered, boolean dominion) {}
    private record Draw(MeshData mesh, StaticBuffer staticBuf, Matrix4f model, Key key, Identifier texture, Vector4f color) {}
    public static final class StaticBuffer implements AutoCloseable {
        private GpuBuffer vertices;
        private int indexCount;
        private VertexFormat.Mode topology;
        public void upload(MeshData mesh) {
            if (mesh == null) { close(); return; }
            try {
                GpuBuffer old = vertices;
                var state = mesh.drawState();
                topology = state.mode();
                indexCount = state.indexCount();
                vertices = RenderSystem.getDevice().createBuffer(() -> "God Wand static geometry", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                if (old != null) RenderSystem.queueFencedTask(old::close);
            } finally { mesh.close(); }
        }
        @Override public void close() {
            GpuBuffer old = vertices;
            vertices = null;
            indexCount = 0;
            if (old != null) RenderSystem.queueFencedTask(old::close);
        }
    }
    private static final ByteBufferBuilder ARENA = new ByteBufferBuilder(2 * 1024 * 1024);
    private static final List<Draw> PENDING = new ArrayList<>();
    private static final Map<Key, RenderPipeline> PIPELINES = new HashMap<>();
    private static boolean blend, depth = true, writeDepth = true, cull = true, texture, colorWrite = true, bluered, dominion;
    /** 0 translucent, 1 additive, 2 shade (ZERO, ONE_MINUS_SRC_COLOR), 3 invert (ONE_MINUS_DST_COLOR, ONE_MINUS_SRC_COLOR). */
    private static int func;
    private static Identifier textureId;
    private static Vector4f color = new Vector4f(1);

    public static BufferBuilder begin(VertexFormat.Mode topology, VertexFormat format) {
        return new BufferBuilder(ARENA, topology, format);
    }
    public static void enableBlend() { blend = true; }
    public static void disableBlend() { blend = false; }
    public static void defaultBlendFunc() { func = 0; }
    public static void additiveBlend() { func = 1; }
    /** Silent Gate's smoke and storm: they darken what is behind them by their colour. */
    public static void shadeBlend() { func = 2; }
    /** Silent Gate's fallback impact frame: the view turned to its negative. */
    public static void invertBlend() { func = 3; }
    /** Off for a depth-only pass (Silent Gate stamps its gate's depth before the light is drawn). */
    public static void colorWrite(boolean value) { colorWrite = value; }
    private static BlendFunction blendFunction(int func) {
        return switch (func) {
            case 1 -> new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE);
            case 2 -> new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR);
            case 3 -> new BlendFunction(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ONE_MINUS_SRC_COLOR);
            default -> BlendFunction.TRANSLUCENT;
        };
    }
    public static void enableDepthTest() { depth = true; }
    public static void disableDepthTest() { depth = false; }
    public static void depthMask(boolean value) { writeDepth = value; }
    public static void enableCull() { cull = true; }
    public static void disableCull() { cull = false; }
    public static void colored() { texture = false; }
    public static void textured() { texture = true; }
    public static void setShaderTexture(int unit, Identifier id) {
        if (unit != 0) throw new IllegalArgumentException("God Wand geometry has one texture sampler");
        textureId = id;
    }
    public static void setShaderColor(float r, float g, float b, float a) { color = new Vector4f(r,g,b,a); }
    /** Blue/Red/Purple's procedural shader (core/godwand_bluered): textured quads whose effects are drawn per pixel, clocked by Globals.GameTime. */
    public static void bluered(boolean value) { bluered = value; }
    /** Block Dominion's procedural volumetric shader (core/godwand_dominion): UV-encoded quads without Sampler0, clocked by Globals.GameTime. */
    public static void dominion(boolean value) { dominion = value; }

    private static RenderPipeline pipeline(Key key) {
        return PIPELINES.computeIfAbsent(key, k -> {
            String shader = k.dominion ? "core/godwand_dominion" : k.bluered ? "core/godwand_bluered" : k.texture ? "core/godwand_pos_tex_color" : "core/godwand_pos_color";
            boolean uvFormat = k.texture || k.dominion;
            var builder = RenderPipeline.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("godwand", "geometry/" + PIPELINES.size()))
                    .withVertexShader(shader).withFragmentShader(shader)
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(uvFormat ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR, k.topology)
                    .withCull(k.cull)
                    .withColorTargetState(new ColorTargetState(k.blend ? Optional.of(blendFunction(k.func)) : Optional.empty(), k.colorWrite ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_NONE))
                    .withDepthStencilState(new DepthStencilState(k.depth ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, k.writeDepth));
            if (k.texture) builder.withSampler("Sampler0");
            if (k.bluered || k.dominion) builder.withUniform("Globals", UniformType.UNIFORM_BUFFER);
            return builder.build();
        });
    }
    /** Register all authored state combinations before resource shader compilation. */
    public static void initialize() { initialize(RenderPipelines::register); }
    public static void initialize(java.util.function.Consumer<RenderPipeline> register) {
        for (var topology : new VertexFormat.Mode[]{VertexFormat.Mode.QUADS, VertexFormat.Mode.TRIANGLES,
                VertexFormat.Mode.TRIANGLE_STRIP, VertexFormat.Mode.TRIANGLE_FAN})
            for (int style = 0; style < 3; style++)
                for (boolean writing : new boolean[]{false,true})
                    pipeline(new Key(topology,false,style != 0,style == 2 ? 1 : 0,true,writing,false,true,false,false));
        // Textured quads in every blend style Fuga uses: its normal-blend layer and backdrop need these as much as the glow.
        for (int style = 0; style < 3; style++)
            for (boolean writing : new boolean[]{false,true})
                pipeline(new Key(VertexFormat.Mode.QUADS,true,style != 0,style == 2 ? 1 : 0,true,writing,false,true,false,false));
        // Silent Gate: textured quads in all four blend functions, with and without the depth test, and its depth-only stamp.
        for (int f = 0; f < 4; f++) for (boolean tested : new boolean[]{false,true}) for (boolean writing : new boolean[]{false,true})
            pipeline(new Key(VertexFormat.Mode.QUADS,true,true,f,tested,writing,false,true,false,false));
        pipeline(new Key(VertexFormat.Mode.QUADS,true,true,0,true,true,false,false,false,false));
        // Blue/Red/Purple: normal and additive, with and without the depth test (its overlay draws over everything).
        for (int f = 0; f < 2; f++) for (boolean tested : new boolean[]{false,true})
            pipeline(new Key(VertexFormat.Mode.QUADS,true,true,f,tested,false,false,true,true,false));
        // Block Dominion: normal and additive, with and without the depth test.
        for (int f = 0; f < 2; f++) for (boolean tested : new boolean[]{false,true})
            pipeline(new Key(VertexFormat.Mode.QUADS,false,true,f,tested,false,false,true,false,true));
        PIPELINES.values().forEach(register);
        DomainGpu.initialize(register);
    }

    public static void draw(MeshData mesh) {
        if (mesh == null) return;
        if (net.godwand.client.AtomicPostFx.inShadowPass()) {
            mesh.close();
            return;
        }
        var key = new Key(mesh.drawState().mode(), texture, blend, func, depth, writeDepth, cull, colorWrite, bluered, dominion);
        PENDING.add(new Draw(mesh, null, null, key, textureId, new Vector4f(color)));
    }

    public static void drawStatic(StaticBuffer buf, Matrix4f model) {
        if (buf == null || buf.vertices == null || buf.indexCount <= 0) return;
        if (net.godwand.client.AtomicPostFx.inShadowPass()) return;
        var key = new Key(buf.topology, texture, blend, func, depth, writeDepth, cull, colorWrite, bluered, dominion);
        PENDING.add(new Draw(null, buf, model == null ? null : new Matrix4f(model), key, textureId, new Vector4f(color)));
    }

    public static void reset() {
        for (Draw draw : PENDING) if (draw.mesh != null) draw.mesh.close();
        PENDING.clear();
        ARENA.clear();
        deferredView = null;
    }

    /** Queues geometry inside the level pass; Iris' final pass would overwrite it, so draw after the level finishes. */
    private static Matrix4f deferredView;
    public static void deferFlush() { deferredView = new Matrix4f(RenderSystem.getModelViewMatrix()); }
    public static void deferFlush(org.joml.Matrix4fc view) { deferredView = new Matrix4f(view); }
    public static void flushDeferred() {
        if (deferredView == null) return;
        var view = deferredView;
        deferredView = null;
        flush(view);
    }

    public static void flush() { flush(new Matrix4f(RenderSystem.getModelViewMatrix())); }
    public static void flush(org.joml.Matrix4fc view) {
        if (PENDING.isEmpty()) return;
        var client = Minecraft.getInstance();
        var target = client.getMainRenderTarget();
        var device = RenderSystem.getDevice();
        int n = PENDING.size();
        var vbufs = new GpuBuffer[n];
        var textures = new net.minecraft.client.renderer.texture.AbstractTexture[n];
        var transforms = new com.mojang.blaze3d.buffers.GpuBufferSlice[n];
        var ibufs = new GpuBuffer[n];
        var itypes = new VertexFormat.IndexType[n];
        var icounts = new int[n];
        try {
            for (int i = 0; i < n; i++) {
                Draw draw = PENDING.get(i);
                textures[i] = draw.key.texture ? client.getTextureManager().getTexture(Objects.requireNonNull(draw.texture)) : null;
                Matrix4f mv = draw.model == null ? new Matrix4f(view) : new Matrix4f(view).mul(draw.model);
                transforms[i] = RenderSystem.getDynamicUniforms().writeTransform(mv, draw.color, new org.joml.Vector3f(), new Matrix4f());
                VertexFormat.Mode mode = draw.staticBuf != null ? draw.staticBuf.topology : draw.mesh.drawState().mode();
                icounts[i] = draw.staticBuf != null ? draw.staticBuf.indexCount : draw.mesh.drawState().indexCount();
                var sequential = RenderSystem.getSequentialBuffer(mode);
                ibufs[i] = sequential.getBuffer(icounts[i]);
                itypes[i] = sequential.type();
                vbufs[i] = draw.staticBuf != null ? draw.staticBuf.vertices
                        : device.createBuffer(() -> "God Wand frame geometry", GpuBuffer.USAGE_VERTEX, draw.mesh.vertexBuffer());
            }
            try (var pass = device.createCommandEncoder().createRenderPass(() -> "God Wand procedural geometry",
                    target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setUniform("Projection", RenderSystem.getProjectionMatrixBuffer());
                for (int i = 0; i < n; i++) {
                    Draw draw = PENDING.get(i);
                    pass.setPipeline(pipeline(draw.key));
                    pass.setUniform("DynamicTransforms", transforms[i]);
                    if (draw.key.bluered || draw.key.dominion) pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
                    if (textures[i] != null) {
                        pass.bindTexture("Sampler0", textures[i].getTextureView(), textures[i].getSampler());
                    }
                    pass.setVertexBuffer(0, vbufs[i]);
                    pass.setIndexBuffer(ibufs[i], itypes[i]);
                    pass.drawIndexed(0, 0, icounts[i], 1);
                }
            }
        } finally {
            for (int i = 0; i < n; i++) {
                if (PENDING.get(i).mesh != null && vbufs[i] != null) RenderSystem.queueFencedTask(vbufs[i]::close);
            }
            reset();
        }
    }
}
