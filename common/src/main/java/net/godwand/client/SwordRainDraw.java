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

    static final int GOLD = 0xFFCF5A, CORE = 0xFFF4D2, DEEP = 0xC98A1B, STEEL = 0xE9E2CF, STEEL_D = 0x9C8F74, WHITE = 0xFFFFFF, DUST = 0xB9B2A2;
    /** Height of the dial above the anchor; the sky tiers lie under it. */
    static final double DIAL_HEIGHT = 140, GIANT_LENGTH = 120, GIANT_WIDTH = 9, FLANK_LENGTH = 70, FLANK_SIDE = 28, SKY_SWORD = 5, LOD_FAR = 90;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    interface Ground { double y(double x, double z); }

    /** Quad sink: own budget, camera-relative vertices pulled inside the far plane like the Gate's. */
    static final class Emit {
        final VertexConsumer v; final Matrix4f m; final Vec3 eye; final int layer; boolean premultiplied; int quads;
        Emit(VertexConsumer v, Matrix4f m, Vec3 eye, int layer) { this.v = v; this.m = m; this.eye = eye; this.layer = layer; }
        boolean body() { return layer <= 0; }
        boolean glow() { return layer == 1 || layer < 0; }
        boolean swords() { return layer == 2 || layer < 0; }
        boolean room() { return quads < SwordRainRenderer.QUAD_BUDGET; }
        void vertex(Vec3 p, int color, double alpha, float u, float w) {
            Vec3 q = GateDraw.pull(p.subtract(eye), GateDraw.farPlane);
            double a = GateDraw.clamp01(alpha), k = premultiplied ? a : 1;
            v.addVertex(m, (float) q.x, (float) q.y, (float) q.z)
                    .setColor((int) (((color >> 16) & 255) * k), (int) (((color >> 8) & 255) * k), (int) ((color & 255) * k), premultiplied ? 255 : (int) (a * 255)).setUv(u, w);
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
        void sprite(Vec3 at, double size, double alpha, int color, GateAtlas.Region region) {
            Vec3 look = at.subtract(eye);
            if (look.lengthSqr() < 1e-6 || alpha <= 0) return;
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
    /** Point where the caster stands this frame (hovering). */
    static Vec3 caster(Frame f) {
        double end = f.attackAge() >= FINISH_TO ? f.attackAge() - FINISH_TO : -1;
        return f.anchor().add(0, hover(f.age(), end), 0);
    }
    /** How much of the whole scene is left as it ends (1 until the finisher's dust settles, 0 at the very end). */
    static double out(Frame f) { return f.attackAge() < 0 ? 1 : 1 - smooth((f.attackAge() - FINISH_TO + 10) / (END_TICKS + 10.0)); }
    /** How deep the night is: falls with the rise, lifts with the end. */
    static double night(Frame f) { return smooth((f.age() - BANG + 2) / 6.0) * out(f); }

    /** A light sword from {@code base} (pommel) along {@code dir}: soft glow, gold blade, white core, guard and grip; far away only glow and blade. */
    static void sword(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail) { shown(e, base, dir, len, alpha, trail, 1); }

    /** Sword Rain atlas (512x256): the pixel sword (tip at the top), the portal, a soft glow. */
    static final double ATLAS_W = 512, ATLAS_H = 256;
    static float su(double px) { return (float) (px / ATLAS_W); }
    static float sv(double px) { return (float) (px / ATLAS_H); }

    /** The front {@code k} (0..1) of a pixel sword whose tip is at {@code base + dir * len * k}: k < 1 is a sword still coming out of its portal at {@code base}. */
    static void shown(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail, double k) {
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
        float u0 = su(0), u1 = su(64), vTip = sv(0), vBase = sv(256 * k);
        e.vertex(a0, 0xFFFFFF, alpha, u0, vBase); e.vertex(a1, 0xFFFFFF, alpha, u1, vBase);
        e.vertex(b1, 0xFFFFFF, alpha, u1, vTip); e.vertex(b0, 0xFFFFFF, alpha, u0, vTip);
        e.quads++;
        if (trail > 0 && e.room()) {
            // A streak behind it, drawn from the white core of the blade.
            Vec3 back = base.subtract(dir.scale(trail)), t = s.scale(len * .04);
            float cu = su(32), cv = sv(120);
            e.vertex(base.subtract(t), GOLD, .6 * alpha, cu, cv); e.vertex(base.add(t), GOLD, .6 * alpha, cu, cv);
            e.vertex(back.add(t.scale(.2)), GOLD, 0, cu, cv); e.vertex(back.subtract(t.scale(.2)), GOLD, 0, cu, cv);
            e.quads++;
        }
    }

    /** A golden portal of the treasury: a disc facing {@code normal}, turning with {@code spin}, a ripple running out from it while it opens. */
    static void portal(Emit e, Vec3 c, Vec3 normal, double size, double alpha, double spin, double ripple) {
        if (!e.swords() || alpha <= 0.003 || !e.room()) return;
        Vec3 a = normal.cross(Math.abs(normal.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), b = normal.cross(a).normalize();
        Vec3 x = a.scale(Math.cos(spin)).add(b.scale(Math.sin(spin))), y = b.scale(Math.cos(spin)).subtract(a.scale(Math.sin(spin)));
        disc(e, c, x.scale(size), y.scale(size), alpha);
        if (ripple > 0 && ripple < 1) disc(e, c.add(normal.scale(.05)), x.scale(size * (1 + ripple * .9)), y.scale(size * (1 + ripple * .9)), alpha * (1 - ripple) * .7);
    }
    private static void disc(Emit e, Vec3 c, Vec3 x, Vec3 y, double alpha) {
        if (!e.room()) return;
        float u0 = su(64), u1 = su(256), v0 = sv(0), v1 = sv(192);
        e.vertex(c.subtract(x).subtract(y), 0xFFFFFF, alpha, u0, v0); e.vertex(c.add(x).subtract(y), 0xFFFFFF, alpha, u1, v0);
        e.vertex(c.add(x).add(y), 0xFFFFFF, alpha, u1, v1); e.vertex(c.subtract(x).add(y), 0xFFFFFF, alpha, u0, v1);
        e.quads++;
    }

    /** The old flat-quad sword, kept for the giant swords' glow only. */
    static void flatSword(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail) {
        if (!e.glow() || alpha <= 0.003 || !e.room()) return;
        Vec3 tip = base.add(dir.scale(len)), mid = base.add(dir.scale(len * .5));
        Vec3 s = dir.cross(mid.subtract(e.eye));
        if (s.lengthSqr() < 1e-10) return;
        s = s.normalize();
        double w = len * .07, dist = mid.distanceTo(e.eye);
        // Right at the lens a sword would fill the frame with a flat cross: it fades out inside a few blocks.
        alpha *= smooth((dist - 1.5) / 5);
        if (alpha <= 0.003) return;
        Vec3 guard = base.add(dir.scale(len * .22));
        // Far off, a sword is a thread of light; widen it so it never drops under a pixel (it would flicker).
        double minW = dist * .0025;
        double bw = Math.max(w, minW);
        Vec3 gs = s.scale(bw * 1.8), ts = s.scale(bw * .25);
        e.grad(guard.subtract(gs), guard, tip, tip.subtract(ts), GOLD, 0, .4 * alpha, .3 * alpha, 0);
        e.grad(guard, guard.add(gs), tip.add(ts), tip, GOLD, .4 * alpha, 0, 0, .3 * alpha);
        if (trail > 0) {
            Vec3 back = base.subtract(dir.scale(trail));
            e.grad(base.subtract(s.scale(bw * .8)), base.add(s.scale(bw * .8)), back.add(s.scale(bw * .2)), back.subtract(s.scale(bw * .2)), GOLD, .5 * alpha, .5 * alpha, 0, 0);
        }
        if (dist > LOD_FAR) { e.quad(guard.subtract(s.scale(bw * .6)), guard.add(s.scale(bw * .6)), tip, tip, CORE, alpha); return; }
        e.quad(guard.subtract(s.scale(w)), guard.add(s.scale(w)), tip.add(s.scale(w * .12)), tip.subtract(s.scale(w * .12)), GOLD, .9 * alpha);
        e.quad(guard.subtract(s.scale(w * .35)), guard.add(s.scale(w * .35)), tip, tip, CORE, alpha);
        Vec3 g0 = guard.subtract(dir.scale(len * .02)), g1 = guard.add(dir.scale(len * .02));
        e.quad(g0.subtract(s.scale(w * 1.7)), g0.add(s.scale(w * 1.7)), g1.add(s.scale(w * 1.7)), g1.subtract(s.scale(w * 1.7)), GOLD, .85 * alpha);
        e.quad(base.subtract(s.scale(w * .45)), base.add(s.scale(w * .45)), g0.add(s.scale(w * .45)), g0.subtract(s.scale(w * .45)), DEEP, .9 * alpha);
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
        e.premultiplied = layer != 0;
        double out = out(f);
        if (out <= 0) return 0;
        dial(e, f, out);
        pillar(e, f);
        masters(e, f);
        treasury(e, f, ground, out);
        sky(e, f, ground, out);
        if (hits != null) for (Hit h : hits) hit(e, f, h, now);
        summon(e, f);
        streams(e, f);
        giant(e, f, ground);
        impact(e, f, ground);
        return e.quads;
    }

    /** The golden dial of script high over the field (reference 04): written round over B2..B3, turning slowly, gone with the end. */
    static void dial(Emit e, Frame f, double out) {
        if (!e.glow()) return;
        double write = smooth((f.age() - BANG) / 8.0), a = write <= 0 ? 0 : out * (.55 + .45 * write);
        if (f.attackAge() >= 0) a *= 1 - smooth((f.attackAge() - A6) / (double) (F1 - A6));
        if (a <= 0) return;
        Vec3 c = f.anchor().add(0, DIAL_HEIGHT, 0);
        double R = f.radius() * .8, spin = f.age() * .0025;
        double[][] rings = {{.95, 1.0, 0}, {.78, .9, 1}, {.5, .56, 2}, {.28, .31, 0}};
        GateAtlas.Region[] reg = {GateAtlas.RIM, GateAtlas.RUNES, GateAtlas.FILIGREE};
        int segs = 72;
        for (int k = 0; k < rings.length; k++) {
            double sweep = clamp01(write * 1.25 - k * .08) * segs, dir = k % 2 == 0 ? 1 : -1;
            for (int i = 0; i < sweep; i++) {
                double t0 = spin * dir + i * Math.PI * 2 / segs, t1 = spin * dir + Math.min(i + 1, sweep) * Math.PI * 2 / segs;
                Vec3 a0 = ring(c, R * rings[k][0], t0), a1 = ring(c, R * rings[k][0], t1), b1 = ring(c, R * rings[k][1], t1), b0 = ring(c, R * rings[k][1], t0);
                double u0 = (i % 4) / 4.0;
                e.tex(a0, a1, b1, b0, reg[(int) rings[k][2]], u0, u0 + .25, 0, 1, GOLD, a * .9);
            }
        }
        for (int i = 0; i < 12; i++) {
            double t = spin + i * Math.PI / 6, w = .004 * R;
            if (i / 12.0 > write) break;
            Vec3 d = new Vec3(Math.cos(t), 0, Math.sin(t)), s = new Vec3(-d.z, 0, d.x).scale(w);
            Vec3 p0 = c.add(d.scale(R * .31)), p1 = c.add(d.scale(R * .78));
            e.quad(p0.subtract(s), p0.add(s), p1.add(s), p1.subtract(s), GOLD, .55 * a);
        }
        double seal = R * .27 * smooth((f.age() - BANG - 4) / 8.0);
        if (seal > 0) e.tex(c.add(-seal, 0, -seal), c.add(seal, 0, -seal), c.add(seal, 0, seal), c.add(-seal, 0, seal), GateAtlas.SEAL, 0, 1, 0, 1, GOLD, .8 * a);
        e.sprite(c, R * .25, .25 * a, GOLD, GateAtlas.GLOW);
    }
    private static Vec3 ring(Vec3 c, double r, double t) { return c.add(Math.cos(t) * r, 0, Math.sin(t) * r); }

    /** The summon: a white burst on the caster and a ring of gold thrown out over the ground as the whole formation appears at once. */
    static void summon(Emit e, Frame f) {
        double t = f.age() - BANG;
        if (!e.glow() || t < 0 || t > 30 || f.attackAge() >= 0) return;
        Vec3 c = caster(f).add(0, 1, 0);
        e.sprite(c, 10 + t * 2, Math.max(0, 1 - t / 8), WHITE, GateAtlas.GLOW);
        double r = 4 + 90 * (1 - Math.pow(1 - clamp01(t / 18), 2)), w = 2 + t * .2, a = Math.max(0, 1 - t / 24);
        Vec3 y = f.anchor().add(0, .4, 0);
        for (int i = 0; i < 64 && a > 0; i++) {
            double t0 = i * Math.PI * 2 / 64, t1 = (i + 1) * Math.PI * 2 / 64;
            e.tex(ring(y, r - w, t0), ring(y, r - w, t1), ring(y, r + w, t1), ring(y, r + w, t0), GateAtlas.RIM, 0, 1, 0, 1, GOLD, a);
        }
    }

    /** The shaft of light from the dial onto the rising caster (B2..A2). */
    static void pillar(Emit e, Frame f) {
        if (!e.glow()) return;
        double a = smooth((f.age() - BANG) / 4.0) * (f.attackAge() < 0 ? 1 : 1 - smooth(f.attackAge() / (double) A2)) * .5;
        if (a <= 0) return;
        Vec3 bot = caster(f).add(0, -2, 0), top = f.anchor().add(0, DIAL_HEIGHT, 0);
        Vec3 s = UP.cross(bot.subtract(e.eye));
        if (s.lengthSqr() < 1e-8) return;
        s = s.normalize().scale(3.5);
        e.grad(bot.subtract(s), bot, top, top.subtract(s.scale(2)), CORE, 0, a, a * .6, 0);
        e.grad(bot, bot.add(s), top.add(s.scale(2)), top, CORE, a, 0, 0, a * .6);
        e.sprite(caster(f).add(0, 1, 0), 5, a, GOLD, GateAtlas.GLOW);
    }

    /** The master swords round the caster (B3, reference 02): four rings that appear one after another and turn, alternately, until the command. */
    static void masters(Emit e, Frame f) {
        if (!e.swords() && !e.glow()) return;
        double fade = f.attackAge() < 0 ? 1 : 1 - smooth(f.attackAge() / 20.0);
        if (fade <= 0 || f.age() < B3) return;
        Vec3 c = caster(f).add(0, 1, 0);
        for (int k = 0; k < 4; k++) {
            double born = B3 + k * 4, a = smooth((f.age() - born) / 5) * fade;
            if (a <= 0) continue;
            int n = 8 + 4 * k;
            double r = 3 + 2.2 * k, len = 2.4 + .3 * k, spin = (f.age() - B3) * (.06 - .01 * k) * (k % 2 == 0 ? 1 : -1);
            for (int i = 0; i < n; i++) {
                double t = spin + i * Math.PI * 2 / n;
                Vec3 p = c.add(Math.cos(t) * r, Math.sin(t * 2 + k) * .35, Math.sin(t) * r);
                Vec3 tan = new Vec3(-Math.sin(t), 0, Math.cos(t)).scale(k % 2 == 0 ? 1 : -1).scale(.6).add(0, .8, 0).normalize();
                sword(e, p.subtract(tan.scale(len / 2)), tan, len, .8 * a, .8);
            }
        }
        // Motes spiralling in toward the caster.
        double spiral = smooth((f.age() - B3) / 8.0) * fade * (1 - smooth((f.age() - B5) / 15.0));
        for (int i = 0; e.glow() && spiral > 0 && i < 60; i++) {
            double ph = (f.age() * .02 + i * .618) % 1, t = i * 2.4 + f.age() * .08, r = 14 * (1 - ph);
            e.sprite(c.add(Math.cos(t) * r, (i % 7 - 3) * .6 * (1 - ph), Math.sin(t) * r), .25, spiral * ph, GOLD, GateAtlas.GLOW);
        }
    }

    /** Portals in the fan behind the caster (the treasury, owner 2026-11-22): three rows of 10, 12 and 14. */
    static final int[] ROWS = {10, 12, 14};
    static final int TREASURY = 36;
    /** Centre of treasury portal {@code i}: a fan behind the caster, 150 degrees wide, rows further out and higher. */
    static Vec3 treasuryPortal(Frame f, int i) {
        int row = 0, k = i;
        while (row < ROWS.length - 1 && k >= ROWS[row]) k -= ROWS[row++];
        double y = Math.toRadians(f.yaw()), u = ROWS[row] == 1 ? .5 : k / (ROWS[row] - 1.0);
        Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y)), r = new Vec3(-fw.z, 0, fw.x);
        double phi = Math.toRadians(-75 + 150 * u), R = 6 + 3.5 * row;
        return caster(f).add(fw.scale(-Math.cos(phi) * R)).add(r.scale(Math.sin(phi) * R)).add(0, 2.5 + 4.5 * row + Math.sin(u * Math.PI) * 2, 0);
    }
    private static double hash(int i, int salt) { double h = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453; return h - Math.floor(h); }

    /** The treasury behind the caster: its portals open in a ripple at the summon, each sword slides half out pointing ahead; in the rain they fire,
     *  one after another, straight at the field in front, a new sword sliding out behind each shot; they close as the swords gather (A6). */
    static void treasury(Emit e, Frame f, Ground ground, double out) {
        if (!e.swords()) return;
        double t = f.age() - BANG, c = f.attackAge();
        if (t < 0) return;
        double close = c < 0 ? 1 : 1 - smooth((c - A6) / 10);
        if (close <= 0) return;
        double y = Math.toRadians(f.yaw());
        Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y)), r = new Vec3(-fw.z, 0, fw.x);
        Vec3 aim = c >= 0 && f.finisher() != null ? f.finisher() : caster(f).add(fw.scale(60)).add(0, 4, 0);
        for (int i = 0; i < TREASURY; i++) {
            Vec3 p = treasuryPortal(f, i);
            double open = smooth((t - 1 - i * .2) / 5) * close * out;
            if (open <= 0) continue;
            Vec3 dir = aim.subtract(p).normalize();
            double len = 3.4;
            portal(e, p, dir, 1.4 * open, open, t * .05 + i, Math.min(1, (t - 1 - i * .2) / 8));
            double held = smooth((t - 4 - i * .2) / 8) * .55;
            int P = 14, ph = (i * 5) % P;
            double s = c - A2 - ph;
            if (c < A2 || s < 0 || c >= A6) { shown(e, p, dir, len, open, 0, held); continue; }
            double cyc = s % P, F = 7;
            if (cyc < F) {
                // In flight to a point in the field round the aim, then a spark where it lands.
                Vec3 spot = aim.add(r.scale((hash(i, (int) (s / P)) - .5) * 50)).add(fw.scale((hash(i, (int) (s / P) + 7) - .5) * 40));
                double gy = ground == null ? spot.y : ground.y(spot.x, spot.z);
                Vec3 target = new Vec3(spot.x, Double.isFinite(gy) ? gy : spot.y, spot.z), d = target.subtract(p);
                double u = cyc / F;
                Vec3 at = p.add(d.scale(u)), fd = d.normalize();
                shown(e, at.subtract(fd.scale(len)), fd, len, open, Math.min(cyc * 8, 20), 1);
            } else shown(e, p, dir, len, open, 0, smooth((cyc - F) / (P - F)) * .55);
        }
    }

    /** The sky of light swords: born in a wave from the centre (B4..B5), lying level and pointing out, then turned point-down by the ripple (B5); in the attack
     *  each falls at its own tick along the rain, and is gone once it reaches the ground (the renderer plants it). */
    static void sky(Emit e, Frame f, Ground ground, double out) {
        if (!e.swords()) return;
        int n = f.skySwords();
        Vec3 rain = rainDir(f.yaw());
        int[] starts = f.attackAge() >= 0 ? fallStarts(n) : null;
        for (int i = 0; i < n && e.room(); i++) {
            double born = skySwordBorn(i, n), a = smooth((f.age() - born) / 8);
            if (a <= 0) continue;
            Vec3 home = skySword(f.anchor(), f.yaw(), f.seed(), i, n, f.radius());
            double c = starts == null ? -1 : f.attackAge() - starts[i];
            if (c < 0) {
                double turn = aimTurn(home, f.anchor(), f.age());
                Vec3 flat = new Vec3(home.x - f.anchor().x, 0, home.z - f.anchor().z);
                flat = flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
                Vec3 dir = flat.scale(1 - turn).add(rain.scale(turn)).normalize();
                Vec3 mid = home.add(0, Math.sin(f.age() * .05 + i) * .3, 0);
                // Each sword comes out of its own small portal (the treasury opening across the sky), which closes behind it.
                double since = f.age() - born, k = smooth(since / 6);
                Vec3 gate = mid.subtract(dir.scale(SKY_SWORD / 2));
                if (since < 14) portal(e, gate, dir, 1.3 * smooth(since / 3), (1 - smooth((since - 6) / 8)) * out, since * .2, since / 10);
                shown(e, gate, dir, SKY_SWORD, out, 0, k);
                continue;
            }
            double land = landing(home, rain, ground, f.anchor().y);
            double h = home.y - land, T = fallTicks(h / -rain.y);
            if (c >= T) continue;
            Vec3 p = home.add(rain.scale(c / T * h / -rain.y));
            sword(e, p.subtract(rain.scale(SKY_SWORD / 2)), rain, SKY_SWORD, out, Math.min(c * 6, 16));
        }
    }
    /** Height of the ground where a sword from {@code home} along {@code rain} comes down. */
    static double landing(Vec3 home, Vec3 rain, Ground ground, double fallback) {
        double guess = fallback, y = fallback;
        for (int k = 0; k < 2; k++) {
            double s = (home.y - guess) / -rain.y;
            y = ground == null ? fallback : ground.y(home.x + rain.x * s, home.z + rain.z * s);
            if (!Double.isFinite(y)) y = fallback;
            guess = y;
        }
        return y;
    }

    /** A sword the server aimed at a creature: it comes down the rain onto the point, then a short burst. */
    static void hit(Emit e, Frame f, Hit h, double now) {
        if (!e.swords() && !e.glow()) return;
        Vec3 rain = rainDir(f.yaw());
        double T = fallTicks(f.anchor().y + TIER_HEIGHTS[2] - h.at().y), c = now - h.tick();
        if (c < 0) return;
        if (c < T) {
            Vec3 p = h.at().subtract(rain.scale((1 - c / T) * T * 6));
            sword(e, p.subtract(rain.scale(SKY_SWORD * .8)), rain, SKY_SWORD * .8, 1, Math.min(c * 6, 16));
        } else if (c < T + 5 && e.glow()) {
            double k = 1 - (c - T) / 5;
            e.sprite(h.at(), 1.6 + (1 - k) * 2, k, CORE, GateAtlas.GLOW);
            e.sprite(h.at(), .8, k, WHITE, GateAtlas.STAR);
        }
    }

    /** A6..F2: the swords left in the air run as golden ribbons round the caster and up into the forming giant sword (reference 12). */
    static void streams(Emit e, Frame f) {
        if (!e.swords() || f.attackAge() < A6) return;
        double c = f.attackAge(), a = smooth((c - A6) / 6) * (1 - smooth((c - F2 + 6) / 6));
        if (a <= 0) return;
        Vec3 from = caster(f).add(0, 1, 0), to = finisherFrom(f.anchor(), f.finisher()).add(0, -20, 0);
        for (int r = 0; r < 7; r++) {
            double t0 = r * Math.PI * 2 / 7;
            Vec3 start = from.add(Math.cos(t0) * 8, -2 + r % 3, Math.sin(t0) * 8);
            Vec3 axis = to.subtract(start), side = axis.cross(UP);
            side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
            for (int j = 0; j < 50 && e.room(); j++) {
                double u = (j / 50.0 + (c - A6) * .025 + r * .13) % 1;
                Vec3 p = path(start, axis, side, u, r), q = path(start, axis, side, Math.min(1, u + .01), r);
                Vec3 d = q.subtract(p);
                if (d.lengthSqr() < 1e-8) continue;
                sword(e, p, d.normalize(), 2.2, a * Math.sin(Math.PI * u), 0);
            }
        }
    }
    private static Vec3 path(Vec3 start, Vec3 axis, Vec3 side, double u, int r) {
        return start.add(axis.scale(u * u)).add(side.scale(Math.sin(u * Math.PI * 2 + r) * 12 * (1 - u))).add(0, Math.sin(u * 9 + r) * 3 * (1 - u), 0);
    }

    /** Axis of the giant sword (pommel to tip) and where its tip is: high and still while it forms (F1..F2), then falling onto the point by IMPACT, sunk a quarter
     *  of its length into the ground after. */
    static Vec3 giantAxis(Frame f) { return f.finisher().subtract(finisherFrom(f.anchor(), f.finisher())).normalize(); }
    static Vec3 giantTip(Frame f) {
        Vec3 from = finisherFrom(f.anchor(), f.finisher());
        double c = f.attackAge();
        if (c >= IMPACT) return f.finisher().add(giantAxis(f).scale(GIANT_LENGTH * .25 * smooth((c - IMPACT) / 3.0)));
        return lerp(from, f.finisher(), finisherDrop(c));
    }

    static void giant(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (c < F1 || f.finisher() == null) return;
        double form = smooth((c - F1) / (double) (F2 - F1)), gone = 1 - smooth((c - FINISH_TO - END_TICKS + 30) / 30.0);
        double a = form * gone;
        if (a <= 0) return;
        Vec3 axis = giantAxis(f), tip = giantTip(f);
        bigSword(e, tip, axis, GIANT_LENGTH, GIANT_WIDTH, a);
        // Two flanking blades (reference 06) from F2, falling a beat behind on either side.
        double side = smooth((c - F2) / 15.0) * gone;
        if (side > 0) {
            Vec3 lat = axis.cross(UP);
            lat = lat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : lat.normalize();
            for (int s = -1; s <= 1; s += 2) {
                Vec3 ground0 = f.finisher().add(lat.scale(s * FLANK_SIDE));
                double gy = ground == null ? ground0.y : ground.y(ground0.x, ground0.z);
                Vec3 target = new Vec3(ground0.x, Double.isFinite(gy) ? gy : ground0.y, ground0.z);
                Vec3 start = target.subtract(axis.scale(200));
                double drop = c >= IMPACT + 6 ? 1 : finisherDrop(c - 6);
                Vec3 t = lerp(start, target, drop).add(axis.scale(c >= IMPACT + 6 ? FLANK_LENGTH * .3 : 0));
                bigSword(e, t, axis, FLANK_LENGTH, GIANT_WIDTH * .6, side);
            }
        }
    }

    /** A huge pixel-style sword with its tip at {@code tip}: steel blade with a white fuller of light, gold guard, wrapped grip, pommel; body in layer 0,
     *  its glow in layer 1. */
    static void bigSword(Emit e, Vec3 tip, Vec3 axis, double len, double width, double alpha) {
        Vec3 side = axis.cross(tip.subtract(e.eye));
        side = side.lengthSqr() < 1e-8 ? axis.cross(new Vec3(1, 0, 0)) : side;
        side = side.normalize();
        Vec3 face = axis.cross(side).normalize();
        Vec3 guard = tip.subtract(axis.scale(len * .8)), shoulder = tip.subtract(axis.scale(len * .12)), pommel = tip.subtract(axis.scale(len));
        double w = width, t = width * .18;
        if (e.body()) {
            // Blade: two bevels per face so the light catches one edge (fake shading), pointed at the tip.
            Vec3 ws = side.scale(w), wt = face.scale(t);
            e.quad(guard.subtract(ws), guard.add(wt), shoulder.add(wt), shoulder.subtract(side.scale(w * .9)), STEEL, alpha);
            e.quad(guard.add(wt), guard.add(ws), shoulder.add(side.scale(w * .9)), shoulder.add(wt), STEEL_D, alpha);
            e.quad(shoulder.subtract(side.scale(w * .9)), shoulder.add(wt), tip, tip, STEEL, alpha);
            e.quad(shoulder.add(wt), shoulder.add(side.scale(w * .9)), tip, tip, STEEL_D, alpha);
            e.quad(guard.subtract(ws), guard.subtract(wt), shoulder.subtract(wt), shoulder.subtract(side.scale(w * .9)), STEEL_D, alpha);
            e.quad(guard.subtract(wt), guard.add(ws), shoulder.add(side.scale(w * .9)), shoulder.subtract(wt), STEEL, alpha);
            // Guard: a broad gold bar; grip; pommel.
            Vec3 g0 = guard, g1 = guard.subtract(axis.scale(len * .035)), gs = side.scale(w * 2.6);
            e.quad(g0.subtract(gs), g0.add(gs), g1.add(gs), g1.subtract(gs), GOLD, alpha);
            e.quad(g0.subtract(gs).add(face.scale(t * 2)), g0.add(gs).add(face.scale(t * 2)), g1.add(gs).add(face.scale(t * 2)), g1.subtract(gs).add(face.scale(t * 2)), DEEP, alpha);
            Vec3 ps = side.scale(w * .35);
            e.quad(g1.subtract(ps), g1.add(ps), pommel.add(ps), pommel.subtract(ps), DEEP, alpha);
            for (int i = 1; i < 6; i++) {
                Vec3 b = lerp(g1, pommel, i / 6.0), b2 = b.subtract(axis.scale(len * .008));
                e.quad(b.subtract(ps.scale(1.1)), b.add(ps.scale(1.1)), b2.add(ps.scale(1.1)), b2.subtract(ps.scale(1.1)), GOLD, alpha);
            }
            Vec3 pa = pommel.subtract(side.scale(w * .7)), pb = pommel.add(side.scale(w * .7)), pc = pommel.subtract(axis.scale(len * .04));
            e.quad(pa, pb, pc.add(side.scale(w * .4)), pc.subtract(side.scale(w * .4)), GOLD, alpha);
        }
        if (e.glow()) {
            Vec3 fs = side.scale(w * .18);
            e.quad(guard.subtract(fs), guard.add(fs), tip, tip, CORE, .9 * alpha);
            Vec3 gs = side.scale(w * 2.2);
            e.grad(guard.subtract(gs), guard, tip, tip, GOLD, 0, .35 * alpha, .3 * alpha, 0);
            e.grad(guard, guard.add(gs), tip, tip, GOLD, .35 * alpha, 0, 0, .3 * alpha);
            e.sprite(tip, width * 1.2, .8 * alpha, CORE, GateAtlas.GLOW);
            e.sprite(tip, width * .7, alpha, WHITE, GateAtlas.STAR);
        }
    }

    /** 開天 lands: a white flash, a ring of shock running out over the ground, a dome of dust that rises and spreads. */
    static void impact(Emit e, Frame f, Ground ground) {
        if (!e.glow() || f.attackAge() < IMPACT || f.finisher() == null) return;
        double t = f.attackAge() - IMPACT;
        if (t > 80) return;
        Vec3 p = f.finisher();
        e.sprite(p.add(0, 4, 0), 30 + t * 3, Math.max(0, 1 - t / 10), WHITE, GateAtlas.GLOW);
        double r = 6 + 70 * (1 - Math.pow(1 - clamp01(t / 30), 2)), w = 3 + t * .15, a = Math.max(0, 1 - t / 34);
        int segs = 64;
        for (int i = 0; i < segs && a > 0; i++) {
            double t0 = i * Math.PI * 2 / segs, t1 = (i + 1) * Math.PI * 2 / segs;
            Vec3 y = p.add(0, .3, 0);
            e.tex(ring(y, r - w, t0), ring(y, r - w, t1), ring(y, r + w, t1), ring(y, r + w, t0), GateAtlas.RIM, 0, 1, 0, 1, GOLD, a);
        }
        double dome = clamp01(t / 40);
        for (int i = 0; i < 28; i++) {
            double th = i * 2.399, rr = (6 + 22 * dome) * (.4 + .6 * ((i * .37) % 1)), lift = 2 + 16 * dome * ((i * .53) % 1);
            Vec3 q = p.add(Math.cos(th) * rr, lift, Math.sin(th) * rr);
            e.sprite(q, 6 + 14 * dome, .16 * (1 - smooth((t - 20) / 40)), DUST, GateAtlas.SMOKE);
        }
    }

    /** The swords that came down and stayed, standing in the ground; each fades over {@link SwordRainRenderer#PLANTED_FADE} ticks. */
    static int emitPlanted(VertexConsumer v, Matrix4f m, Vec3 eye, List<Planted> planted, double now) {
        Emit e = new Emit(v, m, eye, 2);
        e.premultiplied = true;
        for (Planted p : planted) {
            double age = now - p.tick(), a = (1 - smooth(age / SwordRainRenderer.PLANTED_FADE)) * smooth(age / 2);
            if (a <= 0) continue;
            // Pommel up, a third of the blade in the ground.
            Vec3 base = p.at().subtract(p.dir().scale(p.length() * .66));
            sword(e, base, p.dir(), p.length(), .75 * a, 0);
            if (age < 6) portal(e, p.at().add(0, .05, 0), UP, 1.2, 1 - age / 6, 0, age / 6);
        }
        return e.quads;
    }
}
