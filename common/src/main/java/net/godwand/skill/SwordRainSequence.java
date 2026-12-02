package net.godwand.skill;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Sword Rain clocks, sky layout, volleys and fissure shape. Pure functions shared by server and client. */
public final class SwordRainSequence {
    private SwordRainSequence() {}

    /** Ordinal is the network code. */
    public enum Phase { BUILD, WAIT, ATTACK, END }

    /** Ticks: the build (click 1 on), the rain after the command, the 開天 finisher right after it, and the way down. */
    public static final int BUILD_TICKS = 235, ATTACK_TICKS = 250, FINISH_FROM = 250, FINISH_TO = 495, END_TICKS = 40;  // owner, 2026-11-26: no dead wait before the aim
    /** Blocks the caster rises over B1..B2 and stays at until the end. */
    public static final int HOVER = 20, MAX_TASKS_PER_WORLD = 4;
    /** Build beats (owner's script, 2026-11-23): rising with arms crossed (B1..B2); close on the face, pulling out, the arms thrown up at BANG and the
     *  camera thrown back, the first portals glinting; a still oblique shot by the wall as the portals spread fast and the swords slide out slowly
     *  (B3..B4); far and level for the scale (B4..B5); back at the shoulder, looking down at the creatures below (B5..). */
    public static final int B1 = 0, B2 = 60, B3 = 110, B4 = 150, B5 = 215, BANG = 85, WAVE = 96;
    /** The portals open over SPREAD ticks from the caster outward (fast); each sword starts to come out EMERGE ticks after its portal and takes
     *  EMERGE_TICKS to slide out (slowly), only HALF of it (a part of the blade, no more). */
    public static final int SPREAD = 90, EMERGE = 15, EMERGE_TICKS = 30;
    /** Each portal fires this many swords, a new one sliding out after each shot (owner: more swords, a longer attack). */
    public static final int SHOTS = 4;  // owner, 2026-11-24: fewer portals again, so each fires one more to keep the rain as thick
    public static final double HALF = .45;
    /** Attack beats (ticks after the command): the hands thrust down beside the caster; low on the ground looking up as swords strike round the lens and
     *  one into it; the scale of it; creatures bristling with swords; the scale again; the last swords stream up into the sky (A6..F1). */
    public static final int A1 = 0, A2 = 60, A3 = 105, A4 = 150, A5 = 190, A6 = 215;
    /** The rain starts in the first shot (owner: hold it, to see the first swords fly) and is at its full rate from FULL_RAIN. */
    public static final int RAIN_FROM = 8, FULL_RAIN = RAIN_FROM + 40;
    /** A6..: each portal lets one last sword go, and they all flow up together into the storm over the target, where the giant sword forms (owner: show
     *  the river of swords, and give the giant sword its reason). Each leaves at its own tick over RISE_SPREAD and takes RISE_TICKS to arrive. */
    public static final int RISE_SPREAD = 16, RISE_TICKS = 48;
    /** The beat of silence after the rain stops, every portal still holding its last sword, before they all go up (owner, 2026-11-23). */
    public static final int HUSH = 18;  // owner, 2026-11-23: a real pause, the wall loaded and still, before they go up
    /** Finisher beats: the sky closes over (F1); the giant sword comes down out of it, slowly and then faster and faster (F2..IMPACT); 開天 (F3); it lands
     *  (F4 = IMPACT). */
    public static final int F1 = 250, F2 = 270, F3 = 322, F4 = 330, IMPACT = 330;
    /** From here the middle blade is seen from under the storm, drilling down through it (owner, 2026-11-23: refs 24, 25). */
    public static final int TUNNEL = 305;
    /** 開天 lands three times (owner, 2026-11-22): the middle blade, then the left, then the right, each with its own impact. */
    public static final int[] IMPACTS = {IMPACT, IMPACT + 25, IMPACT + 50};
    /** Height of the storm over the target, from its base to its top. */
    public static final double CLOUD_BASE = 140, CLOUD_TOP = 175;
    public static final double FLANK_SIDE = 46;
    /** The wall of portals (owner, 2026-11-23: level with the caster, on one gently curved surface like a curved screen, in order): WALL_W to either
     *  side, WALL_H up and down round WALL_UP above the anchor, WALL_BACK behind the caster, bowing toward them with radius WALL_CURVE. */
    public static final double WALL_W = 120, WALL_H = 30, WALL_UP = 34, WALL_BACK = 8, WALL_CURVE = 360;

