package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import java.util.HashMap;
import java.util.Map;

import java.util.List;

import static net.godwand.skill.IceDomainSequence.*;

/**
 * Pure geometry for Ice Domain, built into a {@link GateDraw.Record} once per frame.
 * World-scale pieces: the giant snowflake carved into the ground (refs MUST-shot2), the frost wave wall, crystal fields and ice flowers
 * over the whole domain, glowing frost mist, the ice column bursting into a spiky crown of glitter (MUST-shot5), the tall spike left in
 * the middle (MUST-shot6). Near the camera: glossy glaze, icicles, sparkle, falling glitter. Around entities: faceted crystal shells and
 * shatter bursts. Around the caster: frost blooming in their footsteps.
 * Palette: cold night, pale cyan to white light with white cores; nothing warm.
 */
final class IceDomainDraw {
    private IceDomainDraw() {}

    interface Ground { double y(double x, double z); }

    /** The material quads (the ice effects of the VFX shader) for this frame, set by the renderer; null in tests, where they are skipped. */
    static IceFx FX;
    /** {@code age}: ticks since this entity froze; {@code thawProgress}: 0 fresh .. 1 about to break free. */
    record ShellBox(Vec3 feet, double width, double height, double thawProgress, double age) {
        ShellBox(Vec3 feet, double width, double height, double thawProgress) { this(feet, width, height, thawProgress, 20.0); }
    }
    record ShatterState(Vec3 pos, double age) {}
    /** One footprint of the caster's frost: where, and how many ticks ago. */
    record Step(Vec3 pos, double age) {}

    /** Crystal fields are drawn this far from the camera. */
    static final double FIELD_RANGE = 176.0;
    static final double COLUMN_HEIGHT = 64.0, CROWN_RADIUS = 56.0, FLAKE_RADIUS = 42.0;

    // (owner, 2026-12-04) the palette measured from docs/refs/ice-domain: steel slate blue, low saturation.
    // (owner, 2026-12-07: "hơi đơn màu", the white and pale blue layers all as bright as each other and running together) more depth:
    // deep ice blue and indigo for the roots, the back layers and the dark; a fresh ice cyan for the lines of energy and the middle
    // ground; mist and background no longer white, pure white kept for the hottest cores and the sharp cut edges.
    // Restore point before this pass: git tag ice-palette-before.
    static final int WHITE = 0xFFFFFF, ICE_BRIGHT = 0xBFEAFB, ICE_CYAN = 0x6CCFF0, ICE_EDGE = 0x4A74B0, ICE_DEEP = 0x1E3566, ICE_MIST = 0x8FA9CF;
    /** The darkest root of a crystal, where it meets the ground. */
    static final int ICE_ROOT = 0x14234A;
    /** The lily's gradient (ref MUST-lily-bloom): white-cyan heart, sky blue, cornflower, violet at the edges and tips. */
    static final int LILY_CORE = 0xE8F1FA, LILY_SKY = 0x6B9AD6, LILY_BLUE = 0x3A5D9C, LILY_VIOLET = 0x8592D0;   // (owner, 2026-12-06: "màu sắc hài hòa hơn") a lavender kept inside the slate blues
    /** The petals' own gradient: crystal, pale and bright (owner, 2026-12-03: the lily read too deep; light blue, sparkling). */
    /** The crystal stem's extra shades (owner, 2026-12-06, refs stem-crystal-ref-*): turquoise and a deep sapphire among the pale blues. */
    static final int STEM_TURQ = 0x6CC6DE, STEM_DEEP = 0x3D68A8;
    static final int CRYS_CORE = 0xF2F7FC, CRYS_PALE = 0xA6CBEE, CRYS_SKY = 0x5F88C6, CRYS_TIP = 0x8E9CDA;
    /** Fog is mid-tone blue-grey, not pale: stacked pale mist built up to a white disc (owner, 2026-12-04, ref: an ice cavern in blue haze). */
    static final int FOG_LOW = 0x22325A, FOG_WALL = 0x34507E, FOG_HAZE = 0x2C4270;
    private static final double TAU = Math.PI * 2.0;

    static double clamp01(double x) { return Math.max(0.0, Math.min(1.0, x)); }
    static double smooth(double x) { x = clamp01(x); return x * x * (3.0 - 2.0 * x); }
    static double easeOut(double x) { x = clamp01(x); return 1.0 - (1.0 - x) * (1.0 - x) * (1.0 - x); }
    static double hash01(int a, int b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static void syncQuads(GateDraw.Ctx ctx) {
        if (ctx.rec != null) ctx.rec.quads[ctx.rec.cur] = ctx.quads;
    }

    private static double groundY(Ground g, double x, double z, double fallback) {
        double y = g == null ? Double.NaN : g.y(x, z);
        return Double.isNaN(y) ? fallback : y;
    }

    /** Emits the whole Ice Domain scene for one cast. */
    static void emitScene(GateDraw.Ctx ctx, IceDomainCinematic.CastState state, double age, double endAge,
                          List<ShellBox> shells, List<ShatterState> shatters, Ground ground) {
        emitScene(ctx, state, age, endAge, shells, shatters, ground, null, List.of());
    }

    static void emitScene(GateDraw.Ctx ctx, IceDomainCinematic.CastState state, double age, double endAge,
                          List<ShellBox> shells, List<ShatterState> shatters, Ground ground, Vec3 caster, List<Step> steps) {
        if (state == null || age < 0.0) return;
        double fade = endAge < 0.0 ? 1.0 : 1.0 - smooth((endAge - THAW_FRONT_TICKS * 0.6) / (THAW_FRONT_TICKS * 0.5));
        if (fade <= 0.005) return;
        ctx.fade = 1.0;
        ctx.nearMin = 0.6;
        ctx.nearMax = 2.5;
        double radius = state.radiusBlocks();
        double front = endAge < 0.0 ? radius : thawFront(endAge, radius);
        Vec3 site = state.castSite();

        emitSnowflake(ctx, site, age, front, ground);
        if (age >= WAVE_START - 2) {
            emitWaveFront(ctx, site, state.radiusBlocks(), age, ground);
            emitShocks(ctx, site, state.radiusBlocks(), age, ground);
            emitFields(ctx, state, age, front, ground);
            emitMist(ctx, state, age, front, ground);
        }
        emitWhirl(ctx, state, age, endAge, front);
        if (age >= WAVE_START - 2) emitSpikes(ctx, state, age, front, ground);
        if (age >= WAVE_START) emitHaze(ctx, state, age, front, ground);
        if (age >= WAVE_START) emitEtchings(ctx, state, age, front, ground);
        emitColumnAndCrown(ctx, site, age, front, state.yaw(), ground);
        emitSky(ctx, state, age, endAge);
        if (age >= WAVE_START) emitVeins(ctx, state, age, front, ground);
        // (owner, 2026-12-04: pale panels and icicles popped in on the spikes up close and vanished further off) no near-camera glaze.
        if (age >= 30) emitGlitterFall(ctx, state, age, front);
        if (endAge >= 0.0) emitThawFront(ctx, state, endAge, front, ground);
        if (steps != null) for (Step s : steps) emitStep(ctx, s, ground);
        if (shells != null) for (ShellBox box : shells) emitShell(ctx, box, age);
        if (shatters != null) for (ShatterState sh : shatters) emitShatter(ctx, sh);
        syncQuads(ctx);
    }

    // ---------------------------------------------------------------- primitives

    /** A flat ribbon of light from {@code a} to {@code b}, facing up (cracks, frost lines, hex frames). */
    private static void ribbon(GateDraw.Ctx c, Vec3 a, Vec3 b, double half, int color, double a0, double a1) {
        Vec3 d = b.subtract(a);
        Vec3 side = new Vec3(-d.z, 0, d.x);
        if (side.lengthSqr() < 1e-9) return;
        side = side.normalize().scale(half);
        GateDraw.gradient(c, a.subtract(side), a.add(side), b.add(side), b.subtract(side), color, a0, a0, a1, a1);
    }

    /** A pointed crystal along {@code dir} (unit), four facets, light on one side and deep on the other. */
    /**
     * A shard of solid ice (after r117: the slash's blades read as paper cut-outs, every one the same flat pale): five uneven faces round
     * its own roll, each shaded by a cold key light from above - deep indigo where it turns away, a lit cyan facing it, white at the
     * point - so it has a body; {@code seed} gives it its own cross-section.
     */
    /** A mote of frost in the air (after r117: every sparkle was the one white star): every third a small turning snowflake, the
     *  rest stars of their own size twinkling each on its own beat. */
    static void mote(GateDraw.Ctx c, Vec3 p, double size, double alpha, int color, int i, double t) {
        if (i % 3 == 0) GateDraw.sprite(c, p, size * 1.7, alpha * 0.9, color, GateAtlas.FLAKE, i * 0.7 + t * (0.01 + 0.02 * hash01(i, 1621)));
        else GateDraw.sprite(c, p, size * (0.7 + 0.6 * hash01(i, 1622)), alpha * (0.55 + 0.45 * Math.sin(t * (0.25 + 0.3 * hash01(i, 1623)) + i * 1.7)),
                color, GateAtlas.STAR, i);
    }

    static void solidShard(GateDraw.Ctx c, Vec3 base, Vec3 dir, double len, double halfW, double alpha, int seed) {
        if (len <= 0.03 || alpha <= 0.01 || !c.body()) return;
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        Vec3 tip = base.add(dir.scale(len));
        int n = 5;
        Vec3[] ring = new Vec3[n];
        double roll = hash01(seed, 1601) * TAU;
        for (int i = 0; i < n; i++) {
            double a = roll + (i + 0.3 * hash01(seed + i, 1602)) * TAU / n, w = halfW * (0.65 + 0.6 * hash01(seed + i, 1603));
            ring[i] = base.add(u.scale(Math.cos(a) * w)).add(v.scale(Math.sin(a) * w));
        }
        Vec3 key = new Vec3(0.35, 0.85, 0.4).normalize();
        for (int i = 0; i < n; i++) {
            Vec3 a = ring[i], b = ring[(i + 1) % n];
            Vec3 nrm = b.subtract(a).cross(tip.subtract(a)).normalize();
            if (nrm.dot(a.subtract(base)) < 0) nrm = nrm.scale(-1);
            double lit = clamp01(0.5 + 0.5 * nrm.dot(key));
            int foot = mix(0x0E1A3C, 0x2F5FA8, lit), top = mix(0x3A78C4, lit > 0.7 ? WHITE : 0x9FE6FF, lit);
            GateDraw.shaded(c, new Vec3[]{a, b, tip, tip}, new int[]{foot, foot, top, top},
                    new double[]{alpha * 0.95, alpha * 0.95, alpha, alpha}, null, 0, 1, 0, 1);
        }
    }

    static void spike(GateDraw.Ctx c, Vec3 base, Vec3 dir, double len, double halfW, double alpha) {
        if (len <= 0.03 || alpha <= 0.01 || !c.body()) return;
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize().scale(halfW);
        Vec3 v = dir.cross(u).normalize().scale(halfW);
        Vec3 tip = base.add(dir.scale(len));
        Vec3[] ring = {base.add(u), base.add(v), base.subtract(u), base.subtract(v)};
        int[] lit = {ICE_BRIGHT, WHITE, ICE_CYAN, ICE_EDGE};
        int[] dark = {ICE_DEEP, ICE_EDGE, ICE_ROOT, ICE_ROOT};   // (palette pass) deep at the root, so the lit points stand out
        for (int i = 0; i < 4; i++) {
            GateDraw.shaded(c, new Vec3[]{ring[i], ring[(i + 1) & 3], tip, tip}, new int[]{dark[i], dark[(i + 1) & 3], lit[i], lit[i]},
                    new double[]{alpha * 0.62, alpha * 0.62, alpha * 0.95, alpha * 0.95}, null, 0, 1, 0, 1);
        }
    }

    /** A hexagonal crystal standing on {@code base}: prism body then a pointed cap, leaning by (leanX, leanZ) per block of height. */
    static void spire(GateDraw.Ctx c, Vec3 base, double r, double height, int sides, double leanX, double leanZ, double alpha, double roll) {
        if (height <= 0.05 || alpha <= 0.01) return;
        double capAt = height * 0.74;
        Vec3 mid = base.add(leanX * capAt, capAt, leanZ * capAt);
        Vec3 tip = base.add(leanX * height, height, leanZ * height);
        if (c.glow()) {
            // Light caught inside the crystal: its lit faces glow up toward the tip, a sharp glint on the point.
            for (int i = 0; i < sides; i++) {
                double a0 = roll + i * TAU / sides, a1 = roll + (i + 1) * TAU / sides;
                double lit = 0.5 + 0.5 * Math.cos((a0 + a1) * 0.5 - 0.8);
                if (lit < 0.55) continue;
                Vec3 b0 = base.add(Math.cos(a0) * r, 0, Math.sin(a0) * r), b1 = base.add(Math.cos(a1) * r, 0, Math.sin(a1) * r);
                Vec3 m0 = mid.add(Math.cos(a0) * r * 0.86, 0, Math.sin(a0) * r * 0.86), m1 = mid.add(Math.cos(a1) * r * 0.86, 0, Math.sin(a1) * r * 0.86);
                double k = alpha * 0.3 * (lit - 0.5) * 2.0;
                GateDraw.gradient(c, b0, b1, m1, m0, ICE_CYAN, k * 0.2, k * 0.2, k, k);
            }
            if (height > 1.2) GateDraw.sprite(c, tip, 0.25 + height * 0.06, alpha * 0.7, WHITE, GateAtlas.STAR, roll);
            return;
        }
        if (!c.body()) return;
        for (int i = 0; i < sides; i++) {
            double a0 = roll + i * TAU / sides, a1 = roll + (i + 1) * TAU / sides;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            // Light from one side: facets facing it are near white, the far side deep cyan (reads as faceted, not flat).
            double lit = 0.5 + 0.5 * Math.cos((a0 + a1) * 0.5 - 0.8);
            int top = lit > 0.6 ? WHITE : lit > 0.3 ? ICE_BRIGHT : ICE_CYAN;
            int bot = lit > 0.6 ? ICE_CYAN : lit > 0.3 ? ICE_EDGE : ICE_DEEP;
            Vec3 b0 = base.add(c0 * r, 0, s0 * r), b1 = base.add(c1 * r, 0, s1 * r);
            Vec3 m0 = mid.add(c0 * r * 0.86, 0, s0 * r * 0.86), m1 = mid.add(c1 * r * 0.86, 0, s1 * r * 0.86);
            double k = alpha * (0.3 + 0.32 * lit);
            GateDraw.shaded(c, new Vec3[]{b0, b1, m1, m0}, new int[]{bot, bot, top, top}, new double[]{k * 0.7, k * 0.7, k, k}, null, 0, 1, 0, 1);
            GateDraw.shaded(c, new Vec3[]{m0, m1, tip, tip}, new int[]{top, top, WHITE, WHITE}, new double[]{k, k, k, k}, null, 0, 1, 0, 1);
        }
    }

    /**
     * Light laid on the blocks in the ring {@code rIn..rOut} round {@code o}, brightest at {@code rPeak}: each block's own top is lit, and
     * the step down to a lower neighbour, so it hugs the terrain instead of lying flat over it (owner, 2026-12-06). Glow pass only.
     */
    private static void blockRing(GateDraw.Ctx c, Ground g, Vec3 o, double rIn, double rPeak, double rOut, int color, double peak, double range) {
        if (!c.glow() || g == null || peak <= 0.005 || rOut <= 0.5) return;
        rIn = Math.max(0.0, rIn);
        int z0 = Mth.floor(Math.max(o.z - rOut, c.eye.z - range)), z1 = Mth.floor(Math.min(o.z + rOut, c.eye.z + range));
        int ex0 = Mth.floor(c.eye.x - range), ex1 = Mth.floor(c.eye.x + range);
        for (int bz = z0; bz <= z1; bz++) {
            double dz = bz + 0.5 - o.z;
            if (Math.abs(dz) > rOut) continue;
            double xo = Math.sqrt(rOut * rOut - dz * dz), xi = Math.abs(dz) < rIn ? Math.sqrt(rIn * rIn - dz * dz) : 0.0;
            int l0 = Math.max(ex0, Mth.floor(o.x - xo)), l1 = Math.min(ex1, Mth.floor(o.x - xi));
            int r0 = Math.max(Math.max(ex0, Mth.floor(o.x + xi)), Mth.floor(o.x - xi) + 1), r1 = Math.min(ex1, Mth.floor(o.x + xo));
            for (int bx = l0; bx <= l1; bx++) blockCell(c, g, o, bx, bz, rIn, rPeak, rOut, color, peak);
            for (int bx = r0; bx <= r1; bx++) blockCell(c, g, o, bx, bz, rIn, rPeak, rOut, color, peak);
        }
    }

    private static double ringAlpha(double r, double rIn, double rPeak, double rOut) {
        return r < rPeak ? smooth((r - rIn) / Math.max(0.01, rPeak - rIn)) : 1.0 - smooth((r - rPeak) / Math.max(0.01, rOut - rPeak));
    }

    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    private static void blockCell(GateDraw.Ctx c, Ground g, Vec3 o, int bx, int bz, double rIn, double rPeak, double rOut, int color, double peak) {
        double y = g.y(bx + 0.5, bz + 0.5);
        if (Double.isNaN(y)) return;
        double[] cx = {bx, bx + 1, bx + 1, bx}, cz = {bz, bz, bz + 1, bz + 1}, a = new double[4];
        double sum = 0.0;
        for (int i = 0; i < 4; i++) sum += a[i] = peak * ringAlpha(Math.hypot(cx[i] - o.x, cz[i] - o.z), rIn, rPeak, rOut);
        if (sum < 0.01) return;
        double top = y + 0.03;
        GateDraw.gradient(c, new Vec3(cx[0], top, cz[0]), new Vec3(cx[1], top, cz[1]), new Vec3(cx[2], top, cz[2]), new Vec3(cx[3], top, cz[3]), color, a[0], a[1], a[2], a[3]);
        // Edge i runs from corner i to corner i+1 and faces SIDES[i]: light runs down the step where that neighbour is lower.
        for (int i = 0; i < 4; i++) {
            double ny = g.y(bx + SIDES[i][0] + 0.5, bz + SIDES[i][1] + 0.5);
            if (Double.isNaN(ny) || y - ny < 0.3) continue;
            double bot = y - Math.min(y - ny, 3.0), ox = SIDES[i][0] * 0.03, oz = SIDES[i][1] * 0.03;
            int j = (i + 1) & 3;
            GateDraw.gradient(c, new Vec3(cx[i] + ox, top, cz[i] + oz), new Vec3(cx[j] + ox, top, cz[j] + oz), new Vec3(cx[j] + ox, bot, cz[j] + oz),
                    new Vec3(cx[i] + ox, bot, cz[i] + oz), color, a[i], a[j], a[j] * 0.2, a[i] * 0.2);
        }
    }

    private static Vec3 onGround(Ground g, Vec3 o, double a, double r, double lift) {
        double x = o.x + Math.cos(a) * r, z = o.z + Math.sin(a) * r;
        return new Vec3(x, groundY(g, x, z, o.y) + lift, z);
    }

    private static Vec3 lift(Ground g, Vec3 p, double fallback, double lift) {
        return new Vec3(p.x, groundY(g, p.x, p.z, fallback) + lift, p.z);
    }

    // ---------------------------------------------------------------- 1. snowflake carved into the ground (shot 2)

    static void emitSnowflake(GateDraw.Ctx c, Vec3 site, double age, double domainFade) {
        emitSnowflake(c, site, age, Double.MAX_VALUE, null);
    }

    static void emitSnowflake(GateDraw.Ctx c, Vec3 site, double age, double front, Ground g) {
        // Shot 0 (owner, 2026-12-04: the glowing ring and the glow behind the caster looked cheap): frost creeping out over the ground from
        // the planted wand in ferns, a small cut-crystal plate under it, cold breath rolling out low, a few shards breaking up.
        double ringU = clamp01(age / 30.0);
        if (age < 110.0 && ringU > 0.0) {
            double a = (age < 4 ? age / 4.0 : 1.0) * (1.0 - smooth((age - 50.0) / 50.0));
            if (c.glow()) {
                for (int k = 0; k < 12; k++) {
                    double ang = k * TAU / 12 + hash01(k, 7) * 0.4, fg = easeOut(ringU * 1.3 - hash01(k, 8) * 0.3);
                    fern(c, g, site.add(Math.cos(ang) * 0.6, 0, Math.sin(ang) * 0.6), ang, 3.0 + 2.5 * hash01(k, 9), fg, 2, 0.2 * a, site.y);
                }
            }
            // Thin frost veins cracking out from the caster's feet (owner, 2026-12-04), branching as they run, a bright bead at each tip.
            if (c.glow()) {
                double vu = clamp01(age / 36.0);
                for (int k = 0; k < 16; k++) {
                    double ang = k * TAU / 16 + hash01(k, 61) * 0.35;
                    // each crack starts at its own moment and runs out fast, slowing as it goes
                    vein(c, g, site.add(Math.cos(ang) * 0.4, 0, Math.sin(ang) * 0.4), ang, 5.0 + 6.0 * hash01(k, 62), easeOut(vu * 1.25 - hash01(k, 63) * 0.25), 2,
                            0.75 * a, site.y, k * 31);
                }
            }
            for (int m = 0; m < 12; m++) {
                double ph = (age * 0.03 + hash01(m, 11)) % 1.0, ang = hash01(m, 12) * TAU + ph * 0.6, rr = 1.0 + 7.0 * ph;
                Vec3 q = site.add(Math.cos(ang) * rr, 0.3 + ph * 1.2, Math.sin(ang) * rr);
                double k = Math.sin(Math.PI * ph) * a * smooth(age / 8.0);
                if (c.body()) GateDraw.sprite(c, q, 1.5 + 2.2 * ph, 0.14 * k, ICE_MIST, GateAtlas.SMOKE, ang + age * 0.01);
                if (c.glow()) GateDraw.sprite(c, q, 1.6 + 2.5 * ph, 0.05 * k, CRYS_PALE, GateAtlas.SMOKE, ang + 1.0);
            }
            if (c.glow()) {
                for (int i = 0; i < 24; i++) {
                    double ph = (age * 0.02 + hash01(i, 13)) % 1.0, ang = hash01(i, 14) * TAU;
                    Vec3 p = site.add(Math.cos(ang) * (1.0 + 5.0 * hash01(i, 15)), 0.3 + ph * 3.0, Math.sin(ang) * (1.0 + 5.0 * hash01(i, 15)));
                    GateDraw.sprite(c, p, 0.2 + 0.15 * hash01(i, 16), Math.sin(Math.PI * ph) * 0.8 * a, i % 3 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
                }
            }
        }

        double grow = easeOut((age - FLAKE_START) / (double) (FLAKE_GROWN - FLAKE_START));
        if (grow <= 0.0) return;
        // The flake draws itself (owner, 2026-12-03: appear part by part): the six arms one after another from the heart outward, each
        // branch sprouting as its arm's tip passes it, then the six short arms between them, then the hexagon frames line by line.
        double R = FLAKE_RADIUS;
        if (R * grow > front) return; // the thaw front has passed the whole flake
        double flare = age < SHOT_STARTS[2] ? 1.0 : 0.22 + 0.78 * (1.0 - smooth((age - SHOT_STARTS[2] + 4) / 16.0));
        // (owner, 2026-12-04: design E) the sheet is the frozen lake with the flake cut in it, the freeze front and its cracks; it reaches
        // out to twice the flake.
        double T = age - FLAKE_START;
        if (c.body()) flakeSheet(g, site, R, T, flare);
        freezeBreath(c, g, site, R, T);
        // The blinding white core and its flat star.
        double coreK = age < FLAKE_GROWN ? smooth((age - FLAKE_START) / 6.0) : 0.3 + 0.7 * (1.0 - smooth((age - FLAKE_GROWN) / 40.0));
        if (c.glow() && coreK > 0.01) {
            Vec3 core = site.add(0, 0.5, 0);
            GateDraw.halo(c, core, 1.2, 0.2 * coreK, WHITE);   // soft: a bright core made the flake look solid (owner)
            GateDraw.halo(c, core, 4.0, 0.06 * coreK, ICE_BRIGHT);
        }
        // Shards torn up from the flake, rising at the camera (shot 2).
        if (age > FLAKE_START && age < COLUMN_START) {
            double t = age - FLAKE_START;
            for (int i = 0; i < 110; i++) {
                double ang = hash01(i, 21) * TAU, rad = R * Math.sqrt(hash01(i, 22));
                double speed = 0.08 + 0.22 * hash01(i, 23), rise = t * speed - hash01(i, 24) * 6;
                if (rise <= 0) continue;
                double life = 1.0 - smooth((rise - 10.0) / 10.0);
                if (life <= 0) continue;
                Vec3 p = site.add(Math.cos(ang) * rad, groundY(g, site.x + Math.cos(ang) * rad, site.z + Math.sin(ang) * rad, site.y) - site.y + rise, Math.sin(ang) * rad);
                double spin = age * (0.05 + 0.1 * hash01(i, 25)) + i;
                Vec3 dir = new Vec3(Math.cos(spin), 0.6 + hash01(i, 26), Math.sin(spin)).normalize();
                spike(c, p, dir, 0.4 + 1.1 * hash01(i, 27), 0.09 + 0.12 * hash01(i, 28), 0.9 * life);
                if (c.glow() && i % 3 == 0) GateDraw.sprite(c, p, 0.25, 0.8 * life, WHITE, GateAtlas.STAR, spin);
            }
        }
    }

    /** Where design E's freeze front is, T ticks after the flake began (the shader's R * 0.8, its arms run a little further). */
    private static double freezeFront(double R, double T) {
        double gg = clamp01(T / 40.0);
        return R * 1.75 * (1.0 - Math.pow(1.0 - gg, 1.7)) * 0.8;
    }

    /** (owner, 2026-12-04: "not just the marks: the cold breath and wind pushed out") the cold breath the freeze front throws: billows
     *  rolling out low over the ground behind the front, rising and swelling as they go, and quick streaks of wind skimming out ahead. */
    private static void freezeBreath(GateDraw.Ctx c, Ground g, Vec3 site, double R, double T) {
        if (T <= 0.0 || T > 75.0) return;
        for (int i = 0; i < 56; i++) {
            double born = 37.0 * Math.pow(hash01(i, 401), 1.3), s = T - born;
            if (s <= 0.0 || s > 34.0) continue;
            double ang = hash01(i, 402) * TAU, push = 7.0 * (1.0 - Math.exp(-s / 9.0)) + s * 0.08;
            double rad = freezeFront(R, born) * (0.85 + 0.15 * hash01(i, 403)) + push;
            double x = site.x + Math.cos(ang) * rad, z = site.z + Math.sin(ang) * rad;
            Vec3 q = new Vec3(x, groundY(g, x, z, site.y) + 0.5 + s * 0.07, z);
            double life = smooth(s / 4.0) * (1.0 - smooth((s - 16.0) / 18.0)), size = 2.2 + s * 0.22 + 1.5 * hash01(i, 404);
            if (c.body()) GateDraw.sprite(c, q, size, 0.2 * life, ICE_MIST, GateAtlas.SMOKE, ang + s * 0.02 * (hash01(i, 405) - 0.5));
            if (c.glow()) GateDraw.sprite(c, q, size * 0.9, 0.04 * life, CRYS_PALE, GateAtlas.SMOKE, ang + 1.3);
        }
        if (!c.glow()) return;
        for (int i = 0; i < 40; i++) {
            double ph = (T * 0.056 + hash01(i, 411)) % 1.0, ang = hash01(i, 412) * TAU + (hash01(i, 413) - 0.5) * 0.05;
            double rad = freezeFront(R, T) * (0.6 + 0.5 * ph) + ph * 10.0, len = 2.5 + 4.0 * hash01(i, 414);
            double life = Math.sin(Math.PI * ph) * (1.0 - smooth((T - 48.0) / 20.0));
            if (life <= 0.01) continue;
            double x0 = site.x + Math.cos(ang) * rad, z0 = site.z + Math.sin(ang) * rad;
            double x1 = site.x + Math.cos(ang) * (rad + len), z1 = site.z + Math.sin(ang) * (rad + len);
            double h = 0.25 + 0.6 * hash01(i, 415);
            Vec3 a = new Vec3(x0, groundY(g, x0, z0, site.y) + h, z0), b = new Vec3(x1, groundY(g, x1, z1, site.y) + h, z1);
            ribbon(c, a, b, 0.05 + 0.05 * hash01(i, 416), i % 3 == 0 ? CRYS_PALE : WHITE, 0.0, 0.45 * life);
        }
    }

    /** The snowflake as one sheet of the shader's FLAKE effect over the ground (its shape drawn per pixel), in cells that follow the terrain. */
    private static void flakeSheet(Ground g, Vec3 o, double R, double drawn, double glow) {
        if (FX == null) return;
        int n = 22;
        double ext = R * 2.0;   // design E: the cracks run on out to twice the flake
        int tint = ((int) Math.round(clamp01(drawn / 64.0) * 255) << 16) | ((int) Math.round(clamp01(glow) * 255) << 8) | 0xFF;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double x0 = (double) i / n, x1 = (double) (i + 1) / n, z0 = (double) j / n, z1 = (double) (j + 1) / n;
                if (Math.hypot(x0 + x1 - 1.0, z0 + z1 - 1.0) - 1.42 / n > 1.0) continue; // the cell is wholly outside the flake
                Vec3 pa = lift(g, o.add(ext * (2 * x0 - 1), 0, ext * (2 * z0 - 1)), o.y, 0.13), pb = lift(g, o.add(ext * (2 * x1 - 1), 0, ext * (2 * z0 - 1)), o.y, 0.13);
                Vec3 pd = lift(g, o.add(ext * (2 * x1 - 1), 0, ext * (2 * z1 - 1)), o.y, 0.13), pe = lift(g, o.add(ext * (2 * x0 - 1), 0, ext * (2 * z1 - 1)), o.y, 0.13);
                double mx = o.x + ext * (x0 + x1 - 1), mz = o.z + ext * (z0 + z1 - 1), my = groundY(g, mx, mz, o.y) + 0.13;
                double lo = Math.min(Math.min(pa.y, pb.y), Math.min(Math.min(pd.y, pe.y), my)), hi = Math.max(Math.max(pa.y, pb.y), Math.max(Math.max(pd.y, pe.y), my));
                if (hi - lo < 0.75) {
                    FX.quad(false, pa, pb, pd, pe, IceFx.FLAKE, 0, tint, tint, tint, tint, 1.0, x0, x1, z0, z1);
                    FX.quad(true, pa, pb, pd, pe, IceFx.FLAKE, 0, tint, tint, tint, tint, 1.0, x0, x1, z0, z1);
                    continue;
                }
                // (owner, 2026-12-06: odd slanted patches on hills) on broken ground the cell is laid block by block, flat on each block's top,
                // instead of one big pane slanting across the slope
                // (block by block inside the flake; the faint cracks beyond it in 2-block cells - a sheet of 1-block cells cost 50k quads)
                double ax = pa.x, az = pa.z, cx = pd.x, cz = pd.z;
                int st = Math.hypot(mx - o.x, mz - o.z) < R * 1.1 ? 1 : 2;
                for (int bx = Math.floorDiv((int) Math.floor(ax), st) * st; bx < cx; bx += st) {
                    for (int bz = Math.floorDiv((int) Math.floor(az), st) * st; bz < cz; bz += st) {
                        double u0 = Math.max(bx, ax), u1 = Math.min(bx + st, cx), w0 = Math.max(bz, az), w1 = Math.min(bz + st, cz);
                        if (u1 - u0 < 1e-4 || w1 - w0 < 1e-4) continue;
                        double y = groundY(g, bx + 0.5 * st, bz + 0.5 * st, o.y) + 0.13;
                        double s0 = x0 + (u0 - ax) / (cx - ax) * (x1 - x0), s1 = x0 + (u1 - ax) / (cx - ax) * (x1 - x0);
                        double t0 = z0 + (w0 - az) / (cz - az) * (z1 - z0), t1 = z0 + (w1 - az) / (cz - az) * (z1 - z0);
                        Vec3 qa = new Vec3(u0, y, w0), qb = new Vec3(u1, y, w0), qd = new Vec3(u1, y, w1), qe = new Vec3(u0, y, w1);
                        FX.quad(false, qa, qb, qd, qe, IceFx.FLAKE, 0, tint, tint, tint, tint, 1.0, s0, s1, t0, t1);
                        FX.quad(true, qa, qb, qd, qe, IceFx.FLAKE, 0, tint, tint, tint, tint, 1.0, s0, s1, t0, t1);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 1b. the whirlwind of frost: round the caster, then round the lily

    /**
     * A whirlwind of frost mist winding up round the caster as the domain wakes (shot 1), wider and stronger round the lily as it grows
     * and blooms, and for the whole domain a steady wind of mist and light spiralling up round the lily that keeps the barrier
     * (owner, 2026-12-03: aura, wind and frost swirling up; the lily makes the wind stronger; it keeps pouring out).
     */
    static void emitWhirl(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double endAge, double front) {
        if (front < 4.0) return;
        Vec3 site = s.castSite();
        double lily = smooth((age - COLUMN_START) / 30.0);
        double st = 0.75 * lily * (age < CUTSCENE_TICKS ? 1.0 : 0.6)
                * (endAge < 0 ? 1.0 : 1.0 - smooth(endAge / (THAW_FRONT_TICKS * 0.6)));
        if (st <= 0.01) return;
        double r0 = 2.6 + 2.4 * smooth((age - 30.0) / 90.0);
        r0 = r0 + (9.0 - r0) * lily;
        double rise = easeOut((age - COLUMN_START) / (double) (STEM_UP - COLUMN_START));
        double hgt = 7.0 + 12.0 * smooth(age / 50.0);
        hgt = hgt + (14.0 + 52.0 * rise - hgt) * lily;
        double spin = 0.055 - 0.02 * lily;
        int arms = 5, n = 28;
        for (int arm = 0; arm < arms; arm++) {
            for (int i = 0; i < n; i++) {
                double t = (i / (double) n + age * 0.006 + arm * 0.17) % 1.0;
                double ang = arm * TAU / arms + t * 4.2 + age * spin;
                double rad = r0 * (0.55 + 1.2 * t);
                Vec3 p = site.add(Math.cos(ang) * rad, 0.3 + t * hgt, Math.sin(ang) * rad);
                double env = Math.pow(Math.sin(Math.PI * t), 0.8);
                double near = smooth((p.distanceTo(c.eye) - 1.5) / 4.0);
                double size = r0 * (0.6 + 0.9 * t) + 1.2;
                double roll = ang + i * 0.7;
                if (c.body()) GateDraw.sprite(c, p, size, (0.13 + 0.08 * (1.0 - lily)) * st * env * near, ICE_MIST, GateAtlas.SMOKE, roll);
                if (c.glow()) GateDraw.sprite(c, p, size * 0.9, 0.045 * st * env * near, arm % 2 == 0 ? CRYS_PALE : ICE_CYAN, GateAtlas.SMOKE, roll + 1.1);
            }
        }
        if (!c.glow()) return;
        // Wind: thin streaks of light racing round and up the funnel.
        for (int arm = 0; arm < arms; arm++) {
            for (int j = 0; j < 4; j++) {
                double sp = (age * 0.02 + j * 0.25 + arm * 0.11) % 1.0;
                double k = 0.55 * st * Math.sin(Math.PI * sp);
                Vec3 prev = null;
                for (int q = 0; q <= 5; q++) {
                    double t = Math.min(1.0, sp + q * 0.018);
                    double ang = arm * TAU / arms + 0.4 + t * 4.2 + age * spin * 1.6;
                    double rad = r0 * (0.6 + 1.25 * t);
                    Vec3 p = site.add(Math.cos(ang) * rad, 0.3 + t * hgt, Math.sin(ang) * rad);
                    if (prev != null) GateDraw.streamer(c, prev, p, 0.05 + 0.03 * r0 / 3.0, WHITE, k * (1.0 - q / 6.0), 0);
                    prev = p;
                }
            }
        }
        // Snow and glints carried up by it.
        for (int i = 0; i < 90; i++) {
            double t = (hash01(i, 501) + age * (0.008 + 0.01 * hash01(i, 502))) % 1.0;
            double ang = hash01(i, 503) * TAU + t * 5.0 + age * spin * 1.3;
            double rad = r0 * (0.4 + 1.3 * t) * (0.7 + 0.6 * hash01(i, 504));
            Vec3 p = site.add(Math.cos(ang) * rad, 0.3 + t * hgt, Math.sin(ang) * rad);
            GateDraw.sprite(c, p, 0.15 + 0.2 * hash01(i, 505), 0.8 * st * Math.sin(Math.PI * t), i % 3 == 0 ? ICE_CYAN : WHITE, GateAtlas.STAR, i + age * 0.05);
        }
        // Round the caster, before the lily: a soft glow at their feet.
        if (lily < 1.0) GateDraw.halo(c, site.add(0, 1.0, 0), 3.0 + r0, 0.18 * st * (1.0 - lily), ICE_BRIGHT);
    }

    /** Each spike's ground (top there, foot): taken once, before the server's ice changes the heightmap there. */
    private static final Map<Long, double[]> SPIKE_GROUND = new HashMap<>();

    /**
     * The spikes of the spread (owner, 2026-12-04: sharp points aimed outward, not stone columns): each thrusts out of the ground in a few
     * ticks along its direction, two smaller ones fanning out beside it, rocks and mist thrown out at the foot, a streak of light up it.
     */
    static void emitSpikes(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        Vec3 site = s.castSite();
        List<IceDomainSequence.Spike> ps = IceDomainSequence.spikes(Mth.floor(site.x), Mth.floor(site.z), s.radiusBlocks());
        if (SPIKE_GROUND.size() > 4000) SPIKE_GROUND.clear();
        for (int i = 0; i < ps.size(); i++) {
            var p = ps.get(i);
            double x = Math.floor(site.x + p.dx()) + 0.5, z = Math.floor(site.z + p.dz()) + 0.5;
            long key = s.startedAt() * 131 + i;
            double[] gy = SPIKE_GROUND.get(key);
            if (gy == null) {
                int top = (int) Math.round(groundY(g, x, z, site.y));
                gy = new double[]{top, IceDomainSequence.pillarBase(top, Mth.floor(site.y))};
                SPIKE_GROUND.put(key, gy);
            }
            double t = age - IceDomainSequence.waveArrival(p.dist(), s.radiusBlocks());
            if (t < 0 || p.dist() > front) continue;
            if (new Vec3(x, gy[0], z).distanceToSqr(c.eye) > 220 * 220) continue;
            Vec3 dir = new Vec3(p.dirX(), p.dirY(), p.dirZ()), side = new Vec3(-dir.z, 0, dir.x).normalize();
            double len = IceDomainSequence.spikeLength(p, (int) gy[0], (int) gy[1]);
            // Thrust out in four ticks with a small overshoot.
            double u = clamp01(t / 4.0), shoot = 1.0 - Math.pow(1.0 - u, 3) + 0.06 * Math.sin(Math.PI * u);
            Vec3 foot = new Vec3(x, gy[1], z);
            // The server grows the spike in real ice blocks (owner, 2026-12-04: in-game blocks, not a drawn crystal); drawn only where it has
            // none (terrain damage off).
            // (owner, 2026-12-04: a drawn crystal showed over a block spike up close) only with terrain damage off, when there are no blocks.
            boolean drawn = !net.godwand.config.GodWandConfig.SERVER.terrain(net.godwand.config.GodWandConfig.SERVER.iceTerrainDamage);
            if (drawn) crystalSpike(c.eye, foot.subtract(dir), dir, p.radius() + 0.2, (len + 1.0) * shoot, 80 + i % 8, i * 0.7);
            for (int k = 0; k < 2; k++) {
                double u2 = clamp01((t - 1.5 - k) / 4.0), sh2 = 1.0 - Math.pow(1.0 - u2, 3);
                Vec3 d2 = dir.add(side.scale(k == 0 ? 0.42 : -0.38)).add(0, -0.12, 0).normalize();
                Vec3 f2 = new Vec3(x, gy[0], z).add(side.scale((k == 0 ? 1 : -1) * p.radius() * 0.9)).subtract(d2);
                if (drawn) crystalSpike(c.eye, f2, d2, p.radius() * (0.5 + 0.12 * k), (p.length() * (0.45 + 0.12 * k) + 1.0) * sh2, 88 + (i + k) % 8, i + k * 2.1);
            }
            Vec3 ground = new Vec3(x, gy[0] + 0.5, z);
            if (t < 8 && c.glow()) {
                double k = 1.0 - t / 8.0;
                GateDraw.halo(c, ground, 4.0 + 1.5 * t, 0.45 * k, CRYS_PALE);
            }
            if (t < 24) {
                double k = 1.0 - t / 24.0;
                for (int q = 0; q < 10; q++) {
                    double a = hash01(i * 13 + q, 351) * TAU, sp = 0.5 + hash01(i * 13 + q, 352);
                    Vec3 rp = ground.add(Math.cos(a) * t * 0.4 * sp, t * 0.9 * sp - t * t * 0.06, Math.sin(a) * t * 0.4 * sp);
                    spike(c, rp, new Vec3(Math.cos(a + t), 1, Math.sin(a + t)).normalize(), 0.7 * k, 0.15, 0.9 * k);
                }
                for (int q = 0; q < 5; q++) {
                    double a = q * TAU / 5 + i, rr = 1.5 + t * 0.35;
                    Vec3 mp = ground.add(Math.cos(a) * rr, 0.5 + t * 0.1, Math.sin(a) * rr);
                    if (c.body()) GateDraw.sprite(c, mp, 3.0 + t * 0.25, 0.22 * k, ICE_MIST, GateAtlas.SMOKE, a);
                }
            }
            // (after r117: the bare block spikes sat apart from the drawn world) a cold light inside each, along its heart and brightest
            // toward the point, and a skirt of frost mist lying round its foot, so the blocks belong to the same picture
            if (!drawn && u >= 1.0) {
                double far = Math.sqrt(new Vec3(x, gy[0], z).distanceToSqr(c.eye)), keep = 1.0 - smooth((far - 90.0) / 40.0);
                double near = smooth((far - 3.0) / 6.0), L = (len + 1.0) * 0.92;
                // (r119 review: far off the block spikes read as stair-steps) a cut-crystal skin over each, only from 30 blocks out where the
                // steps show and no block face can be seen through it (the owner turned the crystal down up close, 2026-12-04)
                if (keep > 0.01 && far > 30.0) crystalSpike(c.eye, foot.subtract(dir.scale(0.5)), dir, p.radius() + 0.7, (len + 1.6) * shoot, 80 + i % 8, i * 0.7, 30.0, 20.0);
                if (c.glow() && keep > 0.01) {
                    Vec3[] q = {foot.add(dir.scale(0.6)), foot.add(dir.scale(L * 0.55)), foot.add(dir.scale(L))};
                    lightLine(c, q, new double[]{0.5 * p.radius(), 0.35 * p.radius(), 0.05}, SPEAR_AQUA, new double[]{0.0, 0.22 * keep * near, 0.35 * keep * near});
                }
                if (c.body() && keep > 0.01 && i % 2 == 0) {
                    double a = hash01(i, 359) * TAU + age * 0.004;
                    GateDraw.sprite(c, new Vec3(x, gy[0] + 0.7, z).add(Math.cos(a) * 1.2, 0, Math.sin(a) * 1.2), 3.5 + 1.5 * hash01(i, 358),
                            0.1 * keep * near, ICE_MIST, GateAtlas.SMOKE, a);
                }
            }
            // A glint now and then running to the point.
            double gl = (age * 0.02 + hash01(i, 357)) % 1.0;
            if (c.glow() && gl < 0.12 && u >= 1.0) GateDraw.sprite(c, foot.add(dir.scale(len * (0.3 + 5.0 * gl))), 1.2, Math.sin(Math.PI * gl / 0.12) * 0.9, WHITE, GateAtlas.STAR, i);
        }
    }

    /** A cut-crystal spike from {@code base} along {@code dir}: six faces swelling a little, then narrowing to a sharp point, every face flat lit. */
    private static void crystalSpike(Vec3 eye, Vec3 base, Vec3 dir, double r, double len, int pattern, double roll) {
        crystalSpike(eye, base, dir, r, len, pattern, roll, 2.0, 10.0);
    }

    /** As above, clearing from {@code clearFrom} blocks over the next {@code clearOver} (the slash's sword is filmed up close). */
    private static void crystalSpike(Vec3 eye, Vec3 base, Vec3 dir, double r, double len, int pattern, double roll, double clearFrom, double clearOver) {
        if (FX == null || len < 0.3) return;
        // A spike next to the camera filled the play view with pale glass: it clears as the camera comes within a few blocks of it.
        double along = Math.max(0.0, Math.min(len, eye.subtract(base).dot(dir)));
        double near = smooth((Math.sqrt(eye.distanceToSqr(base.add(dir.scale(along)))) - r - clearFrom) / clearOver);
        if (near <= 0.01) return;
        double al = 0.62 * near, gl = 0.6 * near, gt = 0.75 * near;
        Frame f = Frame.of(dir);
        int sides = 6;
        double[] at = {0.0, 0.2, 0.62}, rad = {r, r * 1.08, r * 0.6};
        Vec3[][] ring = new Vec3[3][sides + 1];
        for (int j = 0; j < 3; j++) {
            Vec3 cj = base.add(dir.scale(len * at[j]));
            for (int i = 0; i <= sides; i++) ring[j][i] = cj.add(f.dir(roll + (i + 0.5 * j) * TAU / sides).scale(rad[j]));
        }
        Vec3 tip = base.add(dir.scale(len));
        for (int i = 0; i < sides; i++) {
            int tone = i % 2 == 0 ? CRYS_PALE : CRYS_SKY;
            double x0 = (double) i / sides, x1 = (double) (i + 1) / sides;
            for (int j = 0; j < 2; j++) {
                facet(true, ring[j][i], ring[j][i + 1], ring[j + 1][i + 1], ring[j + 1][i], IceFx.CRYSTAL, pattern, tone, al, gl, x0, x1, at[j], at[j + 1]);
                facet(false, ring[j][i], ring[j][i + 1], ring[j + 1][i + 1], ring[j + 1][i], IceFx.CRYSTAL, pattern, tone, al, gl, x0, x1, at[j], at[j + 1]);
            }
            facet(true, ring[2][i], ring[2][i + 1], tip, tip, IceFx.CRYSTAL, pattern, CRYS_CORE, al, gt, x0, x1, 0.62, 1.0);
        }
    }

    /**
     * Cold air hanging over the whole domain (owner, 2026-12-04, refs: an ice cavern in blue haze): wide banks of thin pale mist at three
     * heights, so the far side goes blue-grey and the light has something to fall through; kept off the camera.
     */
    private static void emitHaze(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        Vec3 site = s.castSite();
        double R = s.radiusBlocks(), step = 22.0;
        double on = smooth((age - WAVE_START) / 40.0) * (1.0 - 0.8 * smooth((age - CUTSCENE_TICKS + 20.0) / 30.0));
        int cells = (int) Math.ceil(R * 1.1 / step);
        double[] heights = {3.0, 10.0, 22.0}, alphas = {0.08, 0.055, 0.035};
        for (int ix = -cells; ix <= cells; ix++) {
            for (int iz = -cells; iz <= cells; iz++) {
                double x = site.x + (ix + hash01(ix * 31 + iz, 501) - 0.5) * step, z = site.z + (iz + hash01(ix * 37 + iz, 502) - 0.5) * step;
                double dist = Math.hypot(x - site.x, z - site.z);
                if (dist > R * 1.1 || dist > front + 8.0) continue;
                double life = smooth((age - IceDomainSequence.waveArrival(Math.min(dist, R), R)) / 30.0) * on;
                if (life <= 0.01) continue;
                double gy = groundY(g, x, z, site.y);
                for (int h = 0; h < 3; h++) {
                    double drift = age * 0.008 + hash01(ix + h * 7, iz) * TAU;
                    Vec3 mp = new Vec3(x + Math.cos(drift) * 3.0, gy + heights[h] + Math.sin(drift * 1.3), z + Math.sin(drift) * 3.0);
                    double near = smooth((Math.sqrt(mp.distanceToSqr(c.eye)) - 10.0) / 25.0);
                    if (near <= 0.01) continue;
                    double size = 26.0 + 14.0 * hash01(ix * 5 + h, iz) + heights[h] * 0.6;
                    if (c.body()) GateDraw.sprite(c, mp, size, alphas[h] * life * near, FOG_HAZE, GateAtlas.SMOKE, drift * 0.5 + h);
                    if (c.glow()) GateDraw.sprite(c, mp, size * 0.8, 0.012 * life * near, CRYS_SKY, GateAtlas.CLOUD, drift + h);
                }
            }
        }
    }

    /** Snowflakes etched in light into the frozen ground (ref: a dark ice floor with glowing snowflake etchings), faint, scattered. */
    private static void emitEtchings(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        if (!c.glow()) return;
        Vec3 site = s.castSite();
        double R = s.radiusBlocks();
        int seed = (int) (s.startedAt() * 17);
        for (int i = 0; i < 56; i++) {
            double ang = hash01(i, seed + 601) * TAU, dist = 10.0 + (R - 12.0) * Math.sqrt(hash01(i, seed + 602));
            if (dist > front) continue;
            double x = site.x + Math.cos(ang) * dist, z = site.z + Math.sin(ang) * dist;
            if (Math.hypot(x - c.eye.x, z - c.eye.z) > 120) continue;
            double life = smooth((age - IceDomainSequence.waveArrival(dist, R) - 4.0) / 16.0);
            if (life <= 0.01) continue;
            double r = 1.5 + 2.5 * hash01(i, seed + 603), roll = hash01(i, seed + 604) * TAU, k = 0.3 * life * (0.75 + 0.25 * Math.sin(age * 0.05 + i));
            Vec3 o = new Vec3(x, 0, z);
            for (int a = 0; a < 6; a++) {
                double aa = roll + a * Math.PI / 3, ca = Math.cos(aa), sa = Math.sin(aa);
                Vec3 p0 = lift(g, o, site.y, 0.06), p1 = lift(g, o.add(ca * r, 0, sa * r), site.y, 0.06);
                ribbon(c, p0, p1, 0.06, CRYS_PALE, k, k * 0.5);
                for (int b = -1; b <= 1; b += 2) {
                    Vec3 m = o.add(ca * r * 0.55, 0, sa * r * 0.55);
                    double ba = aa + b * Math.PI / 3;
                    ribbon(c, lift(g, m, site.y, 0.06), lift(g, m.add(Math.cos(ba) * r * 0.3, 0, Math.sin(ba) * r * 0.3), site.y, 0.06), 0.045, CRYS_SKY, k * 0.8, 0);
                }
            }
        }
    }

    // ---------------------------------------------------------------- 2. the frost wave (shot 3)

    private static void emitWaveFront(GateDraw.Ctx c, Vec3 site, int radiusBlocks, double age, Ground g) {
        if (age > WAVE_END + 24) return;
        double w = IceDomainSequence.waveRadius(age, radiusBlocks);
        double out = 1.0 - smooth((age - WAVE_END) / 24.0);
        if (w < 1.0 || out <= 0.0) return;
        int n = (int) Math.max(16, Math.min(520, TAU * w / 1.25));
        // (owner, 2026-12-07: the rim's icicles whirled round, then stopped dead while the front ran on) the points used to be spaced by
        // a count that grew with the front, so they slid round the ring until it stopped growing. Now each point keeps its own place and
        // the whole rim whirls on purpose, at one pace while the front runs, slowing to rest as it fades.
        double a0 = Math.max(0.0, age - WAVE_START), aE = WAVE_END - WAVE_START, past = Math.max(0.0, a0 - aE);
        double swirl = -0.012 * (Math.min(a0, aE) + 12.0 * (1.0 - Math.exp(-past / 12.0)));
        // (owner, 2026-12-06: the lily's spread lay flat over the land, "không bám vào block") the frost bites block by block: each
        // block's own top lit and the step down its side, a bright band where it bites and a cold wash behind.
        blockRing(c, g, site, w - 4.0, w - 0.3, w + 1.4, CRYS_PALE, 0.2 * out, 200.0);
        blockRing(c, g, site, w - 10.0, w - 3.5, w - 0.5, CRYS_SKY, 0.08 * out, 120.0);
        for (int i = 0; i < 520; i++) {
            if (hash01(i, 30) * 520 >= n) continue;   // more points join as the front grows, none moves
            double ang = (i + hash01(i, 31) * 0.5) * TAU / 520 + swirl;
            double ca = Math.cos(ang), sa = Math.sin(ang);
            double x = site.x + ca * w, z = site.z + sa * w;
            double gy = groundY(g, x, z, site.y);
            Vec3 at = new Vec3(x, gy + 0.08, z);
            if (at.distanceToSqr(c.eye) > 200 * 200) continue;
            // The bright band where the frost bites, a soft trail behind it.
            if (c.glow()) {
                double near = smooth((Math.sqrt(at.distanceToSqr(c.eye)) - 4.0) / 16.0);
                if (i % 2 == 0) {
                    double h = 1.6 + 2.4 * hash01(i, 32);
                    GateDraw.sprite(c, at.add(ca * 0.8, h, sa * 0.8), 2.2 + 2.6 * hash01(i, 33), 0.06 * out * near, CRYS_SKY, GateAtlas.CLOUD, age * 0.02 + i);
                }
                if (i % 3 == 0) {
                    double sp = (age * 0.7 + i * 3.1) % 6.0;
                    GateDraw.sprite(c, at.add(ca * sp * 0.4, 0.6 + sp * 0.9, sa * sp * 0.4), 0.3, 0.9 * out * (1 - sp / 6.0), WHITE, GateAtlas.STAR, i);
                }
            }
            // A wall of frost mist billowing up behind the front and rolling out with it (owner, 2026-12-03: the spread looked thin).
            if (i % 2 == 0 && at.distanceToSqr(c.eye) < 170 * 170) {
                for (int m = 0; m < 2; m++) {
                    double back = (m * 0.5 + 0.5 * hash01(i, 37 + m)) * 14.0;
                    double since = age - IceDomainSequence.waveArrival(Math.max(0.0, w - back), radiusBlocks);
                    double life = smooth(since / 3.0) * (1.0 - smooth(since / 34.0)) * out;
                    if (life <= 0.01) continue;
                    double rr = w - back + since * 0.12;
                    Vec3 q = new Vec3(site.x + ca * rr, groundY(g, site.x + ca * rr, site.z + sa * rr, gy) + 1.2 + since * 0.14, site.z + sa * rr);
                    double sz = 6.0 + since * 0.28 + 5.0 * hash01(i, 39 + m);
                    double near = smooth((Math.sqrt(q.distanceToSqr(c.eye)) - 5.0) / 12.0);
                    double roll = hash01(i, 41 + m) * TAU + age * 0.01;
                    if (c.body()) GateDraw.sprite(c, q, sz, 0.22 * life * near, FOG_WALL, GateAtlas.SMOKE, roll);
                    if (c.glow()) GateDraw.sprite(c, q, sz * 0.8, 0.015 * life * near, m == 0 ? CRYS_PALE : ICE_CYAN, GateAtlas.SMOKE, roll + 2.0);
                }
            }
            // A wall of crystal erupting at the front: tall where it bites, shorter behind.
            // (owner, 2026-12-06: too many slanted planes) every other point, standing near upright.
            for (int s = 0; s < 2 && i % 2 == 0; s++) {
                double back = s * (1.5 + 2.5 * hash01(i, 34 + s));
                double rise = smooth((age - IceDomainSequence.waveArrival(w - back, radiusBlocks) + 1.0) / 4.0);
                double h = (2.2 + 5.5 * hash01(i, 36 + s)) * rise * (s == 0 ? 1.0 : 0.7) * (0.5 + 0.5 * out);
                double bx = site.x + ca * (w - back), bz = site.z + sa * (w - back);
                Vec3 b = new Vec3(bx, groundY(g, bx, bz, gy) - 0.2, bz);
                double lean = 0.08 + 0.16 * hash01(i, 38);   // swept a little along the whirl
                Vec3 dir = new Vec3(ca * lean + sa * 0.18, 1.0, sa * lean - ca * 0.18).normalize();
                spike(c, b, dir, h, 0.25 + 0.35 * hash01(i, 39), 0.92);
            }
        }
    }

    /** Ticks after WAVE_START at which a shock ring goes out (owner, 2026-12-04: the spread faster, relentless, further, wider). */
    static final double[] SHOCKS = {0.0, 4.0, 9.0, 15.0};

    /** Shock rings racing over the ground ahead of the frost, the first far past the domain's rim; each a bright edge and a cold wake. */
    private static void emitShocks(GateDraw.Ctx c, Vec3 site, int radiusBlocks, double age, Ground g) {
        if (!c.glow()) return;
        double R = radiusBlocks;
        for (int k = 0; k < SHOCKS.length; k++) {
            double t = age - WAVE_START - SHOCKS[k];
            if (t < 0 || t > 26) continue;
            double u = t / 26.0, rr = 3.0 + R * (k == 0 ? 2.4 : 1.5 - 0.15 * k) * (1.0 - Math.pow(1.0 - u, 2.4));
            double a = (1.0 - u) * (1.0 - u) * (k == 0 ? 0.95 : 0.7);
            if (a < 0.02) continue;
            // A bright edge and a cold wake, laid on the blocks (owner, 2026-12-06: the rings lay flat over the hills).
            blockRing(c, g, site, rr - 1.2 - 2.5 * u, rr - 0.4, rr + 0.5, k == 0 ? WHITE : ICE_CYAN, a * 0.85, 200.0);
            blockRing(c, g, site, rr - 6.0 - 8.0 * u, rr - 1.5, rr - 0.6, LILY_SKY, a * 0.3, 160.0);
        }
    }

    // ---------------------------------------------------------------- 3. crystal fields and ice flowers over the domain

    /** Ticks after its arrival for a crystal to break from the ground at {@code dist}; thawing it crumbles from the front inward. */
    private static double fieldLife(double age, double dist, double radius, double front) {
        double rise = easeOut((age - IceDomainSequence.waveArrival(dist, radius)) / 10.0);
        double crumble = clamp01((dist - front) / 6.0);
        return rise * (1.0 - crumble);
    }

    private static void emitFields(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        Vec3 site = s.castSite();
        double R = s.radiusBlocks();
        int count = (int) Math.min(900, R * R / 26.0);
        int seed = (int) (s.startedAt() * 31 + s.casterId());
        for (int i = 0; i < count; i++) {
            double ang = hash01(i, seed) * TAU, dist = 7.0 + (R - 8.0) * Math.sqrt(hash01(i, seed + 1));
            double x = site.x + Math.cos(ang) * dist, z = site.z + Math.sin(ang) * dist;
            double dx = x - c.eye.x, dz = z - c.eye.z, de = Math.sqrt(dx * dx + dz * dz);
            if (de > FIELD_RANGE) continue;
            double life = fieldLife(age, dist, R, front);
            if (life <= 0.0) {
                if (front < dist && dist - front < 9.0) crumbleBurst(c, new Vec3(x, groundY(g, x, z, site.y), z), dist - front, i);
                continue;
            }
            Vec3 base = new Vec3(x, groundY(g, x, z, site.y) - 0.3, z);
            // (owner, 2026-12-06: slanted glass everywhere, messy) fewer giants and flowers, side spires nearer upright, and a crystal
            // clears as the camera comes up to it instead of filling the view with slanted panes.
            boolean giant = hash01(i, seed + 2) < 0.03;
            boolean flower = !giant && hash01(i, seed + 3) < 0.08;
            int sides = de < 48 ? 6 : 4;
            if (flower) {
                iceFlower(c, base.add(0, 0.3, 0), (1.4 + 1.8 * hash01(i, seed + 4)) * life, i, age);
            } else {
                int spires = giant ? 3 : 2 + (int) (hash01(i, seed + 5) * 4);
                double scale = giant ? 11.0 + 14.0 * hash01(i, seed + 6) : 1.6 + 3.6 * hash01(i, seed + 6);
                double vy = Math.max(0.0, Math.max(base.y - c.eye.y, c.eye.y - base.y - scale));
                double clear = smooth((Math.hypot(de, vy) - scale * 0.2 - 2.0) / (6.0 + scale * 0.5));
                if (clear <= 0.01) continue;
                for (int k = 0; k < spires; k++) {
                    double la = hash01(i * 13 + k, seed + 7) * TAU, lean = k == 0 ? 0.03 : 0.08 + 0.14 * hash01(i * 13 + k, seed + 8);
                    double h = scale * (k == 0 ? 1.0 : 0.45 + 0.4 * hash01(i * 13 + k, seed + 9)) * life;
                    double r = (giant ? 0.16 : 0.2) * scale * (k == 0 ? 1.0 : 0.7);
                    Vec3 b = base.add(Math.cos(la) * r * 0.8 * (k == 0 ? 0 : 1), 0, Math.sin(la) * r * 0.8 * (k == 0 ? 0 : 1));
                    spire(c, b, r, h, sides, Math.cos(la) * lean, Math.sin(la) * lean, 0.9 * clear, la);
                }
                if (c.glow()) GateDraw.halo(c, base.add(0, scale * 0.35 * life, 0), scale * (giant ? 0.6 : 0.8), 0.03 * life * clear, ICE_CYAN);
            }
        }
        // The rim of the domain: a low wall of light and shards marking where the cold ends.
        if (age > WAVE_END - 4) {
            double rimK = smooth((age - WAVE_END + 4) / 16.0) * (front >= R - 1 ? 1.0 : 0.0);
            int n = (int) Math.min(420, TAU * R / 2.0);
            for (int i = 0; i < n && rimK > 0; i++) {
                double a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
                Vec3 p0 = new Vec3(site.x + Math.cos(a0) * R, 0, site.z + Math.sin(a0) * R);
                if (p0.distanceToSqr(new Vec3(c.eye.x, 0, c.eye.z)) > 150 * 150) continue;
                Vec3 p1 = new Vec3(site.x + Math.cos(a1) * R, 0, site.z + Math.sin(a1) * R);
                double y0 = groundY(g, p0.x, p0.z, site.y), y1 = groundY(g, p1.x, p1.z, site.y);
                if (c.glow()) {
                    GateDraw.gradient(c, new Vec3(p0.x, y0 + 0.1, p0.z), new Vec3(p1.x, y1 + 0.1, p1.z), new Vec3(p1.x, y1 + 6.0, p1.z), new Vec3(p0.x, y0 + 6.0, p0.z),
                            i % 3 == 0 ? LILY_VIOLET : ICE_CYAN, 0.26 * rimK, 0.26 * rimK, 0, 0);
                }
                if (i % 2 == 0) {
                    spike(c, new Vec3(p0.x, y0, p0.z), new Vec3(Math.cos(a0) * 0.5, 1, Math.sin(a0) * 0.5).normalize(), (1.0 + 2.2 * hash01(i, 41)) * rimK, 0.2, 0.85);
                }
            }
        }
    }

    /** Shards and glitter flung up where a crystal just crumbled (thaw: break apart, never fade). */
    private static void crumbleBurst(GateDraw.Ctx c, Vec3 at, double since, int i) {
        double u = clamp01(since / 9.0);
        for (int k = 0; k < 4; k++) {
            double a = hash01(i, 50 + k) * TAU, sp = 0.6 + hash01(i, 54 + k);
            Vec3 p = at.add(Math.cos(a) * u * 2.2 * sp, 0.4 + u * 3.0 * sp - u * u * 2.5, Math.sin(a) * u * 2.2 * sp);
            spike(c, p, new Vec3(Math.cos(a + u * 6), 1, Math.sin(a + u * 6)).normalize(), 0.5 * (1 - u), 0.1, 0.85 * (1 - u));
            if (c.glow()) GateDraw.sprite(c, p.add(0, 0.3, 0), 0.35, (1 - u) * 0.9, WHITE, GateAtlas.STAR, u * 4 + k);
        }
    }

    /** A flower of ice: flat glowing petals around a bright heart, opening toward the sky. */
    private static void iceFlower(GateDraw.Ctx c, Vec3 at, double size, int seed, double age) {
        if (size <= 0.05) return;
        int petals = 6 + (seed & 1);
        for (int k = 0; k < petals; k++) {
            double a = k * TAU / petals + hash01(seed, 60) * 0.4;
            Vec3 dir = new Vec3(Math.cos(a), 0.55, Math.sin(a)).normalize();
            Vec3 side = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(size * 0.28);
            Vec3 mid = at.add(dir.scale(size * 0.55)), tip = at.add(dir.scale(size));
            if (c.body()) {
                GateDraw.shaded(c, new Vec3[]{at, mid.add(side), tip, mid.subtract(side)}, new int[]{WHITE, ICE_CYAN, ICE_BRIGHT, ICE_EDGE},
                        new double[]{0.85, 0.55, 0.8, 0.5}, null, 0, 1, 0, 1);
            }
        }
        if (c.glow()) {
            GateDraw.halo(c, at.add(0, size * 0.25, 0), size * 0.9, 0.55 + 0.25 * Math.sin(age * 0.15 + seed), ICE_BRIGHT);
            GateDraw.sprite(c, at.add(0, size * 0.3, 0), size * 0.25, 0.9, WHITE, GateAtlas.STAR, age * 0.02);
        }
    }

    /** Veins of light running over the ground from the tree to the rim, a pulse racing out along each every few seconds. */
    private static void emitVeins(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        if (!c.glow()) return;
        Vec3 site = s.castSite();
        double R = s.radiusBlocks();
        double reach = Math.min(front, IceDomainSequence.waveRadius(Math.min(age, WAVE_END), R));
        int veins = 14;
        for (int v = 0; v < veins; v++) {
            double a0 = v * TAU / veins + hash01(v, 181) * 0.3;
            double pulseR = ((age + hash01(v, 182) * 60.0) % 60.0) / 34.0 * R;
            Vec3 prev = null;
            for (double r = 4.0; r <= reach; r += 3.0) {
                double a = a0 + 0.22 * Math.sin(r * 0.07 + v * 1.3) + 0.08 * Math.sin(r * 0.23 + v);
                double x = site.x + Math.cos(a) * r, z = site.z + Math.sin(a) * r;
                Vec3 p = new Vec3(x, groundY(g, x, z, site.y) + 0.12, z);
                if (prev != null && p.distanceToSqr(c.eye) < 160 * 160) {
                    double hot = Math.max(0.0, 1.0 - Math.abs(r - pulseR) / 7.0);
                    double base = 0.18 * (1.0 - 0.4 * r / R);
                    ribbon(c, prev, p, 0.26 + 0.3 * hot, hot > 0.15 ? WHITE : (v % 2 == 0 ? ICE_CYAN : LILY_VIOLET), base + 0.5 * hot, base + 0.5 * hot);

                }
                prev = p;
            }
        }
    }

    // ---------------------------------------------------------------- 3b. the storm deck: the sky closes over the domain

    /** What the deck takes out of the light behind it (shade layer): most of the warm light, less of the blue, so the sky goes cold and dark. */
    static final int DECK_ABSORB = 0xFFE4C8, DECK_BODY = 0x1C2A4A;

    /**
     * A thick deck of storm cloud closing over the whole domain (as Sword Rain's sky does), turning slowly round the lily, dark against
     * the sky and lit from below by the lily's light (cyan to violet), frost lightning crawling through it now and then.
     */
    static void emitSky(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double endAge) {
        double on = smooth((age - 16) / 60.0) * (endAge < 0 ? 1.0 : 1.0 - smooth(endAge / THAW_FRONT_TICKS));
        if (on <= 0) return;
        Vec3 site = s.castSite();
        double R = s.radiusBlocks() * 1.45;
        Vec3 ctr = site.add(0, DECK_HEIGHT, 0);
        Vec3 bud = stemAt(site, nodDir(s.yaw()), COLUMN_HEIGHT, COLUMN_HEIGHT);
        // (owner, 2026-12-06: "mây với bầu trời ơi thưa thớt") a fuller deck: more, bigger clouds, three puffs each, and a far bank round it
        int n = 150;
        for (int i = 0; i < n; i++) {
            double h = hash01(i, 421), rr = 16.0 + (R - 16.0) * Math.sqrt(h);
            int arm = i % 4;
            double ang = arm * TAU / 4 + Math.log(rr / 16.0) * 1.7 + (hash01(i, 428) - 0.5) * 0.45 + vortexSpin(age) * Math.pow(16.0 / rr, 0.6);
            // (owner, 2026-12-04) the bud drinks the sky: each cloud in its turn swirls in and down into the bud and is gone into it (all
            // drunk by DRAIN_END); the bloom throws them back out of it, flung up and out past where they sat, settling back.
            double y0 = (hash01(i, 422) - 0.5) * 12.0, vis = 1.0, size = 22.0 + 18.0 * hash01(i, 423);
            Vec3 p;
            if (age < CROWN_BURST) {
                double k = smooth((age - DRAIN_START - 38.0 * hash01(i, 429)) / 28.0);   // slower, so each cloud is seen going in (owner, 2026-12-04)
                ang += 2.5 * k * k;
                double rad = rr * (1.0 - 0.15 * smooth((age - DRAIN_START) / 30.0)) * (1.0 - k);
                Vec3 deck = ctr.add(0, y0, 0);
                p = new Vec3(bud.x + Math.cos(ang) * rad, deck.y + (bud.y - deck.y) * Math.pow(k, 1.4), bud.z + Math.sin(ang) * rad);
                vis = 1.0 - smooth((k - 0.55) / 0.45);
                size *= 1.0 - 0.75 * k;
            } else {
                double b = age - CROWN_BURST - 3.0 * hash01(i, 429), e = easeOut(b / 14.0), fling = clamp01((cloudReach(age) - 1.0) / 0.8);
                double rad = rr * cloudReach(age);
                p = new Vec3(bud.x + (Math.cos(ang) * rad) * e, bud.y + (ctr.y + y0 + 18.0 * fling - bud.y) * e, bud.z + (Math.sin(ang) * rad) * e);
                vis = smooth(b / 6.0);
                size *= 0.3 + 0.7 * e;
            }
            if (vis <= 0.01 || p.distanceToSqr(c.eye) > 260 * 260) continue;
            double cloudStir = vis;
            double near = 1.0 - rr / R;
            for (int k = 0; k < 3; k++) {
                Vec3 q = p.add((hash01(i * 3 + k, 424) - 0.5) * size, (hash01(i * 3 + k, 425) - 0.5) * size * 0.35, (hash01(i * 3 + k, 426) - 0.5) * size);
                double roll = hash01(i * 3 + k, 427) * TAU + age * 0.002 * (k % 2 == 0 ? 1 : -1);
                if (c.shade()) GateDraw.sprite(c, q, size * 1.15, 0.58 * on * cloudStir, DECK_ABSORB, GateAtlas.SMOKE, roll);
                if (c.glow()) {
                    GateDraw.sprite(c, q, size, 0.07 * on * cloudStir, DECK_BODY, GateAtlas.SMOKE, roll);
                    // Underside lit by the lily below: strongest over the middle of the domain.
                    GateDraw.sprite(c, q.add(0, -size * 0.3, 0), size * 0.75, (0.05 + 0.24 * near * near) * on * cloudStir, (i + k) % 3 == 0 ? LILY_VIOLET : LILY_SKY, GateAtlas.SMOKE, roll + 1.7);
                }
            }
        }
        // The far bank: wide, flat clouds out past the deck to the horizon, higher, turning very slowly; they stay where they are while the
        // bud drinks the near ones, and dim in the beat of stillness.
        for (int i = 0; i < 90; i++) {
            double rr = R * (0.9 + 1.7 * Math.sqrt(hash01(i, 441))), ang = hash01(i, 442) * TAU + age * 0.0008;
            Vec3 p = ctr.add(Math.cos(ang) * rr, 6.0 + 16.0 * hash01(i, 443) + rr * 0.06, Math.sin(ang) * rr);
            if (p.distanceToSqr(c.eye) > 300 * 300) continue;
            double size = 34.0 + 34.0 * hash01(i, 444), roll = hash01(i, 445) * TAU, k = on * (0.4 + 0.6 * stir(age));
            if (c.shade()) GateDraw.sprite(c, p, size * 1.1, 0.42 * k, DECK_ABSORB, GateAtlas.SMOKE, roll);
            if (c.glow()) {
                GateDraw.sprite(c, p, size, 0.06 * k, DECK_BODY, GateAtlas.SMOKE, roll);
                GateDraw.sprite(c, p.add(0, -size * 0.25, 0), size * 0.8, 0.05 * k, i % 3 == 0 ? LILY_VIOLET : LILY_SKY, GateAtlas.SMOKE, roll + 1.1);
            }
        }
        // The eye of the vortex, and luminous threads winding into it along the arms.
        if (c.glow()) {
            double drain = age < CROWN_BURST ? smooth((age - DRAIN_START) / 20.0) : 0.5, st = stir(age);
            Vec3 eyeP = ctr.add(0, -6, 0);
            // While the bud drains the world the eye goes out, so the bud is the one light (owner, 2026-12-04: one spotlight, not two).
            double eyeK = age < DRAIN_START || age >= CROWN_BURST ? 1.0 : 1.0 - smooth((age - DRAIN_START) / 16.0);
            if (FX != null && eyeK > 0.01) FX.sprite(eyeP, 26.0 + 10.0 * drain, IceFx.GLOW, 330, CRYS_PALE, (0.22 + 0.3 * drain) * on * st * eyeK);
            if (eyeK > 0.01) GateDraw.halo(c, eyeP, 7.0 + 4.0 * drain, (0.35 + 0.4 * drain) * on * st * eyeK, WHITE);
            for (int arm = 0; arm < 4; arm++) {
                Vec3 prev = null;
                for (int q = 0; q <= 24; q++) {
                    double rr = (8.0 + (R * 0.8 - 8.0) * q / 24.0) * Math.max(0.3, cloudReach(age));
                    double ang = arm * TAU / 4 + Math.log(rr / 16.0) * 1.7 + vortexSpin(age) * Math.pow(16.0 / rr, 0.6);
                    Vec3 p = ctr.add(Math.cos(ang) * rr, -5.0 + q * 0.15, Math.sin(ang) * rr);
                    if (prev != null && p.distanceToSqr(c.eye) < 260 * 260) {
                        double k = (1.0 - q / 25.0) * (0.12 + 0.25 * drain) * on * st * (0.3 + 0.7 * eyeK);
                        GateDraw.streamer(c, prev, p, 0.8 + 2.2 * q / 24.0, arm % 2 == 0 ? CRYS_PALE : LILY_SKY, k, 0);
                    }
                    prev = p;
                }
            }
            // (owner, 2026-12-04: white columns and bands looked messy) no shafts of light from the eye.
        }
        // Frost lightning: every 17 ticks a spot of the deck lights up for a few ticks, a crawler of light running through it.
        if (c.glow() && age > 60) {
            int beat = (int) (age / 17);
            double a = age - beat * 17;
            if (a < 6 && hash01(beat, 431) < 0.8 && stir(age) > 0.5) {
                double ang = hash01(beat, 432) * TAU, rr = R * (0.2 + 0.7 * hash01(beat, 433));
                Vec3 p = ctr.add(Math.cos(ang) * rr, -4, Math.sin(ang) * rr);
                double k = 1.0 - a / 6.0;
                GateDraw.halo(c, p, 26.0, 0.45 * k * on, LILY_CORE);
                Vec3 prev = p;
                for (int j = 0; j < 8; j++) {
                    double aa = ang + (hash01(beat * 9 + j, 434) - 0.5) * 1.4;
                    Vec3 q = prev.add(Math.cos(aa) * 7.0, (hash01(beat * 9 + j, 435) - 0.5) * 3.0, Math.sin(aa) * 7.0);
                    GateDraw.streamer(c, prev, q, 0.35, WHITE, 0.8 * k * on, 0.4);
                    prev = q;
                }
            }
        }
    }

    /**
     * How far out the storm deck's clouds are at cutscene tick {@code age} (1 = where they sit): drawn in toward the bud while it drains
     * the world, flung far out by the bloom, settling back.
     */
    static double cloudReach(double age) {
        if (age < CROWN_BURST) return 1.0 - 0.8 * smooth((age - DRAIN_START) / (double) (DRAIN_END - DRAIN_START));
        double b = age - CROWN_BURST;
        return 0.2 + 1.6 * easeOut(b / 10.0) - 0.8 * smooth((b - 10.0) / 110.0);
    }

    /** How far the blue point of light has flown from the bud toward the lens, 0..1, over the last ticks before the bloom (owner,
     *  2026-12-04: the point moves, then a bright impact frame cuts to the flower opening). */
    static double dotFlight(double age) {
        // The point of light blazing up where it hangs, into the impact frame (owner, 2026-12-04): 0..1.
        double m = age < CROWN_BURST ? smooth((age - CROWN_BURST + 7.0) / 7.0) : 0.0;
        return m * m;
    }

    /** 1 while the world moves, 0 in the beat of stillness between the end of the drain and the bloom (owner, 2026-12-04). */
    static double stir(double age) {
        return age < CROWN_BURST ? 1.0 - smooth((age - DRAIN_END + 8.0) / 12.0) : smooth((age - CROWN_BURST) / 4.0);
    }

    /** How far the vortex has turned at its eye by cutscene tick {@code age}: slow, and winding up while the lily drains the world. */
    static double vortexSpin(double age) {
        double w = smooth((age - DRAIN_START + 10) / (DRAIN_END - DRAIN_START + 10));
        return age * 0.004 + 4.0 * w * w;
    }

    // ---------------------------------------------------------------- 4. glowing frost mist (shot 6)

    private static void emitMist(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g) {
        Vec3 site = s.castSite();
        double R = s.radiusBlocks();
        // Strong for the wide shots, thin once play resumes so the field stays readable.
        double k = age < CUTSCENE_TICKS ? 0.04 + 0.02 * smooth((age - WORLD_WIDE) / 20.0) : 0.02;
        double kb = age < CUTSCENE_TICKS ? 0.18 + 0.1 * smooth((age - WORLD_WIDE) / 20.0) : 0.06;
        double step = 11.0;
        int cells = (int) Math.ceil(R / step);
        for (int ix = -cells; ix <= cells; ix++) {
            for (int iz = -cells; iz <= cells; iz++) {
                double jx = hash01(ix * 97 + iz, 71) - 0.5, jz = hash01(ix * 89 + iz, 72) - 0.5;
                double x = site.x + (ix + jx) * step, z = site.z + (iz + jz) * step;
                double dist = Math.hypot(x - site.x, z - site.z);
                if (dist > R || dist > front) continue;
                double life = smooth((age - IceDomainSequence.waveArrival(dist, R) - 2.0) / 18.0);
                if (life <= 0) continue;
                double de = Math.hypot(x - c.eye.x, z - c.eye.z);
                if (de > 200) continue;
                double drift = age * 0.015 + hash01(ix, iz) * 9;
                double y = groundY(g, x, z, site.y) + 1.8 + 1.8 * hash01(iz, ix + 3) + Math.sin(drift) * 0.5;
                double size = 6.5 + 5.0 * hash01(ix + 5, iz);
                // Fade mist out as the camera nears it so it never fills the screen.
                double near = smooth((de - 6.0) / 14.0);
                int tint = ((ix + iz) & 3) == 0 ? LILY_VIOLET : ((ix ^ iz) & 1) == 0 ? LILY_SKY : ICE_CYAN;
                Vec3 mp = new Vec3(x + Math.cos(drift) * 1.5, y, z + Math.sin(drift) * 1.5);
                if (c.body()) GateDraw.sprite(c, mp.add(0, 0.8, 0), size * 1.3, kb * life * near, FOG_LOW, GateAtlas.SMOKE, drift * 0.7);
                if (c.glow()) GateDraw.sprite(c, mp, size, k * life * near, tint, GateAtlas.CLOUD, drift);
            }
        }
    }

    // ---------------------------------------------------------------- 5. ice column, spiky crown of glitter, the spike left standing (shots 5-6)

    /**
     * The ice lily at the heart of the domain (ref MUST-lily-bloom): a glittering stem rises with a closed bud (shot 5), the bud bursts
     * open into six huge translucent petals curling back at their tips, long stamens with dark anthers, dew dripping from the petal tips.
     * It stands in bloom for the whole domain as its source of power (a heart of light beating in the flower, light climbing the stem).
     * When the thaw reaches it, it breaks apart.
     */
    static void emitColumnAndCrown(GateDraw.Ctx c, Vec3 site, double age, double front) {
        emitColumnAndCrown(c, site, age, front, 0f);
    }

    /** Which way the lily nods (horizontal unit), from the caster's facing: a little to their right, so the camera can face it. */
    static Vec3 nodDir(float yaw) {
        double y = Math.toRadians(yaw) + 0.6;
        return new Vec3(-Math.sin(y), 0, Math.cos(y));
    }

    static final double NOD_TILT = 0.75, STEM_BEND = 10.0;

    /** A point on the stem's centre line at height {@code y} (0 foot .. H top): straight at the foot, arching toward {@code nod} near the top. */
    static Vec3 stemAt(Vec3 site, Vec3 nod, double y, double H) {
        double f = H <= 0 ? 0 : y / H;
        return site.add(nod.scale(STEM_BEND * Math.pow(f, 2.2) * Math.min(1.0, H / COLUMN_HEIGHT))).add(0, y, 0);
    }

    /** The lily's head: the top of its stem, and the frame its petals open in (its axis nodding over toward {@code nod}). */
    static Frame flowerFrame(Vec3 nod) {
        return Frame.of(new Vec3(0, Math.cos(NOD_TILT), 0).add(nod.scale(Math.sin(NOD_TILT))));
    }

    /** An orthonormal frame round {@code axis}: {@code dir(az)} runs round it. */
    record Frame(Vec3 axis, Vec3 u, Vec3 w) {
        static Frame of(Vec3 axis) {
            Vec3 a = axis.normalize();
            Vec3 ref = Math.abs(a.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 u = ref.cross(a).normalize();
            return new Frame(a, u, a.cross(u).normalize());
        }
        Vec3 dir(double az) { return u.scale(Math.cos(az)).add(w.scale(Math.sin(az))); }
        Vec3 side(double az) { return u.scale(-Math.sin(az)).add(w.scale(Math.cos(az))); }
    }

    static final Frame UPRIGHT = Frame.of(new Vec3(0, 1, 0));

    /**
     * The ice lily at the heart of the domain (ref MUST-lily-bloom): a glittering stem shoots up out of the snowflake with a closed bud,
     * arching over as it rises; the bud bursts open (CROWN_BURST) into six huge translucent petals curling back at their tips, the flower
     * nodding over to one side like the reference; long stamens with dark anthers; dew dripping from the tips. It stands in bloom for the
     * whole domain as its source of power. When the thaw reaches it, it breaks apart.
     */
    static void emitColumnAndCrown(GateDraw.Ctx c, Vec3 site, double age, double front, float yaw) {
        emitColumnAndCrown(c, site, age, front, yaw, null);
    }

    static void emitColumnAndCrown(GateDraw.Ctx c, Vec3 site, double age, double front, float yaw, Ground g) {
        if (age < COLUMN_START || front < 1.0) return;
        // (owner, 2026-12-07: odd effects in the spread) from the spread on the cameras fly among the crown's sweeping petals too
        petalsInPlay = age >= IceDomainSequence.SHOT_STARTS[6];
        double fall = clamp01(1.0 - front / 22.0);
        double stand = 1.0 - fall;
        double grown = clamp01((age - COLUMN_START) / (double) (STEM_UP - COLUMN_START));
        double rise = easeOut(grown);
        // (owner, 2026-12-06: "thay vì kéo dãn ra thì làm kiểu mấy cái dây leo cuộn xoáy tạo thành") the stem no longer stretches up: it
        // stands at its full height: its core rises as a pillar and vines coil up round it, their tips curled like tendrils; the bud forms
        // at the top as they arrive.
        double H = COLUMN_HEIGHT * (0.25 + 0.75 * stand);
        double crownIn = smooth((grown - 0.7) / 0.3);
        Vec3 nod = nodDir(yaw);
        Vec3 top = stemAt(site, nod, H, H);
        Frame head = flowerFrame(nod);
        double pulse = 0.5 + 0.5 * Math.sin(age * 0.12);
        // Seen from inside or right next to the stem (the caster stands where it grows), it thins out.
        double inside = 0.12 + 0.88 * smooth((Math.hypot(c.eye.x - site.x, c.eye.z - site.z) - trunkR(0, H, 0) * 0.7) / 6.0);
        // The stem (owner, 2026-12-06: the cut-crystal column was disliked outright - a different approach): five slender strands of
        // clear, smooth ice wound round each other as they rise, like a braided cord of glass, arching with the stem toward the nod;
        // at the foot they splay out and sink into the ice as roots; at the top they draw together into the calyx. Light runs up them.
        // (owner, 2026-12-06, again: "thân cây nhìn hơi rối") calmer: one smooth clear core, three slim strands winding slowly round it
        // (under one turn), each strand one even glass from root to top instead of a new pattern every segment.
        // (owner, 2026-12-07: "dây leo nhìn không đẹp, làm tự nhiên hơn") two slim tendrils climbing loosely, not a rope of four wound tight
        // (owner, after r113: "thiếu mấy cái dây leo là lộ cái thân cây xấu") back to enough of them to clothe the core, but each its own:
        // its own thickness, reach and lazy wander, none a perfect coil
        int segs = 24, sides = 7, strands = 5;
        // (owner, 2026-12-06, third time: "thân trụ mọc lên, xong rồi có mấy cái dây leo mọc cao theo bám tròn vào") the core rises first, a
        // clear pillar shooting up out of the ice; the vines follow it up, coiling tight round it as they climb, the first leading
        double coreTop = easeOut(clamp01(grown / 0.5)), coreIn = smooth(grown / 0.06);
        double[] climb = new double[strands];
        // (owner, after r115: "dây leo nên sớm hơn nhiều") they set off just behind the core, not once it is half up
        for (int k = 0; k < strands; k++) climb[k] = (0.82 + 0.18 * hash01(k, 917)) * easeOut(clamp01((grown - 0.04 - 0.025 * k) / 0.6));
        // while climbing the coils wind on round it; they settle as they reach the top
        double spin = 1.4 * (1.0 - rise) * (1.0 - rise);
        if (FX != null) {
            if (coreTop > 0.03 && coreIn > 0.01) {
                int n = 26;
                Vec3[] cp = new Vec3[n + 1];
                double[] cr = new double[n + 1], ca = new double[n + 1];
                for (int j = 0; j <= n; j++) {
                    double f = coreTop * j / n, y = H * f;
                    cp[j] = stemAt(site, nod, y, H);
                    double cap = coreTop >= 0.999 ? 1.0 : Math.sqrt(Math.max(0.0, 1.0 - Math.pow((double) j / n, 12)));
                    cr[j] = trunkR(y, H, 0) * 0.8 * cap;   // (r119 review: a thin stem) fuller
                    ca[j] = 0.5 * inside * coreIn;
                }
                crystalTube(cp, cr, ca, 10, 40, CRYS_SKY, CRYS_CORE);
            }
            for (int k = 0; k < strands; k++) {
                double cl = climb[k];
                if (cl < 0.01) continue;
                int n = 32;
                Vec3[] vp = new Vec3[n + 1];
                double[] vr = new double[n + 1], va = new double[n + 1];
                for (int j = 0; j <= n; j++) {
                    double f = cl * j / n;
                    Vec3[] at = vineAt(site, nod, H, k, strands, f, cl, spin);
                    vp[j] = at[0];
                    double tipness = at[1].x, root = at[1].y;
                    vr[j] = trunkR(H * f, H, 0) * (0.2 + 0.1 * hash01(k, 919) + 0.06 * root) * (1.0 - 0.8 * tipness) * (1.0 - 0.45 * f);   // tapering as they climb
                    va[j] = 0.55 * inside;
                }
                crystalTube(vp, vr, va, 8, 44 + k, k % 2 == 1 ? LILY_SKY : CRYS_PALE, CRYS_CORE);
            }
        }
        if (c.glow() && FX != null) {
            for (int k = 0; k < strands; k++)
                for (int m = 0; m < 4; m++) {
                    double ph = (age * 0.012 + m / 4.0 + k * 0.13) % 1.0, f = (0.08 + 0.9 * ph) * climb[k];
                    Vec3 p = vineAt(site, nod, H, k, strands, f, climb[k], spin)[0];
                    FX.sprite(p, trunkR(H * f, H, 0) * 1.4, IceFx.GLOW, 290 + k, CRYS_CORE, 0.35 * Math.sin(Math.PI * ph) * inside);
                }
            // light at the rising tip of the core, and at each climbing vine's tip
            if (coreTop > 0.02 && coreTop < 0.999)
                FX.sprite(stemAt(site, nod, H * coreTop, H), 3.0, IceFx.GLOW, 295, CRYS_CORE, 0.7 * (1.0 - coreTop) * inside);
            for (int k = 0; k < strands; k++)
                if (climb[k] > 0.01 && climb[k] < 0.999)
                    FX.sprite(vineAt(site, nod, H, k, strands, climb[k], climb[k], spin)[0], 2.2, IceFx.GLOW, 296 + k, CRYS_CORE, 0.5 * (1.0 - climb[k]) * inside);
        }
        // the ring the calyx grows from: round the top of the stem
        Vec3[][] ring = new Vec3[segs + 1][sides + 1];
        for (int i = 0; i <= sides; i++) {
            double a = 0.3 + i * TAU / sides, r = trunkR(H, H, 0);
            ring[segs][i] = top.add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        // The calyx (owner, 2026-12-04: stem and flower did not join): the stem's last ring turns into a faceted cup along the flower's axis,
        // closing over its top, with five sepals curling down over the join.
        Vec3 crown = top.add(head.axis().scale(1.6));
        if (FX != null && crownIn > 0.02) {
            Vec3 ax = head.axis();
            Vec3[] r0 = ring[segs], r1 = new Vec3[sides + 1], r2 = new Vec3[sides + 1];
            for (int i = 0; i <= sides; i++) {
                Vec3 d = r0[i].subtract(top);
                Vec3 dp = d.subtract(ax.scale(d.dot(ax)));
                dp = dp.lengthSqr() < 1e-6 ? head.u() : dp.normalize();
                r1[i] = top.add(ax.scale(1.1 * crownIn)).add(dp.scale(trunkR(H, H, 0) * (1.0 + 0.35 * crownIn) * (i % 2 == 0 ? 1.06 : 0.94)));
                r2[i] = top.add(ax.scale(2.4 * crownIn)).add(dp.scale(trunkR(H, H, 0) * (1.0 - 0.25 * crownIn)));
            }
            Vec3 apex = top.add(ax.scale(3.0 * crownIn));
            for (int i = 0; i < sides; i++) {
                double x0 = (double) i / sides, x1 = (double) (i + 1) / sides;
                facet(true, r0[i], r0[i + 1], r1[i + 1], r1[i], IceFx.CRYSTAL, 48 + i, CRYS_PALE, 0.6, 0.7, x0, x1, 0, 0.4);
                facet(false, r0[i], r0[i + 1], r1[i + 1], r1[i], IceFx.CRYSTAL, 48 + i, CRYS_PALE, 0.6, 0.7, x0, x1, 0, 0.4);
                facet(true, r1[i], r1[i + 1], r2[i + 1], r2[i], IceFx.CRYSTAL, 48 + i, CRYS_CORE, 0.55, 0.8, x0, x1, 0.4, 0.8);
                facet(false, r1[i], r1[i + 1], r2[i + 1], r2[i], IceFx.CRYSTAL, 48 + i, CRYS_CORE, 0.55, 0.8, x0, x1, 0.4, 0.8);
                facet(true, r2[i], r2[i + 1], apex, apex, IceFx.CRYSTAL, 48 + i, CRYS_CORE, 0.5, 0.9, x0, x1, 0.8, 1.0);
            }
            double sep = easeOut((age - CROWN_BURST + 6.0) / 16.0) * stand;
            for (int k = 0; k < 5 && sep > 0.02; k++) {
                petal(top.add(ax.scale(0.6)), head, k * TAU / 5 + 0.9, 9.0 * sep, 2.2 * sep, 1.25, 1.2, 0.8, 0.8, 90 + k, 6, 2);
            }
        }
        // Long ice leaves sweeping out from the foot of the stem.
        if (rise > 0.2) {
            double leaf = easeOut((rise - 0.2) / 0.6) * stand;
            for (int k = 0; k < 5; k++) {
                double az = k * TAU / 5 + 0.4 + hash01(k, 171) * 0.5;
                Vec3 base = site.add(0, H * (0.04 + 0.1 * hash01(k, 172)), 0);
                petal(base, UPRIGHT, az, (9.0 + 5.0 * hash01(k, 173)) * leaf, 1.5 * leaf, 0.55, 1.0, 0.85 * Math.max(inside, 0.6), 0.6, 20 + k);
            }
        }
        if (c.glow() && rise > 0.05) {
            // The lily holds the domain up: a soft aura breathing round its root and its stem, wide faint rings of it rolling slowly out over
            // the ice toward the veins, and motes of light drifting out and up from it (owner, 2026-12-03: an aura and the energy that keeps
            // the barrier, not a neon tube with light running up it).
            double breath = 0.5 + 0.5 * Math.sin(age * 0.07);
            Vec3 root = site.add(0, 1.0, 0);
            double away = smooth((Math.sqrt(root.distanceToSqr(c.eye)) - 4.0) / 14.0);
            if (FX != null) {
                FX.sprite(root, 9.0 + 2.0 * breath, IceFx.GLOW, 270, LILY_CORE, (0.35 + 0.15 * breath) * stand * inside * away);
                FX.sprite(root.add(0, 2.0, 0), 22.0 + 4.0 * breath, IceFx.GLOW, 271, LILY_SKY, (0.16 + 0.08 * breath) * stand * away);
                for (int k = 1; k <= 4; k++) {
                    Vec3 cy = stemAt(site, nod, H * k / 5.0, H);
                    FX.sprite(cy, trunkR(H * k / 5.0, H, 0) * 3.2, IceFx.GLOW, 272 + k, k % 2 == 0 ? LILY_SKY : LILY_BLUE, (0.08 + 0.04 * breath) * stand * inside);
                }
            }
            for (int k = 0; k < 3; k++) {
                double ph = (age * 0.006 + k / 3.0) % 1.0;
                double rr = 4.0 + 46.0 * ph, ra = 0.32 * Math.sin(Math.PI * ph) * stand;
                int ringSegs = 48;
                for (int s = 0; s < ringSegs && ra > 0.01; s++) {
                    double a0 = s * TAU / ringSegs, a1 = (s + 1) * TAU / ringSegs;
                    Vec3 o0 = site.add(Math.cos(a0) * rr, 0.2, Math.sin(a0) * rr), o1 = site.add(Math.cos(a1) * rr, 0.2, Math.sin(a1) * rr);
                    Vec3 n0 = site.add(Math.cos(a0) * rr * 0.8, 0.2, Math.sin(a0) * rr * 0.8), n1 = site.add(Math.cos(a1) * rr * 0.8, 0.2, Math.sin(a1) * rr * 0.8);
                    GateDraw.gradient(c, n0, n1, o1, o0, LILY_SKY, 0, 0, ra, ra);
                }
            }
            for (int i = 0; i < 90; i++) {
                double ph = (age * (0.004 + 0.004 * hash01(i, 281)) + hash01(i, 282)) % 1.0;
                double ang = hash01(i, 283) * TAU + ph * 0.8;
                double rr = 2.0 + 18.0 * ph * (0.5 + hash01(i, 284));
                Vec3 p = site.add(Math.cos(ang) * rr, 0.6 + ph * (6.0 + 14.0 * hash01(i, 285)), Math.sin(ang) * rr);
                double tw = 0.5 + 0.5 * Math.sin(age * 0.2 + i * 1.7);
                GateDraw.sprite(c, p, 0.3 + 0.3 * hash01(i, 286), Math.sin(Math.PI * ph) * tw * stand, i % 3 == 0 ? LILY_SKY : WHITE, GateAtlas.STAR, i);
            }
        }
        // The light gathered in the heart runs down the stem to the root, and the frost goes out from there; after, pulses keep running down.
        if (c.glow() && age > DRAIN_START) {
            double v = (age - ENERGY_DOWN) / (double) (WAVE_START - ENERGY_DOWN);
            if (v < 0.0) {
                double gather = age < CROWN_BURST ? smooth((age - DRAIN_START) / (double) (DRAIN_END - DRAIN_START))
                        : smooth((age - CROWN_BURST - 4) / (double) (ENERGY_DOWN - CROWN_BURST - 4));
                Vec3 heart = budHeart(top, head, age, crownIn, stand);
                double beat = 1.0 + 0.18 * Math.sin(age * (0.5 + 0.5 * gather)) * gather * stir(age);
                // In the beat of stillness (owner, 2026-12-04) the light draws in to one point of blue fire in the bud, flaring just before it bursts.
                double hk = age < CROWN_BURST ? 1.0 - stir(age) : 0.0;
                beat *= 1.0 - 0.6 * hk;
                GateDraw.halo(c, heart, (1.5 + 2.5 * gather) * beat, 0.7 * gather * stand, WHITE);   // small: the bud must read through it (owner)
                GateDraw.halo(c, heart, (4.0 + 6.0 * gather) * beat, 0.25 * gather * stand, ICE_CYAN);
                // The point of light in the quiet is drawn on the screen by the ink pass (owner, 2026-12-04: a light, not the bud).
                if (FX != null) FX.sprite(heart, (5.0 + 7.0 * gather) * beat, IceFx.GLOW, 320, CRYS_PALE, 0.35 * gather * stand);
                // Light streaming in to it from all round, faster as it fills.
                for (int i = 0; i < 18; i++) {
                    double ph = (age * (0.02 + 0.02 * gather) + hash01(i, 341)) % 1.0;
                    double az = hash01(i, 342) * TAU, el = (hash01(i, 343) - 0.3) * 1.6;
                    Vec3 dir = head.dir(az).scale(Math.cos(el)).add(head.axis().scale(Math.sin(el)));
                    double r0 = (14.0 + 18.0 * hash01(i, 344)) * (1.0 - ph * ph);
                    Vec3 a = heart.add(dir.scale(r0)), b = heart.add(dir.scale(Math.max(0.0, r0 - 4.0 - 4.0 * gather)));
                    GateDraw.streamer(c, a, b, 0.12 + 0.1 * gather, i % 3 == 0 ? ICE_CYAN : WHITE, 0.45 * gather * Math.sin(Math.PI * ph) * stand * stir(age), 0);
                }
                // The world drained (owner, 2026-12-04): light lifting off the land all round, far past the domain, and flowing in long
                // swirling curves up into the heart; more and faster as it fills.
                // It starts as the bud closes and draws ever faster (owner, 2026-12-04): the flow's clock runs at 1.3x, rising to 3.9x by DRAIN_END.
                // Not faded in (owner, 2026-12-04): first single motes of light lift off the land and are drawn in, more and more of them,
                // their trails growing until they run together into streams.
                double drain = (1.0 - smooth((age - DRAIN_END + 8.0) / 10.0)) * stand;   // spent by DRAIN_END
                double du = clamp01((age - DRAIN_START) / (double) (DRAIN_END - DRAIN_START));
                double flow = 0.9 * (age + 1.0 / 3.0 * (DRAIN_END - DRAIN_START) * du * du * du);   // the integral of 0.9 * (1 + u^2): calmer (owner, 2026-12-04)
                double grow = age < DRAIN_START ? 0.0 : clamp01((age - DRAIN_START) / 44.0);
                double joined = 5.0 + 35.0 * smooth(grow / 0.8);   // how many streams are running
                int tail = (int) Math.round(7.0 * grow * grow);    // a mote at first, a stream at the end
                for (int i = 0; i < 40 && drain > 0.01 && age >= DRAIN_START; i++) {
                    double join = clamp01(joined - i);
                    if (join <= 0.0) break;
                    double ph = (flow * (0.012 + 0.01 * hash01(i, 361)) + hash01(i, 362)) % 1.0;
                    double az = hash01(i, 363) * TAU, far = 40.0 + 90.0 * hash01(i, 364);
                    double px = site.x + Math.cos(az) * far, pz = site.z + Math.sin(az) * far;
                    Vec3 p0 = new Vec3(px, groundY(g, px, pz, site.y) + 0.4, pz);
                    if (p0.distanceToSqr(c.eye) > 240 * 240) continue;
                    Vec3 ctrl = new Vec3(site.x + Math.cos(az + 1.0) * far * 0.55, site.y + heart.subtract(site).y * 0.3 + 12.0 * hash01(i, 365), site.z + Math.sin(az + 1.0) * far * 0.55);
                    double ends = smooth(ph / 0.15) * (1.0 - smooth((ph - 0.85) / 0.15)) * join;
                    int col = i % 3 == 0 ? LILY_SKY : i % 3 == 1 ? CRYS_PALE : WHITE;
                    Vec3 prev = null;
                    for (int q = 0; q <= tail; q++) {
                        double sq = ph - q * 0.03;
                        if (sq < 0) break;
                        double m = 1.0 - sq;
                        Vec3 p = p0.scale(m * m).add(ctrl.scale(2 * m * sq)).add(heart.scale(sq * sq));
                        if (q == 0) GateDraw.sprite(c, p, 0.5 + 0.5 * (1.0 - grow), 0.95 * ends * drain, col, GateAtlas.STAR, i + age * 0.05);
                        if (prev != null) GateDraw.streamer(c, prev, p, 0.3 + 0.45 * (1.0 - q / 8.0), col, 0.85 * (1.0 - q / 8.0) * ends * drain, 0);
                        prev = p;
                    }
                }
                for (int i = 0; i < 160 && drain > 0.01; i++) {
                    double ph = (age * (0.02 + 0.015 * hash01(i, 371)) + hash01(i, 372)) % 1.0;
                    double az = hash01(i, 373) * TAU, far = 8.0 + 110.0 * Math.sqrt(hash01(i, 374));
                    double px = site.x + Math.cos(az) * far, pz = site.z + Math.sin(az) * far;
                    Vec3 p = new Vec3(px, groundY(g, px, pz, site.y) + 0.3 + ph * 7.0, pz);
                    if (p.distanceToSqr(c.eye) > 160 * 160) continue;
                    GateDraw.sprite(c, p, 0.25 + 0.25 * hash01(i, 375), Math.sin(Math.PI * ph) * 0.5 * drain, i % 2 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
                }
                // Rings closing on it.
                for (int k = 0; k < 2; k++) {
                    double ph = (age * 0.05 + k * 0.5) % 1.0, rr = 22.0 * (1.0 - ph) + 1.0;
                    Vec3 prev = null;
                    for (int s = 0; s <= 32; s++) {
                        Vec3 p = heart.add(head.dir(s * TAU / 32).scale(rr));
                        if (prev != null) GateDraw.streamer(c, prev, p, 0.15, CRYS_PALE, 0.6 * gather * ph * stand, 0);
                        prev = p;
                    }
                }
            } else if (v <= 1.0) {
                double y = H * (1.0 - energyFall(age));
                Vec3 eh = stemAt(site, nod, y, H);
                GateDraw.halo(c, eh, 6.0, 0.95 * stand, WHITE);
                if (FX != null) FX.sprite(eh, 16.0, IceFx.GLOW, 321, CRYS_PALE, 0.5 * stand);
                // Its trail up the stem, and three threads of light winding round the stem behind it.
                Vec3 prev = eh;
                for (int q = 1; q <= 10; q++) {
                    double yy = Math.min(H, y + q * 2.2);
                    Vec3 p = stemAt(site, nod, yy, H);
                    GateDraw.streamer(c, prev, p, 0.9 * (1.0 - q / 11.0), CRYS_PALE, 0.8 * (1.0 - q / 11.0) * stand, 0);
                    prev = p;
                }
                for (int th = 0; th < 3; th++) {
                    Vec3 pv = null;
                    for (int q = 0; q <= 12; q++) {
                        double yy = Math.min(H, y + q * 1.6);
                        double r = trunkR(yy, H, 0) + 1.2;
                        double ang = th * TAU / 3 + yy * 0.35 - age * 0.3;
                        Vec3 p = stemAt(site, nod, yy, H).add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
                        if (pv != null) GateDraw.streamer(c, pv, p, 0.18, WHITE, 0.7 * (1.0 - q / 13.0) * stand, 0);
                        pv = p;
                    }
                }
            }
            double burst = age - ENERGY_DOWN;
            if (burst >= 0 && burst < 14) {
                double k = 1.0 - burst / 14.0, rr = 4.0 + 46.0 * (1.0 - k * k);
                Vec3 heart = top.add(head.axis().scale(3.0)), prev = null;
                GateDraw.halo(c, heart, 10.0 + 20.0 * (1.0 - k), 0.9 * k * stand, WHITE);
                for (int s = 0; s <= 48; s++) {
                    Vec3 p = heart.add(head.dir(s * TAU / 48).scale(rr));
                    if (prev != null) GateDraw.streamer(c, prev, p, 0.6 * k + 0.1, WHITE, 0.8 * k * stand, 0);
                    prev = p;
                }
            }
            double landed = age - WAVE_START;
            if (landed >= 0 && landed < 24) {
                double k = 1.0 - landed / 24.0;
                GateDraw.halo(c, site.add(0, 1.0, 0), 8.0 + 30.0 * (1.0 - k * k), 0.55 * k * stand, WHITE);
            }
            if (age > WAVE_START + 10) {
                for (int j = 0; j < 3; j++) {
                    double ph = (age * 0.008 + j / 3.0) % 1.0;
                    Vec3 p = stemAt(site, nod, H * (1.0 - ph), H);
                    GateDraw.halo(c, p, 3.0, 0.5 * Math.sin(Math.PI * ph) * stand, CRYS_PALE);
                }
            }
        }
        // Three lilies growing from the foot of the stem, leaning out, big enough to clothe its bare lower length (owner, 2026-12-03).
        for (int k = 0; k < 3 && age > WAVE_START; k++) {   // they come up as the frost goes out (owner, 2026-12-04)
            double bloom = easeOut((age - WAVE_START - 2.0 - 6.0 * k) / 22.0) * stand;
            if (bloom <= 0.02) continue;
            // Placed round the caster's facing (owner, 2026-12-04: the giant stood in the way of the glide home, which comes in from behind
            // and to the right, and ends looking ahead): the small one there, the middling one off to the left, the giant behind and left.
            double fy = Math.toRadians(yaw), fx = -Math.sin(fy), fz = Math.cos(fy), sx = -fz, sz = fx;
            double[][] at = {{-0.6, 0.45}, {0.15, -1.0}, {-0.8, -0.6}};
            double az = Math.atan2(at[k][0] * fz + at[k][1] * sz, at[k][0] * fx + at[k][1] * sx);
            double big = k == 0 ? 1.0 : k == 1 ? 1.8 : 3.0, out = 2.5 * (0.6 + 0.4 * big);
            Vec3 foot = new Vec3(site.x + Math.cos(az) * out, groundY(g, site.x + Math.cos(az) * out, site.z + Math.sin(az) * out, site.y), site.z + Math.sin(az) * out);
            double tall = 10.0 * big * (0.4 + 0.6 * bloom);
            Vec3 lean = new Vec3(Math.cos(az) * 0.55, 1.0, Math.sin(az) * 0.55).normalize();
            Vec3 heart = foot.add(lean.scale(tall));
            double len = 13.0 * big * bloom;
            limb(c, foot, heart, 0.7 * big, 0.45 * big, 0.8);
            Frame f = Frame.of(lean.add(0, 0.4, 0).normalize());
            for (int p = 0; p < 6; p++) {
                boolean outer = p % 2 == 0;
                double pl = len * (outer ? 1.0 : 0.86);
                petal(heart, f, p * TAU / 6 + hash01(k, 304) * 2.0, pl, pl * (outer ? 0.2 : 0.23), bloom * (outer ? 1.0 : 0.86), 1.0, 0.9, 0.9, 60 + k * 6 + p, 8, 2);
            }
            if (c.glow() && FX != null) FX.sprite(heart, len * 0.7, IceFx.GLOW, 300 + k, CRYS_PALE, 0.25 * bloom / Math.sqrt(big));
        }
        // The flower: a closed bud while the stem rises, bursting open at CROWN_BURST, swaying very slowly once in bloom.
        double b = age - CROWN_BURST;
        double open = b < 0 ? 0.0 : easeOut(b / 14.0) * (1.0 + 0.06 * Math.sin(Math.min(1.0, b / 20.0) * Math.PI));
        // The closed bud swells as the world's light packs into it.
        double swell = b < 0 ? 0.14 * smooth((age - DRAIN_START) / (double) (DRAIN_END - DRAIN_START)) * (1.0 + 0.08 * Math.sin(age * 0.9) * stir(age)) : 0.0;
        double size = (0.35 + swell + 0.65 * easeOut(Math.max(0.0, b) / 10.0)) * crownIn * stand;
        double sway = 0.03 * Math.sin(age * 0.02);
        for (int k = 0; k < 6; k++) {
            boolean outer = k % 2 == 0;
            double az = k * TAU / 6 + 0.3 + sway;
            double len = CROWN_RADIUS * (outer ? 1.0 : 0.88) * size;
            double width = len * (outer ? 0.19 : 0.22);
            petal(crown, head, az, len, width, open * (outer ? 1.0 : 0.86), 1.0, 0.95, 1.0, k);
        }
        if (b >= 0.0) {
            // Stamens with dark anthers and the pistil, rising from the heart of the flower.
            double st = easeOut((b - 4.0) / 16.0) * stand;
            for (int k = 0; k < 7 && st > 0; k++) {
                boolean pistil = k == 6;
                double az = k * TAU / 6 + 0.55;
                double len = (pistil ? 26.0 : 20.0 + 4.0 * hash01(k, 181)) * st;
                // (owner, 2026-12-06: the filaments had gaps between their pieces) one smooth tapering tube each, rooted inside the heart
                int ns = 10;
                Vec3[] fil = new Vec3[ns + 1];
                double[] fr = new double[ns + 1], fa = new double[ns + 1];
                fil[0] = crown.subtract(head.axis().scale(1.2));
                fr[0] = pistil ? 0.7 : 0.5;
                fa[0] = 0.9;
                for (int s = 1; s <= ns; s++) {
                    double u = (double) s / ns;
                    double out = pistil ? 0.0 : (0.12 * Math.min(1.0, u * 3.0) + 0.45 * u * u);
                    fil[s] = crown.add(head.dir(az).scale(out * len)).add(head.axis().scale(u * len * (pistil ? 1.0 : 0.85)));
                    fr[s] = pistil ? 0.6 - 0.15 * u : 0.42 - 0.16 * u;
                    fa[s] = 0.9;
                }
                solidTube(c, fil, fr, fa, 8, ICE_EDGE, ICE_BRIGHT);
                Vec3 prev = fil[ns];
                if (pistil) {
                    if (c.glow()) GateDraw.halo(c, prev, 2.0, 0.6 * st, WHITE);
                } else {
                    Vec3 side = head.side(az).scale(0.8 * st);
                    anther(c, prev.subtract(side), prev.add(side), 0.32 * st);
                }
            }
            if (c.glow()) {
                // The heart of the flower, beating.
                double heart = (0.22 + 0.14 * pulse) * stand * clamp01(b / 6.0);
                Vec3 core = top.add(head.axis().scale(3.0));
                if (FX != null) {
                    for (int k = 0; k < 6; k++) {
                        Vec3 mid = petalPoint(crown, head, k * TAU / 6 + 0.3 + sway, CROWN_RADIUS * size, open, 1.0, 0.45);
                        FX.sprite(mid, CROWN_RADIUS * size * 0.32, IceFx.GLOW, 3 + k, CRYS_SKY, 0.14 * open * stand);
                    }
                    FX.sprite(core, 5.0 + 2.5 * pulse, IceFx.GLOW, 1, WHITE, heart);
                    FX.sprite(core.add(head.axis()), 16.0 + 3.0 * pulse, IceFx.GLOW, 2, CRYS_PALE, heart * 0.5);
                }
                if (b < 8.0) GateDraw.halo(c, core, 26.0 * (1.0 - b / 8.0) + 6.0, 0.7 * (1.0 - b / 8.0), WHITE);
                // Glitter drifting round the open flower.
                for (int i = 0; i < 320; i++) {
                    double a = hash01(i, 191) * TAU + age * (0.004 + 0.004 * hash01(i, 192));
                    double r = CROWN_RADIUS * size * (0.2 + 0.9 * hash01(i, 193));
                    double y = top.y + (hash01(i, 194) - 0.3) * 20.0 + Math.sin(age * 0.02 + i) * 1.5;
                    double tw = Math.abs(Math.sin(age * 0.3 + i * 1.3));
                    GateDraw.sprite(c, new Vec3(top.x + Math.cos(a) * r, y, top.z + Math.sin(a) * r), 0.25 + 0.35 * hash01(i, 195), 0.6 * tw * open * stand, i % 3 == 0 ? LILY_VIOLET : i % 3 == 1 ? LILY_SKY : WHITE, GateAtlas.STAR, i);
                }
                // Dew dripping from the petal tips, hanging on a thread of water before it falls.
                for (int k = 0; k < 6 && open > 0.6; k++) {
                    Vec3 tip = petalTip(crown, head, k * TAU / 6 + 0.3 + sway, CROWN_RADIUS * (k % 2 == 0 ? 1.0 : 0.88) * size, open * (k % 2 == 0 ? 1.0 : 0.86), 1.0);
                    for (int d = 0; d < 3; d++) {
                        double ph = (age * (0.012 + 0.006 * hash01(k, 200 + d)) + hash01(k * 3 + d, 201)) % 1.0;
                        double drop = ph < 0.35 ? 0.0 : (ph - 0.35) / 0.65;
                        Vec3 p = tip.add((d - 1) * 0.6, -0.4 - drop * drop * Math.max(1.0, tip.y - site.y), 0);
                        GateDraw.halo(c, p, 0.7 + 0.4 * clamp01(ph / 0.35), 0.9 * stand, WHITE);
                        if (drop > 0) GateDraw.streamer(c, p, p.add(0, 2.5 + 4.0 * drop, 0), 0.1, ICE_BRIGHT, 0.6 * stand * (1 - drop), 0);
                        else GateDraw.streamer(c, tip, p, 0.06, LILY_SKY, 0.5 * stand, 0);
                    }
                }
            }
        }
        for (int i = 0; i < 90 && fall > 0.0; i++) {
            double a = hash01(i, 131) * TAU, y0 = COLUMN_HEIGHT * hash01(i, 132), out = 3.0 + CROWN_RADIUS * 0.8 * hash01(i, 133);
            double ph = clamp01(fall * 1.4 - hash01(i, 134) * 0.4);
            Vec3 p = site.add(Math.cos(a) * out * ph, y0 * (1.0 - ph * ph), Math.sin(a) * out * ph);
            spike(c, p, new Vec3(Math.cos(a + ph * 7), 0.5, Math.sin(a + ph * 7)).normalize(), (1.2 + 2.4 * hash01(i, 135)) * (1 - ph), 0.35, 0.9 * (1 - ph));
            if (c.glow()) GateDraw.sprite(c, p, 0.6, 0.8 * (1 - ph), WHITE, GateAtlas.STAR, i);
        }
    }

    /**
     * Where the light gathers and the world is drawn in (owner, 2026-12-06: at the tip of the bud): while the bud is closed, just inside the
     * point where its six petals meet; once open, the flower's heart just above the stem.
     */
    static Vec3 budHeart(Vec3 top, Frame head, double age, double rise, double stand) {
        if (age >= CROWN_BURST) return top.add(head.axis().scale(3.0));
        Vec3 crown = top.add(head.axis().scale(1.6));
        double swell = 0.14 * smooth((age - DRAIN_START) / (double) (DRAIN_END - DRAIN_START));
        double size = (0.35 + swell) * rise * stand;
        Vec3 sum = Vec3.ZERO;
        for (int k = 0; k < 6; k++)
            sum = sum.add(petalPoint(crown, head, k * TAU / 6 + 0.3, CROWN_RADIUS * (k % 2 == 0 ? 1.0 : 0.88) * size, 0.0, 1.0, 0.94));
        return sum.scale(1.0 / 6.0);
    }

    /**
     * A point {@code f} (0 root .. 1 top) up vine {@code k} of {@code n} that has climbed to {@code g}: {point, (tipness, root, 0)}. The vines
     * coil tight round the core two turns and more, splay out into roots at the foot, draw in to the calyx at the top; the last stretch below a
     * climbing tip swings out and curls round like a tendril reaching for a hold, straightening as it is overtaken.
     */
    static Vec3[] vineAt(Vec3 site, Vec3 nod, double H, int k, int n, double f, double g, double spin) {
        // (owner, 2026-12-06, third time) the vines hug the core: each coils tight round it from a root splayed on the ice, winding one way
        // and the other in turn, each at its own pitch, so they cross; the climbing tip lifts off it a little and curls like a tendril
        double R = trunkR(H * f, H, 0), root = Math.pow(1.0 - smooth(f / 0.12), 2);
        double tip = g >= 0.999 ? 0.0 : clamp01((f - (g - 0.1)) / 0.1);
        double curl = tip * tip;
        double hand = k % 2 == 0 ? 1.0 : -1.0, turns = 0.6 + 0.6 * hash01(k, 911);   // a lazy turn or so, each its own
        // a climbing plant wanders: its pitch eases and quickens, and it lifts off the core and lies back on it as it goes
        double wander = 0.35 * Math.sin(f * (5.0 + 3.0 * hash01(k, 915)) + 6.0 * hash01(k, 914));
        double turn = k * TAU / n + 0.6 * hash01(k, 913) + hand * (f * TAU * turns + wander + spin + curl * 1.6);
        double off = R * (0.8 + 0.8 * root + 0.12 * Math.sin(f * 11.0 + 5.0 * k)) * (1.0 - 0.3 * smooth((f - 0.86) / 0.14)) + R * 0.6 * curl;
        Vec3 p = stemAt(site, nod, H * f, H).add(Math.cos(turn) * off, -0.8 * root, Math.sin(turn) * off);
        return new Vec3[]{p, new Vec3(tip, root, 0)};
    }

    /** How far (0 heart .. 1 root) the flower's light has run down the stem at cutscene tick {@code age}: slow off the heart, faster as it falls. */
    static double energyFall(double age) {
        double v = clamp01((age - ENERGY_DOWN) / (double) (WAVE_START - ENERGY_DOWN));
        return v * v * (1.6 - 0.6 * v);
    }

    /**
     * One flat facet of cut crystal: the triangle of cell (p00, p10, p11, p01) on the p00-p11 diagonal ({@code upper}: p00 p10 p11, else
     * p00 p11 p01), shaded flat by its own normal: lit by a key light, a sharp glint where it mirrors the light into the eye, brighter at
     * grazing angles. The material's local coordinates run x0..x1, y0..y1 over the cell.
     */
    static void facet(boolean upper, Vec3 p00, Vec3 p10, Vec3 p11, Vec3 p01, int effect, int pattern, int tone, double alpha, double glow,
                      double x0, double x1, double y0, double y1) {
        if (FX == null) return;
        Vec3 a = p00, b = upper ? p10 : p11, d = upper ? p11 : p01;
        Vec3 n = b.subtract(a).cross(d.subtract(a));
        if (n.lengthSqr() < 1e-10) return;
        n = n.normalize();
        Vec3 v = FX.eye().subtract(a.add(b).add(d).scale(1.0 / 3.0));
        v = v.lengthSqr() < 1e-8 ? new Vec3(0, 1, 0) : v.normalize();
        double ndv = n.dot(v);
        if (ndv < 0) { n = n.scale(-1); ndv = -ndv; }
        double lam = Math.abs(n.dot(KEY_LIGHT));
        double spec = Math.pow(Math.max(0.0, n.dot(KEY_LIGHT.add(v).normalize())), 28);
        double fres = Math.pow(1.0 - ndv, 3);
        int body = mix(mix(tone, ICE_EDGE, 0.35 * (1.0 - lam)), WHITE, 0.2 * fres);
        int lit = mix(tone, WHITE, Math.min(1.0, spec * 1.4 + fres * 0.3));
        double bodyA = alpha * (0.7 + 0.3 * fres), litA = glow * (0.14 + 0.95 * spec + 0.25 * fres);
        if (upper) {
            FX.quad(false, p00, p10, p11, p11, effect, pattern, body, body, body, body, bodyA, x0, x1, y0, y1);
            FX.quad(true, p00, p10, p11, p11, effect, pattern, lit, lit, lit, lit, litA, x0, x1, y0, y1);
        } else {
            FX.quad(false, p00, p00, p11, p01, effect, pattern, body, body, body, body, bodyA, x0, x1, y0, y1);
            FX.quad(true, p00, p00, p11, p01, effect, pattern, lit, lit, lit, lit, litA, x0, x1, y0, y1);
        }
    }

    static final Vec3 KEY_LIGHT = new Vec3(0.35, 0.85, 0.4).normalize();

    /** The point a petal's centre line has reached at its tip (same curve as {@link #petal}). */
    static Vec3 petalTip(Vec3 base, Frame f, double az, double len, double open, double curl) {
        return petalPoint(base, f, az, len, open, curl, 1.0);
    }

    /**
     * A point on a petal's centre line at {@code s} (0 base .. 1 tip), in frame {@code f}: it leaves the heart steeply, arches out and curls
     * back at the tip. Integrated finely and continuously in {@code s} (rounding to a few steps folded neighbouring rows onto each other).
     */
    static Vec3 petalPoint(Vec3 base, Frame f, double az, double len, double open, double curl, double s) {
        double elev0 = 1.45 - 1.1 * clamp01(open);
        int n = 48;
        double ds = clamp01(s) / n, x = 0, y = 0;
        for (int i = 0; i < n; i++) {
            double u = (i + 0.5) * ds;
            double elev = elev0 - curl * clamp01(open) * 2.1 * u * u;
            x += Math.cos(elev) * len * ds;
            y += Math.sin(elev) * len * ds;
        }
        return base.add(f.dir(az).scale(x)).add(f.axis().scale(y));
    }

    /**
     * One petal (or leaf): a curved, cupped sheet along its centre line, drawn in the ice PETAL material (glass clearer in the middle,
     * frosted denser edges, veins, light from the base, glints frozen inside). Tint follows the lily gradient: white-cyan at the heart to
     * violet at the edges and the tip. {@code pattern} keeps each petal's veins and glints its own.
     */
    /** Set while the lily is drawn after its cutscene, when the camera walks among its petals. */
    private static boolean petalsInPlay;

    private static void petal(Vec3 base, Frame f, double az, double len, double width, double open, double curl, double alpha, double glow, int pattern) {
        petal(base, f, az, len, width, open, curl, alpha, glow, pattern, 12, 3);
    }

    private static void petal(Vec3 base, Frame f, double az, double len, double width, double open, double curl, double alpha, double glow, int pattern, int n, int m) {
        if (FX == null || len < 0.3 || alpha <= 0.01) return;
        // A petal or leaf round the camera (the caster stands at the root) filled the play view with pale glass: it clears up close.
        double near = smooth((Math.sqrt(FX.eye().distanceToSqr(petalPoint(base, f, az, len, open, curl, 0.5))) - 0.5 * len) / (0.5 * len + 4.0));
        if (petalsInPlay) {
            // (owner, 2026-12-06: slanted glass everywhere in play) the crown's petals reach 56 blocks and sweep down through the domain:
            // in play each clears as the camera nears any part of it, not only its middle.
            double dmin = Double.MAX_VALUE;
            for (int q = 1; q <= 5; q++) dmin = Math.min(dmin, FX.eye().distanceToSqr(petalPoint(base, f, az, len, open, curl, q / 5.0)));
            near = Math.min(near, smooth((Math.sqrt(dmin) - 3.0 - 0.15 * len) / (10.0 + 0.35 * len)));
        }
        alpha *= near;
        glow *= near;
        if (alpha <= 0.01) return;
        Vec3 side = f.side(az);
        Vec3[][] grid = new Vec3[n + 1][2 * m + 1];
        for (int i = 0; i <= n; i++) {
            double s = (double) i / n;
            Vec3 p = petalPoint(base, f, az, len, open, curl, s);
            double w = width * Math.pow(Math.sin(Math.PI * Math.pow(Math.min(1.0, s * 1.02 + 0.02), 0.72)), 0.9);
            double twist = 0.35 * s * s;
            Vec3 across = side.scale(Math.cos(twist)).add(f.axis().scale(Math.sin(twist)));
            for (int k = -m; k <= m; k++) {
                double q = (double) k / m;
                // Folded on a sharp midrib, the halves rising to the edges; inner points pushed up and down in a checker (cut facets).
                double cut = (i > 0 && i < n && Math.abs(k) < m) ? ((i + k) % 2 == 0 ? 1 : -1) * 0.12 * w : 0.0;
                grid[i][k + m] = p.add(across.scale(q * w)).add(f.axis().scale(Math.abs(q) * w * 0.3 + cut));
            }
        }
        for (int i = 0; i < n; i++) {
            double s0 = (double) i / n, s1 = (double) (i + 1) / n;
            for (int k = 0; k < 2 * m; k++) {
                double e0 = Math.abs((k - m) / (double) m), e1 = Math.abs((k + 1 - m) / (double) m);
                int tone = lily(petalTone((s0 + s1) * 0.5, (e0 + e1) * 0.5));
                double y0 = (double) k / (2 * m), y1 = (double) (k + 1) / (2 * m);
                Vec3 p00 = grid[i][k], p10 = grid[i + 1][k], p11 = grid[i + 1][k + 1], p01 = grid[i][k + 1];
                facet(true, p00, p10, p11, p01, IceFx.PETAL, pattern, tone, alpha, alpha * glow, s0, s1, y0, y1);
                facet(false, p00, p10, p11, p01, IceFx.PETAL, pattern, tone, alpha, alpha * glow, s0, s1, y0, y1);
            }
        }
    }

    /** A dark anther across the tip of a stamen. */
    private static void anther(GateDraw.Ctx c, Vec3 a, Vec3 b, double r) {
        if (!c.body() || r <= 0.02) return;
        Vec3 dir = b.subtract(a).normalize();
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize().scale(r), v = dir.cross(u).normalize().scale(r);
        Vec3[] ring = {u, v, u.scale(-1), v.scale(-1)};
        for (int i = 0; i < 4; i++) {
            Vec3 o0 = ring[i], o1 = ring[(i + 1) & 3];
            GateDraw.shaded(c, new Vec3[]{a, a, b.add(o1).subtract(dir.scale(r)), a.add(o0).add(dir.scale(r))}, new int[]{0x1A2440, 0x1A2440, 0x2E4A78, 0x2E4A78},
                    new double[]{0.95, 0.95, 0.95, 0.95}, null, 0, 1, 0, 1);
            GateDraw.shaded(c, new Vec3[]{a.add(o0).add(dir.scale(r)), b.add(o0).subtract(dir.scale(r)), b.add(o1).subtract(dir.scale(r)), a.add(o1).add(dir.scale(r))},
                    new int[]{0x23345A, 0x23345A, 0x3A5C8C, 0x3A5C8C}, new double[]{0.95, 0.95, 0.95, 0.95}, null, 0, 1, 0, 1);
        }
    }

    /** A six-sided crystal limb from {@code a} (radius {@code ra}) to {@code b} (radius {@code rb}; 0 makes a point), lit from one side. */
    static void limb(GateDraw.Ctx c, Vec3 a, Vec3 b, double ra, double rb, double alpha) {
        Vec3 axis = b.subtract(a);
        if (axis.lengthSqr() < 1e-4 || ra <= 0.01 || !c.body()) return;
        Vec3 dir = axis.normalize();
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        for (int i = 0; i < 6; i++) {
            double a0 = i * TAU / 6, a1 = (i + 1) * TAU / 6;
            Vec3 o0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0))), o1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            double lit = 0.5 + 0.5 * (o0.add(o1).normalize().dot(new Vec3(0.45, 0.75, 0.48)));
            int lo = lit > 0.6 ? ICE_CYAN : lit > 0.3 ? ICE_EDGE : ICE_DEEP, hi = lit > 0.6 ? WHITE : lit > 0.3 ? ICE_BRIGHT : ICE_CYAN;
            GateDraw.shaded(c, new Vec3[]{a.add(o0.scale(ra)), a.add(o1.scale(ra)), b.add(o1.scale(rb)), b.add(o0.scale(rb))},
                    new int[]{lo, lo, hi, hi}, new double[]{alpha * 0.85, alpha * 0.85, alpha, alpha}, null, 0, 1, 0, 1);
        }
    }

    private static double trunkR(double y, double H, int j) {
        double f = H <= 0 ? 0 : y / H;
        // The lily's stem: thick at the root, slimmer up the middle, swelling into the base of the flower.
        return 3.4 - 1.6 * f + 1.4 * Math.max(0.0, (f - 0.82) / 0.18) * Math.max(0.0, (f - 0.82) / 0.18);
    }

    // ---------------------------------------------------------------- 5b. the ice sheet: the whole frozen ground

    /** Smooth value noise, about 0..1. */
    static double vnoise(double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = hash01(ix, iz * 7919), b = hash01(ix + 1, iz * 7919), c = hash01(ix, (iz + 1) * 7919), d = hash01(ix + 1, (iz + 1) * 7919);
        return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
    }

    /** The lily gradient at {@code t}: 0 heart (white-cyan) .. 1 edge and tip (violet). */
    /** Where on the lily gradient a point of a petal sits: {@code s} along (0 heart, 1 tip), {@code e} across (0 midrib, 1 edge). */
    static double petalTone(double s, double e) {
        return 0.25 + 0.5 * s + 0.25 * Math.pow(s, 3) - 0.25 * Math.exp(-s * 6.0) - 0.18 * e * e * (1.0 - s);
    }

    static int lily(double t) {
        t = clamp01(t);
        if (t < 0.4) return mix(CRYS_CORE, CRYS_PALE, t / 0.4);
        if (t < 0.8) return mix(CRYS_PALE, CRYS_SKY, (t - 0.4) / 0.4);
        return mix(CRYS_SKY, CRYS_TIP, (t - 0.8) / 0.2);
    }

    private static int mix(int a, int b, double t) {
        t = clamp01(t);
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    /** The colour of the ice at a point: wide patches from deep blue to pale cyan, as a frozen lake seen at night. */
    static int iceColour(double x, double z) {
        double n = 0.65 * vnoise(x / 15.0, z / 15.0) + 0.35 * vnoise(x / 5.0 + 31, z / 5.0 - 17);
        // Mostly deep blue; pale only in a few patches, so the light in it reads instead of a white glare.
        if (n < 0.3) return mix(mix(ICE_DEEP, LILY_VIOLET, 0.25), ICE_DEEP, n / 0.3);
        if (n < 0.55) return mix(ICE_DEEP, ICE_EDGE, (n - 0.3) / 0.25);
        if (n < 0.8) return mix(ICE_EDGE, ICE_CYAN, (n - 0.55) / 0.25);
        return mix(ICE_CYAN, ICE_BRIGHT, (n - 0.8) / 0.2);
    }

    /**
     * The frozen ground over the whole domain: thick ice in patches of colour over the snow, light glowing up from inside it, frost ferns,
     * ice walls down every step. Built for the whole domain at once and the same from anywhere (owner, 2026-12-06: the ice changed where
     * you walked - it was built round the camera, finer near it, and rebuilt as you moved): flat 4x4 cells are one tile, the rest one tile
     * a block, every colour taken from the same 4-block grid so the two look alike. Built into its own record now and then (the renderer
     * replays it every frame), so the ground costs almost nothing per frame.
     */
    static void emitIceSheet(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front, Ground g, Vec3 cam) {
        if (age < WAVE_START) return;
        Vec3 site = s.castSite();
        double radius = s.radiusBlocks(), R = Math.min(radius, front);
        if (R < 1.0) return;
        int x0 = (int) Math.floor((site.x - R) / 4.0) * 4, z0 = (int) Math.floor((site.z - R) / 4.0) * 4;
        double[] ys = new double[16], lives = new double[16];
        for (int bx = x0; bx <= site.x + R; bx += 4) {
            for (int bz = z0; bz <= site.z + R; bz += 4) {
                if (Math.hypot(bx + 2 - site.x, bz + 2 - site.z) > R + 3) continue;
                boolean whole = true;
                for (int k = 0; k < 16; k++) {
                    int tx = bx + (k & 3), tz = bz + (k >> 2);
                    double mx = tx + 0.5, mz = tz + 0.5, dist = Math.hypot(mx - site.x, mz - site.z);
                    lives[k] = dist > R ? 0 : smooth((age - IceDomainSequence.waveArrival(dist, radius)) / 5.0);
                    ys[k] = groundY(g, mx, mz, Double.NaN);
                    if (lives[k] < 1.0 || Double.isNaN(ys[k]) || ys[k] != ys[0]) whole = false;
                }
                if (whole) {
                    iceTop(c, bx, bz, 4, ys[0] + 0.035, 1.0);
                } else {
                    for (int k = 0; k < 16; k++)
                        if (lives[k] > 0 && !Double.isNaN(ys[k])) iceTop(c, bx + (k & 3), bz + (k >> 2), 1, ys[k] + 0.035, lives[k]);
                }
                // walls of ice down every step (only where the ground drops), so no white snow edge shows
                if (c.body()) for (int k = 0; k < 16; k++)
                    if (lives[k] > 0 && !Double.isNaN(ys[k])) iceWalls(c, g, bx + (k & 3), bz + (k >> 2), ys[k] + 0.035, lives[k]);
            }
        }
        // Frost ferns grown across the ice, sparse and the same everywhere (ref 02).
        if (c.glow()) {
            int cell = 11;
            int cx0 = (int) Math.floor((site.x - R) / cell), cz0 = (int) Math.floor((site.z - R) / cell);
            for (int ix = cx0; ix <= cx0 + 2 * (int) R / cell + 1; ix++) {
                for (int iz = cz0; iz <= cz0 + 2 * (int) R / cell + 1; iz++) {
                    if (hash01(ix * 131 + iz, 191) > 0.4) continue;
                    double ox = ix * cell + cell * hash01(ix, iz + 192), oz = iz * cell + cell * hash01(ix + 193, iz);
                    double dist = Math.hypot(ox - site.x, oz - site.z);
                    if (dist > R - 2) continue;
                    double life = smooth((age - IceDomainSequence.waveArrival(dist, radius) - 4.0) / 10.0);
                    if (life <= 0) continue;
                    fern(c, g, new Vec3(ox, 0, oz), hash01(ix, iz * 3 + 194) * TAU, 3.0 + 4.0 * hash01(iz, ix + 195), life, 1, 0.45 * Math.min(1.0, life * 2.0), site.y);
                }
            }
        }
        syncQuads(c);
    }

    /** The ice colour on the 4-block grid, read between its corners, so a big tile and the small ones under it look the same. */
    private static int gridColour(double x, double z) {
        double gx = Math.floor(x / 4.0) * 4.0, gz = Math.floor(z / 4.0) * 4.0, u = (x - gx) / 4.0, v = (z - gz) / 4.0;
        return mix(mix(iceColour(gx, gz), iceColour(gx + 4, gz), u), mix(iceColour(gx, gz + 4), iceColour(gx + 4, gz + 4), u), v);
    }

    private static double gridGlow(double x, double z) {
        double gx = Math.floor(x / 4.0) * 4.0, gz = Math.floor(z / 4.0) * 4.0, u = (x - gx) / 4.0, v = (z - gz) / 4.0;
        double a = innerGlow(gx, gz) + (innerGlow(gx + 4, gz) - innerGlow(gx, gz)) * u;
        double b = innerGlow(gx, gz + 4) + (innerGlow(gx + 4, gz + 4) - innerGlow(gx, gz + 4)) * u;
        return a + (b - a) * v;
    }

    /** The ice floor's top over {@code size} blocks from (tx, tz): the floor material (one 64-block tile of the world), light from inside. */
    private static void iceTop(GateDraw.Ctx c, int tx, int tz, int size, double y, double life) {
        Vec3 a = new Vec3(tx, y, tz), b = new Vec3(tx + size, y, tz), d = new Vec3(tx + size, y, tz + size), e = new Vec3(tx, y, tz + size);
        int x1 = tx + size, z1 = tz + size;
        if (c.body()) {
            int fx = Math.floorMod(tx, 64), fz = Math.floorMod(tz, 64);
            GateDraw.shaded(c, new Vec3[]{a, b, d, e}, new int[]{gridColour(tx, tz), gridColour(x1 - 1e-6, tz), gridColour(x1 - 1e-6, z1 - 1e-6), gridColour(tx, z1 - 1e-6)},
                    new double[]{life, life, life, life}, IceFx.uv(IceFx.FLOOR, 0, fx / 64.0, (fx + size) / 64.0, fz / 64.0, (fz + size) / 64.0));
        }
        if (c.glow()) {
            GateDraw.gradient(c, a, b, d, e, ICE_CYAN, 0.5 * gridGlow(tx, tz) * life, 0.5 * gridGlow(x1 - 1e-6, tz) * life,
                    0.5 * gridGlow(x1 - 1e-6, z1 - 1e-6) * life, 0.5 * gridGlow(tx, z1 - 1e-6) * life);
        }
    }

    private static void iceWalls(GateDraw.Ctx c, Ground g, int tx, int tz, double y, double life) {
        int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] o : nb) {
            double ny = groundY(g, tx + 0.5 + o[0], tz + 0.5 + o[1], Double.NaN);
            if (Double.isNaN(ny) || ny > y - 0.3) continue;
            double lo = Math.max(ny, y - 6.0);
            Vec3 p0, p1;
            if (o[0] != 0) { p0 = new Vec3(o[0] > 0 ? tx + 1.01 : tx - 0.01, 0, tz); p1 = new Vec3(p0.x, 0, tz + 1); }
            else { p0 = new Vec3(tx, 0, o[1] > 0 ? tz + 1.01 : tz - 0.01); p1 = new Vec3(tx + 1, 0, p0.z); }
            GateDraw.shaded(c, new Vec3[]{p0.add(0, y, 0), p1.add(0, y, 0), p1.add(0, lo, 0), p0.add(0, lo, 0)},
                    new int[]{ICE_CYAN, ICE_CYAN, ICE_DEEP, ICE_DEEP}, new double[]{0.9 * life, 0.9 * life, 0.8 * life, 0.8 * life},
                    IceFx.uv(IceFx.CRYSTAL, 3, 0, 1, 1, 0));
        }
    }

    private static double innerGlow(double x, double z) {
        double n = vnoise(x / 9.0 + 7, z / 9.0 - 3);
        return 0.02 + 0.12 * n * n * n;
    }

    /**
     * A thin frost vein cracking across the ground (owner, 2026-12-06: not a picture scaled up - it must really crack, spreading): its
     * jagged path is fixed at its full length {@code len}; {@code grown} (0..1) of it has cracked so far. The tip runs on along the path,
     * white-hot, throwing up a fleck of frost; behind it the crack opens wider and cools to pale; each fork starts cracking as the tip
     * passes it.
     */
    private static void vein(GateDraw.Ctx c, Ground g, Vec3 o, double angle, double len, double grown, int depth, double alpha, double fallbackY, int seed) {
        double reach = clamp01(grown) * len;
        if (reach < 0.05 || alpha < 0.03) return;
        int segs = 5;
        double seg = len / segs, done = 0.0;
        Vec3 p = lift(g, o, fallbackY, 0.05);
        double a = angle;
        for (int i = 0; i < segs && done < reach; i++) {
            a += (hash01(seed + i, 64) - 0.5) * 0.9;
            Vec3 q = lift(g, new Vec3(p.x + Math.cos(a) * seg, 0, p.z + Math.sin(a) * seg), fallbackY, 0.05);
            double frac = Math.min(1.0, (reach - done) / seg);
            Vec3 end = p.lerp(q, frac);
            // how long ago each end was reached, in blocks of crack behind the tip: the crack opens and cools behind it
            double open0 = smooth((reach - done) / (0.35 * len + 0.5)), open1 = smooth((reach - done - seg * frac) / (0.35 * len + 0.5));
            double fade = 1.0 - 0.13 * i;
            ribbon(c, p, end, (0.012 + 0.016 * depth) * (0.4 + 0.6 * open0), open0 > 0.5 ? CRYS_PALE : WHITE, alpha * fade, alpha * (fade - 0.13 * frac) * (0.6 + 0.4 * open1));
            if (frac >= 1.0 && depth > 0 && hash01(seed + i, 65) < 0.45)
                vein(c, g, q, a + (hash01(seed + i, 66) < 0.5 ? 0.7 : -0.7), len * 0.45, (reach - done - seg) / (len * 0.45) * 1.6, depth - 1, alpha * 0.75, fallbackY, seed * 7 + i);
            done += seg * frac;
            p = end;
        }
        boolean running = reach < len - 1e-3;
        // the tip: white-hot and flecking frost while it runs, a dim bead once it stops
        GateDraw.sprite(c, p.add(0, 0.05, 0), running ? 0.32 : 0.18, alpha * (running ? 1.0 : 0.6), WHITE, GateAtlas.STAR, seed);
        if (running) GateDraw.sprite(c, p.add(0, 0.12 + 0.2 * hash01(seed, (int) (reach * 7)), 0), 0.1, alpha * 0.8, CRYS_PALE, GateAtlas.STAR, seed + reach);
    }

    /** A frost fern growing across the ground: a stem with side fronds, recursing {@code depth} times; {@code grown} (0..1) of its full
     *  length {@code len} has grown so far, each frond starting as the stem's tip passes it (it grows out, it is not scaled up). */
    private static void fern(GateDraw.Ctx c, Ground g, Vec3 o, double angle, double len, double grown, int depth, double alpha, double fallbackY) {
        double reach = clamp01(grown) * len;
        if (reach < 0.05 || alpha < 0.03) return;
        int segs = 4;
        double seg = len / segs, done = 0.0;
        Vec3 p = lift(g, o, fallbackY, 0.07);
        double a = angle;
        for (int i = 0; i < segs && done < reach; i++) {
            a += (hash01((int) (o.x * 13 + i), (int) (o.z * 7 + depth)) - 0.5) * 0.35;
            Vec3 q = lift(g, new Vec3(p.x + Math.cos(a) * seg, 0, p.z + Math.sin(a) * seg), fallbackY, 0.07);
            double frac = Math.min(1.0, (reach - done) / seg);
            Vec3 end = p.lerp(q, frac);
            double w = 0.05 + 0.025 * depth;
            ribbon(c, p, end, w, WHITE, alpha * (1.0 - 0.15 * i), alpha * (1.0 - 0.15 * (i + frac)));
            if (depth > 0 && frac >= 1.0) {
                double sub = len * 0.42 * (1.0 - 0.18 * i), g2 = (reach - done - seg) / Math.max(0.1, sub) * 1.4;
                fern(c, g, q, a + 0.85, sub, g2, depth - 1, alpha * 0.8, fallbackY);
                fern(c, g, q, a - 0.85, sub, g2, depth - 1, alpha * 0.8, fallbackY);
            }
            done += seg * frac;
            p = end;
        }
    }

    /** Glitter drifting down around the camera inside the domain. */
    private static void emitGlitterFall(GateDraw.Ctx c, IceDomainCinematic.CastState s, double age, double front) {
        if (!c.glow()) return;
        Vec3 site = s.castSite();
        double R = Math.min(s.radiusBlocks(), front);
        double k = age < CUTSCENE_TICKS ? 1.0 : 0.7;
        double box = 56.0, topY = site.y + DECK_HEIGHT - 6.0, floorY = site.y - 4.0, span = topY - floorY;
        double since = age - 24.0;
        for (int i = 0; i < 1600 && since > 0; i++) {
            double speed = 0.38 + 0.22 * hash01(i, 401);
            // Each flake leaves the cloud at its own moment, then falls; past the ground it starts again from the cloud.
            double fallen = since * speed - hash01(i, 405) * span;
            if (fallen < 0) continue;
            double y = topY - (fallen % span);
            if (Math.abs(y - c.eye.y) > 40.0) continue;
            double sway = Math.sin(age * (0.03 + 0.03 * hash01(i, 402)) + i) * 1.2;
            double x = wrap(hash01(i, 403) * box + sway, c.eye.x, box);
            double z = wrap(hash01(i, 404) * box + Math.cos(age * 0.025 + i * 0.7) * 1.0, c.eye.z, box);
            if (Math.hypot(x - site.x, z - site.z) > R) continue;
            double near = 1.0 - clamp01(Math.sqrt(sq(x - c.eye.x) + sq(z - c.eye.z)) / (box * 0.5));
            Vec3 p = new Vec3(x, y, z);
            GateDraw.sprite(c, p, 0.09 + 0.14 * hash01(i, 406), (0.35 + 0.4 * near) * k, i % 5 == 0 ? ICE_BRIGHT : WHITE, GateAtlas.GLOW, 0);
            if (i % 6 == 0) {
                double tw = Math.abs(Math.sin(age * (0.12 + 0.2 * hash01(i, 135)) + i));
                GateDraw.sprite(c, p, 0.12 + 0.12 * hash01(i, 136), 0.7 * tw * k, i % 4 == 0 ? CRYS_SKY : WHITE, GateAtlas.STAR, i);
            }
        }
        // Motes of light hanging in the air, drifting and breathing.
        for (int i = 0; i < 140; i++) {
            double x = wrap(hash01(i, 411) * 70.0 + Math.sin(age * 0.006 + i) * 3.0, c.eye.x, 70.0);
            double z = wrap(hash01(i, 412) * 70.0 + Math.cos(age * 0.005 + i * 1.3) * 3.0, c.eye.z, 70.0);
            double y = site.y + 1.0 + 22.0 * hash01(i, 413) + Math.sin(age * 0.015 + i * 2.1) * 1.5;
            if (Math.hypot(x - site.x, z - site.z) > R) continue;
            double br = 0.5 + 0.5 * Math.sin(age * (0.04 + 0.05 * hash01(i, 414)) + i * 3.7);
            GateDraw.sprite(c, new Vec3(x, y, z), 0.3 + 0.45 * hash01(i, 415), (0.15 + 0.45 * br) * k, i % 3 == 0 ? CRYS_SKY : i % 3 == 1 ? ICE_CYAN : CRYS_PALE, GateAtlas.GLOW, 0);
        }
    }

    /** {@code v} placed in the window of width {@code w} centred on {@code centre} (wraps round, so particles follow the camera). */
    private static double wrap(double v, double centre, double w) {
        return centre + Math.floorMod((long) Math.floor((v - centre) * 64), (long) (w * 64)) / 64.0 - w / 2;
    }

    private static double sq(double v) { return v * v; }

    // ---------------------------------------------------------------- 7. thaw: the front closes in, the ice cracks and breaks into glitter

    private static void emitThawFront(GateDraw.Ctx c, IceDomainCinematic.CastState s, double endAge, double front, Ground g) {
        if (front <= 0.5) return;
        Vec3 site = s.castSite();
        int n = (int) Math.max(16, Math.min(480, TAU * front / 1.5));
        for (int i = 0; i < n; i++) {
            double a = (i + hash01(i, 141)) * TAU / n;
            double x = site.x + Math.cos(a) * front, z = site.z + Math.sin(a) * front;
            Vec3 at = new Vec3(x, groundY(g, x, z, site.y) + 0.1, z);
            if (at.distanceToSqr(c.eye) > 160 * 160) continue;
            if (c.glow()) {
                double flick = 0.6 + 0.4 * Math.sin(endAge * 0.6 + i);
                ribbon(c, at, at.add(Math.cos(a + 0.6) * 1.6, 0, Math.sin(a + 0.6) * 1.6), 0.08, WHITE, 0.9 * flick, 0.0);
                double u = (endAge * 0.08 + hash01(i, 142)) % 1.0;
                GateDraw.sprite(c, at.add(Math.cos(a) * u * 2, u * 3.5, Math.sin(a) * u * 2), 0.3, (1 - u) * 0.95, WHITE, GateAtlas.STAR, i);
            }
            if (i % 2 == 0) {
                double u = (endAge * 0.06 + hash01(i, 143)) % 1.0;
                Vec3 p = at.add(Math.cos(a) * u * 2.5, 0.3 + u * 2.6 - u * u * 2.0, Math.sin(a) * u * 2.5);
                spike(c, p, new Vec3(Math.cos(a + u * 5), 1, Math.sin(a + u * 5)).normalize(), 0.45 * (1 - u), 0.09, 0.85 * (1 - u));
            }
        }
    }

    // ---------------------------------------------------------------- 8. the caster: personal frost aura and frost in their footsteps

    /**
     * A footprint of frost (owner, 2026-12-06: the ring round the feet stayed on the ground under a flying caster - gone; the steps kept, made
     * finer): five fine ferns of frost growing out from the print, a glint as it lands, all fading out slowly.
     */
    private static void emitStep(GateDraw.Ctx c, Step s, Ground g) {
        double life = 1.0 - smooth(s.age() / 90.0);
        if (life <= 0 || !c.glow()) return;
        Vec3 at = new Vec3(s.pos().x, groundY(g, s.pos().x, s.pos().z, s.pos().y) + 0.04, s.pos().z);
        int seed = (int) (s.pos().x * 31 + s.pos().z * 17);
        double roll = hash01(seed, 161) * TAU, grow = easeOut(s.age() / 14.0);
        for (int k = 0; k < 5; k++) {
            double a = roll + k * TAU / 5 + (hash01(seed, 162 + k) - 0.5) * 0.5;
            fern(c, g, at, a, 0.8 + 0.7 * hash01(seed, 166 + k), grow, 1, 0.6 * life, at.y);
        }
        if (s.age() < 10) GateDraw.sprite(c, at.add(0, 0.15, 0), 0.5 * (1.0 - s.age() / 10.0) + 0.1, 0.9 * (1.0 - s.age() / 10.0), WHITE, GateAtlas.STAR, seed);
        GateDraw.halo(c, at, 1.4, 0.12 * life, CRYS_PALE);
    }

    // ---------------------------------------------------------------- 8a. the frost aura (right click held inside your own domain)

    /** Reach of the frost aura as drawn (the server's iceAuraRadius default). shortcut: not synced from the server config; send it with AURA if it is changed. */
    static final double AURA_REACH = 16.0;

    /** A ring of light on the ground round {@code at}, radius {@code r}, following the blocks. */
    private static void groundRing(GateDraw.Ctx c, Ground g, Vec3 at, double r, double half, int color, double alpha) {
        if (alpha <= 0.01 || r <= 0.05) return;
        int n = (int) Math.max(16, Math.min(64, r * 6));
        Vec3[] p = new Vec3[n + 1];
        double[] h = new double[n + 1], a = new double[n + 1];
        for (int k = 0; k <= n; k++) {
            double ang = k * TAU / n, x = at.x + Math.cos(ang) * r, z = at.z + Math.sin(ang) * r;
            p[k] = new Vec3(x, groundY(g, x, z, at.y) + 0.08, z);
            h[k] = half;
            a[k] = alpha;
        }
        lightLine(c, p, h, color, a);
    }

    /** A burst of the aura, {@code b} (0..1) through: a flash at the body, a ring of light and a wall of brushed snow and mist rolling out
     *  over the ground to the reach, shards of ice flung out. */
    private static void auraBlast(GateDraw.Ctx c, Ground g, Vec3 at, double b, double big, int seed) {
        if (b < 0 || b >= 1) return;
        double R = AURA_REACH, rr = 1.0 + R * 1.05 * big * easeOut(b), k = 1.0 - b;
        // (after r117) from the caster's own eyes the glows round the body sat right under the lens as a white floor: nearly gone there
        double low = 0.08 + 0.92 * smooth((Math.hypot(c.eye.x - at.x, c.eye.z - at.z) - 1.0) / 3.0);
        if (c.glow()) {
            GateDraw.halo(c, at.add(0, 1.2, 0), (1.2 + 3.0 * b) * big, 0.6 * k * big * low, WHITE);   // (r105: a flat plate of light) smaller
            if (FX != null) FX.sprite(at.add(0, 1.2, 0), (3.0 + 9.0 * b) * big, IceFx.GLOW, 270, SPEAR_AQUA, 0.4 * k * low);
            // (r106: still a fat flat band of white on the ground) a hairline of white on a wider cyan glow
            // (r119 review: a hard flat ring) a softer front: a faint hairline riding a wide glow, with mist breaking along it
            groundRing(c, g, at, rr, 0.02 + 0.03 * k, WHITE, 0.22 * k);   // (r123 review: still a hard rim) the hairline fainter still
            groundRing(c, g, at, rr * 0.97, 0.7 * k + 0.1, SPEAR_AQUA, 0.22 * k);
            groundRing(c, g, at, rr * 0.9, 1.4 * k + 0.2, SPEAR_AQUA, 0.08 * k);
        }
        // (r103: the brushed band round it stood up like a wall of glass) the mist and the ring of light carry it instead
        if (c.body()) {
            for (int i = 0; i < 32; i++) {
                double a = i * TAU / 32 + hash01(i + 20 * seed, 1671) * 0.3;
                Vec3 q = at.add(Math.cos(a) * rr, 0.8 + 0.6 * hash01(i, 1672), Math.sin(a) * rr);
                double near = smooth((Math.sqrt(c.eye.distanceToSqr(q)) - 3.0) / 4.0);
                GateDraw.sprite(c, q, 2.0 + 3.5 * b, 0.32 * k * near, ICE_MIST, GateAtlas.SMOKE, a + b);
            }
        }
        // shards of solid ice thrown out and up, tumbling
        for (int i = 0; i < 14; i++) {
            int sd = seed * 31 + i;
            double a = hash01(sd, 1681) * TAU, el = 0.2 + 0.7 * hash01(sd, 1682), sp = 8.0 + 8.0 * hash01(sd, 1683), len = 0.5 + 0.9 * hash01(sd, 1684);
            Vec3 q = at.add(Math.cos(a) * Math.cos(el) * sp * easeOut(b), 1.0 + Math.sin(el) * sp * b - 7.0 * b * b, Math.sin(a) * Math.cos(el) * sp * easeOut(b));
            Vec3 sdir = new Vec3(Math.cos(a + 6.0 * b), Math.sin(i + 5.0 * b), Math.sin(a + 7.0 * b)).normalize();
            double near = smooth((Math.sqrt(c.eye.distanceToSqr(q)) - 0.8) / 1.5);
            crystalLimb(q.subtract(sdir.scale(len * 0.5)), q.add(sdir.scale(len * 0.5)), len * 0.22, 0, 5, 1690 + i, 0.95 * k * near, SPEAR_BODY, SPEAR_RIM);
        }
    }

    /**
     * The frost aura round a caster holding right click (owner, 2026-12-07: not the storm of silk bands - "charge up kích hoạt", "chưởng
     * lực xả lực ra liên tục, liên tục đẩy khí ra từ mọi hướng", refs owner-2026-12-07-aura-*): first the cold gathers, streaks of it
     * drawn in to the body and a ring on the ground closing in (AURA_CHARGE ticks); then it bursts out, and from then on it never stops
     * pouring out: rays of light shooting out of the body every way, gusts racing out over the ground, mist driven out, spray flung off,
     * ripples of light going out over the ground one after another, pillars of light rising round the body, the ground cracked round the
     * feet. Each surge (AURA_PULSE, when IceDomainCinematic shakes the camera and the server throws mobs back) bursts out again. All of it
     * gone in 10 ticks once let go ({@code off} >= 0).
     */
    static void emitFrostAura(GateDraw.Ctx c, Vec3 caster, double held, double off, Ground g) {
        double life = off < 0 ? 1.0 : 1.0 - smooth(off / 10.0);
        if (life <= 0.01) return;
        double R = AURA_REACH, gy = groundY(g, caster.x, caster.z, caster.y);
        Vec3 at = new Vec3(caster.x, gy, caster.z), chest = at.add(0, 1.1, 0);
        double t = held + Math.max(0.0, off), CH = IceDomainSequence.AURA_CHARGE;
        double rel = held - CH, on = (rel < 0 ? 0.0 : smooth(rel / 3.0)) * life;
        int pulse = (int) Math.floor(held / IceDomainSequence.AURA_PULSE);
        double since = held - pulse * (double) IceDomainSequence.AURA_PULSE;
        // (r107: in first person the ground round the feet was a white floor) the glow at the feet damped when seen from the caster's own eyes
        // (after r117: still a bright floor) further down, and the rings at the feet with it; the light shows in what rises and goes out
        double self = smooth((Math.hypot(c.eye.x - caster.x, c.eye.z - caster.z) - 1.0) / 3.0), low = 0.1 + 0.9 * self;
        double surge = pulse > 0 && off < 0 ? Math.exp(-since / 9.0) : 0.0, push = on * (1.0 + 0.6 * surge);
        // 1. Gathering: streaks of cold drawn in to the body from every side, a ring on the ground closing in, the body brightening.
        if (c.glow() && rel < 2 && off < 0) {
            for (int i = 0; i < 70; i++) {
                double d0 = 3.0 * hash01(i, 1701), u = clamp01((held - d0) / (CH - d0));
                if (u <= 0 || u >= 1) continue;
                double a = hash01(i, 1702) * TAU, el = -0.2 + 1.4 * hash01(i, 1703), r0 = 4.0 + 6.0 * hash01(i, 1704), d = r0 * (1.0 - u * u);
                Vec3 dir = new Vec3(Math.cos(a) * Math.cos(el), Math.sin(el), Math.sin(a) * Math.cos(el));
                Vec3 head = chest.add(dir.scale(d + 0.3)), tail = chest.add(dir.scale(d + 0.8 + 2.0 * u));
                double near = smooth((Math.sqrt(c.eye.distanceToSqr(head)) - 0.8) / 1.5);
                strip(c, tail, head, 0.03 + 0.03 * hash01(i, 1705), i % 3 == 0 ? SPEAR_AQUA : WHITE, 0.0, 0.9 * Math.sin(Math.PI * u) * near);
            }
            double ch = smooth(held / CH);
            groundRing(c, g, at, 0.8 + 6.0 * (1.0 - ch), 0.06 + 0.06 * ch, WHITE, 0.8 * ch);
            groundRing(c, g, at, 0.8 + 6.5 * (1.0 - ch), 0.4, SPEAR_AQUA, 0.3 * ch);
            GateDraw.halo(c, chest, 0.6 + 1.6 * ch, 0.5 * ch, WHITE);
        }
        // 2. The release, and each surge after it.
        auraBlast(c, g, at, rel / 22.0, 1.0, 0);   // (owner, r106: "aura nhanh quá chưa thấy") all of it slower
        if (pulse > 0 && off < 0) auraBlast(c, g, at, since / 18.0, 0.85, pulse);
        if (on <= 0.01) return;
        if (c.glow()) {
            // (owner, 2026-12-07: "aura vẫn chưa ok"; refs aura-burst-3 / aura-powerup-4) not straight rays flying off like stars:
            // 3. A fountain of light: lines shooting up out of a ring at the feet and flaring outward as they climb, each one racing out
            // along its curve and spent, one after another from all round.
            for (int i = 0; i < 32; i++) {   // (r123 review: no swirl seen from the third-person camera) fewer, heavier, swirling harder
                double ph = (t * (0.032 + 0.022 * hash01(i, 1711)) + hash01(i, 1712)) % 1.0;
                double a = hash01(i, 1713) * TAU, el = 0.75 + 0.7 * hash01(i, 1714), L = (6.0 + 7.0 * hash01(i, 1715)) * (1.0 + 0.35 * surge);
                Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a)), base = at.add(out.scale(0.5)).add(0, 0.1, 0);
                int m = 8;
                Vec3[] q = new Vec3[m + 1];
                double[] qh = new double[m + 1], qa = new double[m + 1], gh = new double[m + 1], ga = new double[m + 1];
                double s1 = easeOut(ph) * 1.0, s0 = Math.max(0.0, s1 - 0.45);
                for (int k = 0; k <= m; k++) {
                    double sk = s0 + (s1 - s0) * k / m, flare = L * sk * sk * 0.55;
                    // (r122 review: straight streaks from the third-person camera) each line swirls round as it climbs
                    double sw = (i % 2 == 0 ? 1.0 : -1.0) * 4.2 * sk;   // (r124 review: rods) a real curve over each line
                    Vec3 ok = new Vec3(Math.cos(a + sw), 0, Math.sin(a + sw));
                    q[k] = base.add(ok.scale(L * sk * Math.cos(el) + flare)).add(0, L * sk * Math.sin(el), 0);
                    double head = (double) k / m, fade = Math.pow(1.0 - ph, 1.2) * smooth(ph / 0.06);
                    double near = smooth((Math.sqrt(c.eye.distanceToSqr(q[k])) - 1.0) / 2.0);
                    qh[k] = (0.035 + 0.04 * hash01(i, 1716)) * Math.sin(Math.PI * Math.min(1.0, 0.15 + 0.85 * head));   // tapered both ends
                    qa[k] = push * fade * head * near;
                    gh[k] = qh[k] * 4.0;
                    ga[k] = 0.3 * qa[k];
                }
                lightLine(c, q, qh, i % 3 == 0 ? SPEAR_LIGHT : WHITE, qa);
                lightLine(c, q, gh, SPEAR_AQUA, ga);
            }
            // 4. Beams of light standing up through and round the body (ref 4), flickering, a bright pulse running up each.
            // (r120 review: the strands still read as straight streaks) fewer and much heavier, winding further; seen from the caster's own
            // eyes they stand out round them, rising at the edges of the view
            for (int i = 0; i < 6; i++) {
                double a = i * TAU / 6 + hash01(i, 1731), r = 0.25 + 0.75 * hash01(i, 1732), H = 7.0 + 8.0 * hash01(i, 1733);
                double fl = 0.65 + 0.35 * Math.sin(t * (0.9 + 0.5 * hash01(i, 1734)) + i * 2.0);
                Vec3 b0 = at.add(Math.cos(a) * r, 0.0, Math.sin(a) * r), b1 = b0.add(0, H * (0.85 + 0.15 * fl) * (1.0 + 0.2 * surge), 0);
                // (r121 review: from the caster's eyes they cut across the view as flat white bars) each point fades out within three
                // blocks of the lens, so from inside only their far, rising reaches show, curving up at the edges of the view
                // (r119 review: stiff straight posts) each one a strand winding up round the body, opening as it climbs and thinning to
                // a point, a bright pulse running up it
                int m = 12;
                Vec3[] q = new Vec3[m + 1];
                double[] qh = new double[m + 1], qa = new double[m + 1], gh = new double[m + 1], ga = new double[m + 1];
                double twist = (i % 2 == 0 ? 1.0 : -1.0) * (2.4 + 1.4 * hash01(i, 1738)), spin = t * 0.06 * (i % 2 == 0 ? 1.0 : -1.0);
                double hTop = b1.y - b0.y, ph = (t * 0.05 + hash01(i, 1736)) % 1.0;
                for (int k = 0; k <= m; k++) {
                    double u = (double) k / m, aa = a + spin + twist * u, rr = r * (1.0 + 2.2 * u * u);
                    q[k] = at.add(Math.cos(aa) * rr, hTop * u, Math.sin(aa) * rr);
                    double run = Math.exp(-Math.pow((u - ph) / 0.08, 2.0));
                    qh[k] = (0.14 + 0.1 * hash01(i, 1735)) * (1.0 - 0.95 * u) + 0.08 * run * (1.0 - u);
                    double near = smooth((Math.sqrt(c.eye.distanceToSqr(q[k])) - 3.0) / 3.0);
                    qa[k] = (0.75 * fl * (1.0 - 0.6 * u) + 0.6 * run * (1.0 - ph)) * on * near;
                    gh[k] = (0.6 + 0.3 * hash01(i, 1737)) * (1.0 - 0.6 * u);
                    ga[k] = 0.28 * on * fl * near * (1.0 - u);
                }
                lightLine(c, q, qh, WHITE, qa);
                lightLine(c, q, gh, SPEAR_AQUA, ga);
            }
            // (r122 review: from the caster's own eyes the aura barely showed) a ring of strands standing four blocks out round them,
            // beyond the lens's fade, curling up and in over their head: from inside they rise at the edges of the view
            if (self < 0.95) {
                for (int i = 0; i < 7; i++) {
                    int m = 12;
                    Vec3[] q = new Vec3[m + 1];
                    double[] qh = new double[m + 1], qa = new double[m + 1], gh = new double[m + 1], ga = new double[m + 1];
                    double a0 = i * TAU / 7 + 0.4 * hash01(i, 1771) + t * 0.03, ph = (t * 0.045 + hash01(i, 1772)) % 1.0;
                    for (int k = 0; k <= m; k++) {
                        // (r123 review: straight thin lines) lower and curling harder round, so the curl stays in the view; swelling in
                        // the middle, a bright head running up each
                        double u = (double) k / m, aa = a0 + 2.8 * u, rr = 4.2 - 1.4 * u;
                        q[k] = at.add(Math.cos(aa) * rr, 4.5 * u, Math.sin(aa) * rr);
                        double run = Math.exp(-Math.pow((u - ph) / 0.08, 2.0));
                        // (r124 review: the swell made bands again) fine, barely swelling, fading where they come near the lens
                        qh[k] = 0.02 + 0.02 * Math.sin(Math.PI * u) * (0.6 + 0.4 * hash01(i, 1773)) + 0.025 * run;
                        double lens = smooth((Math.sqrt(c.eye.distanceToSqr(q[k])) - 3.0) / 2.0);
                        qa[k] = (0.45 * (1.0 - 0.5 * u) + 0.5 * run) * on * (1.0 - self) * smooth(u / 0.1) * lens;
                        gh[k] = 0.22 * (1.0 - 0.6 * u);
                        ga[k] = 0.12 * on * (1.0 - self) * (1.0 - u) * lens;
                    }
                    lightLine(c, q, qh, WHITE, qa);
                    lightLine(c, q, gh, SPEAR_AQUA, ga);
                    Vec3 hd = q[(int) Math.round(ph * m)];
                    double ha = on * (1.0 - self) * Math.sin(Math.PI * ph);
                    GateDraw.sprite(c, hd, 1.5, ha, WHITE, GateAtlas.STAR, i + t * 0.05);   // the brightest thing in the view
                    GateDraw.halo(c, hd, 0.6, 0.7 * ha, ICE_CYAN);
                }
            }
            // 5. Ripples of light going out over the ground one after another.
            for (int k = 0; k < 3; k++) {
                double ph = (t / 15.0 + k / 3.0) % 1.0;
                groundRing(c, g, at, 1.0 + R * 0.75 * easeOut(ph), 0.05 + 0.05 * (1.0 - ph), WHITE, 0.3 * push * (1.0 - ph) * (0.4 + 0.6 * low));
            }
            // 7. Spray flung off the body, out and falling.
            for (int i = 0; i < 50; i++) {   // (owner, 2026-12-08: "aura hơi khó nhìn") less spray cluttering it
                double ph = (t * (0.024 + 0.018 * hash01(i, 1741)) + hash01(i, 1742)) % 1.0, a = hash01(i, 1743) * TAU;
                double v = 5.0 + 7.0 * hash01(i, 1744), up = 2.0 + 4.0 * hash01(i, 1745);
                Vec3 q = chest.add(Math.cos(a) * v * ph, up * ph - 4.0 * ph * ph, Math.sin(a) * v * ph);
                mote(c, q, 0.12 + 0.15 * hash01(i, 1746), push * (1.0 - ph) * smooth(ph / 0.1), i % 4 == 1 ? SPEAR_AQUA : WHITE, i, t);
            }
            // 8. The ground cracked round the feet: a ring, cracks running out, flaring on each surge.
            double grow = easeOut(rel / 8.0) * life, flare = 0.6 + 0.4 * surge;
            groundRing(c, g, at, 3.2 * grow, 0.03 + 0.04 * surge, WHITE, 0.3 * life * flare * low);   // (r122 review: a hard ring) softer, on a glow
            groundRing(c, g, at, 3.2 * grow, 0.6, SPEAR_AQUA, 0.2 * life * flare * low);
            for (int i = 0; i < 14; i++) {
                double a0 = (i + 0.4 * hash01(i, 1651)) * TAU / 14, L = (4.0 + 6.0 * hash01(i, 1652)) * grow;
                int m = 7;
                Vec3[] q = new Vec3[m + 1];
                double[] qh = new double[m + 1], qa = new double[m + 1], qg = new double[m + 1], qga = new double[m + 1];
                for (int k = 0; k <= m; k++) {
                    double f = (double) k / m, a = a0 + 0.18 * (hash01(i * 8 + k, 1653) - 0.5), r = 0.8 + L * f;
                    double x = at.x + Math.cos(a) * r, z = at.z + Math.sin(a) * r;
                    q[k] = new Vec3(x, groundY(g, x, z, gy) + 0.06, z);
                    qh[k] = (0.05 + 0.05 * surge) * (1.0 - 0.8 * f) + 0.01;
                    qa[k] = life * flare * (1.0 - 0.5 * f) * low;
                    qg[k] = 0.25 * (1.0 - 0.6 * f);
                    qga[k] = 0.3 * life * flare * (1.0 - f) * low;
                }
                lightLine(c, q, qh, WHITE, qa);
                lightLine(c, q, qg, SPEAR_AQUA, qga);
            }
            // 9. The body wrapped in cold light, and a glow on the ground under it.
            double breathe = 1.0 + 0.12 * Math.sin(t * 0.5);
            GateDraw.halo(c, chest, 1.6 * breathe, 0.55 * on * low, WHITE);
            GateDraw.halo(c, at.add(0, 0.2, 0), 3.2 * breathe, 0.3 * on * low, SPEAR_AQUA);
            if (FX != null) FX.sprite(chest, 3.5 * breathe, IceFx.GLOW, 271, SPEAR_LIGHT, 0.22 * on * low);
        }
        // 6. A whirl at the feet (ref 4): arcs of bright ice-water spinning round and out over the ground, tight and fast.
        for (int k = 0; k < 4; k++) {
            int m = 16;
            Vec3[] q = new Vec3[m + 1];
            double[] w = new double[m + 1], gw = new double[m + 1];
            double rot = t * 0.15 + k * TAU / 4;
            for (int j = 0; j <= m; j++) {
                double u = (double) j / m, a = rot + u * 2.4, r = 1.1 + 3.4 * u * (0.9 + 0.1 * Math.sin(t * 0.5 + k));
                double x = at.x + Math.cos(a) * r, z = at.z + Math.sin(a) * r;
                q[j] = new Vec3(x, groundY(g, x, z, gy) + 0.12 + 0.25 * (1.0 - u), z);
                double near = smooth((Math.sqrt(c.eye.distanceToSqr(q[j])) - 1.5) / 2.5);
                w[j] = (0.06 + 0.3 * Math.sin(Math.PI * u)) * near * (1.0 + 0.4 * surge) + 0.005;
                gw[j] = w[j] * 2.4;
            }
            if (c.body()) brushStroke(q, w, 1760 + k, SPEAR_LIGHT, 0.45 * on * low, false);
            if (c.glow()) brushStroke(q, gw, 1765 + k, SPEAR_AQUA, 0.4 * on * low, true);
        }
        if (c.body()) {
            // 10. Mist driven out over the ground, swelling as it goes.
            for (int i = 0; i < 26; i++) {
                double ph = (t * (0.035 + 0.02 * hash01(i, 1751)) + hash01(i, 1752)) % 1.0, a = hash01(i, 1753) * TAU, r = 1.5 + R * 0.8 * Math.pow(ph, 0.8);
                double x = at.x + Math.cos(a) * r, z = at.z + Math.sin(a) * r;
                Vec3 q = new Vec3(x, groundY(g, x, z, gy) + 0.6 + 0.8 * ph, z);
                double near = smooth((Math.sqrt(c.eye.distanceToSqr(q)) - 2.5) / 3.0);
                GateDraw.sprite(c, q, 1.5 + 4.5 * ph, 0.2 * push * near * Math.sin(Math.PI * ph), ICE_MIST, GateAtlas.SMOKE, a + ph);
            }
            // A veil of frost mist at the edge of its reach.
            for (int i = 0; i < 18; i++) {
                double a = i * TAU / 18 + t * 0.01, rr = R * (0.92 + 0.08 * hash01(i, 421));
                Vec3 q = at.add(Math.cos(a) * rr, 1.2 + hash01(i, 422), Math.sin(a) * rr);
                double near = smooth((Math.sqrt(q.distanceToSqr(c.eye)) - 4.0) / 8.0);
                GateDraw.sprite(c, q, 5.0 + 2.0 * hash01(i, 423), 0.16 * on * near, ICE_MIST, GateAtlas.SMOKE, a + t * 0.02);
            }
        }
    }

    // ---------------------------------------------------------------- 8b. the dragon dive (left click inside your own domain)

    /** A crystal prism from {@code a} (radius ra) to {@code b} (radius rb, 0 = a point) in the ice CRYSTAL material, body and light. */
    private static void crystalLimb(Vec3 a, Vec3 b, double ra, double rb, int sides, int pattern, double alpha, int lo, int hi) {
        if (FX == null || alpha <= 0.01) return;
        Vec3 axis = b.subtract(a);
        if (axis.lengthSqr() < 1e-4) return;
        Vec3 dir = axis.normalize();
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        for (int i = 0; i < sides; i++) {
            double a0 = i * TAU / sides, a1 = (i + 1) * TAU / sides;
            Vec3 o0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0))), o1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            double lit = 0.5 + 0.5 * o0.add(o1).normalize().dot(new Vec3(0.3, 0.85, 0.4));
            int c0 = lit > 0.55 ? hi : lo;
            Vec3 p00 = a.add(o0.scale(ra)), p01 = a.add(o1.scale(ra)), p11 = b.add(o1.scale(rb)), p10 = b.add(o0.scale(rb));
            FX.quad(false, p00, p01, p11, p10, IceFx.CRYSTAL, pattern + i, lo, lo, c0, c0, alpha * (0.75 + 0.2 * lit), 0, 1, 0, 1);
            FX.quad(true, p00, p01, p11, p10, IceFx.CRYSTAL, pattern + i, c0, c0, LILY_CORE, LILY_CORE, alpha * (0.5 + 0.35 * lit), 0, 1, 0, 1);
        }
    }

    /**
     * Rings of {@code sides} points round a polyline, each square to the line where it sits and carried along it without twisting, so the
     * pieces of a bending tube share their joints (owner, 2026-12-06: gaps where the segments of the stamens, the stem and the dragon met).
     */
    static Vec3[][] tubeRings(Vec3[] p, double[] r, int sides) {
        int n = p.length;
        Vec3[][] out = new Vec3[n][sides + 1];
        Vec3 u = null;
        for (int i = 0; i < n; i++) {
            Vec3 t = p[Math.min(n - 1, i + 1)].subtract(p[Math.max(0, i - 1)]);
            t = t.lengthSqr() < 1e-10 ? new Vec3(0, 1, 0) : t.normalize();
            if (u != null) u = u.subtract(t.scale(u.dot(t)));
            if (u == null || u.lengthSqr() < 1e-8) u = t.cross(Math.abs(t.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0));
            u = u.normalize();
            Vec3 v = t.cross(u);
            for (int k = 0; k <= sides; k++) {
                double a = k * TAU / sides;
                out[i][k] = p[i].add(u.scale(Math.cos(a) * r[i])).add(v.scale(Math.sin(a) * r[i]));
            }
        }
        return out;
    }

    /** A bending crystal tube through {@code p} (radius {@code r} at each point, 0 a point; {@code alpha} per point), lit as {@link #crystalLimb}. */
    static void crystalTube(Vec3[] p, double[] r, double[] alpha, int sides, int pattern, int lo, int hi) {
        if (FX == null || p.length < 2) return;
        Vec3[][] ring = tubeRings(p, r, sides);
        for (int i = 0; i + 1 < p.length; i++) {
            double al = 0.5 * (alpha[i] + alpha[i + 1]);
            if (al <= 0.01) continue;
            double y0 = (double) i / (p.length - 1), y1 = (double) (i + 1) / (p.length - 1);
            for (int k = 0; k < sides; k++) {
                Vec3 o = ring[i][k].add(ring[i][k + 1]).subtract(p[i].scale(2));
                double lit = o.lengthSqr() < 1e-10 ? 0.5 : 0.5 + 0.5 * o.normalize().dot(new Vec3(0.3, 0.85, 0.4));
                int c0 = lit > 0.55 ? hi : lo;
                Vec3 p00 = ring[i][k], p01 = ring[i][k + 1], p11 = ring[i + 1][k + 1], p10 = ring[i + 1][k];
                FX.quad(false, p00, p01, p11, p10, IceFx.CRYSTAL, pattern + k, lo, lo, c0, c0, al * (0.75 + 0.2 * lit), 0, 1, y0, y1);
                FX.quad(true, p00, p01, p11, p10, IceFx.CRYSTAL, pattern + k, c0, c0, LILY_CORE, LILY_CORE, al * (0.5 + 0.35 * lit), 0, 1, y0, y1);
            }
        }
    }

    /** A bending tube of flat-shaded colour (the body pass): {@code dark} on the side away from the light, {@code bright} toward it. */
    static void solidTube(GateDraw.Ctx c, Vec3[] p, double[] r, double[] alpha, int sides, int dark, int bright) {
        if (!c.body() || p.length < 2) return;
        Vec3[][] ring = tubeRings(p, r, sides);
        for (int i = 0; i + 1 < p.length; i++) {
            double a0 = alpha[i], a1 = alpha[i + 1];
            if (a0 + a1 <= 0.02) continue;
            for (int k = 0; k < sides; k++) {
                Vec3 o = ring[i][k].add(ring[i][k + 1]).subtract(p[i].scale(2));
                double lit = o.lengthSqr() < 1e-10 ? 0.5 : 0.5 + 0.5 * o.normalize().dot(new Vec3(0.45, 0.75, 0.48));
                int col = mix(dark, bright, lit * lit);
                GateDraw.shaded(c, new Vec3[]{ring[i][k], ring[i][k + 1], ring[i + 1][k + 1], ring[i + 1][k]}, new int[]{col, col, col, col},
                        new double[]{a0, a0, a1, a1}, null, 0, 1, 0, 1);
            }
        }
    }

    /** Where the dive's head is at {@code s} (0 above the clouds, 1 the strike): one straight plunge, no swaying (owner, 2026-12-03). */
    static Vec3 divePoint(IceDomainCinematic.Dive d, double s) {
        Vec3 p0 = d.from(), p1 = d.target();
        if (s < 0) {
            // Before it: on back up the same line, the body trailing into the sky above the deck.
            Vec3 t0 = p1.subtract(p0).normalize();
            Vec3 back = new Vec3(-t0.x, Math.abs(t0.y) + 0.4, -t0.z).normalize();
            return p0.add(back.scale(-s * p1.distanceTo(p0)));
        }
        return p0.add(p1.subtract(p0).scale(s));   // past 1: on down the same line, into the ground
    }

    /** How deep the dragon drives on into the ground after the strike (owner, 2026-12-06: it pierces and digs in, then shatters). */
    static final double DIVE_PIERCE = 9.0, PIERCE_TICKS = 4.0;

    /** How far along its curve the dive's head is at {@code age} ticks: still while forming, then plunging faster and faster (ease-in),
     *  frozen for a hit-stop at the strike, then the body pours on into the ground (s past 1). */
    static double diveS(double age) {
        if (age < DIVE_FORM) return 0.0;
        if (age < DIVE_HIT) return Math.pow((age - DIVE_FORM) / (double) (DIVE_HIT - DIVE_FORM), 1.7);
        if (age < DIVE_HIT + 3) return 1.0;
        return 1.0 + (age - DIVE_HIT - 3) * 0.06;
    }

    /**
     * The dive: a crystal meteor forms in the sky behind the caster and plunges onto the target, stopping dead for a heartbeat at the
     * strike (hit-stop) before it bursts into its crystals; then a ring of frost bursts out, spikes erupt, shards and glitter fly, mist
     * lingers.
     */
    /** The slash's thin crimson ribbons: the one warm accent of the whole domain (design palette). */
    static final int SLASH_CRIMSON = 0xD0203E;
    /** The dive's spear of ice (owner, 2026-12-07: "đặc vào, đổi màu xanh hơn tí", refs owner-2026-12-07-spear-crystal-1/2): a solid
     *  blue body, darker on its shaded faces, bright white along its edges and in glints on its faces, an aqua trail. */
    static final int SPEAR_DEEP = 0x1A5496, SPEAR_BODY = 0x3F92D8, SPEAR_LIGHT = 0x9FDBF6, SPEAR_RIM = 0xE6F9FF, SPEAR_AQUA = 0x6FD3EE;

    /**
     * Where the sword is {@code t} ticks into a slash by a caster standing at {@code o} heading {@code fw}: {hilt (the right hand, at the
     * guard), blade direction (unit), blade length}. The motion is IceSlashPose's (owner, 2026-12-06: drawn from a sheath and swung flat).
     */
    static Vec3[] slashBlade(Vec3 o, Vec3 fw, double t) {
        var r = IceSlashPose.rig(t);
        return new Vec3[]{IceSlashPose.world(o, fw, r.hand()), IceSlashPose.worldDir(fw, r.blade()), new Vec3(IceSlashPose.BLADE, 0, 0)};
    }

    /** Where the slashing caster stands now: their live position while they stay near where they cut from, else that spot. */
    private static Vec3 slashBody(IceDomainCinematic.Slash sl, double t) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        var e = level == null ? null : level.getEntity(sl.casterId());
        if (e == null) return sl.origin();
        Vec3 at = e.getPosition((float) (t - Math.floor(t)));
        // (owner, 2026-12-06: cut with Shift held, the sword sat off the crouched body) crouched, the model's shoulders and hips sit lower
        if (e.isCrouching()) at = at.add(0, -0.3, 0);
        return at.distanceToSqr(sl.origin()) < 9.0 ? at : sl.origin();
    }

    /**
     * The ice sword (owner, 2026-12-06: "kiếm phải vừa tầm", a sword sized to the figure): a slim, gently curved single-edged blade (the
     * edge leads the swing, a ridge down each face, the tip swept back toward the spine), a round guard, a dark wrapped grip and a cap, all
     * in the crystal material. {@code hand} is where the grip meets the guard.
     */
    private static void sword(Vec3 hand, Vec3 dir, double len, double alpha, double glowUp) {
        if (FX == null || alpha <= 0.01) return;
        Vec3 w = new Vec3(0, 1, 0).cross(dir);
        if (w.lengthSqr() < 0.04) w = new Vec3(1, 0, 0).cross(dir);
        w = w.normalize();
        Vec3 n = dir.cross(w).normalize();
        double al = 0.95 * alpha, gl = (0.6 + 0.4 * glowUp) * alpha;
        // stations along the blade from the guard: half-width and ridge thickness; the edge on -w (leading a left-to-right swing)
        double[] at = {0.03, 0.3, 0.6, 0.86, 0.94, 1.0}, hw = {0.05, 0.048, 0.045, 0.04, 0.03, 0.0}, th = {0.017, 0.016, 0.015, 0.013, 0.01, 0.0};
        Vec3[][] sec = new Vec3[at.length][];
        for (int j = 0; j < at.length; j++) {
            Vec3 cj = hand.add(dir.scale(len * at[j])).add(w.scale(0.06 * len * at[j] * at[j]));
            sec[j] = new Vec3[]{cj.subtract(w.scale(hw[j])), cj.add(n.scale(th[j])).add(w.scale(0.25 * hw[j])),
                    cj.add(w.scale(0.85 * hw[j])), cj.subtract(n.scale(th[j])).add(w.scale(0.25 * hw[j]))};
        }
        for (int j = 0; j + 1 < at.length; j++)
            for (int k = 0; k < 4; k++) {
                int tone = k == 0 || k == 3 ? CRYS_PALE : CRYS_SKY, k1 = (k + 1) % 4;
                facet(true, sec[j][k], sec[j][k1], sec[j + 1][k1], sec[j + 1][k], IceFx.CRYSTAL, 92, tone, al, gl, k / 4.0, (k + 1) / 4.0, at[j], at[j + 1]);
                facet(false, sec[j][k], sec[j][k1], sec[j + 1][k1], sec[j + 1][k], IceFx.CRYSTAL, 92, tone, al, gl, k / 4.0, (k + 1) / 4.0, at[j], at[j + 1]);
            }
        // the guard: a small round plate, both faces and its rim
        Vec3 g0 = hand, g1 = hand.add(dir.scale(0.03));
        int sides = 10;
        for (int i = 0; i < sides; i++) {
            double a0 = i * TAU / sides, a1 = (i + 1) * TAU / sides;
            Vec3 o0 = w.scale(Math.cos(a0) * 0.1).add(n.scale(Math.sin(a0) * 0.08)), o1 = w.scale(Math.cos(a1) * 0.1).add(n.scale(Math.sin(a1) * 0.08));
            FX.quad(false, g0, g0.add(o0), g0.add(o1), g0, IceFx.CRYSTAL, 96, CRYS_SKY, CRYS_SKY, ICE_EDGE, ICE_EDGE, al, 0, 1, 0, 1);
            FX.quad(false, g1, g1.add(o0), g1.add(o1), g1, IceFx.CRYSTAL, 96, CRYS_PALE, CRYS_PALE, CRYS_SKY, CRYS_SKY, al, 0, 1, 0, 1);
        }
        crystalLimb(g0, g1, 0.1, 0.1, sides, 96, al, CRYS_SKY, CRYS_PALE);
        // the grip, dark and wrapped (alternating rings), then the cap
        for (int q = 0; q < 4; q++)
            crystalLimb(hand.subtract(dir.scale(0.075 * q)), hand.subtract(dir.scale(0.075 * (q + 1))), q % 2 == 0 ? 0.034 : 0.028, q % 2 == 0 ? 0.028 : 0.034, 6, 98,
                    al, STEM_DEEP, ICE_EDGE);
        crystalLimb(hand.subtract(dir.scale(0.3)), hand.subtract(dir.scale(0.34)), 0.038, 0.03, 6, 99, al, CRYS_SKY, CRYS_PALE);
    }

    /** The sheath: a slim crystal tube from {@code mouth} along {@code dir}, {@code len} long, a pale collar at the mouth, a white cap. */
    private static void sheath(Vec3 mouth, Vec3 dir, double len, double alpha) {
        if (FX == null || alpha <= 0.01 || len < 0.05) return;
        Vec3 tip = mouth.add(dir.scale(len));
        crystalLimb(mouth, mouth.add(dir.scale(0.06)), 0.062, 0.06, 7, 101, 0.95 * alpha, CRYS_SKY, CRYS_CORE);
        crystalLimb(mouth.add(dir.scale(0.06)), tip.subtract(dir.scale(0.05)), 0.058, 0.048, 7, 102, 0.85 * alpha, STEM_DEEP, STEM_TURQ);
        crystalLimb(tip.subtract(dir.scale(0.05)), tip, 0.05, 0.03, 7, 103, 0.95 * alpha, CRYS_PALE, CRYS_CORE);
    }

    /**
     * A length of silk {@code n} pieces of {@code seg} following where {@code at} has been (owner, 2026-12-06: "vải lụa"): it trails the path
     * its anchor took, so it whips after a fast move and hangs when the anchor is still; it twists (narrowing where it turns edge-on) and
     * flutters, lifted and blown by {@code wind}. Crimson, the one warm colour of the domain, drawn solid with a faint sheen.
     */
    private static void silk(GateDraw.Ctx c, java.util.function.DoubleFunction<Vec3> at, double t, int n, double seg, double half, double alpha,
                             double seed, Vec3 wind, double floor) {
        if (alpha <= 0.01) return;
        Vec3[] p = new Vec3[n + 1];
        p[0] = at.apply(t);
        Vec3 prev = p[0];
        double acc = 0;
        int k = 1;
        for (int s = 1; s <= 90 && k <= n; s++) {
            Vec3 q = at.apply(t - 0.1 * s);
            double d = q.distanceTo(prev);
            while (k <= n && acc + d >= seg * k - 1e-9 && d > 1e-9) {
                p[k] = prev.lerp(q, (seg * k - acc) / d);
                k++;
            }
            acc += d;
            prev = q;
        }
        for (; k <= n; k++) p[k] = p[k - 1].add(0, -seg, 0);   // still: it hangs
        for (int j = 1; j <= n; j++) {
            double f = j / (double) n;
            Vec3 flutter = new Vec3(Math.sin(t * 0.45 + j * 0.7 + seed), 0.5 * Math.sin(t * 0.6 + j * 0.9 + seed), Math.cos(t * 0.4 + j * 0.8 + seed))
                    .scale(0.035 * j * (0.6 + 0.4 * f));
            p[j] = p[j].add(flutter).add(wind.scale(j * seg));
            if (p[j].y < floor) p[j] = new Vec3(p[j].x, floor, p[j].z);
        }
        Vec3[] side = new Vec3[n + 1];
        double[] wd = new double[n + 1];
        for (int j = 0; j <= n; j++) {
            Vec3 tan = p[Math.min(n, j + 1)].subtract(p[Math.max(0, j - 1)]);
            Vec3 sd = tan.cross(p[j].subtract(c.eye));
            side[j] = sd.lengthSqr() < 1e-12 ? new Vec3(0, 0, 0) : sd.normalize();
            double twist = Math.abs(Math.cos(t * 0.35 + j * 0.55 + seed));
            wd[j] = half * (0.35 + 0.65 * twist) * (1.0 - 0.35 * j / n);
        }
        for (int j = 0; j < n; j++) {
            double a0 = alpha * (j == 0 ? 0.6 : 1.0), a1 = alpha * (1.0 - 0.5 * Math.pow((j + 1.0) / n, 3));
            Vec3 l0 = p[j].subtract(side[j].scale(wd[j])), r0 = p[j].add(side[j].scale(wd[j]));
            Vec3 l1 = p[j + 1].subtract(side[j + 1].scale(wd[j + 1])), r1 = p[j + 1].add(side[j + 1].scale(wd[j + 1]));
            if (c.body()) GateDraw.gradient(c, l0, r0, r1, l1, SLASH_CRIMSON, 0.95 * a0, 0.95 * a0, 0.95 * a1, 0.95 * a1);
            if (c.glow()) {
                double sheen = Math.pow(Math.abs(Math.cos(t * 0.35 + j * 0.55 + seed)), 6);
                GateDraw.gradient(c, l0, r0, r1, l1, SILK_SHEEN, 0.35 * sheen * a0, 0.35 * sheen * a0, 0.35 * sheen * a1, 0.35 * sheen * a1);
            }
        }
    }

    /** The silk's sheen where it turns to the light. */
    static final int SILK_SHEEN = 0xFF8FA0;

    /**
     * The world slash {@code t} ticks in (owner, 2026-12-06: "rút kiếm chém ngang", "hiệu ứng 2D, vải lụa, gió", far more power): an ice
     * sword forms sheathed across the caster's hips, crimson silk hanging from the sheath and the pommel, the wind drawn in round them, a
     * gleam at the mouth as the thumb frees the blade; at SLASH_CUT it is drawn and swung flat in one stroke - a solid crescent of light
     * behind it, a smear, a white burst, ice thrown up, a gust blowing out - and a band of light runs out across the whole arc, slicing the
     * ground it passes through (server) while jagged ice is thrust up behind it; the blade is flicked, brought back and slid home, and as it
     * clicks in (SLASH_CLICK) the whole cut flashes white and the world shakes; thin crimson ribbons wave over the arc and glitter settles.
     */
    static void emitSlash(GateDraw.Ctx c, IceDomainCinematic.Slash sl, double t, Ground g) {
        if (t < 0 || t > IceDomainSequence.SLASH_END) return;
        Vec3 fw = new Vec3(sl.fx(), 0, sl.fz()), right = new Vec3(-sl.fz(), 0, sl.fx());
        Vec3 o = sl.origin(), body = slashBody(sl, t);
        double cut = IceDomainSequence.SLASH_CUT, since = t - cut, front = IceDomainSequence.slashFront(t), arc = IceDomainSequence.SLASH_ARC;
        double click = IceDomainSequence.SLASH_CLICK, start = IceSlashPose.swingStart();
        var rig = IceSlashPose.rig(t);
        Vec3 hand = IceSlashPose.world(body, fw, rig.hand()), dir = IceSlashPose.worldDir(fw, rig.blade());
        Vec3 mouth = IceSlashPose.world(body, fw, rig.mouth()), sheathDir = IceSlashPose.worldDir(fw, IceSlashPose.SHEATH);
        double len = IceSlashPose.BLADE, solid = rig.solid();
        // The sword and what happens round it are filmed from a couple of blocks away: they must not clear near the camera.
        double nearMin = c.nearMin, nearMax = c.nearMax;
        c.nearMin = 0.3;
        c.nearMax = 1.2;
        double glowUp = smooth((t - 8.0) / 8.0) * 0.6 + smooth((t - start + 0.5) / 1.0) * 0.4 - 0.4 * smooth((since - 4.0) / 10.0);
        // 1. Forming: the sheath crystallises from the mouth back along the hips, frost motes drawn into it; then the sword in it.
        double grow = easeOut(t / 6.0);
        if (solid > 0.01) {
            if (FX != null && c.body()) {
                sheath(mouth, sheathDir, IceSlashPose.SHEATH_LEN * grow, solid);
                double along = Math.max(-0.4, Math.min(len, c.eye.subtract(hand).dot(dir)));
                double near = smooth((Math.sqrt(c.eye.distanceToSqr(hand.add(dir.scale(along)))) - 0.5) / 1.5);
                sword(hand, dir, len, smooth((t - 3.0) / 3.0) * solid * near, glowUp);
            }
            if (c.glow()) {
                if (t < 9) {
                    double f = Math.sin(Math.PI * clamp01(t / 9.0));
                    GateDraw.halo(c, mouth.add(sheathDir.scale(0.6 * grow)), 1.4, 0.45 * f, CRYS_PALE);
                    for (int i = 0; i < 14; i++) {
                        double ph = clamp01(t / 7.0 - hash01(i, 681) * 0.4), a = hash01(i, 682) * TAU;
                        Vec3 to = mouth.add(sheathDir.scale(IceSlashPose.SHEATH_LEN * hash01(i, 683)));
                        Vec3 p = to.add(new Vec3(Math.cos(a), hash01(i, 684) - 0.2, Math.sin(a)).scale(1.6 * (1.0 - ph)));
                        GateDraw.sprite(c, p, 0.14, Math.sin(Math.PI * ph) * 0.8, i % 3 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
                    }
                }
                // a white-hot line down the blade's edge once it is out, brighter as it is swung
                if (t >= start && t < click) {
                    Vec3 e0 = hand.add(dir.scale(0.08)), e1 = hand.add(dir.scale(len * 0.97));
                    strip(c, e0, e1, 0.012 + 0.012 * glowUp, WHITE, 0.9 * solid, 0.7 * solid);
                    strip(c, e0, e1, 0.08 + 0.06 * glowUp, ICE_CYAN, 0.3 * solid, 0.15 * solid);
                    GateDraw.halo(c, hand.add(dir.scale(len * 0.5)), 0.6 + 0.6 * glowUp, 0.25 * glowUp * solid, CRYS_PALE);
                }
                // the gleam at the mouth as the thumb frees the blade (koiguchi), and the light gathering into it
                double gleam = smooth((t - 13.0) / 1.5) * (1.0 - smooth((t - start) / 1.0));
                if (gleam > 0.01) {
                    Vec3 m = mouth.subtract(sheathDir.scale(0.05));
                    GateDraw.sprite(c, m, 0.5 + 0.25 * Math.sin(t * 1.7), 0.9 * gleam, WHITE, GateAtlas.STAR, t);
                    GateDraw.halo(c, m, 0.9, 0.5 * gleam, CRYS_PALE);
                    for (int i = 0; i < 12; i++) {
                        double ph = (t * 0.08 + hash01(i, 641)) % 1.0, a = hash01(i, 642) * TAU;
                        Vec3 p = m.add(new Vec3(Math.cos(a), hash01(i, 644) - 0.3, Math.sin(a)).scale(2.2 * (1.0 - ph)));
                        GateDraw.sprite(c, p, 0.16, Math.sin(Math.PI * ph) * 0.8 * gleam, i % 3 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
                    }
                }
            }
            // 2. Silk: two tails from the sheath's mouth and a cord from the pommel, trailing where they have been (whipped on the draw),
            // lifted by the pressure while the cut is readied and blown out by its gust.
            double lift = smooth((t - 6.0) / 6.0) * (1.0 - smooth((t - start) / 2.0)), gust = Math.sin(Math.PI * clamp01(since / 14.0));
            Vec3 wind = new Vec3(0, 0.25 * lift + 0.1 * gust, 0).add(fw.scale(-0.2 * lift + 0.55 * gust)).add(right.scale(0.15 * gust));
            double floor = body.y + 0.04;
            for (int s = 0; s < 2; s++) {
                final int side = s;
                silk(c, tq -> {
                    var r = IceSlashPose.rig(tq);
                    return IceSlashPose.world(body, fw, r.mouth().add(IceSlashPose.SHEATH.scale(0.1 + 0.06 * side))).add(0, -0.05, 0);
                }, t, 13, 0.13, 0.055, 0.95 * solid * grow, 2.1 * s, wind, floor);
            }
            silk(c, tq -> {
                var r = IceSlashPose.rig(tq);
                return IceSlashPose.world(body, fw, r.hand().subtract(r.blade().scale(0.34)));
            }, t, 9, 0.12, 0.035, 0.95 * solid * smooth((t - 3.0) / 3.0), 4.7, wind.scale(0.6), floor);
        }
        // 3. The wind drawn in round the caster while the cut is readied: streaks spiralling in.
        double gather = smooth((t - 5.0) / 4.0) * (1.0 - smooth((t - start) / 1.0));
        if (c.glow() && gather > 0.01) {
            for (int i = 0; i < 30; i++) {
                double ph = (t * 0.06 + hash01(i, 691)) % 1.0, a0 = hash01(i, 692) * TAU, y = 0.2 + 2.4 * hash01(i, 693);
                double r0 = 0.8 + 7.0 * (1.0 - ph), a = a0 + 1.6 * ph, r1 = 0.8 + 7.0 * (1.0 - ph + 0.07), a1 = a0 + 1.6 * (ph - 0.07);
                Vec3 p0 = body.add(Math.cos(a) * r0, y, Math.sin(a) * r0), p1 = body.add(Math.cos(a1) * r1, y + 0.1, Math.sin(a1) * r1);
                strip(c, p1, p0, 0.025 + 0.02 * (1.0 - ph), WHITE, 0.0, 0.5 * Math.sin(Math.PI * ph) * gather);
            }
        }
        // 4. The swing: a solid crescent of light behind the blade (flat, hard-edged: the 2D smear), and a softer smear round it.
        if (FX != null && t > start && since < 3.5) {
            double life = 1.0 - smooth(since / 3.5);
            int n = 20;
            Vec3 pi = null, po = null;
            for (int j = 0; j <= n; j++) {
                double tj = t - 1.6 * j / n;
                Vec3[] b = slashBlade(body, fw, tj);
                double f = j / (double) n, thick = len * 1.0 * Math.sin(Math.PI * Math.min(1.0, 0.15 + 0.85 * f));
                Vec3 out = b[0].add(b[1].scale(len * 1.35)), in = b[0].add(b[1].scale(len * 1.35 - thick));
                if (pi != null) {
                    // (owner, 2026-12-06: "kiểu cọ vẽ") the smear is a stroke of a broad brush: white paint, its light added over it
                    double x0 = 1.0 - f, x1 = 1.0 - (j - 1.0) / n;
                    if (c.body()) FX.quad(false, in, pi, po, out, BRUSH_FX, 41, ICE_CYAN, ICE_CYAN, WHITE, WHITE, 0.85 * life, x0, x1, 0, 1);
                    if (c.glow()) FX.quad(true, in, pi, po, out, BRUSH_FX, 41, ICE_EDGE, ICE_EDGE, ICE_CYAN, ICE_CYAN, 0.3 * life, x0, x1, 0, 1);
                }
                pi = in; po = out;
            }
            // a hard cyan rim along the crescent's outer edge, one unbroken line
            if (c.glow()) {
                Vec3[] rim = new Vec3[n + 1];
                double[] rh = new double[n + 1], ra = new double[n + 1];
                for (int j = 0; j <= n; j++) {
                    Vec3[] b = slashBlade(body, fw, t - 1.6 * j / n);
                    rim[j] = b[0].add(b[1].scale(len * 1.38));
                    rh[j] = 0.06 * (1.0 - j / (double) n) + 0.005;
                    ra[j] = 0.9 * life;
                }
                lightLine(c, rim, rh, ICE_CYAN, ra);
            }
        }
        // the sword's light flung off on the flick (chiburi), and the click home: a ring of light at the mouth
        if (c.glow() && t > 28 && t < 36) {
            double u = (t - 28.0) / 8.0;
            for (int i = 0; i < 14; i++) {
                Vec3 p = hand.add(dir.scale(len * hash01(i, 695))).add(new Vec3(hash01(i, 696) - 0.5, -0.6 * u - 0.2 * hash01(i, 697), hash01(i, 698) - 0.5).scale(2.5 * u));
                GateDraw.sprite(c, p, 0.15, (1.0 - u) * 0.9, i % 3 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
            }
        }
        double ck = t - click;
        if (c.glow() && ck >= 0 && ck < 10) {
            double k = 1.0 - ck / 10.0;
            GateDraw.halo(c, mouth, 1.0 + 2.5 * ck, 0.9 * k * k, WHITE);
            GateDraw.sprite(c, mouth, 1.2 * k + 0.3, k, WHITE, GateAtlas.STAR, 0);
            // a ring of wind thrown out low all round the caster
            for (int i = 0; i < 36; i++) {
                double a = i * TAU / 36 + hash01(i, 699) * 0.1, r0 = 1.0 + 4.5 * ck * (0.7 + 0.5 * hash01(i, 700)), y = 0.2 + 0.8 * hash01(i, 701);
                Vec3 p0 = body.add(Math.cos(a) * r0, y, Math.sin(a) * r0), p1 = body.add(Math.cos(a) * (r0 + 2.0), y, Math.sin(a) * (r0 + 2.0));
                strip(c, p0, p1, 0.04, WHITE, 0.0, 0.6 * k);
            }
        }
        // the sword and sheath break into glitter as they go
        double gone = (t - click - 10.0) / 12.0;
        if (c.glow() && gone > 0 && gone < 1) {
            for (int i = 0; i < 30; i++) {
                double f = hash01(i, 601);
                Vec3 p = (i % 2 == 0 ? hand.add(dir.scale(len * f)) : mouth.add(sheathDir.scale(IceSlashPose.SHEATH_LEN * f)))
                        .add(new Vec3(hash01(i, 603) - 0.5, hash01(i, 604) * 0.6, hash01(i, 605) - 0.5).scale(3.0 * gone));
                GateDraw.sprite(c, p, 0.18, Math.sin(Math.PI * gone) * 0.9, i % 3 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
            }
        }
        if (since < 0) { c.nearMin = nearMin; c.nearMax = nearMax; return; }
        double open = smooth((since + 1.2) / (IceDomainSequence.SLASH_SWEEP + 1.0)), thEnd = arc - 2.0 * arc * open;
        double y0 = o.y + 1.2;   // the band rises a little as it runs out (y0 + 0.08 R), clear over the ice it raises
        // 3. The burst as it swings through: a white flash and ice thrown up from the ground round the caster.
        if (c.glow() && since < 8) GateDraw.halo(c, o.add(fw.scale(2.0)).add(0, 1.2, 0), 11.0, 0.5 * (1.0 - since / 8.0), SPEAR_AQUA);
        if (FX != null && c.body() && since < 26) {
            for (int i = 0; i < 26; i++) {
                double a = (hash01(i, 651) - 0.5) * 2.0 * arc * 1.2, r0 = 1.2 + 3.0 * hash01(i, 652);
                Vec3 out = fw.scale(Math.cos(a)).add(right.scale(Math.sin(a)));
                double vo = 0.25 + 0.35 * hash01(i, 653), vu = 0.35 + 0.4 * hash01(i, 654), s2 = since;
                Vec3 p = o.add(out.scale(r0 + vo * s2)).add(0, 0.2 + vu * s2 - 0.035 * s2 * s2, 0);
                if (p.y < o.y - 0.5) continue;
                Vec3 vel = out.scale(vo).add(0, vu - 0.07 * s2, 0).normalize();
                crystalSpike(c.eye, p, vel, 0.12 + 0.2 * hash01(i, 655), 0.5 + 0.9 * hash01(i, 656), 84 + i % 6, i, 0.3, 1.0);
            }
        }
        c.nearMin = nearMin;
        c.nearMax = nearMax;
        // 4. The wave of cutting light running out across the arc, left to right as the blade went (owner, 2026-12-05: "rẻ tiền"; refs
        // hslash-5..7): a tall curtain in the SWEEP material (white-hot core line, torn edges, speed streaks racing toward its head), an
        // echo behind it, its light thrown on the ground under it, thin speed lines trailing; after its run it crumbles into motes.
        double crest = 1.0 - smooth((since - IceDomainSequence.SLASH_RUN) / 6.0);
        // (owner, 2026-12-06, again: "vẫn còn kiểu mesh png") no texture in it any more: the curtain is light only - a soft wall glowing up
        // and down from the cut's line, brightest across the middle of the arc and at the head, a thin white core along the line, an echo
        // behind it; speed lines racing along it.
        if (c.glow() && crest > 0.01 && front > 0.5) {
            int n = 48;
            double mid0 = IceDomainSequence.SLASH_LINES[IceDomainSequence.SLASH_LINES.length - 1] * 0.5;
            for (int echo = 0; echo < 2; echo++) {
                double R = front * (1.0 - 0.06 * echo), al = crest * (echo == 0 ? 1.0 : 0.4);
                if (R < 0.8) continue;
                Vec3 pl = null;
                double hl = 0, el = 0;
                for (int k = 0; k <= n; k++) {
                    double f = (double) k / n, th = -(arc + (thEnd - arc) * f);
                    Vec3 p = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
                    p = new Vec3(p.x, o.y + IceDomainSequence.slashHeight(R) + mid0, p.z);
                    double env = Math.pow(Math.sin(Math.PI * f), 0.6), h = ((0.6 + 0.06 * Math.min(R, 90.0)) * (echo == 0 ? 1.0 : 0.7) + 1.5) * (0.5 + 0.5 * env);
                    if (pl != null) {
                        double a0 = 0.3 * al * el, a1 = 0.3 * al * env;
                        Vec3 p0 = pl, p1 = p;
                        GateDraw.gradient(c, p0.add(0, -hl, 0), p1.add(0, -h, 0), p1, p0, ICE_CYAN, 0, 0, a1, a0);
                        GateDraw.gradient(c, p0, p1, p1.add(0, h, 0), p0.add(0, hl, 0), ICE_CYAN, a0, a1, 0, 0);
                        if (echo == 0) {
                            double c0 = 0.6 * al * el, c1 = 0.6 * al * env;
                            GateDraw.gradient(c, p0.add(0, -0.35, 0), p1.add(0, -0.35, 0), p1, p0, WHITE, 0, 0, c1, c0);
                            GateDraw.gradient(c, p0, p1, p1.add(0, 0.35, 0), p0.add(0, 0.35, 0), WHITE, c0, c1, 0, 0);
                        }
                    }
                    pl = p; hl = h; el = env;
                }
            }
            for (int i = 0; i < 60; i++) {
                double th = -(arc + (thEnd - arc) * hash01(i, 661)), RR = front - 1.0 - 16.0 * hash01(i, 662);
                if (RR < 2) continue;
                double l = (3.0 + 8.0 * hash01(i, 663)) / RR, yy = o.y + IceDomainSequence.slashHeight(RR) + mid0 + (hash01(i, 664) - 0.5) * (2.0 + 0.08 * RR);
                Vec3 a = o.add(fw.scale(Math.cos(th) * RR)).add(right.scale(Math.sin(th) * RR)), b = o.add(fw.scale(Math.cos(th + l) * RR)).add(right.scale(Math.sin(th + l) * RR));
                strip(c, new Vec3(a.x, yy, a.z), new Vec3(b.x, yy, b.z), 0.025 + 0.003 * RR, WHITE, 0.0, 0.6 * crest);
            }
        }
        // (owner, 2026-12-07: "kèm với đó là kiếm khí") the sword's qi: three crescents of cutting air flung out one after another ahead of
        // the cut, each as thick as the cone it carves where it flies (slashThickness), brushed white with a white-hot core
        if (crest > 0.01 && front > 2.0) {
            for (int w = 0; w < 3; w++) {
                double R = front - 7.0 * w;
                if (R < 3.0) continue;
                double T = IceDomainSequence.slashThickness(R), al = crest * (1.0 - 0.28 * w) * smooth((R - 3.0) / 6.0);
                int n = 40;
                Vec3[] p = new Vec3[n + 1];
                double[] hw = new double[n + 1], bw = new double[n + 1], core = new double[n + 1], ca = new double[n + 1];
                for (int k = 0; k <= n; k++) {
                    double f = (double) k / n, th = -(arc + (thEnd - arc) * f), env = Math.pow(Math.sin(Math.PI * f), 0.7);
                    Vec3 q = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
                    p[k] = new Vec3(q.x, o.y + IceDomainSequence.slashCentre(R), q.z);
                    hw[k] = 0.5 * T * env + 0.02;
                    bw[k] = 0.2 * T * env + 0.02;
                    core[k] = 0.05 * T * env + 0.01;
                    ca[k] = al * env;
                }
                if (c.body()) brushStroke(p, bw, 1450 + w, w == 0 ? WHITE : CRYS_PALE, 0.7 * al, false);
                if (c.glow()) {
                    brushStroke(p, hw, 1460 + w, ICE_CYAN, 0.35 * al, true);
                    lightLine(c, p, core, WHITE, ca);
                }
            }
        }
        // The cut itself (owner, 2026-12-06: "cái vệt chém", "không chỉ 1 đường mà dày dày nhiều đường"; refs slash-world-cut-ref-*): a bundle of
        // hard white lines at the band's head, one for each line of the cut (SLASH_LINES) and thin ones between, each tapering to points;
        // jagged teeth of ice torn off its top and bottom edges, trailing back; and a darkness thrown behind it so it burns out of any ground.
        if (crest > 0.01 && front > 1.0) {
            double[] lines = IceDomainSequence.SLASH_LINES;
            double top = lines[lines.length - 1];
            int n = 44;
            if (c.shade() && since < IceDomainSequence.SLASH_RUN + 6) {
                for (int k = 0; k < 18; k++) {
                    double th = -arc + 2.0 * arc * (k + 0.5) / 18, R = front + 3.0 + 0.04 * front;
                    Vec3 p = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
                    double sz = 5.0 + 0.12 * R;
                    GateDraw.sprite(c, new Vec3(p.x, o.y + IceDomainSequence.slashHeight(R) + top * 0.5, p.z), sz, 0.55 * crest * Math.sin(Math.PI * (k + 0.5) / 18),
                            DECK_ABSORB, GateAtlas.SMOKE, k * 1.7);
                }
            }
            // (owner, 2026-12-06: "chưa kiểu cọ vẽ", the lines pieced with gaps; the bar is a painted water-style cut) each line of the cut is
            // one stroke of a brush across the whole arc - a dark wash of ink under it, white paint, its light added - fat in the middle
            // and pointed at both ends, wavering as a hand does; thin dry wisps above and below; waves curling off its top edge like
            // water, and flecks of paint flung off ahead of its head. One unbroken ribbon each: no joints to open.
            if (FX != null) {
                int ns = 40;
                for (int j = 0; j < lines.length + 2; j++) {
                    boolean main = j < lines.length;
                    double off = main ? lines[j] : (j == lines.length ? top + 0.9 : -1.0);
                    double lag = main ? 0.4 * j : 1.6 + 1.2 * (j - lines.length);
                    double a0 = main ? 0.0 : 0.1 + 0.1 * hash01(j, 741), a1 = main ? 1.0 : 0.72 + 0.15 * hash01(j, 742);
                    double R = Math.max(1.0, front + 0.6 - lag);
                    // bold, as a big brush is: a stroke several blocks tall far out (r84: thin lines from the caster's view)
                    double wMax = main ? (j == 0 ? 1.0 : 0.72) * (0.6 + 0.05 * R) : 0.2 + 0.012 * R;
                    Vec3[] p = new Vec3[ns + 1];
                    double[] hw = new double[ns + 1], ink = new double[ns + 1];
                    for (int k = 0; k <= ns; k++) {
                        double u = (double) k / ns, f = a0 + (a1 - a0) * u;
                        double waver = (0.25 + 0.012 * R) * Math.sin(u * 7.0 + j * 1.9 + hash01(j, 743) * 6.0) * Math.sin(Math.PI * u);
                        p[k] = arcAt(o, fw, right, arc, thEnd, f, R, off + waver);
                        // the belly a little past the middle, the tail pointed, the head a short taper
                        double shape = Math.pow(Math.sin(Math.PI * Math.pow(u, 0.8)), 0.75);
                        hw[k] = wMax * shape + 0.02;
                        ink[k] = hw[k] * 1.25 + 0.05;
                    }
                    int pat = 750 + j;
                    if (c.body() && main) {
                        // the ink wash under the paint, set a little low so it shows below it as a shadow
                        Vec3[] q = new Vec3[ns + 1];
                        for (int k = 0; k <= ns; k++) q[k] = p[k].add(0, -0.18 * wMax, 0);
                        brushStroke(q, ink, pat + 20, 0x0A1428, 0.85 * crest, false);
                    }
                    if (c.body()) brushStroke(p, hw, pat, main ? SPEAR_AQUA : ICE_CYAN, (main ? 1.0 : 0.7) * crest, false);
                    if (c.body() && main) {
                        // a narrower stroke of white laid down the middle of the pale one: two tones, as wet paint over a wash
                        double[] cw = new double[ns + 1];
                        for (int k = 0; k <= ns; k++) cw[k] = hw[k] * 0.3;
                        brushStroke(p, cw, pat + 60, WHITE, crest, false);
                    }
                    if (c.glow()) {
                        double[] gw = new double[ns + 1];
                        for (int k = 0; k <= ns; k++) gw[k] = hw[k] * (main ? 1.9 : 1.5);
                        brushStroke(p, gw, pat + 40, SPEAR_BODY, (main ? 0.4 : 0.25) * crest, true);
                    }
                }
                // waves curling off the top edge of the main stroke, rolling over as the cut passes
                double Rw = Math.max(1.0, front + 0.6);
                for (int w = 0; w < 7; w++) {
                    double f0 = 0.14 + 0.72 * (w + 0.5 * hash01(w, 761)) / 7.0;
                    double wsz = (0.7 + 0.5 * hash01(w, 762)) * (0.6 + 0.03 * Rw) * Math.pow(Math.sin(Math.PI * f0), 0.5);
                    double roll = clamp01((since - 2.0 - 4.0 * f0) / 6.0);
                    if (roll <= 0.01 || wsz < 0.2) continue;
                    int m = 18;
                    Vec3[] p = new Vec3[m + 1];
                    double[] hw = new double[m + 1];
                    Vec3 base = arcAt(o, fw, right, arc, thEnd, f0, Rw, lines[0]);
                    Vec3 along = arcAt(o, fw, right, arc, thEnd, f0 + 0.01, Rw, lines[0]).subtract(base).normalize();
                    for (int k = 0; k <= m; k++) {
                        double u = (double) k / m * roll;
                        // a spiral: up off the stroke and over, tightening into its eye
                        double ang = -Math.PI * 0.5 + u * TAU * 1.15, rad = wsz * (1.0 - 0.75 * u);
                        p[k] = base.add(along.scale(-Math.cos(ang) * rad - wsz * 0.4 * u)).add(0, wsz + Math.sin(ang) * rad, 0);
                        hw[k] = wsz * 0.16 * (1.0 - 0.8 * u) + 0.02;
                    }
                    if (c.body()) brushStroke(p, hw, 770 + w, WHITE, 0.9 * crest, false);
                    if (c.glow()) {
                        double[] gw = new double[m + 1];
                        for (int k = 0; k <= m; k++) gw[k] = hw[k] * 2.4;
                        brushStroke(p, gw, 780 + w, ICE_CYAN, 0.35 * crest, true);
                    }
                }
                // flecks of paint flung off ahead of the head
                if (c.body()) {
                    for (int i = 0; i < 12; i++) {
                        double life = clamp01(since / 3.0) * crest;
                        double f = 0.6 + 0.4 * hash01(i, 791), RR = front + 1.0 + 5.0 * hash01(i, 792);
                        double up = (hash01(i, 793) - 0.4) * (2.0 + 0.05 * RR);
                        Vec3 a = arcAt(o, fw, right, arc, thEnd, f, RR, up);
                        Vec3 b = arcAt(o, fw, right, arc, thEnd, Math.min(1.0, f + (0.4 + 0.8 * hash01(i, 794)) / Math.max(4.0, RR)), RR + 0.4, up + 0.2);
                        double h = 0.06 + 0.1 * hash01(i, 795);
                        brushStroke(new Vec3[]{a, a.add(b).scale(0.5), b}, new double[]{h * 0.4, h, h * 0.3}, 800 + i, i % 2 == 0 ? SPEAR_AQUA : WHITE, 0.8 * life, false);
                    }
                }
            }
        }
        // The gust of the cut: streaks of wind blown out across the arc ahead of the caster.
        if (c.glow() && since < 14) {
            double k = 1.0 - since / 14.0;
            for (int i = 0; i < 44; i++) {
                double th = (hash01(i, 702) * 2.0 - 1.0) * arc * 1.1, r0 = 1.5 + since * (2.2 + 2.5 * hash01(i, 703)), y = o.y + 0.3 + 3.2 * hash01(i, 704);
                double l = 2.0 + 3.0 * hash01(i, 705);
                Vec3 d = fw.scale(Math.cos(th)).add(right.scale(Math.sin(th)));
                Vec3 p0 = o.add(d.scale(r0)), p1 = o.add(d.scale(r0 + l));
                strip(c, new Vec3(p0.x, y, p0.z), new Vec3(p1.x, y, p1.z), 0.03 + 0.03 * hash01(i, 706), WHITE, 0.0, 0.55 * k);
            }
        }
        // The click home (SLASH_CLICK): the whole cut flashes - white lines across the arc at the cut's height, rippling out - and fades.
        double ckk = t - IceDomainSequence.SLASH_CLICK;
        if (c.glow() && ckk >= 0 && ckk < 18) {
            // (r123 review: the white band after the click) these arcs, stacked edge-on, were it: half as many, one line each, far fainter
            for (int ring = 0; ring < 14; ring += 2) {
                double R = 4.0 + 11.0 * ring, u = (ckk - 3.0 * R / IceDomainSequence.SLASH_LENGTH) / 15.0;
                if (u < 0 || u > 1 || R > IceDomainSequence.SLASH_LENGTH) continue;
                double al = (u < 0.08 ? u / 0.08 : 1.0 - smooth((u - 0.08) / 0.92)) * 0.45;
                int n = 24;
                for (double line : new double[]{IceDomainSequence.SLASH_LINES[1]}) {
                    Vec3[] p = new Vec3[n + 1];
                    double[] core = new double[n + 1], halo = new double[n + 1], ac = new double[n + 1], ah = new double[n + 1];
                    for (int k = 0; k <= n; k++) {
                        double th = -arc + 2.0 * arc * k / n, f = Math.sin(Math.PI * k / n);
                        Vec3 q = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
                        p[k] = new Vec3(q.x, o.y + IceDomainSequence.slashHeight(R) - 0.5 + line, q.z);
                        core[k] = (0.09 + 0.01 * R) * (0.3 + 0.7 * f);
                        halo[k] = (0.5 + 0.03 * R) * (0.3 + 0.7 * f);
                        ac[k] = al * f;
                        ah[k] = 0.12 * al * f;
                    }
                    lightLine(c, p, core, WHITE, ac);
                    lightLine(c, p, halo, ICE_CYAN, ah);
                }
            }
            // (r122 review: after the click white filled the top half) a smaller flash the world shows through
            if (ckk < 4) GateDraw.halo(c, o.add(fw.scale(20.0)).add(0, 3.0, 0), 16.0, 0.3 * (1.0 - ckk / 4.0), WHITE);
        }
        slashSeam(c, sl, t, g);
        slashRift(c, o, fw, right, t);
        // ...and its death: the curtain crumbling into motes that drift up and out where it stopped.
        double crumble = (since - IceDomainSequence.SLASH_RUN) / 22.0;
        if (c.glow() && crumble > 0 && crumble < 1) {
            for (int i = 0; i < 140; i++) {
                double th = (hash01(i, 671) * 2.0 - 1.0) * arc, RR = front * (0.93 + 0.07 * hash01(i, 672));
                double mid = 0.4 + 0.6 * Math.cos(th / arc * Math.PI * 0.5), h = (0.8 + 0.1 * Math.min(RR, 90.0)) * mid;
                double u = clamp01(crumble * 1.3 - hash01(i, 673) * 0.3);
                Vec3 p = o.add(fw.scale(Math.cos(th) * (RR + 3.0 * u))).add(right.scale(Math.sin(th) * (RR + 3.0 * u)));
                double y = y0 + 0.08 * RR + (hash01(i, 674) * 2.0 - 1.0) * h + 4.0 * u * u;
                mote(c, new Vec3(p.x, y, p.z), 0.25 + 0.35 * hash01(i, 675), Math.sin(Math.PI * u) * 0.9, i % 4 == 1 ? ICE_CYAN : WHITE, i, t);
            }
        }
        // 5. The ice (owner, 2026-12-06: "mấy cái spike giả đâu mất rồi"): blades of drawn crystal (no block) thrust up in rows behind the
        // band as it passes, leaning along the sweep, a burst of cold breath at each foot; near the end they break into glitter.
        List<IceDomainSequence.Spike> sheets = IceDomainSequence.slashSheets(o.x, o.z, fw.x, fw.z);
        // (r121 review: the field stood still after the hand-back) they break soon after the click, not a minute later
        double shatter = smooth((t - (IceDomainSequence.SLASH_CLICK + 20)) / 22.0);
        for (int i = 0; i < sheets.size(); i++) {
            var p = sheets.get(i);
            double up = t - (cut + IceDomainSequence.SLASH_RUN * slashAt(p.dist()));
            if (up < 0) break;
            double x = o.x + p.dx(), z = o.z + p.dz(), gy = groundY(g, x, z, o.y);
            // (r121 review: every blade leaning the same way) each one tipped its own way off the sweep
            Vec3 foot = new Vec3(x, gy, z), d = new Vec3(p.dirX() + 0.5 * (hash01(i, 2851) - 0.5), p.dirY() + 0.3 * hash01(i, 2852), p.dirZ() + 0.5 * (hash01(i, 2853) - 0.5)).normalize();
            double thrust = 1.0 - Math.pow(1.0 - clamp01(up / 4.0), 3) + 0.06 * Math.sin(Math.PI * clamp01(up / 4.0));
            // (after r117) they stand at full height and break apart, not shrink away
            double ln = (p.length() + 1.0) * thrust, broke = smooth(shatter / 0.15);
            // (owner, 2026-12-07: "có những thứ phải làm đặc") solid, as the spread's spikes are: r105's pale glass blades ran together
            Vec3 b0 = foot.subtract(d);
            double along = Math.max(0.0, Math.min(ln, c.eye.subtract(b0).dot(d)));
            double nearB = smooth((Math.sqrt(c.eye.distanceToSqr(b0.add(d.scale(along)))) - p.radius() - 2.0) / 8.0);
            if (nearB > 0.01 && broke < 1.0) {
                solidShard(c, b0, d, ln, (p.radius() + 0.2) * 0.8, nearB * (1.0 - broke), i);
                if (c.glow() && ln > 1.0) {
                    lightLine(c, new Vec3[]{b0.add(d.scale(ln * 0.45)), b0.add(d.scale(ln * 0.8)), b0.add(d.scale(ln))},
                            new double[]{0.05, 0.04, 0.01}, SPEAR_AQUA, new double[]{0.0, 0.5 * nearB, 0.8 * nearB});
                    GateDraw.sprite(c, b0.add(d.scale(ln)), 0.3 + 0.03 * ln, 0.6 * nearB, WHITE, GateAtlas.STAR, i);
                }
            }
            if (shatter > 0.0 && shatter < 1.0 && nearB > 0.01) {
                // its pieces: three chunks thrown off and tumbling down, a little smaller as they fall
                for (int q = 0; q < 3; q++) {
                    double s0 = 0.2 + 0.3 * q, a = hash01(i * 3 + q, 1611) * TAU, sp = 1.5 + 2.5 * hash01(i * 3 + q, 1612);
                    Vec3 at = foot.add(d.scale((p.length() + 1.0) * s0)).add(Math.cos(a) * sp * shatter, 3.0 * shatter - 9.0 * shatter * shatter, Math.sin(a) * sp * shatter);
                    Vec3 tum = new Vec3(Math.cos(a + shatter * 7.0), Math.sin(shatter * 5.0 + q), Math.sin(a + shatter * 7.0)).normalize();
                    double l = (p.length() + 1.0) * 0.3 * (1.0 - 0.5 * shatter);
                    solidShard(c, at.subtract(tum.scale(l * 0.5)), tum, l, (p.radius() + 0.2) * 0.45, nearB * (1.0 - smooth((shatter - 0.6) / 0.4)), i * 3 + q);
                }
            }
            if (shatter > 0.0 && shatter < 1.0 && c.glow()) {
                for (int q = 0; q < 4; q++) {
                    double s = hash01(i * 5 + q, 615), drop = shatter * (1.5 + 3.0 * hash01(i * 5 + q, 616));
                    Vec3 gp = foot.add(d.scale((p.length() + 1.0) * s)).add(0, -drop * drop * 0.6, 0);
                    GateDraw.sprite(c, gp, 0.25 + 0.2 * hash01(i, q), Math.sin(Math.PI * shatter) * 0.9, q % 2 == 0 ? WHITE : CRYS_PALE, GateAtlas.STAR, i + q);
                }
            }
            if (up < 26) {
                double k = 1.0 - up / 26.0;
                for (int q = 0; q < 3; q++) {
                    double a = hash01(i * 7 + q, 611) * TAU, rr = 1.0 + up * 0.3;
                    Vec3 mp = foot.add(Math.cos(a) * rr, 0.8 + up * 0.12, Math.sin(a) * rr);
                    if (c.body()) GateDraw.sprite(c, mp, 2.6 + up * 0.22, 0.2 * k, ICE_MIST, GateAtlas.SMOKE, a);
                }
                if (up < 6 && c.glow()) GateDraw.halo(c, foot.add(d.scale(p.length() * 0.5)), 5.0, 0.3 * (1.0 - up / 6.0), CRYS_PALE);
            }
        }
        // Snow and dust thrown up from the ground under the band as it passes, billowing and rolling out, hanging after it.
        if (c.body() && since > 0) {
            for (int i = 0; i < 110; i++) {
                double r = 4.0 + (Math.max(4.0, front) - 4.0) * Math.sqrt(hash01(i, 741)), pass = since - IceDomainSequence.SLASH_RUN * slashAt(r);
                double life = smooth(pass / 3.0) * (1.0 - smooth((pass - 14.0) / 40.0));
                if (life <= 0.01) continue;
                double th = (hash01(i, 742) * 2.0 - 1.0) * arc, rr = r + pass * 0.08;
                Vec3 p = o.add(fw.scale(Math.cos(th) * rr)).add(right.scale(Math.sin(th) * rr));
                if (p.distanceToSqr(c.eye) > 150 * 150) continue;
                Vec3 q = new Vec3(p.x, groundY(g, p.x, p.z, o.y) + 0.8 + pass * 0.07, p.z);
                double near = smooth((Math.sqrt(q.distanceToSqr(c.eye)) - 4.0) / 8.0);
                GateDraw.sprite(c, q, 3.0 + pass * 0.22 + 0.03 * r, 0.32 * life * near, i % 3 == 0 ? FOG_WALL : ICE_MIST, GateAtlas.SMOKE, hash01(i, 743) * TAU + pass * 0.02);
            }
        }
        // (owner, 2026-12-08: "nhát chém vẫn sao sao, chưa đủ đã") the cut itself, before anything opens: one razor line of white drawn
        // across the whole arc in a single tick, hanging a beat, then the world tears along it
        if (c.glow() && since >= -0.5 && since < 4.0) {
            double drawn = clamp01((since + 0.5) / 0.6), fade = 1.0 - smooth((since - 1.5) / 2.5);
            int n = 48;
            Vec3[] p = new Vec3[n + 1];
            double[] cw = new double[n + 1], ca = new double[n + 1], gw = new double[n + 1], ga = new double[n + 1];
            for (int k = 0; k <= n; k++) {
                double f = drawn * k / n, env = Math.pow(Math.sin(Math.PI * Math.min(1.0, (double) k / n)), 0.5);
                p[k] = riftMid(o, fw, right, f, RIFT_R);
                cw[k] = 0.09 * env + 0.01;
                ca[k] = fade * env;
                gw[k] = 0.9 * env;
                ga[k] = 0.45 * fade * env;
            }
            lightLine(c, p, cw, WHITE, ca);
            lightLine(c, p, gw, ICE_CYAN, ga);
        }
        // 6. (owner, 2026-12-07 brief: "dải ruy-băng ánh sáng đỏ liền mạch") the one warm colour of the domain: two unbroken ribbons of
        // crimson light swept across the view under the rift, following its slant, thick and thin as they wave, pointed at both ends.
        double rib = smooth((since - 3.0) / 8.0) * (1.0 - smooth((t - IceDomainSequence.SLASH_END + 35) / 35.0));
        if (rib > 0.01) {
            for (int r = 0; r < 2; r++) {
                int n = 56;
                Vec3[] p = new Vec3[n + 1];
                double[] hw = new double[n + 1], al = new double[n + 1], gw = new double[n + 1], ga = new double[n + 1];
                double ph = r * 2.3 + since * 0.05;
                for (int k = 0; k <= n; k++) {
                    // (r119 review: two thin sine lines) a brush stroke: swelling fast to a heavy belly a third of the way along, then a
                    // long thinning tail (still one unbroken ribbon, owner's brief)
                    double v = (double) k / n, f = 0.08 + 0.84 * v;
                    double env = Math.pow(Math.sin(Math.PI * Math.pow(v, 0.62)), 1.3) * (1.0 - 0.35 * v);
                    // (owner brief, r108: "kéo dải đỏ nhập vào quỹ đạo chém") weaving up and down through the cut, crossing it
                    double sway = (0.8 * riftHalf(f, since, ck, t) + 1.2 + 0.8 * r) * Math.sin(f * 5.0 + ph + r * 2.6);
                    p[k] = riftMid(o, fw, right, f, RIFT_R - 3.0 - 1.5 * r).add(0, sway, 0);
                    hw[k] = (1.1 + 0.35 * Math.sin(f * 7.0 + ph * 1.7)) * env * (r == 0 ? 1.0 : 0.6) + 0.005;   // (r120 review: thin at 30 blocks) a broad brush
                    al[k] = 0.95 * rib;
                    gw[k] = hw[k] * 2.6;
                    ga[k] = 0.3 * rib * env;
                }
                if (c.body()) smoothRibbon(c, p, hw, SLASH_CRIMSON, al);
                if (c.glow()) smoothRibbon(c, p, gw, 0xFF3D78, ga);
            }
        }
        // 7. The glitter storm settling over the arc.
        double storm = smooth((since - 5.0) / 12.0) * (1.0 - smooth((t - IceDomainSequence.SLASH_END + 30) / 30.0));
        if (c.glow() && storm > 0.01) {
            for (int i = 0; i < 260; i++) {
                double th = (hash01(i, 624) * 2.0 - 1.0) * arc, R = 3.0 + hash01(i, 621) * Math.max(0.0, front - 3.0);
                double ph = (since * (0.008 + 0.01 * hash01(i, 622)) + hash01(i, 623)) % 1.0;
                Vec3 p = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
                double y = groundY(g, p.x, p.z, o.y) + 16.0 * (1.0 - ph);
                if (p.distanceToSqr(c.eye) > 120 * 120) continue;
                double tw = 0.5 + 0.5 * Math.sin(since * (0.4 + hash01(i, 625)) + i);
                GateDraw.sprite(c, new Vec3(p.x, y, p.z), 0.2 + 0.25 * hash01(i, 626), Math.sin(Math.PI * ph) * tw * storm, i % 4 == 0 ? CRYS_PALE : WHITE, GateAtlas.STAR, i);
            }
        }
    }

    /**
     * The world cut (owner, 2026-12-06: "nhát cắt thế giới"): the instant the blade crosses, a hairline of white is drawn across the whole
     * arc at its far edge, before the band has got there; and wherever the ground stands above the cut, the slit it carves shines from
     * inside - white-hot as the band passes, cooling to a cold blue line on every hill face, flaring again as the click ripples out,
     * then dying.
     */
    private static void slashSeam(GateDraw.Ctx c, IceDomainCinematic.Slash sl, double t, Ground g) {
        if (!c.glow() || g == null) return;
        double since = t - IceDomainSequence.SLASH_CUT, ck = t - IceDomainSequence.SLASH_CLICK, arc = IceDomainSequence.SLASH_ARC;
        double L = IceDomainSequence.SLASH_LENGTH, front = IceDomainSequence.slashFront(t);
        if (since < 0 || ck > 45) return;
        Vec3 o = sl.origin(), fw = new Vec3(sl.fx(), 0, sl.fz()), right = new Vec3(-sl.fz(), 0, sl.fx());
        // the hairline at the far edge
        double hair = since < 2 ? 1.0 : 0.35 * (1.0 - smooth((since - IceDomainSequence.SLASH_RUN) / 4.0));
        if (ck >= 0) hair = Math.max(hair, 0.9 * Math.exp(-Math.max(0.0, ck - 3.0) / 4.0) * smooth(ck / 3.0));
        if (hair > 0.01) {
            int n = 64;
            Vec3 prev = null;
            for (int k = 0; k <= n; k++) {
                double th = -arc + 2.0 * arc * k / n;
                Vec3 p = o.add(fw.scale(Math.cos(th) * L)).add(right.scale(Math.sin(th) * L));
                p = new Vec3(p.x, o.y + IceDomainSequence.slashHeight(L), p.z);
                if (prev != null) {
                    double f = Math.pow(Math.sin(Math.PI * (k - 0.5) / n), 0.5);
                    strip(c, prev, p, 0.12 + 0.002 * prev.distanceTo(c.eye), WHITE, hair * f, hair * f);
                }
                prev = p;
            }
        }
        // the slit's light where the cut has passed through standing ground
        double fade = 1.0 - smooth((ck - 25.0) / 20.0);
        for (double r = 4.0; r < front; r += 2.0) {
            double passed = since - IceDomainSequence.SLASH_RUN * slashAt(r);
            double heat = Math.exp(-Math.max(0.0, passed) / 5.0);
            double flare = ck < 0 ? 0.0 : Math.exp(-Math.abs(ck - 3.0 * r / L) / 2.5);
            double a = Math.max(0.35, heat) * fade + 0.8 * flare;
            if (a < 0.02) continue;
            int color = heat + flare > 0.5 ? WHITE : ICE_CYAN;
            double y1 = Math.floor(o.y + IceDomainSequence.slashHeight(r)), dth = 2.0 / r;
            for (double th = -arc; th < arc; th += dth) {
                double c0 = Math.cos(th), s0 = Math.sin(th);
                double x = o.x + (fw.x * c0 + right.x * s0) * (r + 1.0), z = o.z + (fw.z * c0 + right.z * s0) * (r + 1.0);
                if (groundY(g, x, z, -1e9) <= y1) continue;
                double c1 = Math.cos(th + dth), s1 = Math.sin(th + dth);
                Vec3 a0 = new Vec3(o.x + (fw.x * c0 + right.x * s0) * r, y1, o.z + (fw.z * c0 + right.z * s0) * r);
                Vec3 a1 = new Vec3(o.x + (fw.x * c1 + right.x * s1) * r, y1, o.z + (fw.z * c1 + right.z * s1) * r);
                Vec3 b0 = new Vec3(o.x + (fw.x * c0 + right.x * s0) * (r + 2.0), y1, o.z + (fw.z * c0 + right.z * s0) * (r + 2.0));
                Vec3 b1 = new Vec3(o.x + (fw.x * c1 + right.x * s1) * (r + 2.0), y1, o.z + (fw.z * c1 + right.z * s1) * (r + 2.0));
                GateDraw.gradient(c, a0, a1, b1, b0, color, a, a, a, a);
            }
        }
    }

    /** The rift: its radius out from the caster, where it starts and ends across the view (radians off the cut's middle; wide end first),
     *  the height of its middle over the cut's line at the wide end and at the point, and its half-height at the wide end. */
    // (owner, r107: "sao vết chéo vậy, rút kiếm ngang mà") the draw is level, so the cut is level: no slant, only the sweeping bow
    static final double RIFT_TILT = 0.0, RIFT_BOW = 11.0;   // (r118 review: it read as a bar) bowed into a true crescent
    static final double RIFT_R = 30.0, RIFT_FROM = Math.toRadians(105), RIFT_TO = Math.toRadians(-105), RIFT_UP0 = 10.0, RIFT_UP1 = 8.0, RIFT_H = 8.0;   // (owner, r110: the lips stood far out round too little light) close round the line
    // (r90, owner: "thấy được cái đầu với cái đuôi" - both ends now well off the view; r91: set high to clear the ice blades, its ink bloomed
    // off the top of the view - back across the middle of it, the blades in front standing as its lower lip of ice, as in the ref)
    /** The light inside the rift: a pale lilac, streaked with white. */
    static final int RIFT_LIGHT = 0xA98CEB;
    /** The rift's lips and teeth: ink, a shade lighter on some teeth. */
    static final int RIFT_INK = 0x0F1830, RIFT_INK_LIT = 0x1D2C4E;
    /** How long before the click the sheathing starts drawing the rift closed, and when after it the rift bursts (the impact frames between). */
    static final double CLOSE_TICKS = 6.0, BURST_AT = 5.0;
    /** The cuts after the click (owner, 2026-12-06: plain white cuts slashed back and forth, no opening): how many, and when each is drawn
     *  (ticks after SLASH_CLICK; IceDomainCinematic jolts the camera then). The last is the big one. */
    static final int AFTER_CUTS = 12;
    static double afterCutStart(int i) { return i == AFTER_CUTS - 1 ? 19.0 : 8.0 + 0.7 * i + 0.4 * hash01(i, 881); }   // after the burst (r93: they buried it)

    /**
     * The rift (owner, 2026-12-06, refs owner-2026-12-06-rift-wedge and slash-progression-1..6), in beats:
     * 1. the cut: a white line drawn across the whole view, and the world torn open on its heels (owner, 2026-12-07: the cut is too fast
     *    to see, the rift is simply there): a wedge of ink-dark, its lips bristling with brushed ice teeth and icicles, its ends well off
     *    the view; dark blots of ink bloom out from it, pale shards of ice flung out diagonally among them, snow in the air;
     * 2. light: a beat behind, a glare of white and lilac floods into the tear from its middle line, rushing along it to the point;
     * 4. it holds, trembling as the sword goes home; at the click it zips shut into a white line (red impact frames, IceDomainCinematic),
     *    and bursts: light, shards and flecks of ink thrown out of it at the viewer, the ink scattering;
     * 5. then a flurry of plain white cuts slashed back and forth across the space in front, the last the biggest.
     */
    private static void slashRift(GateDraw.Ctx c, Vec3 o, Vec3 fw, Vec3 right, double t) {
        double since = t - IceDomainSequence.SLASH_CUT, ck = t - IceDomainSequence.SLASH_CLICK;
        if (since < 0) return;
        if (ck < 24) {   // through the burst
            int n = 64;
            Vec3 up = new Vec3(0, 1, 0);
            Vec3[] mid = new Vec3[n + 1], perp = new Vec3[n + 1], back = new Vec3[n + 1];
            double[] half = new double[n + 1], lit = new double[n + 1];
            double most = 0;
            for (int k = 0; k <= n; k++) {
                double f = (double) k / n;
                mid[k] = riftMid(o, fw, right, f, RIFT_R);
                back[k] = riftMid(o, fw, right, f, RIFT_R + 0.5);
                perp[k] = up;
                half[k] = riftHalf(f, since, ck, t);
                lit[k] = half[k] * riftLit(f, since);
                most = Math.max(most, half[k]);
            }
            if (most > 0.02) {
                // the tear: a brushed dark of ink behind, the light opening inside it from its middle line
                if (c.body()) {
                    // (owner brief, r108: "fix lỗi giãn texture tạo thành các vệt sọc dọc") the dark of the tear is flat, no stretched texture;
                    // its edge torn, the tears swept along the cut
                    for (int s = -1; s <= 1; s += 2) {
                        for (int k = 0; k < n; k++) {
                            if (half[k] < 0.02 && half[k + 1] < 0.02) continue;
                            double j0 = 1.1, j1 = 1.1;   // (after r116) a clean edge, the rim (riftTeeth) lies over it
                            GateDraw.gradient(c, back[k], back[k + 1], back[k + 1].add(0, s * j1 * half[k + 1], 0), back[k].add(0, s * j0 * half[k], 0),
                                    0x0A1226, 0.97, 0.97, 0.97, 0.97);
                        }
                    }
                    // (owner brief: "vệt lóe đỏ sắc lẹm cắt qua vùng sáng trắng") a hairline of red across the light, steeper than the rift
                    double fl = smooth(since / 0.8) * Math.exp(-Math.max(0.0, since - 1.0) / 2.5);   // at the snap
                    if (fl > 0.02) {
                        Vec3[] rp = new Vec3[n + 1];
                        double[] rw = new double[n + 1], ra = new double[n + 1];
                        for (int k = 0; k <= n; k++) {
                            double f = (double) k / n;
                            rp[k] = riftMid(o, fw, right, f, RIFT_R - 1.0).add(0, (0.45 - f) * 1.6 * lit[k] + 0.3 * lit[k], 0);
                            rw[k] = (0.06 + 0.012 * lit[k]) * Math.sin(Math.PI * f);
                            ra[k] = 0.95 * fl * smooth(lit[k] / 1.0);
                        }
                        smoothRibbon(c, rp, rw, 0xFF2448, ra);
                    }
                }
                // the front of the light rushing along it toward the point
                double ff = (since - 0.3) / 1.2;   // a glint racing along it as it snaps open
                if (c.glow() && ff > 0.0 && ff < 1.05) {
                    double fh = riftSpan(Math.min(1.0, ff));
                    Vec3 at = riftMid(o, fw, right, Math.min(1.0, ff), RIFT_R - 0.6);
                    GateDraw.halo(c, at, 4.0 + 1.2 * fh, 0.7 * (1.0 - smooth((ff - 0.8) / 0.25)), WHITE);
                    GateDraw.sprite(c, at, 1.5 + 0.4 * fh, 0.9 * (1.0 - smooth((ff - 0.8) / 0.25)), WHITE, GateAtlas.STAR, since);
                }
                riftTeeth(c, o, fw, right, since, ck, t);
                // sparks of light drifting in the space beyond, lilac and white
                if (c.glow()) {
                    for (int i = 0; i < 24; i++) {   // (owner, 2026-12-07: "loạn") fewer specks
                        double f = 0.04 + 0.9 * hash01(i, 931), h = riftLight(f, since, ck, t);
                        if (h < 1.0) continue;
                        double y = ((hash01(i, 932) * 2.0 - 1.0) * 0.8 + 0.25 * Math.sin(t * 0.07 + i)) * h;
                        double tw = 0.5 + 0.5 * Math.sin(t * (0.3 + 0.4 * hash01(i, 933)) + i * 2.1);
                        Vec3 p = riftMid(o, fw, right, Math.min(1.0, f + 0.002 * t * hash01(i, 934)), RIFT_R - 0.8).add(0, y, 0);
                        GateDraw.sprite(c, p, 0.15 + 0.35 * hash01(i, 935), 0.85 * tw * smooth(h / 3.0), i % 3 == 0 ? 0xF0B8E8 : WHITE, GateAtlas.STAR, i);
                    }
                    // motes of its light spilling out over the lips toward the viewer, one after another
                    for (int i = 0; i < 36; i++) {
                        double f = 0.03 + 0.94 * hash01(i, 1261), h = riftLight(f, since, ck, t);
                        if (h < 1.0) continue;
                        double u = (t * (0.04 + 0.03 * hash01(i, 1262)) + hash01(i, 1263)) % 1.0, side = hash01(i, 1264) < 0.5 ? -1.0 : 1.0;
                        Vec3 start = riftMid(o, fw, right, f, RIFT_R - 0.8);
                        Vec3 in = new Vec3(o.x - start.x, 0, o.z - start.z).normalize();
                        Vec3 p = start.add(0, side * h * (0.85 + 0.6 * u), 0).add(in.scale(9.0 * u)).add(riftAlong(o, fw, right, f, RIFT_R).scale(3.0 * u));
                        GateDraw.sprite(c, p, 0.2 + 0.35 * hash01(i, 1265), Math.sin(Math.PI * u) * 0.8 * smooth(h / 3.0),
                                i % 4 == 0 ? 0xF0B8E8 : i % 4 == 1 ? RIFT_LIGHT : WHITE, GateAtlas.STAR, i);
                    }
                    // streaks of light racing along inside it toward the point
                    for (int i = 0; i < 14; i++) {   // fewer and longer, kept near the hot middle
                        double f0 = (hash01(i, 1271) + t * (0.006 + 0.008 * hash01(i, 1272))) % 1.0, f1 = Math.min(1.0, f0 + 0.06 + 0.06 * hash01(i, 1273));
                        double h = riftLight(f0, since, ck, t);
                        if (h < 1.5) continue;
                        double y = (hash01(i, 1274) * 2.0 - 1.0) * 0.35 * h;
                        strip(c, riftMid(o, fw, right, f0, RIFT_R - 0.7).add(0, y, 0), riftMid(o, fw, right, f1, RIFT_R - 0.7).add(0, y, 0),
                                0.05 + 0.08 * hash01(i, 1275), WHITE, 0.0, 0.75 * smooth(h / 4.0));
                    }
                }
                // (r107: the inside of the opening graded to the same blue as the scene, so only its middle line showed and the bloom was
                // lost) the opening filled with light from its middle line out, white then cyan, strongest as it tears wide open
                if (c.glow()) {
                    double fill = 0.55 + 0.45 * Math.exp(-since / 4.0);   // brightest at the snap, then only fading
                    for (int s = -1; s <= 1; s += 2) {
                        for (int k = 0; k < n; k++) {
                            if (lit[k] < 0.05 && lit[k + 1] < 0.05) continue;
                            double a0 = fill * smooth(lit[k] / 1.5), a1 = fill * smooth(lit[k + 1] / 1.5);
                            Vec3 m0 = mid[k], m1 = mid[k + 1], w0 = m0.add(0, s * 0.45 * lit[k], 0), w1 = m1.add(0, s * 0.45 * lit[k + 1], 0);
                            // (owner, after r115: "cái ở giữa slash nó xấu") not a flat slab of white: white-hot only along its middle, easing
                            // through a lilac haze to a clear cyan at the rim, so the light has depth
                            Vec3 h0 = m0.add(0, s * 0.22 * lit[k], 0), h1 = m1.add(0, s * 0.22 * lit[k + 1], 0);   // (r118 review) the white band ~40% narrower
                            Vec3 e0 = m0.add(0, s * lit[k], 0), e1 = m1.add(0, s * lit[k + 1], 0);
                            GateDraw.gradient(c, m0, m1, e1, e0, SPEAR_AQUA, 0.5 * a0, 0.5 * a1, 0.15 * a1, 0.15 * a0);
                            GateDraw.gradient(c, m0, m1, w1, w0, 0xB8AEF2, 0.0, 0.0, 0.3 * a1, 0.3 * a0);
                            GateDraw.gradient(c, w0, w1, e1, e0, 0xB8AEF2, 0.3 * a0, 0.3 * a1, 0.05 * a1, 0.05 * a0);
                            GateDraw.gradient(c, m0, m1, h1, h0, WHITE, 0.95 * a0, 0.95 * a1, 0.55 * a1, 0.55 * a0);
                            GateDraw.gradient(c, h0, h1, w1, w0, WHITE, 0.55 * a0, 0.55 * a1, 0.0, 0.0);
                        }
                    }
                }
                // (owner brief, r108: no smooth rims round it like a tube of energy) a white-hot core along its middle instead
                if (c.glow()) {
                    double[] cw = new double[n + 1], ca = new double[n + 1];
                    for (int k = 0; k <= n; k++) { cw[k] = 0.18 + 0.09 * lit[k]; ca[k] = smooth(lit[k] / 0.6); }
                    lightLine(c, mid, cw, WHITE, ca);
                }
            }
            riftInk(c, o, fw, right, since, ck, t);
            // 1. the cut: a white line drawn across the view in a blink, burning a while, then lost in the glare
            double line = 1.0 - smooth((since - 3.0) / 6.0);
            if (c.glow() && line > 0.01) {
                int m = (int) Math.ceil(n * clamp01(since / 1.5));
                if (m >= 2) {
                    Vec3[] lp = new Vec3[m + 1];
                    System.arraycopy(mid, 0, lp, 0, m + 1);
                    slamLine(c, lp, 0.18, 1.4, line);
                }
            }
            // the seam where it shut: a white line burning through the impact frames, flaring as it bursts, then two lines of light thrown
            // apart from it, up and down, as the shock runs out
            // (r94: the lips met a beat before the line showed) it kindles as the lips come together, so the seam is never empty
            double slam = ck < -3.0 ? 0.0 : ck < 0 ? 0.8 * smooth((ck + 3.0) / 3.0) : ck < BURST_AT ? 0.8 : Math.exp(-(ck - BURST_AT) / 4.0);
            if (c.glow() && slam > 0.01) {
                double flare = ck < BURST_AT ? 0.0 : Math.exp(-(ck - BURST_AT) / 1.5);
                slamLine(c, mid, 0.15 + 0.5 * flare, 1.2 + 3.0 * flare, slam);
                GateDraw.halo(c, mid[n / 2], 34.0 + 20.0 * flare, 0.35 * slam + 0.5 * flare, WHITE);
                double sh = ck - BURST_AT;
                if (sh > 0 && sh < 10) {
                    double a = 1.0 - smooth(sh / 10.0), off = 2.5 * sh + 0.8 * sh * sh * 0.1;
                    for (int s = -1; s <= 1; s += 2) {
                        Vec3[] sp = new Vec3[n + 1];
                        for (int k = 0; k <= n; k++) sp[k] = mid[k].add(0, s * off, 0);
                        slamLine(c, sp, 0.08, 0.9, 0.8 * a);
                    }
                }
            }
            // the light drawn in as it closes: sparks pulled from all round into the seam
            double draw = ck > -CLOSE_TICKS - 1.0 && ck < 0.5 ? smooth((ck + CLOSE_TICKS + 1.0) / 2.0) * (1.0 - smooth(ck / 0.5)) : 0.0;
            if (c.glow() && draw > 0.01) {
                for (int i = 0; i < 120; i++) {
                    double f = hash01(i, 1301), u = (t * (0.12 + 0.08 * hash01(i, 1302)) + hash01(i, 1303)) % 1.0, side = hash01(i, 1304) < 0.5 ? -1.0 : 1.0;
                    double from = riftHalf(f, since, ck, t) + 3.0 + 8.0 * hash01(i, 1305);
                    Vec3 p = riftMid(o, fw, right, f, RIFT_R - 1.0).add(0, side * from * (1.0 - u * u * u), 0);
                    GateDraw.sprite(c, p, 0.2 + 0.3 * hash01(i, 1306), draw * Math.sin(Math.PI * u) * 0.9, i % 3 == 0 ? RIFT_LIGHT : WHITE, GateAtlas.STAR, i);
                }
            }
            riftBurst(c, o, fw, right, ck);
        }
        for (int i = 0; i < AFTER_CUTS; i++) afterCut(c, o, fw, right, ck - afterCutStart(i), i);
    }

    /** The rift's middle line {@code f} (0 wide end .. 1 point) across, {@code R} out. */
    private static Vec3 riftMid(Vec3 o, Vec3 fw, Vec3 right, double f, double R) {
        // (owner, 2026-12-07 brief: "bớt cảm giác tia sáng nằm ngang") slanted about 20 degrees and bowed into a sweeping arc
        double th = -(RIFT_FROM + (RIFT_TO - RIFT_FROM) * f);
        return arcAt(o, fw, right, RIFT_FROM, RIFT_TO, f, R, RIFT_UP0 + (RIFT_UP1 - RIFT_UP0) * f + RIFT_TILT * R * Math.sin(th) + RIFT_BOW * (Math.cos(th) - 0.5));
    }

    /** How far the rift stands open each way at {@code f}: a wedge, opening behind the cut, holding (breathing a little), zipped shut from
     *  the point back at the click. */
    private static double riftHalf(double f, double since, double ck, double t) {
        // (owner, 2026-12-07: "nó sẵn ở đó, vết nứt trắng đến sau vì nhát chém quá nhanh") the cut is too fast to see: the world is simply
        // torn open on the heels of the line, dark at first; the light comes after (riftLit)
        // (owner brief, r108: "bỏ co giãn phập phồng", "instant snap & decay") open to its widest at once, then only narrowing to a hairline
        // (owner, r109: "nó khép lại ngay không đẹp lắm"; restore tag ice-rift-r109) it no longer narrows: it holds open, settling a
        // little, until the sword going home draws it shut
        double open = easeOut(clamp01((since - 0.2) / 1.3)) * (0.88 + 0.12 * Math.exp(-Math.max(0.0, since - 1.5) / 4.0));
        // (owner, 2026-12-06: "thu kiếm + nổ"; r93: it shut under the impact frames, unseen) the sword sliding home draws it closed: the
        // ends first, slowly, then faster and faster until it is shut on the click
        double pull = clamp01((ck + CLOSE_TICKS) / CLOSE_TICKS * (1.0 + 0.35 * Math.abs(2.0 * f - 1.0)));
        double shut = 1.0 - Math.pow(pull, 2.2);
        return riftSpan(f) * open * shut;
    }

    /** How far the light has come into the torn rift at {@code f}: it floods in after the tear, from the wide end to the point. */
    private static double riftLit(double f, double since) {
        return smooth((since - 0.3) / 1.2);   // at once, with the snap
    }

    /** How far the light stands open each way at {@code f}: inside the tear, growing out from its middle line as it floods in. */
    private static double riftLight(double f, double since, double ck, double t) {
        return riftHalf(f, since, ck, t) * riftLit(f, since);
    }

    /** The rift's full half-height at {@code f} once open (no timing). */
    private static double riftSpan(double f) {
        // (owner brief, r108: "lưỡi liềm vuốt nhọn") a crescent: widest across the middle, drawn to needle points at both ends
        return RIFT_H * Math.pow(Math.sin(Math.PI * f), 2.3);   // (r118 review) a fuller belly, finer needles
    }

    /** The way along the rift at {@code f}, level. */
    private static Vec3 riftAlong(Vec3 o, Vec3 fw, Vec3 right, double f, double R) {
        return riftMid(o, fw, right, Math.min(1.0, f + 0.01), R).subtract(riftMid(o, fw, right, Math.max(0.0, f - 0.01), R)).normalize();
    }

    /** Beat 2: the ink. Dark blots bloom out from the cut's line and spread (ref slash-progression-1..3), the glare then pushing them back
     *  into the lips; pale shards of ice flung out diagonally among them; snow in the air. Swallowed and scattered as the rift slams shut. */
    private static void riftInk(GateDraw.Ctx c, Vec3 o, Vec3 fw, Vec3 right, double since, double ck, double t) {
        if (FX == null) return;
        double gone = smooth((ck - BURST_AT + 0.5) / 1.5);
        if (gone >= 1.0) return;
        double R = RIFT_R - 0.6;
        for (int i = 0; i < 0; i++) {   // (owner, after r116: "mượt đẹp") no blots of ink round the lips
            double f = (i + hash01(i, 1101)) / 150.0;
            double local = since - 0.6 - 1.5 * f - 0.8 * hash01(i, 1102);
            if (local <= 0) continue;
            double spread = easeOut(clamp01(local / 6.0)), side = hash01(i, 1103) < 0.5 ? -1.0 : 1.0;
            double reach = (0.15 + 0.85 * hash01(i, 1104) * hash01(i, 1108)) * (riftSpan(f) + 3.0) + 0.6;   // most close round the line
            double v = side * Math.max(reach * spread, riftHalf(f, since, ck, t) + 0.8);
            double size = (2.0 + 3.5 * hash01(i, 1105)) * (0.55 + 0.45 * Math.pow(1.0 - f, 0.5)) * (0.3 + 0.7 * spread) * (1.0 - gone);
            if (size < 0.05) continue;
            Vec3 at = riftMid(o, fw, right, f, R).add(0, v, 0), ahead = riftAlong(o, fw, right, f, R);
            double tilt = (hash01(i, 1106) - 0.5) * 0.8, len = size * (1.8 + 1.6 * hash01(i, 1107));
            Vec3 d = ahead.scale(Math.cos(tilt)).add(0, Math.sin(tilt), 0);
            Vec3[] p = {at.subtract(d.scale(len * 0.5)), at, at.add(d.scale(len * 0.5))};
            if (c.body()) {
                brushStroke(p, new double[]{size * 0.35, size * 0.62, size * 0.22}, 1100 + i % 24, i % 3 == 0 ? 0x16223C : i % 3 == 1 ? 0x1E2C48 : 0x263A5E,
                        0.93, false);
                // a paler wash laid in it, as the light catches the wet ink
                if (i % 2 == 0) brushStroke(new Vec3[]{p[0].add(0, size * 0.2, 0), p[1].add(0, size * 0.25, 0), p[2].add(0, size * 0.15, 0)},
                        new double[]{size * 0.15, size * 0.28, size * 0.08}, 1130 + i % 24, 0x4A6A9E, 0.7, false);
            }
        }
        // drops of ink dripping off the blots as the rift hangs open
        if (false) {   // (after r116) no drips
            for (int i = 0; i < 50; i++) {
                double f = hash01(i, 1281), side = hash01(i, 1282) < 0.5 ? -1.0 : 1.0;
                double u = (t * (0.035 + 0.03 * hash01(i, 1283)) + hash01(i, 1284)) % 1.0;
                double h = riftHalf(f, since, ck, t), off = h + 1.0 + 3.0 * hash01(i, 1285) * (riftSpan(f) + 3.0) / 16.0;
                Vec3 top = riftMid(o, fw, right, f, R - 0.2).add(0, side * off - 7.0 * u * u, 0);
                double l = 0.25 + 0.5 * u, w = (0.07 + 0.06 * hash01(i, 1286)) * (1.0 - gone);
                brushStroke(new Vec3[]{top.add(0, l, 0), top.add(0, l * 0.4, 0), top}, new double[]{0.01, w * 0.7, w}, 1290 + i % 12, 0x16223C,
                        0.9 * (1.0 - u) * smooth(u / 0.08), false);
            }
        }
        // pale shards of ice flung out diagonally from the line
        for (int i = 0; i < 28; i++) {   // (after r116) fewer
            double f = hash01(i, 1141), local = since - 1.0 - 1.5 * f - hash01(i, 1142);
            if (local <= 0) continue;
            double fly = easeOut(clamp01(local / 3.0)), side = hash01(i, 1143) < 0.5 ? -1.0 : 1.0;
            double reach = (0.2 + 0.9 * hash01(i, 1144)) * (riftSpan(f) + 5.0);
            double v = side * Math.max(reach * fly, riftHalf(f, since, ck, t) + 1.2);
            Vec3 at = riftMid(o, fw, right, f, R - 0.4).add(0, v, 0), ahead = riftAlong(o, fw, right, f, R);
            double tilt = side * (0.3 + 0.45 * hash01(i, 1145)), len = (1.5 + 4.5 * hash01(i, 1146)) * (0.5 + 0.5 * fly) * (1.0 - gone);
            double w = 0.12 + 0.3 * hash01(i, 1147);
            Vec3 d = ahead.scale(Math.cos(tilt)).add(0, Math.sin(tilt), 0);
            Vec3[] p = {at.subtract(d.scale(len * 0.5)), at, at.add(d.scale(len * 0.5))};
            if (c.body()) brushStroke(p, new double[]{w * 0.3, w, 0.02}, 1150 + i % 20, i % 3 == 0 ? WHITE : i % 3 == 1 ? CRYS_PALE : ICE_BRIGHT, 0.95, false);
            if (c.glow()) brushStroke(p, new double[]{w * 0.8, w * 2.2, 0.1}, 1170 + i % 20, ICE_CYAN, 0.3, true);
        }
        // snow in the air round it
        if (c.glow()) {
            double a = smooth((since - 1.0) / 3.0) * (1.0 - gone);
            for (int i = 0; i < 80; i++) {
                double f = hash01(i, 1181), v = (hash01(i, 1182) * 2.0 - 1.0) * (riftSpan(f) + 6.0) - 0.05 * since;
                Vec3 p = riftMid(o, fw, right, Math.min(1.0, f + 0.0015 * since), R - 2.0 * hash01(i, 1183)).add(0, v, 0);
                mote(c, p, 0.12 + 0.2 * hash01(i, 1184), 0.8 * a, WHITE, i, t);
            }
        }
    }

    /** Beat 4's burst, after the impact frames: the seam blows open for an instant and throws out light, shards of ice tumbling, streaks
     *  of white and flecks of ink - at the viewer and every way - with the shock. */
    private static void riftBurst(GateDraw.Ctx c, Vec3 o, Vec3 fw, Vec3 right, double ck) {
        double b = ck - BURST_AT;
        if (b < -0.5 || b > 18) return;
        for (int i = 0; i < 260; i++) {
            double f = 0.02 + 0.96 * hash01(i, 1221), u = clamp01((b + 0.5 - 0.8 * hash01(i, 1227)) / 13.0);
            if (u <= 0 || u >= 1) continue;
            Vec3 base = riftMid(o, fw, right, f, RIFT_R);
            Vec3 in = new Vec3(o.x - base.x, 0, o.z - base.z).normalize(), along = riftAlong(o, fw, right, f, RIFT_R);
            Vec3 vel = in.scale(0.5 + 1.5 * hash01(i, 1222)).add(0, (hash01(i, 1223) - 0.5) * 2.2, 0).add(along.scale((hash01(i, 1224) - 0.5) * 1.2));
            double go = 26.0 * easeOut(u);
            Vec3 p = base.add(vel.scale(go)).add(0, -3.0 * u * u, 0);
            int kind = i % 5;
            if (kind == 3 || kind == 4) {
                // a streak of white or a fleck of ink, drawn out along its flight
                if (!c.body()) continue;
                Vec3 tail = base.add(vel.scale(go * 0.75)).add(0, -3.0 * u * u * 0.7, 0);
                double w = (0.15 + 0.35 * hash01(i, 1225)) * (1.0 - u);
                brushStroke(new Vec3[]{tail, tail.add(p).scale(0.5), p}, new double[]{0.02, w, w * 0.6}, 1240 + i % 16,
                        kind == 4 ? 0x16223C : i % 3 == 0 ? WHITE : CRYS_PALE, 0.95 * (1.0 - u), false);
            } else if (kind == 2 && i % 10 == 2) {
                // a shard of ice tumbling
                if (!c.body()) continue;
                Vec3 spin = new Vec3(Math.cos(i + 7.0 * u), Math.sin(i * 1.3 + 5.0 * u), Math.sin(i * 0.7 + 6.0 * u)).normalize();
                crystalSpike(c.eye, p, spin, (0.15 + 0.25 * hash01(i, 1228)) * (1.0 - 0.5 * u), 0.6 + 1.4 * hash01(i, 1229), 84 + i % 6, i, 0.3, 1.0);
            } else if (c.glow()) {
                GateDraw.sprite(c, p, (0.5 + 0.9 * hash01(i, 1226)) * (1.0 - 0.4 * u), (1.0 - u) * 0.95,
                        kind == 0 ? RIFT_LIGHT : kind == 1 ? 0xF0B8E8 : WHITE, GateAtlas.STAR, i);
            }
        }
    }

    /** The rift's lips: a band of brushed ice along each (dark above, pale below) and teeth of it swept toward the point, the upper ones
     *  hanging down into the light, the lower ones rising. Drawn a little in front of the space so they never fight it for depth. */
    private static void riftTeeth(GateDraw.Ctx c, Vec3 o, Vec3 fw, Vec3 right, double since, double ck, double t) {
        // (owner, after r116: the saw "không phải vậy... tự điều chỉnh lại sao cho nó mượt đẹp và hợp với chiêu") the lips are smooth: a
        // dark rim tapering with the crescent to needle ends, a fine line of light along its inner edge, and long thin streaks of light
        // gliding along the cut just outside it, the way a clean draw leaves the air
        int n = 64;
        for (int s = -1; s <= 1; s += 2) {
            boolean upper = s > 0;
            Vec3[] edge = new Vec3[n + 1];
            double[] bw = new double[n + 1], ew = new double[n + 1], ea = new double[n + 1];
            for (int k = 0; k <= n; k++) {
                double f = (double) k / n, h = riftHalf(f, since, ck, t);
                edge[k] = riftMid(o, fw, right, f, RIFT_R - 0.05).add(0, s * h, 0);
                bw[k] = (upper ? 2.6 : 1.9) * Math.pow(Math.sin(Math.PI * f), 0.8) * smooth(h / 2.0);   // (r121 review: no dark against the white) a broader smooth rim
                ew[k] = (0.05 + 0.07 * Math.sin(Math.PI * f)) * smooth(h / 1.0);
                ea[k] = 0.9 * smooth(h / 1.5);
            }
            if (c.body())
                for (int k = 0; k < n; k++) {
                    if (bw[k] < 0.01 && bw[k + 1] < 0.01) continue;
                    // the rim: ink at its inner edge, lifting to a deep blue at its outer
                    GateDraw.quad(c, edge[k], edge[k + 1], edge[k + 1].add(0, s * bw[k + 1], 0), edge[k].add(0, s * bw[k], 0), RIFT_INK, 0.97);
                    GateDraw.gradient(c, edge[k].add(0, s * 0.45 * bw[k], 0), edge[k + 1].add(0, s * 0.45 * bw[k + 1], 0),
                            edge[k + 1].add(0, s * bw[k + 1], 0), edge[k].add(0, s * bw[k], 0), 0x2A4476, 0.0, 0.0, 0.8, 0.8);
                }
            if (!c.glow()) continue;
            lightLine(c, edge, ew, 0xCFEFFF, ea);
            // streaks gliding along the cut outside the rim, each its own lane, length and pace
            for (int i = 0; i < 9; i++) {
                double u = (t * (0.004 + 0.004 * hash01(i, 961 + s)) + hash01(i, 962 + s)) % 1.0, len = 0.1 + 0.12 * hash01(i, 963 + s);
                double f0 = u * (1.0 + len) - len, f1 = f0 + len;
                int m = 10;
                Vec3[] q = new Vec3[m + 1];
                double[] qw = new double[m + 1], qa = new double[m + 1];
                for (int j = 0; j <= m; j++) {
                    double f = clamp01(f0 + (f1 - f0) * j / m), h = riftHalf(f, since, ck, t);
                    double lane = (upper ? 1.5 : 1.1) * Math.sin(Math.PI * f) + 0.6 + 2.2 * hash01(i, 964 + s);
                    q[j] = riftMid(o, fw, right, f, RIFT_R - 0.1).add(0, s * (h + lane), 0);
                    double x = (double) j / m;
                    qw[j] = 0.06 * Math.sin(Math.PI * x);
                    qa[j] = 0.6 * Math.sin(Math.PI * x) * smooth(h / 2.0) * Math.sin(Math.PI * u);
                }
                lightLine(c, q, qw, i % 3 == 0 ? 0xB8AEF2 : 0xCFEFFF, qa);
            }
        }
    }

    /** One of the cuts after the click, {@code lt} ticks after it is drawn: a plain white cut slashed across the space in a blink, held a
     *  moment, then gone in glitter. */
    private static void afterCut(GateDraw.Ctx c, Vec3 o, Vec3 fw, Vec3 right, double lt, int i) {
        if (lt < 0 || lt > 9) return;
        boolean last = i == AFTER_CUTS - 1;
        double th = last ? 0.0 : (hash01(i, 882) * 2.0 - 1.0) * IceDomainSequence.SLASH_ARC * 0.35;
        // (r88: short, thin and bunched at the top of the view) long, across the middle of the view, crossing in front of the eyes
        double D = last ? 20.0 : 12.0 + 10.0 * hash01(i, 883), L = last ? 64.0 : 30.0 + 30.0 * hash01(i, 884);
        // back and forth: each leans the other way from the one before, so they cross
        double roll = last ? -0.08 : (i % 2 == 0 ? 1.0 : -1.0) * (0.35 + 0.75 * hash01(i, 885)), y = o.y + (last ? 4.0 : 1.0 + 6.0 * hash01(i, 886));
        // (owner, after r117: "vệt chém cần mượt và anime hơn") a crescent, not a straight bar: bowed well round
        double bow = (hash01(i, 887) < 0.5 ? -1.0 : 1.0) * (0.12 + 0.08 * hash01(i, 889)) * L;
        Vec3 rad = fw.scale(Math.cos(th)).add(right.scale(Math.sin(th))), tg = fw.scale(-Math.sin(th)).add(right.scale(Math.cos(th)));
        Vec3 along = tg.scale(Math.cos(roll)).add(0, Math.sin(roll), 0), perp = tg.scale(-Math.sin(roll)).add(0, Math.cos(roll), 0);
        if (hash01(i, 888) < 0.5) along = along.scale(-1.0);
        Vec3 ctr = new Vec3(o.x, y, o.z).add(rad.scale(D));
        int m = 24;
        // drawn out in a blink from its tail to its head, then wiped away from the tail after it, the way an anime cut is: no fade
        double head = easeOut(clamp01(lt / 0.5)), tail = Math.pow(clamp01((lt - 0.9) / (last ? 3.0 : 2.0)), 2.0);
        double life = 1.0 - smooth((tail - 0.85) / 0.15);
        double w = last ? 0.55 : 0.2 + 0.007 * D;
        Vec3[] p = new Vec3[m + 1];
        double[] hw = new double[m + 1], core = new double[m + 1], ca = new double[m + 1];
        for (int k = 0; k <= m; k++) {
            double x = (double) k / m, ud = tail + (head - tail) * x, bd = 1.0 - sq(2.0 * ud - 1.0);
            p[k] = ctr.add(along.scale(L * (ud - 0.5))).add(perp.scale(bow * bd));
            // the crescent: full in its middle, drawn to needle points at both ends of the whole cut, and to a point at the wiping tail
            hw[k] = w * Math.pow(Math.sin(Math.PI * ud), 0.7) * Math.pow(x, 0.35) + 0.01;
            core[k] = hw[k] * 0.4;
            ca[k] = life;
        }
        if (life > 0.01 && head - tail > 0.005) {
            if (c.body()) smoothRibbon(c, p, hw, WHITE, ca);
            if (c.glow()) {
                lightLine(c, p, core, WHITE, ca);
                double[] gw = new double[m + 1], ga = new double[m + 1];
                for (int k = 0; k <= m; k++) { gw[k] = hw[k] * 2.6; ga[k] = (last ? 0.22 : 0.4) * life; }
                lightLine(c, p, gw, ICE_CYAN, ga);
                GateDraw.sprite(c, p[m], last ? 2.6 : 1.1, 0.95 * (1.0 - smooth((lt - 0.4) / 0.5)), WHITE, GateAtlas.STAR, i);
                // (r122 review: a white-out over the top half after the click) the last cut's flash smaller and fainter
                if (lt < 1.5) GateDraw.halo(c, ctr, last ? 11.0 : 0.3 * L, (last ? 0.28 : 0.18) * (1.0 - lt / 1.5), WHITE);
            }
        }
        // gone in glitter along where it was
        double u = clamp01((lt - 2.5) / 6.0);
        if (c.glow() && u > 0 && u < 1) {
            int g = last ? 40 : 10;
            for (int j = 0; j < g; j++) {
                Vec3 at = p[(int) (hash01(i * 50 + j, 891) * m)];
                Vec3 v = new Vec3(hash01(i * 50 + j, 892) - 0.5, (hash01(i * 50 + j, 893) - 0.8) * 1.2, hash01(i * 50 + j, 894) - 0.5).scale(2.5 * easeOut(u));
                GateDraw.sprite(c, at.add(v), 0.15 + 0.25 * hash01(i * 50 + j, 895), (1.0 - u) * 0.8, j % 3 == 0 ? ICE_CYAN : WHITE, GateAtlas.STAR, j);
            }
        }
    }

    /** The opened slit in the ICE RIFT material: {@code mid} along its middle, opened {@code half} each way along {@code perp}. Body pass. */
    static void riftSheet(Vec3[] mid, Vec3[] perp, double[] half, int pattern, int tint, double alpha) {
        if (FX == null) return;
        int n = mid.length - 1;
        for (int k = 0; k < n; k++) {
            if (half[k] < 0.005 && half[k + 1] < 0.005) continue;
            Vec3 b0 = mid[k].subtract(perp[k].scale(half[k])), b1 = mid[k + 1].subtract(perp[k + 1].scale(half[k + 1]));
            Vec3 t0 = mid[k].add(perp[k].scale(half[k])), t1 = mid[k + 1].add(perp[k + 1].scale(half[k + 1]));
            FX.quad(false, b0, b1, t1, t0, IceFx.RIFT, pattern, tint, tint, tint, tint, alpha, (double) k / n, (double) (k + 1) / n, 0, 1);
        }
    }

    /** A cut snapping shut: a white line along {@code mid}, {@code core} and {@code glow} wide in the middle, tapering to its ends. */
    private static void slamLine(GateDraw.Ctx c, Vec3[] mid, double core, double glow, double a) {
        int n = mid.length;
        double[] hc = new double[n], hg = new double[n], ac = new double[n], ag = new double[n];
        for (int k = 0; k < n; k++) {
            double w = Math.pow(Math.sin(Math.PI * k / (n - 1.0)), 0.5);
            hc[k] = core * w + 0.02;
            hg[k] = glow * w;
            ac[k] = a * w;
            ag[k] = 0.4 * a * w;
        }
        lightLine(c, mid, hc, WHITE, ac);
        lightLine(c, mid, hg, ICE_CYAN, ag);
    }

    /** A point on the slash's arc {@code f} (0..1) of the way across (left to right, as the blade went), {@code R} out, {@code up} above its line. */
    private static Vec3 arcAt(Vec3 o, Vec3 fw, Vec3 right, double arc, double thEnd, double f, double R, double up) {
        double th = -(arc + (thEnd - arc) * f);
        Vec3 p = o.add(fw.scale(Math.cos(th) * R)).add(right.scale(Math.sin(th) * R));
        return new Vec3(p.x, o.y + IceDomainSequence.slashHeight(R) + up, p.z);
    }

    /** The two edges of a camera-facing ribbon through {@code p}, {@code half} wide each side; each joint's side is shared by both its
     *  pieces, so a bending ribbon has no notches or gaps (owner, 2026-12-06: the cut's lines were pieced together with gaps). */
    /** A smooth unbroken ribbon of one flat colour through {@code p}, {@code half} wide, facing the camera, in the current pass. */
    static void smoothRibbon(GateDraw.Ctx c, Vec3[] p, double[] half, int color, double[] alpha) {
        if (p.length < 2) return;
        Vec3[][] e = ribbonEdges(c.eye, p, half);
        for (int i = 0; i + 1 < p.length; i++)
            GateDraw.gradient(c, e[0][i], e[0][i + 1], e[1][i + 1], e[1][i], color, alpha[i], alpha[i + 1], alpha[i + 1], alpha[i]);
    }

    static Vec3[][] ribbonEdges(Vec3 eye, Vec3[] p, double[] half) {
        int n = p.length;
        Vec3[][] e = new Vec3[2][n];
        Vec3 last = new Vec3(0, 1, 0);
        for (int i = 0; i < n; i++) {
            Vec3 t = p[Math.min(n - 1, i + 1)].subtract(p[Math.max(0, i - 1)]);
            Vec3 s = t.cross(p[i].subtract(eye));
            s = s.lengthSqr() < 1e-12 ? last : s.normalize();
            last = s;
            e[0][i] = p[i].add(s.scale(half[i]));
            e[1][i] = p[i].subtract(s.scale(half[i]));
        }
        return e;
    }

    /**
     * One stroke of a brush through {@code p} (tail first), in the BRUSH material (a painted stroke: torn edges, dry-brush streaks breaking
     * up toward the tail, ink thick and thin), one unbroken ribbon {@code half} wide at each point. {@code light}: in the added pass.
     */
    static void brushStroke(Vec3[] p, double[] half, int pattern, int tint, double alpha, boolean light) {
        if (FX == null || p.length < 2 || alpha <= 0.01) return;
        Vec3[][] e = ribbonEdges(FX.eye(), p, half);
        int n = p.length - 1;
        for (int i = 0; i < n; i++)
            FX.quad(light, e[0][i], e[0][i + 1], e[1][i + 1], e[1][i], BRUSH_FX, pattern, tint, tint, tint, tint, alpha,
                    (double) i / n, (double) (i + 1) / n, 0, 1);
    }

    /** The BRUSH effect of the shared VFX shader (BlueRedDraw.BRUSH). */
    static final int BRUSH_FX = 12;

    /** A line of light through {@code p}: one unbroken camera-facing ribbon, {@code half} wide and {@code alpha} strong at each point. */
    static void lightLine(GateDraw.Ctx c, Vec3[] p, double[] half, int color, double[] alpha) {
        if (p.length < 2) return;
        Vec3[][] e = ribbonEdges(c.eye, p, half);
        for (int i = 0; i + 1 < p.length; i++)
            GateDraw.gradient(c, e[1][i], e[0][i], e[0][i + 1], e[1][i + 1], color, alpha[i], alpha[i], alpha[i + 1], alpha[i + 1]);
    }

    /** A camera-facing piece of an ICE SWEEP band from {@code a} (local x0, its tail side) to {@code b} (x1), {@code half} wide. */
    private static void sweepStrip(Vec3 eye, Vec3 a, Vec3 b, double half, double x0, double x1, int pattern, int tint, double alpha) {
        if (FX == null) return;
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5).subtract(eye));
        if (side.lengthSqr() < 1e-9) return;
        side = side.normalize().scale(half);
        FX.quad(true, a.subtract(side), b.subtract(side), b.add(side), a.add(side), IceFx.SWEEP, pattern, tint, tint, tint, tint, alpha, x0, x1, 0, 1);
    }

    /** A flat strip from {@code a} to {@code b} turned to face the camera, {@code half} wide, square-ended so strips chain without gaps. */
    private static void strip(GateDraw.Ctx c, Vec3 a, Vec3 b, double half, int color, double a0, double a1) {
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5).subtract(c.eye));
        if (side.lengthSqr() < 1e-9) return;
        side = side.normalize().scale(half);
        GateDraw.gradient(c, a.subtract(side), a.add(side), b.add(side), b.subtract(side), color, a0, a0, a1, a1);
    }

    /** 0..1 of the slash's run at which the cut reaches {@code along} blocks (inverse of IceDomainSequence.slashFront's easing). */
    static double slashAt(double along) {
        double f = clamp01(along / IceDomainSequence.SLASH_LENGTH);
        return 1.0 - Math.sqrt(1.0 - f);
    }

    static void emitDive(GateDraw.Ctx c, IceDomainCinematic.Dive d, double age, Ground g) {
        if (age < 0 || age > DIVE_END) return;
        double form = smooth(age / DIVE_FORM);
        double s = diveS(age);
        // (owner, 2026-12-07: "con rồng xấu quá", then "giống kiểu Al Huma") a great spear of ice falls point first out of the storm, an
        // aqua trail behind; it drives into the ground at the strike, stops dead a heartbeat, then bursts into its crystals.
        double pathLen = d.from().distanceTo(d.target());
        double driven = age < DIVE_HIT ? s : 1.0 + DIVE_PIERCE / Math.max(10.0, pathLen) * easeOut((age - DIVE_HIT) / PIERCE_TICKS);
        double after = age - DIVE_HIT - PIERCE_TICKS - 1.0;
        if (after <= 0) meteor(c, d, driven, age, form);
        else if (after < 30) {
            Vec3 at = divePoint(d, 1.0).add(0, 3.0, 0);
            diveShards(c, at, 16.0, after / 25.0, 997);
            for (int k = 0; k < 14; k++) {
                double a = hash01(k, 1521) * TAU;
                diveShards(c, at.add(Math.cos(a) * 5.0, 4.0 * hash01(k, 1522), Math.sin(a) * 5.0), 9.0, after / 30.0, 1000 + k);
            }
        }
        diveSigil(c, d, age);
        shockCone(c, d, age, s);
        downdraft(c, d, age, s, g);
        // Gathering: glitter converging on the meteor as it forms.
        if (c.glow() && age < DIVE_FORM + 6) {
            Vec3 at = divePoint(d, s);
            for (int i = 0; i < 90; i++) {
                double far = (1.0 - form) * (12 + 30 * hash01(i, 302));
                double a = hash01(i, 303) * TAU, b = hash01(i, 304) * Math.PI - Math.PI / 2;
                Vec3 p = at.add(Math.cos(a) * Math.cos(b) * far, Math.sin(b) * far, Math.sin(a) * Math.cos(b) * far);
                mote(c, p, 0.35, 0.9 * (1 - smooth((age - DIVE_FORM) / 6.0)), i % 4 == 1 ? LILY_VIOLET : WHITE, i, age);
            }
        }
        // Tearing through: lines of wind streaming back along it, a cone of vapour round the head, and the hole it rips in the clouds.
        if (age >= DIVE_FORM && age < DIVE_HIT + 3) {
            Vec3 head = divePoint(d, Math.min(1.0, s)), dir = d.target().subtract(d.from()).normalize();
            Vec3 a1 = dir.cross(new Vec3(0, 1, 0)), a2;
            a1 = a1.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : a1.normalize();
            a2 = dir.cross(a1).normalize();
            if (c.glow()) {
                for (int i = 0; i < 46; i++) {
                    double ang = hash01(i, 401) * TAU, r = 5.0 + 9.0 * hash01(i, 402), back = 6.0 + 30.0 * hash01(i, 403);
                    Vec3 off = a1.scale(Math.cos(ang) * r).add(a2.scale(Math.sin(ang) * r));
                    Vec3 p0 = head.add(off).subtract(dir.scale(back)), p1 = p0.subtract(dir.scale(14.0 + 20.0 * hash01(i, 404)));
                    GateDraw.streamer(c, p0, p1, 0.12 + 0.12 * hash01(i, 405), i % 4 == 0 ? LILY_SKY : WHITE, 0.55, 0);
                }
                for (int i = 0; i < 10; i++) {
                    double ang = i * TAU / 10 + age;
                    Vec3 p = head.subtract(dir.scale(4.0)).add(a1.scale(Math.cos(ang) * 8.0)).add(a2.scale(Math.sin(ang) * 8.0));
                    GateDraw.sprite(c, p, 6.0, 0.22, ICE_MIST, GateAtlas.CLOUD, ang);
                }
            }
        }
        tearDeck(c, d, age);
        // Frost streaming off it as it dives.
        if (c.glow() && age >= DIVE_FORM && age < DIVE_HIT + 4) {
            for (int i = 0; i < 70; i++) {
                double lag = hash01(i, 311) * 10.0;
                Vec3 p = divePoint(d, Math.max(-0.4, diveS(age - lag)));
                double r = 3.0 + 3.0 * hash01(i, 312);
                double a = hash01(i, 313) * TAU;
                mote(c, p.add(Math.cos(a) * r, Math.sin(a) * r * 0.6, Math.sin(a) * r), 0.3, 0.8 * (1 - lag / 10.0), WHITE, i, age);
            }
        }
        if (age >= DIVE_HIT) impact(c, d, age - DIVE_HIT, g);
    }

    /**
     * The wind the dive drives down before it (owner, 2026-12-05): streaks of cutting wind racing down the dive's line round the dragon and
     * on ahead of its head to the ground, faster than it; in the last ticks the ground under the strike is flattened, frost blown out in
     * waves by the pressure.
     */
    private static void downdraft(GateDraw.Ctx c, IceDomainCinematic.Dive d, double age, double s, Ground g) {
        if (FX == null || !c.glow() || age < DIVE_FORM * 0.5 || age > DIVE_HIT + 6) return;
        double on = smooth((age - DIVE_FORM * 0.5) / 6.0) * (1.0 - smooth((age - DIVE_HIT) / 6.0));
        Vec3 from = d.from(), to = d.target(), dir = to.subtract(from).normalize();
        Vec3 a1 = dir.cross(new Vec3(0, 1, 0));
        a1 = a1.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : a1.normalize();
        Vec3 a2 = dir.cross(a1).normalize();
        double total = from.distanceTo(to), headAt = Math.min(1.0, s) * total;
        for (int i = 0; i < 44; i++) {
            // each streak runs down the line on its own clock, from above the head to the ground, wider round the head
            double ph = (age * (0.05 + 0.03 * hash01(i, 481)) + hash01(i, 482)) % 1.0;
            // (owner, 2026-12-06: the streaks reached the ground before the dragon did) they stream back past the head, never ahead of it
            double along = headAt + 6.0 - 60.0 * ph;
            double near = Math.exp(-Math.abs(along - headAt) / 30.0);
            double ang = hash01(i, 483) * TAU, rr = 10.0 + 18.0 * hash01(i, 484) + 6.0 * near;
            Vec3 c0 = from.add(dir.scale(along)).add(a1.scale(Math.cos(ang) * rr)).add(a2.scale(Math.sin(ang) * rr));
            double l = 14.0 + 22.0 * hash01(i, 485);
            double clear = smooth((Math.sqrt(c.eye.distanceToSqr(c0.subtract(dir.scale(l * 0.5)))) - 6.0) / 10.0);
            sweepStrip(c.eye, c0.subtract(dir.scale(l)), c0, 0.35 + 0.5 * hash01(i, 486) + 0.6 * near, 0, 1, 90 + 2 * (i % 6),
                    i % 3 == 0 ? LILY_SKY : ICE_BRIGHT, 0.75 * on * clear * Math.sin(Math.PI * ph));
        }
        // the pressure on the ground, the last 12 ticks: frost blown out in waves from under the strike
        double press = smooth((age - (DIVE_HIT - 12)) / 8.0) * (1.0 - smooth((age - DIVE_HIT) / 4.0));
        if (press > 0.01) {
            double gy = groundY(g, to.x, to.z, to.y);
            for (int k = 0; k < 3; k++) {
                double ph = (age / 7.0 + k / 3.0) % 1.0, rr = 4.0 + 26.0 * easeOut(ph), w = 2.0 + 4.0 * ph;
                Vec3 pi = null, po = null;
                for (int i = 0; i <= 32; i++) {
                    double a0 = i * TAU / 32;
                    Vec3 in = new Vec3(to.x + Math.cos(a0) * (rr - w), 0, to.z + Math.sin(a0) * (rr - w)), out = new Vec3(to.x + Math.cos(a0) * rr, 0, to.z + Math.sin(a0) * rr);
                    in = new Vec3(in.x, groundY(g, in.x, in.z, gy) + 0.15, in.z);
                    out = new Vec3(out.x, groundY(g, out.x, out.z, gy) + 0.15, out.z);
                    if (pi != null) FX.quad(true, pi, in, out, po, IceFx.SWEEP, 101 + 2 * k, LILY_SKY, LILY_SKY, ICE_BRIGHT, ICE_BRIGHT,
                            0.75 * press * (1.0 - ph), ((i - 1) % 8) / 8.0, ((i - 1) % 8 + 1) / 8.0, 0, 1);
                    pi = in; po = out;
                }
            }
        }
    }

    /** A piece of the dragon's body {@code r} thick shattering, {@code u} (0..1) of the way through: crystal shards thrown out and falling,
     *  glitter and a puff of frost. */
    private static void diveShards(GateDraw.Ctx c, Vec3 at, double r, double u, int k) {
        u = clamp01(u);
        for (int i = 0; i < 5; i++) {
            int h = k * 7 + i;
            double a = hash01(h, 451) * TAU, b = (hash01(h, 452) - 0.3) * 1.4, sp = (0.5 + hash01(h, 453)) * r * 1.6;
            Vec3 out = new Vec3(Math.cos(a) * Math.cos(b), Math.sin(b), Math.sin(a) * Math.cos(b));
            Vec3 p = at.add(out.scale(sp * easeOut(u))).add(0, -9.0 * u * u, 0);
            Vec3 spin = new Vec3(Math.cos(a + u * 5.0), Math.sin(u * 4.0 + i), Math.sin(a + u * 5.0)).normalize();
            double sz = r * (0.25 + 0.3 * hash01(h, 454)) * (1.0 - u * 0.6);
            crystalLimb(p.subtract(spin.scale(sz * 0.5)), p.add(spin.scale(sz * 0.5)), sz * 0.3, 0, 4, 300 + h % 40, 0.95 * (1.0 - u * u), SPEAR_BODY, SPEAR_RIM);
            if (c.glow()) GateDraw.sprite(c, p, 0.4 + 0.3 * hash01(h, 455), (1.0 - u) * 0.9, i % 2 == 0 ? WHITE : SPEAR_AQUA, GateAtlas.STAR, h);
        }
        if (c.body() && u < 0.7) GateDraw.sprite(c, at.add(0, r * 0.5 * u, 0), r * (1.2 + 1.5 * u), 0.22 * (1.0 - u / 0.7), ICE_MIST, GateAtlas.SMOKE, k + u);
    }

    /** The hole the dive rips in the storm deck: the clouds there blown outward in a ring, a flash inside them, a shock ring racing out. */
    private static void tearDeck(GateDraw.Ctx c, IceDomainCinematic.Dive d, double age) {
        double deckY = d.target().y + DECK_HEIGHT;
        double sAt = (d.from().y - deckY) / Math.max(1.0, d.from().y - d.target().y);
        double tIn = DIVE_FORM + (DIVE_HIT - DIVE_FORM) * Math.pow(clamp01(sAt), 1.0 / 1.7);
        double a = age - tIn;
        if (a < 0 || a > 70) return;
        Vec3 e = divePoint(d, sAt);
        double life = 1.0 - smooth((a - 40) / 30.0);
        double r = 6.0 + 34.0 * easeOut(a / 22.0);
        for (int i = 0; i < 22; i++) {
            double ang = i * TAU / 22 + hash01(i, 411) * 0.3;
            Vec3 p = e.add(Math.cos(ang) * r * (0.85 + 0.3 * hash01(i, 412)), (hash01(i, 413) - 0.5) * 6, Math.sin(ang) * r * (0.85 + 0.3 * hash01(i, 412)));
            double sz = 9.0 + 7.0 * hash01(i, 414);
            if (c.shade()) GateDraw.sprite(c, p, sz * 1.1, 0.5 * life, DECK_ABSORB, GateAtlas.SMOKE, ang + a * 0.01);
            if (c.glow()) GateDraw.sprite(c, p, sz, 0.14 * life, i % 3 == 0 ? LILY_VIOLET : LILY_SKY, GateAtlas.SMOKE, ang + 1.3);
        }
        if (c.glow()) {
            if (a < 6) GateDraw.halo(c, e, 30.0 * (1 - a / 8.0), 0.8 * (1 - a / 6.0), LILY_CORE);
            double ring = 4.0 + 60.0 * easeOut(a / 16.0), rk = clamp01(1.0 - a / 18.0);
            for (int i = 0; i < 40 && rk > 0; i++) {
                double a0 = i * TAU / 40, a1 = (i + 1) * TAU / 40;
                ribbon(c, e.add(Math.cos(a0) * ring, 0, Math.sin(a0) * ring), e.add(Math.cos(a1) * ring, 0, Math.sin(a1) * ring), 1.2, WHITE, 0.6 * rk, 0.6 * rk);
            }
        }
    }

    /** 0 for a piece of the dragon ending right at the camera, 1 from a dozen blocks off: it clears rather than fill the frame. */
    private static double clearOf(GateDraw.Ctx c, Vec3 p) {
        return smooth((Math.sqrt(c.eye.distanceToSqr(p)) - 3.0) / 10.0);
    }

    /** The spear's half-width (blocks); it is about twelve times as long. */
    static final double SPEAR_W = 11.0;

    /**
     * The spear of ice at {@code s} along the dive (owner, 2026-12-07: in place of the dragon, then "giống kiểu Al Huma", refs
     * owner-2026-12-07-spear-crystal-1/2; then "làm cái icicle đó trơn thôi, thêm màu màu vô, đừng cho nó lòi lòi gì ra"): one long
     * smooth six-faced crystal, pointed at both ends, falling point first; solid, its colour running down its length from a deep indigo at
     * the tail through azure to a bright ice cyan and a white point, a cold light inside it along its heart; nothing standing off it.
     * A glare at its point and an aqua trail of light and pale ice behind it.
     */
    private static void meteor(GateDraw.Ctx c, IceDomainCinematic.Dive d, double s, double age, double form) {
        Vec3 fwd = d.target().subtract(d.from()).normalize(), h = divePoint(d, s);
        Frame fr = Frame.of(fwd);
        double W = SPEAR_W * (0.35 + 0.65 * form);
        Vec3 nose = h.add(fwd.scale(3.6 * W)), tail = h.subtract(fwd.scale(5.4 * W));   // (owner, r106: "nhọn quá") shorter, fuller
        // (owner, after r115: "nên có formation") it crystallises out of its sigil, the point pushing forward from the tail
        nose = tail.lerp(nose, 0.08 + 0.92 * easeOut(clamp01((age - 4.0) / (DIVE_FORM - 11.0))));   // (r118 review) whole by ~17, held before it falls
        // (r103: it went glassy as the camera came near its middle) it only clears right at the camera
        // (r121 review: from the low camera it was a glass slab, the ground showing through) solid all through once it is half formed
        double bodyA = Math.min(1.0, 2.0 * form) * smooth((Math.sqrt(c.eye.distanceToSqr(h)) - 1.0) / 2.0);
        // the body in rings down its length, each piece its own colour (tail 0 .. point 1), widest a little behind the middle
        int m = 14;
        Vec3[] body = new Vec3[m + 1];
        double[] r = new double[m + 1], f = new double[m + 1];
        for (int i = 0; i <= m; i++) {
            f[i] = (double) i / m;
            body[i] = tail.lerp(nose, f[i]);
            double x = f[i] < 0.5 ? f[i] / 0.5 : 1.0 - (f[i] - 0.5) / 0.5;   // 0 at the points, 1 at its widest
            r[i] = W * Math.pow(clamp01(x), f[i] < 0.5 ? 0.28 : 0.34);
        }
        for (int i = 0; i < m; i++) {
            int col = spearColour(0.5 * (f[i] + f[i + 1]));
            solidTube(c, new Vec3[]{body[i], body[i + 1]}, new double[]{r[i], r[i + 1]}, new double[]{bodyA, bodyA}, 6,
                    mix(col, 0x050A1C, 0.8), mix(col, WHITE, 0.15));   // (r122 review: a flat panel from below) deeper shadow faces
        }
        // bright lines down its ridges, every other one, so its cut faces read as a weapon's edges
        if (c.glow()) {
            Vec3[][] ridge = tubeRings(body, r, 6);
            for (int k = 0; k < 6; k++) {   // (r122 review: one ridge showed from the low angle) all six, every other one brighter
                Vec3[] q = new Vec3[m + 1];
                double[] qw = new double[m + 1], qa = new double[m + 1];
                double kb = k % 2 == 0 ? 1.0 : 0.5;
                for (int i = 0; i <= m; i++) { q[i] = ridge[i][k]; qw[i] = 0.05 * W * (0.4 + 0.6 * f[i]) * kb; qa[i] = 0.75 * bodyA * (0.35 + 0.65 * f[i]) * kb; }
                lightLine(c, q, qw, k == 0 ? WHITE : SPEAR_RIM, qa);
            }
        }
        // a faint glassy sheen over it, flush with the body
        double[] sa = new double[m + 1], skin = new double[m + 1];
        for (int i = 0; i <= m; i++) { skin[i] = r[i] * 1.01; sa[i] = 0.18 * bodyA; }
        crystalTube(body, skin, sa, 6, 400, SPEAR_AQUA, WHITE);
        // the trail's body: a stream of pale ice behind it (ref 2), solid enough to read against the sky
        int n = 24;
        Vec3[] p = new Vec3[n + 1];
        double[] hw = new double[n + 1], core = new double[n + 1], glow = new double[n + 1];
        for (int k = 0; k <= n; k++) {
            double ff = (double) k / n, w = Math.sin(ff * 9.0 - age * 0.6) * W * 0.25 * ff;
            p[k] = tail.add(fwd.scale(2.0 * W)).subtract(fwd.scale(130.0 * ff)).add(fr.dir(1.0).scale(w));
            hw[k] = W * 0.8 * Math.pow(1.0 - ff, 0.8) + 0.2;
            core[k] = hw[k] * 0.3;
            glow[k] = hw[k] * 1.5;
        }
        // (r106: seen end-on from under the fall it folded into a pale square at the tail) the trail fades as the camera lines up with it
        double vd = Math.abs(h.subtract(c.eye).normalize().dot(fwd)), tr = form * smooth((Math.sqrt(1.0 - vd * vd) - 0.45) / 0.35);
        // (r122: the "cube" at the sigil's heart was this trail seen end-on behind the forming spear) no trail until it falls
        tr *= smooth((age - DIVE_FORM) / 4.0);
        if (c.body()) brushStroke(p, hw, 452, SPEAR_BODY, 0.55 * tr, false);
        if (!c.glow()) return;
        brushStroke(p, glow, 450, SPEAR_AQUA, 0.6 * tr, true);
        brushStroke(p, core, 451, WHITE, 0.85 * tr, true);
        // the cold light in its heart, brightest toward the point, seen through it
        Vec3[] q = new Vec3[m + 1];
        double[] qh = new double[m + 1], qa = new double[m + 1];
        for (int i = 0; i <= m; i++) {
            q[i] = body[i];
            qh[i] = 0.55 * r[i] + 0.05;
            qa[i] = 0.35 * bodyA * (0.3 + 0.7 * f[i]);
        }
        lightLine(c, q, qh, SPEAR_AQUA, qa);
        // the glare at its point
        GateDraw.halo(c, nose, 0.7 * W, 0.7 * form, WHITE);
    }

    /**
     * The spear's formation (owner, after r115: "cái al huma nên có formation"): a sigil of frost drawn on the sky behind where the spear
     * will be, square to its fall - an outer ring sweeping round, a ring turning the other way inside it, a six-pointed star and the
     * spokes of a snowflake, a fringe of ticks - the spear crystallising out of it; as the spear goes the sigil flares and bursts outward.
     */
    private static void diveSigil(GateDraw.Ctx c, IceDomainCinematic.Dive d, double age) {
        if (age > DIVE_FORM + 10) return;
        Vec3 fwd = d.target().subtract(d.from()).normalize();
        Vec3 x = fwd.cross(new Vec3(0, 1, 0));
        final Vec3 a1 = x.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : x.normalize();
        final Vec3 a2 = fwd.cross(a1).normalize();
        final Vec3 o = divePoint(d, 0.0).subtract(fwd.scale(5.4 * SPEAR_W + 3.0));
        double draw = easeOut(clamp01(age / 10.0)), go = clamp01((age - DIVE_FORM) / 10.0);
        double life = 1.0 - smooth(go), R = 4.6 * SPEAR_W * (1.0 + 0.5 * easeOut(go)), rot = 0.035 * age;
        java.util.function.BiFunction<Double, Double, Vec3> at = (rr, th) -> o.add(a1.scale(Math.cos(th) * rr)).add(a2.scale(Math.sin(th) * rr));
        // (r122: the "cube" at its heart was the moon, overhead at midnight, right behind a spear falling from straight above) a disc of
        // deep night inside the inner ring: it hides the sky behind and gives the sigil a dark heart for its light to stand on
        if (c.body()) {
            double da = 0.92 * draw * life, dr = 0.44 * R;
            for (int k = 0; k < 24; k++) {
                double t0 = k * TAU / 24, t1 = (k + 1) * TAU / 24;
                GateDraw.quad(c, o, at.apply(dr, t0), at.apply(dr, t1), o, 0x070C1C, da);
            }
        }
        if (!c.glow()) return;
        // (r121 review: thin even strokes on the wider sigil) every stroke scaled with it, and heavier
        double sc = 1.4 * R / (2.6 * SPEAR_W);
        int n = 72;
        for (int i = 0; i < n * draw; i++) {   // the outer ring sweeping round, a fine white ring just inside it
            double t0 = rot + i * TAU / n, t1 = rot + (i + 1) * TAU / n;
            // (r118 review: strokes all one hairline) a heavy outer band that swells and thins round the ring, a hairline just outside it
            double wv = 0.55 + 0.35 * Math.sin(3.0 * t0 + 1.0) * Math.sin(5.0 * t0);
            ribbon(c, at.apply(R, t0), at.apply(R, t1), wv * sc, SPEAR_AQUA, 0.9 * life, 0.9 * life);
            ribbon(c, at.apply(1.1 * R, t0), at.apply(1.1 * R, t1), 0.08 * sc, WHITE, 0.6 * life, 0.6 * life);
            ribbon(c, at.apply(0.9 * R, t0), at.apply(0.9 * R, t1), 0.18 * sc, WHITE, 0.8 * life, 0.8 * life);
            if (i % 3 == 0) ribbon(c, at.apply(0.9 * R, t0), at.apply(i % 9 == 0 ? 1.04 * R : 0.97 * R, t0), (i % 9 == 0 ? 0.22 : 0.12) * sc, WHITE, 0.75 * life, 0.75 * life);
        }
        double inner = smooth((age - 3.0) / 6.0) * life;
        for (int i = 0; i < 48 * inner + 1 && inner > 0.01; i++) {   // the inner ring turning the other way
            double t0 = -1.6 * rot + i * TAU / 48, t1 = -1.6 * rot + (i + 1) * TAU / 48;
            ribbon(c, at.apply(0.42 * R, t0), at.apply(0.42 * R, t1), 0.4 * sc, LILY_SKY, 0.85 * inner, 0.85 * inner);
        }
        double star = smooth((age - 5.0) / 6.0) * life;
        if (star > 0.01) {
            for (int k = 0; k < 6; k++) {
                double th = rot + k * TAU / 6;
                // the six-pointed star: two triangles across the white ring
                ribbon(c, at.apply(0.9 * R, th), at.apply(0.9 * R, th + 2.0 * TAU / 6), 0.32 * sc, WHITE, 0.65 * star, 0.65 * star);
                // a snowflake's spoke out from the inner ring, with its two barbs
                Vec3 s0 = at.apply(0.42 * R, th + TAU / 12), s1 = at.apply(0.88 * R, th + TAU / 12), sm = at.apply(0.68 * R, th + TAU / 12);
                ribbon(c, s0, s1, 0.42 * sc, SPEAR_AQUA, 0.9 * star, 0.9 * star);
                ribbon(c, sm, at.apply(0.78 * R, th + TAU / 12 + 0.12), 0.14 * sc, WHITE, 0.7 * star, 0.7 * star);
                ribbon(c, sm, at.apply(0.78 * R, th + TAU / 12 - 0.12), 0.14 * sc, WHITE, 0.7 * star, 0.7 * star);
            }
        }
        GateDraw.halo(c, o, 0.5 * R, 0.35 * draw * life, SPEAR_AQUA);
        // a mass of cold light behind the lines, and a seed of crystal blazing at the heart (it also covers the moon when it sits behind)
        if (FX != null) FX.sprite(o, 1.3 * R, IceFx.GLOW, 297, SPEAR_AQUA, 0.3 * draw * life);
        GateDraw.halo(c, o, 0.16 * R, 0.95 * draw * life, WHITE);
        GateDraw.sprite(c, o, 0.5 * R * (0.9 + 0.1 * Math.sin(age * 0.7)), 0.9 * draw * life, WHITE, GateAtlas.STAR, age * 0.03);
        // (r121 review: it simply vanished) as the spear goes it bursts: motes thrown out from the rings, spinning off and dying
        if (go > 0.0) {
            for (int i = 0; i < 60; i++) {
                // (r122 review: the motes too small to register) big and bright, flung well out with the launch
                double th = rot + (i + 0.6 * hash01(i, 3791)) * TAU / 60, rr = R * (0.4 + 0.6 * hash01(i, 3792)) * (1.0 + 3.0 * easeOut(go));
                double ma = Math.min(1.0, 1.6 * (1.0 - go));
                mote(c, at.apply(rr, th), (2.2 + 3.5 * hash01(i, 3793)) * sc, ma, i % 3 == 0 ? SPEAR_AQUA : WHITE, i, age);
            }
        }
        if (go > 0.0 && go < 0.6) GateDraw.halo(c, o, 1.2 * R, 0.8 * (1.0 - go / 0.6), WHITE);   // the flare as the spear goes
    }

    /** The spear's colour {@code f} of the way from its tail (0) to its point (1). */
    private static int spearColour(double f) {
        if (f < 0.45) return mix(0x1A2C6E, 0x2F78C8, f / 0.45);
        if (f < 0.85) return mix(0x2F78C8, 0x5CCDF2, (f - 0.45) / 0.4);
        return mix(0x5CCDF2, 0xE8FAFF, (f - 0.85) / 0.15);
    }

    /**
     * The pressure the head drives before it as it nears the ground (owner, 2026-12-06: "hiệu ứng lao xuống cũng yếu"): a bell of white
     * vapour opening back from the snout, tighter and brighter the faster it falls, rings of it shed back along the body, and the air
     * ahead of it rippling.
     */
    private static void shockCone(GateDraw.Ctx c, IceDomainCinematic.Dive d, double age, double s) {
        if (!c.glow() || age < DIVE_FORM) return;
        // (after r117: in the last ticks the bell filled the frame, a flat pale cone) it thins away before the spear lands
        double on = smooth((s - 0.3) / 0.35) * (1.0 - smooth((s - 0.72) / 0.2));
        if (on <= 0.01) return;
        double k = 6.5;
        Vec3 fwd = d.target().subtract(d.from()).normalize();
        Vec3 a1 = fwd.cross(new Vec3(0, 1, 0));
        a1 = a1.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : a1.normalize();
        Vec3 a2 = fwd.cross(a1).normalize();
        Vec3 tip = divePoint(d, Math.min(1.0, s)).add(fwd.scale(4.5 * k));
        on *= smooth((Math.sqrt(c.eye.distanceToSqr(tip)) - 10.0) / 14.0);
        double[] back = {0, 8, 22, 44}, rad = {2, 12 + 4 * s, 22 + 6 * s, 30 + 8 * s}, al = {0.0, 0.6, 0.32, 0.0};
        int n = 28;
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i < n; i++) {
                double t0 = i * TAU / n + age * 0.2, t1 = (i + 1) * TAU / n + age * 0.2;
                Vec3 o0 = a1.scale(Math.cos(t0)).add(a2.scale(Math.sin(t0))), o1 = a1.scale(Math.cos(t1)).add(a2.scale(Math.sin(t1)));
                Vec3 c0 = tip.subtract(fwd.scale(back[j])), c1 = tip.subtract(fwd.scale(back[j + 1]));
                double streak = 0.75 + 0.25 * Math.sin(i * 2.7 + age * 1.3);
                GateDraw.gradient(c, c0.add(o0.scale(rad[j])), c0.add(o1.scale(rad[j])), c1.add(o1.scale(rad[j + 1])), c1.add(o0.scale(rad[j + 1])), WHITE,
                        al[j] * on * streak, al[j] * on * streak, al[j + 1] * on * streak, al[j + 1] * on * streak);
            }
        }
        // rings shed back along it, and a shimmer ahead of the snout
        for (int m = 0; m < 3; m++) {
            double ph = (age * 0.22 + m / 3.0) % 1.0, rr = 10.0 + 30.0 * ph;
            Vec3 cc = tip.subtract(fwd.scale(6.0 + 60.0 * ph));
            for (int i = 0; i < 32; i++) {
                double t0 = i * TAU / 32, t1 = (i + 1) * TAU / 32;
                ribbon(c, cc.add(a1.scale(Math.cos(t0) * rr)).add(a2.scale(Math.sin(t0) * rr)), cc.add(a1.scale(Math.cos(t1) * rr)).add(a2.scale(Math.sin(t1) * rr)),
                        0.5 + 1.2 * ph, i % 4 == 0 ? LILY_SKY : WHITE, 0.55 * on * (1.0 - ph), 0.55 * on * (1.0 - ph));
            }
        }
        GateDraw.halo(c, tip, 10.0 + 6.0 * s, 0.35 * on, ICE_BRIGHT);
    }

    /** The strike, {@code a} ticks after it: a flash, a ring of frost racing out over the ground, spikes of ice erupting round it, shards
     *  and glitter flung up, mist settling. The spikes crumble into glitter at the end instead of fading. */
    private static void impact(GateDraw.Ctx c, IceDomainCinematic.Dive d, double a, Ground g) {
        Vec3 p = d.target();
        double gy = groundY(g, p.x, p.z, p.y);
        Vec3 at = new Vec3(p.x, gy, p.z);
        double life = 1.0 - smooth((a - (DIVE_END - DIVE_HIT - 14)) / 14.0);
        if (c.glow()) {
            if (a < 8) {
                if (FX != null) FX.sprite(at.add(0, 2, 0), 42.0 * (1.0 - a / 10.0), IceFx.GLOW, 250, WHITE, 0.95 * (1 - a / 8.0));
                GateDraw.halo(c, at.add(0, 1.5, 0), 14.0, 1.0 - a / 8.0, WHITE);
            }
            // (owner, 2026-12-06: the dive felt weak) a lance of light thrown back up the dive's line, and a dome of shock bursting out
            if (a < 12) {
                Vec3 line = d.target().subtract(d.from()).normalize();
                double u = a / 12.0;
                sweepStrip(c.eye, at, at.subtract(line.scale(160.0 * easeOut(a / 3.0))), 1.0 + 7.0 * (1.0 - u), 0, 1, 92, WHITE, 0.9 * (1.0 - u) * (1.0 - u));
                double R = 6.0 + 46.0 * easeOut(a / 9.0), da = 0.4 * (1.0 - u);
                for (int j = 0; j < 3; j++) {
                    double l0 = j * Math.PI / 7, l1 = (j + 1) * Math.PI / 7;
                    for (int i = 0; i < 28; i++) {
                        double t0 = i * TAU / 28, t1 = (i + 1) * TAU / 28;
                        GateDraw.gradient(c, at.add(Math.cos(t0) * Math.cos(l0) * R, Math.sin(l0) * R, Math.sin(t0) * Math.cos(l0) * R),
                                at.add(Math.cos(t1) * Math.cos(l0) * R, Math.sin(l0) * R, Math.sin(t1) * Math.cos(l0) * R),
                                at.add(Math.cos(t1) * Math.cos(l1) * R, Math.sin(l1) * R, Math.sin(t1) * Math.cos(l1) * R),
                                at.add(Math.cos(t0) * Math.cos(l1) * R, Math.sin(l1) * R, Math.sin(t0) * Math.cos(l1) * R),
                                j == 0 ? WHITE : LILY_SKY, da * (1.0 - j / 3.0), da * (1.0 - j / 3.0), da * (1.0 - (j + 1) / 3.0), da * (1.0 - (j + 1) / 3.0));
                    }
                }
                // and a thin white line racing out over the ground ahead of everything
                double ring = 8.0 + 80.0 * easeOut(a / 12.0);
                for (int i = 0; i < 48; i++) {
                    double t0 = i * TAU / 48, t1 = (i + 1) * TAU / 48;
                    ribbon(c, at.add(Math.cos(t0) * ring, 0.3, Math.sin(t0) * ring), at.add(Math.cos(t1) * ring, 0.3, Math.sin(t1) * ring), 0.9, WHITE, 0.8 * (1.0 - u), 0.8 * (1.0 - u));
                }
            }
            // The frost front over the ground.
            double rr = 1.5 + DIVE_RADIUS * 1.3 * easeOut(a / 12.0);
            double fa = clamp01(1.0 - a / 18.0);
            int segs = 48;
            for (int i = 0; i < segs && fa > 0; i++) {
                double a0 = i * TAU / segs, a1 = (i + 1) * TAU / segs;
                Vec3 o0 = at.add(Math.cos(a0) * rr, 0.15, Math.sin(a0) * rr), o1 = at.add(Math.cos(a1) * rr, 0.15, Math.sin(a1) * rr);
                Vec3 i0 = at.add(Math.cos(a0) * rr * 0.7, 0.15, Math.sin(a0) * rr * 0.7), i1 = at.add(Math.cos(a1) * rr * 0.7, 0.15, Math.sin(a1) * rr * 0.7);
                GateDraw.gradient(c, i0, i1, o1, o0, LILY_SKY, 0.0, 0.0, 0.9 * fa, 0.9 * fa);
                GateDraw.gradient(c, o0, o1, o1.add(0, 2.5 * fa, 0), o0.add(0, 2.5 * fa, 0), WHITE, 0.6 * fa, 0.6 * fa, 0, 0);
            }
            // Cracks of light radiating through the ice, jagged, running out well past the strike.
            for (int i = 0; i < 16; i++) {
                double ang = hash01(i, 331) * TAU, len = DIVE_RADIUS * (1.2 + 1.8 * hash01(i, 332)) * easeOut(a / 6.0);
                Vec3 q0 = at.add(0, 0.1, 0);
                for (int j = 1; j <= 5; j++) {
                    double u = j / 5.0, aj = ang + (j < 5 ? (hash01(i * 7 + j, 333) - 0.5) * 0.5 : 0), rj = len * u;
                    Vec3 q = at.add(Math.cos(aj) * rj, 0, Math.sin(aj) * rj);
                    q = new Vec3(q.x, groundY(g, q.x, q.z, gy) + 0.1, q.z);
                    ribbon(c, q0, q, 0.45 * (1.0 - 0.6 * u), WHITE, 0.95 * life * (1.0 - 0.5 * (u - 0.2)), 0.95 * life * (1.0 - 0.5 * u));
                    q0 = q;
                }
            }
            // Vapour bursting up from the blow and rolling out over the ground, steam still venting from the crater after.
            if (c.body()) {
                for (int i = 0; i < 40; i++) {
                    double ang = hash01(i, 381) * TAU, sp = 0.3 + 0.5 * hash01(i, 382);
                    double vr = Math.min(DIVE_RADIUS * 2.6, 2.0 + sp * a * 1.4), up = (1.0 + 4.0 * hash01(i, 383)) * easeOut(a / 10.0);
                    Vec3 q = at.add(Math.cos(ang) * vr, up + 1.0, Math.sin(ang) * vr);
                    double near = smooth((Math.sqrt(q.distanceToSqr(c.eye)) - 4.0) / 10.0);
                    GateDraw.sprite(c, q, 6.0 + a * 0.35 + 4.0 * hash01(i, 384), 0.3 * life * near * (1.0 - smooth((a - 30.0) / 20.0)), FOG_WALL, GateAtlas.SMOKE, ang + a * 0.015);
                }
                for (int i = 0; i < 14; i++) {
                    double ph = (a * 0.035 + hash01(i, 391)) % 1.0, ang = hash01(i, 392) * TAU, vr = DIVE_RADIUS * 0.5 * hash01(i, 393);
                    Vec3 q = at.add(Math.cos(ang) * vr, 0.5 + ph * 16.0, Math.sin(ang) * vr);
                    double near = smooth((Math.sqrt(q.distanceToSqr(c.eye)) - 4.0) / 10.0);
                    GateDraw.sprite(c, q, 3.0 + ph * 9.0, 0.26 * Math.sin(Math.PI * ph) * life * near * smooth(a / 6.0), ICE_MIST, GateAtlas.SMOKE, ang + a * 0.02);
                }
            }
            // Mist settling.
            for (int i = 0; i < 12; i++) {
                double ang = hash01(i, 341) * TAU, r = DIVE_RADIUS * (0.3 + 0.7 * hash01(i, 342)) * easeOut(a / 14.0);
                GateDraw.sprite(c, at.add(Math.cos(ang) * r, 1.5 + 1.5 * hash01(i, 343), Math.sin(ang) * r), 5.0 + 3.0 * hash01(i, 344), 0.22 * life, i % 3 == 0 ? LILY_VIOLET : ICE_MIST, GateAtlas.CLOUD, ang + a * 0.02);
            }
            // Glitter flung up and drifting down.
            for (int i = 0; i < 140; i++) {
                double ang = hash01(i, 351) * TAU, sp = 0.15 + 0.45 * hash01(i, 352), upv = 0.4 + 0.8 * hash01(i, 353);
                Vec3 q = at.add(Math.cos(ang) * sp * a, upv * a - 0.012 * a * a, Math.sin(ang) * sp * a);
                if (q.y < gy) continue;
                double tw = Math.abs(Math.sin(a * 0.4 + i));
                GateDraw.sprite(c, q, 0.25 + 0.25 * hash01(i, 354), tw * life, i % 4 == 0 ? LILY_VIOLET : WHITE, GateAtlas.STAR, i);
            }
        }
        // Spikes of ice erupting in a ring round the strike, crumbling at the end.
        double crumble = clamp01((a - (DIVE_END - DIVE_HIT - 16)) / 14.0);
        for (int i = 0; i < 26; i++) {
            double ang = hash01(i, 361) * TAU, r = 2.0 + (DIVE_RADIUS - 2.0) * Math.sqrt(hash01(i, 362));
            double rise = easeOut((a - r * 0.35) / 4.0);
            if (rise <= 0) continue;
            double x = at.x + Math.cos(ang) * r, z = at.z + Math.sin(ang) * r;
            Vec3 base = new Vec3(x, groundY(g, x, z, gy) - 0.3, z);
            Vec3 dir = new Vec3(Math.cos(ang) * 0.45, 1, Math.sin(ang) * 0.45).normalize();
            double len = (2.0 + 5.0 * hash01(i, 363)) * rise * (1.0 - crumble);
            crystalLimb(base, base.add(dir.scale(len)), (0.4 + 0.5 * hash01(i, 364)) * (1.0 - crumble * 0.5), 0, 5, 260 + i, 1.0, ICE_EDGE, LILY_SKY);
            if (crumble > 0) crumbleBurst(c, base.add(dir.scale(len * 0.5)), crumble * 9.0, i + 500);
        }
        // Shards thrown out by the blow.
        for (int i = 0; i < 36 && a < 30; i++) {
            double ang = hash01(i, 371) * TAU, sp = 0.35 + 0.5 * hash01(i, 372), upv = 0.5 + 0.9 * hash01(i, 373);
            Vec3 q = at.add(Math.cos(ang) * sp * a, upv * a - 0.03 * a * a + 0.5, Math.sin(ang) * sp * a);
            if (q.y < gy - 0.5) continue;
            Vec3 dir = new Vec3(Math.cos(ang + a * 0.2), Math.sin(a * 0.3 + i), Math.sin(ang + a * 0.2)).normalize();
            spike(c, q, dir, (0.5 + 0.9 * hash01(i, 374)) * (1 - a / 30.0), 0.14, 0.95);
        }
    }

    // ---------------------------------------------------------------- 9. frozen entities: crystal shells, shatter bursts

    static void emitShell(GateDraw.Ctx c, ShellBox box, double age) {
        if (box.feet().distanceToSqr(c.eye) > 110 * 110) return;
        double grow = easeOut(box.age() / 7.0);
        double w = Math.max(0.35, box.width()), h = Math.max(0.5, box.height());
        int seed = (int) (box.feet().x * 13 + box.feet().z * 7);
        // (owner, 2026-12-06: a frozen creature was hard to see - its pale hull washed it out over the pale ice) the creature must read at a
        // glance: clear ice round it so its body shows sharp inside, every edge of the hull a bright line, crystals kept low round its feet,
        // and a dark band with a white ring on the ground under it so it stands off the floor.
        // Crystals grown up round its feet and legs, leaning out.
        int n = 9;
        for (int j = 0; j < n; j++) {
            double a = j * TAU / n + hash01(seed, j) * 0.5;
            double off = w * (0.35 + 0.25 * hash01(seed, j + 20));
            double ht = h * (0.3 + 0.35 * hash01(seed, j + 40)) * grow;
            double r = w * (0.28 + 0.16 * hash01(seed, j + 60));
            double lean = 0.1 + 0.18 * hash01(seed, j + 80);
            Vec3 b = box.feet().add(Math.cos(a) * off, -0.15, Math.sin(a) * off);
            spire(c, b, r, ht, 6, Math.cos(a) * lean, Math.sin(a) * lean, 0.62, a);
        }
        // A block of ice round the whole creature (owner, 2026-12-06: "to nhỏ theo mob ... bao phủ cả mob"): an eight-sided faceted block
        // sized to its box, every face standing outside the box's corners with a margin, from the ground to above its head, a low faceted
        // roof over it; tinted so the body reads as held inside.
        double margin = 0.12 + 0.1 * Math.max(w, h * 0.5);
        double hr = (w * 0.7072 + margin) / Math.cos(Math.PI / 8), top = (h + margin) * grow + 0.1;
        Vec3 f = box.feet().add(0, -0.1, 0);
        Vec3 crest = f.add(w * 0.06, top + hr * 0.35, -w * 0.04);
        int fs = 8;
        Vec3[][] hull = new Vec3[4][fs];   // rings: foot, waist, shoulder, roof edge
        for (int k = 0; k < fs; k++) {
            double a = k * TAU / fs + 0.2;
            double q = hr * (1.0 + 0.12 * hash01(seed, 140 + k));
            double cx = Math.cos(a), cz = Math.sin(a);
            hull[0][k] = f.add(cx * q * 0.97, 0.05, cz * q * 0.97);
            hull[1][k] = f.add(cx * q * 1.05, top * (0.42 + 0.06 * hash01(seed, 150 + k)), cz * q * 1.05);
            hull[2][k] = f.add(cx * q, top, cz * q);
            hull[3][k] = f.add(cx * q * 0.62, top + hr * 0.22, cz * q * 0.62);
        }
        for (int k = 0; k < fs && c.body(); k++) {
            int k1 = (k + 1) % fs;
            double lit = 0.5 + 0.5 * Math.cos((k + 0.5) * TAU / fs + 0.2 - 0.8);
            int hi = lit > 0.55 ? WHITE : ICE_BRIGHT, lo = lit > 0.55 ? ICE_CYAN : ICE_EDGE;
            double mid = 0.12 + 0.1 * lit;
            GateDraw.shaded(c, new Vec3[]{hull[0][k], hull[0][k1], hull[1][k1], hull[1][k]}, new int[]{lo, lo, hi, hi}, new double[]{0.26, 0.26, mid, mid}, null, 0, 1, 0, 1);
            GateDraw.shaded(c, new Vec3[]{hull[1][k], hull[1][k1], hull[2][k1], hull[2][k]}, new int[]{hi, hi, hi, hi}, new double[]{mid, mid, mid + 0.04, mid + 0.04}, null, 0, 1, 0, 1);
            GateDraw.shaded(c, new Vec3[]{hull[2][k], hull[2][k1], hull[3][k1], hull[3][k]}, new int[]{hi, hi, WHITE, WHITE}, new double[]{mid + 0.04, mid + 0.04, 0.26, 0.26}, null, 0, 1, 0, 1);
            GateDraw.shaded(c, new Vec3[]{hull[3][k], hull[3][k1], crest, crest}, new int[]{WHITE, WHITE, WHITE, WHITE}, new double[]{0.26, 0.26, 0.3, 0.3}, null, 0, 1, 0, 1);
        }
        // the dark band on the ground round it (body layer: it takes light away, so the white ring over it stands out)
        if (c.body()) {
            for (int k = 0; k < 20; k++) {
                double a0 = k * TAU / 20, a1 = (k + 1) * TAU / 20, ri = hr * 0.95, ro = hr * 0.95 + 0.45;
                GateDraw.shaded(c, new Vec3[]{f.add(Math.cos(a0) * ri, 0.14, Math.sin(a0) * ri), f.add(Math.cos(a1) * ri, 0.14, Math.sin(a1) * ri),
                                f.add(Math.cos(a1) * ro, 0.14, Math.sin(a1) * ro), f.add(Math.cos(a0) * ro, 0.14, Math.sin(a0) * ro)},
                        new int[]{ICE_DEEP, ICE_DEEP, ICE_DEEP, ICE_DEEP}, new double[]{0.75 * grow, 0.75 * grow, 0.0, 0.0}, null, 0, 1, 0, 1);
            }
        }
        if (c.glow()) {
            GateDraw.halo(c, f.add(0, h * 0.5, 0), h * 0.9, 0.12 * grow, ICE_CYAN);
            // every edge of the hull a bright line: it reads as a block of ice with the creature held in it
            double line = 0.02 + 0.015 * Math.max(w, h * 0.5);
            for (int k = 0; k < fs; k++) {
                GateDraw.streamer(c, hull[0][k], hull[1][k], line, WHITE, 0.7 * grow, 0);
                GateDraw.streamer(c, hull[1][k], hull[2][k], line, WHITE, 0.7 * grow, 0);
                GateDraw.streamer(c, hull[2][k], hull[3][k], line, WHITE, 0.7 * grow, 0);
                GateDraw.streamer(c, hull[2][k], hull[2][(k + 1) % fs], line, WHITE, 0.5 * grow, 0);
                GateDraw.streamer(c, hull[3][k], crest, line, WHITE, 0.6 * grow, 0);
            }
            // a white ring on the dark band, breathing
            double br = 0.75 + 0.25 * Math.sin(age * 0.15 + seed);
            for (int k = 0; k < 20; k++) {
                double a0 = k * TAU / 20, a1 = (k + 1) * TAU / 20, rr = hr * 0.95 + 0.12;
                GateDraw.streamer(c, f.add(Math.cos(a0) * rr, 0.16, Math.sin(a0) * rr), f.add(Math.cos(a1) * rr, 0.16, Math.sin(a1) * rr), 0.05, WHITE, 0.8 * br * grow, 0);
            }
            // Cracks spread as the freeze runs out.
            double cr = smooth((box.thawProgress() - 0.6) / 0.35);
            for (int k = 0; k < 5 && cr > 0; k++) {
                double a = hash01(seed, 90 + k) * TAU, y0 = h * hash01(seed, 95 + k);
                Vec3 p0 = f.add(Math.cos(a) * hr, y0, Math.sin(a) * hr), p1 = f.add(Math.cos(a + 0.5) * hr, y0 + h * 0.3 * cr, Math.sin(a + 0.5) * hr);
                GateDraw.streamer(c, p0, p1, 0.05, WHITE, 0.9 * cr, 0.5);
            }
            double tw = Math.abs(Math.sin(age * 0.2 + seed));
            GateDraw.sprite(c, f.add(0, top * 0.8, 0), 0.3, tw * grow, WHITE, GateAtlas.STAR, seed);
        }
    }

    static void emitShatter(GateDraw.Ctx c, ShatterState sh) {
        double t = sh.age();
        if (t < 0 || t > 32) return;
        double life = 1.0 - smooth(t / 32.0);
        int seed = (int) (sh.pos().x * 11 + sh.pos().z * 5);
        if (c.glow() && t < 7) {
            GateDraw.halo(c, sh.pos(), 1.5 + t * 0.6, (1 - t / 7.0), WHITE);
            GateDraw.halo(c, sh.pos(), 4.0 + t * 0.8, 0.6 * (1 - t / 7.0), ICE_CYAN);
        }
        for (int i = 0; i < 28; i++) {
            double a = hash01(seed, i) * TAU, up = 0.2 + 0.9 * hash01(seed, i + 30), sp = 0.18 + 0.25 * hash01(seed, i + 60);
            Vec3 v = new Vec3(Math.cos(a) * sp, up * sp * 1.4, Math.sin(a) * sp);
            Vec3 p = sh.pos().add(v.scale(t)).add(0, -0.018 * t * t, 0);
            Vec3 dir = new Vec3(Math.cos(a + t * 0.3), Math.sin(t * 0.25 + i), Math.sin(a + t * 0.3)).normalize();
            spike(c, p, dir, (0.25 + 0.5 * hash01(seed, i + 90)) * life, 0.08 + 0.08 * hash01(seed, i + 120), 0.95 * life);
        }
        if (c.glow()) {
            for (int i = 0; i < 44; i++) {
                double a = hash01(seed, i + 200) * TAU, sp = 0.1 + 0.3 * hash01(seed, i + 240);
                Vec3 p = sh.pos().add(Math.cos(a) * sp * t, (0.2 + 0.5 * hash01(seed, i + 280)) * t * 0.5 - 0.01 * t * t, Math.sin(a) * sp * t);
                GateDraw.sprite(c, p, 0.14 + 0.16 * hash01(seed, i + 320), life * (0.5 + 0.5 * Math.abs(Math.sin(t * 0.7 + i))), WHITE, GateAtlas.STAR, i);
            }
        }
    }
}
