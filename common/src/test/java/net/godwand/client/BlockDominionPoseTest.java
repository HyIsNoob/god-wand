package net.godwand.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockDominionPoseTest {
    @org.junit.jupiter.api.Test void worldSlashOwnsTheGlideAngleThroughRelease() {
        var pose=net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK;
        for(int phase:new int[]{2,3}){
            var attack=new net.godwand.api.client.GodWandClientApi.EntityCastState(null,pose,phase,7f,true,false);
            org.junit.jupiter.api.Assertions.assertEquals(0f,BlockDominionPose.flightWeight(attack));
        }
        org.junit.jupiter.api.Assertions.assertEquals(1f,BlockDominionPose.flightWeight(null));
    }
    @Test
    void castingSuppressesGlideAcrossSkillsAndEasesBackOverFiveTicks() {
        for (var pose : net.godwand.api.client.GodWandClientApi.CastPose.values()) {
            if (pose.name().startsWith("BLOCK_DOMINION") || switch (pose) {
                case NONE, HOLDING_WAND, ICE_DOMAIN_SLASH -> true;
                default -> false;
            }) continue;
            var cast = new net.godwand.api.client.GodWandClientApi.EntityCastState(null, pose, 0, 10f, true, false);
            assertEquals(0f, BlockDominionPose.flightWeight(cast), pose.name());
        }
        float travel = 1f;
        for (int i=0; i<3; i++) travel = BlockDominionPose.approachTravel(travel, 0f);
        assertEquals(0f, travel);
        for (int i=1; i<=5; i++) {
            travel = BlockDominionPose.approachTravel(travel, 1f);
            assertEquals(i / 5f, travel, 1e-5f);
        }
    }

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
