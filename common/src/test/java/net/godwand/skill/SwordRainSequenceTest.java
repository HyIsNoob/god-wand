package net.godwand.skill;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static net.godwand.skill.SwordRainSequence.*;
import static org.junit.jupiter.api.Assertions.*;

class SwordRainSequenceTest {
    private static final Vec3 A = new Vec3(10, 64, -5);

    @Test void beatsInOrder() {
        int[] build = {B1, B2, B3, B4, B5, BUILD_TICKS};
        for (int i = 1; i < build.length; i++) assertTrue(build[i - 1] < build[i]);
        int[] attack = {A1, A2, A3, A4, A5, A6, ATTACK_TICKS};
        for (int i = 1; i < attack.length; i++) assertTrue(attack[i - 1] < attack[i]);
        assertEquals(ATTACK_TICKS, F1);
        int[] fin = {F1, F2, F3, F4, FINISH_TO};
        for (int i = 1; i < fin.length; i++) assertTrue(fin[i - 1] < fin[i]);
        assertEquals(ATTACK_TICKS, FINISH_FROM);
        assertTrue(IMPACT > F3 && IMPACT <= F4);
    }

    @Test void wallStandsLevelWithTheCasterAndBehindThem() {
        int n = 4000;
        double lo = 1e9, hi = -1e9, left = 1e9, right = -1e9;
        Vec3 fw = new Vec3(0, 0, 1);   // yaw 0 faces +Z
        var layers = new java.util.HashMap<Integer, List<Vec3>>();
        for (int i = 0; i < n; i++) {
            Vec3 p = skySword(A, 0f, 7L, i, n, 160);
            double h = p.y - A.y;
            assertTrue(h >= WALL_UP - WALL_H - 2 && h <= WALL_UP + WALL_H + 2, "level with the caster, above the ground: " + h);  // cells are nudged off the honeycomb
            assertTrue(h > 2, "never in the ground");
            lo = Math.min(lo, h); hi = Math.max(hi, h); left = Math.min(left, p.x); right = Math.max(right, p.x);
            if (Math.abs(p.x - A.x) < 40) assertTrue(p.subtract(A).dot(fw) < 0, "behind the caster: " + i);
            layers.computeIfAbsent(i % 3, k -> new java.util.ArrayList<>()).add(p);
        }
        assertTrue(right - left > 1.9 * WALL_W, "a wide wall: " + (right - left));
        assertTrue(lo < HOVER && hi > HOVER + 20, "round the caster's height");
        // Near one curved surface (each pushed a little nearer or further), scattered but never on top of one another.
        var all = new java.util.ArrayList<Vec3>();
        layers.values().forEach(all::addAll);
        for (Vec3 p : all) { double x = p.x - A.x; assertEquals(WALL_BACK - x * x / (2 * WALL_CURVE), -(p.z - A.z), 3.01, "near the curved surface"); }
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++)
            assertTrue(all.get(i).distanceTo(all.get(j)) >= .05, "no two in the same place");
    }

    @Test void skySwordBornInsideB4toB5() {
        double inner = Double.MAX_VALUE, outer = 0;
        for (int i = 0; i < 4000; i++) {
            double b = skySwordBorn(i, 4000);
            assertTrue(b >= WAVE && b <= WAVE + SPREAD && b + EMERGE + EMERGE_TICKS <= BUILD_TICKS, "born in the spread " + b);
        }
        // the wave runs outward: the sword nearest the centre is born before the farthest one
        int near = 0, far = 0; double dn = 1e9, df = -1;
        for (int i = 0; i < 4000; i++) { double d = skySword(A, 0, 1, i, 4000, 160).subtract(A).horizontalDistance(); if (d < dn) { dn = d; near = i; } if (d > df) { df = d; far = i; } }
        assertTrue(skySwordBorn(near, 4000) < skySwordBorn(far, 4000));
    }

    @Test void volleyEmptiesSkyByA6() {
        for (int count : new int[]{500, 4000, 10000}) {
            int sum = 0;
            for (int t = 0; t < ATTACK_TICKS + 40; t++) {
                int v = volley(t, count);
                assertTrue(v >= 0);
                if (t < RAIN_FROM || t >= A6) assertEquals(0, v, "t=" + t);
                sum += v;
            }
            assertEquals(count, sum);
        }
        assertTrue(volley(A5, 4000) > volley(RAIN_FROM, 4000), "the rain thickens");
    }

    @Test void firingStartsThinAndIsShuffled() {
        int n = 6000;
        assertTrue(volley(RAIN_FROM + 2, n * SHOTS) < volley(FULL_RAIN, n * SHOTS) / 10, "one sword and then another at first, the whole rain later");
        assertTrue(FULL_RAIN < A2, "the whole rain soon after, while the first shot still holds");
        var seen = new java.util.HashSet<Integer>();
        for (int j = 0; j < n; j++) seen.add(shooter(j, n));
        assertEquals(n, seen.size(), "every portal fires");
        for (int i = 0; i < n; i += 97) for (int s = 0; s < SHOTS; s++) assertEquals(i, shooter(shotOf(i, s, n), n));
        int jumps = 0;
        for (int j = 1; j < 200; j++) if (Math.abs(shooter(j, n) - shooter(j - 1, n)) > 50) jumps++;
        assertTrue(jumps > 150, "consecutive shots are far apart on the wall, not a sweep");
    }

    @Test void hoverUpAndDown() {
        assertEquals(0, hover(0, -1), 1e-9);
        assertEquals(HOVER, hover(B3, -1), 1e-9);
        assertEquals(0, hover(JUMP - .01, -1), 1e-9, "on the ground until the jump");
        assertEquals(HOVER, hover(JUMP, -1), 1e-9, "and up in an instant");
        assertEquals(HOVER, hover(BUILD_TICKS + 500, -1), 1e-9);
        assertEquals(0, hover(BUILD_TICKS, 0), 1e-9, "put straight down at the drop, no slow fall");
        assertTrue(DROP_AT < FINISH_TO, "before the glide home ends");
    }

    @Test void fallTicksGrowWithHeight() {
        assertEquals(4, fallTicks(1));
        assertTrue(fallTicks(120) > fallTicks(60));
    }

    @Test void finisherFallsFromHighAboveTowardThePoint() {
        Vec3 caster = new Vec3(0, 64, 0), point = new Vec3(0, 64, 40);
        Vec3 from = finisherFrom(caster, point);
        assertTrue(from.y - point.y >= 200);
        assertEquals(point.x, from.x, 1e-9); assertEquals(point.z, from.z, 1e-9);
        assertEquals(0, finisherDrop(F2), 1e-9);
        assertEquals(1, finisherDrop(IMPACT), 1e-9);
        assertTrue(finisherDrop((F2 + IMPACT) / 2.0) < .5, "slow start, hard end");
    }

    @Test void threeBladesLandInTurn() {
        Vec3 caster = new Vec3(0, 64, 0), point = new Vec3(0, 64, 40);
        assertEquals(point, bladePoint(caster, point, 0));
        assertEquals(FLANK_SIDE, bladePoint(caster, point, 1).distanceTo(point), 1e-9);
        assertEquals(2 * FLANK_SIDE, bladePoint(caster, point, 1).distanceTo(bladePoint(caster, point, 2)), 1e-9);
        assertTrue(IMPACTS[0] < IMPACTS[1] && IMPACTS[1] < IMPACTS[2] && IMPACTS[2] < FINISH_TO);
        for (int k = 0; k < 3; k++) assertEquals(1, bladeDrop(IMPACTS[k], k), 1e-9);
        assertEquals(0, bladeDrop(F1, 0), 1e-9);
        for (int k = 1; k < 3; k++) assertEquals(0, bladeDrop(IMPACTS[k] - 15, k), 1e-9);
    }

    @Test void fissureShape() {
        Vec3 caster = new Vec3(0, 70, 0), point = new Vec3(0.5, 70, 40.5);
        List<BlockPos> cells = fissure(caster, point, 64, 3L);
        assertEquals(cells, fissure(caster, point, 64, 3L), "deterministic");
        assertEquals(cells.size(), new HashSet<>(cells).size(), "no duplicates");
        int centreDepth = 0, endDepth = 0;
        for (BlockPos c : cells) {
            assertTrue(c.getY() <= 70, "never above the point");
            assertTrue(Math.abs(c.getX() + .5 - point.x) <= 34, "within the length, across the line from the caster");
            assertTrue(Math.abs(c.getZ() + .5 - point.z) <= 16, "a trench, not a pit");
            if (c.getX() == 0 && c.getZ() == 40) centreDepth = Math.max(centreDepth, 71 - c.getY());
            if (c.getZ() == 40 && Math.abs(c.getX() - 31) <= 1) endDepth = Math.max(endDepth, 71 - c.getY());
        }
        assertTrue(centreDepth >= 44, "deep at the centre: " + centreDepth);
        assertTrue(endDepth >= 2 && endDepth < centreDepth, "shallow at the end: " + endDepth);
    }

    @Test void haloSurroundsTheWallAndIsOpenByB5() {
        double[][] h = halo(6000);
        assertTrue(h.length > 2000 && h.length < 30000, "halo size " + h.length);
        double xMax = 0, hMax = 0;
        for (double[] c : h) {
            assertTrue(WAVE + c[2] * SPREAD <= B5, "open before the last build shot");
            assertTrue(c[3] >= 0 && c[3] <= 1, "alpha");
            xMax = Math.max(xMax, Math.abs(c[0])); hMax = Math.max(hMax, c[1]);
        }
        assertTrue(xMax > 2 * WALL_W && hMax > 2 * WALL_H, "reaches far past the wall");
    }

    @Test void cracksRunOutAndShallow() {
        var cols = cracks(new Vec3(0, 64, 0), 12, 60, 3);
        assertTrue(cols.size() > 500, "a lot of broken ground: " + cols.size());
        int nearDeep = 0, farDeep = 0;
        for (int[] c : cols) {
            double r = Math.hypot(c[0], c[1]);
            assertTrue(r < 62, "within the length");
            if (r < 10) nearDeep = Math.max(nearDeep, c[2]);
            if (r > 45) farDeep = Math.max(farDeep, c[2]);
        }
        assertTrue(nearDeep >= 7 && farDeep <= 3, "deep by the blade, shallow far out: " + nearDeep + " / " + farDeep);
    }

    @Test void farPortalsNeverDoubleTheWall() {
        int n = 1800;
        double[][] wall = grid(n);
        double[][] far = halo(n);
        double minSq = Double.MAX_VALUE;
        for (double[] h : far) for (double[] w : wall) minSq = Math.min(minSq, (h[0] - w[0]) * (h[0] - w[0]) + (h[1] - w[1]) * (h[1] - w[1]));
        assertTrue(Math.sqrt(minSq) > .3, "a far portal on top of a wall portal: " + Math.sqrt(minSq));
    }
}
