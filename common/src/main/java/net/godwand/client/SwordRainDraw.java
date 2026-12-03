package net.godwand.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.godwand.client.SwordRainRenderer.Frame;
import net.godwand.client.SwordRainRenderer.Hit;
import net.godwand.client.SwordRainRenderer.Planted;
import net.godwand.skill.SwordRainSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static net.godwand.skill.SwordRainSequence.*;

/** Pure geometry of Sword Rain: the dial, the master swords, the sky of light swords, the rain, the streams, the giant sword of 開天 and its impact.
 *  Layer 0 is the solid body (the giant swords), 1 the additive light on the Gate atlas, 2 the swords and portals on the Sword Rain atlas; -1 emits all (tests). */
final class SwordRainDraw {
    private SwordRainDraw() {}

    static final int GOLD = 0xFFCF5A, CORE = 0xFFF4D2, WHITE = 0xFFFFFF, DUST = 0xB9B2A2;
    /** Height of the dial above the anchor; the sky tiers lie under it. */
    static final double DIAL_HEIGHT = 140, GIANT_LENGTH = 390, GIANT_WIDTH = 24, FLANK_LENGTH = 225, SKY_SWORD = 6.5, LOD_FAR = 90;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    interface Ground { double y(double x, double z); }

    /** Quad sink: own budget, camera-relative vertices pulled inside the far plane like the Gate's. */
    static final class Emit {
        final VertexConsumer v; final Matrix4f m; final Vec3 eye; final int layer; boolean premultiplied; int quads, smoke;
        /** Distance from the eye to the nearest sword in flight drawn this pass. */
        double near = 1e9;
        Emit(VertexConsumer v, Matrix4f m, Vec3 eye, int layer) { this.v = v; this.m = m; this.eye = eye; this.layer = layer; }
        boolean body() { return layer <= 0; }
        boolean glow() { return layer == 1 || layer < 0; }
        boolean swords() { return layer == 2 || layer < 0; }
        /** The storm: dark, alpha-blended, no depth written (its soft puffs overlap). */
        boolean clouds() { return layer == 3 || layer < 0; }
        /** The portals: light added over the world from the Sword Rain atlas (owner, 2026-11-23: blended over, they looked pasted on). */
        boolean portals() { return layer == 4 || layer < 0; }
        boolean room() { return quads < SwordRainRenderer.budget(layer); }
        void vertex(Vec3 p, int color, double alpha, float u, float w) {
            Vec3 q = GateDraw.pull(p.subtract(eye), GateDraw.farPlane);
            double a = GateDraw.clamp01(alpha), k = premultiplied ? a : 1;
            v.addVertex(m, (float) q.x, (float) q.y, (float) q.z)
                    .setColor((int) (((color >> 16) & 255) * k), (int) (((color >> 8) & 255) * k), (int) ((color & 255) * k), premultiplied && layer != 2 ? 255 : (int) (a * 255)).setUv(u, w);  // the swords pass blends (premultiplied over): crystal shows its colour
        }
        void grad(Vec3 a, Vec3 b, Vec3 d, Vec3 e, int color, double aa, double ab, double ad, double ae) {
            if (!room() || aa <= 0 && ab <= 0 && ad <= 0 && ae <= 0) return;
            float u = GateAtlas.SOLID_U, w = GateAtlas.SOLID_V;
            vertex(a, color, aa, u, w); vertex(b, color, ab, u, w); vertex(d, color, ad, u, w); vertex(e, color, ae, u, w);
            quads++;
        }
        void quad(Vec3 a, Vec3 b, Vec3 d, Vec3 e, int color, double alpha) { grad(a, b, d, e, color, alpha, alpha, alpha, alpha); }
        void tex(Vec3 a, Vec3 b, Vec3 d, Vec3 e, GateAtlas.Region r, double u0, double u1, double v0, double v1, int color, double alpha) {
            if (!room() || alpha <= 0) return;
            vertex(a, color, alpha, r.u(u0), r.v(v0)); vertex(b, color, alpha, r.u(u1), r.v(v0));
            vertex(d, color, alpha, r.u(u1), r.v(v1)); vertex(e, color, alpha, r.u(u0), r.v(v1));
            quads++;
        }
        /** A soft puff of cloud or dust from the Sword Rain atlas (640,0 128x128), turned by {@code roll} so neighbours never repeat. */
        /** How much of a soft card of {@code size} at {@code at} to show: it thins out as the lens comes up to it and goes as the lens passes into it
         *  (owner, 2026-11-26: the light and smoke looked like pictures pasted on - a flat card cutting across the view is the giveaway). */
        double nearFade(Vec3 at, double size) {
            double d = Math.sqrt(at.distanceToSqr(eye));
            return GateDraw.smooth((d - size * .4) / (size * 1.6));
        }
        void puff(Vec3 at, double size, double alpha, int color, double roll) {
            Vec3 look = at.subtract(eye);
            alpha *= nearFade(at, size);
            if (look.lengthSqr() < 1e-6 || alpha <= .003 || !room()) return;
            Vec3 right = look.cross(UP);
            right = (right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize()).scale(size);
            Vec3 up = right.cross(look).normalize().scale(size);
            Vec3 r = right.scale(Math.cos(roll)).add(up.scale(Math.sin(roll))), u = up.scale(Math.cos(roll)).subtract(right.scale(Math.sin(roll)));
            float u0 = su(640), u1 = su(768), v0 = sv(0), v1 = sv(128);
            vertex(at.subtract(r).subtract(u), color, alpha, u0, v0); vertex(at.add(r).subtract(u), color, alpha, u1, v0);
            vertex(at.add(r).add(u), color, alpha, u1, v1); vertex(at.subtract(r).add(u), color, alpha, u0, v1);
            quads++;
        }
        /** A soft round glint from the Sword Rain atlas (576,0 64x64), for motes in the swords pass. */
        void glint(Vec3 at, double size, double alpha, int color) {
            Vec3 look = at.subtract(eye);
            alpha *= nearFade(at, size);
            if (look.lengthSqr() < 1e-6 || alpha <= .003 || !room()) return;
            Vec3 right = look.cross(UP);
            right = (right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize()).scale(size);
            Vec3 up = right.cross(look).normalize().scale(size);
            float u0 = su(576), u1 = su(640), v0 = sv(0), v1 = sv(64);
            vertex(at.subtract(right).subtract(up), color, alpha, u0, v0); vertex(at.add(right).subtract(up), color, alpha, u1, v0);
            vertex(at.add(right).add(up), color, alpha, u1, v1); vertex(at.subtract(right).add(up), color, alpha, u0, v1);
            quads++;
        }
        void sprite(Vec3 at, double size, double alpha, int color, GateAtlas.Region region) {
            Vec3 look = at.subtract(eye);
            alpha *= nearFade(at, size);
            if (look.lengthSqr() < 1e-6 || alpha <= .003) return;
            Vec3 right = look.cross(UP);
            right = (right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize()).scale(size);
            Vec3 up = right.cross(look).normalize().scale(size);
            tex(at.subtract(right).subtract(up), at.add(right).subtract(up), at.add(right).add(up), at.subtract(right).add(up), region, 0, 1, 0, 1, color, alpha);
        }
    }

    static double smooth(double x) { return GateDraw.smooth(x); }
    static double clamp01(double x) { return GateDraw.clamp01(x); }
    private static Vec3 lerp(Vec3 a, Vec3 b, double t) { return a.add(b.subtract(a).scale(t)); }

    /** Unit vector the rain falls along: down, leaning forward along the caster's yaw (reference 01: the sky pours diagonally). */
    static Vec3 rainDir(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(-Math.sin(r) * .45, -1, Math.cos(r) * .45).normalize();
    }
    /** Ceiling-clamped hover limit for the active local cast (updated from the client world each tick; defaults to HOVER in tests). */
    static volatile double activeHoverLimit = HOVER;
    /** Point where the caster stands this frame (hovering, clamped beneath any ceiling). */
    static Vec3 caster(Frame f) {
        double end = f.attackAge() >= DROP_AT ? f.attackAge() - DROP_AT : -1;
        return f.anchor().add(0, Math.min(hover(f.age(), end), activeHoverLimit), 0);
    }
    /** The picture's own clock through each blow of 開天 (owner, 2026-11-27: more weight): a hit-stop - all but frozen for a few ticks as the blade
     *  goes in (the camera still shaking), then running at double speed until it has caught the true time again. Only what is drawn waits; the
     *  server's blows and craters keep the true time. */
    static double hitStop(double c) {
        for (int k = 0; k < IMPACTS.length; k++) {
            double d = c - IMPACTS[k], hold = k == 0 ? 4 : 2.5;
            if (d < 0 || d >= 2 * hold) continue;
            double shown = d < hold ? .08 * d : .08 * hold + (d - hold) * (2 - .08);
            return IMPACTS[k] + shown;
        }
        return c;
    }
    /** How much of the whole scene is left as it ends (1 until the finisher's dust settles, 0 at the very end). */
    static double out(Frame f) { return f.attackAge() < 0 ? 1 : 1 - smooth((f.attackAge() - FINISH_TO + 10) / (END_TICKS + 10.0)); }
    /** How deep the night is: falls with the rise, lifts with the end. */
    static double night(Frame f) { return smooth((f.age() - BANG + 2) / 6.0) * out(f); }

    /** A light sword from {@code base} (pommel) along {@code dir}: soft glow, gold blade, white core, guard and grip; far away only glow and blade. */
    static void sword(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail, int variant) { shown(e, base, dir, len, alpha, trail, 1, variant); }

    /** Sword Rain atlas (512x256): the pixel sword (tip at the top), the portal, a soft glow. */
    static final double ATLAS_W = 1024, ATLAS_H = 1024;
    static final int VARIANTS = 6;
    static float su(double px) { return (float) (px / ATLAS_W); }
    static float sv(double px) { return (float) (px / ATLAS_H); }

    /** The front {@code k} (0..1) of a pixel sword whose tip is at {@code base + dir * len * k}: k < 1 is a sword still coming out of its portal at {@code base}. */
    static void shown(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail, double k, int variant) {
        if (!e.swords() || alpha <= 0.003 || k <= 0 || !e.room()) return;
        Vec3 tip = base.add(dir.scale(len * k)), mid = base.add(dir.scale(len * k * .5));
        Vec3 s = dir.cross(mid.subtract(e.eye));
        if (s.lengthSqr() < 1e-10) return;
        s = s.normalize();
        double dist = mid.distanceTo(e.eye);
        alpha *= smooth((dist - 1.5) / 5);
        if (alpha <= 0.003) return;
        // The sprite is four times as long as wide; far off it never drops under a pixel (it would flicker).
        Vec3 w = s.scale(Math.max(len / 8, dist * .004));
        Vec3 a0 = base.subtract(w), a1 = base.add(w), b1 = tip.add(w), b0 = tip.subtract(w);
        // Far off, a soft streak drawn for a few pixels (owner, 2026-11-23: the fine design glittered as the camera moved); near, the full design.
        boolean far = dist > FAR_SWORD;
        int col = far ? 768 + 64 * Math.floorMod(variant, 4) : 64 * Math.floorMod(variant, VARIANTS);
        float u0 = su(col), u1 = su(col + 64), vTip = sv(0), vBase = sv(256 * k);
        if (far || !e.room()) {
            e.vertex(a0, 0xFFFFFF, alpha, u0, vBase); e.vertex(a1, 0xFFFFFF, alpha, u1, vBase);
            e.vertex(b1, 0xFFFFFF, alpha, u1, vTip); e.vertex(b0, 0xFFFFFF, alpha, u0, vTip);
            e.quads++;
        } else bevel(e, base, tip, w, mid, u0, su(col + 32), u1, vBase, vTip, alpha);
        if (trail > 0 && e.room()) {
            // A streak behind it, drawn from the white core of the blade.
            Vec3 back = base.subtract(dir.scale(trail)), t = s.scale(len * .04);
            float cu = su(col + 32), cv = sv(120);
            e.vertex(base.subtract(t), GOLD, .6 * alpha, cu, cv); e.vertex(base.add(t), GOLD, .6 * alpha, cu, cv);
            e.vertex(back.add(t.scale(.2)), GOLD, 0, cu, cv); e.vertex(back.subtract(t.scale(.2)), GOLD, 0, cu, cv);
            e.quads++;
        }
    }

    /** A blade with thickness (owner, 2026-11-23: the flat ones looked thin as paper): two faces meeting at a ridge that stands out toward the eye
     *  by half the blade's width, the texture's left half on one face and its right half on the other, one face lit and the other in shade. */
    static void bevel(Emit e, Vec3 base, Vec3 tip, Vec3 w, Vec3 mid, float u0, float um, float u1, float vBase, float vTip, double alpha) {
        Vec3 axis = tip.subtract(base).normalize(), to = e.eye.subtract(mid);
        to = to.subtract(axis.scale(to.dot(axis)));
        if (to.lengthSqr() < 1e-10) return;
        Vec3 ridge = to.normalize().scale(w.length() * .5);
        Vec3 rb = base.add(ridge), rt = tip.add(ridge);
        e.vertex(base.subtract(w), 0xFFFFFF, alpha, u0, vBase); e.vertex(rb, 0xFFFFFF, alpha, um, vBase);
        e.vertex(rt, 0xFFFFFF, alpha, um, vTip); e.vertex(tip.subtract(w), 0xFFFFFF, alpha, u0, vTip);
        e.quads++;
        e.vertex(rb, SHADE, alpha, um, vBase); e.vertex(base.add(w), SHADE, alpha, u1, vBase);
        e.vertex(tip.add(w), SHADE, alpha, u1, vTip); e.vertex(rt, SHADE, alpha, um, vTip);
        e.quads++;
    }
    static final int SHADE = 0x8F8371;
    /** Ticks the command's wave takes to run from the caster to the wall's far rim. */
    static final double ACT_SPREAD = 22, DIM_DELAY = 24;
    /** When the light spreads over the held wall, just before every blade goes up. */
    static final int HUSH_FLARE = A6 + HUSH - 7;
    /** Past this the small swords are drawn as soft streaks. */
    static final double FAR_SWORD = 55;
    /** Pieces a giant blade is drawn in, lengthwise, so it can break up. */
    static final int SEGMENTS = 16;  // the shaded face: dark enough that the ridge reads

