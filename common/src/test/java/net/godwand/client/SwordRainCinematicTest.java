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

    @Test void clientMovementUnlocksAtFinishToAndOnEarlySkip() {
        assertTrue(SwordRainCinematic.shouldLockClientMovement(0, -1, true));
        assertTrue(SwordRainCinematic.shouldLockClientMovement(1, -1, true));
        assertTrue(SwordRainCinematic.shouldLockClientMovement(2, FINISH_TO - 1, true));
        assertFalse(SwordRainCinematic.shouldLockClientMovement(2, FINISH_TO, true), "unlock at FINISH_TO without waiting END_TICKS");
        assertFalse(SwordRainCinematic.shouldLockClientMovement(2, 50, false), "unlock immediately when cutscene skipped");
    }

    @Test void lensSpotStaysAboveDeepHolesWhileRidingHills() {
        var f = frame(2, BUILD_TICKS + 70, 70);
        Vec3 overPit = SwordRainDraw.lensSpot(f, (x, z) -> 20);
        assertTrue(overPit.y >= 63, "A2 lens camera must not sink into a deep pit: " + overPit.y);
        Vec3 overHill = SwordRainDraw.lensSpot(f, (x, z) -> 90);
        assertEquals(95, overHill.y, 1e-6, "A2 lens camera still rides hills cleanly");
    }

    @Test void fluidLiftKeepsCameraAboveWaterAndUnderCeilings() {
        assertEquals(63.5, SwordRainCinematic.fluidLiftY(58.0, 62.0, Double.POSITIVE_INFINITY), 1e-6);
        assertEquals(63.4, SwordRainCinematic.fluidLiftY(58.0, 62.0, 64.0), 1e-6);
        assertEquals(66.0, SwordRainCinematic.fluidLiftY(66.0, 62.0, Double.POSITIVE_INFINITY), 1e-6);
    }

    @Test void censorInkSwitchesCleanlyBetweenVanillaAndShaderFallback() {
        assertEquals(7f, SwordRainCinematic.censorInk(true, true, false));
        assertEquals(8f, SwordRainCinematic.censorInk(true, true, true));
        assertEquals(2f, SwordRainCinematic.censorInk(false, true, false));
        assertEquals(1f, SwordRainCinematic.censorInk(false, true, true));
        assertEquals(0f, SwordRainCinematic.censorInk(false, false, false));
        assertEquals(0f, SwordRainCinematic.censorInk(false, false, true));
    }

    @Test void flankBladeGroundLatchesInitialHeightAcrossCraterCarving() {
        SwordRainDraw.clearSkyCache();
        try {
            var f1 = frame(2, BUILD_TICKS + IMPACT + 30, IMPACT + 30);
            Vec3 first = SwordRainDraw.bladeGround(f1, 2, (x, z) -> 84);
            assertEquals(84, first.y, 1e-6);
            Vec3 carved = SwordRainDraw.bladeGround(f1, 2, (x, z) -> 52);
            assertEquals(84, carved.y, 1e-6, "landed flank blade must stay latched when crater carves below it");

            var f2 = new SwordRainRenderer.Frame(1, 200, 2, BUILD_TICKS + IMPACT + 30, IMPACT + 30, A, 30f, 7L, 4000, 160, POINT, -1);
            Vec3 nextCast = SwordRainDraw.bladeGround(f2, 2, (x, z) -> 70);
            assertEquals(70, nextCast.y, 1e-6, "new cast must sample fresh terrain height");
        } finally {
            SwordRainDraw.clearSkyCache();
        }
    }
}
