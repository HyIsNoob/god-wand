package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static net.godwand.skill.IceDomainSequence.*;

/**
 * Pure geometry emitter for Ice Domain: 6-fold crystal snowflake, rising ice column and spiky crown,
 * frozen-entity crystal shells and shatter bursts, frost wave front, far crystal clusters & ice flowers,
 * and near-camera crystal glaze / icicles / glittering snowfall.
 *
 * Colour rule: pale cyan to white light on the cold night, pure white core where light is strongest, no saturated blue fill.
 */
final class IceDomainDraw {
    private IceDomainDraw() {}

    interface Ground { double y(double x, double z); }
    record ShellBox(Vec3 feet, double width, double height, double thawProgress) {}
    record ShatterState(Vec3 pos, double age) {}

    /** Near-camera drawing range in blocks for crystal glaze, icicles, and snowfall sparkles. */
    static final double NEAR_GLAZE_RANGE = 40.0;

    // Palette: pale cyan to pure white, subtle cool edge tint (no saturated blue).
    static final int WHITE = 0xFFFFFF;
    static final int ICE_BRIGHT = 0xDCFAFF;
    static final int ICE_CYAN = 0x9AE8FF;
    static final int ICE_EDGE = 0x5EAED6;
    static final int ICE_MIST = 0xB8F0FF;

    private static final double TAU = Math.PI * 2.0;

    private static double clamp01(double x) { return Math.max(0.0, Math.min(1.0, x)); }
    private static double smooth(double x) { x = clamp01(x); return x * x * (3.0 - 2.0 * x); }
    private static double hash01(int a, int b) {
        double h = Math.sin(a * 127.1 + b * 311.7) * 43758.5453123;
        return h - Math.floor(h);
    }

    private static void syncQuads(GateDraw.Ctx ctx) {
        if (ctx.rec != null) {
            ctx.rec.quads[ctx.rec.cur] = ctx.quads;
        }
    }

    /** Emits the complete Ice Domain scene for one active/fading cast into {@code ctx}. */
    static void emitScene(GateDraw.Ctx ctx, IceDomainCinematic.CastState state, double age, double endAge,
                          List<ShellBox> shells, List<ShatterState> shatters, Ground ground) {
        if (state == null || age < 0.0) return;
        double fade = endAge < 0.0 ? 1.0 : 1.0 - smooth(endAge / NIGHT_FADE_OUT);
        if (fade <= 0.005) return;

        ctx.fade = fade;
        ctx.nearMin = 0.8;
        ctx.nearMax = 3.5;

        // 1. Opening frost ring + giant 6-fold crystal snowflake at cast site
        emitSnowflake(ctx, state.castSite(), age, fade);

        // 2. Climax ice column + spiky crystal crown + persistent central sentinel spike
        emitColumnAndCrown(ctx, state.castSite(), age, fade);

        // 3. Expanding frost wave front during Shot 2
        if (age >= WAVE_START - 4 && age <= WAVE_END + 12) {
            emitWaveFront(ctx, state.castSite(), state.radiusBlocks(), age, ground);
        }

        // 4. Frozen entity shells & shatter bursts
        if (shells != null) {
            for (ShellBox box : shells) {
                emitShell(ctx, box, age);
            }
        }
        if (shatters != null) {
            for (ShatterState sh : shatters) {
                emitShatter(ctx, sh);
            }
        }

        // 5. Far crystal spikes & glowing ice flowers across the domain
        if (age >= WAVE_START + 8) {
            emitFarClusters(ctx, state, age, fade, ground);
        }

        // 6. Near-camera crystal glaze, hanging icicles, and glittering snowfall (<= 40 blocks)
        if (age >= WAVE_START) {
            emitNearGlaze(ctx, state, age, fade, ground);
        }

        syncQuads(ctx);
    }

    // ---- 1. Giant 6-fold crystal snowflake (Shot 0 frost ring + MUST-Shot 2) ----

