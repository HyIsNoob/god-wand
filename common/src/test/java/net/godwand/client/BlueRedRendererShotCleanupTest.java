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
}
