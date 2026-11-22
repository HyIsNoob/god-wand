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
    static final double DIAL_HEIGHT = 140, GIANT_LENGTH = 120, GIANT_WIDTH = 9, FLANK_LENGTH = 70, SKY_SWORD = 5, LOD_FAR = 90;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    interface Ground { double y(double x, double z); }

    /** Quad sink: own budget, camera-relative vertices pulled inside the far plane like the Gate's. */
    static final class Emit {
        final VertexConsumer v; final Matrix4f m; final Vec3 eye; final int layer; boolean premultiplied; int quads;
        Emit(VertexConsumer v, Matrix4f m, Vec3 eye, int layer) { this.v = v; this.m = m; this.eye = eye; this.layer = layer; }
        boolean body() { return layer <= 0; }
        boolean glow() { return layer == 1 || layer < 0; }
        boolean swords() { return layer == 2 || layer < 0; }
        /** The storm: dark, alpha-blended, no depth written (its soft puffs overlap). */
        boolean clouds() { return layer == 3 || layer < 0; }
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
    static void sword(Emit e, Vec3 base, Vec3 dir, double len, double alpha, double trail, int variant) { shown(e, base, dir, len, alpha, trail, 1, variant); }

    /** Sword Rain atlas (512x256): the pixel sword (tip at the top), the portal, a soft glow. */
    static final double ATLAS_W = 1024, ATLAS_H = 256;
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
        int col = 64 * Math.floorMod(variant, VARIANTS);
        float u0 = su(col), u1 = su(col + 64), vTip = sv(0), vBase = sv(256 * k);
        e.vertex(a0, 0xFFFFFF, alpha, u0, vBase); e.vertex(a1, 0xFFFFFF, alpha, u1, vBase);
        e.vertex(b1, 0xFFFFFF, alpha, u1, vTip); e.vertex(b0, 0xFFFFFF, alpha, u0, vTip);
        e.quads++;
        if (trail > 0 && e.room()) {
            // A streak behind it, drawn from the white core of the blade.
            Vec3 back = base.subtract(dir.scale(trail)), t = s.scale(len * .04);
            float cu = su(col + 32), cv = sv(120);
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
        double out = out(f);
        if (out <= 0) return 0;
        dial(e, f, out);
        pillar(e, f);
        rise(e, f);
        clouds(e, f, ground);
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
        // It bursts out over the sky at the summon (owner: "the ring in the sky flung out huge"): small and bright, thrown out to its full size.
        double write = smooth((f.age() - BANG) / 3.0), a = write <= 0 ? 0 : out * (.55 + .45 * write);
        if (f.attackAge() >= 0) a *= 1 - smooth((f.attackAge() - A6) / (double) (F1 - A6));
        if (a <= 0) return;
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
    static void summon(Emit e, Frame f) {
        double t = f.age() - BANG;
        if (!e.glow() || t < 0 || t > 30 || f.attackAge() >= 0) return;
        Vec3 c = caster(f).add(0, 1, 0);
        e.sprite(c, 10 + t * 2, Math.max(0, 1 - t / 8), WHITE, GateAtlas.GLOW);
        // The aura bursting off the caster as the arms fly open: rings of wind round them, level and upright.
        for (int i = 0; i < 3; i++) {
            double ti = t - i * 2, rr = 2 + 45 * (1 - Math.pow(1 - clamp01(ti / 14), 2)), aa = Math.max(0, 1 - ti / 14) * .7;
            if (ti < 0) continue;
            ring3(e, c, UP, rr, .25 + ti * .05, aa, CORE);
            ring3(e, c, rainDir(f.yaw()).cross(UP).normalize(), rr * .7, .2 + ti * .04, aa * .6, GOLD);
        }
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
        double a = (f.phase() == 1 ? .4 : 1) * smooth((f.age() - BANG) / 4.0) * (f.attackAge() < 0 ? 1 : 1 - smooth(f.attackAge() / (double) A2)) * .5;
        if (a <= 0) return;
        Vec3 bot = caster(f).add(0, -2, 0), top = f.anchor().add(0, DIAL_HEIGHT, 0);
        Vec3 s = UP.cross(bot.subtract(e.eye));
        if (s.lengthSqr() < 1e-8) return;
        s = s.normalize().scale(3.5);
        e.grad(bot.subtract(s), bot, top, top.subtract(s.scale(2)), CORE, 0, a, a * .6, 0);
        e.grad(bot, bot.add(s), top.add(s.scale(2)), top, CORE, a, 0, 0, a * .6);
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
            portal(e, p, dir, 1.4 * open, .7 * open, t * .05 + i, Math.min(1, (t - 1 - i * .2) / 8));
            double held = smooth((t - 4 - i * .2) / 8) * .55;
            int P = 14, ph = (i * 5) % P;
            double s = c - A2 - ph;
            if (c < A2 || s < 0 || c >= A6) { shown(e, p, dir, len, open, 0, held, i); continue; }
            double cyc = s % P, F = 7;
            if (cyc < F) {
                // In flight to a point in the field round the aim, then a spark where it lands.
                Vec3 spot = aim.add(r.scale((hash(i, (int) (s / P)) - .5) * 50)).add(fw.scale((hash(i, (int) (s / P) + 7) - .5) * 40));
                double gy = ground == null ? spot.y : ground.y(spot.x, spot.z);
                Vec3 target = new Vec3(spot.x, Double.isFinite(gy) ? gy : spot.y, spot.z), d = target.subtract(p);
                double u = cyc / F;
                Vec3 at = p.add(d.scale(u)), fd = d.normalize();
                shown(e, at.subtract(fd.scale(len)), fd, len, open, Math.min(cyc * 8, 20), 1, i);
            } else shown(e, p, dir, len, open, 0, smooth((cyc - F) / (P - F)) * .55, i + 3);
        }
    }

    /** The sky of light swords: their portals open in a wave from the caster, the swords come out and tremble; in the attack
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
                // Its portal opens in the wave from the caster; EMERGE ticks later the sword comes out of it, point first, aimed down the rain, and
                // trembles there (owner's script: "hơi rung rung").
                double since = f.age() - born, k = smooth((since - EMERGE) / 8);
                Vec3 shake = k > 0 ? new Vec3(Math.sin(f.age() * 2.3 + i * 1.7), Math.sin(f.age() * 2.9 + i), Math.cos(f.age() * 2.1 + i * .7)).scale(.06 * k) : Vec3.ZERO;
                portal(e, home, rain, 2.3 * smooth(since / 4), smooth(since / 3) * out, since * .1 + i, since / 10);
                shown(e, home.add(shake), rain, SKY_SWORD, out, 0, k, i);
                continue;
            }
            if (c < 8) portal(e, home, rain, 2.3, (1 - c / 8) * out, f.age() * .1 + i, 0);
            double land = landing(home, rain, ground, f.anchor().y);
            double h = home.y - land, T = fallTicks(h / -rain.y);
            if (c >= T) continue;
            Vec3 p = home.add(rain.scale(c / T * h / -rain.y));
            sword(e, p.subtract(rain.scale(SKY_SWORD / 2)), rain, SKY_SWORD, out, Math.min(c * 6, 16), i);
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

    /** The way a sword aimed at a creature travels (owner, 2026-11-22: in the close-up they strike from every side, not only from above): a direction
     *  from the hit's own hash, all round the horizon and 12..70 degrees down. */
    static Vec3 hitDir(Vec3 at, long tick) {
        double h1 = hash((int) (tick * 31 + Math.floor(at.x * 3)), 3), h2 = hash((int) (tick * 17 + Math.floor(at.z * 5)), 9);
        double az = h1 * Math.PI * 2, el = Math.toRadians(12 + 58 * h2);
        return new Vec3(Math.cos(el) * Math.cos(az), -Math.sin(el), Math.cos(el) * Math.sin(az));
    }
    static final double HIT_SPEED = 9;

    /** A sword the server aimed at a creature: it flies in from its own direction onto the point, then a burst and sparks. */
    static void hit(Emit e, Frame f, Hit h, double now) {
        Vec3 dir = hitDir(h.at(), h.tick());
        double T = fallTicks(f.anchor().y + TIER_HEIGHTS[2] - h.at().y), c = now - h.tick();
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
                sword(e, p, d.normalize(), 2.2, a * Math.sin(Math.PI * u), 0, j + r);
            }
        }
    }
    private static Vec3 path(Vec3 start, Vec3 axis, Vec3 side, double u, int r) {
        return start.add(axis.scale(u * u)).add(side.scale(Math.sin(u * Math.PI * 2 + r) * 12 * (1 - u))).add(0, Math.sin(u * 9 + r) * 3 * (1 - u), 0);
    }

    /** Axis of 開天's blades (pommel to tip): from high over the caster's side down onto the point. */
    static Vec3 giantAxis(Frame f) { return f.finisher().subtract(finisherFrom(f.anchor(), f.finisher())).normalize(); }
    /** Ground under blade {@code k} (0 the middle, 1 left, 2 right). */
    static Vec3 bladeGround(Frame f, int k, Ground ground) {
        Vec3 p = bladePoint(f.anchor(), f.finisher(), k);
        if (k == 0 || ground == null) return p;
        double gy = ground.y(p.x, p.z);
        return Double.isFinite(gy) ? new Vec3(p.x, gy, p.z) : p;
    }
    /** Tip of blade {@code k}: hanging high while 開天 forms, falling onto its point by its own impact, then sunk a quarter of its length. */
    static Vec3 bladeTip(Frame f, int k, Ground ground) {
        Vec3 target = bladeGround(f, k, ground), axis = giantAxis(f);
        double len = k == 0 ? GIANT_LENGTH : FLANK_LENGTH, c = f.attackAge();
        if (c >= IMPACTS[k]) return target.add(axis.scale(len * .25 * smooth((c - IMPACTS[k]) / 3.0)));
        Vec3 from = k == 0 ? finisherFrom(f.anchor(), f.finisher()) : target.subtract(axis.scale(200));
        return lerp(from, target, bladeDrop(c, k));
    }
    static Vec3 giantTip(Frame f) { return bladeTip(f, 0, null); }

    /** 開天: the middle blade forms in the torn sky (F1..F2) and falls first; the two flanks appear beside it and land one after the other. */
    static void giant(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (c < F1 || f.finisher() == null) return;
        double gone = 1 - smooth((c - FINISH_TO - END_TICKS + 25) / 25.0);
        Vec3 axis = giantAxis(f);
        for (int k = 0; k < 3; k++) {
            double a = (k == 0 ? smooth((c - F1) / (double) (F2 - F1)) : smooth((c - F2) / 15.0)) * gone;
            if (a <= 0) continue;
            Vec3 tip = bladeTip(f, k, ground);
            double w = GIANT_WIDTH * DESIGNS[k].width();
            bigSword(e, tip, axis, k == 0 ? GIANT_LENGTH : FLANK_LENGTH, w, a, f.age(), lateral(f), DESIGNS[k]);
            double drop = bladeDrop(c, k);
            if (c < IMPACTS[k] && drop > .02) shockRings(e, tip, axis, w, drop, c);
        }
    }

    /** Rings of torn air peeled off a blade as it falls, more of them and brighter the faster it goes. */
    static void shockRings(Emit e, Vec3 tip, Vec3 axis, double w, double drop, double c) {
        if (!e.glow()) return;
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

    /** One of the three giant swords (owner: three different swords): blade steel lit and in shade, guard metal, gem, grip, the colour its edges and fuller
     *  glow, how wide it is (of {@link #GIANT_WIDTH}), how far its guard reaches (in widths), and whether the guard has wings. */
    record Design(int steel, int steelDark, int metal, int gem, int grip, int edge, double width, double guard, boolean wings) {}
    static final Design[] DESIGNS = {
            // The middle: a broad bright blade, gold winged guard, a red gem.
            new Design(STEEL, 0xD8D0BC, GOLD, 0xFF5A32, DEEP, CORE, 1, 2.3, true),
            // Left: a slender pale blade, a plain jade-set guard, jade light.
            new Design(0xE4ECF2, 0xB9C6D2, 0xC9D6DE, 0x5FE0B0, 0x2E4A44, 0xC8FFEE, .55, 1.6, false),
            // Right: a dark blade with crimson edges, a wide swept guard, a red gem.
            new Design(0x6E6474, 0x4A4250, 0xB8862E, 0xFF2A1A, 0x3A1E14, 0xFF7A4A, .72, 2.6, true)};
    /** Horizontal unit across the line from the caster to the point: the giant blades turn their broad faces to the caster. */
    static Vec3 lateral(Frame f) {
        Vec3 d = new Vec3(f.finisher().x - f.anchor().x, 0, f.finisher().z - f.anchor().z);
        return d.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : new Vec3(-d.z, 0, d.x).normalize();
    }

    /** The storm over the target (A5 on): dark churning cloud between CLOUD_BASE and CLOUD_TOP, flickering with lightning; each giant blade tears a hole
     *  through it as it passes and a flash goes off in the cloud (owner: from the clouds, through them, lightning flashing). */
    static void clouds(Emit e, Frame f, Ground ground) {
        double c = f.attackAge();
        if (c < A5 - 10 || f.finisher() == null) return;
        double on = smooth((c - A5 + 10) / 20) * (1 - smooth((c - FINISH_TO) / (END_TICKS - 5.0)));
        if (on <= 0) return;
        Vec3 p = f.finisher();
        if (e.clouds()) {
            for (int i = 0; i < 90; i++) {
                double th = i * 2.399 + c * .004 * (i % 2 == 0 ? 1 : -1), r = 85 * Math.sqrt(hash(i, 61)), y = CLOUD_BASE + (CLOUD_TOP - CLOUD_BASE) * hash(i, 62);
                Vec3 q = p.add(Math.cos(th) * r, y, Math.sin(th) * r);
                // Blown open round each blade that has gone through.
                for (int k = 0; k < IMPACTS.length; k++) {
                    double through = c - (IMPACTS[k] - (k == 0 ? 7 : 4));
                    if (through < 0) continue;
                    Vec3 b = bladePoint(f.anchor(), p, k);
                    Vec3 off = new Vec3(q.x - b.x, 0, q.z - b.z);
                    double d = off.length(), hole = (k == 0 ? 22 : 14) * (1 - Math.exp(-through / 6));
                    if (d < hole && d > 1e-6) q = q.add(off.scale((hole - d) / d));
                }
                double shade = .55 + .45 * hash(i, 63);
                int col = ((int) (58 * shade) << 16) | ((int) (54 * shade) << 8) | (int) (66 * shade);
                e.sprite(q, 16 + 12 * hash(i, 64), .8 * on, col, GateAtlas.CLOUD);
            }
        }
        if (e.glow()) {
            // Lightning: now and then a flash inside the cloud lights a patch of it from within, and a jagged bolt runs through it.
            for (int n = 0; n < 3; n++) {
                int tick = (int) Math.floor(c) - n;
                if (hash(tick, 70 + n) < .72) continue;
                double fade = 1 - (c - tick) / 3;
                if (fade <= 0) continue;
                double th = hash(tick, 71) * Math.PI * 2, r = 60 * Math.sqrt(hash(tick, 72));
                Vec3 at = p.add(Math.cos(th) * r, (CLOUD_BASE + CLOUD_TOP) / 2, Math.sin(th) * r);
                e.sprite(at, 30, .55 * fade * on, 0xFFF0D0, GateAtlas.GLOW);
                Vec3 prev = at;
                for (int s = 1; s <= 6; s++) {
                    Vec3 next = at.add((hash(tick * 7 + s, 73) - .5) * 30, (hash(tick * 7 + s, 74) - .5) * 10, (hash(tick * 7 + s, 75) - .5) * 30);
                    Vec3 w = next.subtract(prev).cross(prev.subtract(e.eye));
                    if (w.lengthSqr() > 1e-8) { w = w.normalize().scale(.35); e.quad(prev.subtract(w), prev.add(w), next.add(w), next.subtract(w), WHITE, fade * on); }
                    prev = next;
                }
            }
            // A blade tearing through: the cloud lights up gold round the hole.
            for (int k = 0; k < IMPACTS.length; k++) {
                double through = c - (IMPACTS[k] - (k == 0 ? 7 : 4));
                if (through < 0 || through > 14) continue;
                Vec3 b = bladePoint(f.anchor(), p, k).add(0, CLOUD_BASE + 8, 0);
                e.sprite(b, (k == 0 ? 50 : 32) * (1 + through / 10), (1 - through / 14) * on, CORE, GateAtlas.GLOW);
            }
        }
    }

    private static final Vec3 LIGHT = new Vec3(-.4, .8, -.45).normalize();

    static final int GEM = 0xFF5A32;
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

    /** One of 開天's huge swords, tip at {@code tip} (owner, 2026-11-22: "it is huge, so it must be made with great care"). Body (layer 0): a diamond-section
     *  steel blade that tapers to the point, each of its four bevels lit on its own; a broad gold guard with wings swept up toward the blade and a gem; a grip
     *  bound in gold; a heavy pommel. Light (layer 1): bright edges, a fuller of light with runes running down it, an aura round the blade, the tip's glint. */
    static void bigSword(Emit e, Vec3 tip, Vec3 axis, double len, double width, double alpha, double age, Vec3 lateral, Design d) {
        Vec3 side = lateral;
        Vec3 face = side.cross(axis).normalize();
        Vec3 guard = tip.subtract(axis.scale(len * .78)), shoulder = tip.subtract(axis.scale(len * .14)), pommel = tip.subtract(axis.scale(len));
        double w = width, t = width * .22;
        Vec3[] ring = {side.scale(-w), face.scale(t), side.scale(w), face.scale(-t)};
        if (e.body()) {
            for (int i = 0; i < 4; i++) {
                Vec3 p = ring[i], q = ring[(i + 1) % 4];
                Vec3 n = q.subtract(p).cross(axis);
                if (n.dot(p.add(q)) < 0) n = n.scale(-1);
                int col = lit(i % 2 == 0 ? d.steel() : d.steelDark(), n.normalize(), .3);
                e.quad(guard.add(p), guard.add(q), shoulder.add(q.scale(.94)), shoulder.add(p.scale(.94)), col, alpha);
                e.quad(shoulder.add(p.scale(.94)), shoulder.add(q.scale(.94)), tip, tip, col, alpha);
            }
            Vec3 g = guard.subtract(axis.scale(len * .02));
            box(e, g, side.scale(w * d.guard()), axis.scale(len * .022), face.scale(t * 2.2), d.metal(), alpha);
            for (int s = -1; s <= 1 && d.wings(); s += 2) {
                Vec3 wd = side.scale(s).add(axis.scale(1.1)).normalize();
                Vec3 c = g.add(side.scale(s * w * d.guard() * 1.08)).add(wd.scale(w * .7));
                box(e, c, wd.scale(w * .85), face.scale(t * 1.7), wd.cross(face).normalize().scale(w * .2), d.metal(), alpha);
            }
            box(e, g.add(face.scale(t * 2.3)), side.scale(w * .35), axis.scale(len * .018), face.scale(t * .4), d.gem(), alpha);
            box(e, g.add(face.scale(-t * 2.3)), side.scale(w * .35), axis.scale(len * .018), face.scale(t * .4), d.gem(), alpha);
            Vec3 gripTop = g.subtract(axis.scale(len * .022)), mid = gripTop.add(pommel).scale(.5);
            double half = gripTop.distanceTo(pommel) / 2;
            box(e, mid, side.scale(w * .3), axis.scale(half), face.scale(w * .3), d.grip(), alpha);
            for (int i = 1; i < 7; i++) box(e, lerp(gripTop, pommel, i / 7.0), side.scale(w * .34), axis.scale(len * .006), face.scale(w * .34), d.metal(), alpha);
            box(e, pommel, side.scale(w * .62), axis.scale(len * .028), face.scale(w * .62), d.metal(), alpha);
        }
        if (e.glow()) {
            Vec3 es = side.scale(w * .06);
            for (int s = -1; s <= 1; s += 2) {
                Vec3 edge = guard.add(side.scale(s * w * .98));
                e.quad(edge.subtract(es), edge.add(es), shoulder.add(side.scale(s * w * .92)).add(es), tip, d.edge(), .55 * alpha);
            }
            Vec3 fs = side.scale(w * .14), lift = face.scale(t * 1.02);
            e.quad(guard.add(lift).subtract(fs), guard.add(lift).add(fs), shoulder.add(lift).add(fs.scale(.6)), shoulder.add(lift).subtract(fs.scale(.6)), d.edge(), .9 * alpha);
            for (int i = 0; i < 10; i++) {
                double u = (i + .5) / 10, pulse = .5 + .5 * Math.sin(age * .4 - i * .9);
                e.sprite(lerp(guard, shoulder, u).add(lift.scale(1.05)), w * .32, alpha * pulse, d.edge(), GateAtlas.STAR);
            }
            Vec3 aura = axis.cross(guard.add(tip).scale(.5).subtract(e.eye));
            if (aura.lengthSqr() > 1e-8) {
                Vec3 gs = aura.normalize().scale(w * 2.6);
                e.grad(guard.subtract(gs), guard, tip, tip, GOLD, 0, .3 * alpha, .25 * alpha, 0);
                e.grad(guard, guard.add(gs), tip, tip, GOLD, .3 * alpha, 0, 0, .25 * alpha);
            }
            e.sprite(guard.subtract(axis.scale(len * .02)).add(face.scale(t * 2.6)), w * .9, .8 * alpha, d.gem(), GateAtlas.GLOW);
            e.sprite(tip, width * 1.3, .8 * alpha, CORE, GateAtlas.GLOW);
        }
    }

    /** Each blade of 開天 lands with its own blast (owner, 2026-11-22): a white flash, a shaft of light up into the sky, a heavy ring of gold and a fast thin
     *  one over the ground, glowing cracks that cool slowly, sparks and embers thrown out and falling back, a dome of dust. The flanks at two thirds of it. */
    static void impact(Emit e, Frame f, Ground ground) {
        if (!e.glow() || f.finisher() == null) return;
        for (int k = 0; k < 3; k++) {
            double t = f.attackAge() - IMPACTS[k];
            if (t < 0 || t > 90) continue;
            double s = k == 0 ? 1 : .65;
            Vec3 p = bladeGround(f, k, ground);
            e.sprite(p.add(0, 4 * s, 0), (30 + t * 3) * s, Math.max(0, 1 - t / 10), WHITE, GateAtlas.GLOW);
            double sh = Math.max(0, 1 - t / 25);
            Vec3 across = UP.cross(p.subtract(e.eye));
            if (sh > 0 && across.lengthSqr() > 1e-6) {
                Vec3 top = p.add(0, 170 * s, 0), sw = across.normalize().scale(6 * s * (1 + t * .06));
                e.grad(p.subtract(sw), p, top, top.subtract(sw.scale(.3)), CORE, 0, sh, 0, 0);
                e.grad(p, p.add(sw), top.add(sw.scale(.3)), top, CORE, sh, 0, 0, 0);
            }
            double r = (6 + 70 * (1 - Math.pow(1 - clamp01(t / 30), 2))) * s;
            ring3(e, p.add(0, .3, 0), UP, r, (3 + t * .15) * s, Math.max(0, 1 - t / 34), GOLD);
            ring3(e, p.add(0, .5, 0), UP, (10 + 120 * clamp01(t / 20)) * s, 1.2 * s, Math.max(0, 1 - t / 20) * .8, CORE);
            double heat = Math.max(0, 1 - t / 90) * smooth(t / 3);
            for (int i = 0; i < 14 && heat > 0; i++) {
                double az = i * Math.PI * 2 / 14 + hash(i, 40 + k), L = (12 + 26 * hash(i, 41 + k)) * s * smooth(t / 6);
                Vec3 d = new Vec3(Math.cos(az), 0, Math.sin(az)), n = new Vec3(-d.z, 0, d.x).scale(.35 * s);
                Vec3 a0 = p.add(0, .15, 0), a1 = a0.add(d.scale(L * .5)).add(n.scale((hash(i, 42 + k) - .5) * 8)), a2 = a0.add(d.scale(L));
                e.quad(a0.subtract(n), a0.add(n), a1.add(n.scale(.6)), a1.subtract(n.scale(.6)), GOLD, heat);
                e.quad(a1.subtract(n.scale(.6)), a1.add(n.scale(.6)), a2, a2, GOLD, heat * .8);
            }
            for (int i = 0; i < 80; i++) {
                boolean spark = i % 2 == 0;
                double life = spark ? 1 - t / 28 : 1 - t / 60;
                if (life <= 0) continue;
                double az = hash(i, 31 + k) * Math.PI * 2, up = .4 + hash(i, 32 + k) * 1.2, sp = (1.2 + hash(i, 33 + k) * 2.6) * s, tt = t * .9;
                Vec3 q = p.add(Math.cos(az) * sp * tt, up * sp * tt - .045 * tt * tt, Math.sin(az) * sp * tt);
                if (q.y < p.y - .5) continue;
                e.sprite(q, spark ? .35 * s : .6 * s, life, spark ? CORE : 0xFF8A2A, spark ? GateAtlas.STAR : GateAtlas.GLOW);
            }
            double dome = clamp01(t / 40);
            for (int i = 0; i < 28; i++) {
                double th = i * 2.399, rr = (6 + 22 * dome) * (.4 + .6 * ((i * .37) % 1)) * s, lift = (2 + 16 * dome * ((i * .53) % 1)) * s;
                e.sprite(p.add(Math.cos(th) * rr, lift, Math.sin(th) * rr), (6 + 14 * dome) * s, .16 * (1 - smooth((t - 20) / 40)), DUST, GateAtlas.SMOKE);
            }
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
            sword(e, base, p.dir(), p.length(), .75 * a, 0, (int) Math.abs(Math.floor(p.at().x * 7 + p.at().z * 13)));
            if (age < 6) portal(e, p.at().add(0, .05, 0), UP, 1.2, 1 - age / 6, 0, age / 6);
        }
        return e.quads;
    }
}
