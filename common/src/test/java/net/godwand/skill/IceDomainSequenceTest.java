package net.godwand.skill;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceDomainSequenceTest {

    @Test
    void shotsMapCutsceneAgesAcrossNineBeats() {
        assertEquals(10, IceDomainSequence.SHOT_STARTS.length);
        assertEquals(480, IceDomainSequence.CUTSCENE_TICKS);
        assertEquals(0, IceDomainSequence.shot(-5));
        assertEquals(0, IceDomainSequence.shot(39.9));
        assertEquals(1, IceDomainSequence.shot(IceDomainSequence.FLAKE_START));
        assertEquals(2, IceDomainSequence.shot(IceDomainSequence.COLUMN_START));
        assertEquals(2, IceDomainSequence.shot(IceDomainSequence.STEM_UP));
        assertEquals(3, IceDomainSequence.shot(IceDomainSequence.DRAIN_START + 20));
        assertEquals(4, IceDomainSequence.shot(IceDomainSequence.CROWN_BURST));
        assertEquals(5, IceDomainSequence.shot(IceDomainSequence.ENERGY_DOWN));
        assertEquals(5, IceDomainSequence.shot(IceDomainSequence.WAVE_START));
        assertEquals(6, IceDomainSequence.shot(270));
        assertEquals(7, IceDomainSequence.shot(310));
        assertEquals(8, IceDomainSequence.shot(IceDomainSequence.WAVE_END + 10));
        assertEquals(8, IceDomainSequence.shot(380));
        assertEquals(9, IceDomainSequence.shot(410));
        assertEquals(9, IceDomainSequence.shot(600));
        // The power gathers after the bloom and lands at the root as the frost goes out.
        assertTrue(IceDomainSequence.CROWN_BURST < IceDomainSequence.ENERGY_DOWN && IceDomainSequence.ENERGY_DOWN < IceDomainSequence.WAVE_START);
        // The bud is up before it drains the world, and drains it before it blooms.
        assertTrue(IceDomainSequence.STEM_UP - 8 <= IceDomainSequence.DRAIN_START && IceDomainSequence.DRAIN_START < IceDomainSequence.DRAIN_END
                && IceDomainSequence.DRAIN_END + 12 <= IceDomainSequence.CROWN_BURST);
        // The camera is already overhead when the snowflake starts (its blades must not rise past a close camera).
        assertTrue(IceDomainSequence.SHOT_STARTS[1] < IceDomainSequence.FLAKE_START);
        assertTrue(IceDomainSequence.WAVE_END <= IceDomainSequence.SHOT_STARTS[8]);
    }

    @Test
    void spikesLineTheLaneOnBothSidesPointOutwardAndStayInside() {
        var ps = IceDomainSequence.spikes(12, -40, 96);
        assertTrue(ps.size() >= 20, "spikes: " + ps.size());
        double lane = IceDomainSequence.laneAngle(12, -40);
        int left = 0, right = 0;
        for (int i = 0; i < ps.size(); i++) {
            var p = ps.get(i);
            assertTrue(p.dist() >= 19.0 && p.dist() <= 90.0, "inside: " + p.dist());
            if (i > 0) assertTrue(p.dist() >= ps.get(i - 1).dist(), "nearest first");
            double out = (p.dirX() * p.dx() + p.dirZ() * p.dz()) / p.dist() / Math.hypot(p.dirX(), p.dirZ());
            assertTrue(out > 0.9, "points outward: " + out);
            assertTrue(p.dirY() > 0.5 && p.dirY() < 0.85, "up and out: " + p.dirY());
            assertEquals(1.0, Math.sqrt(p.dirX() * p.dirX() + p.dirY() * p.dirY() + p.dirZ() * p.dirZ()), 1e-9);
            double cross = Math.cos(lane) * p.dz() - Math.sin(lane) * p.dx();
            double along = Math.cos(lane) * p.dx() + Math.sin(lane) * p.dz();
            if (along > 0 && Math.abs(cross) < 15.0) { if (cross > 0) left++; else right++; }
        }
        assertTrue(left >= 3 && right >= 3, "both sides of the lane: " + left + "/" + right);
        assertEquals(ps, IceDomainSequence.spikes(12, -40, 96), "same plan on server and client");
        assertEquals(57, IceDomainSequence.pillarBase(80, 60));
        assertEquals(61, IceDomainSequence.pillarBase(62, 60));
        var s = ps.get(0);
        assertEquals(s.length(), IceDomainSequence.spikeLength(s, 61, 61), 1e-9);
        assertEquals(s.length() + 23.0 / s.dirY(), IceDomainSequence.spikeLength(s, 80, 57), 1e-9);
    }

    @Test
    void waveArrivalIsLinearAcrossDomainRadius() {
        assertEquals(260.0, IceDomainSequence.waveArrival(0, 48), 1e-6);
        assertEquals(292.0, IceDomainSequence.waveArrival(24, 48), 1e-6);
        assertEquals(324.0, IceDomainSequence.waveArrival(48, 48), 1e-6);
        assertEquals(260.0, IceDomainSequence.waveArrival(-10, 48), 1e-6);
        assertEquals(324.0, IceDomainSequence.waveArrival(96, 48), 1e-6);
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

    @Test
    void slashRunsOutFastAcrossItsArcAndItsIceLeansAlongTheSweep() {
        assertEquals(0.0, IceDomainSequence.slashFront(IceDomainSequence.SLASH_CUT), 1e-9);
        assertEquals(IceDomainSequence.SLASH_LENGTH, IceDomainSequence.slashFront(IceDomainSequence.SLASH_CUT + IceDomainSequence.SLASH_RUN), 1e-9);
        double half = IceDomainSequence.slashFront(IceDomainSequence.SLASH_CUT + IceDomainSequence.SLASH_RUN / 2.0);
        assertTrue(half > IceDomainSequence.SLASH_LENGTH * 0.5, "eases out: " + half);
        var sheets = IceDomainSequence.slashSheets(10.5, -3.5, 0.6, 0.8);
        assertTrue(sheets.size() > 40 && sheets.size() < 110, "a wall, not a few, not a forest: " + sheets.size());
        double last = 0;
        for (var p : sheets) {
            double along = p.dx() * 0.6 + p.dz() * 0.8, right = p.dx() * -0.8 + p.dz() * 0.6, th = Math.atan2(right, along);
            assertTrue(p.dist() >= last, "nearest first");
            last = p.dist();
            assertTrue(p.dist() < IceDomainSequence.SLASH_LENGTH && Math.abs(th) < IceDomainSequence.SLASH_ARC + 0.1, "inside the arc: " + th);
            // the sweep runs left to right: the arc's tangent toward the right is (cos th) right - (sin th) fw
            double sweep = -(p.dirX() * (0.6 * Math.sin(th) + 0.8 * Math.cos(th)) + p.dirZ() * (0.8 * Math.sin(th) - 0.6 * Math.cos(th)));
            assertTrue(p.dirY() > 0.4 && sweep > 0.3, "leaning up and along the sweep: " + sweep);
        }
        assertEquals(sheets, IceDomainSequence.slashSheets(10.5, -3.5, 0.6, 0.8), "server and client lay out the same wall");
    }
}
