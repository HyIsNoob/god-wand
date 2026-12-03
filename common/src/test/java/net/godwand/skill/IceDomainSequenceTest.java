package net.godwand.skill;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceDomainSequenceTest {

    @Test
    void shotsMapCutsceneAgesAcrossEightBeats() {
        assertEquals(8, IceDomainSequence.SHOT_STARTS.length);
        assertEquals(424, IceDomainSequence.CUTSCENE_TICKS);
        assertEquals(0, IceDomainSequence.shot(-5));
        assertEquals(0, IceDomainSequence.shot(59.9));
        assertEquals(1, IceDomainSequence.shot(60));
        assertEquals(2, IceDomainSequence.shot(156));
        assertEquals(3, IceDomainSequence.shot(IceDomainSequence.CROWN_BURST));
        assertEquals(4, IceDomainSequence.shot(236));
        assertEquals(5, IceDomainSequence.shot(268));
        assertEquals(6, IceDomainSequence.shot(336));
        assertEquals(7, IceDomainSequence.shot(396));
        assertEquals(7, IceDomainSequence.shot(600));
        // The bloom lets the frost go: the wave starts after the lily opens and reaches the rim before the wide shot.
        assertTrue(IceDomainSequence.WAVE_START > IceDomainSequence.CROWN_BURST);
        // The camera is already overhead when the snowflake starts (its blades must not rise past a close camera).
        assertTrue(IceDomainSequence.SHOT_STARTS[1] < IceDomainSequence.FLAKE_START);
        assertTrue(IceDomainSequence.WAVE_END <= IceDomainSequence.SHOT_STARTS[6]);
    }

    @Test
    void waveArrivalIsLinearAcrossDomainRadius() {
        assertEquals(268.0, IceDomainSequence.waveArrival(0, 48), 1e-6);
        assertEquals(302.0, IceDomainSequence.waveArrival(24, 48), 1e-6);
        assertEquals(336.0, IceDomainSequence.waveArrival(48, 48), 1e-6);
        assertEquals(268.0, IceDomainSequence.waveArrival(-10, 48), 1e-6);
        assertEquals(336.0, IceDomainSequence.waveArrival(96, 48), 1e-6);
    }

    @Test
    void drainBringsPlayerToOneHeartAndBossToZero() {
        float playerHp = 20.0f;
        for (int ticksLeft = 300; ticksLeft >= 1; ticksLeft--) {
            double d = IceDomainSequence.drainPerTick(20.0f, playerHp, true, ticksLeft);
            playerHp -= (float) d;
            assertTrue(playerHp >= 1.99f, "Player health must never drop below 1 heart");
        }
        assertEquals(2.0f, playerHp, 0.01f);

        // Already at or below floor drains nothing
        assertEquals(0.0, IceDomainSequence.drainPerTick(20.0f, 2.0f, true, 100), 1e-6);
        assertEquals(0.0, IceDomainSequence.drainPerTick(20.0f, 1.0f, true, 100), 1e-6);

        float bossHp = 300.0f;
        for (int ticksLeft = 300; ticksLeft >= 1; ticksLeft--) {
            double d = IceDomainSequence.drainPerTick(300.0f, bossHp, false, ticksLeft);
            bossHp -= (float) d;
        }
        assertEquals(0.0f, bossHp, 0.01f);
    }

    @Test
    void thawHitSpeedsReleaseWhilePreservingOneHeartFloor() {
        assertEquals(280, IceDomainSequence.thawTicksAfterHit(300));
        assertEquals(0, IceDomainSequence.thawTicksAfterHit(10));
        assertEquals(0, IceDomainSequence.thawTicksAfterHit(0));

        // Player hits 5 times during freeze and still ends at 2.0 HP
        float hp = 20.0f;
        int ticksLeft = 300;
        for (int hit = 0; hit < 5; hit++) {
            double burst = IceDomainSequence.hitThawDrain(20.0f, hp, true, ticksLeft);
            hp -= (float) burst;
            ticksLeft = IceDomainSequence.thawTicksAfterHit(ticksLeft);
        }
        assertEquals(200, ticksLeft);
        while (ticksLeft > 0) {
            hp -= (float) IceDomainSequence.drainPerTick(20.0f, hp, true, ticksLeft);
            ticksLeft--;
        }
        assertEquals(2.0f, hp, 0.02f);
    }

    @Test
    void thawRemainingCompressesLongFreezesAndKeepsShortOnes() {
        assertEquals(60, IceDomainSequence.thawRemaining(250, 60));
        assertEquals(30, IceDomainSequence.thawRemaining(30, 60));
        assertEquals(0, IceDomainSequence.thawRemaining(0, 60));

        // Compressed thaw still lands a player at 2.0 HP
        float hp = 14.0f;
        int compressed = IceDomainSequence.thawRemaining(250, 60);
        for (int t = compressed; t >= 1; t--) {
            hp -= (float) IceDomainSequence.drainPerTick(20.0f, hp, true, t);
        }
        assertEquals(2.0f, hp, 0.02f);
    }

    @Test
    void thawFrontShrinksFromRimToCentre() {
        assertEquals(96.0, IceDomainSequence.thawFront(-1, 96), 1e-9);
        assertEquals(96.0, IceDomainSequence.thawFront(0, 96), 1e-9);
        assertEquals(48.0, IceDomainSequence.thawFront(IceDomainSequence.THAW_FRONT_TICKS / 2.0, 96), 1e-9);
        assertEquals(0.0, IceDomainSequence.thawFront(IceDomainSequence.THAW_FRONT_TICKS + 5, 96), 1e-9);
    }
}
