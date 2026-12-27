package net.godwand.client.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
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
import com.mojang.renderpearl.api.textures.*;
import java.nio.*;

/** Render-thread only. The game submits once at the end of the frame: a submit here makes the CPU wait for the GPU each time. Each submission snapshots its uniforms before a dependent pass can change them. */
public final class DomainGpu {
    private static final Map<String, RenderPipeline> pipelines = new HashMap<>();
    private static final Map<String, Integer> offsets = new HashMap<>();
    private static RenderTarget output;
    private static boolean additive;
    private static Program current;
    private static final Program color = new Program("domain_color"), atlas = new Program("domain_atlas");

    public static void initialize(java.util.function.Consumer<RenderPipeline> register) {
        // Same std140 declaration order as DomainData in each domain shader.
        int pos = 0;
        for (String name : "Clip ModelViewMat ProjMat Unclip".split(" ")) { offsets.put(name, pos); pos += 64; }
        for (String name : "Age Axis Base Beat Center Draw Emitter Forward Front Hit Origin Params Plane Radiance Scar0 Scar1 Scar2 Scar3 Scar4 Silver Step Step0 Step1 Step10 Step11 Step2 Step3 Step4 Step5 Step6 Step7 Step8 Step9 Stroke Style Sun Time Tint TransitClock".split(" ")) { offsets.put(name, pos); pos += 16; }
        pipeline("domain_atlas", true, false, true, true, 0, "Sampler0");
        pipeline("domain_color", false, false, true, false, 1);
        pipeline("domain_color", false, false, true, false, 2);
        pipeline("domain_color", false, true, true, true, 1);
        pipeline("domain_color", false, true, true, false, 1);
        pipeline("godwand_crimson_bloom", true, false, false, false, 0, "Scene");
        pipeline("godwand_enuma", true, false, false, false, 0, "Scene", "Depth");
        pipeline("godwand_crimson_domain", true, false, false, false, 0, "Scene", "Depth", "Mirror");
        pipeline("godwand_crimson_edge", true, false, true, false, 1);
        pipeline("godwand_crimson_edge", true, false, true, false, 2);
        pipeline("godwand_crimson_field", false, false, true, false, 1);
        pipeline("godwand_crimson_impact", true, false, false, false, 0, "Scene", "NearLight", "FarLight");
        pipeline("godwand_crimson_scene", true, false, false, false, 0, "Scene", "Depth");
        pipeline("godwand_horizon", true, false, false, false, 0, "Scene", "Depth");
        pipeline("godwand_ki", true, false, false, false, 0, "Scene", "Depth");
        pipelines.values().forEach(register);
    }

