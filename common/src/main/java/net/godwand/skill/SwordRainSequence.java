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
    public static final int BUILD_TICKS = 120, ATTACK_TICKS = 130, FINISH_FROM = 130, FINISH_TO = 240, END_TICKS = 40;
    /** Blocks the caster rises in B2 and stays at until the end. */
    public static final int HOVER = 20, MAX_TASKS_PER_WORLD = 4;
    /** Build beats (storyboard v1): hand seal, rise and dial, vortex of master swords, wall of swords, the whole field takes aim. */
    public static final int B1 = 0, B2 = 20, B3 = 45, B4 = 75, B5 = 95;
    /** The summon (owner, 2026-11-22: "one bang that calls the whole sword formation"): dial and every sky sword appear at once. */
    public static final int BANG = B2;
    /** Attack beats (ticks after the command): command, rain from below, low track, target close-up, impact wave, streams gather. */
    public static final int A1 = 0, A2 = 12, A3 = 40, A4 = 65, A5 = 85, A6 = 110;
    /** Finisher beats (ticks after the command): giant sword forms, wide fall, 開天 frame, impact. */
    public static final int F1 = 130, F2 = 150, F3 = 165, F4 = 180, IMPACT = 180;
    /** 開天 lands three times (owner, 2026-11-22): the middle blade, then the left, then the right, each with its own impact. */
    public static final int[] IMPACTS = {IMPACT, IMPACT + 12, IMPACT + 24};
    public static final double FLANK_SIDE = 28;
    /** Heights of the sky tiers above the anchor. */
    public static final double[] TIER_HEIGHTS = {70, 82, 94, 106, 118};
    private static final double R2_A = 0.7548776662466927, R2_B = 0.5698402909980532;

    private static double smooth(double x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }
    private static double frac(double x) { return x - Math.floor(x); }

    /** Blocks above the anchor: up over B2..B3, held, down over the END ({@code endAge < 0} while not ending). */
    public static double hover(double buildAge, double endAge) {
        double up = HOVER * smooth((buildAge - B2) / 15);
        return endAge < 0 ? up : up * (1 - smooth(endAge / END_TICKS));
    }

    /** Fraction of the field radius (0 centre .. 1 rim) of sky sword {@code index}: sqrt of an R2 coordinate, so the disc is covered evenly. */
    private static double radial(int index) { return Math.sqrt(frac(.5 + R2_A * (index + 1))); }

    /** Home of sky sword {@code index}: an R2 low-discrepancy point of the disc of {@code radius} round the anchor, on one of five tiers. */
    public static Vec3 skySword(Vec3 anchor, float yaw, long seed, int index, int count, double radius) {
        double r = radius * radial(index);
        double a = Math.PI * 2 * frac(.5 + R2_B * (index + 1) + (seed & 1023) / 1024.0) + Math.toRadians(yaw);
        return new Vec3(anchor.x + Math.cos(a) * r, anchor.y + TIER_HEIGHTS[Math.floorMod(index, TIER_HEIGHTS.length)], anchor.z + Math.sin(a) * r);
    }

    /** Tick (within B4..B5 + 40) at which sky sword {@code index} appears: a wave from the centre outward. */
    public static double skySwordBorn(int index, int count) {
        return BANG + radial(index) * 6;
    }

    /** 0 (lying level) .. 1 (point down) for the sword at {@code home}: a ripple from the centre out to 256 blocks over B5..B5 + 70, each sword turning in 25 ticks. */
    public static double aimTurn(Vec3 home, Vec3 anchor, double buildAge) {
        double d = Math.min(256, Math.hypot(home.x - anchor.x, home.z - anchor.z));
        return smooth((buildAge - B5 - d / 256 * 12) / 8);
    }

    /** Cumulative fraction of the sky that has fallen by attack tick t: density rises from .3 at A2 to 1 at A5 and stays until A6. */
    public static double fallen(double t) {
        if (t <= A2) return 0;
        if (t >= A6) return 1;
        double ramp = A5 - A2, flat = A6 - A5, total = ramp * .65 + flat;
        double s = Math.min(t, A5) - A2, got = .3 * s + .35 * s * s / ramp;
        if (t > A5) got += t - A5;
        return got / total;
    }

    /** Sky swords that fall on attack tick {@code attackAge}; over A2..A6 they add up to {@code count} exactly. */
    public static int volley(int attackAge, int count) {
        return (int) Math.round(count * fallen(attackAge + 1)) - (int) Math.round(count * fallen(attackAge));
    }

    /** Flight time of a falling sword from {@code height} blocks up: 6 blocks a tick, at least 6 ticks. */
    public static int fallTicks(double height) { return Math.max(4, (int) Math.ceil(height / 9)); }

    /** Where the giant sword starts its fall: 220 blocks above the point, 60 back toward the caster so it comes down leaning over them. */
    public static Vec3 finisherFrom(Vec3 caster, Vec3 point) {
        double dx = caster.x - point.x, dz = caster.z - point.z, d = Math.hypot(dx, dz);
        if (d < 1e-6) { dx = 0; dz = -1; d = 1; }
        return point.add(dx / d * 60, 220, dz / d * 60);
    }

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

    /** 0..1 of the giant sword's fall over F2..IMPACT: slow at first, hard at the end. */
    public static double finisherDrop(double attackAge) {
        double u = Math.max(0, Math.min(1, (attackAge - F2) / (IMPACT - F2)));
        return u * u * u;
    }

    /** Cells of the 開天 fissure: a trench along caster→point centred on the point, {@code length} long, 5 wide (7 near the centre),
     *  12 deep at the centre tapering to 3 at the ends, its floor jagged by the seed. Never above the point. */
    public static List<BlockPos> fissure(Vec3 caster, Vec3 point, int length, long seed) {
        double ax = point.x - caster.x, az = point.z - caster.z, d = Math.hypot(ax, az);
        if (d < 1e-6) { ax = 0; az = 1; d = 1; }
        ax /= d; az /= d;
        double px = -az, pz = ax, half = length / 2.0;
        int top = (int) Math.floor(point.y);
        var cells = new LinkedHashSet<BlockPos>();
        for (int s = (int) -half; s <= (int) half; s++) {
            double k = Math.abs(s) / half;
            int width = Math.abs(s) < length / 8.0 ? 3 : 2;
            long h = (seed * 31 + s) * 0x9E3779B97F4A7C15L;
            int jag = (int) ((h >>> 61) % 3) - 1;
            int depth = Math.max(2, (int) Math.round(3 + 9 * (1 - k * k)) + jag);
            for (int lat = -width; lat <= width; lat++) {
                int col = Math.abs(lat) == width ? depth / 2 : depth;
                int x = (int) Math.floor(point.x + ax * s + px * lat), z = (int) Math.floor(point.z + az * s + pz * lat);
                for (int y = 0; y < col; y++) cells.add(new BlockPos(x, top - y, z));
            }
        }
        return new ArrayList<>(cells);
    }
}
