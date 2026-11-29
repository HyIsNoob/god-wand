package net.godwand.skill;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceDomainSequenceTest {

    @Test
    void shotsMapCutsceneAgesAcrossSevenBeats() {
        assertEquals(7, IceDomainSequence.SHOT_STARTS.length);
        assertEquals(260, IceDomainSequence.CUTSCENE_TICKS);
        assertEquals(0, IceDomainSequence.shot(-5));
        assertEquals(0, IceDomainSequence.shot(0));
        assertEquals(0, IceDomainSequence.shot(39.9));
        assertEquals(1, IceDomainSequence.shot(40));
        assertEquals(1, IceDomainSequence.shot(45));
        assertEquals(2, IceDomainSequence.shot(90));
        assertEquals(3, IceDomainSequence.shot(140));
        assertEquals(4, IceDomainSequence.shot(170));
        assertEquals(5, IceDomainSequence.shot(210));
        assertEquals(6, IceDomainSequence.shot(240));
        assertEquals(6, IceDomainSequence.shot(259));
        assertEquals(6, IceDomainSequence.shot(300));
    }

    @Test
    void waveArrivalIsLinearAcrossDomainRadius() {
        assertEquals(90.0, IceDomainSequence.waveArrival(0, 48), 1e-6);
        assertEquals(130.0, IceDomainSequence.waveArrival(24, 48), 1e-6);
        assertEquals(170.0, IceDomainSequence.waveArrival(48, 48), 1e-6);
        assertEquals(90.0, IceDomainSequence.waveArrival(-10, 48), 1e-6);
        assertEquals(170.0, IceDomainSequence.waveArrival(96, 48), 1e-6);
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
}
