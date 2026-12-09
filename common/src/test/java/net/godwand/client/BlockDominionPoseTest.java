package net.godwand.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockDominionPoseTest {
    @Test
    void cutscenePoseHandoverRequiresFlightAndReleasedLocalControl() {
        assertFalse(BlockDominionPose.shouldOverrideCutscenePose(false, false, true, false, false),
                "Standing on ground after Esc should leave skill pose intact");
        assertFalse(BlockDominionPose.shouldOverrideCutscenePose(true, false, true, true, false),
                "Active cutscene camera still owns local pose");
        assertFalse(BlockDominionPose.shouldOverrideCutscenePose(true, false, true, false, true),
                "Movement lock still owns local pose");
        assertTrue(BlockDominionPose.shouldOverrideCutscenePose(true, false, true, false, false),
                "Local player flying after Esc must hand pose over to Block Dominion");
        assertTrue(BlockDominionPose.shouldOverrideCutscenePose(false, true, true, false, false),
                "Local player charging volley after Esc must hand pose over to Block Dominion");
        assertTrue(BlockDominionPose.shouldOverrideCutscenePose(true, false, false, true, true),
                "Remote players flying with wings always take Block Dominion pose regardless of local locks");
    }

    @Test
    void effectiveBodyPitchPreventsDoubleFlipDuringSwimTransition() {
        assertEquals(82.0f, BlockDominionPose.effectiveBodyPitch(82.0f, 0.0f), 1e-5f);
        assertEquals(0.0f, BlockDominionPose.effectiveBodyPitch(82.0f, 1.0f), 1e-5f);
        assertEquals(41.0f, BlockDominionPose.effectiveBodyPitch(82.0f, 0.5f), 1e-5f);
        assertEquals(0.0f, BlockDominionPose.effectiveBodyPitch(82.0f, 1.4f), 1e-5f);
        assertEquals(82.0f, BlockDominionPose.effectiveBodyPitch(82.0f, -0.3f), 1e-5f);
    }
}
