package net.godwand.skill;

/** Ice Domain cutscene clocks, frost wave propagation, and freeze drain curves. Pure functions shared by server and client. */
public final class IceDomainSequence {
    private IceDomainSequence() {}

    /** Cutscene shot starts (20 ticks/s): 0 the wand planted, 1 the snowflake drawn from above, 2 the stem shoots up, 3 the lily bursts open, 4 its power gathers in the heart and drops down the stem, 5 the spread seen high and far, 6 running with the frost looking back, 7 round the whole domain, 8 home to the eyes. */
    // (owner, 2026-12-06: the spread slower, the shot from above longer, the pass over the land a little longer before home)
    public static final int[] SHOT_STARTS = {0, 40, 92, 140, 216, 242, 266, 300, 360, 452};   // (owner, after r115: the spread a touch longer)
    // (owner, 2026-12-04) the flake shot 1 s shorter; (owner, 2026-12-06) the run with the frost cut before the rim shows, its time given to the pass
    public static final int CUTSCENE_TICKS = 532;

    /** Frost wave expansion window during the cutscene. */
    public static final int WAVE_START = 260;
    public static final int WAVE_END = 360;

    /** Climax beats: ice column rise and spiky crown burst. */
    public static final int COLUMN_START = 92;
    /** The stem is up, a closed bud on top; the bud drains the world from DRAIN_START and bursts open at CROWN_BURST. */
    public static final int STEM_UP = 138;
    public static final int DRAIN_START = 132;
    /** The drain is done (owner, 2026-12-04): the clouds drunk, the streams spent - a beat of stillness until the bloom at CROWN_BURST. */
    public static final int DRAIN_END = 202;
    public static final int CROWN_BURST = 216;
    /** The light gathered in the flower's heart starts down the stem; it reaches the root (and the frost goes out) at WAVE_START. */
    public static final int ENERGY_DOWN = 246;
    public static final int WORLD_WIDE = 360;
    public static final int RETURN_START = 516;
    /** The giant snowflake carves itself into the ground over this window (shot 2). */
    public static final int FLAKE_START = 46;
    public static final int FLAKE_GROWN = 86;

    /** The dragon dive (left click inside your own domain): it forms in the sky, dives, strikes at DIVE_HIT and pours into the ice. */
    public static final int DIVE_FORM = 24, DIVE_HIT = 52, DIVE_END = 104;   // (owner, after r115: a formation before it falls)   // (owner, 2026-12-05: a long dragon, a longer dive)
    /** Blocks round the strike the dive hurts and freezes; how far the caster can aim it. */
    public static final double DIVE_RADIUS = 10.0, DIVE_REACH = 64.0;

    /**
     * The world slash (sneak + left click inside your own domain; owner, 2026-12-06: a draw and a flat cut): an ice sword forms sheathed at
     * the caster's hip, the hands on hilt and sheath; at SLASH_CUT it is drawn and swung flat in one stroke through a wide arc, left to
     * right, and the cut runs out across the whole arc (SLASH_ARC either side of the look) to SLASH_LENGTH blocks in SLASH_RUN ticks,
     * a bundle of lines (SLASH_LINES) slicing through whatever stands in it (no ice is raised: owner, 2026-12-06); the blade is slid home and at SLASH_CLICK, as it clicks
     * into the sheath, the whole cut flashes and the world shakes; the crimson ribbons and the glitter storm linger to SLASH_END.
     */
    /** The frost aura surges every AURA_PULSE ticks held (owner, 2026-12-05: a power-up whose pressure thumps out, pushing all back). */
    public static final int AURA_PULSE = 24;
    /** Ticks the aura gathers before it bursts out (client only: the gathering, the release and its shake). */
    public static final int AURA_CHARGE = 10;
    public static final int SLASH_CUT = 20, SLASH_SWEEP = 3, SLASH_RUN = 10, SLASH_END = 130;
    /** The tick the sword clicks home in its sheath after the cut: the second blow. */
    public static final int SLASH_CLICK = 46;
    /** (owner, 2026-12-06: "nhát cắt thế giới, chém dài gây sát thương thế giới xa vào") the cut runs far out across the domain. */
    public static final double SLASH_LENGTH = 150.0, SLASH_ARC = Math.toRadians(75.0);
    /** How far below and above the caster's feet the flat cut strikes. */
    public static final double SLASH_BELOW = 4.0, SLASH_ABOVE = 24.0;   // above: the top of the cut's cone at its far end (slashThickness)