    private static double smooth(double x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    /** Blocks above the anchor: up over B1..B2 (slowly), held, down over the END ({@code endAge < 0} while not ending). */
    /** The tick the caster vanishes from the ground and is, in the same instant, high in the air (owner, 2026-11-23: like anime, too fast to see). */
    public static final int JUMP = 36, GLITCH = 8;
    /** After 開天's third blade: the swords that rose into the storm come back down as a second rain over the whole field (owner, 2026-11-23). */
    public static final int FINALE = 398, FINALE_SPREAD = 18, FINALE_SWORDS = 2600;
    /** The second rain lands in a wave running out from the giant blades: its swords start falling FALL_LEAD after FINALE, the farthest WAVE_TICKS
     *  later, each falling FINALE_FALL ticks. */
    public static final int FALL_LEAD = 4, WAVE_TICKS = 16, FINALE_FALL = 9;
    /** Attack tick the caster is put straight back on the ground (owner, 2026-11-24: no slow fall), just before the last shot glides home to
     *  their eyes, so the glide ends where they stand. */
    public static final int DROP_AT = FINISH_TO - 40;
    /** Blocks above the anchor: 0 before the jump, HOVER after, 0 again from the drop ({@code dropAge} >= 0, else -1). */
    public static double hover(double buildAge, double dropAge) {
        return dropAge >= 0 || buildAge < JUMP ? 0 : HOVER;
    }

    /** Clamps hover rise to available vertical headroom under a ceiling or roof (never negative, at most {@link #HOVER}). */
    public static double clampHover(double maxClearance) {
        return Math.max(0.0, Math.min(HOVER, maxClearance));
    }

    /**
     * Scans upward above {@code anchor} for the lowest solid ceiling block within {@link #HOVER} + 3 blocks so
     * casting Sword Rain indoors, under an overhang, or in the Nether never shoves the caster into a ceiling.
     */
    public static double maxHoverClearance(net.minecraft.world.level.Level world, Vec3 anchor) {
        if (world == null || anchor == null) return HOVER;
        int bx = (int) Math.floor(anchor.x), bz = (int) Math.floor(anchor.z);
        int startY = (int) Math.floor(anchor.y) + 2;
        int limitY = startY + HOVER + 3;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = startY; y <= limitY; y++) {
            cursor.set(bx, y, bz);
            if (!world.isInWorldBounds(cursor)) break;
            var state = world.getBlockState(cursor);
            if (!state.isAir() && state.getFluidState().isEmpty() && !state.getCollisionShape(world, cursor).isEmpty()) {
                return clampHover((y - 2.2) - anchor.y);
            }
        }
        return HOVER;
    }

    /** Ceiling-safe hover offset for live world ticks (both server pin and client movement). */
    public static double hover(net.minecraft.world.level.Level world, Vec3 anchor, double buildAge, double dropAge) {
        if (dropAge >= 0 || buildAge < JUMP) return 0;
        return maxHoverClearance(world, anchor);
    }

