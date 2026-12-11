package net.godwand.client;

import net.minecraft.world.phys.Vec3;

/**
 * Ice Domain's material quads: drawn with the ice effects of the Blue/Red VFX shader (godwand_bluered.fsh, effects 18-20), which build the
 * look per pixel (glass, veins, fractures, frost, glints) instead of flat colour. Two passes: the body, alpha blended, and its light, added.
 * Built each frame camera-relative with straight alpha (GateDraw's premultiplied glow does not apply here), replayed by IceDomainRenderer.
 */
final class IceFx {
    static final int PETAL = 18, CRYSTAL = 19, GLOW = 20, FLOOR = 21, FLAKE = 22, SWEEP = 23, RIFT = 24;

    /** Texture coordinates (u, v per corner a, b, d, e) for a quad of {@code effect}, body pass, local x0..x1, y0..y1 (each within 0..1). */
    static float[] uv(int effect, int pattern, double x0, double x1, double y0, double y1) {
        float s = 2 * pattern, v = 2 + effect;
        float u0 = s + .001f + (float) (clamp01(x0) * .998), u1 = s + .001f + (float) (clamp01(x1) * .998);
        float v0 = v + .001f + (float) (clamp01(y0) * .998), v1 = v + .001f + (float) (clamp01(y1) * .998);
        return new float[]{u0, v0, u1, v0, u1, v1, u0, v1};
    }
    static final int QUAD_BUDGET = 24000;

    final GateDraw.Record rec = new GateDraw.Record();
    private Vec3 eye = Vec3.ZERO;

    void begin(Vec3 eye) {
        rec.clear();
        this.eye = eye;
    }

    Vec3 eye() { return eye; }

    int quads() { return rec.quads[0] + rec.quads[1]; }

    /**
     * One quad of an effect: corners a (x0, y0), b (x1, y0), d (x1, y1), e (x0, y1) in the effect's local space (0..1 each way), a tint per
     * corner. {@code light} puts it in the added pass; {@code pattern} picks the effect's own variation (the same pattern lines a body and
     * its light up).
     */
    void quad(boolean light, Vec3 a, Vec3 b, Vec3 d, Vec3 e, int effect, int pattern, int ca, int cb, int cd, int ce, double alpha,
              double x0, double x1, double y0, double y1) {
        int layer = light ? 1 : 0;
        if (alpha <= 0.004 || rec.quads[layer] >= QUAD_BUDGET) return;
        float seed = 2 * pattern + (light ? 1 : 0);
        float u0 = seed + .001f + (float) (clamp01(x0) * .998), u1 = seed + .001f + (float) (clamp01(x1) * .998);
        float v0 = 2 + effect + .001f + (float) (clamp01(y0) * .998), v1 = 2 + effect + .001f + (float) (clamp01(y1) * .998);
        int al = (int) Math.round(clamp01(alpha) * 255) << 24;
        add(layer, a, al | (ca & 0xFFFFFF), u0, v0);
        add(layer, b, al | (cb & 0xFFFFFF), u1, v0);
        add(layer, d, al | (cd & 0xFFFFFF), u1, v1);
        add(layer, e, al | (ce & 0xFFFFFF), u0, v1);
        rec.quads[layer]++;
    }

    /** A camera-facing quad of an effect, half size {@code size}, in the light pass. */
    void sprite(Vec3 at, double size, int effect, int pattern, int color, double alpha) {
        Vec3 look = at.subtract(eye);
        if (look.lengthSqr() < 1e-6 || alpha <= 0) return;
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = (right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize()).scale(size);
        Vec3 up = right.cross(look).normalize().scale(size);
        quad(true, at.subtract(right).add(up), at.add(right).add(up), at.add(right).subtract(up), at.subtract(right).subtract(up),
                effect, pattern, color, color, color, color, alpha, 0, 1, 0, 1);
    }

    private void add(int layer, Vec3 p, int argb, float u, float v) {
        rec.add(layer, (float) (p.x - eye.x), (float) (p.y - eye.y), (float) (p.z - eye.z), argb, u, v);
    }

    private static double clamp01(double x) { return Math.max(0, Math.min(1, x)); }
}
