package net.godwand.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlueRedRendererShotCleanupTest {
    @Test
    void chargingShotPrunedOnDeathOrUnequipWhilePreservingLiveCharge() {
        var charging = new BlueRedRenderer.ShotView(7, 100.0);
        assertFalse(BlueRedRenderer.shouldPruneChargingShot(charging, 110.0, true, true, true, true),
                "Live charging player holding Blue/Red keeps gathering orb");
        assertTrue(BlueRedRenderer.shouldPruneChargingShot(charging, 110.0, true, false, true, true),
                "Dead caster must immediately clear dangling Hollow Purple orb");
        assertTrue(BlueRedRenderer.shouldPruneChargingShot(charging, 105.0, true, true, true, false),
                "Local player switching away or no longer holding Blue/Red must clear charging orb");
        assertFalse(BlueRedRenderer.shouldPruneChargingShot(charging, 110.0, false, false, false, false),
                "Brief packet jitter keeps remote charging orb for 1s grace before pruning");
        assertTrue(BlueRedRenderer.shouldPruneChargingShot(charging, 125.0, false, false, false, false),
                "Removed/unloaded caster past 1s prunes stale charging orb");
        charging.fired = 115.0;
        assertFalse(BlueRedRenderer.shouldPruneChargingShot(charging, 125.0, true, false, true, false),
                "Already-fired projectile must never be pruned by charge cleanup");
    }

    @Test
    void flyingShotExpiresPastMaxFlightPlusGrace() {
        var shot = new BlueRedRenderer.ShotView(7, 10.0);
        assertFalse(BlueRedRenderer.shouldExpireFlyingShot(shot, 500.0), "Charging shot is not a flying shot");

        shot.fired = 20.0;
        shot.power = 1.0;
        double fullFlight = net.godwand.skill.BlueRedRules.shotRange(1.0) / net.godwand.skill.BlueRedRules.SHOT_SPEED;
        assertFalse(BlueRedRenderer.shouldExpireFlyingShot(shot, 20.0 + fullFlight + 10.0));
        assertTrue(BlueRedRenderer.shouldExpireFlyingShot(shot, 20.0 + fullFlight + 10.1));

        shot.power = 0.4;
        double shortFlight = net.godwand.skill.BlueRedRules.shotRange(0.4) / net.godwand.skill.BlueRedRules.SHOT_SPEED;
        assertFalse(BlueRedRenderer.shouldExpireFlyingShot(shot, 20.0 + shortFlight + 9.9));
        assertTrue(BlueRedRenderer.shouldExpireFlyingShot(shot, 20.0 + shortFlight + 10.1));

        shot.ended = 40.0;
        assertFalse(BlueRedRenderer.shouldExpireFlyingShot(shot, 500.0), "Already-ended shot must not re-expire");
    }

    @Test
    void staleBlueExpiresAfterMissingServerUpdates() {
        assertFalse(BlueRedRenderer.shouldExpireStaleBlue(100.0, -1.0, 160.0));
        assertTrue(BlueRedRenderer.shouldExpireStaleBlue(100.0, -1.0, 160.1));
        assertFalse(BlueRedRenderer.shouldExpireStaleBlue(100.0, 120.0, 200.0), "Already-gone Blue stays gone");
    }
}
