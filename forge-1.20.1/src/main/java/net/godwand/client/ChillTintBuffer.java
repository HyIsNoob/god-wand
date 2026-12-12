package net.godwand.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;

/** Applies the Ice Domain tint to base model vertices, including render calls wrapped by other mods. */
public final class ChillTintBuffer extends VertexConsumerWrapper {
    private static final int RED = 150;
    private static final int GREEN = 205;

    public ChillTintBuffer(VertexConsumer parent) {
        super(parent);
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        parent.color(red * RED / 255, green * GREEN / 255, blue, alpha);
        return this;
    }

    @Override
    public void defaultColor(int red, int green, int blue, int alpha) {
        parent.defaultColor(red * RED / 255, green * GREEN / 255, blue, alpha);
    }

    @Override
    public void vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                       float u, float v, int overlay, int light, float normalX, float normalY, float normalZ) {
        parent.vertex(x, y, z, red * (RED / 255f), green * (GREEN / 255f), blue, alpha,
                u, v, overlay, light, normalX, normalY, normalZ);
    }
}