    static void emitSnowflake(GateDraw.Ctx ctx, Vec3 site, double age, double domainFade) {
        if (age < 0.0) return;
        double y0 = site.y + 0.09;

        // Opening frost ring under the wand (Shot 0: 0..45)
        double ringU = clamp01(age / 42.0);
        if (ringU > 0.01 && age < 95.0) {
            double ringR = 0.8 + 11.0 * smooth(ringU);
            double ringAlpha = (1.0 - smooth((age - 55.0) / 38.0)) * domainFade;
            if (ringAlpha > 0.02 && ctx.glow()) {
                int segs = 24;
                for (int i = 0; i < segs; i++) {
                    double a0 = i * TAU / segs, a1 = (i + 1) * TAU / segs;
                    double rIn = Math.max(0.2, ringR - 1.3), rOut = ringR + 0.6;
                    Vec3 p0 = new Vec3(site.x + Math.cos(a0) * rIn, y0, site.z + Math.sin(a0) * rIn);
                    Vec3 p1 = new Vec3(site.x + Math.cos(a1) * rIn, y0, site.z + Math.sin(a1) * rIn);
                    Vec3 p2 = new Vec3(site.x + Math.cos(a1) * rOut, y0 + 0.05, site.z + Math.sin(a1) * rOut);
                    Vec3 p3 = new Vec3(site.x + Math.cos(a0) * rOut, y0 + 0.05, site.z + Math.sin(a0) * rOut);
                    GateDraw.gradient(ctx, p0, p1, p2, p3, ICE_BRIGHT, 0.0, 0.0, 0.72 * ringAlpha, 0.72 * ringAlpha);
                }
            }
        }

        // Giant 6-fold crystal snowflake carved in light (blooms across Shot 1: 36..90, lingers softly in domain)
        double grow = smooth((age - 34.0) / 48.0);
        if (grow <= 0.01) return;
        double R = 4.0 + 30.0 * grow;
        double settle = age < 110.0 ? 1.0 : 0.45 + 0.55 * (1.0 - smooth((age - 110.0) / 60.0));
        double alpha = settle * domainFade;
        double spin = 0.06;

        // Body layer: beveled 3D crystal arms, interlocking hexagonal inner plates, and twin chevron branches
        if (ctx.body()) {
            for (int k = 0; k < 6; k++) {
                double a = spin + k * Math.PI / 3.0;
                double ca = Math.cos(a), sa = Math.sin(a);
                double px = -sa, pz = ca;
                double aNext = a + Math.PI / 3.0;
                double c2 = Math.cos(aNext), s2 = Math.sin(aNext);

                // Primary beveled crystal blade (left & right sloped crystal facets rising to a spine)
                emitCrystalBlade(ctx, site.x, y0, site.z, ca, sa, px, pz, 1.4, R, 1.75 * (0.4 + 0.6 * grow), 0.48, 0.78 * alpha);

                // Inner hexagonal crystal web between arm k and arm k+1 (matches MUST-shot2 layered crystal plates)
                double rWebIn = R * 0.20, rWebMid = R * 0.36, rWebOut = R * 0.45;
                Vec3 w0 = new Vec3(site.x + ca * rWebIn, y0 + 0.16, site.z + sa * rWebIn);
                Vec3 w1 = new Vec3(site.x + c2 * rWebIn, y0 + 0.16, site.z + s2 * rWebIn);
                Vec3 w2 = new Vec3(site.x + c2 * rWebMid, y0 + 0.06, site.z + s2 * rWebMid);
                Vec3 w3 = new Vec3(site.x + ca * rWebMid, y0 + 0.06, site.z + sa * rWebMid);
                GateDraw.shaded(ctx, new Vec3[]{w0, w1, w2, w3},
                        new int[]{WHITE, WHITE, ICE_CYAN, ICE_CYAN},
                        new double[]{0.75 * alpha, 0.75 * alpha, 0.42 * alpha, 0.42 * alpha}, null, 0, 1, 0, 1);

                // Outer diamond kite facet seated between arms
                double am = a + Math.PI / 6.0;
                Vec3 kIn = new Vec3(site.x + Math.cos(am) * (R * 0.16), y0 + 0.14, site.z + Math.sin(am) * (R * 0.16));
                Vec3 kL = new Vec3(site.x + ca * (R * 0.34), y0 + 0.08, site.z + sa * (R * 0.34));
                Vec3 kOut = new Vec3(site.x + Math.cos(am) * rWebOut, y0 + 0.12, site.z + Math.sin(am) * rWebOut);
                Vec3 kR = new Vec3(site.x + c2 * (R * 0.34), y0 + 0.08, site.z + s2 * (R * 0.34));
                GateDraw.shaded(ctx, new Vec3[]{kIn, kL, kOut, kR},
                        new int[]{ICE_BRIGHT, ICE_EDGE, ICE_BRIGHT, ICE_EDGE},
                        new double[]{0.62 * alpha, 0.32 * alpha, 0.55 * alpha, 0.32 * alpha}, null, 0, 1, 0, 1);

                // Two tiers of sharp +/-60 deg crystal chevron barbs along each arm
                for (int tier = 0; tier < 2; tier++) {
                    double frac = tier == 0 ? 0.42 : 0.68;
                    double bLen = R * (tier == 0 ? 0.34 : 0.24);
                    double bW = (tier == 0 ? 1.15 : 0.85) * (0.4 + 0.6 * grow);
                    double ox = site.x + ca * (R * frac), oz = site.z + sa * (R * frac);
                    for (int side : new int[]{-1, 1}) {
                        double ba = a + side * Math.PI / 3.0;
                        double bca = Math.cos(ba), bsa = Math.sin(ba);
                        emitCrystalBlade(ctx, ox, y0 + 0.02, oz, bca, bsa, -bsa, bca, 0.0, bLen, bW, 0.32, 0.72 * alpha);
                    }
                }
            }
        }

        // Glow layer: blazing white core, glowing spine veins, radiating cracks, and starlight shards
        if (ctx.glow()) {
            // Blinding white core right at the caster's feet (MUST-shot2)
            double coreScale = (age < 105.0 ? 1.0 : 0.55) * domainFade;
            GateDraw.sprite(ctx, new Vec3(site.x, y0 + 0.45, site.z), 10.5 * grow, 0.88 * coreScale, ICE_BRIGHT, GateAtlas.GLOW, 0);
            GateDraw.sprite(ctx, new Vec3(site.x, y0 + 0.55, site.z), 5.6 * grow, 1.0 * coreScale, WHITE, GateAtlas.GLOW, 0);
            GateDraw.sprite(ctx, new Vec3(site.x, y0 + 0.65, site.z), 14.0 * grow, 0.78 * coreScale, WHITE, GateAtlas.STAR, age * 0.015);
            GateDraw.sprite(ctx, new Vec3(site.x, y0 + 0.65, site.z), 9.0 * grow, 0.72 * coreScale, ICE_CYAN, GateAtlas.STAR, -age * 0.022 + 0.52);

            for (int k = 0; k < 6; k++) {
                double a = spin + k * Math.PI / 3.0;
                double ca = Math.cos(a), sa = Math.sin(a);
                double px = -sa, pz = ca;

                // Bright white-cyan light vein down the spine of every primary arm
                Vec3 s0L = new Vec3(site.x + ca * 0.6 - px * 0.45, y0 + 0.48, site.z + sa * 0.6 - pz * 0.45);
                Vec3 s0R = new Vec3(site.x + ca * 0.6 + px * 0.45, y0 + 0.48, site.z + sa * 0.6 + pz * 0.45);
                Vec3 s1R = new Vec3(site.x + ca * (R * 1.04) + px * 0.08, y0 + 0.18, site.z + sa * (R * 1.04) + pz * 0.08);
                Vec3 s1L = new Vec3(site.x + ca * (R * 1.04) - px * 0.08, y0 + 0.18, site.z + sa * (R * 1.04) - pz * 0.08);
                GateDraw.gradient(ctx, s0L, s0R, s1R, s1L, WHITE, 0.92 * alpha, 0.92 * alpha, 0.35 * alpha, 0.35 * alpha);

                // Radiating ice crack lines extending past the snowflake into dark frozen ground
                double caCrack = Math.cos(a + Math.PI / 6.0), saCrack = Math.sin(a + Math.PI / 6.0);
                double cpx = -saCrack, cpz = caCrack;
                double rCrack = R * 1.28;
                Vec3 c0 = new Vec3(site.x + caCrack * (R * 0.22), y0 + 0.12, site.z + saCrack * (R * 0.22));
                Vec3 c1 = new Vec3(site.x + caCrack * (R * 0.72) + cpx * 1.2, y0 + 0.1, site.z + saCrack * (R * 0.72) + cpz * 1.2);
                Vec3 c2 = new Vec3(site.x + caCrack * rCrack - cpx * 0.8, y0 + 0.08, site.z + saCrack * rCrack - cpz * 0.8);
                emitRibbon(ctx, c0, c1, 0.22, ICE_BRIGHT, 0.68 * alpha, 0.45 * alpha);
                emitRibbon(ctx, c1, c2, 0.14, ICE_CYAN, 0.45 * alpha, 0.0);

                // Tip star glint on each of the 6 snowflake points
                Vec3 tip = new Vec3(site.x + ca * R, y0 + 0.4, site.z + sa * R);
                GateDraw.sprite(ctx, tip, 2.4 * grow, 0.85 * alpha, WHITE, GateAtlas.STAR, k * 0.5);
            }
        }
    }