    /**
     * Roof-safe ground surface height near {@code refY}: in ceiling dimensions (the Nether) or underneath a roof,
     * scans downward from just above {@code refY} instead of returning the bedrock roof heightmap at Y=128.
     */
    public static double localSurfaceY(net.minecraft.world.level.Level world, int x, int z, double refY) {
        if (world == null || !world.getChunkSource().hasChunk(x >> 4, z >> 4)) return refY;
        int topH = world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (!world.isInWorldBounds(new BlockPos(x, topH - 1, z))) return refY;
        boolean roofed = world.dimensionType().hasCeiling() || topH > refY + 10;
        if (!roofed) return topH;
        int startY = (int) Math.floor(refY) + 10;
        int minScan = (int) Math.floor(refY) - 48;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int y = startY; y >= minScan; y--) {
            cursor.set(x, y, z);
            above.set(x, y + 1, z);
            if (!world.isInWorldBounds(cursor) || !world.isInWorldBounds(above)) continue;
            var st = world.getBlockState(cursor);
            var up = world.getBlockState(above);
            boolean surface = !st.isAir() && (!st.getFluidState().isEmpty() || !st.getCollisionShape(world, cursor).isEmpty());
            boolean openAbove = up.isAir() || (up.getFluidState().isEmpty() && up.getCollisionShape(world, above).isEmpty());
            if (surface && openAbove) {
                return y + 1.0;
            }
        }
        return refY;
    }


    private static final java.util.Map<Integer, double[][]> GRIDS = new java.util.concurrent.ConcurrentHashMap<>();
    /** The wall's cells for {@code count} swords: a honeycomb filling the wall, nearest the caster first; each {x across, h above WALL_UP, share of
     *  the spread 0..1}. The spread starts at the caster's height in the middle. */
    private static final java.util.Map<Integer, Double> SPACING = new java.util.concurrent.ConcurrentHashMap<>();
    static double[][] grid(int count) {
        return GRIDS.computeIfAbsent(count, n -> {
            double s = Math.sqrt(2 * WALL_W * 2 * WALL_H / (n * .866));
            while (true) {
                var cells = lattice(s, WALL_W, -WALL_H, WALL_H);
                if (cells.size() < n) { s *= .98; continue; }
                SPACING.put(n, s);
                double oh = HOVER - WALL_UP;
                cells.sort(java.util.Comparator.comparingDouble(c -> Math.hypot(c[0], c[1] - oh)));
                double[][] out = cells.subList(0, n).toArray(new double[0][]);
                for (double[] c : out) c[2] = Math.hypot(c[0], c[1] - oh) / REACH;
                return out;
            }
        });
    }

    /** How far from the caster's height the spread runs, over SPREAD ticks: to the rim of the far portals. One front for the wall and the far portals
     *  (owner, 2026-11-23: the spread even and together, never cut off and popping in). */
    static final double REACH = Math.hypot(2.5 * WALL_W, 2.5 * WALL_H - (HOVER - WALL_UP));
    /** The honeycomb of spacing {@code s} over |x| <= xMax, hMin <= h <= hMax: rows counted from the wall's bottom row, each slid a little left or
     *  right of the last (owner, 2026-11-23: rows kept, but not lined up straight). The wall and the far portals are cut from the same honeycomb, so
     *  where one ends the other carries on without a seam. */
    /** How far a cell is nudged off the honeycomb, as a share of the spacing (owner, 2026-11-23: scattered, but a little less). */
    static final double JITTER_X = .5, JITTER_Y = .45;
    static java.util.List<double[]> lattice(double s, double xMax, double hMin, double hMax) {
        var cells = new java.util.ArrayList<double[]>();
        double row = s * .866, wider = Math.ceil((xMax - WALL_W) / s + 1e-9) * s;
        for (int j = (int) Math.ceil((hMin + WALL_H) / row - 1e-9); ; j++) {
            double h = -WALL_H + j * row;
            if (h > hMax) break;
            double shift = Math.floorMod(j, 2) * s / 2 + (Math.sin(j * 12.9898) * 43758.5453 % 1) * s * .45;
            double x0 = -WALL_W + shift - wider;
            for (int i = 0; ; i++) {
                double x = x0 + i * s;
                if (x > xMax + 1e-9) break;
                // Not in even rows (owner, 2026-11-23: the film's openings are scattered): each nudged off its cell, the same nudge wherever it is drawn.
                // Hashed on the cell's own column, counted from the wall's first (not this lattice's), so a cell is nudged the same way in the wall
                // and in the far portals and the two never both draw it.
                long col = i - Math.round(wider / s);
                double jx = Math.sin(j * 12.9898 + col * 78.233) * 43758.5453, jy = Math.sin(j * 39.346 + col * 11.135) * 43758.5453;
                jx -= Math.floor(jx); jy -= Math.floor(jy);
                cells.add(new double[]{x + (jx - .5) * s * JITTER_X, h + (jy - .5) * s * JITTER_Y, 0});
            }
        }
        return cells;
    }
    private static long key(double x, double h) { return Math.round(x * 64) * 1_000_003L + Math.round(h * 64); }
    private static final java.util.Map<Integer, double[][]> HALOS = new java.util.concurrent.ConcurrentHashMap<>();
    /** The far portals round the wall (owner, 2026-11-23: no shot may show where the wall ends): a looser honeycomb out to 2.5 times the wall's width
     *  and height, outside the wall's own cells, thinning and fading toward its rim so it melts into the dark. Each {x, h, share of the spread (past
     *  1: it carries the wall's spread on outward, done by B5), alpha}. Never fires. */
    public static double[][] halo(int count) {
        return HALOS.computeIfAbsent(count, n -> {
            double[][] wall = grid(n);
            double s = SPACING.get(n), oh = HOVER - WALL_UP, xMax = 2.5 * WALL_W, hMax = 2.5 * WALL_H;
            var taken = new java.util.HashSet<Long>();
            for (double[] c : wall) taken.add(key(c[0], c[1]));
            var out = new java.util.ArrayList<double[]>();
            for (double[] c : lattice(s, xMax, 3 - WALL_UP, hMax)) {
                double x = c[0], h = c[1];
                if (taken.contains(key(x, h))) continue;
                // Just like the wall's own portals out to 1.6 times its size (owner: at a glance no different), fading only over the outer rim.
                double ex = (Math.abs(x) - WALL_W * 1.6) / (xMax - WALL_W * 1.6), eh = (h - WALL_H * 1.6) / (hMax - WALL_H * 1.6);
                double u = Math.max(0, Math.min(1, Math.max(ex, eh))), fade = 1 - u * u * (3 - 2 * u);
                double keep = Math.sin(x * 12.9898 + h * 78.233) * 43758.5453 % 1;
                if (Math.abs(keep) > .12 + .88 * fade) continue;  // as dense as the wall, thinning out at the rim
                out.add(new double[]{x, h, Math.min(1, Math.hypot(x, h - oh) / REACH), fade});
            }
            return out.toArray(new double[0][]);
        });
    }
    /** A point on the wall's curved surface, {@code x} across and {@code h} above WALL_UP. */
    public static Vec3 wallPoint(Vec3 anchor, float yaw, double x, double h) {
        double depth = Math.sin(x * 4.1 + h * 7.7) * 43758.5453;
        depth -= Math.floor(depth);
        double back = WALL_BACK - x * x / (2 * WALL_CURVE) + (depth - .5) * 3.5;  // some nearer, some further back
        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr), rx = -fz, rz = fx;
        return new Vec3(anchor.x + rx * x - fx * back, anchor.y + WALL_UP + h, anchor.z + rz * x - fz * back);
    }

    /** Home of sword {@code index} in the wall: its honeycomb cell on the gently curved surface. {@code radius} is the target field's, kept for the
     *  callers that iterate a cast's swords. */
    public static Vec3 skySword(Vec3 anchor, float yaw, long seed, int index, int count, double radius) {
        double[] cell = grid(count)[Math.floorMod(index, count)];
        return wallPoint(anchor, yaw, cell[0], cell[1]);
    }

    /** Tick at which the portal of sword {@code index} opens: the spread runs from the caster outward over WAVE..WAVE + SPREAD. */
    public static double skySwordBorn(int index, int count) {
        return WAVE + grid(count)[Math.floorMod(index, count)][2] * SPREAD;
    }

    /** Cumulative share of the shots fired by attack tick t (owner, 2026-11-23: at first one sword and then another, then the whole rain): the rate
     *  starts at 4% of the full rate at A2 and grows with the square of the time to full at FULL_RAIN (owner: the "many" part sooner), then holds
     *  until A6. */
    public static double fallen(double t) {
        if (t <= RAIN_FROM) return 0;
        if (t >= A6) return 1;
        double ramp = FULL_RAIN - RAIN_FROM, flat = A6 - FULL_RAIN, total = ramp * (.04 + .32) + flat;
        double u = Math.min(t, FULL_RAIN) - RAIN_FROM, x = u / ramp, got = ramp * (.04 * x + .32 * x * x * x);
        if (t > FULL_RAIN) got += t - FULL_RAIN;
        return got / total;
    }

    private static final java.util.Map<Integer, int[]> ORDERS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Order the portals fire in: shuffled over the whole wall (a fixed shuffle per wall size), so the rain starts here and there and never runs
     *  in a pattern across it. Shot {@code j} is fired by portal {@code shooter(j, count)}. */
    public static int shooter(int shot, int count) {
        int[] order = ORDERS.computeIfAbsent(count, n -> {
            int[] o = new int[n];
            for (int i = 0; i < n; i++) o[i] = i;
            var rng = new java.util.Random(0x5EED_5A0DL ^ n);
            for (int i = n - 1; i > 0; i--) { int j = rng.nextInt(i + 1), t = o[i]; o[i] = o[j]; o[j] = t; }
            return o;
        });
        return order[Math.floorMod(shot, count)];
    }
    /** The shot portal {@code index} fires as its {@code s}-th (0-based): the inverse of {@link #shooter}. */
    public static int shotOf(int index, int s, int count) {
        int[] inverse = INVERSES.computeIfAbsent(count, n -> {
            int[] inv = new int[n];
            for (int j = 0; j < n; j++) inv[shooter(j, n)] = j;
            return inv;
        });
        return s * count + inverse[Math.floorMod(index, count)];
    }
    private static final java.util.Map<Integer, int[]> INVERSES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Sky swords that fall on attack tick {@code attackAge}; over A2..A6 they add up to {@code count} exactly. */
    public static int volley(int attackAge, int count) {
        return (int) Math.round(count * fallen(attackAge + 1)) - (int) Math.round(count * fallen(attackAge));
    }

    /** Flight time of a falling sword from {@code height} blocks up: 6 blocks a tick, at least 6 ticks. */
    public static int fallTicks(double height) { return Math.max(4, (int) Math.ceil(height / 9)); }

    /** Where the giant sword's tip starts its fall: high above the storm, straight over the point (owner: it comes straight down through the clouds). */
    public static Vec3 finisherFrom(Vec3 caster, Vec3 point) { return point.add(0, 330, 0); }

    /** Where blade {@code k} of 開天 lands (0 the middle on the point, 1 left, 2 right, {@link #FLANK_SIDE} across the line from the caster). */
    public static Vec3 bladePoint(Vec3 caster, Vec3 point, int k) {
        if (k == 0) return point;
        double dx = point.x - caster.x, dz = point.z - caster.z, d = Math.hypot(dx, dz);
        if (d < 1e-6) { dx = 0; dz = 1; d = 1; }
        double side = k == 1 ? -FLANK_SIDE : FLANK_SIDE;
        return point.add(-dz / d * side, 0, dx / d * side);
    }

    /** 0..1 of blade {@code k}'s fall: the middle one over F2..IMPACT, each flank in the 14 ticks before its own impact. */
    public static double bladeDrop(double attackAge, int k) {
        if (k == 0) return finisherDrop(attackAge);
        double u = Math.max(0, Math.min(1, (attackAge - IMPACTS[k] + 14) / 14));
        return u * u * u;
    }

    /** 0..1 of the giant sword's fall over F2..IMPACT: it comes down slowly and then faster and faster (owner, 2026-11-23). */
    public static double finisherDrop(double attackAge) {
        double u = Math.max(0, Math.min(1, (attackAge - F2) / (IMPACT - F2)));
        return u * u * u;
    }

    /** Cells of the 開天 fissure: a trench along caster→point centred on the point, {@code length} long, 9 wide (11 near the centre),
     *  18 deep at the centre tapering to 4 at the ends, its floor jagged by the seed. Never above the point. It runs ACROSS the line from the caster,
     *  along the edge of the blade that made it and through the two flank blades (owner, 2026-11-23: the blade goes in upright, so the split follows it). */
    public static List<BlockPos> fissure(Vec3 caster, Vec3 point, int length, long seed) {
        double fx = point.x - caster.x, fz = point.z - caster.z, d = Math.hypot(fx, fz);
        if (d < 1e-6) { fx = 0; fz = 1; d = 1; }
        double ax = -fz / d, az = fx / d;
        double px = -az, pz = ax, half = length / 2.0;
        int top = (int) Math.floor(point.y);
        var cells = new LinkedHashSet<BlockPos>();
        for (int s = (int) -half; s <= (int) half; s++) {
            double k = Math.abs(s) / half;
            int width = Math.abs(s) < length / 8.0 ? 15 : 11;
            long h = (seed * 31 + s) * 0x9E3779B97F4A7C15L;
            int jag = (int) ((h >>> 61) % 3) - 1;
            // Owner, 2026-11-26: half as deep - the depth was barely seen and its blocks stalled the frame as they were cut.
            int depth = Math.max(8, (int) Math.round(12 + 34 * (1 - k * k)) + jag);  // owner, 2026-11-27: deeper again, dug under the impact frame
            for (int lat = -width; lat <= width; lat++) {
                // One V cut, deepest down the middle (art review, 2026-11-26), not a box with steps at its walls.
                int col = Math.max(1, (int) Math.round(depth * (1 - Math.abs(lat) / (width + 1.0))));
                int x = (int) Math.floor(point.x + ax * s + px * lat), z = (int) Math.floor(point.z + az * s + pz * lat);
                for (int y = 0; y < col; y++) cells.add(new BlockPos(x, top - y, z));
            }
        }
        return new ArrayList<>(cells);
    }
}
