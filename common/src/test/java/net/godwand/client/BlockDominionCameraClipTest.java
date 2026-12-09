package net.godwand.client;

import net.godwand.skill.BlockDominionBrain;
import net.godwand.skill.BlockDominionRules;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockDominionCameraClipTest {

    @Test
    void clipsNearFirstPersonShieldAndMorphingWingBlocks() {
        Vec3 cam = new Vec3(0, 1.62, 0);
        Vec3 shieldScale = new Vec3(0.74, 0.74, 0.74);
        assertTrue(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 0.50), shieldScale, cam, true, BlockDominionBrain.FormationKind.SHIELD_SINGLE));
        assertTrue(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 0.85), shieldScale, cam, true, BlockDominionBrain.FormationKind.SHIELD_SINGLE));

        Vec3 wingFeatherScale = new Vec3(0.74, 1.65, 0.12);
        assertTrue(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 1.05), wingFeatherScale, cam, true, BlockDominionBrain.FormationKind.WINGS_HOVER));
    }

    @Test
    void clipsNearThirdPersonShieldAndParryBlocksWithoutHidingDistantBlocks() {
        Vec3 cam = new Vec3(0, 1.62, -4.0);
        Vec3 shieldScale = new Vec3(0.74, 0.74, 0.74);
        assertTrue(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 0.65), shieldScale, cam, false, BlockDominionBrain.FormationKind.SHIELD_DOME));

        Vec3 parryScale = new Vec3(0.96, 0.96, 0.96);
        assertTrue(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 0.95), parryScale, cam, false, BlockDominionBrain.FormationKind.SHIELD_SINGLE));

        assertFalse(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 1.80), shieldScale, cam, true, BlockDominionBrain.FormationKind.SHIELD_SINGLE));
        assertFalse(BlockDominionRenderer.isCameraClipped(
                cam.add(0, 0, 2.00), shieldScale, cam, false, BlockDominionBrain.FormationKind.SHIELD_SINGLE));
    }

    @Test
    void cutsceneWingsOptionKeepsOnlyActiveWingsVisibleInCutscenes() {
        assertTrue(BlockDominionRenderer.shouldShowInCutscene(
                false, false, BlockDominionRules.Mode.MANUAL, BlockDominionBrain.FormationKind.IDLE, false));
        assertFalse(BlockDominionRenderer.shouldShowInCutscene(
                true, true, BlockDominionRules.Mode.MANUAL, BlockDominionBrain.FormationKind.WINGS_HOVER, false));

        for (BlockDominionBrain.FormationKind wingForm : new BlockDominionBrain.FormationKind[]{
                BlockDominionBrain.FormationKind.WINGS_HOVER,
                BlockDominionBrain.FormationKind.WINGS_BOOST,
                BlockDominionBrain.FormationKind.SOVEREIGN_PERCH,
                BlockDominionBrain.FormationKind.METEOR_DIVE
        }) {
            assertTrue(BlockDominionRenderer.shouldShowInCutscene(
                    true, true, BlockDominionRules.Mode.MANUAL, wingForm, true),
                    "Should show " + wingForm + " when Cutscene Wings is enabled");
        }

        assertFalse(BlockDominionRenderer.shouldShowInCutscene(
                true, true, BlockDominionRules.Mode.MANUAL, BlockDominionBrain.FormationKind.IDLE, true));
        assertFalse(BlockDominionRenderer.shouldShowInCutscene(
                true, true, BlockDominionRules.Mode.MANUAL, BlockDominionBrain.FormationKind.STOWED, true));
        assertFalse(BlockDominionRenderer.shouldShowInCutscene(
                true, true, BlockDominionRules.Mode.OFF, BlockDominionBrain.FormationKind.WINGS_HOVER, true));
    }
}