    /** How high above the caster's feet the cut runs {@code r} blocks out: chest height, rising a little with distance (the band of light). */
    public static double slashHeight(double r) {
        return 1.2 + 0.08 * r;
    }

    /** (owner, 2026-12-07: "phá cái hình nón dày dần") how thick the cut is {@code r} blocks out, centred on slashCentre: thin at the
     *  caster, thickening as it runs out - a cone carved through the world. */
    public static double slashThickness(double r) {
        return 3.0 + 0.11 * Math.min(r, SLASH_LENGTH);   // (owner, r110: "destruction phải nhiều nhiều") thicker
    }

    /**
     * (owner, 2026-12-09: "phải cao hơn để mà ít nhất là thấy được cái đường vết nứt", even cut close to a cliff) up to where the rift
     * hangs (client RIFT_R, about 28 out) the cut also clears everything under the line from the caster's eye to the rift's top, so no
     * wall or overhang left standing hides it: how high above the feet, {@code r} out; 0 past it.
     */
    public static double slashClearTop(double r) {
        return r > SLASH_RIFT_R + 8 ? 0.0 : 1.6 + (SLASH_RIFT_TOP - 1.6) * Math.min(1.0, r / SLASH_RIFT_R);
    }

    public static final double SLASH_RIFT_R = 28.0, SLASH_RIFT_TOP = 16.0;

    /** The middle of the cut's cone {@code r} blocks out, above the caster's feet. */
    public static double slashCentre(double r) {
        return slashHeight(r) + 1.0;
    }

    /** How far (blocks) the cut has run {@code t} ticks after the slash began: nothing until the swing, then fast and easing. */
    public static double slashFront(double t) {
        double u = Math.max(0.0, Math.min(1.0, (t - SLASH_CUT) / SLASH_RUN));
        return SLASH_LENGTH * (1.0 - (1.0 - u) * (1.0 - u));
    }

    /**
     * (owner, 2026-12-06: "không chỉ 1 đường mà dày dày nhiều đường") the cut is a bundle of lines, not one: how far above the first
     * ({@link #slashHeight}) each of the others runs. Each carves its own slit through what stands in it.
     */
    public static final double[] SLASH_LINES = {0.0, 2.6, 5.6};

    /**
     * The jagged ice along a flat cut from (ox, oz) heading (fx, fz) (unit): rows of blades on arcs across the cut (drawn only, no block: owner, 2026-12-06 "spike giả"), leaning up and along
     * the sweep (left to right, toward the caster's right), tallest across the middle of the arc and in the middle rows, as Spikes (offset from the
     * origin, so dist() is how far out they stand).
     */
    public static java.util.List<Spike> slashSheets(double ox, double oz, double fx, double fz) {
        java.util.List<Spike> out = new java.util.ArrayList<>();
        int x = (int) Math.floor(ox), z = (int) Math.floor(oz);
        double sx = -fz, sz = fx;   // the caster's right
        // (owner, 2026-12-06: still messy) the wall of blades stays near; the far reach is the cut itself, not more ice
        double[] rows = {10.0, 22.0, 37.0, 55.0}, rowTall = {0.75, 1.0, 1.0, 0.8};
        int i = 0;
        for (int row = 0; row < rows.length; row++) {
            double step = 2.6 + 0.05 * rows[row], arcLen = 2.0 * SLASH_ARC * rows[row];
            for (double s = 0.5 * step * mixHash(x, z, row, 70); s < arcLen; s += step * (0.8 + 0.4 * mixHash(x, z, i, 71)), i++) {
                double th = SLASH_ARC - s / rows[row], r = rows[row] + 3.0 * (mixHash(x, z, i, 72) - 0.5);
                double c = Math.cos(th), sn = Math.sin(th);
                double px = (fx * c + sx * sn) * r, pz = (fz * c + sz * sn) * r;
                double env = Math.pow(Math.cos(th / SLASH_ARC * Math.PI * 0.5), 0.7);
                double len = 3.0 + (5.0 + 9.0 * mixHash(x, z, i, 74)) * (0.4 + 0.6 * env) * rowTall[row];
                // along the sweep (the arc's tangent toward the right), a little out, and up
                double tx = sx * c - fx * sn, tz = sz * c - fz * sn, ox2 = fx * c + sx * sn, oz2 = fz * c + sz * sn;
                double tilt = Math.toRadians(30 + 28 * mixHash(x, z, i, 73)), lean = Math.sin(tilt);
                double dx = tx * lean + ox2 * 0.3 * lean, dy = Math.cos(tilt), dz = tz * lean + oz2 * 0.3 * lean;
                double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                out.add(new Spike(px, pz, len, 0.8 + 0.8 * mixHash(x, z, i, 76), dx / n, dy / n, dz / n));
            }
        }
        out.sort(java.util.Comparator.comparingDouble(Spike::dist));
        return out;
    }

