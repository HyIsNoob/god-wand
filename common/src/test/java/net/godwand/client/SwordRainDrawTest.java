package net.godwand.client;

import net.godwand.skill.SwordRainSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;

import static net.godwand.skill.SwordRainSequence.*;
import static org.junit.jupiter.api.Assertions.*;

class SwordRainDrawTest {
    private static final Vec3 A = new Vec3(0, 64, 0), POINT = new Vec3(10, 64, 40);

    static SwordRainRenderer.Frame frame(double age, double attackAge, int sky) {
        return new SwordRainRenderer.Frame(1, 100, attackAge < 0 ? 0 : 2, age, attackAge, A, 0f, 7L, sky, 160, POINT, -1);
    }

    @Test void swordsStopOnTheFirstLandTheirLineMeets() {
        // A hill in the way: the line enters its top at x = 25, long before it would reach the plain beyond.
        SwordRainDraw.Ground hill = (x, z) -> x >= 20 && x < 30 ? 25 : 0;
        Vec3 rain = new Vec3(1, -1, 0).normalize();
        assertEquals(25, SwordRainDraw.landing(new Vec3(0, 50, 0), rain, hill, 0), .2);
        // Over a valley: on down past the cast's own height to the valley floor.
        assertEquals(-40, SwordRainDraw.landing(new Vec3(0, 50, 0), rain, (x, z) -> -40, 0), .2);
        // Unloaded land (no height) is passed over, not stopped on.
        assertEquals(5, SwordRainDraw.landing(new Vec3(0, 50, 0), rain, (x, z) -> x < 40 ? Double.NaN : 5, 0), .2);
        // No loaded land on its line at all: it flies on down out of sight, never stopping at the cast's height in the air.
        assertEquals(-SwordRainDraw.UNSEEN_DROP, SwordRainDraw.landing(new Vec3(0, 50, 0), rain, (x, z) -> Double.NaN, 0), 1e-9);
    }

    @Test void interleavedCastersReuseTheirOwnTerrainIntersections() {
        var first = new SwordRainRenderer.Frame(121, 917, 2, 300, 80, A, 0, 7, 500, 160, POINT, -1);
        var second = new SwordRainRenderer.Frame(122, 917, 2, 300, 80, A, 0, 11, 500, 160, POINT, -1);
        var queries = new java.util.concurrent.atomic.AtomicInteger();
        SwordRainDraw.Ground ground = (x, z) -> {
            queries.incrementAndGet();
            return x < 10 ? 52 : 60;
        };
        var rain = new Vec3(0, -1, 0);
        var left = new Vec3(0, 95, 0);
        var right = new Vec3(20, 95, 0);

        double landA = SwordRainDraw.landingOf(first, 0, left, rain, ground);
        double landB = SwordRainDraw.landingOf(second, 0, right, rain, ground);
        int afterFirstPass = queries.get();

        assertEquals(52, landA, .2);
        assertEquals(60, landB, .2);
        assertEquals(landA, SwordRainDraw.landingOf(first, 0, left, rain, ground));
        assertEquals(landB, SwordRainDraw.landingOf(second, 0, right, rain, ground));
        assertEquals(afterFirstPass, queries.get(), "Switching caster across render passes must not recalculate landings");
    }

    @Test void eachBlowHoldsThePictureThenCatchesUp() {
        assertEquals(IMPACTS[0] - 5, SwordRainDraw.hitStop(IMPACTS[0] - 5), 1e-9, "true time before the blow");
        assertTrue(SwordRainDraw.hitStop(IMPACTS[0] + 3) - IMPACTS[0] < .5, "all but frozen just after it");
        assertEquals(IMPACTS[0] + 8, SwordRainDraw.hitStop(IMPACTS[0] + 8), 1e-9, "caught up again");
        double last = -1;
        for (double c = IMPACTS[0] - 2; c < IMPACTS[0] + 10; c += .25) { double v = SwordRainDraw.hitStop(c); assertTrue(v >= last - 1e-9, "never runs back"); last = v; }
    }

