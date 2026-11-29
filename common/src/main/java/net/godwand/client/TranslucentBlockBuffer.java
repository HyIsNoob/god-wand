package net.godwand.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.Mth;

/**
 * Lightweight translucent MultiBufferSource wrapper used strictly in first-person view for Block Dominion's
 * controlled blocks so raised shields and orbiting blocks stay gently see-through without blinding the player.
 */
public final class TranslucentBlockBuffer {
    private TranslucentBlockBuffer() {}

    public static MultiBufferSource wrap(MultiBufferSource delegate, float alpha) {
        float clamped = Mth.clamp(alpha, 0.08f, 1.0f);
        if (clamped >= 0.99f || delegate == null) return delegate;
        return new WrappedSource(delegate, clamped);
    }

    public static float alphaOf(MultiBufferSource source) {
        return source instanceof WrappedSource ws ? ws.alpha : 1.0f;
    }

    public static MultiBufferSource unwrap(MultiBufferSource source) {
        return source instanceof WrappedSource ws ? ws.delegate : source;
    }

    private static final class WrappedSource implements MultiBufferSource {
        final MultiBufferSource delegate;
        final float alpha;

        WrappedSource(MultiBufferSource delegate, float alpha) {
            this.delegate = delegate;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new AlphaConsumer(delegate.getBuffer(Sheets.translucentCullBlockSheet()), alpha);
        }
    }

    private static final class AlphaConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float alphaScale;

        AlphaConsumer(VertexConsumer delegate, float alphaScale) {
            this.delegate = delegate;
            this.alphaScale = alphaScale;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor(r, g, b, Mth.clamp(Math.round(a * alphaScale), 1, 255));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue,
                                float alpha, int[] lights, int overlay, boolean readExistingColor) {
            delegate.putBulkData(pose, quad, brightness, red, green, blue, alpha * alphaScale, lights, overlay, readExistingColor);
        }
    }
}
