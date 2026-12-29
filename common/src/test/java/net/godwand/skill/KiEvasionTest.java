package net.godwand.skill;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KiEvasionTest {
    @Test void shotsAreAnsweredAwayFromTheirLineAndNeverByAStanceThatKeepsItCovered() {
        for (int i = 0; i < 40; i++) {
            assertNotEquals(2, KiServer.evasion(.2, false, true, true, i));
            assertNotEquals(1, KiServer.evasion(-.2, false, true, true, i));
            assertFalse(List.of(0, 4, 7).contains(KiServer.evasion(0, false, true, true, i)));
            assertTrue(List.of(0, 3).contains(KiServer.evasion(0, true, true, true, i)));
        }
    }

    @Test void aSlipKeepsTheSideItWasChosenFor() {
        for (int i = 0; i < 8; i++) for (int type : new int[]{1, 2}) assertEquals(type, KiServer.mirrored(type, i));
        assertEquals(3 | KiServer.MIRROR, KiServer.mirrored(3, 2));
        assertEquals(3, KiServer.mirrored(3, 4));
    }

    @Test void tunnelsOnlyGetTheNarrowMoves() {
        for (int i = 0; i < 40; i++) {
            assertTrue(List.of(0, 3, 4).contains(KiServer.evasion(Double.NaN, false, false, false, i)));
            assertEquals(3, KiServer.evasion(0, false, false, false, i));
            assertNotEquals(1, KiServer.evasion(Double.NaN, false, false, true, i));
        }
    }

    @Test void blowsUseTheWholeVocabulary() {
        var seen = new java.util.HashSet<Integer>();
        for (int i = 0; i < 8; i++) seen.add(KiServer.evasion(Double.NaN, false, true, true, i));
        assertEquals(java.util.Set.of(0, 1, 2, 3, 4, 6, 7), seen);
    }

    @Test void ducksNeverComeCloseTogetherInTheOpen() {
        for (double lateral : new double[]{Double.NaN, 0}) for (int i = 0; i < 40; i++) {
            int low = 0;
            for (int n = 0; n < 3; n++) if (List.of(3, 6).contains(KiServer.evasion(lateral, false, true, true, i + n))) low++;
            assertTrue(low <= 1, "at " + i + " for " + lateral);
        }
    }

    @Test void aRingNeedsEverySideClosedAndWallsCount() {
        double q = Math.PI / 2;
        assertTrue(KiServer.ringed(List.of(-q, 0., q, 2 * q), List.of()));
        assertFalse(KiServer.ringed(List.of(-.6, -.2, .2, .6), List.of()));
        assertFalse(KiServer.ringed(List.of(0., q, 2 * q), List.of()));
        // Dead end: three walls behind, two mobs in the mouth.
        assertTrue(KiServer.ringed(List.of(-.3, .3), List.of(q, 2 * q, -q)));
        assertFalse(KiServer.ringed(List.of(.3), List.of(q, 2 * q, -q)));
    }

    @Test void anotherCastersPullSlidesOffAnActiveInstinctAsItsDamageDoes() {
        assertTrue(KiServer.slides(false, true, false, false, false));
        assertTrue(KiServer.slides(false, true, false, true, true));
        assertFalse(KiServer.slides(false, true, false, true, false));
        assertTrue(KiServer.slides(true, false, false, true, false));
        assertFalse(KiServer.slides(true, true, true, true, true));
        assertFalse(KiServer.slides(false, false, false, false, true));
    }

    @Test void aPermanentStateNeverRunsOutAndDoesNotOverflow() {
        assertEquals(1200, KiServer.span(1200));
        assertTrue(KiServer.span(0) > 20 * 60 * 60 * 24 * 365);
        assertTrue((long) KiServer.span(0) + KiServer.CUTSCENE + KiServer.FADE < Integer.MAX_VALUE);
    }

    @Test void aSphereAimedTooNearOrAtTheSkyStillLandsClearOfTheCaster() {
        assertEquals(61, KiServer.bombReach(58, 5, 200), 1e-9);
        assertEquals(90, KiServer.bombReach(58, 90, 200), 1e-9);
        assertEquals(120, KiServer.bombReach(58, Double.NaN, 200), 1e-9);
        assertEquals(80, KiServer.bombReach(58, Double.NaN, 80), 1e-9);
        assertEquals(-1, KiServer.bombReach(58, Double.NaN, 60), 1e-9);
    }

    private static int run(double... passed) {
        int ran = 0;
        for (double p : passed) ran += KiServer.steps(p);
        return ran;
    }

    @Test void aLavaFallIsLeftByTheOpenSideLeanedTowards() {
        assertEquals(net.minecraft.core.Direction.EAST, KiServer.outOfFlow(.3, .1, d -> true));
        assertEquals(net.minecraft.core.Direction.SOUTH, KiServer.outOfFlow(.3, .1, d -> d != net.minecraft.core.Direction.EAST));
        assertNull(KiServer.outOfFlow(.3, .1, d -> false));
    }

    @Test void theStrideClearsSoulSandButNotASlabMore() {
        assertTrue(KiServer.STRIDE >= 1.125F && KiServer.STRIDE < 1.25F);
    }

    @Test void kiKeepsRealTimeOnASlowServer() {
        for (double tps : new double[]{20, 15, 10, 6, 2}) {
            KiServer.behind = 0;
            var ticks = new double[(int) (KiServer.CUTSCENE * tps / 20)];
            java.util.Arrays.fill(ticks, 20 / tps);
            assertEquals(KiServer.CUTSCENE, run(ticks), 4, tps + " ticks a second");
        }
    }

    @Test void aHitchIsMadeUpForAtOnceAndNotTwice() {
        KiServer.behind = 0;
        assertEquals(30, run(30));
        assertEquals(1, run(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), "the server catching up by itself");
        assertEquals(20, run(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1));
        assertEquals(20, run(.9, 1.1, .8, 1.2, .9, 1.1, .8, 1.2, .9, 1.1, .9, 1.1, .8, 1.2, .9, 1.1, .8, 1.2, .9, 1.1));
        KiServer.behind = 0;
        assertEquals(1, run(12000), "a paused game");
    }

    @Test void theCasterRisesAndIsBackDownWhenTheSphereLands() {
        var ground = new net.minecraft.world.phys.Vec3(3, 64, 5);
        assertEquals(ground, KiServer.seat(ground, 12, true, 0));
        assertEquals(76, KiServer.seat(ground, 12, true, KiServer.BOMB_AIM).y, 1e-9);
        assertEquals(76, KiServer.seat(ground, 12, false, KiServer.BOMB_AIM).y, 1e-9);
        assertEquals(ground, KiServer.seat(ground, 12, false, KiServer.BOMB_IMPACT));
    }
}
