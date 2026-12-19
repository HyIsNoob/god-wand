package net.godwand.neoforge.client.crimson;

import net.godwand.neoforge.crimson.CrimsonNet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrimsonViewTest {
    @Test void earlyBackdropIsLocalAndEndsWithDissolve() {
        assertTrue(CrimsonClient.coversSky(0, -1, true));
        assertTrue(CrimsonClient.coversSky(16, -1, true));
        assertFalse(CrimsonClient.coversSky(38, -1, false));
        assertTrue(CrimsonClient.coversSky(39, -1, false));
        assertFalse(CrimsonClient.coversSky(100, CrimsonNet.DISSOLVE, true));
    }

    @Test void hideBodyNearEyesDuringShoulderTransition() {
        assertFalse(CrimsonClient.showShoulderBody(.5 * .5));
        assertFalse(CrimsonClient.showShoulderBody(1.4 * 1.4));
        assertTrue(CrimsonClient.showShoulderBody(2 * 2));
    }
}
