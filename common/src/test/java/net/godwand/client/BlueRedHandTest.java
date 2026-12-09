package net.godwand.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlueRedHandTest {
    @Test
    void thirdPersonClaspBringsBothHandsTogetherAndTracksHead() {
        var gather = BlueRedHand.thirdPersonClasp(1.0, 0.15, 0.0, 10.0, 0.0f, 0.0f, true);
        var full = BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, 0.0f, 0.0f, true);

        assertEquals(1.0f, full.weight(), 1e-5f);
        assertTrue(gather.rightY() < 0 && gather.leftY() > 0, "hands should angle inward while gathering");
        assertTrue(Math.abs(full.rightY()) > Math.abs(gather.rightY()), "inward yaw should tighten at full clasp");
        assertTrue(Math.abs(full.leftY()) > Math.abs(gather.leftY()), "left inward yaw should tighten at full clasp");
        assertTrue(full.rightZ() < 0 && full.leftZ() > 0, "elbows/wrists should roll symmetrically inward");
        assertEquals(-1.48f, full.rightX(), 0.05f, "both arms raised to chest/collar height");
        assertEquals(full.rightX(), full.leftX(), 1e-4f);

        var pitched = BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, 0.40f, -0.30f, true);
        assertTrue(pitched.rightX() > full.rightX(), "head pitch should shift clasp pitch");
        assertTrue(pitched.rightY() < full.rightY() && pitched.leftY() < full.leftY(), "head yaw should shift both arms");
    }

    @Test
    void thirdPersonClaspReleaseSnapsMainArmForward() {
        var releaseRight = BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, 0.0f, 0.0f, true);
        assertTrue(releaseRight.weight() > 0.9f);
        assertEquals((float) (-Math.PI / 2), releaseRight.rightX(), 1e-4f, "right main arm thrusts forward along view");
        assertTrue(releaseRight.leftX() > releaseRight.rightX(), "off-arm drops slightly down/open on release");
        assertTrue(releaseRight.leftZ() > 0, "left off-arm opens asymmetrically");

        var releaseLeft = BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, 0.0f, 0.0f, false);
        assertEquals((float) (-Math.PI / 2), releaseLeft.leftX(), 1e-4f, "left main arm thrusts forward when left-handed");
        assertTrue(releaseLeft.rightZ() < 0, "right off-arm opens asymmetrically");
    }

    @Test
    void firstPersonOffsetPullsInwardDuringClaspAndThrustsForwardOnPunch() {
        var clasp = new BlueRedHand.Motion(0, 0, 0, 1.0, 1.0, 0.0, 10.0);
        Vec3 rightClasp = BlueRedHand.offset(clasp, 1);
        Vec3 leftClasp = BlueRedHand.offset(clasp, -1);
        assertTrue(rightClasp.x < -0.25, "right main hand pulls inward to center: " + rightClasp);
        assertTrue(leftClasp.x > 0.25, "left main hand pulls inward to center: " + leftClasp);
        assertTrue(rightClasp.y > 0.08, "hand lifts cleanly in first person: " + rightClasp);

        var punch = new BlueRedHand.Motion(0, 0, 0, 0.0, 0.0, 1.0, 10.0);
        Vec3 releaseOffset = BlueRedHand.offset(punch, 1);
        assertTrue(releaseOffset.z < -0.20, "hpPunch thrusts forward: " + releaseOffset);
    }

    @Test
    void firstPersonBodyHidesOnlyDuringFirstPersonClasp() {
        assertTrue(BlueRedHand.isFirstPersonClaspActive(true, false, true, true));
        assertFalse(BlueRedHand.isFirstPersonClaspActive(false, false, true, true), "third person shows full body");
        assertFalse(BlueRedHand.isFirstPersonClaspActive(true, true, true, true), "invisible player does not trigger hide");
        assertFalse(BlueRedHand.isFirstPersonClaspActive(true, false, false, true), "requires holding Blue/Red");
        assertFalse(BlueRedHand.isFirstPersonClaspActive(true, false, true, false), "restores body on release or cancel");
    }

    @Test
    void rendererTracksSecondChargeIndependentlyOfFirstFlyingShot() {
        int ownerId = 42;
        try {
            BlueRedRenderer.clearShotsForTest();
            BlueRedRenderer.trackShotStart(ownerId, 0);
            assertTrue(BlueRedRenderer.isChargingShot(ownerId));
            assertEquals(5.0, BlueRedRenderer.shotChargeAge(ownerId, 5), 1e-6);

            BlueRedRenderer.trackShotFire(ownerId, 10, Vec3.ZERO, new Vec3(0, 0, 1), 0.55);
            assertFalse(BlueRedRenderer.isChargingShot(ownerId));
            assertEquals(5.0, BlueRedRenderer.sinceHollowPurple(ownerId, 15), 1e-6);

            BlueRedRenderer.trackShotStart(ownerId, 16);
            assertTrue(BlueRedRenderer.isChargingShot(ownerId), "second quick cast starts charging visually while first flies");

            assertFalse(BlueRedRenderer.trackShotEnd(ownerId, 25, new Vec3(0, 0, 60), false),
                    "first flying shot ending must not cancel second charging shot");
            assertTrue(BlueRedRenderer.isChargingShot(ownerId), "second charging shot stays visible after first ends");
            assertEquals(9.0, BlueRedRenderer.shotChargeAge(ownerId, 25), 1e-6);

            assertTrue(BlueRedRenderer.trackShotEnd(ownerId, 27, Vec3.ZERO, true),
                    "explicitly calling off second charge cancels only the charging shot");
            assertFalse(BlueRedRenderer.isChargingShot(ownerId));
            assertEquals(17.0, BlueRedRenderer.sinceHollowPurple(ownerId, 27), 1e-6, "flying entry remains tracked until pruned");
        } finally {
            BlueRedRenderer.clearShotsForTest();
        }
    }

    @Test
    void thirdPersonClaspWrapsEquivalentHeadYawAngles() {
        assertEquals(-(float) Math.PI, BlueRedHand.wrapRadians((float) Math.PI), 1e-5f);
        assertEquals(-(float) Math.PI, BlueRedHand.wrapRadians(-(float) Math.PI), 1e-5f);
        assertEquals(0.0f, BlueRedHand.wrapRadians((float) (Math.PI * 2.0)), 1e-5f);

        float deg0 = 0.0f;
        float deg360 = (float) Math.toRadians(360.0);
        float degNeg360 = (float) Math.toRadians(-360.0);

        var clasp0 = BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, 0.1f, deg0, true);
        assertClaspPoseEquals(clasp0, BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, 0.1f, deg360, true), 1e-4f);
        assertClaspPoseEquals(clasp0, BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, 0.1f, degNeg360, true), 1e-4f);

        for (boolean rightMain : new boolean[]{true, false}) {
            var release0 = BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, 0.1f, deg0, rightMain);
            assertClaspPoseEquals(release0, BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, 0.1f, deg360, rightMain), 1e-4f);
            assertClaspPoseEquals(release0, BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, 0.1f, degNeg360, rightMain), 1e-4f);
        }

        float degNeg50 = (float) Math.toRadians(-50.0);
        float deg310 = (float) Math.toRadians(310.0);
        float degNeg410 = (float) Math.toRadians(-410.0);

        var claspNeg50 = BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, -0.15f, degNeg50, true);
        assertClaspPoseEquals(claspNeg50, BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, -0.15f, deg310, true), 1e-4f);
        assertClaspPoseEquals(claspNeg50, BlueRedHand.thirdPersonClasp(1.0, 1.0, 0.0, 10.0, -0.15f, degNeg410, true), 1e-4f);
        assertTrue(Math.abs(claspNeg50.rightY()) < Math.PI / 2.0, "right arm should stay oriented forward: " + claspNeg50.rightY());
        assertTrue(Math.abs(claspNeg50.leftY()) < Math.PI / 2.0, "left arm should stay oriented forward: " + claspNeg50.leftY());

        for (boolean rightMain : new boolean[]{true, false}) {
            var releaseNeg50 = BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, -0.15f, degNeg50, rightMain);
            assertClaspPoseEquals(releaseNeg50, BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, -0.15f, deg310, rightMain), 1e-4f);
            assertClaspPoseEquals(releaseNeg50, BlueRedHand.thirdPersonClasp(0.0, 0.0, 1.0, 20.0, -0.15f, degNeg410, rightMain), 1e-4f);
        }
    }

    private static void assertClaspPoseEquals(BlueRedHand.ClaspPose expected, BlueRedHand.ClaspPose actual, float eps) {
        assertEquals(expected.rightX(), actual.rightX(), eps, "rightX");
        assertEquals(expected.rightY(), actual.rightY(), eps, "rightY");
        assertEquals(expected.rightZ(), actual.rightZ(), eps, "rightZ");
        assertEquals(expected.leftX(), actual.leftX(), eps, "leftX");
        assertEquals(expected.leftY(), actual.leftY(), eps, "leftY");
        assertEquals(expected.leftZ(), actual.leftZ(), eps, "leftZ");
        assertEquals(expected.weight(), actual.weight(), eps, "weight");
    }
}