    /** Emits one beveled 2-facet crystal blade resting flat/raised on the ground plane. */
    private static void emitCrystalBlade(GateDraw.Ctx ctx, double ox, double y, double oz,
                                         double dx, double dz, double px, double pz,
                                         double r0, double r1, double halfW, double ridgeH, double alpha) {
        double rMid = r0 + (r1 - r0) * 0.35;
        Vec3 base = new Vec3(ox + dx * r0, y + ridgeH * 0.4, oz + dz * r0);
        Vec3 spine = new Vec3(ox + dx * rMid, y + ridgeH, oz + dz * rMid);
        Vec3 tip = new Vec3(ox + dx * r1, y + 0.06, oz + dz * r1);
        Vec3 left = new Vec3(ox + dx * rMid - px * halfW, y, oz + dz * rMid - pz * halfW);
        Vec3 right = new Vec3(ox + dx * rMid + px * halfW, y, oz + dz * rMid + pz * halfW);

        // Left bevel facet (brighter)
        GateDraw.shaded(ctx, new Vec3[]{base, spine, tip, left},
                new int[]{WHITE, ICE_BRIGHT, WHITE, ICE_CYAN},
                new double[]{alpha, alpha, alpha * 0.9, alpha * 0.45}, null, 0, 1, 0, 1);
        // Right bevel facet (cooler crystal edge)
        GateDraw.shaded(ctx, new Vec3[]{base, right, tip, spine},
                new int[]{WHITE, ICE_EDGE, WHITE, ICE_BRIGHT},
                new double[]{alpha, alpha * 0.48, alpha * 0.9, alpha}, null, 0, 1, 0, 1);
    }

    private static void emitRibbon(GateDraw.Ctx ctx, Vec3 a, Vec3 b, double hw, int color, double a0, double a1) {
        Vec3 dir = b.subtract(a);
        double len = Math.hypot(dir.x, dir.z);
        if (len < 1e-4) return;
        double px = -dir.z / len * hw, pz = dir.x / len * hw;
        GateDraw.gradient(ctx,
                new Vec3(a.x - px, a.y, a.z - pz), new Vec3(a.x + px, a.y, a.z + pz),
                new Vec3(b.x + px, b.y, b.z + pz), new Vec3(b.x - px, b.y, b.z - pz),
                color, a0, a0, a1, a1);
    }

    // ---- 2. Climax Ice Column + Huge Spiky Crystal Crown (MUST-Shot 5 & MUST-Shot 6) ----

