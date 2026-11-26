package net.godwand.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static net.godwand.skill.SwordRainSequence.*;
import static org.junit.jupiter.api.Assertions.*;

class SwordRainCinematicTest {
    private static final Vec3 A = new Vec3(0, 64, 0), POINT = new Vec3(10, 64, 40);

    private static SwordRainRenderer.Frame frame(int phase, double age, double attack) {
        return new SwordRainRenderer.Frame(1, 100, phase, age, attack, A, 30f, 7L, 4000, 160, POINT, -1);
    }

    @Test void shotsTileTheTimeline() {
        var build = SwordRainCinematic.BUILD;
        assertEquals(0, build.get(0).t0());
        assertEquals(BUILD_TICKS, build.get(build.size() - 1).t1());
        for (int i = 1; i < build.size(); i++) assertEquals(build.get(i - 1).t1(), build.get(i).t0(), build.get(i).name());
        assertTrue(build.get(0).name().startsWith("B1") && build.get(build.size() - 1).name().startsWith("B5"));
        assertTrue(build.stream().noneMatch(c -> c.name().contains("skim")), "the skim is gone");
        var attack = SwordRainCinematic.ATTACK;
        assertEquals(0, attack.get(0).t0());
        assertEquals(FINISH_TO, attack.get(attack.size() - 1).t1());
        for (int i = 1; i < attack.size(); i++) assertEquals(attack.get(i - 1).t1(), attack.get(i).t0(), attack.get(i).name());
        assertTrue(attack.get(0).name().startsWith("A1") && attack.get(attack.size() - 1).name().startsWith("F5b"));
    }

    @Test void cameraIsFiniteEverywhere() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        for (double t = 0; t < BUILD_TICKS; t += .5) check(SwordRainCinematic.cameraFor(frame(0, t, -1), flat), t);
        for (double c = 0; c < FINISH_TO; c += .5) check(SwordRainCinematic.cameraFor(frame(2, BUILD_TICKS + 40 + c, c), flat), c);
    }
    private static void check(AtomicCinematic.Pose p, double t) {
        assertNotNull(p, "directed at " + t);
        assertTrue(Double.isFinite(p.position().x + p.position().y + p.position().z) && Float.isFinite(p.yaw()) && Float.isFinite(p.pitch()), "finite at " + t);
        assertTrue(p.position().y >= A.y - 2, "never under the ground at " + t);
    }

    @Test void waitAndEndGiveTheViewBack() {
        SwordRainDraw.Ground flat = (x, z) -> 64;
        assertNull(SwordRainCinematic.cameraFor(frame(1, BUILD_TICKS + 20, -1), flat));
        assertNull(SwordRainCinematic.cameraFor(frame(3, BUILD_TICKS + 500, FINISH_TO + 5), flat));
    }

    @Test void kaitianOnlyForTheCasterWithImpactFrames() {
        double mid = (SwordRainCinematic.KAITIAN_FROM + SwordRainCinematic.KAITIAN_TO) / 2.0;
        var f = frame(2, BUILD_TICKS + mid, mid);
        assertTrue(SwordRainCinematic.kaitian(f, true, true) > .9);
        assertEquals(0, SwordRainCinematic.kaitian(f, false, true));
        assertEquals(0, SwordRainCinematic.kaitian(f, true, false));
        assertEquals(0, SwordRainCinematic.kaitian(frame(2, BUILD_TICKS + 100, 100), true, true));
        assertTrue(SwordRainCinematic.KAITIAN_TO <= IMPACT + 4 && SwordRainCinematic.KAITIAN_FROM >= F3, "just before the blade lands");
    }

    @Test void barsStayInBoundsAndBiteOnTheBlows() {
        for (int t = 0; t < BUILD_TICKS + FINISH_TO + END_TICKS; t++) {
            double attack = t < BUILD_TICKS ? -1 : t - BUILD_TICKS;
            double b = SwordRainCinematic.bars(SwordRainDrawTest.frame(t, attack, 6000));
            org.junit.jupiter.api.Assertions.assertTrue(b >= 0 && b <= .24, "t=" + t + " bar " + b);
        }
        double calm = SwordRainCinematic.bars(SwordRainDrawTest.frame(500, IMPACT - 3, 6000)), bite = SwordRainCinematic.bars(SwordRainDrawTest.frame(500, IMPACT + 2, 6000));
        org.junit.jupiter.api.Assertions.assertTrue(bite > calm + .04, "the blow bites in: " + calm + " -> " + bite);
    }

    @Test void aCameraInsideAHillGoesOnToOpenAirAlongItsSight() {
        java.util.function.Predicate<Vec3> hill = q -> q.x >= 0 && q.x < 10 && q.y < 64;
        Vec3 east = new Vec3(1, 0, 0);
        assertEquals(0, SwordRainCinematic.pushThrough(new Vec3(-5, 62, 0), east, 48, hill), "in the open it stays where the shot put it");
        double s = SwordRainCinematic.pushThrough(new Vec3(3, 62, 0), east, 48, hill);
        assertTrue(s > 7 && s < 8.5, "out the far side of the hill: " + s);
        assertEquals(20, SwordRainCinematic.pushThrough(new Vec3(3, 62, 0), east, 20, q -> true), 1e-9, "buried all the way: as close to the subject as the shot allows");
        // Never on past what it looks at, even if the open air lies beyond it.
        assertTrue(SwordRainCinematic.pushThrough(new Vec3(3, 62, 0), east, 5, hill) <= 5, "stops short of the subject");
        // A pocket of air inside the hill is not out of it.
        java.util.function.Predicate<Vec3> pocket = q -> hill.test(q) && !(q.x >= 5 && q.x < 7);
        assertTrue(SwordRainCinematic.pushThrough(new Vec3(3, 62, 0), east, 48, pocket) > 7, "on through the pocket to the far side");
    }
}
