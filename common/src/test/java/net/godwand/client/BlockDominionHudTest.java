package net.godwand.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockDominionHudTest {
    @Test
    void iceGuideOnlyListsUsableMoves() {
        String[][] closed = BlockDominionHud.iceRows(false);
        String[][] live = BlockDominionHud.iceRows(true);
        assertEquals(1, closed.length);
        assertEquals("\u00a7bShift + RMB", closed[0][0]);
        assertEquals(4, live.length);
        assertArrayEquals(closed[0], live[3]);
        assertEquals("\u00a7bLMB", live[0][0]);
        assertTrue(live[1][0].endsWith(" RMB"));
        assertEquals("\u00a7fRMB + LMB", live[2][0]);
    }

    @Test
    void guideDoesNotBleedWhenSwitchingToAnotherSkill() {
        assertTrue(BlockDominionHud.shouldShowGuide(true, false, false, false));
        assertFalse(BlockDominionHud.shouldShowGuide(false, false, false, false),
                "Active Block Dominion must not bleed its controls guide when holding another skill");
        assertTrue(BlockDominionHud.shouldShowGuide(false, true, false, false),
                "Airborne Block Wings keeps its flight guide");
        assertTrue(BlockDominionHud.shouldShowGuide(false, false, true, false),
                "Active Sky Pillar keeps its pillar guide");
        assertFalse(BlockDominionHud.shouldShowGuide(true, true, true, true),
                "Holding Hollow Purple hides Block Dominion's guide");
    }
}