    static void emitColumnAndCrown(GateDraw.Ctx ctx, Vec3 site, double age, double domainFade) {
        if (age < COLUMN_START) return;
        double rise = smooth((age - COLUMN_START) / (double) (CROWN_BURST - COLUMN_START));
        double burstAge = age - CROWN_BURST;
        double burstExpand = burstAge > 0.0 ? 1.0 - Math.exp(-burstAge / 6.5) : 0.0;
        // Crown holds strongly through Shot 4 (188..212) then crystallizes/dissolves into falling glitter in Shot 5 (212..255)
        double crownVis = burstAge <= 0.0 ? 0.0 : clamp01(burstExpand) * (1.0 - smooth((age - 216.0) / 40.0)) * domainFade;

        // Tall faceted central ice spire: rises rapidly to 33 blocks, settles at 29 blocks for MUST-shot6 & domain
        double colHeight = (33.0 * rise) - (age > 210.0 ? 4.0 * smooth((age - 210.0) / 25.0) : 0.0);
        double baseR = age < 215.0 ? 3.2 : 2.3;
        double spireAlpha = (age < 245.0 ? 0.92 : 0.72) * domainFade;

        // Body layer: 8-sided tapered crystal pillar + base cluster shards + crown spikes
        if (ctx.body()) {
            emitFacetedSpire(ctx, site, baseR, 0.25, colHeight, 8, 0.0, 0.0, spireAlpha);
            // 6 dramatic flanking base crystal buttresses around the central spire
            for (int k = 0; k < 6; k++) {
                double a = k * Math.PI / 3.0 + 0.26;
                double h = (7.5 + 4.5 * hash01(k, 11)) * rise;
                Vec3 foot = site.add(Math.cos(a) * (baseR * 0.75), 0, Math.sin(a) * (baseR * 0.75));
                emitFacetedSpire(ctx, foot, 1.15, 0.12, h, 4, Math.cos(a) * 0.24, Math.sin(a) * 0.24, spireAlpha * 0.9);
            }

            // Huge spiky crown exploding from top of column (MUST-shot5-ice-column-crown.webp!)
            if (crownVis > 0.02) {
                Vec3 crownCenter = site.add(0, 23.5 + 2.5 * burstExpand, 0);
                int spikes = 26;
                for (int i = 0; i < spikes; i++) {
                    double ring = (i < 16) ? 0.0 : 1.0;
                    double az = (i * 2.3999632) + 0.12 * ring; // golden angle for lush 3D dome
                    double elev = ring == 0.0 ? (-0.12 + 0.42 * hash01(i, 3)) : (0.35 + 0.48 * hash01(i, 7));
                    double len = (14.0 + 13.0 * hash01(i, 5)) * (0.25 + 0.75 * burstExpand);
                    double w = 1.6 + 1.4 * hash01(i, 9);
                    Vec3 dir = new Vec3(Math.cos(az) * Math.cos(elev), Math.sin(elev), Math.sin(az) * Math.cos(elev)).normalize();
                    emitSpike3D(ctx, crownCenter.add(dir.scale(1.5)), dir, len, w, 0.88 * crownVis);
                }
            }
        }

        // Glow layer: blazing core light shafts up the column, frosted crown mist, and dense star-like glitter
        if (ctx.glow()) {
            Vec3 base = site.add(0, 0.5, 0);
            Vec3 top = site.add(0, colHeight, 0);
            GateDraw.shaft(ctx, base, top, baseR * 1.45, baseR * 0.55, ICE_BRIGHT, 0.72 * spireAlpha, 0.92 * spireAlpha, age * 0.14);
            GateDraw.shaft(ctx, base, top, baseR * 0.65, baseR * 0.22, WHITE, 0.85 * spireAlpha, 0.95 * spireAlpha, -age * 0.18);
            GateDraw.sprite(ctx, site.add(0, colHeight * 0.65, 0), 7.5 * rise, 0.75 * spireAlpha, ICE_CYAN, GateAtlas.GLOW, 0);

            if (crownVis > 0.02) {
                Vec3 crownCenter = site.add(0, 23.5 + 2.5 * burstExpand, 0);
                // Blinding white-cyan heart where the column erupts into the crown
                GateDraw.sprite(ctx, crownCenter, 18.0 * burstExpand, 0.95 * crownVis, WHITE, GateAtlas.GLOW, 0);
                GateDraw.sprite(ctx, crownCenter, 28.0 * burstExpand, 0.72 * crownVis, ICE_CYAN, GateAtlas.GLOW, 0);
                GateDraw.sprite(ctx, crownCenter, 22.0 * burstExpand, 0.85 * crownVis, WHITE, GateAtlas.STAR, age * 0.04);

                // Luminous billowing crystal frost clouds forming the wide spiky canopy (MUST-shot5!)
                for (int i = 0; i < 18; i++) {
                    double az = i * TAU / 18.0 + hash01(i, 19) * 0.3;
                    double rad = (7.0 + 14.0 * hash01(i, 23)) * burstExpand;
                    double dy = (hash01(i, 29) - 0.35) * 9.0 * burstExpand;
                    Vec3 p = crownCenter.add(Math.cos(az) * rad, dy, Math.sin(az) * rad);
                    double sz = (6.5 + 5.0 * hash01(i, 31)) * (0.4 + 0.6 * burstExpand);
                    GateDraw.sprite(ctx, p, sz, 0.52 * crownVis, i % 3 == 0 ? WHITE : ICE_BRIGHT, GateAtlas.CLOUD, az);
                }

                // Star-like glitter bursting out and raining down around the crown
                for (int i = 0; i < 64; i++) {
                    double az = i * 2.3999632;
                    double rad = (4.0 + 25.0 * Math.sqrt(hash01(i, 41))) * burstExpand;
                    double dy = (hash01(i, 43) - 0.45) * 18.0 - Math.max(0.0, burstAge - 10.0) * (0.08 + 0.14 * hash01(i, 47));
                    Vec3 p = crownCenter.add(Math.cos(az) * rad, dy, Math.sin(az) * rad);
                    double twinkle = 0.45 + 0.55 * Math.abs(Math.sin(age * 0.35 + i * 1.7));
                    double sz = (0.7 + 1.5 * hash01(i, 53)) * twinkle;
                    GateDraw.sprite(ctx, p, sz, 0.92 * crownVis * twinkle, i % 2 == 0 ? WHITE : ICE_BRIGHT, GateAtlas.STAR, i * 0.4);
                }
            }
        }
    }

