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
    public static final int BUILD_TICKS = 150, ATTACK_TICKS = 120, FINISH_FROM = 120, FINISH_TO = 215, END_TICKS = 40;
    /** Blocks the caster rises over B1..B2 and stays at until the end. */
    public static final int HOVER = 20, MAX_TASKS_PER_WORLD = 4;
    /** Build beats (owner's script, 2026-11-22 evening): rising from the ground into an empty sky (B1..B2); arms flung wide, head up, the aura and the great
     *  ring burst at BANG; the portals open in a wave from the caster outward (WAVE..WAVE + 45, shot B3); the swords come out of them and tremble (B4..). */
    public static final int B1 = 0, B2 = 40, B3 = 70, B4 = 105, BANG = 48, WAVE = 58, EMERGE = 28;
    /** Attack beats (ticks after the command): arms thrown down; up from a creature into the falling swords; across the field; close on a creature hit;
     *  the storm gathers over the target. */
    public static final int A1 = 0, A2 = 14, A3 = 44, A4 = 74, A5 = 104, A6 = 118;
    /** Finisher beats: the middle blade falls from above the storm (F1..IMPACT), tears through it (F2), 開天 (F3), lands (F4 = IMPACT). */
    public static final int F1 = 120, F2 = 135, F3 = 141, F4 = 150, IMPACT = 150;
    /** 開天 lands three times (owner, 2026-11-22): the middle blade, then the left, then the right, each with its own impact. */
    public static final int[] IMPACTS = {IMPACT, IMPACT + 18, IMPACT + 36};
    /** Height of the storm over the target, from its base to its top. */
    public static final double CLOUD_BASE = 95, CLOUD_TOP = 120;
    public static final double FLANK_SIDE = 28;
    /** The wall of portals (owner, 2026-11-23, refs 14 and 15: not a canopy overhead but level with the caster): an ellipse WALL_W to either side and
     *  WALL_H up and down round a point WALL_UP above the anchor, WALL_BACK behind the caster, three layers 5 blocks apart, its ends curving forward. */
    public static final double WALL_W = 120, WALL_H = 26, WALL_UP = 30, WALL_BACK = 8, WALL_CURVE = 180;
    private static final double R2_A = 0.7548776662466927, R2_B = 0.5698402909980532;

    private static double smooth(double x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }
    private static double frac(double x) { return x - Math.floor(x); }

    /** Blocks above the anchor: up over B1..B2, held, down over the END ({@code endAge < 0} while not ending). */
    public static double hover(double buildAge, double endAge) {
        double up = HOVER * smooth((buildAge - B1) / (B2 - B1));
        return endAge < 0 ? up : up * (1 - smooth(endAge / END_TICKS));
    }

    /** Fraction of the field radius (0 centre .. 1 rim) of sky sword {@code index}: sqrt of an R2 coordinate, so the disc is covered evenly. */
    private static double radial(int index) { return Math.sqrt(frac(.5 + R2_A * (index + 1))); }

    /** Home of sword {@code index} in the wall: an R2 low-discrepancy point of the ellipse (so any number of swords covers it evenly), on one of three
     *  layers. {@code radius} is the target field's, kept for the callers that iterate a cast's swords. */
    public static Vec3 skySword(Vec3 anchor, float yaw, long seed, int index, int count, double radius) {
        double r = radial(index), a = Math.PI * 2 * frac(.5 + R2_B * (index + 1) + (seed & 1023) / 1024.0);
        double x = Math.cos(a) * r * WALL_W, h = Math.sin(a) * r * WALL_H;
        double back = WALL_BACK + 5 * Math.floorMod(index, 3) - x * x / (2 * WALL_CURVE);
        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr), rx = -fz, rz = fx;
        return new Vec3(anchor.x + rx * x - fx * back, anchor.y + WALL_UP + h, anchor.z + rz * x - fz * back);
    }

    /** Tick at which the portal of sky sword {@code index} opens: a wave from the caster outward over WAVE..WAVE + 45; its sword comes out
     *  {@link #EMERGE} ticks later. */
    public static double skySwordBorn(int index, int count) {
        return WAVE + radial(index) * 45;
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

    /** Where the giant sword starts its fall: 220 blocks straight above the point, above the storm (owner: it comes straight down through the clouds). */
    public static Vec3 finisherFrom(Vec3 caster, Vec3 point) { return point.add(0, 220, 0); }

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

    /** 0..1 of the giant sword's fall over F1..IMPACT: slow at first, hard at the end. */
    public static double finisherDrop(double attackAge) {
        double u = Math.max(0, Math.min(1, (attackAge - F1) / (IMPACT - F1)));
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