    /** Height of the storm deck over the cast site (the sky closes over the domain; the dragon tears down through it). */
    public static final double DECK_HEIGHT = 96.0;

    /** Max concurrent Ice Domain casts per world. */
    public static final int MAX_TASKS_PER_WORLD = 4;

    /** Health floor for frozen players (1 heart = 2.0 HP). */
    public static final float PLAYER_FLOOR_HP = 2.0f;
    /** Freeze ticks removed per thaw attack by a trapped player. */
    public static final int HIT_THAW_REDUCTION = 20;
    /** Ticks over which the cold night eases in and eases back out after the domain ends. */
    public static final int NIGHT_FADE_IN = 22;
    /** The domain thaws from its rim inward over this many ticks once it ends; the night eases back over the same span. */
    public static final int THAW_FRONT_TICKS = 160;   // (owner, 2026-12-06: the domain drew back too fast)
    public static final int NIGHT_FADE_OUT = THAW_FRONT_TICKS;

    /**
     * An ice spike thrust out of the ground as the frost reaches it, pointing out and up away from the lily (owner, 2026-12-04: sharp points
     * aimed outward that skewer what stands there): its foot's offset from the cast site, length, base radius and unit direction.
     */
    public record Spike(double dx, double dz, double length, double radius, double dirX, double dirY, double dirZ) {
        public double dist() { return Math.hypot(dx, dz); }
    }

    /** The direction (radians) of the lane the running-with-the-frost shot flies down; pillars burst up on both sides of it. */
    public static double laneAngle(int x, int z) {
        return mixHash(x, z, 0, 7) * Math.PI * 2.0;
    }

    /**
     * The pillars of a domain cast at block (x, z), nearest first: a double row along the lane (alternating sides, so the camera flying
     * down it has them bursting up left and right), and more scattered over the domain (owner, 2026-12-03).
     */
    public static java.util.List<Spike> spikes(int x, int z, double radius) {
        java.util.List<Spike> out = new java.util.ArrayList<>();
        double lane = laneAngle(x, z), cl = Math.cos(lane), sl = Math.sin(lane);
        int i = 0;
        for (double d = 22.0; d < radius - 6.0; d += 8.0, i++) {
            double side = (i % 2 == 0 ? 1 : -1) * (9.0 + 5.0 * mixHash(x, z, i, 1));
            add(out, cl * d - sl * side, sl * d + cl * side, x, z, i);
        }
        for (int k = 0; k < 14; k++) {
            double a = mixHash(x, z, k, 5) * Math.PI * 2.0, d = 20.0 + (radius - 28.0) * mixHash(x, z, k, 6);
            if (d < 20.0) continue;
            add(out, Math.cos(a) * d, Math.sin(a) * d, x, z, 100 + k);
        }
        out.sort(java.util.Comparator.comparingDouble(Spike::dist));
        return out;
    }

