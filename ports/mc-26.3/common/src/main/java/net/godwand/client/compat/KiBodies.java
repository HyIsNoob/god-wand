package net.godwand.client.compat;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Bodies and blocks the ki draws by itself. This version has no immediate entity buffers, so they go through GodWandGeometry. */
public final class KiBodies {
    private KiBodies() {}

    /** Drawn at once: the light pass that follows reads their depth. */
    private static void draw(RenderLevelStageEvent e, BufferBuilder out, Identifier texture, boolean blend, boolean write, boolean add) {
        var mesh = out.build();
        if (mesh == null) return;
        if (blend) GodWandGeometry.enableBlend(); else GodWandGeometry.disableBlend();
        if (add) GodWandGeometry.additiveBlend(); else GodWandGeometry.defaultBlendFunc();
        GodWandGeometry.enableDepthTest();
        GodWandGeometry.depthMask(write);
        GodWandGeometry.disableCull();
        GodWandGeometry.colorWrite(true);
        GodWandGeometry.dominion(false);
        GodWandGeometry.bluered(false);
        GodWandGeometry.setShaderColor(1, 1, 1, 1);
        GodWandGeometry.textured();
        GodWandGeometry.setShaderTexture(0, texture);
        GodWandGeometry.draw(mesh);
        GodWandGeometry.colored();
        GodWandGeometry.defaultBlendFunc();
        GodWandGeometry.depthMask(true);
        GodWandGeometry.deferFlush(e.getModelViewMatrix());
        GodWandGeometry.flushDeferred(e.getProjectionMatrix());
    }

