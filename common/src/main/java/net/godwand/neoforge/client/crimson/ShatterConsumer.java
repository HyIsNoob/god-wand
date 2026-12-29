package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Shared UV-mapped tile-by-tile shattering {@link VertexConsumer}.
 * Intercepts posed quads from either an {@code EntityModel} (mobs) or a {@code BlockDisplay} (blocks),
 * subdivides each quad into real textured micro-tiles, and peels them off from top-left to bottom-right
 * with 3D tumbling, drift across the screen, solar-gold fracture glow, and smooth alpha fade.
 */
public final class ShatterConsumer implements VertexConsumer {
    private final VertexConsumer out;
    private final float progress;
    private final float objX, objY, objZ, objW, objH;
    private final float rightX, rightZ;
    private final int seed;

    private final float[] vx = new float[4], vy = new float[4], vz = new float[4];
    private final float[] vu = new float[4], vv = new float[4];
    private final float[] vr = new float[4], vg = new float[4], vb = new float[4], va = new float[4];
    private final float[] vnx = new float[4], vny = new float[4], vnz = new float[4];
    private int count = 0;

    // Scratch state for chained vertex() calls
    private float cx, cy, cz, cu, cv, cr = 1f, cg = 1f, cb = 1f, ca = 1f, cnx, cny = 1f, cnz;
    private int cl = LightTexture.FULL_BRIGHT;

    private ShatterConsumer(VertexConsumer out, float progress, float objX, float objY, float objZ,
                            float objW, float objH, float rightX, float rightZ, int seed) {
        this.out = out;
        this.progress = progress;
        this.objX = objX;
        this.objY = objY;
        this.objZ = objZ;
        this.objW = objW;
        this.objH = objH;
        this.rightX = rightX;
        this.rightZ = rightZ;
        this.seed = seed;
    }

    /** Wraps a {@link MultiBufferSource} so all rendered quads shatter using {@code texture}. */
    public static MultiBufferSource wrap(MultiBufferSource buffers, ResourceLocation texture,
                                         Entity entity, float progress, double xOffset, double zOffset,
                                         float width, float height) {
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f look = cam.getLookVector();
        float rx = -look.z, rz = look.x;
        float rlen = (float) Math.sqrt(rx * rx + rz * rz);
        if (rlen > 1e-4f) {
            rx /= rlen;
            rz /= rlen;
        } else {
            rx = 1.0f;
            rz = 0.0f;
        }
        final float rightX = rx;
        final float rightZ = rz;
        final float ox = (float) (entity.getX() + xOffset - camPos.x);
        final float oy = (float) (entity.getY() - camPos.y);
        final float oz = (float) (entity.getZ() + zOffset - camPos.z);
        final float ow = Math.max(0.55f, width);
        final float oh = Math.max(0.85f, height);
        final int seed = entity.getId() * 73856093;

        return rt -> new ShatterConsumer(
                buffers.getBuffer(RenderType.entityTranslucent(texture)),
                progress, ox, oy, oz, ow, oh, rightX, rightZ, seed);
    }

    @Override
    public void vertex(float x, float y, float z, float r, float g, float b, float a,
                       float u, float v, int overlay, int light, float nx, float ny, float nz) {
        vx[count] = x; vy[count] = y; vz[count] = z;
        vu[count] = u; vv[count] = v;
        vr[count] = r; vg[count] = g; vb[count] = b; va[count] = a;
        vnx[count] = nx; vny[count] = ny; vnz[count] = nz;
        if (++count == 4) {
            emitShatteredQuad();
            count = 0;
        }
    }

