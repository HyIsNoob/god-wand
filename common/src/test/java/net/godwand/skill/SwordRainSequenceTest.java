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

    @Test void skySwordsCoverDiscWithoutDuplicates() {
        int n = 4000; double radius = 160;
        var tiers = new java.util.HashMap<Double, List<Vec3>>();
        for (int i = 0; i < n; i++) {
            Vec3 p = skySword(A, 30f, 7L, i, n, radius);
            assertTrue(Math.hypot(p.x - A.x, p.z - A.z) <= radius + 1e-6, "inside the field");
            double h = p.y - A.y;
            assertTrue(java.util.Arrays.stream(TIER_HEIGHTS).anyMatch(t -> Math.abs(t - h) < 1e-9), "on a tier: " + h);
            tiers.computeIfAbsent(h, k -> new java.util.ArrayList<>()).add(p);
        }
        for (var tier : tiers.values())
            for (int i = 0; i < tier.size(); i++) for (int j = i + 1; j < tier.size(); j++)
                assertTrue(Math.hypot(tier.get(i).x - tier.get(j).x, tier.get(i).z - tier.get(j).z) >= 1.0, "swords on one tier never overlap");
    }

    @Test void skySwordBornInsideB4toB5() {
        double inner = Double.MAX_VALUE, outer = 0;
        for (int i = 0; i < 4000; i++) {
            double b = skySwordBorn(i, 4000);
            assertTrue(b >= BANG && b <= BANG + 8, "born at the summon " + b);
        }
        // the wave runs outward: the sword nearest the centre is born before the farthest one
        int near = 0, far = 0; double dn = 1e9, df = -1;
        for (int i = 0; i < 4000; i++) { double d = skySword(A, 0, 1, i, 4000, 160).subtract(A).horizontalDistance(); if (d < dn) { dn = d; near = i; } if (d > df) { df = d; far = i; } }
        assertTrue(skySwordBorn(near, 4000) < skySwordBorn(far, 4000));
    }

    @Test void aimTurnRipplesOutward() {
        Vec3 centre = A.add(1, 90, 0), edge = A.add(150, 90, 0);
        double t = B5 + 6;
        assertTrue(aimTurn(centre, A, t) > aimTurn(edge, A, t));
        assertEquals(0, aimTurn(centre, A, B5 - 1));
        for (double r = 0; r <= 256; r += 16) assertEquals(1, aimTurn(A.add(r, 90, 0), A, BUILD_TICKS), 1e-9);
    }

    @Test void volleyEmptiesSkyByA6() {
        for (int count : new int[]{500, 4000, 10000}) {
            int sum = 0;
            for (int t = 0; t < ATTACK_TICKS + 40; t++) {
                int v = volley(t, count);
                assertTrue(v >= 0);
                if (t < A2 || t >= A6) assertEquals(0, v, "t=" + t);
                sum += v;
            }
            assertEquals(count, sum);
        }
        assertTrue(volley(A5, 4000) > volley(A2, 4000), "the rain thickens");
    }

    @Test void hoverUpAndDown() {
        assertEquals(0, hover(0, -1), 1e-9);
        assertEquals(HOVER, hover(B3, -1), 1e-9);
        assertEquals(HOVER, hover(BUILD_TICKS + 500, -1), 1e-9);
        assertEquals(0, hover(BUILD_TICKS, END_TICKS), 1e-9);
        assertTrue(hover(BUILD_TICKS, END_TICKS / 2.0) > 0);
    }

    @Test void fallTicksGrowWithHeight() {
        assertEquals(4, fallTicks(1));
        assertTrue(fallTicks(120) > fallTicks(60));
    }

    @Test void finisherFallsFromHighAboveTowardThePoint() {
        Vec3 caster = new Vec3(0, 64, 0), point = new Vec3(0, 64, 40);
        Vec3 from = finisherFrom(caster, point);
        assertTrue(from.y - point.y >= 200);
        assertTrue(from.z < point.z, "leans back toward the caster");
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
        assertEquals(0, bladeDrop(F2, 0), 1e-9);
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
            assertTrue(Math.abs(c.getZ() + .5 - point.z) <= 33, "within the length");
            assertTrue(Math.abs(c.getX() + .5 - point.x) <= 4, "a narrow trench");
            if (c.getX() == 0 && c.getZ() == 40) centreDepth = Math.max(centreDepth, 71 - c.getY());
            if (c.getX() == 0 && c.getZ() == 40 + 31) endDepth = Math.max(endDepth, 71 - c.getY());
        }
        assertTrue(centreDepth >= 11, "deep at the centre: " + centreDepth);
        assertTrue(endDepth >= 2 && endDepth < centreDepth, "shallow at the end: " + endDepth);
    }
}