    /** Tapered multi-sided crystal spire rising from {@code base} with optional lean. */
    private static void emitFacetedSpire(GateDraw.Ctx ctx, Vec3 base, double rBot, double rTop, double height,
                                         int sides, double leanX, double leanZ, double alpha) {
        if (height <= 0.1) return;
        Vec3 tip = base.add(leanX * height, height, leanZ * height);
        double midH = height * 0.72;
        Vec3 mid = base.add(leanX * midH, midH, leanZ * midH);
        double rMid = rBot * 0.48 + rTop * 0.52;

        for (int i = 0; i < sides; i++) {
            double a0 = i * TAU / sides, a1 = (i + 1) * TAU / sides;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            int colA = (i % 3 == 0) ? ICE_BRIGHT : (i % 3 == 1 ? ICE_CYAN : ICE_EDGE);
            int colB = (i % 2 == 0) ? WHITE : ICE_BRIGHT;

            Vec3 b0 = base.add(c0 * rBot, 0, s0 * rBot);
            Vec3 b1 = base.add(c1 * rBot, 0, s1 * rBot);
            Vec3 m1 = mid.add(c1 * rMid, 0, s1 * rMid);
            Vec3 m0 = mid.add(c0 * rMid, 0, s0 * rMid);

            // Lower shaft facet
            GateDraw.shaded(ctx, new Vec3[]{b0, b1, m1, m0},
                    new int[]{colA, ICE_EDGE, colB, colB},
                    new double[]{alpha, alpha * 0.85, alpha * 0.92, alpha}, null, 0, 1, 0, 1);

            // Tapered crystal tip pyramid facet (degenerate quad to sharp tip)
            GateDraw.shaded(ctx, new Vec3[]{m0, m1, tip, tip},
                    new int[]{colB, colA, WHITE, WHITE},
                    new double[]{alpha * 0.92, alpha * 0.85, alpha, alpha}, null, 0, 1, 0, 1);
        }
    }