    /** A golden portal of the treasury: a disc facing {@code normal}, turning with {@code spin}, a ripple running out from it while it opens. */
    static void portal(Emit e, Vec3 c, Vec3 normal, double size, double alpha, double spin, double ripple) {
        if (!e.portals() || alpha <= 0.003 || !e.room()) return;
        Vec3 a = normal.cross(Math.abs(normal.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), b = normal.cross(a).normalize();
        Vec3 x = a.scale(Math.cos(spin)).add(b.scale(Math.sin(spin))), y = b.scale(Math.cos(spin)).subtract(a.scale(Math.sin(spin)));
        // The heart: soft white-hot light (owner, 2026-11-23: no picture - light welling up, rings spreading out of it like gold water).
        double breathe = 1 + .06 * Math.sin(spin * 2.3);  // the heart swells and settles, never quite still
        disc(e, c, x.scale(size * .8 * breathe), y.scale(size * .8 * breathe), alpha);
        int rings = c.distanceToSqr(e.eye) < 120 * 120 ? 3 : 1;
        // A soft light round the near ones (owner, 2026-11-26: less like a cut-out); far off it is smaller than the glow the bloom gives.
        if (c.distanceToSqr(e.eye) < 40 * 40) disc(e, c.subtract(normal.scale(.03)), x.scale(size * 2.3), y.scale(size * 2.3), alpha * .16);
        for (int k = 0; k < rings; k++) {
            double ph = (spin * .55 + (double) k / rings) % 1, sc = size * (.3 + .95 * ph);
            double ex = 1 + .07 * Math.sin(spin * 1.7 + k * 2), ey = 1 + .07 * Math.cos(spin * 1.3 + k * 2);  // a liquid wobble
            // White as it wells up, going gold as it spreads (owner, 2026-11-26: improve the portals).
            ringDisc(e, c.add(normal.scale(.02 * (k + 1))), x.scale(sc * ex), y.scale(sc * ey), alpha * Math.sin(Math.PI * ph) * .85, mix(0xFFFFFF, PORTAL_GOLD, ph));
        }
        // Its rim: a steady gold ring that holds the shape of a gate, and on the near ones a crown of short marks turning round it.
        if (rings > 1) ringDisc(e, c.add(normal.scale(.05)), x.scale(size * 1.12), y.scale(size * 1.12), alpha * .5, PORTAL_GOLD);
        if (c.distanceToSqr(e.eye) < 40 * 40) for (int m = 0; m < 12 && e.room(); m++) {  // the crown only where it can be made out
            double th = m * Math.PI / 6 - spin * .4, r0 = size * 1.2, r1 = size * (m % 3 == 0 ? 1.42 : 1.3);
            Vec3 dir = a.scale(Math.cos(th)).add(b.scale(Math.sin(th))), w = a.scale(-Math.sin(th)).add(b.scale(Math.cos(th))).scale(size * .035);
            Vec3 p0 = c.add(dir.scale(r0)).add(normal.scale(.06)), p1 = c.add(dir.scale(r1)).add(normal.scale(.06));
            float tu = su(608), tv = sv(32);  // a solid texel of this pass's own atlas (as the star uses)
            e.vertex(p0.subtract(w), PORTAL_GOLD, alpha * .6, tu, tv); e.vertex(p0.add(w), PORTAL_GOLD, alpha * .6, tu, tv);
            e.vertex(p1.add(w.scale(.4)), PORTAL_GOLD, alpha * .15, tu, tv); e.vertex(p1.subtract(w.scale(.4)), PORTAL_GOLD, alpha * .15, tu, tv);
            e.quads++;
        }
        // A star of light at the heart of the near ones, turning slowly.
        if (rings > 1) {
            float su0 = su(608), sv0 = sv(32);
            for (int k = 0; k < 2; k++) {
                double th = spin * .3 + k * Math.PI / 2;
                Vec3 along = a.scale(Math.cos(th)).add(b.scale(Math.sin(th))), across = b.scale(Math.cos(th)).subtract(a.scale(Math.sin(th)));
                Vec3 l = along.scale(size * 1.5), w = across.scale(size * .035), p = c.add(normal.scale(.1));
                e.vertex(p.subtract(l), 0xFFF4D2, 0, su0, sv0); e.vertex(p.subtract(w), 0xFFF4D2, alpha * .7, su0, sv0);
                e.vertex(p.add(l), 0xFFF4D2, 0, su0, sv0); e.vertex(p.add(w), 0xFFF4D2, alpha * .7, su0, sv0);
                e.quads++;
            }
        }
        // A spark running round the rim of the near ones (owner, 2026-11-27: polish the portals).
        if (c.distanceToSqr(e.eye) < 40 * 40) {
            double th = spin * 2.1;
            Vec3 at = c.add(a.scale(Math.cos(th) * size * 1.12)).add(b.scale(Math.sin(th) * size * 1.12)).add(normal.scale(.07));
            disc(e, at, x.scale(size * .14), y.scale(size * .14), alpha * .9);
        }
        // Opening: a glint as it catches the light - a long cross of light flashing out and gone, so the wall sparkles as it spreads.
        if (ripple > 0 && ripple < .35) {
            double g = 1 - ripple / .35;
            float su0 = su(608), sv0 = sv(32);
            for (int k = 0; k < 2 && e.room(); k++) {
                Vec3 along = k == 0 ? a : b, across = k == 0 ? b : a;
                Vec3 l = along.scale(size * (2 + 3 * (1 - g))), w = across.scale(size * .05), p = c.add(normal.scale(.12));
                e.vertex(p.subtract(l), 0xFFFFFF, 0, su0, sv0); e.vertex(p.subtract(w), 0xFFFFFF, alpha * g, su0, sv0);
                e.vertex(p.add(l), 0xFFFFFF, 0, su0, sv0); e.vertex(p.add(w), 0xFFFFFF, alpha * g, su0, sv0);
                e.quads++;
            }
        }
        // Opening: one great ring thrown out.
        if (ripple > 0 && ripple < 1) ringDisc(e, c.add(normal.scale(.08)), x.scale(size * (.5 + ripple * 1.4)), y.scale(size * (.5 + ripple * 1.4)), alpha * (1 - ripple), 0xFFFFFF);
    }
    static final int PORTAL_GOLD = 0xFFC458;
    private static void ringDisc(Emit e, Vec3 c, Vec3 x, Vec3 y, double alpha, int color) {
        if (!e.room() || alpha <= .003) return;
        float u0 = su(640), u1 = su(768), v0 = sv(128), v1 = sv(256);
        e.vertex(c.subtract(x).subtract(y), color, alpha, u0, v0); e.vertex(c.add(x).subtract(y), color, alpha, u1, v0);
        e.vertex(c.add(x).add(y), color, alpha, u1, v1); e.vertex(c.subtract(x).add(y), color, alpha, u0, v1);
        e.quads++;
    }
    private static void disc(Emit e, Vec3 c, Vec3 x, Vec3 y, double alpha) {
        if (!e.room()) return;
        float u0 = su(384), u1 = su(576), v0 = sv(0), v1 = sv(192);
        e.vertex(c.subtract(x).subtract(y), 0xFFFFFF, alpha, u0, v0); e.vertex(c.add(x).subtract(y), 0xFFFFFF, alpha, u1, v0);
        e.vertex(c.add(x).add(y), 0xFFFFFF, alpha, u1, v1); e.vertex(c.subtract(x).add(y), 0xFFFFFF, alpha, u0, v1);
        e.quads++;
    }

    /** Ticks after the command at which each sky sword starts to fall (sword i falls once the cumulative volley passes i). */
    private static final Map<Integer, int[]> FALL_STARTS = new HashMap<>();
    static synchronized int[] fallStarts(int count) {
        return FALL_STARTS.computeIfAbsent(count, n -> {
            int[] at = new int[n];
            int i = 0;
            for (int t = 0; t < ATTACK_TICKS && i < n; t++) for (int k = volley(t, n); k > 0 && i < n; k--) at[i++] = t;
            while (i < n) at[i++] = A6 - 1;
            return at;
        });
    }

    static int emitScene(VertexConsumer v, Matrix4f m, Frame f, Vec3 eye, int layer, Ground ground, List<Hit> hits, double now) {
        if (f == null || !Double.isFinite(f.age()) || f.age() < 0 || f.anchor() == null) return 0;
        Emit e = new Emit(v, m, eye, layer);
        e.premultiplied = layer == 1 || layer == 2;
        // The censor shot: nothing of the scene but the swords driven into the creature.
        if (layer == 2 && SwordRainCinematic.censorBeat(f)) {
            censorSwords(e, f);
            if (SwordRainCinematic.censor(f)) return e.quads;
        }
        double out = out(f);
        // After the end only 開天's blades and their cracks remain (they stand for CRUMBLE_FROM more ticks).
        if (out <= 0) { giant(e, f, ground); return e.quads; }
        // First, before the wall fills the budget: the swords at the lens are the ones that must never be dropped.
        lensSwords(e, f, ground);
        lensBlade(e, f);
        dial(e, f, out);
        pillar(e, f);
        rise(e, f);
        clouds(e, f, ground);
        sky(e, f, ground, out);
        if (hits != null) for (Hit h : hits) hit(e, f, h, now);
        summon(e, f, ground);
        giant(e, f, ground);
        finale(e, f, ground);
        impact(e, f, ground);
        debris(e, f, ground);
        sparkles(e, f);
        vanish(e, f);
        if (aim != null && f.attackAge() < 0) reticle(e, aim, f.age());
        air(e, f, ground);
        embers(e, f, ground);
        if (layer == 2) nearest = e.near;
        return e.quads;
    }
    /** The nearest sword in flight to the eye last frame (the cinematic shakes the lens for it). */
    static volatile double nearest = 1e9;

    /** The golden dial of script high over the field (reference 04): written round over B2..B3, turning slowly, gone with the end. */
    static void dial(Emit e, Frame f, double out) {
        if (!e.glow()) return;
        // It bursts out over the sky at the summon (owner: "the ring in the sky flung out huge"): small and bright, thrown out to its full size.
        double write = smooth((f.age() - BANG) / 3.0), a = write <= 0 ? 0 : out * (.55 + .45 * write);
        // It does not fade (owner, 2026-11-23): from A6 its pieces break away one by one, each falling apart into drifting gold motes.
        double brk = f.attackAge() < 0 ? 0 : Math.max(0, (f.attackAge() - A6) / (double) (F1 + 6 - A6));
        if (a <= 0 || brk >= 1.5) return;
        Vec3 c = f.anchor().add(0, DIAL_HEIGHT, 0);
        double R = f.radius() * .8 * (.06 + .94 * (1 - Math.pow(1 - clamp01((f.age() - BANG) / 14), 3))), spin = f.age() * .0025;
        double[][] rings = {{.95, 1.0, 0}, {.78, .9, 1}, {.5, .56, 2}, {.28, .31, 0}};
        GateAtlas.Region[] reg = {GateAtlas.RIM, GateAtlas.RUNES, GateAtlas.FILIGREE};
        int segs = 72;
        for (int k = 0; k < rings.length; k++) {
            double sweep = clamp01(write * 1.25 - k * .08) * segs, dir = k % 2 == 0 ? 1 : -1;
            for (int i = 0; i < sweep; i++) {
                double t0 = spin * dir + i * Math.PI * 2 / segs, t1 = spin * dir + Math.min(i + 1, sweep) * Math.PI * 2 / segs;
                Vec3 a0 = ring(c, R * rings[k][0], t0), a1 = ring(c, R * rings[k][0], t1), b1 = ring(c, R * rings[k][1], t1), b0 = ring(c, R * rings[k][1], t0);
                double u0 = (i % 4) / 4.0, gone = hash(i * 7 + k, 141) * .9;
                if (brk > gone) {
                    double m = (brk - gone) * 28;
                    if (m < 16) {
                        Vec3 mid = a0.add(b1).scale(.5), outward = mid.subtract(c).normalize();
                        for (int q = 0; q < 2; q++)
                            e.sprite(mid.add(outward.scale(m * (.8 + q * .5))).add(0, -m * .5 - q * 2, 0), R * .012, a * (1 - m / 16), q == 0 ? WHITE : GOLD, GateAtlas.GLOW);
                    }
                    continue;
                }
                // A pulse of light running round each ring, the inner ones the other way.
                double pulse = 1 + .6 * Math.pow(Math.max(0, Math.cos(t0 - dir * f.age() * .045 - k)), 10);
                e.tex(a0, a1, b1, b0, reg[(int) rings[k][2]], u0, u0 + .25, 0, 1, GOLD, Math.min(1, a * .9 * pulse));
                // Its glow (owner, 2026-11-24: the great circle should shine): a soft halo either side of the band, fading out, every other segment.
                if (i % 2 == 0) {
                    double t2 = spin * dir + Math.min(i + 2, sweep) * Math.PI * 2 / segs, r0 = R * rings[k][0], r1 = R * rings[k][1], h = R * (.035 + .02 * (k % 2));
                    Vec3 i0 = ring(c, r0, t0), i1 = ring(c, r0, t2), o0 = ring(c, r1, t0), o1 = ring(c, r1, t2);
                    double ha = .3 * a * pulse;
                    e.grad(ring(c, r0 - h, t0), ring(c, r0 - h, t2), i1, i0, CORE, 0, 0, ha, ha);
                    e.grad(o0, o1, ring(c, r1 + h, t2), ring(c, r1 + h, t0), CORE, ha, ha, 0, 0);
                }
            }
        }
        for (int i = 0; i < 12; i++) {
            double t = spin + i * Math.PI / 6, w = .004 * R;
            if (i / 12.0 > write) break;
            Vec3 d = new Vec3(Math.cos(t), 0, Math.sin(t)), s = new Vec3(-d.z, 0, d.x).scale(w);
            Vec3 p0 = c.add(d.scale(R * .31)), p1 = c.add(d.scale(R * .78));
            e.quad(p0.subtract(s), p0.add(s), p1.add(s), p1.subtract(s), GOLD, .55 * a * (1 - clamp01(brk * 2)));
        }
        double seal = R * .27 * smooth((f.age() - BANG - 4) / 8.0);
        if (seal > 0) e.tex(c.add(-seal, 0, -seal), c.add(seal, 0, -seal), c.add(seal, 0, seal), c.add(-seal, 0, seal), GateAtlas.SEAL, 0, 1, 0, 1, GOLD, .8 * a * (1 - clamp01(brk * 1.5)));
        e.sprite(c, R * .25, .25 * a * (1 - clamp01(brk)), GOLD, GateAtlas.GLOW);
        // A wide soft wash of light over the whole circle, breathing slowly.
        e.sprite(c, R * 1.15, (.12 + .04 * Math.sin(f.age() * .07)) * a * (1 - clamp01(brk)), CORE, GateAtlas.GLOW);
    }
    private static Vec3 ring(Vec3 c, double r, double t) { return c.add(Math.cos(t) * r, 0, Math.sin(t) * r); }

    /** B1..BANG: the caster rises out of a ring of dust kicked up from the ground, motes of light streaming up round them, a soft light under their feet. */
    static void rise(Emit e, Frame f) {
        if (!e.glow() || f.attackAge() >= 0) return;
        double a = f.age(), on = smooth(a / 6) * (1 - smooth((a - BANG - 10) / 25));
        if (on <= 0) return;
        Vec3 g = f.anchor(), c = caster(f);
        for (int i = 0; i < 24; i++) {
            double th = i * 2.399 + a * .02, r = 2 + Math.min(14, a * .35) * (.5 + .5 * hash(i, 51)), lift = .3 + hash(i, 52) * 2.5 * smooth(a / 30);
            e.sprite(g.add(Math.cos(th) * r, lift, Math.sin(th) * r), 2.5 + r * .25, .14 * on, DUST, GateAtlas.SMOKE);
        }
        for (int i = 0; i < 50; i++) {
            double ph = (a * .025 + hash(i, 53)) % 1, th = i * 2.4, r = .6 + 2.4 * hash(i, 54);
            e.sprite(g.add(Math.cos(th) * r, ph * (c.y - g.y + 4), Math.sin(th) * r), .12, on * Math.sin(Math.PI * ph), GOLD, GateAtlas.STAR);
        }
        e.sprite(c.add(0, -.4, 0), 3.5, .35 * on, CORE, GateAtlas.GLOW);
    }

    /** The summon: a white burst on the caster and a ring of gold thrown out over the ground as the whole formation appears at once. */
    static void summon(Emit e, Frame f, Ground ground) {
        double t = f.age() - BANG;
        if (!e.glow() || t < 0 || t > 30 || f.attackAge() >= 0) return;
        Vec3 c = caster(f).add(0, 1, 0);
        e.sprite(c, 10 + t * 2, Math.max(0, 1 - t / 8), WHITE, GateAtlas.GLOW);
        // The aura bursting off the caster as the arms fly open: rings of wind round them, level and upright.
        for (int i = 0; i < 3; i++) {
            double ti = t - i * 2, rr = 2 + 45 * (1 - Math.pow(1 - clamp01(ti / 14), 2)), aa = Math.max(0, 1 - ti / 14) * .7;
            if (ti < 0) continue;
            ring3(e, c, UP, rr, .25 + ti * .05, aa, CORE);  // level only (owner, 2026-11-27: the upright one read as a strange streak shooting up)
        }
        double r = 4 + 90 * (1 - Math.pow(1 - clamp01(t / 18), 2)), w = 2 + t * .2, a = Math.max(0, 1 - t / 24);
        Vec3 y = f.anchor().add(0, .1, 0);
        for (int i = 0; i < 64 && a > 0; i++) {
            double t0 = i * Math.PI * 2 / 64, t1 = (i + 1) * Math.PI * 2 / 64;
            if (ground == null) e.tex(ring(y, r - w, t0), ring(y, r - w, t1), ring(y, r + w, t1), ring(y, r + w, t0), GateAtlas.RIM, 0, 1, 0, 1, GOLD, a);
            else e.tex(onGround(ground, y, Math.cos(t0), Math.sin(t0), r - w), onGround(ground, y, Math.cos(t1), Math.sin(t1), r - w),
                    onGround(ground, y, Math.cos(t1), Math.sin(t1), r + w), onGround(ground, y, Math.cos(t0), Math.sin(t0), r + w), GateAtlas.RIM, 0, 1, 0, 1, GOLD, a);
        }
    }

    /** The shaft of light from the dial onto the rising caster (B2..A2). */
    static void pillar(Emit e, Frame f) {
        if (!e.glow()) return;
        double a = (f.phase() == 1 ? .4 : 1) * smooth((f.age() - BANG) / 4.0) * (f.attackAge() < 0 ? 1 : 1 - smooth(f.attackAge() / (double) A2)) * .5;
        if (a <= 0) return;
        // A soft cone of light rather than a flat band (owner, 2026-11-23): several crossed planes round the axis, each bright down its middle and
        // fading to its edges, brightest at the dial and thinning toward the caster, breathing a little; gold motes drift up inside it.
        Vec3 bot = caster(f).add(0, -1.5, 0), top = f.anchor().add(0, DIAL_HEIGHT, 0);
        double t = f.age() + Math.max(0, f.attackAge()), breath = .85 + .1 * Math.sin(t * .21) + .05 * Math.sin(t * .67);
        double rb = 2.2, rt = 11;
        for (int k = 0; k < 6; k++) {
            double th = k * Math.PI / 6 + t * .004;
            Vec3 d = new Vec3(Math.cos(th), 0, Math.sin(th));
            double face = Math.abs(d.dot(new Vec3(e.eye.x - bot.x, 0, e.eye.z - bot.z).normalize()));
            double pa = a * .32 * breath * (1 - .6 * face);  // planes seen edge-on add up to a hard line: they give less
            Vec3 b0 = d.scale(rb), t0 = d.scale(rt);
            e.grad(bot.subtract(b0), bot, top, top.subtract(t0), CORE, 0, pa * .35, pa, 0);
            e.grad(bot, bot.add(b0), top.add(t0), top, CORE, pa * .35, 0, 0, pa);
        }
        for (int i = 0; i < 70 && e.room(); i++) {
            double h = (hash(i, 231) + t * (.004 + .004 * hash(i, 232))) % 1, r = (rb + (rt - rb) * h) * .8 * Math.sqrt(hash(i, 233)), th = hash(i, 234) * Math.PI * 2 + t * .02;
            Vec3 q = bot.add(top.subtract(bot).scale(h)).add(Math.cos(th) * r, 0, Math.sin(th) * r);
            e.sprite(q, .12 + .1 * hash(i, 235), a * 1.6 * Math.sin(Math.PI * h) * (.6 + .4 * Math.sin(t * .3 + i)), i % 3 == 0 ? WHITE : GOLD, GateAtlas.GLOW);
        }
        e.sprite(bot.add(0, 1.5, 0), 4, a * .5, CORE, GateAtlas.GLOW);
    }

    private static double hash(int i, int salt) { double h = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453; return h - Math.floor(h); }

    /** Where the swords point before the command: the field ahead of the caster. */
    static Vec3 fieldAhead(Vec3 anchor, float yaw) {
        double y = Math.toRadians(yaw);
        return anchor.add(-Math.sin(y) * 70, 0, Math.cos(y) * 70);
    }
    /** The way every sword in the wall points: straight ahead and a little down, all parallel (owner: out of the portals they come straight, and they
     *  fly on along that line). */
    static Vec3 straight(float yaw) {
        double y = Math.toRadians(yaw);
        return new Vec3(-Math.sin(y) * .96, -.28, Math.cos(y) * .96).normalize();
    }

    /** Where shot {@code j} flies from portal {@code home}: a spot over the whole battlefield in front (owner, 2026-11-23: an army's worth of ground,
     *  not the patch ahead) — down the portal's own column, 1.3 times as far out to the side, anywhere from 30 to 220 blocks ahead; one shot in five
     *  goes at the target instead. At least a little down. Each sword waits straight in its portal and swings onto this line only as it is fired. */
    static Vec3 shotDir(Vec3 home, Vec3 target, int j, float yaw) {
        double y = Math.toRadians(yaw);
        Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y)), r = new Vec3(-fw.z, 0, fw.x);
        double across = home.subtract(target).dot(r);
        Vec3 spot = hash(j, 3) < .2 ? target.add(r.scale((hash(j, 1) - .5) * 60)).add(fw.scale((hash(j, 2) - .5) * 50))
                : home.add(r.scale(across * .3 + (hash(j, 1) - .5) * 50)).add(fw.scale(WALL_BACK + 30 + 190 * hash(j, 2)));
        spot = new Vec3(spot.x, target.y, spot.z);
        // Low portals do not fire flat past the caster (owner, 2026-11-23): nothing travels further out than about twice its height, so the low
        // rows plunge steeply into the ground ahead and only the high rows reach far; and every shot falls at least ~22 degrees.
        double h = Math.max(4, home.y - target.y);
        Vec3 out = spot.subtract(home);
        Vec3 flat = new Vec3(out.x, 0, out.z);
        double reach = Math.max(10, h * 2.1);
        if (flat.length() > reach) spot = new Vec3(home.x, spot.y, home.z).add(flat.normalize().scale(reach));
        Vec3 d = spot.subtract(home);
        if (d.lengthSqr() < 1e-6) return straight(yaw);
        d = d.normalize();
        return d.y > -.38 ? new Vec3(d.x * .925 / Math.max(1e-6, Math.hypot(d.x, d.z)), -.38, d.z * .925 / Math.max(1e-6, Math.hypot(d.x, d.z))).normalize() : d;
    }
    /** Ticks a sword takes to swing from its portal's line onto its own as it is fired. */
    static final double SWING = 3;

    /** The wall of swords: the portals open in a spread from the caster outward; each sword slides out of its portal after it, slowly, half its
     *  length, and trembles very slightly. In the attack every portal fires {@link SwordRainSequence#SHOTS} swords straight on along its own line (owner:
     *  they keep the portal's direction, they do not turn at the command), a new one sliding out after each; each sword is gone once it lands (the
     *  renderer plants it). */
    static void sky(Emit e, Frame f, Ground ground, double out) {
        if (!e.swords() && !e.glow() && !e.clouds() && !e.portals()) return;
        int n = f.skySwords();
        int[] starts = f.attackAge() >= 0 ? fallStarts(n * SHOTS) : null;
        Vec3 dir = straight(f.yaw()), target = f.finisher() != null ? f.finisher() : fieldAhead(f.anchor(), f.yaw());
        for (int i = 0; i < n && e.room(); i++)
            cell(e, f, ground, out, starts, dir, target, skySword(f.anchor(), f.yaw(), f.seed(), i, n, f.radius()), skySwordBorn(i, n), i, i, true);
        // The far portals round the wall (owner: no shot finds where it ends; fakes, but at a glance no different): drawn by the same code, each on
        // the timing of a real portal (it fires when that one fires), only fading at the rim, and its last sword does not join the rivers.
        double[][] halo = SwordRainSequence.halo(n);
        for (int i = 0; i < halo.length && e.room(); i++) {
            double[] c = halo[i];
            if (c[3] <= .003) continue;
            cell(e, f, ground, out * c[3], starts, dir, target, SwordRainSequence.wallPoint(f.anchor(), f.yaw(), c[0], c[1]), WAVE + c[2] * SPREAD,
                    n + i, (int) (hash(i, 131) * n), false);
        }
        censorSwords(e, f);
    }

    /** One portal of the wall at {@code home}, opening at {@code born}: its waiting sword, its shots (timed as portal {@code twin}'s), its last sword
     *  rising (if {@code rises}) and its closing. {@code i} varies its look. */
    private static void cell(Emit e, Frame f, Ground ground, double out, int[] starts, Vec3 dir, Vec3 target, Vec3 home, double born, int i, int twin,
                             boolean rises) {
        int n = f.skySwords();
        if (f.age() < born) return;
        {
            double since = f.age() - born, open = smooth(since / 6);
            // The sword now in the portal: the first until it is fired, then each reload sliding out after the shot before it.
            double held = HALF * smooth((since - EMERGE) / EMERGE_TICKS), close = 1;
            int fired = 0;
            Vec3 waiting = dir;
            for (int s = 0; starts != null && s < SHOTS; s++) {
                int j = shotOf(twin, s, n);
                int slot = i * SHOTS + s;
                double c = f.attackAge() - starts[j];
                // About to go: the sword in the portal swings round onto its own line.
                if (c < 0) {
                    if (e.swords() && c > -SWING) {
                        Vec3 fly = cachedShotDir(f, slot, j, home, target);
                        waiting = dir.scale(-c / SWING).add(fly.scale(1 + c / SWING)).normalize();
                    }
                    break;
                }
                fired++;
                if (e.glow() && c < 4 && home.distanceToSqr(e.eye) < 160 * 160)
                    e.sprite(home.add(dir.scale(1.5)), 2.2 + c * .8, .7 * (1 - c / 4) * out, c < 1 ? WHITE : CORE, GateAtlas.GLOW);  // the flash as it fires
                // The portal-only pass needs its firing schedule, never the sword's terrain intersection.
                if (e.swords() || e.glow() || e.clouds()) {
                    Vec3 fly = cachedShotDir(f, slot, j, home, target);
                    double land = landingOf(f, slot, home, fly, ground), path = (home.y - land) / -fly.y, T = fallTicks(path);
                    if (c < T) {
                        Vec3 p = home.add(fly.scale(c / T * path));
                        double dist = p.distanceTo(e.eye);
                        if (e.swords()) {
                            sword(e, p.subtract(fly.scale(SKY_SWORD / 2)), fly, SKY_SWORD, out, Math.min(c * 8, 30), i + s);
                            e.near = Math.min(e.near, dist);
                        } else if (e.glow()) {
                            streak(e, p.add(fly.scale(SKY_SWORD / 2)), fly, Math.min(c * 9, 38), out, dist);
                        } else if (e.clouds() && dist < 110) {
                            trailSmoke(e, home, fly, path, T, c, out, i + s);
                        }
                    } else if (c - T < 7 && e.glow() && (j & 1) == 0) {
                        strikeSparks(e, home.add(fly.scale(path)), fly, c - T, out, j);
                    }
                }
                held = HALF * smooth((c - 4) / (EMERGE_TICKS * .6));
            }
            // A6: the last sword leaves upward to join the others in the storm; then the portal closes.
            double rise = f.attackAge() - riseAt(twin);
            if (fired == SHOTS && rise >= 0) {
                held = 0;
                close = 1 - smooth(rise / 12);
                // Two swords to a portal (owner, 2026-11-29: thicker strands, many more swords; three cost too many frames), the second a beat behind.
                for (int cp = 0; cp < 2 && rises && e.swords(); cp++) {
                    double rc = rise - cp * 1.6;
                    if (rc < 0 || rc >= RISE_TICKS) continue;
                    int id = i * 3 + cp;
                    Vec3 p = risePath(f, home, id, rc / RISE_TICKS), q = risePath(f, home, id, Math.min(1, rc / RISE_TICKS + .02));
                    Vec3 d = q.subtract(p);
                    if (d.lengthSqr() > 1e-8) sword(e, p, d.normalize(), SKY_SWORD, out * (1 - smooth((rc - RISE_TICKS + 6) / 6)), Math.min(rc * 5, 14), id + 2);
                }
            }
            // Shutting: the portal draws in on itself and bursts into a few motes (owner, 2026-11-23: no plain fade), near the lens only.
            if (rise >= 0 && rise < 16 && fired == SHOTS && e.glow() && i % 3 == 0 && home.distanceToSqr(e.eye) < 90 * 90)  // one in three: the glow budget
                for (int q = 0; q < 3; q++) {
                    double m = rise - 4 - q, th = hash(i * 3 + q, 171) * Math.PI * 2;
                    if (m < 0 || m > 10) continue;
                    Vec3 spray = dir.scale(.5 + .2 * m).add(Math.cos(th) * m * .18, Math.sin(th) * m * .18 + m * .05, 0);
                    e.sprite(home.add(spray), .35, .5 * (1 - m / 10) * out, q == 0 ? WHITE : GOLD, GateAtlas.GLOW);
                }
            if (close <= 0 || behind(e, home, 6)) return;
            Vec3 shake = held > 0 ? new Vec3(Math.sin(f.age() * 1.3 + i * 1.7), Math.sin(f.age() * 1.7 + i), Math.cos(f.age() * 1.1 + i * .7)).scale(.012) : Vec3.ZERO;
            // The command runs through the wall as a wave from the caster outward (owner, 2026-11-23): each portal flares white-gold and swells
            // as it passes, then burns a little brighter than before.
            double act = f.attackAge() < 0 ? -1 : f.attackAge() - clamp01((born - WAVE) / SPREAD) * ACT_SPREAD;
            // ... and a second wave follows the same way a little later, settling them down softer (owner: less glare once they fire).
            double flare = act < 0 ? 0 : Math.exp(-act / 3.5), lit = act < 0 ? 1 : 1.25 - .5 * smooth((act - DIM_DELAY) / 12);
            // Before the rise (owner, 2026-11-24): the held wall flashes once more, a fast wave of light spreading over it, then the blades go up.
            double gather = f.attackAge() - HUSH_FLARE - clamp01((born - WAVE) / SPREAD) * ACT_SPREAD * .3;
            double spread = gather < 0 ? 0 : Math.exp(-gather / 2.5);
            flare = Math.max(flare, .85 * spread);
            if (e.portals()) portal(e, home, dir, 2.3 * (.8 + .4 * hash(i, 291)) * open * (.25 + .75 * close) * (1 + .3 * flare),  // owner's reference
                        Math.min(1, .55 * lit * (1 + 1.2 * flare)) * open * Math.sqrt(close) * out, since * .04 + i - (1 - close) * 3, since / 16);
            // The spreading flash only lights a small star at each portal: a wall of big glows added up is a white-out (QA, 2026-11-24).
            double big = flare - .85 * spread;
            if (e.glow() && big > .05) e.sprite(home, 3.5 * (1 + big), .55 * big * out, big > .6 ? WHITE : CORE, GateAtlas.GLOW);
            if (e.glow() && spread > .05) e.sprite(home, 1.6, .5 * spread * out, spread > .5 ? WHITE : GOLD, GateAtlas.GLOW);
            if (e.swords()) shown(e, home.add(shake), waiting, SKY_SWORD, out, 0, held, i + fired);
            else if (e.glow()) rays(e, home, dir, open * close * out, f.age() + i * 3);
        }
    }

    /** The camera's look direction this frame (set by the renderer; null in tests): what is wholly behind it is not drawn. */
    static volatile Vec3 view;
    static boolean behind(Emit e, Vec3 p, double radius) {
        Vec3 v = view;
        return v != null && p.subtract(e.eye).dot(v) < -radius;
    }
    /** The visible portal owns its trajectory, including halo portals that share a firing schedule. */
    private static final Map<Integer, SkyCache> SKY_CACHE = new HashMap<>();

    private static final class SkyCache {
        final long startedAt;
        final int skySwords;
        final Vec3[] direction;
        final double[] land;
        final double[] bladeY = {Double.NaN, Double.NaN, Double.NaN};

        SkyCache(Frame frame) {
            startedAt = frame.startedAt();
            skySwords = frame.skySwords();
            int slots = (skySwords + SwordRainSequence.halo(skySwords).length) * SHOTS;
            direction = new Vec3[slots];
            land = new double[slots];
            java.util.Arrays.fill(land, Double.NaN);
        }
    }

    private static SkyCache skyCache(Frame frame) {
        SkyCache cache = SKY_CACHE.get(frame.casterId());
        if (cache == null || cache.startedAt != frame.startedAt() || cache.skySwords != frame.skySwords()) {
            cache = new SkyCache(frame);
            SKY_CACHE.put(frame.casterId(), cache);
        }
        return cache;
    }

    static void forgetSkyCache(int casterId) { SKY_CACHE.remove(casterId); }
    static void clearSkyCache() { SKY_CACHE.clear(); }

    private static Vec3 cachedShotDir(Frame frame, int slot, int shot, Vec3 home, Vec3 target) {
        SkyCache cache = skyCache(frame);
        Vec3 direction = cache.direction[slot];
        if (direction == null) cache.direction[slot] = direction = shotDir(home, target, shot, frame.yaw());
        return direction;
    }

    static double landingOf(Frame frame, int slot, Vec3 home, Vec3 direction, Ground ground) {
        if (ground == null) return landing(home, direction, null, frame.anchor().y);
        SkyCache cache = skyCache(frame);
        if (slot < 0 || slot >= cache.land.length) return landing(home, direction, ground, frame.anchor().y);
        double land = cache.land[slot];
        if (Double.isNaN(land)) cache.land[slot] = land = landing(home, direction, ground, frame.anchor().y);
        return land;
    }

    /** The light a flying sword drags (glow pass, added): a hot tapering streak from its point back along its line, and a glint on the point up close. */
    static void streak(Emit e, Vec3 tip, Vec3 dir, double len, double alpha, double dist) {
        if (!e.room() || len <= 0) return;
        Vec3 w = dir.cross(tip.subtract(e.eye));
        if (w.lengthSqr() < 1e-10) return;
        w = w.normalize().scale(Math.max(.22, dist * .003));
        Vec3 back = tip.subtract(dir.scale(len));
        e.grad(tip.subtract(w), tip.add(w), back.add(w.scale(.15)), back.subtract(w.scale(.15)), CORE, .55 * alpha, .55 * alpha, 0, 0);
        if (dist < 40) e.sprite(tip, .9, .5 * alpha * (1 - dist / 40), WHITE, GateAtlas.GLOW);
    }
    /** Smoke a flying sword sheds (owner, 2026-11-23: like the trail of smoke Blue leaves): soft puffs left where it passed, each swelling, drifting
     *  up a little and thinning out, so its path stays in the air a moment after it. Clouds pass; only swords within 110 blocks and a few thousand
     *  puffs a frame. */
    static void trailSmoke(Emit e, Vec3 home, Vec3 fly, double path, double T, double c, double alpha, int seed) {
        for (int m = 1; m <= 5 && e.smoke < 3500 && e.room(); m++) {
            double cm = c - m * 1.5;
            if (cm < 0) break;
            double age = c - cm, k = age / 9;
            Vec3 p = home.add(fly.scale(cm / T * path)).add(0, age * .08, 0);
            int col = m < 2 ? 0xE8C98A : 0x9C8B6E;
            e.puff(p, .7 + age * .32, .3 * alpha * (1 - k) * (1 - k), col, seed * 1.3 + age * .05);
            e.smoke++;
        }
    }

    /** Tick (after the command) portal {@code i} lets its last sword go up: spread over RISE_SPREAD from A6. */
    static double riseAt(int i) { return A6 + HUSH + hash(i, 101) * RISE_SPREAD; }
    /** Where a rising sword is at share {@code u} of its flight: up out of its portal, curving in toward the target and up into the heart of the storm,
     *  the swords drawing together into broad rivers as they climb. */
    /** Where a rising sword is at share {@code u} of its flight (owner, 2026-11-23, after the ref of a sword storm): every sword leaves its portal
     *  for a great spiral round the spot where 開天 will land, joins it in the first fifth of its flight, then climbs it - turning two and a half
     *  times round while the spiral draws in toward the middle - up into the storm, so the whole wall goes up as one whirlwind of blades. */
    static Vec3 risePath(Frame f, Vec3 home, int i, double u) {
        // A double helix (owner, 2026-11-24): the wall's left half winds up one strand, the right half the other, round the one axis over where
        // 開天 lands, half a turn apart and turning the same way - two ribbons of blades coiled through each other, parallel all the way up.
        Vec3 axis = f.finisher();
        double yr = Math.toRadians(f.yaw());
        Vec3 r = new Vec3(Math.cos(yr), 0, Math.sin(yr));
        int side = home.subtract(axis).dot(r) < 0 ? -1 : 1;
        // On up through the storm and round 開天 hanging over it (owner, 2026-11-24: the coil should wind round the giant blade too).
        double y0 = home.y + 4, y1 = finisherFrom(axis, axis).y + GIANT_LENGTH * .45, lane = hash(i, 104);
        double v = u * u * (2 - u) * .92 + .08 * u;
        double th0 = Math.atan2(f.anchor().z - axis.z, f.anchor().x - axis.x) + side * Math.PI / 2 + (hash(i, 107) - .5) * .9;
        Vec3 onSpiral = vortex(axis, th0, v, lane, hash(i, 108), y0, y1, v);
        // One continuous move (owner, 2026-11-23: smoother): the spiral starts turning at once and speeds up as it climbs, and the sword eases from
        // its portal onto it over the first quarter - no stop where it joins.
        double k = smooth(u / .28);
        return home.scale(1 - k).add(onSpiral.scale(k));
    }
    /** A point on one strand of the helix round {@code axis}: {@code turn} sets how far round, {@code up} how far up it is (0..1); {@code lane}
     *  spreads the blades a little across the ribbon. The coil draws in as it climbs until it hugs the giant blade (half its width 12). */
    private static Vec3 vortex(Vec3 axis, double th0, double turn, double lane, double lift, double y0, double y1, double up) {
        // A fat tube, not a ribbon (owner, 2026-11-29: thicker, bigger): spread across the radius and up and down alike, drawn in round the blade.
        double r0 = 32 + 18 * lane, r = r0 + (17 + 9 * lane - r0) * up * up, th = th0 + turn * Math.PI * 7;
        return new Vec3(axis.x + Math.cos(th) * r, y0 + (y1 - y0) * up + (lift - .5) * 14, axis.z + Math.sin(th) * r);
    }

    /** The A2 shot's place: low on the ground in the field, between the caster and the target (owner: from below, looking up, close to the ground; kept
     *  above the land so a real world never buries it). */
    static Vec3 lensSpot(Frame f, Ground ground) {
        double y = Math.toRadians(f.yaw());
        Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y)), r = new Vec3(-fw.z, 0, fw.x);
        Vec3 p = (f.finisher() == null ? fieldAhead(f.anchor(), f.yaw()) : f.finisher()).add(fw.scale(35)).add(r.scale(5));
        double g = ground == null ? p.y : ground.y(p.x, p.z);
        double ref = f.finisher() == null ? f.anchor().y : Math.min(f.anchor().y, f.finisher().y);
        double floor = Double.isFinite(g) ? Math.max(g, ref - 6) : ref;
        return new Vec3(p.x, floor + 5, p.z);  // owner, 2026-11-27: higher off the ground
    }
    /** The A2 camera this tick: the spot, drifting slowly sideways (owner: no camera stands still). */
    static Vec3 lensCam(Frame f, Ground ground, double c) {
        double y = Math.toRadians(f.yaw()), u = Math.max(0, Math.min(1, (c - A2) / (double) (A3 - A2)));
        return lensSpot(f, ground).add(new Vec3(-Math.cos(y), 0, -Math.sin(y)).scale(-2.5 + 5 * u));
    }
    /** Tick (after the command) the last of the lens swords reaches the lens: the frame breaks there (see SwordRainCinematic). */
    /** Ticks the camera tumbles after the sword strikes the lens, before the cut. */
    static final int TUMBLE = 22;  // owner: slow enough to see what happened
    static final int LENS_HIT = A3 - TUMBLE;
    /** Swords striking the ground round the A2 camera, nearer and nearer, and the last one straight into it. */
    static void lensSwords(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (!e.swords() || c < A2 || c > A3 + 10) return;
        Vec3 spot = lensSpot(f, ground), lens = lensCam(f, ground, LENS_HIT), dir = straight(f.yaw());
        for (int k = 0; k < 9; k++) {
            boolean last = k == 8;
            double at = last ? LENS_HIT : A2 + 8 + k * 4.5, t = c - (at - 6);
            if (t < 0) continue;
            double r = last ? 0 : 7 - k * .6, th = k * 2.3;
            Vec3 hit = last ? lens : spot.add(Math.cos(th) * r, -5, Math.sin(th) * r);
            if (t < 6) {
                Vec3 p = hit.subtract(dir.scale((1 - t / 6) * 54));
                sword(e, p.subtract(dir.scale(SKY_SWORD * .9)), dir, SKY_SWORD * 1.2, 1, Math.min(t * 9, 18), k);
            } else if (!last) sword(e, hit.subtract(dir.scale(SKY_SWORD * .75)), dir, SKY_SWORD * 1.2, 1, 0, k);
            // Stuck in the lens it is drawn by lensBlade.
        }
    }
    /** The censor shot's swords (owner, 2026-11-24: "xing xing xing"): one after another, faster and faster, from every side, each streaking in and
     *  driven into the creature, where it stays - the creature bristling more with every one. Silhouettes only, so no light of their own. */
    static final int CENSOR_SWORDS = 48;
    /** Tick (after the command) censor sword {@code j} is driven in: closer and closer together. */
    static double censorHitAt(int j) { return A4 + 4 + 36 * Math.pow(j / (double) CENSOR_SWORDS, .8); }
    static double censorHash(int j, int salt) { return hash(j, salt); }
    static void censorSwords(Emit e, Frame f) {
        double c = f.attackAge();
        if (!e.swords() || f.finisher() == null || c < A4 || c >= A5) return;
        double[] s = SwordRainRenderer.subject(f);
        Vec3 mob = new Vec3(s[0], s[1], s[2]);
        double h = s[3], w = s[4];
        for (int j = 0; j < CENSOR_SWORDS && e.room(); j++) {
            double at = censorHitAt(j) - 2, t = c - at;
            if (t < 0) break;
            double az = hash(j, 401) * Math.PI * 2, el = Math.toRadians(-10 + 45 * hash(j, 402));
            Vec3 dir = new Vec3(-Math.cos(az) * Math.cos(el), -Math.sin(el), -Math.sin(az) * Math.cos(el));
            // Over the whole body (owner, 2026-11-27: a huge boss is struck in many places, not one).
            Vec3 hit = mob.add((hash(j, 403) - .5) * .9 * w, h * (.1 + .8 * hash(j, 404)), (hash(j, 405) - .5) * .9 * w);
            double k = Math.min(1, t / 2.0), len = SKY_SWORD * (.55 + .25 * hash(j, 406));
            Vec3 tip = hit.subtract(dir.scale(16 * (1 - k))).add(dir.scale(.7 * k));
            sword(e, tip.subtract(dir.scale(len)), dir, len, 1, k < 1 ? 10 : 0, j);
        }
    }
    /** The sword in the lens drawn as a small 開天 of its own (owner, 2026-11-27: the clear crystal could hardly be seen there): a solid gold blade
     *  with its cloud guard, red stones and tassel, point in the glass, in the body and skin passes. */
    static void lensBlade(Emit e, Frame f) {
        double s = f.attackAge() - LENS_HIT;
        if (s < 0 || f.attackAge() >= A3 || !(e.body() || e.swords()) || view == null) return;
        Vec3 fw = view, right = fw.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(fw).normalize();
        double roll = Math.toRadians(GodWandCinematicEngine.dutch), cr = Math.cos(roll), sr = Math.sin(roll);
        Vec3 r = right.scale(cr).subtract(up.scale(sr)), u = up.scale(cr).add(right.scale(sr));
        double q = Math.exp(-s / 4) * Math.sin(s * 2.6) * .06;
        Vec3 point = fw.scale(.6).add(e.eye);
        Vec3 d = fw.scale(-.5).add(r.scale(.66 + q)).add(u.scale(-.5 + q * .6)).normalize();
        giantModel(e, point, d, SKY_SWORD * 1.3, 1, 0, 0, f.age());
    }
    /** Light the portal gives off (owner: rays of light that set the sword off): a soft halo, a short beam out along the sword and a few faint rays
     *  round the rim that slowly breathe. */
    static void rays(Emit e, Vec3 c, Vec3 n, double alpha, double phase) {
        if (alpha <= 0 || !e.room()) return;
        // Faint each: seen along the wall at a grazing angle hundreds of them add up (round 5 blew the close shots out to white).
        e.sprite(c, 1.4, .08 * alpha, GOLD, GateAtlas.GLOW);
        // Light pouring off the treasury's ripple (owner, 2026-11-23): a wide soft halo round every portal.
        e.sprite(c, 4.2, .07 * alpha, CORE, GateAtlas.GLOW);
        // Detail by distance, the same for every portal, real or far: the beam to 150 blocks, the spokes to 35 (smaller than a pixel past that).
        double d2 = c.distanceToSqr(e.eye);
        if (d2 > 150 * 150) return;
        Vec3 end = c.add(n.scale(5));
        Vec3 w = n.cross(c.subtract(e.eye));
        if (w.lengthSqr() > 1e-8) {
            w = w.normalize().scale(.55);
            e.grad(c.subtract(w), c.add(w), end.add(w.scale(.3)), end.subtract(w.scale(.3)), CORE, .1 * alpha, .1 * alpha, 0, 0);
        }
        Vec3 a = n.cross(Math.abs(n.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), b = n.cross(a).normalize();
        double breathe = .6 + .4 * Math.sin(phase * .08);
        if (d2 > 35 * 35) return;
        for (int k = 0; k < 6; k++) {
            double t = k * Math.PI / 3 + phase * .01;
            Vec3 d = a.scale(Math.cos(t)).add(b.scale(Math.sin(t))), p0 = c.add(d.scale(.8)), p1 = c.add(d.scale(2.2 + .6 * breathe));
            Vec3 ww = d.cross(n).scale(.08);
            e.grad(p0.subtract(ww), p0.add(ww), p1, p1, CORE, .14 * alpha * breathe, .14 * alpha * breathe, 0, 0);
        }
    }
    /** Height of the ground where a sword from {@code home} along {@code rain} comes down. */
    static double landing(Vec3 home, Vec3 rain, Ground ground, double fallback) {
        if (ground == null || rain.y >= -1e-3) return fallback;  // tests and the flat preview: the cast's own ground
        // Marched down the line until it meets the land (owner, 2026-11-26: on real hills swords stopped in mid-air - the old guess took the height
        // of a column the line never reached). From 80 over the cast's ground (nothing stands higher) down to 160 under it, a block at a time.
        double s0 = Math.max(0, (home.y - fallback - 80) / -rain.y), s1 = (home.y - fallback + 160) / -rain.y, step = .9;
        double prev = s0;
        for (double s = s0; s <= s1; s += step) {
            double y = home.y + rain.y * s, g = ground.y(home.x + rain.x * s, home.z + rain.z * s);
            if (Double.isFinite(g) && y <= g) {
                // Narrowed to a tenth of a block between the last point above and this one.
                double lo = prev, hi = s;
                for (int i = 0; i < 4; i++) {
                    double m = (lo + hi) / 2, gm = ground.y(home.x + rain.x * m, home.z + rain.z * m);
                    if (Double.isFinite(gm) && home.y + rain.y * m <= gm) hi = m; else lo = m;
                }
                return home.y + rain.y * hi;
            }
            prev = s;
        }
        // No land met: past the loaded world (owner, 2026-11-26: swords hung in the air over land this viewer has not loaded). It flies on down
        // out of sight instead, and stands nowhere.
        return fallback - UNSEEN_DROP;
    }
    /** How far under the cast a sword that meets no loaded land flies before it is gone. */
    static final double UNSEEN_DROP = 120;

    /** The way a sword aimed at a creature travels: along the wall's line (owner, 2026-11-23: the swords keep their portal's direction), each turned a
     *  little off it by its own hash so a crowd of them reads as a volley, not one ruler-straight sheet. */
    static Vec3 hitDir(Vec3 at, long tick, float yaw) {
        double h1 = hash((int) (tick * 31 + Math.floor(at.x * 3)), 3), h2 = hash((int) (tick * 17 + Math.floor(at.z * 5)), 9);
        Vec3 d = straight(yaw);
        double turn = (h1 - .5) * .4, dip = (h2 - .5) * .25;
        double x = d.x * Math.cos(turn) - d.z * Math.sin(turn), z = d.x * Math.sin(turn) + d.z * Math.cos(turn);
        return new Vec3(x, d.y + dip, z).normalize();
    }
    static final double HIT_SPEED = 9;

    /** A sword the server aimed at a creature: it flies in along the wall's line onto the point, then a burst and sparks (the renderer then leaves it
     *  stuck in the creature). */
    static void hit(Emit e, Frame f, Hit h, double now) {
        Vec3 dir = hitDir(h.at(), h.tick(), f.yaw());
        double T = fallTicks(f.anchor().y + WALL_UP - h.at().y), c = now - h.tick();
        if (c < 0) return;
        int v = (int) (h.tick() + Math.floor(h.at().x));
        if (c < T) {
            Vec3 p = h.at().subtract(dir.scale((1 - c / T) * T * HIT_SPEED));
            sword(e, p.subtract(dir.scale(SKY_SWORD * .8)), dir, SKY_SWORD * .8, 1, Math.min(c * 9, 18), v);
        } else if (c < T + 6 && e.glow()) {
            double k = 1 - (c - T) / 6;
            e.sprite(h.at(), 1.6 + (1 - k) * 2.5, k, CORE, GateAtlas.GLOW);
            e.sprite(h.at(), .9, k, WHITE, GateAtlas.STAR);
            for (int i = 0; i < 6; i++) {
                double a = hash(v + i, 21) * Math.PI * 2, el = hash(v + i, 22), sp = (c - T) * (.5 + hash(v + i, 23));
                e.sprite(h.at().add(Math.cos(a) * sp, el * sp * .8, Math.sin(a) * sp), .18, k, GOLD, GateAtlas.STAR);
            }
        }
    }

    /** Swords left stuck in creatures (owner: creatures bristling with swords): each follows its creature, two thirds of its blade inside. */
    static int emitStuck(VertexConsumer v, Matrix4f m, Vec3 eye, List<SwordRainRenderer.Stuck> stuck, java.util.function.IntFunction<Vec3> where, double now) {
        Emit e = new Emit(v, m, eye, 2);
        e.premultiplied = true;
        for (var s : stuck) {
            Vec3 at = where.apply(s.entity());
            if (at == null) continue;
            Vec3 tip = at.add(s.offset());
            sword(e, tip.subtract(s.dir().scale(4 * .7)), s.dir(), 4, .9, 0, s.entity() + (int) s.tick());
        }
        return e.quads;
    }


    /** Axis of 開天's blades (pommel to tip): from high over the caster's side down onto the point. */
    static Vec3 giantAxis(Frame f) { return f.finisher().subtract(finisherFrom(f.anchor(), f.finisher())).normalize(); }
    /** Ground under blade {@code k} (0 the middle, 1 left, 2 right). */
    static Vec3 bladeGround(Frame f, int k, Ground ground) {
        Vec3 p = bladePoint(f.anchor(), f.finisher(), k);
        if (k == 0 || ground == null) return p;
        if (f.finisher() != null && k > 0 && k < 3) {
            SkyCache cache = skyCache(f);
            double cached = cache.bladeY[k];
            if (Double.isFinite(cached)) return new Vec3(p.x, cached, p.z);
            double gy = ground.y(p.x, p.z);
            if (Double.isFinite(gy)) {
                cache.bladeY[k] = gy;
                return new Vec3(p.x, gy, p.z);
            }
            return p;
        }
        double gy = ground.y(p.x, p.z);
        return Double.isFinite(gy) ? new Vec3(p.x, gy, p.z) : p;
    }
    /** Tip of blade {@code k}: hanging high while 開天 forms, falling onto its point by its own impact, then sunk a quarter of its length. */
    static Vec3 bladeTip(Frame f, int k, Ground ground) { return bladeTipAt(f, k, ground, f.attackAge()); }
    static Vec3 bladeTipAt(Frame f, int k, Ground ground, double c) {
        Vec3 target = bladeGround(f, k, ground), axis = giantAxis(f);
        double len = k == 0 ? GIANT_LENGTH : FLANK_LENGTH;
        if (c >= IMPACTS[k]) return target.add(axis.scale(len * .25 * smooth((c - IMPACTS[k]) / 3.0)));
        // Every blade waits above the storm, out of sight, until its own fall (owner: nothing seen through the cloud until it is torn).
        Vec3 from = k == 0 ? finisherFrom(f.anchor(), f.finisher()) : target.subtract(axis.scale(330));
        return lerp(from, target, bladeDrop(c, k));
    }
    static Vec3 giantTip(Frame f) { return bladeTip(f, 0, null); }

    /** 開天: the middle blade forms in the torn sky (F1..F2) and falls first; the two flanks appear beside it and land one after the other. */
    static void giant(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (c < F1 || f.finisher() == null) return;
        // They stand a while, then crumble from the pommel down into gold motes (owner, 2026-11-23), done just before the end.
        double gone = 1, crumble = Math.max(0, (c - FINISH_TO - CRUMBLE_FROM) / CRUMBLE_TICKS);  // not clamped: the motes fly on after the front is done
        // Facing the caster (owner, 2026-11-24): the axis is straight down, so the world's own axes must not set which way the flat of the blade turns.
        double yaw = Math.toRadians(f.yaw());
        giantFace = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 axis = giantAxis(f);
        for (int k = 0; k < 3; k++) {
            double a = (k == 0 ? smooth((c - F1) / (double) (F2 - F1)) : smooth((c - F2) / 15.0)) * gone;
            if (a <= 0) continue;
            Vec3 tip = bladeTip(f, k, ground);
            double w = GIANT_WIDTH * (k == 0 ? 1 : .7);
            // Its light is drawn over the storm (the light pass cannot be hidden by the cloud), so until a blade tears through, it has none: only its body,
            // which the cloud covers (owner: nothing seen through the cloud).
            boolean through = c >= tearAt(k) - 1 || k == 0 && openRing(f) > .35;
            // Lightning glimpses only the middle blade, where it really is (owner: the glimpse must match where it comes down); the flanks wait unseen.
            giantLight(e, tip, axis, k == 0 ? GIANT_LENGTH : FLANK_LENGTH, through ? a : k == 0 ? a * reveal(c) : 0, f.age(), k, crumble);
            giantModel(e, tip, axis, k == 0 ? GIANT_LENGTH : FLANK_LENGTH, through ? a : k == 0 ? a * reveal(c) : 0, k, crumble, f.age());
            double pre = clamp01((c - FINISH_TO - CRUMBLE_FROM + 40) / 40.0) * Math.max(0, 1 - crumble);
            if (pre > 0 && e.glow()) {
                double L = k == 0 ? GIANT_LENGTH : FLANK_LENGTH;
                for (int q = 0; q < 6; q++) e.sprite(tip.subtract(axis.scale(L * (.1 + .14 * q))), L * .09, pre * .3 * (.7 + .3 * Math.sin(f.age() * .5 + q)), CORE, GateAtlas.GLOW);
            }
            if (through) escort(e, tip, axis, k == 0 ? GIANT_LENGTH : FLANK_LENGTH, c, k);
            if (c >= IMPACTS[k] + 20) embers(e, f, ground, k, c - IMPACTS[k], a * Math.max(0, 1 - crumble));
            if (c >= IMPACTS[k] + 6) smoulder(e, f, ground, k, c - IMPACTS[k]);
            if (c >= IMPACTS[k]) { footLight(e, f, ground, k, c - IMPACTS[k], a * Math.max(0, 1 - crumble)); footDust(e, f, ground, k, c - IMPACTS[k], a); shockwave(e, f, ground, k, c - IMPACTS[k]); }
            double drop = bladeDrop(c, k);
            if (through && c < IMPACTS[k] && drop > .02) { shockRings(e, tip, axis, w, drop, c); afterimages(e, f, ground, k, c, a); }
        }
    }

    /** Where a blade of 開天 stands, its light on the land (art review, 2026-11-26: the blades looked pasted on - no light fell on the world): a warm
     *  pool on the ground round its foot, laid over the land as it lies, flaring as it goes in and settling to a slow breath, and a haze of light
     *  up the lowest part of the blade. */
    static void footLight(Emit e, Frame f, Ground ground, int k, double t, double alpha) {
        if (!e.glow() || alpha <= .01 || ground == null) return;
        Vec3 foot = bladeGround(f, k, ground);
        double R = (k == 0 ? 34 : 22) * (1 + .5 * Math.exp(-t / 6)), on = alpha * (.55 + .45 * Math.exp(-t / 10)) * (.9 + .1 * Math.sin(f.age() * .12 + k));
        int rays = 20, rings = 5;
        Vec3[][] g = new Vec3[rings + 1][rays];
        for (int i = 0; i <= rings; i++) for (int j = 0; j < rays; j++) {
            double r = R * i / rings, th = j * Math.PI * 2 / rays;
            double x = foot.x + Math.cos(th) * r, z = foot.z + Math.sin(th) * r, y = ground.y(x, z);
            g[i][j] = new Vec3(x, (Double.isFinite(y) ? y : foot.y) + .15, z);
        }
        for (int i = 0; i < rings && e.room(); i++) {
            double a0 = on * .34 * Math.pow(1 - i / (double) rings, 1.8), a1 = on * .34 * Math.pow(1 - (i + 1) / (double) rings, 1.8);
            for (int j = 0; j < rays; j++) {
                int jj = (j + 1) % rays;
                e.grad(g[i][j], g[i][jj], g[i + 1][jj], g[i + 1][j], k == 0 ? CORE : GIANT_GLOW[k], a0, a0, a1, a1);
            }
        }
        Vec3 axis = giantAxis(f);
        for (int q = 0; q < 4; q++) e.sprite(foot.subtract(axis.scale(6 + q * 14)), (k == 0 ? 30 : 20) - q * 3, on * .16, GIANT_GLOW[k], GateAtlas.GLOW);
        // The peak of the blow (owner, 2026-11-26: more light at its height): a great star of light where it goes in, dying in half a second.
        if (t < 12) {
            double fl = Math.pow(1 - t / 12, 1.5);
            e.sprite(foot.add(0, 4, 0), (k == 0 ? 70 : 45) * (1 + t / 8), alpha * fl, WHITE, GateAtlas.STAR);
            e.sprite(foot.add(0, 4, 0), (k == 0 ? 55 : 36), alpha * .8 * fl, CORE, GateAtlas.GLOW);
        }
    }
    /** Where a falling blade of 開天 was a moment ago (owner, 2026-11-27: weight and speed): three fading copies of its silhouette strung out
     *  behind it up its line, the nearest brightest - the smear of something too fast and too heavy for the eye (light pass). */
    static void afterimages(Emit e, Frame f, Ground ground, int k, double c, double alpha) {
        if (!e.glow()) return;
        Vec3 axis = giantAxis(f), now = bladeTipAt(f, k, ground, c);
        double len = k == 0 ? GIANT_LENGTH : FLANK_LENGTH, half = GIANT_WIDTH * (k == 0 ? 1 : .7) * .5;
        for (int g = 1; g <= 3 && e.room(); g++) {
            Vec3 tip = bladeTipAt(f, k, ground, c - g * 1.3);
            if (tip.distanceToSqr(now) < 4) continue;
            Vec3 top = tip.subtract(axis.scale(len * .8)), mid = tip.subtract(axis.scale(len * .4));
            Vec3 w = axis.cross(mid.subtract(e.eye));
            if (w.lengthSqr() < 1e-8) continue;
            w = w.normalize().scale(half);
            double a = alpha * .22 * (1 - g / 4.0);
            e.grad(tip, tip, top.add(w), top.subtract(w), GIANT_GLOW[k], a, a, a * .2, a * .2);
            e.grad(tip, tip.add(w.scale(.6)).subtract(axis.scale(len * .1)), mid.add(w), mid.subtract(w), WHITE, a * .5, a * .3, 0, 0);
        }
    }

    /** Where a sword of the rain goes in (owner, 2026-11-27: the rain should hit): a hot point of light on the ground and a handful of short
     *  sparks thrown back up off it, falling as they fade (light pass, near swords only). */
    static void strikeSparks(Emit e, Vec3 at, Vec3 fly, double t, double alpha, int seed) {
        double d2 = at.distanceToSqr(e.eye);
        if (d2 > 110 * 110 || !e.room()) return;
        double fade = alpha * Math.pow(1 - t / 7, 1.5);
        if (t < 3) e.sprite(at.add(0, .3, 0), 1.6 + t, fade * .8, CORE, GateAtlas.GLOW);
        Vec3 back = new Vec3(-fly.x, .2, -fly.z);
        for (int i = 0; i < 5 && e.room(); i++) {
            double th = (hash(seed, 251 + i) - .5) * 2.4, sp = .5 + .6 * hash(seed, 256 + i);
            Vec3 dir = new Vec3(back.x * Math.cos(th) - back.z * Math.sin(th), 0, back.x * Math.sin(th) + back.z * Math.cos(th)).normalize().scale(sp);
            Vec3 p = at.add(dir.scale(t * .9)).add(0, t * (.9 + .5 * hash(seed, 261 + i)) - .08 * t * t, 0);
            Vec3 v = dir.add(0, .9 - .16 * t, 0).normalize();
            Vec3 w = v.cross(p.subtract(e.eye));
            if (w.lengthSqr() < 1e-8) continue;
            w = w.normalize().scale(.05);
            Vec3 q = p.subtract(v.scale(.9));
            e.grad(p.subtract(w), p.add(w), q, q, i % 2 == 0 ? WHITE : CORE, fade, fade, 0, 0);
        }
    }

    /** The crater's rim burning on after the blow (owner, 2026-11-28: final polish): points of fire flickering round its edge on the land as it
     *  now lies, and a dull red glow in the pit where the magma is, dying away over twenty seconds. Light pass. */
    static void smoulder(Emit e, Frame f, Ground ground, int k, double t) {
        if (!e.glow() || ground == null || t > 420) return;
        Vec3 foot = bladeGround(f, k, ground);
        if (foot.distanceToSqr(e.eye) > 260 * 260) return;
        double R = k == 0 ? 38 : 26, life = Math.pow(1 - t / 420, 1.3) * smooth((t - 6) / 20);
        for (int i = 0; i < 40 && e.room(); i++) {
            double th = (i + hash(i, 291 + k)) * Math.PI * 2 / 40, r = R * (.82 + .3 * hash(i, 292 + k));
            Vec3 p = onGround(ground, foot, Math.cos(th), Math.sin(th), r).add(0, .4, 0);
            double fl = .55 + .45 * Math.sin(f.age() * (.3 + .25 * hash(i, 293)) + i * 1.7);
            e.sprite(p, 1.4 + 1.2 * hash(i, 294), life * .5 * fl, i % 4 == 0 ? 0xFFC060 : 0xFF5A1E, GateAtlas.GLOW);
        }
        for (int i = 0; i < 10 && e.room(); i++) {
            double th = hash(i, 295 + k) * Math.PI * 2, r = R * .3 * Math.sqrt(hash(i, 296 + k));
            Vec3 p = onGround(ground, foot, Math.cos(th), Math.sin(th), r).add(0, .6, 0);
            e.sprite(p, 5 + 3 * hash(i, 297), life * .22 * (.7 + .3 * Math.sin(f.age() * .15 + i)), 0xFF4A14, GateAtlas.GLOW);
        }
    }

    /** Embers going up round a standing blade (owner, 2026-11-27: the aftermath): small hot sparks rising from its foot, drifting on the air and
     *  winking out, a slow steady stream for as long as it stands (light pass). */
    static void embers(Emit e, Frame f, Ground ground, int k, double t, double alpha) {
        if (!e.glow() || alpha <= .02) return;
        Vec3 foot = bladeGround(f, k, ground);
        if (foot.distanceToSqr(e.eye) > 220 * 220) return;
        double R = k == 0 ? 14 : 9, life = 70;
        for (int i = 0; i < 46 && e.room(); i++) {
            double born = hash(i, 271 + k) * life, age = (t + born) % life, u = age / life;
            int gen = (int) ((t + born) / life);
            double th = hash(i * 7 + gen, 272) * Math.PI * 2, r = R * Math.sqrt(hash(i * 7 + gen, 273));
            double sway = Math.sin(age * .13 + i) * 1.6 * u;
            Vec3 p = foot.add(Math.cos(th) * r + sway, 1 + age * (.45 + .3 * hash(i, 274)), Math.sin(th) * r + Math.cos(age * .11 + i) * 1.2 * u);
            double a = alpha * Math.sin(Math.PI * u) * (.6 + .4 * Math.sin(age * .9 + i));
            e.sprite(p, .35 + .25 * hash(i, 275), a, i % 3 == 0 ? WHITE : i % 3 == 1 ? 0xFFB34A : 0xFF6A2A, GateAtlas.GLOW);
        }
    }

    /** A petal of light (owner, 2026-11-27: the blades come apart as petals on the wind, of the east): a small pointed oval, red going to gold,
     *  turning as it drifts. */
    static void petal(Emit e, Vec3 at, double size, double alpha, double spin, int seed) {
        if (alpha <= .01 || !e.room()) return;
        Vec3 look = at.subtract(e.eye);
        Vec3 r = look.cross(UP);
        if (r.lengthSqr() < 1e-8) return;
        r = r.normalize();
        Vec3 u = r.cross(look).normalize();
        Vec3 a = r.scale(Math.cos(spin)).add(u.scale(Math.sin(spin))).scale(size * 1.6), b = u.scale(Math.cos(spin)).subtract(r.scale(Math.sin(spin))).scale(size * .6 * Math.abs(Math.cos(spin * 1.7)) + size * .15);
        int col = seed % 3 == 0 ? 0xE0402E : seed % 3 == 1 ? 0xFF8A3A : 0xFFD27A;
        e.grad(at.subtract(a), at.add(b), at.add(a), at.subtract(b), col, alpha * .2, alpha, alpha * .2, alpha);
    }

    /** The blow's shockwave over the land (owner, 2026-11-27: more weight): a bright ring racing out from the blade's foot along the ground as it
     *  lies, fading as it widens, with a wall of dust rolling along its front. */
    static void shockwave(Emit e, Frame f, Ground ground, int k, double t) {
        if (t >= 26 || ground == null || !(e.glow() || e.clouds())) return;
        Vec3 foot = bladeGround(f, k, ground);
        double R = (k == 0 ? 120 : 75) * (1 - Math.exp(-t / 7)), w = 4 + t * .6, fade = Math.pow(1 - t / 26, 1.4);
        int rays = 56;
        if (e.glow()) {
            Vec3[] in = new Vec3[rays], mid = new Vec3[rays], out = new Vec3[rays];
            for (int j = 0; j < rays; j++) {
                double th = j * Math.PI * 2 / rays, cx = Math.cos(th), cz = Math.sin(th);
                in[j] = onGround(ground, foot, cx, cz, Math.max(0, R - w));
                mid[j] = onGround(ground, foot, cx, cz, R);
                out[j] = onGround(ground, foot, cx, cz, R + w * .35);
            }
            for (int j = 0; j < rays && e.room(); j++) {
                int jj = (j + 1) % rays;
                e.grad(in[j], in[jj], mid[jj], mid[j], CORE, 0, 0, .55 * fade, .55 * fade);
                e.grad(mid[j], mid[jj], out[jj], out[j], WHITE, .55 * fade, .55 * fade, 0, 0);
            }
        }
        if (e.clouds()) for (int j = 0; j < 36 && e.room(); j++) {
            double th = (j + hash(j, 241 + k)) * Math.PI * 2 / 36;
            Vec3 p = onGround(ground, foot, Math.cos(th), Math.sin(th), R - w * .3).add(0, 2 + 2 * hash(j, 242), 0);
            e.puff(p, 6 + t * .35, .5 * fade, mix(0x7A6A56, 0xC4AE88, hash(j, 243)), j * 2.1 + t * .02);
        }
    }
    private static Vec3 onGround(Ground ground, Vec3 c, double cx, double cz, double r) {
        double x = c.x + cx * r, z = c.z + cz * r, y = ground.y(x, z);
        return new Vec3(x, (Double.isFinite(y) ? y : c.y) + .3, z);
    }
    /** Dust thrown up round a blade's foot as it goes in (clouds pass): a ring of warm grey puffs rolling out and up and thinning over eight seconds. */
    static void footDust(Emit e, Frame f, Ground ground, int k, double t, double alpha) {
        if (!e.clouds() || t > 170 || alpha <= .01) return;
        Vec3 foot = bladeGround(f, k, ground);
        double R = k == 0 ? 30 : 20;
        for (int i = 0; i < 40 && e.room(); i++) {
            double th = hash(i, 231 + k) * Math.PI * 2, h = hash(i, 232 + k);
            double r = (4 + R * (1 - Math.exp(-t / 16))) * (.5 + .7 * h);
            double x = foot.x + Math.cos(th) * r, z = foot.z + Math.sin(th) * r, gy = ground == null ? foot.y : ground.y(x, z);
            double y = (Double.isFinite(gy) ? gy : foot.y) + 1.5 + t * (.04 + .1 * hash(i, 233)) + 6 * h * (1 - Math.exp(-t / 10));
            double life = Math.pow(1 - t / 170, 1.4);
            e.puff(new Vec3(x, y, z), 5 + t * .1 + 4 * h, .42 * alpha * life * Math.min(1, t / 3), mix(0x6E6050, 0xB09A78, h), i * 1.9 + t * .01);
        }
    }

    /** Sword {@code j} of the second rain: {from, to} and its start and flight ticks. Out of the torn storm over the field, near straight down, spread
     *  over the whole battlefield round the point (denser near it). */
    static double[] finaleSword(Frame f, int j, Ground ground) {
        Vec3 p = f.finisher();
        double th = hash(j, 221) * Math.PI * 2, r = 6 + 150 * Math.pow(hash(j, 222), .85);
        double x = p.x + Math.cos(th) * r, z = p.z + Math.sin(th) * r, gy = ground == null ? p.y : ground.y(x, z);
        if (!Double.isFinite(gy)) gy = p.y - UNSEEN_DROP;  // over land not loaded here: on down out of sight, standing nowhere (owner, 2026-11-26)
        double lean = 6 + 8 * hash(j, 223), la = hash(j, 224) * Math.PI * 2;
        // Landing in a wave out from the blades: the nearer, the sooner (owner, 2026-11-23: spreading out from the centre), a little ragged.
        double fy = p.y + CLOUD_BASE - 5, start = FINALE + FALL_LEAD + WAVE_TICKS * (r / 156) + 2 * hash(j, 225), T = FINALE_FALL;
        return new double[]{x + Math.cos(la) * lean, fy, z + Math.sin(la) * lean, x, gy, z, start, T};
    }
    /** The second rain: the swords come down out of the storm in a hail, each a streak of light and smoke. */
    static void finale(Emit e, Frame f, Ground ground) {
        if (f.finisher() == null) return;
        double c = f.attackAge();
        if (c < FINALE || c > FINALE + FALL_LEAD + FINALE_FALL + 2.5 * WAVE_TICKS + 2) return;  // the dust outlives the swords
        for (int j = 0; j < FINALE_SWORDS && e.room(); j++) {
            double[] s = finaleSword(f, j, ground);
            double u = (c - s[6]) / s[7];
            if (u < 0 || u >= 1) continue;
            Vec3 from = new Vec3(s[0], s[1], s[2]), to = new Vec3(s[3], s[4], s[5]), d = to.subtract(from).normalize();
            Vec3 tipAt = from.add(to.subtract(from).scale(u));
            double dist = tipAt.distanceTo(e.eye);
            if (e.swords()) { sword(e, tipAt.subtract(d.scale(FINALE_SWORD)), d, FINALE_SWORD, 1, 30, j); e.near = Math.min(e.near, dist); }
            else if (e.glow()) streak(e, tipAt, d, 46, 1.4, dist);
            else if (e.clouds() && j % 3 == 0 && dist < 140) trailSmoke(e, from, d, to.distanceTo(from), s[7], c - s[6], 1, j);
        }
        // Where they strike: a white flash and a ring of light on the ground, dust kicked up (one in three of them, for the budget), and the storm
        // overhead flickering with light the whole time.
        for (int j = 0; j < FINALE_SWORDS && e.room(); j += 3) {
            double[] s = finaleSword(f, j, ground);
            double t = c - s[6] - s[7];
            if (t < 0 || t > 14) continue;
            Vec3 g = new Vec3(s[3], s[4] + .2, s[5]);
            if (e.glow()) {
                if (t < 4) e.sprite(g.add(0, .6, 0), 3.5 + t, (1 - t / 4) * .9, WHITE, GateAtlas.GLOW);
                double rr = .8 + t * .45, a = (1 - t / 14) * .7;
                for (int q = 0; q < 20; q++) {
                    double t0 = q * Math.PI / 10, t1 = (q + 1) * Math.PI / 10;
                    e.quad(ring(g, rr - .12, t0), ring(g, rr - .12, t1), ring(g, rr + .12, t1), ring(g, rr + .12, t0), GOLD, a);
                }
            } else if (e.clouds() && j % 2 == 0) e.puff(g.add(0, .8 + t * .1, 0), 1.6 + t * .25, .5 * (1 - t / 14), 0xB39B72, j + t * .03);
        }
        // A wall of dust rolling out with the wave (owner, 2026-11-23: more smoke): big puffs riding its front, a thinner haze left behind it.
        if (e.clouds()) {
            double w = (c - FINALE - FALL_LEAD - FINALE_FALL) / WAVE_TICKS;
            if (w > 0 && w < 2.5) {
                double front = 156 * Math.min(1, w) + 20 * Math.max(0, w - 1), fade = 1 - clamp01((w - 1.4) / 1.1);
                for (int i = 0; i < 90 && e.room(); i++) {
                    double th = i * 2.399 + hash(i, 241), rr = front * (.86 + .18 * hash(i, 242)) + 4;
                    double gx = f.finisher().x + Math.cos(th) * rr, gz = f.finisher().z + Math.sin(th) * rr, gy = ground == null ? f.finisher().y : ground.y(gx, gz);
                    if (!Double.isFinite(gy)) gy = f.finisher().y;
                    e.puff(new Vec3(gx, gy + 3 + 4 * hash(i, 243), gz), 9 + front * .05 + 4 * hash(i, 244), .62 * fade, 0xA8916A, i * 1.3 + c * .01);
                }
                for (int i = 0; i < 50 && e.room(); i++) {
                    double th = i * 2.399 + hash(i, 245), rr = front * Math.sqrt(hash(i, 246));
                    double gx = f.finisher().x + Math.cos(th) * rr, gz = f.finisher().z + Math.sin(th) * rr, gy = ground == null ? f.finisher().y : ground.y(gx, gz);
                    if (!Double.isFinite(gy)) gy = f.finisher().y;
                    e.puff(new Vec3(gx, gy + 5 + 6 * hash(i, 247), gz), 14 + 8 * hash(i, 248), .3 * fade, 0x8E7A58, i * 2.1 + c * .006);
                }
            }
        }
        if (e.glow()) {
            double on = clamp01((c - FINALE) / 4.0) * (1 - clamp01((c - FINALE - FALL_LEAD - WAVE_TICKS - FINALE_FALL) / 8.0));
            Vec3 hole = f.finisher().add(0, CLOUD_BASE, 0);
            e.sprite(hole, 90, .5 * on * (.7 + .3 * Math.sin(c * 1.7)), CORE, GateAtlas.GLOW);
        }
    }
    /** Length of a second-rain sword: larger than the wall's, so the hail reads from far off. */
    static final double FINALE_SWORD = SKY_SWORD * 1.7;

    /** Lightning showing the falling blade through the storm (owner: a flash, and its shape is glimpsed): strong flashes at set ticks, each a few
     *  ticks long, the blade faintly seen while it lasts. */
    static final int[] REVEALS = {F2 + 6, F2 + 17, F2 + 26, F2 + 31};
    static double reveal(double c) {
        double v = 0;
        for (int r : REVEALS) { double t = c - r; if (t >= 0 && t < 4) v = Math.max(v, .85 * (1 - t / 4)); }
        return v;
    }
    /** Small swords flying down with a giant blade (owner: the big sword has small ones with it): a swarm spiralling round it along its length,
     *  leaning in toward its point, their trails streaming back. */
    static void escort(Emit e, Vec3 tip, Vec3 axis, double len, double c, int k) {
        if (!e.swords() || c >= IMPACTS[k] + 2) return;
        Vec3 a = axis.cross(UP).lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : axis.cross(UP).normalize(), b = axis.cross(a).normalize();
        int n = k == 0 ? 80 : 40;
        for (int i = 0; i < n && e.room(); i++) {
            double along = len * (.05 + .9 * hash(i, 121 + k)), r = len * (.09 + .1 * hash(i, 122 + k)) * (1 - .5 * along / len), th = hash(i, 123 + k) * Math.PI * 2 + c * (.18 + .1 * hash(i, 124));
            Vec3 p = tip.subtract(axis.scale(along)).add(a.scale(Math.cos(th) * r)).add(b.scale(Math.sin(th) * r));
            Vec3 d = axis.add(a.scale(-Math.sin(th) * .35)).add(b.scale(Math.cos(th) * .35)).normalize();
            sword(e, p, d, SKY_SWORD * 1.6, .9, 14, i + k);
        }
    }

    /** Rings of torn air peeled off a blade as it falls, more of them and brighter the faster it goes. */
    static void shockRings(Emit e, Vec3 tip, Vec3 axis, double w, double drop, double c) {
        if (!e.glow()) return;
        // The air it pushes through streams back up past it (owner: the wind fighting it).
        Vec3 ax = axis.cross(UP).lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : axis.cross(UP).normalize(), bx = axis.cross(ax).normalize();
        for (int i = 0; i < 24; i++) {
            double th = i * 2.399, r = w * (1.2 + 1.5 * hash(i, 95)), ph = (c * .5 + hash(i, 96) * 40) % 40;
            Vec3 p0 = tip.subtract(axis.scale(ph * (1 + 2 * drop))).add(ax.scale(Math.cos(th) * r)).add(bx.scale(Math.sin(th) * r)), p1 = p0.subtract(axis.scale(10 + 30 * drop));
            Vec3 n = p1.subtract(p0).cross(p0.subtract(e.eye));
            if (n.lengthSqr() > 1e-8) { n = n.normalize().scale(.12 * w / 9); e.grad(p0.subtract(n), p0.add(n), p1.add(n), p1.subtract(n), WHITE, .35 * drop, .35 * drop, 0, 0); }
        }
        for (int i = 0; i < 4; i++) {
            double back = (i * 9 + (c * 3) % 9) * (.5 + drop), a = drop * (1 - i / 4.0) * .6;
            ring3(e, tip.subtract(axis.scale(back)), axis, w * (1.4 + i * .5), w * .2, a, CORE);
        }
    }
    /** A thin ring of light round {@code c}, square to {@code n}. */
    static void ring3(Emit e, Vec3 c, Vec3 n, double r, double w, double alpha, int color) {
        if (alpha <= 0) return;
        Vec3 a = n.cross(Math.abs(n.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), b = n.cross(a).normalize();
        int segs = 40;
        for (int i = 0; i < segs; i++) {
            double t0 = i * Math.PI * 2 / segs, t1 = (i + 1) * Math.PI * 2 / segs;
            Vec3 d0 = a.scale(Math.cos(t0)).add(b.scale(Math.sin(t0))), d1 = a.scale(Math.cos(t1)).add(b.scale(Math.sin(t1)));
            e.tex(c.add(d0.scale(r - w)), c.add(d1.scale(r - w)), c.add(d1.scale(r + w)), c.add(d0.scale(r + w)), GateAtlas.RIM, 0, 1, 0, 1, color, alpha);
        }
    }

    /** How far the storm has opened into a ring over the target (0..1): the pressure of the middle blade coming down drives it open from when its point
     *  is 90 blocks over the cloud, swirling (refs 24, 25), until it is through. */
    static double openRing(Frame f) {
        if (f.attackAge() < F2 || f.finisher() == null) return 0;
        double h = giantTip(f).y - f.finisher().y;
        return smooth((CLOUD_TOP + 90 - h) / 90);
    }

    /** When blade {@code k} goes through the storm (attack ticks): a few ticks before it lands, the cloud being far above. */
    static double tearAt(int k) { return IMPACTS[k] - (k == 0 ? 9 : 5); }

    /** The storm (A6 on, owner: the sky clouds over): a wide churning dark cloud between CLOUD_BASE and CLOUD_TOP, flickering with lightning. Each giant
     *  blade tears it open as it passes: the cloud thrown back round the hole, light pouring down through it in shafts. After each blow a dome of dust
     *  rolls out over the land and hangs there (owner: "mù mịt"). */
    static void clouds(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (c < A6 - 10 || f.finisher() == null) return;
        double on = smooth((c - A6 + 10) / 30) * (1 - smooth((c - FINISH_TO) / (END_TICKS - 5.0)));
        if (on <= 0) return;
        Vec3 p = f.finisher();
        if (e.clouds()) {
            // A thick deck (owner, 2026-11-23: the sky must close completely, nothing seen through it, until the first blade tears it): many puffs
            // stacked in three bands, near opaque. The first blade blows it wide open and the whole deck is driven outward.
            double ring = openRing(f), open = c < IMPACT ? 0 : 1 - Math.exp(-(c - IMPACT) / 12);
            for (int i = 0; i < 260; i++) {
                double th = i * 2.399 + c * .003 * (i % 2 == 0 ? 1 : -1), r = 170 * Math.sqrt(hash(i, 61)), y = CLOUD_BASE + (CLOUD_TOP - CLOUD_BASE) * hash(i, 62);
                // Ahead of the middle blade the cloud is driven out into a ring round its line and swirled round it; after the blow the whole deck rolls away.
                double hole = 70 * ring;
                if (r < hole) { r = hole + (r / Math.max(1, hole)) * 25; th += ring * 1.2 * (1 - r / 200); }
                r += open * (150 - .4 * r) * (.6 + .4 * hash(i, 65));
                Vec3 q = p.add(Math.cos(th) * r, y + open * 25 * hash(i, 66) - ring * 10 * Math.max(0, 1 - Math.abs(r - hole) / 40), Math.sin(th) * r);
                for (int k = 1; k < IMPACTS.length; k++) {
                    double through = c - tearAt(k);
                    if (through < 0) continue;
                    Vec3 b = bladePoint(f.anchor(), p, k);
                    Vec3 off = new Vec3(q.x - b.x, 0, q.z - b.z);
                    double d = off.length(), gap = 30 * (1 - Math.exp(-through / 5));
                    if (d < gap && d > 1e-6) q = q.add(off.scale((gap - d) / d));
                }
                // Lit from inside (owner, 2026-11-23, after an MV's sky): near the hole and the blades the cloud glows amber-gold, away from them it
                // falls to a deep violet-grey like a nebula; lightning lifts it all for a moment.
                double shade = .5 + .5 * hash(i, 63);
                double near = 1 - smooth(Math.hypot(q.x - p.x, q.z - p.z) / 140);
                double lit = clamp01(near * (clamp01((c - tearAt(0) + 6) / 10) + .35 * ring) + .5 * reveal(c));
                int rr = (int) ((58 + (205 - 58) * lit) * shade), gg = (int) ((48 + (150 - 48) * lit) * shade), bb = (int) ((78 + (70 - 78) * lit) * shade);
                int col = rr << 16 | gg << 8 | bb;
                e.puff(q, 30 + 22 * hash(i, 64), .97 * on * (1 - .35 * open), col, i * 1.7 + c * .004);
            }
            for (int k = 0; k < IMPACTS.length; k++) {
                double t = c - IMPACTS[k];
                if (t < 0) continue;
                double s = k == 0 ? 1.7 : 1, dome = 1 - Math.exp(-t / 20), fade = 1 - smooth((t - 70) / 60);
                Vec3 g = bladeGround(f, k, ground);
                for (int i = 0; i < 50 && fade > 0; i++) {
                    double th = i * 2.399 + hash(i, 81 + k), rr = (8 + 80 * dome) * (.35 + .65 * hash(i, 82 + k)) * s, lift = (2 + 32 * dome * hash(i, 83 + k)) * s;
                    int col = (int) (100 + 30 * hash(i, 84)) << 16 | (int) (92 + 26 * hash(i, 84)) << 8 | (int) (80 + 20 * hash(i, 84));
                    e.puff(g.add(Math.cos(th) * rr, lift, Math.sin(th) * rr), (10 + 26 * dome) * s, .6 * fade * on, col, i * 2.3 + t * .01);
                }
            }
        }
        if (e.glow()) {
            for (int n = 0; n < 3; n++) {
                int tick = (int) Math.floor(c) - n;
                if (hash(tick, 70 + n) < .72) continue;
                double fade = 1 - (c - tick) / 3;
                if (fade <= 0) continue;
                double th = hash(tick, 71) * Math.PI * 2, r = 110 * Math.sqrt(hash(tick, 72)), az = hash(tick, 73) * Math.PI * 2, len = 60 + 70 * hash(tick, 74);
                // Lightning crawling along the underside of the deck (owner, 2026-11-23: the old bolts looked odd): a forked, jagged channel, lit from
                // inside the cloud by a wide soft flash; it flickers as it fades.
                Vec3 at = p.add(Math.cos(th) * r, CLOUD_BASE + 4, Math.sin(th) * r);
                Vec3 to = at.add(Math.cos(az) * len, -6 - 10 * hash(tick, 75), Math.sin(az) * len);
                double flick = fade * (.55 + .45 * hash((int) Math.floor(c * 3), 76 + n)) * on;
                e.sprite(at.add(to).scale(.5), 70, .45 * flick, 0xE8E4FF, GateAtlas.GLOW);
                bolt(e, at, to, tick * 13 + n, .45, flick, 2);
            }
            // The lightning that glimpses the falling blade strikes right beside it, lighting the cloud round it.
            double rv = reveal(c);
            if (rv > 0) {
                Vec3 tip = bladeTip(f, 0, ground), axis = giantAxis(f);
                double y = Math.max(p.y + CLOUD_BASE, Math.min(p.y + CLOUD_TOP, tip.y));
                Vec3 at = tip.subtract(axis.scale((tip.y - y) / Math.max(.2, -axis.y)));
                e.sprite(at, 90, rv * on, 0xFFF0D0, GateAtlas.GLOW);
                int seed = (int) Math.floor(c);
                // A bolt tearing down out of the cloud right beside the blade.
                bolt(e, at.add(30, 12, 6), at.add(14, -50, -10), seed * 31 + 7, .6, rv * on, 2);
            }
            double ring = openRing(f);
            if (ring > 0 && c < IMPACT + 10) {
                e.sprite(p.add(0, CLOUD_TOP + 10, 0), 30 + 50 * ring, .75 * ring * on, CORE, GateAtlas.GLOW);
                e.sprite(p.add(0, CLOUD_BASE, 0), 20 + 40 * ring, .35 * ring * on, WHITE, GateAtlas.GLOW);
            }
            for (int k = 0; k < IMPACTS.length; k++) {
                double through = c - tearAt(k);
                if (through < 0 || through > 90) continue;
                Vec3 b = bladePoint(f.anchor(), p, k);
                double s = k == 0 ? 1 : .6, flash = Math.max(0, 1 - through / 12), shafts = (1 - smooth((through - 20) / 70)) * on
                        // The side blades' shafts only once the blade is in (owner, 2026-11-24: a column of light striking first, then the sword, looked wrong).
                        * (k == 0 ? 1 : smooth((c - IMPACTS[k]) / 8.0));
                e.sprite(b.add(0, CLOUD_BASE + 10, 0), 80 * s * (1 + through / 8), flash * on, CORE, GateAtlas.GLOW);
                // Light pouring down through the torn hole onto the land.
                Vec3 across = UP.cross(b.subtract(e.eye));
                if (across.lengthSqr() < 1e-6) continue;
                across = across.normalize();
                // Soft beams, not flat cards (owner, 2026-11-24: they looked like pasted pictures): each fades to nothing at both sides and toward the
                // ground, breathes on its own, and a thin bright core runs inside the wider haze.
                for (int j = 0; j < 9; j++) {
                    double th = j * 2.1 + k, rr = 30 * s * hash(j, 91 + k), breath = .65 + .35 * Math.sin(f.age() * (.08 + .05 * hash(j, 93 + k)) + j * 1.7);
                    Vec3 top = b.add(Math.cos(th) * rr, CLOUD_BASE, Math.sin(th) * rr), bot = b.add(Math.cos(th) * rr * 1.3, 0, Math.sin(th) * rr * 1.3);
                    double wide = (3 + 6 * hash(j, 92 + k)) * s;
                    softBeam(e, top, bot, across, wide, .16 * shafts * breath, CORE);
                    softBeam(e, top, bot, across, wide * .25, .2 * shafts * breath, WHITE);
                }
            }
        }
    }

    private static final Vec3 LIGHT = new Vec3(-.4, .8, -.45).normalize();
    /** A colour lit by a fixed key light from above, never darker than {@code min} of itself. */
    static int lit(int color, Vec3 normal, double min) {
        double k = min + (1 - min) * Math.max(0, normal.dot(LIGHT));
        return ((int) (((color >> 16) & 255) * k) << 16) | ((int) (((color >> 8) & 255) * k) << 8) | (int) ((color & 255) * k);
    }
    /** A solid box: centre and three half axes, each face lit by its own normal. */
    static void box(Emit e, Vec3 c, Vec3 x, Vec3 y, Vec3 z, int color, double alpha) {
        Vec3[] ax = {x, y, z};
        for (int i = 0; i < 3; i++) for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 n = ax[i].scale(sign), u = ax[(i + 1) % 3], v = ax[(i + 2) % 3], o = c.add(n);
            if (n.lengthSqr() < 1e-12) continue;
            e.quad(o.subtract(u).subtract(v), o.add(u).subtract(v), o.add(u).add(v), o.subtract(u).add(v), lit(color, n.normalize(), .35), alpha);
        }
    }
    /** A beam of light from {@code top} down to {@code bot}, {@code half} wide (wider below), fading out to both sides and toward its foot. */
    static void softBeam(Emit e, Vec3 top, Vec3 bot, Vec3 across, double half, double alpha, int color) {
        if (alpha <= .003) return;
        double[] x = {-1, -.35, .35, 1}, a = {0, 1, 1, 0};
        for (int i = 0; i < 3; i++) {
            Vec3 t0 = top.add(across.scale(half * x[i])), t1 = top.add(across.scale(half * x[i + 1]));
            Vec3 b0 = bot.add(across.scale(half * 1.6 * x[i])), b1 = bot.add(across.scale(half * 1.6 * x[i + 1]));
            e.grad(t0, t1, b1, b0, color, alpha * a[i], alpha * a[i + 1], alpha * .12 * a[i + 1], alpha * .12 * a[i]);
        }
    }
    /** The colours the three giant blades shine with (their own hues in the atlas). */
    static final int[] GIANT_GLOW = {CORE, 0xC8FFEE, 0xFF9A6A};

    /** One of 開天's huge swords of light (owner, 2026-11-23: the steel model looked ugly; swords of light like the rain's), tip at {@code tip}: its own
     *  design from the atlas (192x768 at 192*k, 256), turned about its axis to face the lens, with a second, wider and fainter copy behind it as its
     *  glow, a slow breath through it, and the point's glint. Before it has torn through the storm it shows nothing (alpha 0). */
    static void giantLight(Emit e, Vec3 tip, Vec3 axis, double len, double alpha, double age, int k) { giantLight(e, tip, axis, len, alpha, age, k, 0); }
    static void giantLight(Emit e, Vec3 tip, Vec3 axis, double len, double alpha, double age, int k, double crumble) {
        if (alpha <= 0) return;
        // Crumbling: the motes shed where the front passes, then only what is left below the front.
        // Going (owner, 2026-11-23: invest in it): a white-hot line burns down the blade from the pommel; ahead of it the blade glows hotter and
        // hotter; behind it the blade comes apart - motes of gold spiralling up round where it was, and shards of crystal spinning away.
        if (crumble > 0) {
            Vec3 a = giantSide(axis), b2 = axis.cross(a).normalize();
            Vec3 top = tip.subtract(axis.scale(len)), front = top.add(axis.scale(len * Math.min(1, crumble * 1.25)));
            double wid = len / 8;
            // The burning line runs the whole way and goes out as it reaches the point (owner, 2026-11-24: it stopped there and hung, then vanished).
            double lineOut = 1 - smooth((crumble * 1.25 - .92) / .08);
            if (e.glow() && lineOut > 0) {
                for (int q = -4; q <= 4; q++) e.sprite(front.add(a.scale(wid * q / 4.5)), len * .018, lineOut * alpha * (.8 + .2 * Math.sin(age * .9 + q)), q % 2 == 0 ? WHITE : GIANT_GLOW[k], GateAtlas.GLOW);
                for (int q = 1; q <= 3; q++) e.sprite(front.add(axis.scale(len * .05 * q)), len * .05, lineOut * alpha * .35 / q, CORE, GateAtlas.GLOW);
            }
            for (int j = 0; j < 320 && e.room(); j++) {
                // Each mote leaves when the front passes it and keeps flying until it is out (crumble is not clamped, so none stops in the air).
                double bb = (j + hash(j, 181 + k)) / 320, m = (crumble * 1.25 - bb) * CRUMBLE_TICKS / 1.25;
                if (m < 0 || m > 40) continue;
                double ang = hash(j, 186) * Math.PI * 2 + m * (.06 + .05 * hash(j, 187)), rad = wid * (.3 + .7 * hash(j, 182 + k)) + m * (.25 + .5 * hash(j, 183));
                Vec3 p = top.add(axis.scale(len * bb)).add(a.scale(Math.cos(ang) * rad)).add(b2.scale(Math.sin(ang) * rad)).add(0, m * (.35 + .4 * hash(j, 184)), 0);
                double fade = alpha * (1 - m / 40);
                if (j % 5 == 0) {
                    if (e.swords()) {
                        Vec3 spinDir = new Vec3(Math.cos(m * .4 + j), Math.sin(m * .3 + j), Math.sin(m * .5 + j * .7)).normalize();
                        shown(e, p, spinDir, len * (.012 + .012 * hash(j, 188)), fade, 0, 1, j);
                    }
                } else if (e.glow() && j % 4 == 1) petal(e, p, len * (.006 + .005 * hash(j, 185)), fade, m * .3 + j, j);
                else if (e.glow()) e.sprite(p, len * (.005 + .006 * hash(j, 185)), fade, j % 3 == 0 ? WHITE : GIANT_GLOW[k], GateAtlas.GLOW);
            }
        }
        if (crumble >= 1) return;
        Vec3 pommel = tip.subtract(axis.scale(len));
        if (e.glow()) edgeShine(e, tip, axis, len, alpha * (1 - clamp01(crumble * 4)), age, k);
        if (e.glow()) {
            e.sprite(tip, len * .07, .8 * alpha, GIANT_GLOW[k], GateAtlas.GLOW);
            e.sprite(tip, len * .03, alpha, WHITE, GateAtlas.STAR);
        }
    }

    /** Light along 開天's two cutting edges (owner, 2026-11-26: polish): a thin bright line from the point to the guard, and every few seconds a
     *  gleam that runs down it from the guard to the point, as if the blade were turned in the light. */
    static void edgeShine(Emit e, Vec3 tip, Vec3 axis, double len, double alpha, double age, int k) {
        if (alpha <= .02 || !e.room()) return;
        Vec3 side = giantSide(axis);
        double px = len / 256, pxw = len / 4 / 64, sweep = ((age * .012 + k * .33) % 1) * 1.4 - .2;
        int n = 18;
        for (int sd = -1; sd <= 1; sd += 2) {
            Vec3 prev = null;
            double prevA = 0;
            for (int i = 0; i <= n; i++) {
                double y = 3 + 181 * Math.pow(i / (double) n, 1.4);
                Vec3 p = tip.subtract(axis.scale(y * px)).add(side.scale(sd * bladeHalf(y) * pxw));
                double s = 1 - y / 184, gleam = Math.exp(-Math.pow((s - sweep) / .07, 2));
                double a = alpha * (.16 + .7 * gleam);
                if (prev != null) {
                    Vec3 w = p.subtract(prev).cross(p.subtract(e.eye));
                    if (w.lengthSqr() > 1e-10) {
                        w = w.normalize().scale(Math.max(.12, p.distanceTo(e.eye) * .0022) * (1 + 1.5 * gleam));
                        e.grad(prev.subtract(w), prev.add(w), p.add(w), p.subtract(w), GIANT_GLOW[k], prevA, prevA, a, a);
                    }
                }
                if (gleam > .6 && i % 2 == 0) e.sprite(p, len * .02 * gleam, alpha * .5 * gleam, WHITE, GateAtlas.STAR);
                prev = p; prevA = a;
            }
        }
    }

    /** 開天's blade as a real model (owner, 2026-11-23: pictures, even crossed ones, read hollow): an opaque body written to depth in the body
     *  pass - the blade a prism of diamond section with a ridge down each face, tapering to the point; a heavy guard, a collar, an eight-sided
     *  grip, a pommel, horns at the guard's tips - each face shaded by a fixed sun; and in the swords pass the design's crystal and edges laid on
     *  the blade's four faces like a skin. Proportions follow the design in the atlas (64x256 grid, tip at the top). Coming apart (crumble) it
     *  breaks into its lengthwise pieces from the pommel down, each drifting off and fading. */
    /** The caster's flat forward this frame (set by {@link #giant}): the flat of each blade faces it. */
    static Vec3 giantFace;
    static Vec3 giantSide(Vec3 axis) {
        Vec3 side = giantFace == null ? Vec3.ZERO : axis.cross(giantFace);
        if (side.lengthSqr() < 1e-6) side = axis.cross(UP);
        return side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
    }
    static void giantModel(Emit e, Vec3 tip, Vec3 axis, double len, double alpha, int k, double crumble, double age) {
        if (alpha <= .02 || crumble >= 1 || !(e.body() || e.swords())) return;
        Vec3 side = giantSide(axis);
        Vec3 n = side.cross(axis).normalize();
        double px = len / 256;  // one design pixel along the blade; across, the atlas is 64 wide for len/4
        double pxw = len / 4 / 64;
        // Blade: rings from the point (design y 3) to the guard (y 184).
        // Rings packed toward the point, where the outline turns fastest (owner, 2026-11-26: polish the model).
        int rings = 20;
        double yA = 3, yB = 184;
        for (int r = 0; r < rings && e.room(); r++) {
            double y0 = yA + (yB - yA) * Math.pow(r / (double) rings, 1.6), y1 = yA + (yB - yA) * Math.pow((r + 1) / (double) rings, 1.6);
            double go = pieceGone(crumble, (y0 + y1) / 2);
            if (go >= 1) continue;
            Vec3 drift = pieceDrift(side, n, len, go, r + 7 * k);
            double a = alpha * (1 - go * go);
            Vec3[] q0 = bladeRing(tip, axis, side, n, y0, px, pxw, drift), q1 = bladeRing(tip, axis, side, n, y1, px, pxw, drift);
            int sides = q0.length;
            double h0 = bladeHalf(y0), h1 = bladeHalf(y1);
            float v0 = sv(256 + 3 * y0), v1 = sv(256 + 3 * y1);
            for (int f = 0; f < sides; f++) {
                int g = (f + 1) % sides;
                Vec3 a0 = q0[f], a1 = q0[g], b1 = q1[g], b0 = q1[f];
                // The bevels by the edges honed pale and bright, the faces gold (owner, 2026-11-26: a finer material).
                if (e.body()) solidFace(e, a0, a1, b1, b0, a, f == 0 || f == 3 || f == 4 || f == 7 ? EDGE_SHADES : BLADE_SHADES);
                if (e.swords()) {
                    // The skin: the design's crystal and edges on this face, a hair proud of it, mapped by where across the blade each corner is
                    // and lit smoothly by how the face turns to the light.
                    Vec3 fn = a1.subtract(a0).cross(b0.subtract(a0)).normalize();
                    Vec3 nrm = fn.scale(px * .3);
                    float ua0 = su(192 * k + 3 * (32 + RING_X[f] * h0)), ua1 = su(192 * k + 3 * (32 + RING_X[g] * h0));
                    float ub0 = su(192 * k + 3 * (32 + RING_X[f] * h1)), ub1 = su(192 * k + 3 * (32 + RING_X[g] * h1));
                    int lit = mix(SHADE, 0xFFFFFF, .35 + .65 * Math.abs(fn.dot(SUN)));
                    e.vertex(a0.add(nrm), lit, a, ua0, v0); e.vertex(a1.add(nrm), lit, a, ua1, v0);
                    e.vertex(b1.add(nrm), lit, a, ub1, v1); e.vertex(b0.add(nrm), lit, a, ub0, v1);
                    e.quads++;
                }
            }
        }
        if (!e.body()) return;
        // The hilt of an eastern straight sword after the owner's reference (2026-11-27): gold set with red jade. A sheath-mouth over the blade's
        // root; a guard of cloud scrolls, each side curling up toward the blade, a red stone in its heart; a dark grip studded with gold between
        // gold ferrules; a pommel with cloud ears and its own red stone, a ring, and a red tassel streaming in the wind. Every piece overlaps the next.
        hiltBox(e, tip, axis, side, n, px, pxw, 176, 4, 17.5, 8, crumble, alpha, k, 1, HILT_SHADES);        // the mouth over the blade's root
        hiltBox(e, tip, axis, side, n, px, pxw, 184, 4, 16, 9, crumble, alpha, k, 2, HILT_SHADES);          // the guard
        hiltBox(e, tip, axis, side, n, px, pxw, 184, 2.6, 3.4, 10, crumble, alpha, k, 3, GEM_SHADES);      // its red stone, both faces
        for (int sd = -1; sd <= 1; sd += 2) {                                                               // the cloud scrolls, curling up
            hiltBoxAt(e, tip, axis, side, n, px, pxw, 181, sd * 18, 5.5, 4.2, 6.5, crumble, alpha, k, 40 + sd, HILT_SHADES);
            hiltBoxAt(e, tip, axis, side, n, px, pxw, 175, sd * 22, 4.2, 3.2, 5.5, crumble, alpha, k, 44 + sd, HILT_SHADES);
            hiltBoxAt(e, tip, axis, side, n, px, pxw, 170, sd * 19.5, 2.6, 3.2, 4.6, crumble, alpha, k, 48 + sd, HILT_SHADES);
            hiltBoxAt(e, tip, axis, side, n, px, pxw, 181, sd * 18, 1.6, 1.6, 7.2, crumble, alpha, k, 52 + sd, GEM_SHADES);  // a bead in each scroll
        }
        hiltBox(e, tip, axis, side, n, px, pxw, 190, 1.8, 5.8, 5.8, crumble, alpha, k, 4, HILT_SHADES);     // ferrule
        hiltBox(e, tip, axis, side, n, px, pxw, 206.5, 15.5, 4.6, 4.6, crumble, alpha, k, 5, GRIP_SHADES);  // the grip
        for (int w = 0; w < 5; w++)                                                                           // its gold studs, both faces
            hiltBox(e, tip, axis, side, n, px, pxw, 195 + w * 6.5, 1.3, 1.3, 5.4, crumble, alpha, k, 60 + w, HILT_SHADES);
        hiltBox(e, tip, axis, side, n, px, pxw, 223, 1.8, 5.8, 5.8, crumble, alpha, k, 6, HILT_SHADES);     // ferrule
        hiltBox(e, tip, axis, side, n, px, pxw, 229, 4.5, 7, 6.6, crumble, alpha, k, 7, HILT_SHADES);       // the pommel
        for (int sd = -1; sd <= 1; sd += 2)
            hiltBoxAt(e, tip, axis, side, n, px, pxw, 229, sd * 8, 3, 2.2, 4.2, crumble, alpha, k, 70 + sd, HILT_SHADES);  // its cloud ears
        hiltBox(e, tip, axis, side, n, px, pxw, 229, 2.2, 2.7, 7.4, crumble, alpha, k, 8, GEM_SHADES);      // its red stone
        hiltBox(e, tip, axis, side, n, px, pxw, 234.5, 1.6, 4, 4, crumble, alpha, k, 9, HILT_SHADES);       // the cap
        hiltBox(e, tip, axis, side, n, px, pxw, 238, 2, 2.8, 1.3, crumble, alpha, k, 10, HILT_SHADES);      // the ring
        tassel(e, tip, axis, side, px, pxw, len, alpha, k, crumble, age);
    }
    private static final int[] GRIP_SHADES = {0x0E0505, 0x241010, 0x3C1A16, 0x5A2A22, 0x7A4034};
    private static final int[] GEM_SHADES = {0x3A0408, 0x7A0A14, 0xB81A28, 0xE8404A, 0xFFB0A8};
    private static final int[] EDGE_SHADES = {0x8A7A58, 0xC8BC92, 0xEEE6C8, 0xFFFBEA, 0xFFFFFF};
    /** The tassel on the pommel's ring (owner, 2026-11-27: it hung down through the grip): a gold knot and three red silk strands streaming out on
     *  the wind, sideways and lifting, rippling along their length (body pass). */
    private static void tassel(Emit e, Vec3 tip, Vec3 axis, Vec3 side, double px, double pxw, double len, double alpha, int k, double crumble, double age) {
        double go = pieceGone(crumble, 238);
        if (go >= 1 || !e.room()) return;
        double a = alpha * (1 - go * go);
        Vec3 n = side.cross(axis).normalize();
        Vec3 ring = tip.subtract(axis.scale(240 * px)).add(pieceDrift(side, n, len, go, 70 + k));
        box3s(e, ring, axis, side, n, 2.6 * pxw, 2.6 * pxw, 2.6 * px, a, HILT_SHADES);
        Vec3 out = axis.scale(-1);                                   // on past the pommel, away from the grip
        Vec3 wind = side.scale(k == 2 ? -1 : 1);
        int segs = 10;
        double L = 70 * px, width = 2.6 * pxw;
        for (int st = -1; st <= 1; st++) {
            Vec3 p = ring.add(out.scale(2 * px)).add(n.scale(st * 1.2 * pxw));
            double w = width;
            for (int i = 0; i < segs && e.room(); i++) {
                double f = (i + 1) / (double) segs, ph = age * .16 - i * .55 + st * .9 + k * 1.7;
                Vec3 dir = out.scale(.9 - .5 * f).add(wind.scale(.25 + .9 * f)).add(UP.scale(.15 + .35 * f))
                        .add(n.scale(Math.sin(ph) * (.25 + .45 * f))).add(side.scale(Math.cos(ph * .7) * .15 * f)).normalize();
                Vec3 q = p.add(dir.scale(L / segs));
                Vec3 cw = q.subtract(p).cross(q.subtract(e.eye));
                if (cw.lengthSqr() > 1e-10) {
                    cw = cw.normalize();
                    double w1 = w * (i < segs - 3 ? 1.02 : .7);
                    e.grad(p.subtract(cw.scale(w)), p.add(cw.scale(w)), q.add(cw.scale(w1)), q.subtract(cw.scale(w1)), mix(0x9A1414, 0xE85A3A, f), a, a, a, a);
                    w = w1;
                }
                p = q;
            }
        }
    }
    /** Half the blade's width at design row y, in design pixels (the dragon design's outline). */
    static double bladeHalf(double y) { return 15.5 * Math.pow(Math.min(1, Math.max(0, (y - 3) / 36)), .6) * (1 - .05 * (y - 3) / 181); }
    static final Vec3 SUN = new Vec3(.35, .85, .4).normalize();
    /** Round the blade's section: where across it each corner is (of the half width) and how far out of the flat (of the thickness). Edge, bevel,
     *  ridge, bevel on each face: a bevelled diamond, so the light rolls over it instead of breaking on one crease. */
    static final double[] RING_X = {1, .55, 0, -.55, -1, -.55, 0, .55}, RING_T = {0, .78, 1, .78, 0, -.78, -1, -.78};
    private static Vec3[] bladeRing(Vec3 tip, Vec3 axis, Vec3 side, Vec3 n, double y, double px, double pxw, Vec3 drift) {
        Vec3 c = tip.subtract(axis.scale(y * px)).add(drift);
        double h = bladeHalf(y) * pxw, t = h * .52;  // thick and heavy (owner, 2026-11-27)
        Vec3[] q = new Vec3[RING_X.length];
        for (int i = 0; i < q.length; i++) q[i] = c.add(side.scale(h * RING_X[i])).add(n.scale(t * RING_T[i]));
        return q;
    }
    /** How far the piece at design row y has gone, 0..1 (pieces go from the pommel, y 246, toward the point). */
    private static double pieceGone(double crumble, double y) { return clamp01((crumble * 1.25 - (1 - y / 250)) / .25); }
    private static Vec3 pieceDrift(Vec3 side, Vec3 n, double len, double go, int seed) {
        return UP.scale(go * len * .07).add(side.scale((hash(seed, 301) - .5) * go * len * .06)).add(n.scale((hash(seed, 302) - .5) * go * len * .05));
    }
    private static void hiltBoxAt(Emit e, Vec3 tip, Vec3 axis, Vec3 side, Vec3 n, double px, double pxw, double y, double across, double halfLen, double halfW,
                                  double halfT, double crumble, double alpha, int k, int seed, int[] stops) {
        double go = pieceGone(crumble, y);
        if (go >= 1) return;
        Vec3 c = tip.subtract(axis.scale(y * px)).add(side.scale(across * pxw)).add(pieceDrift(side, n, tip.distanceTo(tip.subtract(axis.scale(256 * px))), go, 50 + seed + 9 * k));
        box3s(e, c, axis, side, n, halfW * pxw, halfT * pxw, halfLen * px, alpha * (1 - go * go), stops);
    }
    private static void hiltBox(Emit e, Vec3 tip, Vec3 axis, Vec3 side, Vec3 n, double px, double pxw, double y, double halfLen, double halfW, double halfT,
                                double crumble, double alpha, int k, int seed, int[] stops) {
        double go = pieceGone(crumble, y);
        if (go >= 1) return;
        Vec3 c = tip.subtract(axis.scale(y * px)).add(pieceDrift(side, n, tip.distanceTo(tip.subtract(axis.scale(256 * px))), go, 50 + seed + 9 * k));
        box3s(e, c, axis, side, n, halfW * pxw, halfT * pxw, halfLen * px, alpha * (1 - go * go), stops);
    }
    /** A gold box: half sizes along side, normal and axis. */
    private static void box3s(Emit e, Vec3 c, Vec3 axis, Vec3 side, Vec3 n, double w, double t, double h, double alpha, int[] stops) {
        Vec3 x = side.scale(w), y = n.scale(t), z = axis.scale(h);
        Vec3[] p = new Vec3[8];
        for (int i = 0; i < 8; i++) p[i] = c.add(x.scale((i & 1) == 0 ? -1 : 1)).add(y.scale((i & 2) == 0 ? -1 : 1)).add(z.scale((i & 4) == 0 ? -1 : 1));
        int[][] f = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        for (int[] q : f) solidFace(e, p[q[0]], p[q[1]], p[q[2]], p[q[3]], alpha, stops);
    }
    /** One opaque face, shaded by a fixed sun from high behind: crystal-gold for the blade, deeper gold for the hilt. */
    private static final int[] BLADE_SHADES = {0x7E5418, 0xC08A32, 0xEDC066, 0xFFE8A6, 0xFFF6DC}, HILT_SHADES = {0x24160A, 0x5C3A12, 0xA06B22, 0xE4B456, 0xFFF0C4};
    static int mix(int a, int b, double t) {
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t), g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
    private static void solidFace(Emit e, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double alpha, int[] stops) {
        Vec3 nrm = b.subtract(a).cross(d.subtract(a));
        if (nrm.lengthSqr() < 1e-12) return;
        double lit = Math.abs(nrm.normalize().dot(SUN));
        // Shaded smoothly between the stops (owner, 2026-11-26: polish the model - the steps of shade read as banding).
        double u = clamp01(lit) * (stops.length - 1);
        int i0 = Math.min(stops.length - 2, (int) u);
        int col = mix(stops[i0], stops[i0 + 1], u - i0);
        e.quad(a, b, c, d, col, alpha);
    }

    /** A bolt of lightning from {@code a} to {@code b} (glow pass): a jagged channel by midpoint displacement, a white-hot core inside a wide pale-violet
     *  glow, thinning toward its end, with forks ({@code depth} levels) splitting off it. */
    static void bolt(Emit e, Vec3 a, Vec3 b, int seed, double width, double alpha, int depth) {
        if (alpha <= .01 || !e.room()) return;
        int n = depth >= 2 ? 32 : 16;
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 side = d.cross(UP);
        side = (side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize());
        Vec3 up = side.cross(d).normalize();
        Vec3[] p = new Vec3[n + 1];
        p[0] = a; p[n] = b;
        for (int step = n; step >= 2; step /= 2) {
            double amp = len * step / n * .42;
            for (int i = step / 2; i < n; i += step) {
                Vec3 mid = p[i - step / 2].add(p[i + step / 2]).scale(.5);
                p[i] = mid.add(side.scale((hash(seed + i, 151) - .5) * amp)).add(up.scale((hash(seed + i, 152) - .5) * amp * .5));
            }
        }
        for (int i = 0; i < n && e.room(); i++) {
            double t = (double) i / n, w = width * (1 - .65 * t);
            Vec3 s = p[i + 1].subtract(p[i]).cross(p[i].subtract(e.eye));
            if (s.lengthSqr() < 1e-10) continue;
            s = s.normalize();
            Vec3 c0 = s.scale(w), g0 = s.scale(w * 6);
            e.grad(p[i].subtract(g0), p[i], p[i + 1], p[i + 1].subtract(g0), 0xA9B2FF, 0, .28 * alpha, .28 * alpha, 0);
            e.grad(p[i], p[i].add(g0), p[i + 1].add(g0), p[i + 1], 0xA9B2FF, .28 * alpha, 0, 0, .28 * alpha);
            e.quad(p[i].subtract(c0), p[i].add(c0), p[i + 1].add(c0), p[i + 1].subtract(c0), WHITE, alpha);
        }
        if (depth <= 0) return;
        for (int k = 0; k < 3; k++) {
            int i = 3 + (int) (hash(seed, 153 + k) * (n - 6));
            Vec3 dir = p[Math.min(n, i + 2)].subtract(p[i]).normalize();
            double turn = (hash(seed, 156 + k) - .5) * 1.6;
            Vec3 fork = dir.scale(Math.cos(turn)).add(side.scale(Math.sin(turn))).add(0, -.25, 0).normalize();
            bolt(e, p[i], p[i].add(fork.scale(len * (.2 + .25 * hash(seed, 159 + k)))), seed * 7 + k + 1, width * .55, alpha * .7, depth - 1);
        }
    }

    /** Where the caster vanished (JUMP): a white streak hanging for a moment from the ground to where they are now, a flash, and dust blown out in
     *  a ring over the ground. */
    static void vanish(Emit e, Frame f) {
        double t = f.age() - JUMP;
        if (t < 0 || t > 40 || f.attackAge() >= 0) return;
        Vec3 g = f.anchor().add(0, .2, 0), up = caster(f).add(0, .9, 0);
        if (e.glow()) {
            double a = Math.max(0, 1 - t / 6);
            Vec3 s = UP.cross(g.subtract(e.eye));
            if (a > 0 && s.lengthSqr() > 1e-8) {
                s = s.normalize().scale(.9 * (1 + t * .3));
                e.grad(g.subtract(s), g, up, up.subtract(s.scale(.3)), WHITE, 0, a, a * .6, 0);
                e.grad(g, g.add(s), up.add(s.scale(.3)), up, WHITE, a, 0, 0, a * .6);
            }
            if (t < 4) e.sprite(g, 6 + t * 3, 1 - t / 4, WHITE, GateAtlas.GLOW);
        }
        if (e.clouds()) {
            for (int i = 0; i < 26; i++) {
                double th = i * Math.PI * 2 / 26 + hash(i, 211), r = 1.5 + 9 * (1 - Math.exp(-t / 6)) * (.7 + .3 * hash(i, 212));
                e.puff(g.add(Math.cos(th) * r, .4 + .6 * hash(i, 213) + t * .02, Math.sin(th) * r), 1.6 + t * .12, .55 * (1 - t / 40), 0xC9B48A, i + t * .02);
            }
        }
    }

    /** Where the caster's aim meets the ground while they choose (set by the renderer for the local caster in WAIT, else null). */
    static volatile Vec3 aim;
    /** The mark of where 開天 will come down (owner, 2026-11-23: the player picks when and where; the first mark looked odd): the giant blade's
     *  small ghost hanging point-down over the spot, bobbing, a thin ring of light on the ground under it and a soft glow. */
    static void reticle(Emit e, Vec3 at, double t) {
        Vec3 c = at.add(0, .12, 0);
        double bob = Math.sin(t * .15) * .6, breath = .8 + .2 * Math.sin(t * .3);
        if (e.swords()) shown(e, c.add(0, 13.5 + bob, 0), new Vec3(0, -1, 0), 9, .85 * breath, 0, 1, 0);
        if (!e.glow()) return;
        double r = 3.6 + .25 * Math.sin(t * .3), w = .07;
        for (int i = 0; i < 64; i++) {
            double t0 = t * .02 + i * Math.PI * 2 / 64, t1 = t * .02 + (i + 1) * Math.PI * 2 / 64;
            e.quad(ring(c, r - w, t0), ring(c, r - w, t1), ring(c, r + w, t1), ring(c, r + w, t0), GOLD, .9 * breath);
        }
        e.sprite(c, 4.5, .45 * breath, GOLD, GateAtlas.GLOW);
        e.sprite(c.add(0, 4.5 + bob, 0), 1.2, .8 * breath, WHITE, GateAtlas.GLOW);
    }

    /** How far out from the caster the stars have lit, running out to the horizon in half a second as the night falls. */
    static double waveRadius(Frame f) {
        double t = f.age() - BANG;
        return t < 0 ? 0 : 760 * (1 - Math.pow(1 - clamp01(t / 11), 2.2));
    }
    /** Stars flaring in the night sky of the cast (after an MV's sky): four-pointed sparkles - a cross of thin streaks round a bright heart -
     *  scattered over the dome, each twinkling on its own beat; and once the storm is torn, a faint ring of split colour round the hole. Glow pass. */
    static void sparkles(Emit e, Frame f) {
        if (!e.glow()) return;
        double on = night(f);
        if (on <= 0) return;
        double t = f.age() + Math.max(0, f.attackAge());
        Vec3 c0 = f.anchor();
        for (int i = 0; i < 70 && e.room(); i++) {
            double az = hash(i, 271) * Math.PI * 2, el = Math.toRadians(18 + 60 * hash(i, 272)), R = 320;
            Vec3 p = c0.add(Math.cos(az) * Math.cos(el) * R, Math.sin(el) * R, Math.sin(az) * Math.cos(el) * R);
            double tw = Math.pow(.5 + .5 * Math.sin(t * (.08 + .12 * hash(i, 273)) + i * 2.1), 3), size = 1.5 + 3 * hash(i, 274), a = on * (.25 + .75 * tw);
            // Lit in a wave running out from over the caster (owner, 2026-11-27), each with a flash as it catches.
            double past = waveRadius(f) - Math.cos(el) * R;
            a *= smooth(past / 30);
            if (past > 0 && past < 60) { a = Math.max(a, 1 - past / 60); size *= 1 + 1.2 * (1 - past / 60); }
            Vec3 look = p.subtract(e.eye).normalize(), right = look.cross(UP);
            if (right.lengthSqr() < 1e-6) continue;
            right = right.normalize();
            Vec3 up = right.cross(look).normalize();
            for (Vec3 axis : new Vec3[]{right, up}) {
                Vec3 len = axis.scale(size * 4 * (.6 + .4 * tw)), wid = (axis == right ? up : right).scale(size * .08);
                e.grad(p.subtract(len), p.subtract(wid), p.add(len), p.add(wid), CORE, 0, a, 0, a);
            }
            e.sprite(p, size * .9, a, WHITE, GateAtlas.GLOW);
        }
        // The torn storm's hole ringed in split colour.
        double ring = openRing(f);
        if (ring > .05 && f.finisher() != null && f.attackAge() < FINISH_TO) {
            Vec3 h = f.finisher().add(0, CLOUD_BASE + 2, 0);
            double r0 = 70 * ring;
            int[] hues = {0xFF7A6A, 0xFFE38A, 0x8AFFB0, 0x8AA8FF};
            for (int k = 0; k < hues.length; k++) {
                double r = r0 * (1 + .025 * k), w = 1.6;
                for (int s = 0; s < 48; s++) {
                    double a0 = s * Math.PI * 2 / 48, a1 = (s + 1) * Math.PI * 2 / 48;
                    e.quad(ring(h, r - w, a0), ring(h, r - w, a1), ring(h, r + w, a1), ring(h, r + w, a0), hues[k], .22 * ring * on);
                }
            }
        }
    }

    /** The air of the cast (owner, 2026-11-23: very much wanted): gold dust hanging and twinkling all round the lens, and a faint haze lying low over
     *  the land, lit gold. Both sit still in the world (a grid round the eye), so the camera moves through them. Dust in the glow pass, haze in the
     *  clouds pass. */
    static void air(Emit e, Frame f, Ground ground) {
        double on = night(f);
        if (on <= 0) return;
        double t = f.age() + Math.max(0, f.attackAge());
        if (e.glow()) {
            double box = 40;
            for (int i = 0; i < 300 && e.room(); i++) {
                double x = hash(i, 191) * box + t * .02 * (hash(i, 194) - .5), y = hash(i, 192) * box + t * .015, z = hash(i, 193) * box;
                Vec3 p = new Vec3(wrap(x, e.eye.x, box), wrap(y, e.eye.y, box), wrap(z, e.eye.z, box));
                double d = p.distanceTo(e.eye), tw = .5 + .5 * Math.sin(t * (.15 + .2 * hash(i, 195)) + i);
                if (d < 4) continue;  // right by the lens a mote is a big blur
                e.sprite(p, .05 + .07 * hash(i, 196), .55 * on * tw * (1 - d / (box * .7)), i % 4 == 0 ? WHITE : GOLD, GateAtlas.GLOW);
            }
        }
        if (e.clouds() && ground != null) {
            double cell = 26;
            int cx = (int) Math.floor(e.eye.x / cell), cz = (int) Math.floor(e.eye.z / cell);
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
                int h = (cx + i) * 73856093 ^ (cz + j) * 19349663;
                double px = (cx + i + hash(h, 197)) * cell, pz = (cz + j + hash(h, 198)) * cell, gy = ground.y(px, pz);
                if (!Double.isFinite(gy)) continue;
                Vec3 p = new Vec3(px, gy + 2 + 3 * hash(h, 199), pz);
                double d = p.distanceTo(e.eye);
                if (d < 6) continue;
                e.puff(p, 14 + 10 * hash(h, 200), .06 * on * Math.min(1, (d - 6) / 10), 0x8A7650, h * .7 + t * .002);
            }
        }
    }
    private static double wrap(double v, double around, double box) { return around - box / 2 + Math.floorMod((long) Math.floor((v - around + box / 2) * 100), (long) (box * 100)) / 100.0; }
    /** Embers after each blow of 開天: sparks of molten gold and orange rising and spiralling from where the blade went in, for a long while. */
    static void embers(Emit e, Frame f, Ground ground) {
        if (!e.glow() || f.finisher() == null) return;
        for (int k = 0; k < IMPACTS.length; k++) {
            double t = f.attackAge() - IMPACTS[k];
            if (t < 2 || t > 140) continue;
            Vec3 g = bladeGround(f, k, ground);
            int n = k == 0 ? 160 : 80;
            for (int i = 0; i < n && e.room(); i++) {
                double life = 40 + 50 * hash(i, 201 + k), start = 2 + hash(i, 202 + k) * 60;
                if (t < start) continue;
                double m = (t - start) % life;
                double r = (k == 0 ? 18 : 10) * Math.sqrt(hash(i, 203 + k)) + m * .08, th = hash(i, 204 + k) * Math.PI * 2 + m * .04;
                Vec3 p = g.add(Math.cos(th) * r, .5 + m * (.25 + .2 * hash(i, 205)), Math.sin(th) * r);
                double a = Math.sin(Math.PI * m / life) * (1 - smooth((t - 100) / 40)) * (.6 + .4 * Math.sin(m * .9 + i));
                e.sprite(p, .1 + .1 * hash(i, 206), a, i % 3 == 0 ? 0xFFB050 : i % 3 == 1 ? GOLD : 0xFF7A30, GateAtlas.GLOW);
            }
        }
    }

    /** Each blade's blow throws up real lumps of the ground (owner: more force): solid blocks of earth, stone and turf flung out and spinning, falling
     *  back and lying where they land until they fade. Body layer. */
    static void debris(Emit e, Frame f, Ground ground) {
        if (!e.body() || f.finisher() == null) return;
        int[] colours = {0x5B4A37, 0x6E6A64, 0x4E6B2E, 0x7A6248, 0x55524D};
        for (int k = 0; k < 3; k++) {
            double t = f.attackAge() - IMPACTS[k];
            if (t < 0 || t > 110) continue;
            double s = k == 0 ? 1.6 : .9, fade = 1 - smooth((t - 80) / 30);
            Vec3 p = bladeGround(f, k, ground);
            for (int i = 0; i < 70 && e.room(); i++) {
                double az = hash(i, 111 + k) * Math.PI * 2, sp = (.6 + 1.6 * hash(i, 112 + k)) * s, vy = (.8 + 1.6 * hash(i, 113 + k)) * s;
                double tf = Math.min(t, vy / .04);   // it lands when its arc comes back to the ground, and lies there
                double x = Math.cos(az) * sp * tf, z = Math.sin(az) * sp * tf, y = vy * tf - .04 * tf * tf;
                Vec3 q = p.add(x, Math.max(.3, y), z);
                double g = ground == null ? Double.NaN : ground.y(q.x, q.z);
                if (Double.isFinite(g) && q.y < g + .4) q = new Vec3(q.x, g + .4, q.z);
                boolean flying = y > .3;
                double spin = flying ? tf * (.2 + .3 * hash(i, 114 + k)) : (.2 + .3 * hash(i, 114 + k)) * 30, size = (.35 + .9 * hash(i, 115 + k)) * s;
                Vec3 ax = new Vec3(Math.cos(spin), Math.sin(spin), 0).scale(size), ay = new Vec3(-Math.sin(spin) * Math.cos(az), Math.cos(spin), Math.sin(az)).normalize().scale(size * .8), az3 = ax.cross(ay).normalize().scale(size * .7);
                box(e, q, ax, ay, az3, colours[i % colours.length], fade);
            }
        }
    }

    /** Each blade of 開天 lands with its own blast (the middle one far the biggest): a white flash, a shaft of light up into the sky, a heavy ring of gold and
     *  a fast thin one over the ground, glowing cracks that cool slowly, sparks and embers thrown out and falling back. (Its dust is in the storm pass.) */
    static void impact(Emit e, Frame f, Ground ground) {
        if (!e.glow() || f.finisher() == null) return;
        for (int k = 0; k < 3; k++) {
            double t = f.attackAge() - IMPACTS[k];
            if (t < 0 || t > 90) continue;
            double s = k == 0 ? 1.7 : .9;
            Vec3 p = bladeGround(f, k, ground);
            e.sprite(p.add(0, 4 * s, 0), (34 + t * 3) * s, Math.max(0, 1 - t / 12), WHITE, GateAtlas.GLOW);
            double sh = Math.max(0, 1 - t / 30);
            Vec3 across = UP.cross(p.subtract(e.eye));
            if (sh > 0 && across.lengthSqr() > 1e-6) {
                Vec3 top = p.add(0, 220 * s, 0), sw = across.normalize().scale(7 * s * (1 + t * .06));
                e.grad(p.subtract(sw), p, top, top.subtract(sw.scale(.3)), CORE, 0, sh, 0, 0);
                e.grad(p, p.add(sw), top.add(sw.scale(.3)), top, CORE, sh, 0, 0, 0);
            }
            double r = (8 + 80 * (1 - Math.pow(1 - clamp01(t / 30), 2))) * s;
            ring3(e, p.add(0, .3, 0), UP, r, (3 + t * .18) * s, Math.max(0, 1 - t / 34), GOLD);
            ring3(e, p.add(0, .5, 0), UP, (12 + 140 * clamp01(t / 20)) * s, 1.4 * s, Math.max(0, 1 - t / 20) * .8, CORE);
            double heat = Math.max(0, 1 - t / 90) * smooth(t / 3);
            for (int i = 0; i < 18 && heat > 0; i++) {
                double az = i * Math.PI * 2 / 18 + hash(i, 40 + k), L = (16 + 34 * hash(i, 41 + k)) * s * smooth(t / 6);
                Vec3 dd = new Vec3(Math.cos(az), 0, Math.sin(az)), n = new Vec3(-dd.z, 0, dd.x).scale(.4 * s);
                Vec3 a0 = p.add(0, .15, 0), a1 = a0.add(dd.scale(L * .5)).add(n.scale((hash(i, 42 + k) - .5) * 8)), a2 = a0.add(dd.scale(L));
                e.quad(a0.subtract(n), a0.add(n), a1.add(n.scale(.6)), a1.subtract(n.scale(.6)), GOLD, heat);
                e.quad(a1.subtract(n.scale(.6)), a1.add(n.scale(.6)), a2, a2, GOLD, heat * .8);
            }
            for (int i = 0; i < 120; i++) {
                boolean spark = i % 2 == 0;
                double life = spark ? 1 - t / 30 : 1 - t / 65;
                if (life <= 0) continue;
                double az = hash(i, 31 + k) * Math.PI * 2, up = .4 + hash(i, 32 + k) * 1.3, sp = (1.4 + hash(i, 33 + k) * 3) * s, tt = t * .9;
                Vec3 q = p.add(Math.cos(az) * sp * tt, up * sp * tt - .045 * tt * tt, Math.sin(az) * sp * tt);
                if (q.y < p.y - .5) continue;
                e.sprite(q, spark ? .4 * s : .7 * s, life, spark ? CORE : 0xFF8A2A, spark ? GateAtlas.STAR : GateAtlas.GLOW);
            }
        }
    }

    /** The swords that came down and stayed, standing in the ground; each fades over {@link SwordRainRenderer#PLANTED_FADE} ticks. */
    /** 開天's blades stand this long after the cinematic ends, then crumble over CRUMBLE_TICKS (owner, 2026-11-23: slower). */
    static final double CRUMBLE_FROM = 200, CRUMBLE_TICKS = 110;  // they stand ten seconds (owner, 2026-11-23), then go
    /** Ticks a sword takes to crumble into motes. */
    static final double CRUMBLE = 30;
    /** Motes shed by something crumbling from {@code base} along {@code dir} ({@code len} long): one shed where the crumbling front passes, each rising
     *  and drifting off, glowing then going out. {@code d} is how far the front has gone (0..1, may run past 1 while the last motes go out). */
    static void crumble(Emit e, Vec3 base, Vec3 dir, double len, double d, double ticks, int seed, int color) {
        for (int j = 0; j < 16; j++) {
            double b = (j + hash(seed + j, 161)) / 16, m = (d - b) * ticks;
            if (m < 0 || m > 22) continue;
            Vec3 p = base.add(dir.scale(len * b)).add((hash(seed + j, 162) - .5) * .3 + (hash(seed + j, 163) - .5) * m * .06, m * .07, (hash(seed + j, 164) - .5) * .3 + (hash(seed + j, 165) - .5) * m * .06);
            e.glint(p, .12 + .1 * hash(seed + j, 166), (1 - m / 22) * .9, color);
        }
    }
    static int emitPlanted(VertexConsumer v, Matrix4f m, Vec3 eye, List<Planted> planted, double now) {
        Emit e = new Emit(v, m, eye, 2);
        e.premultiplied = true;
        for (Planted p : planted) {
            double age = now - p.tick(), a = smooth(age / 2);
            // At the end it does not fade: it crumbles into gold motes from the pommel down (owner, 2026-11-23).
            double d = clamp01((age - SwordRainRenderer.PLANTED_FADE + CRUMBLE) / CRUMBLE);
            if (d >= 1 && age > SwordRainRenderer.PLANTED_FADE + 24) continue;
            // Pommel up, a third of the blade in the ground.
            Vec3 base = p.at().subtract(p.dir().scale(p.length() * .66));
            int seed = (int) Math.abs(Math.floor(p.at().x * 7 + p.at().z * 13));
            // Where it strikes, close to the lens: a ring of light runs out over the ground and sparks jump.
            if (age < 9 && p.at().distanceToSqr(eye) < 60 * 60) {
                double k = age / 9, rr = .4 + 2.6 * k;
                ringDisc(e, p.at().add(0, .08, 0), new Vec3(rr, 0, 0), new Vec3(0, 0, rr), .8 * (1 - k), 0xFFFFFF);
                for (int j = 0; j < 6; j++) {
                    double th = j * Math.PI / 3 + seed, sp = .25 + .2 * hash(seed + j, 311);
                    e.glint(p.at().add(Math.cos(th) * sp * age, .05 + age * (.35 - .04 * age), Math.sin(th) * sp * age), .12, .9 * (1 - k), j % 2 == 0 ? WHITE : GOLD);
                }
            }
            // Going: the whole sword stays, flickering and fading as it lifts a little, while it sheds its motes (owner: no shrinking).
            if (d < 1) shown(e, base.add(0, d * .8, 0), p.dir(), p.length(), .75 * a * (1 - d), 0, 1, seed);
            if (d > 0) crumble(e, base, p.dir(), p.length(), d, CRUMBLE, seed, GOLD);
        }
        return e.quads;
    }
}