    @Test void sceneStaysUnderBudget() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        Vec3[] eyes = {A.add(0, 21.6, 0), A.add(30, 2, -40), A.add(0, 100, 0)};
        for (Vec3 eye : eyes)
            for (int t = 0; t <= BUILD_TICKS + FINISH_TO + END_TICKS; t += 10) {
                double attack = t < BUILD_TICKS ? -1 : t - BUILD_TICKS;
                // Each pass (body, glow, swords, clouds) is its own draw with its own budget, as in the renderer.
                for (int layer = 0; layer <= 4; layer++) {
                    var mesh = new SilentGateVisualTest.Mesh();
                    int quads = SwordRainDraw.emitScene(mesh, new Matrix4f(), frame(t, attack, 2500), eye, layer, flat, List.of(), 0);
                    assertTrue(quads < SwordRainRenderer.budget(layer), "t=" + t + " layer " + layer + ": " + quads);
                    assertEquals(quads * 4, mesh.vertices.size());
                    for (float[] v : mesh.vertices) assertTrue(Float.isFinite(v[0] + v[1] + v[2]), "finite vertex at t=" + t);
                }
            }
    }

    @Test void skyIsFullBeforeTheCommandAndEmptyAfterTheRain() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        Vec3 eye = A.add(0, 21.6, 0);
        int before = SwordRainDraw.emitScene(new SilentGateVisualTest.Mesh(), new Matrix4f(), frame(BUILD_TICKS, -1, 2000), eye, -1, flat, List.of(), 0);
        int after = SwordRainDraw.emitScene(new SilentGateVisualTest.Mesh(), new Matrix4f(), frame(BUILD_TICKS + F2 + 28, F2 + 28, 2000), eye, -1, flat, List.of(), 0);
        assertTrue(before > 2000, "every sky sword is drawn: " + before);
        assertTrue(after < before / 4, "the sky has emptied: " + after);
    }

    @Test void plantedSwordsCapped() {
        var planted = new ArrayDeque<SwordRainRenderer.Planted>();
        for (int i = 0; i < 2000; i++) SwordRainRenderer.plant(planted, new SwordRainRenderer.Planted(new Vec3(i, 64, 0), new Vec3(0, -1, 0), 4, i));
        assertEquals(SwordRainRenderer.PLANTED_MAX, planted.size());
        assertEquals(2000 - SwordRainRenderer.PLANTED_MAX, planted.peekFirst().tick(), "the oldest went first");
        SwordRainRenderer.expire(planted, 1999 + SwordRainRenderer.PLANTED_FADE + 25);
        assertTrue(planted.isEmpty());
        var mesh = new SilentGateVisualTest.Mesh();
        assertEquals(0, SwordRainDraw.emitPlanted(mesh, new Matrix4f(), A, List.of(new SwordRainRenderer.Planted(A, new Vec3(0, -1, 0), 4, 0)), SwordRainRenderer.PLANTED_FADE + 25));
    }

    @Test void giantSwordFallsOntoFinisher() {
        var at = frame(BUILD_TICKS + IMPACT, IMPACT, 4000);
        assertTrue(SwordRainDraw.giantTip(at).distanceTo(POINT) < 1, "tip on the point at impact");
        var high = frame(BUILD_TICKS + F1 + 5, F1 + 5, 4000);
        assertTrue(SwordRainDraw.giantTip(high).y - POINT.y > 200, "high in the sky while it forms");
        var mid = frame(BUILD_TICKS + (F2 + IMPACT) / 2.0, (F2 + IMPACT) / 2.0, 4000);
        assertTrue(SwordRainDraw.giantTip(mid).y < SwordRainDraw.giantTip(high).y, "falling");
    }

    @Test void hitsComeAlongTheWallsLine() {
        Vec3 straight = SwordRainDraw.straight(30f);
        double spread = 0;
        for (int i = 0; i < 64; i++) {
            Vec3 d = SwordRainDraw.hitDir(new Vec3(3, 64, 40), 1000 + i, 30f);
            assertEquals(1, d.length(), 1e-9);
            assertTrue(d.dot(straight) > .9, "along the portal's line, a little off it");
            spread = Math.max(spread, 1 - d.dot(straight));
        }
        assertTrue(spread > .005, "not all on one line");
    }

    @Test void nightFallsAndLifts() {
        assertEquals(0, SwordRainDraw.night(frame(0, -1, 4000)), 1e-9);
        assertEquals(1, SwordRainDraw.night(frame(BUILD_TICKS, -1, 4000)), 1e-9);
        assertEquals(0, SwordRainDraw.night(frame(BUILD_TICKS + FINISH_TO + END_TICKS, FINISH_TO + END_TICKS, 4000)), 1e-9);
    }
}
