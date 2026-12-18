package net.godwand.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.*;

/** Extracts authored meshes, then uploads and submits them on the world drawing stage. */
public final class GodWandGeometry {
    private record Key(PrimitiveTopology topology, boolean texture, boolean blend,
                       int func, boolean depth, boolean writeDepth, boolean cull, boolean colorWrite, boolean bluered, boolean dominion, boolean lite) {}
    private record Draw(MeshData mesh, StaticBuffer staticBuf, Matrix4f model, Key key, Identifier texture, Vector4f color) {}
    public static final class StaticBuffer implements AutoCloseable {
        private GpuBuffer vertices;
        private int indexCount;
        private PrimitiveTopology topology;
        public void upload(MeshData mesh) {
            if (mesh == null) { close(); return; }
            try {
                GpuBuffer old = vertices;
                var state = mesh.drawState();
                topology = state.primitiveTopology();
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

    public static BufferBuilder begin(PrimitiveTopology topology, VertexFormat format) {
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
            case 1 -> new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE);
            case 2 -> new BlendFunction(BlendFactor.ZERO, BlendFactor.ONE_MINUS_SRC_COLOR);
            case 3 -> new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR, BlendFactor.ONE_MINUS_SRC_COLOR);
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
            var layout = BindGroupLayout.builder()
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER);
            if (k.texture) layout.withUniform("Sampler0", UniformType.COMBINED_IMAGE_SAMPLER);
            if (k.bluered || k.dominion) layout.withUniform("Globals", UniformType.UNIFORM_BUFFER);
            String shader = k.dominion ? "core/godwand_dominion" : k.bluered ? "core/godwand_bluered" : k.texture ? "core/godwand_pos_tex_color" : "core/godwand_pos_color";
            boolean uvFormat = k.texture || k.dominion;
            var builder = RenderPipeline.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("godwand", "geometry/" + PIPELINES.size()))
                    .withVertexShader(shader).withFragmentShader(k.lite ? "core/godwand_bluered_lite" : shader)
                    .withBindGroupLayout(layout.build())
                    .withVertexBinding(0, uvFormat ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR)
                    .withPrimitiveTopology(k.topology).withCull(k.cull)
                    .withColorTargetState(new ColorTargetState(k.blend ? Optional.of(blendFunction(k.func)) : Optional.empty(), ColorTargetState.DEFAULT.format(), k.colorWrite ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_NONE))
                    .withDepthStencilState(new DepthStencilState(k.depth ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, k.writeDepth));
            return builder.build();
        });
    }

    /** Register all authored state combinations before resource shader compilation. */
    public static void initialize() { initialize(RenderPipelines::register); }
    public static void initialize(java.util.function.Consumer<RenderPipeline> register) {
        for (var topology : new PrimitiveTopology[]{PrimitiveTopology.QUADS, PrimitiveTopology.TRIANGLES,
                PrimitiveTopology.TRIANGLE_STRIP, PrimitiveTopology.TRIANGLE_FAN})
            for (int style = 0; style < 3; style++)
                for (boolean writing : new boolean[]{false,true})
                    pipeline(new Key(topology,false,style != 0,style == 2 ? 1 : 0,true,writing,false,true,false,false,false));
        // Textured quads in every blend style Fuga uses: its normal-blend layer and backdrop need these as much as the glow.
        for (int style = 0; style < 3; style++)
            for (boolean writing : new boolean[]{false,true})
                pipeline(new Key(PrimitiveTopology.QUADS,true,style != 0,style == 2 ? 1 : 0,true,writing,false,true,false,false,false));
        // Silent Gate: textured quads in all four blend functions, with and without the depth test, and its depth-only stamp.
        for (int f = 0; f < 4; f++) for (boolean tested : new boolean[]{false,true}) for (boolean writing : new boolean[]{false,true})
            pipeline(new Key(PrimitiveTopology.QUADS,true,true,f,tested,writing,false,true,false,false,false));
        pipeline(new Key(PrimitiveTopology.QUADS,true,true,0,true,true,false,false,false,false,false));
        // Blue/Red/Purple: normal and additive, with and without the depth test (its overlay draws over everything).
        for (int f = 0; f < 2; f++) for (boolean tested : new boolean[]{false,true})
            for (boolean lite : new boolean[]{false,true})
                pipeline(new Key(PrimitiveTopology.QUADS,true,true,f,tested,false,false,true,true,false,lite));
        // Block Dominion: normal and additive, with and without the depth test.
        for (int f = 0; f < 2; f++) for (boolean tested : new boolean[]{false,true})
            pipeline(new Key(PrimitiveTopology.QUADS,false,true,f,tested,false,false,true,false,true,false));
        PIPELINES.values().forEach(register);
        DomainGpu.initialize(register);
    }

    public static void draw(MeshData mesh) {
        if (mesh == null) return;
        if (net.godwand.client.AtomicPostFx.inShadowPass()) {
            mesh.close();
            return;
        }
        var key = new Key(mesh.drawState().primitiveTopology(), texture, blend, func, depth, writeDepth, cull, colorWrite, bluered, dominion,
                bluered && net.godwand.config.GodWandConfig.CLIENT.liteVfx);
        PENDING.add(new Draw(mesh, null, null, key, textureId, new Vector4f(color)));
    }

    public static void drawStatic(StaticBuffer buf, Matrix4f model) {
        if (buf == null || buf.vertices == null || buf.indexCount <= 0) return;
        if (net.godwand.client.AtomicPostFx.inShadowPass()) return;
        var key = new Key(buf.topology, texture, blend, func, depth, writeDepth, cull, colorWrite, bluered, dominion,
                bluered && net.godwand.config.GodWandConfig.CLIENT.liteVfx);
        PENDING.add(new Draw(null, buf, model == null ? null : new Matrix4f(model), key, textureId, new Vector4f(color)));
    }

    public static void reset() {
        for (Draw draw : PENDING) if (draw.mesh != null) draw.mesh.close();
        PENDING.clear();
        ARENA.clear();
        deferredView = null;
        if (staging != null && staging.capacity() > 8 * 1024 * 1024) {
            org.lwjgl.system.MemoryUtil.memFree(staging);
            staging = null;
        }
    }

    private static java.nio.ByteBuffer staging;
    private static java.nio.ByteBuffer acquireStaging(int bytes) {
        if (staging == null || staging.capacity() < bytes) {
            if (staging != null) org.lwjgl.system.MemoryUtil.memFree(staging);
            staging = org.lwjgl.system.MemoryUtil.memAlloc(Math.max(bytes, 256 * 1024));
        }
        staging.clear();
        staging.limit(bytes);
        return staging;
    }

    private static Matrix4f deferredView;
    /** Queues geometry inside the level pass; Iris' final pass would overwrite it, so draw after the level finishes. */
    public static void deferFlush() { deferredView = new Matrix4f(RenderSystem.getModelViewMatrixCopy()); }
    public static void deferFlush(org.joml.Matrix4fc view) { deferredView = new Matrix4f(view); }
    private static net.minecraft.client.renderer.ProjectionMatrixBuffer worldProjection;

    public static void flushDeferred() { flushDeferred(null); }
    public static void flushDeferred(Matrix4f projection) {
        if (deferredView == null) return;
        var view = deferredView;
        deferredView = null;
        flush(view, projection);
    }

    public static void flush() { flush(RenderSystem.getModelViewMatrixCopy()); }
    public static void flush(org.joml.Matrix4fc view) { flush(view, null); }
    private static void flush(org.joml.Matrix4fc view, Matrix4f projection) {
        if (PENDING.isEmpty()) return;
        var client = Minecraft.getInstance();
        var target = client.gameRenderer.mainRenderTarget();
        var device = RenderSystem.getDevice();
        // Iris may already have switched the live projection to a fullscreen pass.
        if (projection != null && worldProjection == null)
            worldProjection = new net.minecraft.client.renderer.ProjectionMatrixBuffer("God Wand world");
        var projectionSlice = projection == null ? RenderSystem.getProjectionMatrixBuffer() : worldProjection.getBuffer(projection);
        int n = PENDING.size();
        int byteCount = 0;
        for (Draw draw : PENDING) if (draw.mesh != null) byteCount += draw.mesh.vertexBuffer().remaining();
        java.nio.ByteBuffer upload = byteCount > 0 ? acquireStaging(byteCount) : null;
        GpuBuffer vertices = null;
        try {
            // Resolve/upload all lazy textures and write dynamic uniforms before opening a RenderPearl encoder/pass.
            var textures = new net.minecraft.client.renderer.texture.AbstractTexture[n];
            var transforms = new com.mojang.renderpearl.api.buffers.GpuBufferSlice[n];
            var indexBuffers = new GpuBuffer[n];
            var sequentials = new RenderSystem.AutoStorageIndexBuffer[n];
            var indexCounts = new int[n];
            var dynOffsets = new long[n];
            var dynSizes = new long[n];
            long offset = 0;
            for (int i = 0; i < n; i++) {
                Draw draw = PENDING.get(i);
                if (draw.key.texture) textures[i] = client.getTextureManager().getTexture(Objects.requireNonNull(draw.texture));
                Matrix4f mv = draw.model == null ? new Matrix4f(view) : new Matrix4f(view).mul(draw.model);
                transforms[i] = RenderSystem.getDynamicUniforms().writeTransform(mv, draw.color, new org.joml.Vector3f(), new Matrix4f());
                PrimitiveTopology top = draw.staticBuf != null ? draw.staticBuf.topology : draw.mesh.drawState().primitiveTopology();
                indexCounts[i] = draw.staticBuf != null ? draw.staticBuf.indexCount : draw.mesh.drawState().indexCount();
                var sequential = RenderSystem.getSequentialBuffer(top);
                sequentials[i] = sequential;
                indexBuffers[i] = sequential.getBuffer(indexCounts[i]);
                if (draw.mesh != null) {
                    var state = draw.mesh.drawState();
                    long sz = (long) state.vertexCount() * state.format().getVertexSize();
                    dynOffsets[i] = offset;
                    dynSizes[i] = sz;
                    offset += sz;
                    upload.put(draw.mesh.vertexBuffer());
                }
            }
            if (upload != null) {
                upload.flip();
                vertices = device.createBuffer(() -> "God Wand frame geometry", GpuBuffer.USAGE_VERTEX, upload);
            }
            var encoder = device.createCommandEncoder();
            try (var pass = encoder.createRenderPass(() -> "God Wand procedural geometry", target.getColorTextureView(), Optional.empty(),
                    target.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setUniform("Projection", projectionSlice);
                for (int i = 0; i < n; i++) {
                    Draw draw = PENDING.get(i);
                    pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline(draw.key)));
                    pass.setUniform("DynamicTransforms", transforms[i]);
                    if (draw.key.bluered || draw.key.dominion) pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
                    if (draw.key.texture) {
                        var sampled = textures[i];
                        pass.setUniform("Sampler0", sampled.getTextureView(), sampled.getSampler());
                    }
                    pass.setVertexBuffer(0, draw.staticBuf != null ? draw.staticBuf.vertices.slice() : vertices.slice(dynOffsets[i], dynSizes[i]));
                    pass.setIndexBuffer(indexBuffers[i], sequentials[i].type());
                    pass.drawIndexed(indexCounts[i], 1, 0, 0, 0);
                }
            }
            encoder.submit();
        } finally {
            if (vertices != null) {
                GpuBuffer submitted = vertices;
                RenderSystem.queueFencedTask(submitted::close);
            }
            reset();
        }
    }
}
