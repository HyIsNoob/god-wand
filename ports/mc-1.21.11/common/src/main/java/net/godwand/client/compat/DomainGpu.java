package net.godwand.client.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.*;
import com.mojang.blaze3d.shaders.UniformType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.*;
import com.mojang.blaze3d.textures.*;
import java.nio.*;

/** Render-thread only. Each submission snapshots its uniforms before a dependent pass can change them. */
public final class DomainGpu {
    private static final Map<String, RenderPipeline> pipelines = new HashMap<>();
    private static final Map<String, Integer> offsets = new HashMap<>();
    private static RenderTarget output;
    private static RenderPipeline snapshot;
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
        pipeline("godwand_ki", true, false, false, false, 0, "Scene", "Depth");
        pipeline("godwand_horizon", true, false, false, false, 0, "Scene", "Depth");
        pipelines.values().forEach(register);
        snapshot = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("godwand", "domains/snapshot"))
                .withVertexShader("core/godwand_snapshot").withFragmentShader("core/godwand_snapshot")
                .withSampler("LiveColor").withSampler("LiveDepth")
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
                .withCull(false).withoutBlend().withDepthWrite(true)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).build();
        register.accept(snapshot);
    }

    private static void pipeline(String name, boolean uv, boolean triangles, boolean test, boolean write,
                                 int blend, String... samplers) {
        String id = key(name, triangles, write, blend == 2);
        String vertex = name.equals("godwand_enuma") || name.endsWith("_impact") || name.endsWith("_bloom") ? "godwand_crimson_domain"
                : name.equals("godwand_ki") ? "godwand_crimson_scene" : name;
        var builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("godwand", "domains/" + id))
            .withVertexShader("core/" + vertex).withFragmentShader("core/" + name).withCull(false);
        var topology = triangles ? VertexFormat.Mode.TRIANGLES : VertexFormat.Mode.QUADS;
        var format = uv ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        var mix = blend == 2 ? new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE) : BlendFunction.TRANSLUCENT;
        builder.withUniform("DomainData", UniformType.UNIFORM_BUFFER).withVertexFormat(format, topology);
        for (String sampler : samplers) builder.withSampler(sampler);
        builder.withDepthWrite(write).withDepthTestFunction(test ? DepthTestFunction.LEQUAL_DEPTH_TEST : DepthTestFunction.NO_DEPTH_TEST);
        if (blend != 0) builder.withBlend(mix); else builder.withoutBlend();
        pipelines.put(id, builder.build());
    }

    private static String key(String name, boolean triangles, boolean write, boolean add) {
        return name + (triangles ? "_tri" : "") + (write ? "_solid" : "") + (add ? "_add" : "");
    }

    public static RenderTarget main() { return Minecraft.getInstance().getMainRenderTarget(); }
    public static TextureTarget target(int w, int h, boolean depth) {
        return new TextureTarget("God Wand domains", w, h, depth);
    }
    public static void bind(RenderTarget target) { output = target; }
    public static void reset() { output = null; additive = false; current = null; }
    public static void use(Program program) { current = program; additive = false; }
    public static void additive() { additive = true; }
    public static void texture(Identifier id) {
        atlas.setSampler("Sampler0", Minecraft.getInstance().getTextureManager().getTexture(id).getTextureView());
    }
    public static void tint(float r,float g,float b,float a) { atlas.safeGetUniform("Tint").set(r,g,b,a); }
    public static void snapshot(RenderTarget from, RenderTarget to) {
        // A framebuffer blit can silently leave the previous scene in the reusable target.
        // Sample the current views, including when a mod supplies a different depth format.
        // The destination always has depth. Clear it for LEQUAL so every pixel is replaced.
        var cmd = RenderSystem.getDevice().createCommandEncoder();
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = cmd.createRenderPass(() -> "God Wand live scene", to.getColorTextureView(),
                OptionalInt.empty(), to.getDepthTextureView(), OptionalDouble.of(1.0))) {
            pass.setPipeline(snapshot);
            pass.bindTexture("LiveColor", from.getColorTextureView(), nearest);
            pass.bindTexture("LiveDepth", from.getDepthTextureView(), nearest);
            pass.draw(0, 3);
        }
    }
    public static void clear(RenderTarget mirror) {
        var cmd = RenderSystem.getDevice().createCommandEncoder();
        if (mirror == null) cmd.clearDepthTexture(main().getDepthTexture(), 1.0);
        else cmd.clearColorAndDepthTextures(mirror.getColorTexture(), 0, mirror.getDepthTexture(), 1.0);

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
        private VertexFormat.Mode topology;
        public void upload(MeshData mesh) {
            close();
            try (mesh) {
                count = mesh.drawState().indexCount();
                topology = mesh.drawState().mode();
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
            var pipeline = Objects.requireNonNull(pipelines.get(key(program.name, topology == VertexFormat.Mode.TRIANGLES, write, add)));
            var indices = RenderSystem.getSequentialBuffer(topology);
            var index = indices.getBuffer(count);
            var device = RenderSystem.getDevice();
            var uniforms = device.createBuffer(() -> "Domain uniforms", GpuBuffer.USAGE_UNIFORM, program.data.duplicate().order(ByteOrder.nativeOrder()));
            var cmd = device.createCommandEncoder();
            try (var pass = cmd.createRenderPass(() -> program.name, target.getColorTextureView(), OptionalInt.empty(),
                    target.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                pass.setUniform("DomainData", uniforms.slice());
                program.textures.forEach((name, texture) -> {
                    boolean linear = name.endsWith("Light") || program.name.endsWith("_bloom");
                    pass.bindTexture(name, texture, RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST));
                });
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(index, indices.type());
                pass.drawIndexed(0, 0, count, 1);
            } finally {
                RenderSystem.queueFencedTask(uniforms::close);
            }
        }
    }
}