    private static void add(java.util.List<Spike> out, double dx, double dz, int x, int z, int i) {
        double az = Math.atan2(dz, dx) + (mixHash(x, z, i, 4) - 0.5) * 0.6, el = Math.toRadians(34.0 + 22.0 * mixHash(x, z, i, 8));
        out.add(new Spike(dx, dz, 12.0 + 10.0 * mixHash(x, z, i, 2), 1.3 + 0.9 * mixHash(x, z, i, 3),
                Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)));
    }

    /** A spike's length from its foot: longer by what it must pierce first when the foot is under a roof (top above the foot). */
    public static double spikeLength(Spike s, int top, int footY) {
        return s.length() + Math.max(0, top - footY) / Math.max(0.3, s.dirY());
    }

    static double mixHash(int x, int z, int i, int salt) {
        long v = x * 73856093L ^ z * 19349663L ^ i * 83492791L ^ salt * 2654435761L;
        v ^= v >>> 33; v *= 0xff51afd7ed558ccdL; v ^= v >>> 33; v *= 0xc4ceb9fe1a85ec53L; v ^= v >>> 33;
        return (v >>> 11) * 0x1.0p-53;
    }

    /** Where a spike starts: from the ground beside a house when the top there is a roof well above the cast site, so it pierces it. */
    public static int pillarBase(int top, int castY) {
        return top > castY + 3 ? castY - 3 : top - 1;
    }

    private static double smooth(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3.0 - 2.0 * x);
    }

    /** Active cutscene shot index 0..6 for the given tick age. */
    public static int shot(double age) {
        for (int i = SHOT_STARTS.length - 1; i >= 0; i--) {
            if (age >= SHOT_STARTS[i]) return i;
        }
        return 0;
    }

    /** Tick at which the expanding frost wave reaches {@code distance} blocks inside a domain of {@code radiusBlocks}. */
    public static double waveArrival(double distance, double radiusBlocks) {
        if (radiusBlocks <= 0.0) return WAVE_START;
        double u = Math.max(0.0, Math.min(1.0, distance / radiusBlocks));
        return WAVE_START + (WAVE_END - WAVE_START) * u;
    }

    /** Current radius (in blocks) reached by the frost wave at cutscene tick {@code age}. */
    public static double waveRadius(double age, double radiusBlocks) {
        if (age < WAVE_START || radiusBlocks <= 0.0) return 0.0;
        if (age >= WAVE_END) return radiusBlocks;
        return radiusBlocks * (age - WAVE_START) / (double) (WAVE_END - WAVE_START);
    }

    /**
     * Health drained this tick for a frozen entity.
     * Players drain smoothly toward {@link #PLAYER_FLOOR_HP} (1 heart); non-players drain toward 0.
     */
    public static double drainPerTick(float maxHealth, float health, boolean player, int ticksLeft) {
        double floor = player ? PLAYER_FLOOR_HP : 0.0;
        if (ticksLeft <= 0 || health <= floor) return 0.0;
        double remaining = health - floor;
        return Math.min(remaining, remaining / ticksLeft);
    }

    /** Remaining freeze ticks after a trapped player lands one thaw attack. */
    public static int thawTicksAfterHit(int ticksLeft) {
        return Math.max(0, ticksLeft - HIT_THAW_REDUCTION);
    }

    /** Immediate health cost applied when a trapped player speeds up their thaw with one attack. */
    public static double hitThawDrain(float maxHealth, float health, boolean player, int ticksLeft) {
        int next = thawTicksAfterHit(ticksLeft);
        int removed = ticksLeft - next;
        if (removed <= 0) return 0.0;
        double floor = player ? PLAYER_FLOOR_HP : 0.0;
        if (health <= floor) return 0.0;
        return Math.min(health - floor, drainPerTick(maxHealth, health, player, ticksLeft) * removed);
    }

    /** Compresses remaining freeze duration when the domain ends or is cancelled, preserving the same end health. */
    public static int thawRemaining(int ticksLeft, int thawTicks) {
        if (ticksLeft <= 0 || thawTicks <= 0) return 0;
        return Math.min(ticksLeft, thawTicks);
    }

    /** Radius (blocks from the cast site) still frozen {@code endAge} ticks after the domain ended: everything at or beyond it has thawed. */
    public static double thawFront(double endAge, double radiusBlocks) {
        if (endAge <= 0.0) return radiusBlocks;
        return radiusBlocks * Math.max(0.0, 1.0 - endAge / THAW_FRONT_TICKS);
    }

    /** Cold night intensity 0..1: falls during the opening, holds across cutscene + domain, eases back once {@code endAge >= 0}. */
    public static double nightDepth(double age, double endAge) {
        double in = smooth(age / NIGHT_FADE_IN);
        if (endAge < 0.0) return in;
        return in * (1.0 - smooth(endAge / NIGHT_FADE_OUT));
    }
}