    private static BufferBuilder begin() {
        return GodWandGeometry.begin(PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    private static float shade(int light) {
        return Mth.clamp(.26f + .74f * Math.max(LightCoordsUtil.block(light), LightCoordsUtil.sky(light)) / 15f, .26f, 1);
    }

    /** A model in one glowing colour. {@code white} is how far it is washed out, as the hurt overlay does. */
    public static void model(RenderLevelStageEvent e, Model<?> model, PoseStack pose, Identifier texture, int colour, float white) {
        var out = begin();
        model.renderToBuffer(pose, new Paint(out, 1 - white, 0, false), LightCoordsUtil.FULL_BRIGHT, 0, colour);
        draw(e, out, texture, true, false, false);
        if (white <= 0) return;
        // The wash goes over the texture, not into it, or dark clothes stay dark.
        out = begin();
        model.renderToBuffer(pose, new Paint(out, 0, 1, false), LightCoordsUtil.FULL_BRIGHT, 0, (int) ((colour >>> 24) * white) << 24);
        draw(e, out, Identifier.fromNamespaceAndPath("godwand", "textures/misc/white.png"), true, false, true);
    }

    /** Turns lit entity vertices into plain coloured ones: the two fixed lights of vanilla, then the light of the place. */
    private static final class Paint implements VertexConsumer {
        private final VertexConsumer out;
        private final float gain, white;
        private final boolean lit;
        private int colour = -1, light = LightCoordsUtil.FULL_BRIGHT;
        Paint(VertexConsumer out, float gain, float white, boolean lit) { this.out = out; this.gain = gain; this.white = white; this.lit = lit; }

        @Override public VertexConsumer addVertex(float x, float y, float z) { out.addVertex(x, y, z); colour = -1; return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return setColor(a << 24 | r << 16 | g << 8 | b); }
        @Override public VertexConsumer setColor(int argb) { colour = argb; return this; }
        @Override public VertexConsumer setUv(float u, float v) { out.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { light = u & 0xffff | v << 16; return this; }
        @Override public VertexConsumer setUv3(float u, float v) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
        /** The normal comes last and settles the colour. */
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            // (0.2, 1, -0.7) and (-0.2, 1, 0.7), normalised.
            float a = Math.max(0, .1617f * x + .8085f * y - .5659f * z), b = Math.max(0, -.1617f * x + .8085f * y + .5659f * z);
            float k = Math.min(1, .6f * (a + b) + .4f) * (lit ? shade(light) : 1) * gain, w = 255 * white;
            out.setColor((int) ((colour >> 16 & 255) * k + w), (int) ((colour >> 8 & 255) * k + w), (int) ((colour & 255) * k + w), colour >>> 24);
            return this;
        }
    }

    /** The vertices of a player as they would be drawn now, one consumer for each texture. */
    public static void capture(AbstractClientPlayer p, float pt, Function<Identifier, VertexConsumer> sheets) {
        capture(Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(p, pt), sheets);
    }

    private static <S extends EntityRenderState> void capture(S state, Function<Identifier, VertexConsumer> sheets) {
        EntityRenderer<?, ? super S> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(state);
        PoseStack pose = new PoseStack();
        Vec3 offset = renderer.getRenderOffset(state);
        pose.translate(offset.x, offset.y, offset.z);
        // Only models and custom geometry carry the colours of the body. Name tags, shadows and flames do not.
        // shortcut: vanilla items in the hand are left out, add submitItem when someone misses them.
        InvocationHandler taker = (proxy, method, args) -> {
            switch (method.getName()) {
                case "order" -> { return proxy; }
                case "submitModel" -> {
                    if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
                    var texture = texture((RenderType) args[3]);
                    if (texture != null && args[7] == null)
                        pose((Model<?>) args[0], args[1]).renderToBuffer((PoseStack) args[2], sheets.apply(texture), (int) args[4], (int) args[5], (int) args[6]);
                }
                case "submitCustomGeometry" -> {
                    var texture = texture((RenderType) args[1]);
                    if (texture != null) ((SubmitNodeCollector.CustomGeometryRenderer) args[2]).render(((PoseStack) args[0]).last(), sheets.apply(texture));
                }
                default -> { if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args); }
            }
            return null;
        };
        renderer.submit(state, pose, (SubmitNodeCollector) Proxy.newProxyInstance(KiBodies.class.getClassLoader(),
                new Class<?>[]{SubmitNodeCollector.class}, taker), new CameraRenderState());
    }

    @SuppressWarnings("unchecked")
    private static <S> Model<S> pose(Model<S> model, Object state) {
        model.setupAnim((S) state);
        return model;
    }

    private static Identifier texture(RenderType type) {
        if (type.format() != DefaultVertexFormat.ENTITY || type.primitiveTopology() != PrimitiveTopology.QUADS) return null;
        var skin = type.state.textures.get("Sampler0");
        return skin == null ? null : skin.location();
    }

    /** Streaks cut out of a captured body. */
    public static final class Streaks {
        private final BufferBuilder builder = begin();
        public final VertexConsumer out = new Paint(builder, 1, 0, true);
        public void draw(RenderLevelStageEvent e, Identifier texture) { KiBodies.draw(e, builder, texture, true, true, false); }
    }

    /** Loose blocks, lit from one place each. */
    public static final class Blocks {
        private final BufferBuilder out = begin();
        private final List<BlockStateModelPart> parts = new ArrayList<>();
        private final RandomSource random = RandomSource.create();
        private final Vector3f at = new Vector3f();

        public void add(BlockState state, BlockPos lightAt, PoseStack pose) {
            var mc = Minecraft.getInstance();
            parts.clear();
            random.setSeed(42);
            mc.getModelManager().getBlockStateModelSet().get(state).collectParts(random, parts);
            float light = shade(LightCoordsUtil.getLightCoords(mc.level, lightAt));
            for (var part : parts) {
                for (var side : Direction.values()) for (var quad : part.getQuads(side)) quad(state, lightAt, pose.last().pose(), quad, light);
                for (var quad : part.getQuads(null)) quad(state, lightAt, pose.last().pose(), quad, light);
            }
        }

        private void quad(BlockState state, BlockPos pos, Matrix4f pose, BakedQuad quad, float light) {
            float k = light * switch (quad.direction()) {
                case UP -> 1f;
                case DOWN -> .5f;
                case NORTH, SOUTH -> .8f;
                case EAST, WEST -> .6f;
            };
            var mc = Minecraft.getInstance();
            int index = quad.materialInfo().tintIndex(), tint = -1;
            var source = index < 0 ? null : mc.getBlockColors().getTintSource(state, index);
            if (source != null) tint = source.colorInWorld(state, mc.level, pos);
            for (int i = 0; i < 4; i++) {
                var corner = quad.position(i);
                at.set(corner.x(), corner.y(), corner.z()).mulPosition(pose);
                long uv = quad.packedUV(i);
                out.addVertex(at.x, at.y, at.z).setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
                        .setColor((int) ((tint >> 16 & 255) * k), (int) ((tint >> 8 & 255) * k), (int) ((tint & 255) * k), 255);
            }
        }

        public void draw(RenderLevelStageEvent e) { KiBodies.draw(e, out, TextureAtlas.LOCATION_BLOCKS, false, true, false); }
    }
}