    private static void pipeline(String name, boolean uv, boolean triangles, boolean test, boolean write,
                                 int blend, String... samplers) {
        String id = key(name, triangles, write, blend == 2);
        String vertex = name.equals("godwand_enuma") || name.endsWith("_impact") || name.endsWith("_bloom") ? "godwand_crimson_domain"
                : name.equals("godwand_ki") ? "godwand_crimson_scene" : name;
        var builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("godwand", "domains/" + id))
            .withVertexShader("core/" + vertex).withFragmentShader("core/" + name).withCull(false);
        var topology = triangles ? PrimitiveTopology.TRIANGLES : PrimitiveTopology.QUADS;
        var format = uv ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        var mix = blend == 2 ? new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE) : BlendFunction.TRANSLUCENT;
        var layout = BindGroupLayout.builder().withUniform("DomainData", UniformType.UNIFORM_BUFFER);
        for (String sampler : samplers) layout.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
        builder.withBindGroupLayout(layout.build()).withVertexBinding(0, format).withPrimitiveTopology(topology)
            .withColorTargetState(new ColorTargetState(blend == 0 ? Optional.empty() : Optional.of(mix), ColorTargetState.DEFAULT.format(), ColorTargetState.WRITE_ALL))
            .withDepthStencilState(new DepthStencilState(test ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, write));
        // The bloom pyramid has color attachments only.
        if (name.endsWith("_bloom")) builder.withDepthStencilState(Optional.empty());
        pipelines.put(id, builder.build());
    }

    private static String key(String name, boolean triangles, boolean write, boolean add) {
        return name + (triangles ? "_tri" : "") + (write ? "_solid" : "") + (add ? "_add" : "");
    }

    public static RenderTarget main() { return Minecraft.getInstance().gameRenderer.mainRenderTarget(); }
    public static boolean ready() {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || client.gameRenderer == null) return false;
        var target = main();
        return target != null && target.width > 0 && target.height > 0 && target.getColorTexture() != null
                && target.getDepthTexture() != null && !pipelines.isEmpty();
    }
    public static TextureTarget target(int w, int h, boolean depth) {
        return new TextureTarget("God Wand domains", w, h, main().getColorTexture().getFormat(), depth ? main().getDepthTexture().getFormat() : null);
    }
    public static void bind(RenderTarget target) { output = target; }
    public static void reset() { output = null; additive = false; current = null; }
    public static void use(Program program) { current = program; additive = false; }
    public static void additive() { additive = true; }
    public static void texture(Identifier id) {
        atlas.setSampler("Sampler0", Minecraft.getInstance().getTextureManager().getTexture(id).getTextureView());
    }
    public static void tint(float r,float g,float b,float a) { atlas.safeGetUniform("Tint").set(r,g,b,a); }
    public static void copy(RenderTarget from, RenderTarget to, boolean depth) {
        var cmd = RenderSystem.getDevice().createCommandEncoder();
        cmd.copyTextureToTexture(from.getColorTexture(), to.getColorTexture(), 0, 0, 0, 0, 0, from.width, from.height);
        if (depth) cmd.copyTextureToTexture(from.getDepthTexture(), to.getDepthTexture(), 0, 0, 0, 0, 0, from.width, from.height);
    }
    public static void clear(RenderTarget mirror) {
        var cmd = RenderSystem.getDevice().createCommandEncoder();
        if (mirror == null) cmd.clearDepthTexture(main().getDepthTexture(), 0.0);
        else cmd.clearColorAndDepthTextures(mirror.getColorTexture(), new Vector4f(), mirror.getDepthTexture(), 0.0);
    }

    public static final class Program implements AutoCloseable {
        private final String name;
        private final Map<String, GpuTextureView> textures = new LinkedHashMap<>();
        private final ByteBuffer data = ByteBuffer.allocateDirect(880).order(ByteOrder.nativeOrder());
        public Program(String name) { this.name = name; }
        public void setSampler(String name, GpuTextureView texture) { textures.put(name, texture); }
        public Uniform safeGetUniform(String name) { return new Uniform(data, offsets.get(name)); }
        public void close() { textures.clear(); }
    }
    public record Uniform(ByteBuffer data, int offset) {
        public void set(float... values) {
            for (int i=0; i<values.length; i++) data.putFloat(offset + 4*i, values[i]);
        }
        public void set(org.joml.Matrix4fc matrix) { matrix.get(offset, data); }
    }

    public static void draw(MeshData mesh) {
        try (var buffer = new Mesh()) {
            buffer.upload(mesh);
            buffer.submit(current, false, additive && current.name.endsWith("_edge"));
        }
    }

    public static final class Mesh implements AutoCloseable {
        private GpuBuffer vertices;
        private int count;
        private PrimitiveTopology topology;
        public void upload(MeshData mesh) {
            close();
            try (mesh) {
                count = mesh.drawState().indexCount();
                topology = mesh.drawState().primitiveTopology();
                vertices = RenderSystem.getDevice().createBuffer(() -> "Domain mesh", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            }
        }
        public void close() {
            if (vertices != null) RenderSystem.queueFencedTask(vertices::close);
            vertices = null;
        }
        public void draw(Matrix4f view, Matrix4f projection, Program program, boolean write, boolean textured) {
            Program p = textured ? atlas : program == null ? color : program;
            p.safeGetUniform("ModelViewMat").set(view);
            p.safeGetUniform("ProjMat").set(projection);
            submit(p, write, additive && p == color);
        }
        private void submit(Program program, boolean write, boolean add) {
            var target = output == null ? main() : output;
            var pipeline = pipelines.get(key(program.name, topology == PrimitiveTopology.TRIANGLES, write, add));
            if (pipeline == null || target == null || target.getColorTextureView() == null
                    || (target.hasDepth() && target.getDepthTextureView() == null)) return;
            // Missing shaders must not substitute Minecraft's error pipeline over the entire world.
            var compiled = RenderSystem.getCompiledPipelineNullable(pipeline);
            if (compiled == null) return;
            var indices = RenderSystem.getSequentialBuffer(topology);
            var index = indices.getBuffer(count);
            var device = RenderSystem.getDevice();
            var uniforms = device.createBuffer(() -> "Domain uniforms", GpuBuffer.USAGE_UNIFORM, program.data.duplicate().order(ByteOrder.nativeOrder()));
            var cmd = device.createCommandEncoder();
            try (var pass = target.hasDepth()
                    ? cmd.createRenderPass(() -> program.name, target.getColorTextureView(), Optional.empty(),
                            target.getDepthTextureView(), OptionalDouble.empty())
                    : cmd.createRenderPass(() -> program.name, target.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(compiled);
                pass.setUniform("DomainData", uniforms.slice());
                program.textures.forEach((name, texture) -> {
                    boolean linear = name.endsWith("Light") || program.name.endsWith("_bloom");
                    pass.setUniform(name, texture, RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST));
                });
                pass.setVertexBuffer(0, vertices.slice());
                pass.setIndexBuffer(index, indices.type());
                pass.drawIndexed(count, 1, 0, 0, 0);
            } finally {
                RenderSystem.queueFencedTask(uniforms::close);
            }
        }
    }
}