    private void emitShatteredQuad() {
        float e01 = dist(0, 1);
        float e12 = dist(1, 2);
        int nu = clampInt((int) Math.ceil(e01 / 0.14f), 1, 5);
        int nv = clampInt((int) Math.ceil(e12 / 0.14f), 1, 5);

        float avgNx = (vnx[0] + vnx[1] + vnx[2] + vnx[3]) * 0.25f;
        float avgNy = (vny[0] + vny[1] + vny[2] + vny[3]) * 0.25f;
        float avgNz = (vnz[0] + vnz[1] + vnz[2] + vnz[3]) * 0.25f;

        for (int iu = 0; iu < nu; iu++) {
            float s0 = iu / (float) nu;
            float s1 = (iu + 1) / (float) nu;
            float sm = (s0 + s1) * 0.5f;
            for (int iv = 0; iv < nv; iv++) {
                float t0 = iv / (float) nv;
                float t1 = (iv + 1) / (float) nv;
                float tm = (t0 + t1) * 0.5f;

                float qcx = bilerp(vx, sm, tm);
                float qcy = bilerp(vy, sm, tm);
                float qcz = bilerp(vz, sm, tm);

                float hHash = hash01(seed ^ (Float.floatToRawIntBits(qcx) * 31) ^ (Float.floatToRawIntBits(qcy) * 17) ^ (iu * 97 + iv * 193));
                float relH = clamp01((qcy - objY) / objH);
                float alongR = (qcx - objX) * rightX + (qcz - objZ) * rightZ;
                float relR = clamp01(0.5f + alongR / (objW * 1.15f));

                // Top-left peels away first; bottom-right breaks last so mobs & blocks literally erode into fragments!
                float peelOrder = clamp01(0.58f * (1.0f - relH) + 0.30f * (1.0f - relR) + 0.12f * hHash);
                float localK = clamp01((progress - peelOrder * 0.60f) / 0.40f);
                if (localK >= 0.99f) continue;

                float alpha = localK < 0.01f ? 1.0f : (float) (1.0 - smooth(0.58, 1.0, localK));
                if (alpha <= 0.03f) continue;

                // Tile tint: exact real texture -> glowing solar gold -> bright white spark at vanish
                float crOut = 1.0f, cgOut = 1.0f, cbOut = 1.0f;
                if (localK > 0.25f) {
                    float glow = clamp01((localK - 0.25f) / 0.55f);
                    float whiteShift = 1.0f - clamp01((localK - 0.72f) / 0.28f);
                    cgOut = 1.0f - 0.14f * glow * whiteShift;
                    cbOut = 1.0f - 0.55f * glow * whiteShift;
                }

                // Position offset & 3D tumbling around the tile's own center
                float accel = localK * localK;
                float drift = accel * (1.1f + hHash * 2.1f);
                float lift = accel * (0.45f + (1.0f - hHash) * 1.25f);
                float outPush = accel * (0.18f + hHash * 0.42f);
                float ox = rightX * drift + avgNx * outPush;
                float oy = lift + avgNy * outPush;
                float oz = rightZ * drift + avgNz * outPush;

                float scale = localK < 0.01f ? 1.0f : (1.0f - localK * 0.62f);
                float ax = localK * (4.5f + hHash * 5.0f);
                float ay = localK * (3.2f + (1.0f - hHash) * 4.5f);
                float cosX = (float) Math.cos(ax), sinX = (float) Math.sin(ax);
                float cosY = (float) Math.cos(ay), sinY = (float) Math.sin(ay);

                float[] ss = {s0, s1, s1, s0};
                float[] tt = {t0, t0, t1, t1};
                for (int k = 0; k < 4; k++) {
                    float px = (bilerp(vx, ss[k], tt[k]) - qcx) * scale;
                    float py = (bilerp(vy, ss[k], tt[k]) - qcy) * scale;
                    float pz = (bilerp(vz, ss[k], tt[k]) - qcz) * scale;
                    if (localK > 0.01f) {
                        float y1 = py * cosX - pz * sinX;
                        float z1 = py * sinX + pz * cosX;
                        float x2 = px * cosY + z1 * sinY;
                        float z2 = -px * sinY + z1 * cosY;
                        px = x2; py = y1; pz = z2;
                    }
                    float u = bilerp(vu, ss[k], tt[k]);
                    float v = bilerp(vv, ss[k], tt[k]);
                    out.vertex(qcx + px + ox, qcy + py + oy, qcz + pz + oz)
                            .color(crOut * vr[k], cgOut * vg[k], cbOut * vb[k], alpha * va[k])
                            .uv(u, v)
                            .overlayCoords(OverlayTexture.NO_OVERLAY)
                            .uv2(LightTexture.FULL_BRIGHT)
                            .normal(avgNx, avgNy, avgNz)
                            .endVertex();
                }
            }
        }
    }

    private float dist(int a, int b) {
        float dx = vx[a] - vx[b], dy = vy[a] - vy[b], dz = vz[a] - vz[b];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float bilerp(float[] c, float s, float t) {
        float top = c[0] + (c[1] - c[0]) * s;
        float bot = c[3] + (c[2] - c[3]) * s;
        return top + (bot - top) * t;
    }

    private static float hash01(int x) {
        x ^= (x << 13);
        x ^= (x >>> 17);
        x ^= (x << 5);
        return ((x & 0x7FFFFFFF) % 10000) / 10000.0f;
    }

    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
    private static int clampInt(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static double smooth(double e0, double e1, double x) {
        double k = Math.max(0.0, Math.min(1.0, (x - e0) / (e1 - e0)));
        return k * k * (3.0 - 2.0 * k);
    }

    @Override public VertexConsumer vertex(double x, double y, double z) { cx = (float) x; cy = (float) y; cz = (float) z; return this; }
    @Override public VertexConsumer color(int r, int g, int b, int a) { cr = r / 255f; cg = g / 255f; cb = b / 255f; ca = a / 255f; return this; }
    @Override public VertexConsumer uv(float u, float v) { cu = u; cv = v; return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { cl = (v << 16) | (u & 0xFFFF); return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { cnx = x; cny = y; cnz = z; return this; }
    @Override public void endVertex() { vertex(cx, cy, cz, cr, cg, cb, ca, cu, cv, OverlayTexture.NO_OVERLAY, cl, cnx, cny, cnz); }
    @Override public void defaultColor(int r, int g, int b, int a) { cr = r / 255f; cg = g / 255f; cb = b / 255f; ca = a / 255f; }
    @Override public void unsetDefaultColor() { cr = cg = cb = ca = 1f; }
}