    /** Pointed 3D crystal spike along arbitrary unit direction {@code dir}. */
    private static void emitSpike3D(GateDraw.Ctx ctx, Vec3 base, Vec3 dir, double len, double halfW, double alpha) {
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize().scale(halfW);
        Vec3 v = dir.cross(u).normalize().scale(halfW);
        Vec3 tip = base.add(dir.scale(len));
        Vec3[] ring = {base.add(u), base.add(v), base.subtract(u), base.subtract(v)};
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = ring[i], p1 = ring[(i + 1) & 3];
            int c0 = (i & 1) == 0 ? ICE_BRIGHT : ICE_CYAN;
            int c1 = (i & 1) == 0 ? ICE_CYAN : ICE_EDGE;
            GateDraw.shaded(ctx, new Vec3[]{p0, p1, tip, tip},
                    new int[]{c0, c1, WHITE, WHITE},
                    new double[]{alpha * 0.85, alpha * 0.72, alpha, alpha}, null, 0, 1, 0, 1);
        }
    }

    // ---- 3. Frost Wave Front (Shot 2: 90..170) ----

    private static void emitWaveFront(GateDraw.Ctx ctx, Vec3 site, int radiusBlocks, double age, Ground ground) {
        double r = IceDomainSequence.waveRadius(age, radiusBlocks);
        if (r < 1.5) return;
        double vis = smooth((age - WAVE_START + 2.0) / 8.0) * (1.0 - smooth((age - WAVE_END) / 10.0));
        if (vis <= 0.02) return;

        int segs = 44;
        if (ctx.body()) {
            for (int i = 0; i < segs; i++) {
                double a = i * TAU / segs;
                double wx = site.x + Math.cos(a) * r, wz = site.z + Math.sin(a) * r;
                double gy = groundY(ground, wx, wz, site.y);
                double h = (1.8 + 2.4 * hash01(i, 71)) * vis;
                emitFacetedSpire(ctx, new Vec3(wx, gy, wz), 0.75, 0.1, h, 4,
                        Math.cos(a) * 0.35, Math.sin(a) * 0.35, 0.78 * vis);
            }
        }
        if (ctx.glow()) {
            for (int i = 0; i < segs; i++) {
                double a0 = i * TAU / segs, a1 = (i + 1) * TAU / segs;
                double x0 = site.x + Math.cos(a0) * r, z0 = site.z + Math.sin(a0) * r;
                double x1 = site.x + Math.cos(a1) * r, z1 = site.z + Math.sin(a1) * r;
                double y0 = groundY(ground, x0, z0, site.y) + 0.15;
                double y1 = groundY(ground, x1, z1, site.y) + 0.15;
                double rIn = Math.max(0.5, r - 3.2);
                Vec3 in0 = new Vec3(site.x + Math.cos(a0) * rIn, y0, site.z + Math.sin(a0) * rIn);
                Vec3 in1 = new Vec3(site.x + Math.cos(a1) * rIn, y1, site.z + Math.sin(a1) * rIn);
                GateDraw.gradient(ctx, in0, in1, new Vec3(x1, y1 + 0.25, z1), new Vec3(x0, y0 + 0.25, z0),
                        ICE_BRIGHT, 0.0, 0.0, 0.82 * vis, 0.82 * vis);
                if (i % 2 == 0) {
                    GateDraw.sprite(ctx, new Vec3(x0, y0 + 1.1, z0), 3.2, 0.48 * vis, ICE_MIST, GateAtlas.CLOUD, a0);
                }
            }
        }
    }

    // ---- 4. Entity Ice Shells & Shatter Bursts ----

    static void emitShell(GateDraw.Ctx ctx, ShellBox box, double age) {
        if (box == null) return;
        double rad = Math.max(0.55, box.width() * 0.78);
        double h = Math.max(1.2, box.height() * 1.16);
        Vec3 base = box.feet();
        double thaw = clamp01(box.thawProgress());
        double alpha = 0.62 * (1.0 - 0.35 * thaw);
        int sides = 6;
        double shoulderY = h * 0.74;

        if (ctx.body()) {
            for (int i = 0; i < sides; i++) {
                double a0 = i * TAU / sides + 0.2, a1 = (i + 1) * TAU / sides + 0.2;
                double r0 = rad * (0.94 + 0.14 * hash01(i, 83));
                double r1 = rad * (0.94 + 0.14 * hash01((i + 1) % sides, 83));
                Vec3 b0 = base.add(Math.cos(a0) * r0, 0.02, Math.sin(a0) * r0);
                Vec3 b1 = base.add(Math.cos(a1) * r1, 0.02, Math.sin(a1) * r1);
                Vec3 s1 = base.add(Math.cos(a1) * r1 * 0.92, shoulderY, Math.sin(a1) * r1 * 0.92);
                Vec3 s0 = base.add(Math.cos(a0) * r0 * 0.92, shoulderY, Math.sin(a0) * r0 * 0.92);
                Vec3 tip = base.add(0, h, 0);

                int c0 = (i & 1) == 0 ? ICE_BRIGHT : ICE_CYAN;
                int c1 = (i & 1) == 0 ? ICE_CYAN : ICE_EDGE;
                GateDraw.shaded(ctx, new Vec3[]{b0, b1, s1, s0},
                        new int[]{c0, c1, WHITE, c0},
                        new double[]{alpha * 0.95, alpha * 0.8, alpha * 0.72, alpha * 0.82}, null, 0, 1, 0, 1);
                GateDraw.shaded(ctx, new Vec3[]{s0, s1, tip, tip},
                        new int[]{c0, c1, WHITE, WHITE},
                        new double[]{alpha * 0.82, alpha * 0.72, alpha * 0.95, alpha * 0.95}, null, 0, 1, 0, 1);
            }
            // Jagged crystal spikes jutting out from the shell base
            for (int k = 0; k < 4; k++) {
                double a = k * Math.PI * 0.5 + 0.4;
                Vec3 dir = new Vec3(Math.cos(a) * 0.75, 0.66, Math.sin(a) * 0.75).normalize();
                emitSpike3D(ctx, base.add(Math.cos(a) * rad * 0.65, h * 0.15, Math.sin(a) * rad * 0.65),
                        dir, rad * 1.15, rad * 0.24, alpha * 0.9);
            }
        }

        // Rim-lit white vertical ridges + cracking lines as it thaws
        if (ctx.glow()) {
            for (int i = 0; i < sides; i++) {
                double a = i * TAU / sides + 0.2;
                double r = rad * (0.94 + 0.14 * hash01(i, 83)) * 1.02;
                Vec3 bot = base.add(Math.cos(a) * r, 0.05, Math.sin(a) * r);
                Vec3 mid = base.add(Math.cos(a) * r * 0.93, shoulderY, Math.sin(a) * r * 0.93);
                GateDraw.shaft(ctx, bot, mid, 0.06, 0.05, WHITE, 0.72, 0.85, age * 0.05 + i);
                // Thaw crack lines brighten across the shell as thaw progresses
                if (thaw > 0.2) {
                    double crackAlpha = (thaw - 0.2) * 1.15;
                    Vec3 cStart = base.add(Math.cos(a) * r, h * (0.25 + 0.35 * hash01(i, 97)), Math.sin(a) * r);
                    Vec3 cEnd = base.add(Math.cos(a + 0.55) * r * 0.95, h * (0.45 + 0.3 * hash01(i, 101)), Math.sin(a + 0.55) * r * 0.95);
                    GateDraw.shaft(ctx, cStart, cEnd, 0.045, 0.015, WHITE, crackAlpha, crackAlpha * 0.4, 0);
                }
            }
            GateDraw.sprite(ctx, base.add(0, h * 0.5, 0), rad * 2.1, 0.38, ICE_CYAN, GateAtlas.GLOW, 0);
        }
    }

    static void emitShatter(GateDraw.Ctx ctx, ShatterState sh) {
        if (sh == null || sh.age() < 0.0 || sh.age() > 26.0) return;
        double t = sh.age();
        double u = t / 26.0;
        double fade = 1.0 - smooth((u - 0.55) / 0.45);
        Vec3 c = sh.pos();

        if (ctx.body()) {
            for (int i = 0; i < 20; i++) {
                double az = i * 2.3999632;
                double elev = -0.2 + 0.9 * hash01(i, 109);
                double speed = 0.24 + 0.34 * hash01(i, 113);
                Vec3 vel = new Vec3(Math.cos(az) * Math.cos(elev) * speed, Math.sin(elev) * speed + 0.14, Math.sin(az) * Math.cos(elev) * speed);
                Vec3 pos = c.add(vel.scale(t)).add(0, -0.022 * t * t, 0);
                double spin = t * 0.35 + i;
                Vec3 dir = new Vec3(Math.cos(spin), Math.sin(spin * 0.7), Math.sin(spin)).normalize();
                emitSpike3D(ctx, pos, dir, 0.45 + 0.45 * hash01(i, 127), 0.14, 0.9 * fade);
            }
        }
        if (ctx.glow()) {
            if (t < 8.0) {
                GateDraw.sprite(ctx, c, 2.2 + t * 0.55, 0.95 * (1.0 - t / 8.0), WHITE, GateAtlas.GLOW, 0);
            }
            for (int i = 0; i < 12; i++) {
                double az = i * TAU / 12.0 + 0.3;
                double dist = 0.6 + t * (0.22 + 0.18 * hash01(i, 131));
                Vec3 p = c.add(Math.cos(az) * dist, (hash01(i, 137) - 0.3) * dist * 0.6, Math.sin(az) * dist);
                GateDraw.sprite(ctx, p, 0.55 * fade, 0.9 * fade, i % 2 == 0 ? WHITE : ICE_BRIGHT, GateAtlas.STAR, t * 0.2 + i);
            }
        }
    }

    // ---- 5. Far Crystal Clusters & Glowing Ice Flowers (MUST-Shot 6 & Domain) ----

    private static void emitFarClusters(GateDraw.Ctx ctx, IceDomainCinematic.CastState state, double age, double domainFade, Ground ground) {
        Vec3 centre = age < CUTSCENE_TICKS ? state.castSite() : state.centre();
        double maxR = Math.min(state.radiusBlocks(), 72.0);
        int count = 44;

        for (int i = 0; i < count; i++) {
            double ang = i * 2.3999632 + 0.5;
            double frac = Math.sqrt((i + 0.5) / count);
            double dist = 9.0 + frac * (maxR - 9.0);
            double x = centre.x + Math.cos(ang) * dist;
            double z = centre.z + Math.sin(ang) * dist;

            // Rise out of the ground as the frost wave reaches this distance
            double arrival = age < CUTSCENE_TICKS ? IceDomainSequence.waveArrival(dist, state.radiusBlocks()) : 0.0;
            double grow = age < CUTSCENE_TICKS ? smooth((age - arrival) / 14.0) : 1.0;
            if (grow <= 0.02) continue;

            double gy = groundY(ground, x, z, centre.y);
            Vec3 base = new Vec3(x, gy, z);
            double alpha = 0.82 * grow * domainFade;

            if (i % 3 == 0) {
                // Glowing 6-petaled ice flower on the frozen terrain
                double flowerR = (2.2 + 1.6 * hash01(i, 149)) * grow;
                if (ctx.body()) {
                    for (int p = 0; p < 6; p++) {
                        double pa = ang + p * Math.PI / 3.0;
                        emitCrystalBlade(ctx, x, gy + 0.12, z, Math.cos(pa), Math.sin(pa), -Math.sin(pa), Math.cos(pa),
                                0.15, flowerR, flowerR * 0.24, 0.35, alpha * 0.85);
                    }
                }
                if (ctx.glow()) {
                    GateDraw.sprite(ctx, base.add(0, 0.55, 0), flowerR * 0.7, 0.72 * alpha, WHITE, GateAtlas.STAR, ang);
                }
            } else {
                // Dramatic 3-spike crystal formation rising from the ice
                double h = (4.5 + 7.5 * hash01(i, 151)) * grow;
                double lean = 0.18 + 0.2 * hash01(i, 157);
                if (ctx.body()) {
                    emitFacetedSpire(ctx, base, 0.9 + 0.5 * hash01(i, 163), 0.1, h, 4,
                            Math.cos(ang) * lean, Math.sin(ang) * lean, alpha);
                    emitFacetedSpire(ctx, base.add(Math.cos(ang + 1.1) * 0.7, 0, Math.sin(ang + 1.1) * 0.7),
                            0.65, 0.08, h * 0.62, 4, Math.cos(ang + 1.1) * 0.32, Math.sin(ang + 1.1) * 0.32, alpha * 0.85);
                }
                if (ctx.glow()) {
                    GateDraw.sprite(ctx, base.add(Math.cos(ang) * lean * h, h * 0.82, Math.sin(ang) * lean * h),
                            1.8 * grow, 0.58 * alpha, ICE_BRIGHT, GateAtlas.GLOW, 0);
                }
            }
        }
    }

    // ---- 6. Near-Camera Crystal Glaze, Icicles & Glittering Snowfall (STRICTLY <= NEAR_GLAZE_RANGE) ----

    static void emitNearGlaze(GateDraw.Ctx ctx, IceDomainCinematic.CastState state, double age, double domainFade, Ground ground) {
        Vec3 eye = ctx.eye;
        Vec3 centre = age < CUTSCENE_TICKS ? state.castSite() : state.centre();
        double domainR = age < CUTSCENE_TICKS ? IceDomainSequence.waveRadius(age, state.radiusBlocks()) : state.radiusBlocks();
        if (domainR < 1.0) return;

        // Strictly cap all glaze, icicles, and snow sparkles within NEAR_GLAZE_RANGE (40 blocks) of camera eye
        double glazeMax = NEAR_GLAZE_RANGE - 3.0; // 37 blocks center -> quad corners stay <= 39.5 blocks!
        double step = 5.0;
        int gx0 = (int) Math.floor((eye.x - glazeMax) / step);
        int gx1 = (int) Math.ceil((eye.x + glazeMax) / step);
        int gz0 = (int) Math.floor((eye.z - glazeMax) / step);
        int gz1 = (int) Math.ceil((eye.z + glazeMax) / step);

        if (ctx.glow()) {
            for (int ix = gx0; ix <= gx1; ix++) {
                for (int iz = gz0; iz <= gz1; iz++) {
                    double x = (ix + 0.5) * step;
                    double z = (iz + 0.5) * step;
                    double camDist = Math.hypot(x - eye.x, z - eye.z);
                    if (camDist > glazeMax) continue;
                    double domDist = Math.hypot(x - centre.x, z - centre.z);
                    if (domDist > domainR) continue;

                    double edgeFade = (1.0 - smooth((camDist - (glazeMax - 10.0)) / 10.0)) * domainFade;
                    if (edgeFade <= 0.02) continue;

                    double gy = groundY(ground, x, z, centre.y) + 0.07;
                    double shimmer = 0.55 + 0.45 * Math.sin(age * 0.12 + ix * 1.7 + iz * 2.3);
                    double hw = 2.1;
                    Vec3 q0 = new Vec3(x - hw, gy, z - hw);
                    Vec3 q1 = new Vec3(x + hw, gy, z - hw);
                    Vec3 q2 = new Vec3(x + hw, gy, z + hw);
                    Vec3 q3 = new Vec3(x - hw, gy, z + hw);
                    GateDraw.tex(ctx, q0, q1, q2, q3, GateAtlas.GLOW, 0, 1, 0, 1,
                            ICE_BRIGHT, 0.34 * edgeFade * shimmer, 0.34 * edgeFade * shimmer,
                            0.34 * edgeFade * shimmer, 0.34 * edgeFade * shimmer);

                    // Hanging crystal icicles where terrain drops sharply (roofs/ledges/tree rims)
                    if (camDist <= 30.0) {
                        double gyNext = groundY(ground, x + 2.0, z, centre.y);
                        if (gy - gyNext > 2.2) {
                            Vec3 top = new Vec3(x + 1.0, gy - 0.1, z);
                            Vec3 bot = new Vec3(x + 1.0, gy - 1.7, z);
                            GateDraw.shaft(ctx, top, bot, 0.14, 0.02, ICE_BRIGHT, 0.72 * edgeFade, 0.25 * edgeFade, 0);
                        }
                    }
                }
            }

            // Glittering falling snow & bokeh crystal sparkles drifting down near the camera (refs 01 & MUST-shot6)
            int flakes = 72;
            double snowR = Math.min(34.0, NEAR_GLAZE_RANGE - 4.0);
            for (int i = 0; i < flakes; i++) {
                double ang = i * 2.3999632 + Math.sin(age * 0.02 + i) * 0.12;
                double dist = 2.5 + Math.sqrt(hash01(i, 173)) * (snowR - 2.5);
                double fx = eye.x + Math.cos(ang) * dist;
                double fz = eye.z + Math.sin(ang) * dist;
                if (Math.hypot(fx - centre.x, fz - centre.z) > domainR + 4.0) continue;
                double fall = (hash01(i, 179) * 26.0 - age * (0.09 + 0.07 * hash01(i, 181))) % 26.0;
                if (fall < 0.0) fall += 26.0;
                double fy = eye.y - 6.0 + fall;
                double twinkle = 0.4 + 0.6 * Math.abs(Math.sin(age * 0.25 + i * 2.1));
                double sz = (0.22 + 0.42 * hash01(i, 191)) * twinkle;
                GateDraw.sprite(ctx, new Vec3(fx, fy, fz), sz, 0.85 * domainFade * twinkle,
                        i % 3 == 0 ? WHITE : ICE_BRIGHT, GateAtlas.STAR, age * 0.05 + i);
            }
        }
        syncQuads(ctx);
    }

    private static double groundY(Ground ground, double x, double z, double fallback) {
        if (ground == null) return fallback;
        double y = ground.y(x, z);
        return Double.isFinite(y) ? y : fallback;
    }
}
