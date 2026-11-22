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

    @Test void sceneStaysUnderBudget() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        Vec3[] eyes = {A.add(0, 21.6, 0), A.add(30, 2, -40), A.add(0, 100, 0)};
        for (Vec3 eye : eyes)
            for (int t = 0; t <= BUILD_TICKS + FINISH_TO + END_TICKS; t += 10) {
                double attack = t < BUILD_TICKS ? -1 : t - BUILD_TICKS;
                var mesh = new SilentGateVisualTest.Mesh();
                int quads = SwordRainDraw.emitScene(mesh, new Matrix4f(), frame(t, attack, 10000), eye, -1, flat, List.of(), 0);
                assertTrue(quads < SwordRainRenderer.QUAD_BUDGET, "t=" + t + ": " + quads);
                assertEquals(quads * 4, mesh.vertices.size());
                for (float[] v : mesh.vertices) assertTrue(Float.isFinite(v[0] + v[1] + v[2]), "finite vertex at t=" + t);
            }
    }

    @Test void skyIsFullBeforeTheCommandAndEmptyAfterTheRain() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        Vec3 eye = A.add(0, 21.6, 0);
        int before = SwordRainDraw.emitScene(new SilentGateVisualTest.Mesh(), new Matrix4f(), frame(BUILD_TICKS, -1, 2000), eye, -1, flat, List.of(), 0);
        int after = SwordRainDraw.emitScene(new SilentGateVisualTest.Mesh(), new Matrix4f(), frame(BUILD_TICKS + F2 + 5, F2 + 5, 2000), eye, -1, flat, List.of(), 0);
        assertTrue(before > 2000, "every sky sword is drawn: " + before);
        assertTrue(after < before / 4, "the sky has emptied: " + after);
    }

    @Test void plantedSwordsCapped() {
        var planted = new ArrayDeque<SwordRainRenderer.Planted>();
        for (int i = 0; i < 1000; i++) SwordRainRenderer.plant(planted, new SwordRainRenderer.Planted(new Vec3(i, 64, 0), new Vec3(0, -1, 0), 4, i));
        assertEquals(SwordRainRenderer.PLANTED_MAX, planted.size());
        assertEquals(1000 - SwordRainRenderer.PLANTED_MAX, planted.peekFirst().tick(), "the oldest went first");
        SwordRainRenderer.expire(planted, 999 + SwordRainRenderer.PLANTED_FADE + 1);
        assertTrue(planted.isEmpty());
        var mesh = new SilentGateVisualTest.Mesh();
        assertEquals(0, SwordRainDraw.emitPlanted(mesh, new Matrix4f(), A, List.of(new SwordRainRenderer.Planted(A, new Vec3(0, -1, 0), 4, 0)), SwordRainRenderer.PLANTED_FADE));
    }

    @Test void giantSwordFallsOntoFinisher() {
        var at = frame(BUILD_TICKS + IMPACT, IMPACT, 4000);
        assertTrue(SwordRainDraw.giantTip(at).distanceTo(POINT) < 1, "tip on the point at impact");
        var high = frame(BUILD_TICKS + F1 + 5, F1 + 5, 4000);
        assertTrue(SwordRainDraw.giantTip(high).y - POINT.y > 200, "high in the sky while it forms");
        var mid = frame(BUILD_TICKS + (F2 + IMPACT) / 2.0, (F2 + IMPACT) / 2.0, 4000);
        assertTrue(SwordRainDraw.giantTip(mid).y < SwordRainDraw.giantTip(high).y, "falling");
    }

    @Test void treasuryFansOutBehindTheCaster() {
        var f = frame(BUILD_TICKS, -1, 4000);
        Vec3 c = SwordRainDraw.caster(f), fw = new Vec3(-Math.sin(0), 0, Math.cos(0));
        var seen = new java.util.HashSet<String>();
        for (int i = 0; i < SwordRainDraw.TREASURY; i++) {
            Vec3 p = SwordRainDraw.treasuryPortal(f, i);
            assertTrue(p.subtract(c).dot(fw) < 0, "behind the caster: " + i);
            assertTrue(p.y > c.y + 2, "above the caster's feet: " + i);
            assertTrue(seen.add(Math.round(p.x) + "," + Math.round(p.y) + "," + Math.round(p.z)), "no two portals in one place: " + i);
        }
    }

    @Test void hitsComeFromEverySide() {
        var octants = new java.util.HashSet<Integer>();
        for (int i = 0; i < 64; i++) {
            Vec3 d = SwordRainDraw.hitDir(new Vec3(3, 64, 40), 1000 + i);
            assertEquals(1, d.length(), 1e-9);
            assertTrue(d.y < -.2 && d.y > -.95, "falls in at an angle: " + d.y);
            octants.add((int) Math.floor((Math.atan2(d.z, d.x) + Math.PI) / (Math.PI / 4)));
        }
        assertTrue(octants.size() >= 7, "all round the target: " + octants);
    }

    @Test void nightFallsAndLifts() {
        assertEquals(0, SwordRainDraw.night(frame(0, -1, 4000)), 1e-9);
        assertEquals(1, SwordRainDraw.night(frame(BUILD_TICKS, -1, 4000)), 1e-9);
        assertEquals(0, SwordRainDraw.night(frame(BUILD_TICKS + FINISH_TO + END_TICKS, FINISH_TO + END_TICKS, 4000)), 1e-9);
    }
}
