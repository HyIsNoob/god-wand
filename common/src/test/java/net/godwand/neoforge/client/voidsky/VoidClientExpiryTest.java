package net.godwand.neoforge.client.voidsky;

import org.junit.jupiter.api.Test;

import static net.godwand.neoforge.voidsky.VoidDomain.FADE;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VoidClientExpiryTest {
    @Test
    void pocketSkyStaysOpaqueUntilServerReturnsThePlayer() {
        int end = 512;
        assertEquals(1f, VoidClient.expiryOpacity(end - 1, end, true));
        assertEquals(1f, VoidClient.expiryOpacity(end + FADE / 2f, end, true));
        assertEquals(1f, VoidClient.expiryOpacity(end + 3 * FADE, end, true));
    }

    @Test
    void staleSkyOutsideThePocketStillFades() {
        int end = 512;
        assertEquals(1f, VoidClient.expiryOpacity(end, end, false));
        assertEquals(0.5f, VoidClient.expiryOpacity(end + FADE / 2f, end, false));
        assertEquals(0f, VoidClient.expiryOpacity(end + FADE, end, false));
    }
}
