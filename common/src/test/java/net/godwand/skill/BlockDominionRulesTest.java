package net.godwand.skill;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BlockDominionRulesTest {

    @Test
    void modeTogglesOffAndManual() {
        assertEquals(BlockDominionRules.Mode.MANUAL, BlockDominionRules.Mode.OFF.next());
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionRules.Mode.MANUAL.next());
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionRules.Mode.AUTO.next());
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionRules.Mode.byOrdinal(-1));
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionRules.Mode.byOrdinal(99));
    }

    @Test
    void capacityClampsBetweenFourAndNinetySix() {
        assertEquals(4, BlockDominionRules.clampCapacity(0));
        assertEquals(4, BlockDominionRules.clampCapacity(-10));
        assertEquals(48, BlockDominionRules.clampCapacity(48));
        assertEquals(96, BlockDominionRules.clampCapacity(128));
    }

    @Test
    void pillarLiftStopsAtTheTopWithEitherReserveCapacity() {
        double baseY = 64.0;
        for (int reserve : new int[]{48, 96}) {
            double topY = baseY + BlockDominionRules.pillarMaxHeight(reserve);
            assertEquals(baseY + 48, topY);
            assertEquals(BlockDominionRules.PILLAR_RISE_SPEED,
                    BlockDominionRules.pillarLiftVelocity(topY - 1.0, topY));
            assertEquals(0.25, BlockDominionRules.pillarLiftVelocity(topY - 0.25, topY));
            assertEquals(0.0, BlockDominionRules.pillarLiftVelocity(topY, topY));
            assertEquals(0.0, BlockDominionRules.pillarLiftVelocity(topY + 0.25, topY));
        }
    }

    @Test
    void blockFilterRejectsFluidsBlockEntitiesUnbreakableSpatialAndProtected() {
        assertTrue(BlockDominionRules.canPickUp(false, false, false, 1.5f, false, false));
        assertTrue(BlockDominionRules.canPickUp(false, false, false, 0.0f, false, false));
        assertFalse(BlockDominionRules.canPickUp(true, false, false, 1.0f, false, false));
        assertFalse(BlockDominionRules.canPickUp(false, true, false, 0.0f, false, false));
        assertFalse(BlockDominionRules.canPickUp(false, false, true, 2.5f, false, false));
        assertFalse(BlockDominionRules.canPickUp(false, false, false, -1.0f, false, false));
        assertFalse(BlockDominionRules.canPickUp(false, false, false, 1.5f, true, false));
        assertFalse(BlockDominionRules.canPickUp(false, false, false, 1.5f, false, true));
    }

    @Test
    void allowUnbreakablePermitsBedrockWhileStillBlockingFluidsTileEntitiesAndNonFullBlocks() {
        assertFalse(BlockDominionRules.canPickUp(false, false, false, -1.0f, false, false, true, false));
        assertTrue(BlockDominionRules.canPickUp(false, false, false, -1.0f, false, false, true, true));
        assertTrue(BlockDominionRules.canPickUp(false, false, false, -1.0f, false, true, true, true));
        assertFalse(BlockDominionRules.canPickUp(true, false, false, -1.0f, false, false, true, true));
        assertFalse(BlockDominionRules.canPickUp(false, true, false, -1.0f, false, false, true, true));
        assertFalse(BlockDominionRules.canPickUp(false, false, true, -1.0f, false, false, true, true));
        assertFalse(BlockDominionRules.canPickUp(false, false, false, -1.0f, true, false, true, true));
        assertFalse(BlockDominionRules.canPickUp(false, false, false, -1.0f, false, true, false, true));
    }

    @Test
    void rapidFireAcceleratesDownToMinimumCadence() {
        assertEquals(6, BlockDominionRules.rapidFireInterval(0));
        assertEquals(6, BlockDominionRules.rapidFireInterval(1));
        assertTrue(BlockDominionRules.rapidFireInterval(4) < BlockDominionRules.rapidFireInterval(1));
        assertEquals(2, BlockDominionRules.rapidFireInterval(12));
        assertEquals(2, BlockDominionRules.rapidFireInterval(100));
    }

    @Test
    void volleyReleaseOrderStartsAtCenterAndCoversEveryBlockOnce() {
        assertArrayEquals(new int[0], BlockDominionRules.volleyReleaseOrder(0));
        assertArrayEquals(new int[]{0}, BlockDominionRules.volleyReleaseOrder(1));
        int[] order = BlockDominionRules.volleyReleaseOrder(32);
        assertEquals(32, order.length);
        assertEquals(16, order[0]);
        Set<Integer> seen = new HashSet<>();
        for (int idx : order) {
            assertTrue(idx >= 0 && idx < 32);
            assertTrue(seen.add(idx));
        }
    }

    @Test
    void spiralDropColumnsStayAtLeastTwoBlocksApartWithNoDuplicates() {
        int[][] offsets = BlockDominionRules.spiralDropOffsets(32);
        assertEquals(32, offsets.length);
        for (int i = 0; i < offsets.length; i++) {
            assertFalse(offsets[i][0] == 0 && offsets[i][1] == 0, "Never drops directly on player column");
            for (int j = i + 1; j < offsets.length; j++) {
                int dx = offsets[i][0] - offsets[j][0];
                int dz = offsets[i][1] - offsets[j][1];
                assertTrue(dx * dx + dz * dz >= 4, "Minimum 2-block spacing violated");
            }
        }
    }

    @Test
    void damageAbsorptionPriorityAndRules() {
        // Void / /kill always passes through
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, true, true, false, false, false));
        // Cutscene / creative already invulnerable does not spend a block
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, true, false, true, false, false));
        // Own Block Dominion projectile damage is negated for free
        assertEquals(BlockDominionRules.AbsorbResult.FREE_INVULN,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, true, false));
        // Post-parry 0.5s i-frame window absorbs for free
        assertEquals(BlockDominionRules.AbsorbResult.FREE_INVULN,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, false, true));
        // Manual mode consumes 1 reserve block if available
        assertEquals(BlockDominionRules.AbsorbResult.CONSUME_RESERVE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 1, false, false, false, false, false));
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 0, false, false, false, false, false));
        // Auto mode pulls a nearby block if one exists
        assertEquals(BlockDominionRules.AbsorbResult.CONSUME_AUTO_BLOCK,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.AUTO, 0, true, false, false, false, false));
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.AUTO, 0, false, false, false, false, false));
        // Off mode never absorbs
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.OFF, 10, true, false, false, false, false));

        // Damage-scaled parry cost: <=8 dmg = 1 block, heavier hits cost proportionally more, excess bleeds through
        assertEquals(1, BlockDominionRules.parryBlockCost(1.0f));
        assertEquals(1, BlockDominionRules.parryBlockCost(8.0f));
        assertEquals(2, BlockDominionRules.parryBlockCost(12.0f));
        assertEquals(3, BlockDominionRules.parryBlockCost(24.0f));
        assertEquals(10, BlockDominionRules.parryBlockCost(80.0f));
        assertEquals(0.0f, BlockDominionRules.parryBleedThroughDamage(24.0f, 3), 1e-4f);
        assertEquals(8.0f, BlockDominionRules.parryBleedThroughDamage(24.0f, 2), 1e-4f);
        assertEquals(116.0f, BlockDominionRules.parryBleedThroughDamage(500.0f, 48), 1e-4f);

        // High-speed wing-blade flyby slash rules
        assertEquals(0.0, BlockDominionRules.wingSlashHalfSpan(5), 1e-6);
        assertTrue(BlockDominionRules.wingSlashHalfSpan(48) > BlockDominionRules.wingSlashHalfSpan(6));
        assertEquals(0.0f, BlockDominionRules.wingSlashDamage(0.5, 45f, 1f, true), 1e-4f);

        // PvP wing duration cap & dive-landing cooldown rules
        assertFalse(BlockDominionRules.wingFlightExpired(500, 0));
        assertFalse(BlockDominionRules.wingFlightExpired(199, 200));
        assertTrue(BlockDominionRules.wingFlightExpired(200, 200));
        assertTrue(BlockDominionRules.shouldStartLandingCooldown(true, true, false));
        assertTrue(BlockDominionRules.shouldStartLandingCooldown(true, false, true));
        assertFalse(BlockDominionRules.shouldStartLandingCooldown(true, false, false));
        assertFalse(BlockDominionRules.shouldStartLandingCooldown(false, true, true));
        float swoopMob = BlockDominionRules.wingSlashDamage(1.1, 45f, 1f, true);
        float machMob = BlockDominionRules.wingSlashDamage(2.4, 45f, 1f, true);
        float machPlayer = BlockDominionRules.wingSlashDamage(2.4, 45f, 1f, false);
        assertTrue(swoopMob > 15f && machMob > swoopMob && machMob > machPlayer);
    }

    @Test
    void recallWindowHonorsThirtySecondLimitAndExcludesDeath() {
        assertTrue(BlockDominionRules.canRecall(1000, 1000, false));
        assertTrue(BlockDominionRules.canRecall(1600, 1000, false));
        assertFalse(BlockDominionRules.canRecall(1601, 1000, false));
        assertFalse(BlockDominionRules.canRecall(1010, 1000, true));
        assertFalse(BlockDominionRules.canRecall(1000, -1, false));
    }

    @Test
    void formationsProduceFiniteOffsetsAndCompactStowScale() {
        Vec3 look = new Vec3(0, 0, 1);
        for (int count : new int[]{4, 14, 32}) {
            for (int i = 0; i < count; i++) {
                Vec3 orbit = BlockDominionRules.formationOffset(i, count, 12.5, look, false, 1f, false, 0f);
                Vec3 stow = BlockDominionRules.formationOffset(i, count, 12.5, look, true, 0f, false, 0f);
                Vec3 fan = BlockDominionRules.formationOffset(i, count, 12.5, look, false, 1f, true, 1f);
                assertTrue(Double.isFinite(orbit.x) && Double.isFinite(orbit.y) && Double.isFinite(orbit.z));
                assertTrue(Double.isFinite(stow.x) && Double.isFinite(stow.y) && Double.isFinite(stow.z));
                assertTrue(Double.isFinite(fan.x) && Double.isFinite(fan.y) && Double.isFinite(fan.z));
                assertTrue(stow.z < 0, "Stowed cluster stays behind shoulder");
            }
        }
        assertTrue(BlockDominionRules.blockScale(true, 0f, false, 0f) < BlockDominionRules.blockScale(false, 1f, false, 0f));
    }

    @Test
    void freeFlightAcceleratesBoostsAndSmoothlyDeceleratesToHover() {
        Vec3 look = new Vec3(0, 0.2, 1).normalize();
        Vec3 vel = Vec3.ZERO;
        // Cruise acceleration
        for (int t = 0; t < 20; t++) {
            vel = BlockDominionRules.stepFlightVelocity(vel, look, 1, 0, 0, false);
        }
        assertEquals(BlockDominionRules.FLIGHT_CRUISE_SPEED, vel.length(), 0.02);
        assertTrue(vel.y > 0.05 && vel.z > 0.5, "Follows 3D look vector");

        // Sprint Mach boost accelerates past cruise speed
        Vec3 boosted = vel;
        for (int t = 0; t < 20; t++) {
            boosted = BlockDominionRules.stepFlightVelocity(boosted, look, 1, 0, 0, true);
        }
        assertEquals(BlockDominionRules.FLIGHT_BOOST_SPEED, boosted.length(), 0.02);
        assertTrue(boosted.length() > vel.length() * 1.8);

        // Releasing keys smoothly decelerates to hover
        Vec3 braking = boosted;
        for (int t = 0; t < 40; t++) {
            braking = BlockDominionRules.stepFlightVelocity(braking, look, 0, 0, 0, false);
        }
        assertEquals(0.0, braking.length(), 1e-6);
    }

    @Test
    void airStepStairsCatchesFallHoldsStillAndSupportsAscendingAndDescendingWalk() {
        Vec3 falling = new Vec3(0.2, -0.8, 0.0);
        Vec3 stepped = BlockDominionRules.stepAirStairsVelocity(falling, 0.2, false);
        assertTrue(stepped.y > falling.y && stepped.y >= BlockDominionRules.STAIR_DESCEND_VY - 0.3);

        Vec3 standing = BlockDominionRules.stepAirStairsVelocity(new Vec3(0, -0.5, 0), 0.0, false);
        assertTrue(standing.y > -0.25, "Catches fall when hovering on step");

        Vec3 hopped = BlockDominionRules.stepAirStairsVelocity(new Vec3(0.1, -0.1, 0.1), 0.14, true);
        assertEquals(BlockDominionRules.STAIR_HOP_VY, hopped.y, 1e-6);

        // Slow walking descent settles calmly toward STAIR_DESCEND_VY
        Vec3 desc = new Vec3(0.18, -0.35, 0.0);
        for (int t = 0; t < 10; t++) {
            desc = BlockDominionRules.stepAirStairsVelocity(desc, 0.18, false, false);
        }
        assertEquals(BlockDominionRules.STAIR_DESCEND_VY, desc.y, 0.01);

        // Ascending sky stairs climbs smoothly toward STAIR_ASCEND_VY while walking + holding Space
        Vec3 asc = new Vec3(0.18, 0.0, 0.0);
        for (int t = 0; t < 10; t++) {
            asc = BlockDominionRules.stepAirStairsVelocity(asc, 0.18, true, true);
        }
        assertEquals(BlockDominionRules.STAIR_ASCEND_VY, asc.y, 0.01);
        assertTrue(asc.y > 0.14, "Ascending stairs climbs smoothly upward");
    }

    @Test
    void elytraGlideDivesToBuildSpeedClimbsSafelyAndJetBoosts() {
        // Diving accelerates above minimum glide speed
        Vec3 diveLook = new Vec3(0, -0.5, 0.866).normalize();
        Vec3 vel = new Vec3(0, 0, BlockDominionRules.GLIDE_MIN_SPEED);
        for (int t = 0; t < 15; t++) {
            vel = BlockDominionRules.stepGlideVelocity(vel, diveLook, 0, false);
        }
        assertTrue(vel.length() > BlockDominionRules.GLIDE_MIN_SPEED + 0.18, "Diving must build airspeed");

        // Pulling up trades speed for climb without stalling below GLIDE_MIN_SPEED
        Vec3 climbLook = new Vec3(0, 0.55, 0.835).normalize();
        Vec3 climbed = vel;
        for (int t = 0; t < 25; t++) {
            climbed = BlockDominionRules.stepGlideVelocity(climbed, climbLook, 0, false);
        }
        assertTrue(climbed.y > 0.15, "Pulling up converts glide into upward climb");
        assertTrue(climbed.length() >= BlockDominionRules.GLIDE_MIN_SPEED - 0.05, "Glide never stalls below minimum speed");

        // Rocket boost drives speed toward GLIDE_MAX_SPEED
        Vec3 levelLook = new Vec3(0, 0.05, 1).normalize();
        Vec3 jet = climbed;
        for (int t = 0; t < 25; t++) {
            jet = BlockDominionRules.stepGlideVelocity(jet, levelLook, 0, true);
        }
        assertEquals(BlockDominionRules.GLIDE_MAX_SPEED, jet.length(), 0.04);

        // Tactical depth: 24 blocks flies noticeably slower than a full 48-block armada in both Hover and Glide
        assertTrue(BlockDominionRules.wingSpeedScale(6) < BlockDominionRules.wingSpeedScale(24));
        assertTrue(BlockDominionRules.wingSpeedScale(24) < BlockDominionRules.wingSpeedScale(48));
        assertEquals(1.0, BlockDominionRules.wingSpeedScale(48), 1e-6);

        Vec3 glide24 = new Vec3(0, 0, BlockDominionRules.GLIDE_MIN_SPEED);
        Vec3 glide48 = new Vec3(0, 0, BlockDominionRules.GLIDE_MIN_SPEED);
        Vec3 hover24 = Vec3.ZERO;
        Vec3 hover48 = Vec3.ZERO;
        for (int t = 0; t < 28; t++) {
            glide24 = BlockDominionRules.stepGlideVelocity(glide24, levelLook, 0, true, 24);
            glide48 = BlockDominionRules.stepGlideVelocity(glide48, levelLook, 0, true, 48);
            hover24 = BlockDominionRules.stepFlightVelocity(hover24, levelLook, 1, 0, 0, true, 24);
            hover48 = BlockDominionRules.stepFlightVelocity(hover48, levelLook, 1, 0, 0, true, 48);
        }
        assertTrue(glide48.length() > glide24.length() + 0.30,
                "Full 48-block Glide Jet must outpace 24-block wings (" + glide48.length() + " vs " + glide24.length() + ")");
        assertTrue(hover48.length() > hover24.length() + 0.28,
                "Full 48-block Hover Mach must outpace 24-block wings (" + hover48.length() + " vs " + hover24.length() + ")");
        assertTrue(glide48.length() > 2.10, "Peak 48-block Glide max speed exceeds 2.10 blocks/tick");

        // Deliberate multi-tier Meteor Strike Dive escalation (short/shallow dips NEVER accidentally ignite!)
        assertEquals(0, BlockDominionRules.meteorDiveTier(8, 10.0, 48));
        assertEquals(0, BlockDominionRules.meteorDiveTier(16, 10.0, 48));
        assertEquals(1, BlockDominionRules.meteorDiveTier(16, 18.0, 48));
        assertEquals(2, BlockDominionRules.meteorDiveTier(26, 36.0, 48));
        assertEquals(3, BlockDominionRules.meteorDiveTier(40, 64.0, 48));
        assertTrue(BlockDominionRules.meteorDiveCharge(40, 64.0, 48) > BlockDominionRules.meteorDiveCharge(40, 64.0, 12));

        // Block consumption per Meteor Strike tier (Tier 3 CATACLYSM sacrifices 100% of reserve!)
        assertEquals(12, BlockDominionRules.meteorBlockCost(1, 48));
        assertEquals(26, BlockDominionRules.meteorBlockCost(2, 48));
        assertEquals(48, BlockDominionRules.meteorBlockCost(3, 48));
        assertTrue(BlockDominionRules.meteorBlockCost(1, 48) < BlockDominionRules.meteorBlockCost(2, 48));
        assertTrue(BlockDominionRules.meteorBlockCost(2, 48) < BlockDominionRules.meteorBlockCost(3, 48));
    }

    @Test
    void wingMaxSpeedSettingScalesHoverAndGlideSafelyAcrossRange() {
        float prev = net.godwand.config.GodWandConfig.SERVER.blockDominionWingMaxSpeedBps;
        Vec3 levelLook = new Vec3(0, 0.05, 1).normalize();
        try {
            // Minimum speed (20 blocks/s) with minimum flight blocks (6) must never fail Mth.clamp in Glide or Hover.
            net.godwand.config.GodWandConfig.SERVER.blockDominionWingMaxSpeedBps = 20.0f;
            Vec3 slowGlideMin = new Vec3(0, 0, 0.2);
            Vec3 slowHover = Vec3.ZERO;
            Vec3 slowGlide = new Vec3(0, 0, 0.2);
            for (int t = 0; t < 35; t++) {
                slowGlideMin = BlockDominionRules.stepGlideVelocity(slowGlideMin, levelLook, 0, false, BlockDominionRules.MIN_FLIGHT_BLOCKS);
                slowHover = BlockDominionRules.stepFlightVelocity(slowHover, levelLook, 1, 0, 0, true, 48);
                slowGlide = BlockDominionRules.stepGlideVelocity(slowGlide, levelLook, 0, true, 48);
            }
            assertTrue(Double.isFinite(slowGlideMin.length()) && slowGlideMin.length() > 0.05);

            net.godwand.config.GodWandConfig.SERVER.blockDominionWingMaxSpeedBps = 62.0f;
            Vec3 defHover = Vec3.ZERO;
            Vec3 defGlide = new Vec3(0, 0, BlockDominionRules.GLIDE_MIN_SPEED);
            for (int t = 0; t < 35; t++) {
                defHover = BlockDominionRules.stepFlightVelocity(defHover, levelLook, 1, 0, 0, true, 48);
                defGlide = BlockDominionRules.stepGlideVelocity(defGlide, levelLook, 0, true, 48);
            }

            net.godwand.config.GodWandConfig.SERVER.blockDominionWingMaxSpeedBps = 100.0f;
            Vec3 fastHover = Vec3.ZERO;
            Vec3 fastGlide = new Vec3(0, 0, BlockDominionRules.GLIDE_MIN_SPEED);
            for (int t = 0; t < 35; t++) {
                fastHover = BlockDominionRules.stepFlightVelocity(fastHover, levelLook, 1, 0, 0, true, 48);
                fastGlide = BlockDominionRules.stepGlideVelocity(fastGlide, levelLook, 0, true, 48);
            }

            assertTrue(slowHover.length() < defHover.length() && defHover.length() < fastHover.length(),
                    "Hover top speed must scale with wing speed setting (" + slowHover.length() + " < " + defHover.length() + " < " + fastHover.length() + ")");
            assertTrue(slowGlide.length() < defGlide.length() && defGlide.length() < fastGlide.length(),
                    "Glide top speed must scale with wing speed setting (" + slowGlide.length() + " < " + defGlide.length() + " < " + fastGlide.length() + ")");
        } finally {
            net.godwand.config.GodWandConfig.SERVER.blockDominionWingMaxSpeedBps = prev;
        }
    }

    @Test
    void liquidStrideBuoysPlayerAndKineticDeflectReversesProjectilesTowardShooter() {
        Vec3 dipped = BlockDominionRules.stepLiquidStrideVelocity(new Vec3(0.2, -0.3, 0.0), 63.7, 63.96, false);
        assertTrue(dipped.y > 0.05, "Lifts player smoothly back onto liquid surface");
        Vec3 jumped = BlockDominionRules.stepLiquidStrideVelocity(new Vec3(0.2, 0.0, 0.0), 63.96, 63.96, true);
        assertEquals(0.42, jumped.y, 1e-6);

        // Kinetic Deflect aims straight back toward shooter at amplified speed
        Vec3 incoming = new Vec3(0.0, 0.0, -1.6);
        Vec3 deflected = BlockDominionRules.deflectVelocity(incoming, new Vec3(0, 1.4, 2.0), new Vec3(0, 1.5, 10.0), 1.85);
        assertTrue(deflected.z > 2.0, "Deflected arrow flies strongly back toward shooter");

        // Fallback without shooter reverses incoming trajectory
        Vec3 reversed = BlockDominionRules.deflectVelocity(incoming, new Vec3(0, 1.4, 2.0), null, 1.85);
        assertTrue(reversed.z > 2.0);
    }

    @Test
    void monolithCageConsumesEightBlocksAndAllowsThreeSimultaneousCages() {
        assertEquals(8, BlockDominionRules.CAGE_BLOCK_COST);
        assertEquals(8, BlockDominionRules.CAGE_MIN_BLOCKS);
        assertEquals(8, BlockDominionRules.CAGE_BLOCK_COUNT);
        assertEquals(3, BlockDominionRules.CAGE_MAX_ACTIVE);
    }

    @Test
    void pickupRejectsNonFullCubeBlocksAndVolleyScalesWithCharge() {
        // Non-full-shape blocks (grass, flowers, fire, snow layers, torches) are rejected
        assertFalse(BlockDominionRules.canPickUp(false, false, false, 0.0f, false, false, false));
        assertTrue(BlockDominionRules.canPickUp(false, false, false, 1.5f, false, false, true));

        // Partial Myriad Volley charge fires only part of the reserve; full charge fires 100%
        assertEquals(0, BlockDominionRules.volleyShotCount(2, 48));
        int tap = BlockDominionRules.volleyShotCount(4, 48);
        int half = BlockDominionRules.volleyShotCount(12, 48);
        int almost = BlockDominionRules.volleyShotCount(19, 48);
        int full = BlockDominionRules.volleyShotCount(20, 48);
        assertTrue(tap > 0 && tap < half, "Tap charge fires small subset (" + tap + ")");
        assertTrue(half < almost && almost < 48, "Partial charge keeps remaining blocks (" + half + " -> " + almost + ")");
        assertEquals(48, full, "Full charge unleashes all 48 blocks");
    }

    @Test
    void steepDiveStrafeUsesYawForwardWithoutGimbalLockOrBackwardKick() {
        // Looking straight down (pitch = 90 deg) while facing East (+X): true right is South (+Z), NOT world +X!
        Vec3 straightDown = new Vec3(0.0, -1.0, 0.0);
        Vec3 yawEast = new Vec3(1.0, 0.0, 0.0);
        Vec3 diveVel = new Vec3(0.0, -1.8, 0.0);

        Vec3 glideRight = BlockDominionRules.stepGlideVelocity(diveVel, straightDown, yawEast, 1, true, 48);
        assertTrue(glideRight.y < -1.5, "Glide dive stays plunging strongly downward when pressing D");
        assertTrue(glideRight.z > 0.05 && Math.abs(glideRight.x) < 0.05,
                "Pressing D while facing East steers purely South (+Z), zero backward kick: " + glideRight);

        Vec3 hoverRight = BlockDominionRules.stepFlightVelocity(diveVel, straightDown, yawEast, 0, 1, 0, true, 48);
        assertTrue(hoverRight.y < -1.5, "Hover dive keeps downward plunge when tapping D");
        assertTrue(hoverRight.z > 0.05 && Math.abs(hoverRight.x) < 0.05,
                "Hover dive strafe respects player yaw with zero backward drift: " + hoverRight);
    }

    @Test
    void autoDefenseToggleGatesAbsorptionAndMeteorScatterScalesByTier() {
        assertTrue(BlockDominionRules.isAutoDefenseActive(false, false), "Walking on foot still auto-defends when Wings Auto-Defense is OFF");
        assertTrue(BlockDominionRules.isAutoDefenseActive(false, true));
        assertTrue(BlockDominionRules.isAutoDefenseActive(true, true));
        assertFalse(BlockDominionRules.isAutoDefenseActive(true, false), "Flying on Block Wings respects Wings Auto-Defense OFF");

        assertEquals(BlockDominionRules.AbsorbResult.CONSUME_RESERVE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, false, false,
                        BlockDominionRules.isAutoDefenseActive(false, false)));
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, false, false,
                        BlockDominionRules.isAutoDefenseActive(true, false)));
        assertEquals(BlockDominionRules.AbsorbResult.CONSUME_RESERVE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, false, false, true));
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, false, false, false));
        assertEquals(BlockDominionRules.AbsorbResult.NONE,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.AUTO, 0, true, false, false, false, false, false));
        // Own-block & post-parry i-frames stay active even when auto-defense is off
        assertEquals(BlockDominionRules.AbsorbResult.FREE_INVULN,
                BlockDominionRules.decideAbsorb(BlockDominionRules.Mode.MANUAL, 10, false, false, false, true, false, false));

        assertEquals(0, BlockDominionRules.meteorScatterCount(1, 0));
        assertEquals(0, BlockDominionRules.meteorScatterCount(0, 12));
        assertEquals(5, BlockDominionRules.meteorScatterCount(1, 16));
        assertEquals(10, BlockDominionRules.meteorScatterCount(2, 24));
        assertEquals(16, BlockDominionRules.meteorScatterCount(3, 48));
        assertEquals(7, BlockDominionRules.meteorScatterCount(3, 7));
    }

    @Test
    void steepMeteorDiveReachesHigherMaxSpeedAndExitsPromptlyWhenDecelerating() {
        Vec3 down = new Vec3(0.0, -1.0, 0.0);

        Vec3 hoverBoostDive = Vec3.ZERO;
        for (int t = 0; t < 24; t++) {
            hoverBoostDive = BlockDominionRules.stepFlightVelocity(hoverBoostDive, down, 1, 0, 0, true, 48);
        }
        assertTrue(hoverBoostDive.length() > BlockDominionRules.FLIGHT_BOOST_SPEED + 0.25,
                "Boosted steep Hover dive should accelerate slightly faster than old boost speed: " + hoverBoostDive.length());
        assertEquals(BlockDominionRules.FLIGHT_DIVE_MAX_SPEED, hoverBoostDive.length(), 0.05);

        Vec3 hoverCruiseDive = Vec3.ZERO;
        for (int t = 0; t < 24; t++) {
            hoverCruiseDive = BlockDominionRules.stepFlightVelocity(hoverCruiseDive, down, 1, 0, 0, false, 48);
        }
        assertTrue(hoverCruiseDive.length() > BlockDominionRules.FLIGHT_CRUISE_SPEED + 0.35,
                "Unboosted steep Hover dive should accelerate slightly faster than old cruise speed: " + hoverCruiseDive.length());
        assertEquals(BlockDominionRules.FLIGHT_DIVE_CRUISE_SPEED, hoverCruiseDive.length(), 0.05);

        Vec3 glideBoostDive = new Vec3(0.0, -BlockDominionRules.GLIDE_MIN_SPEED, 0.0);
        for (int t = 0; t < 24; t++) {
            glideBoostDive = BlockDominionRules.stepGlideVelocity(glideBoostDive, down, 0, true, 48);
        }
        assertTrue(glideBoostDive.length() > 2.95,
                "Boosted steep Glide dive should accelerate past 2.95 b/t: " + glideBoostDive.length());
        assertEquals(BlockDominionRules.GLIDE_DIVE_MAX_SPEED, glideBoostDive.length(), 0.05);

        // Releasing movement keys after a full Tier 3 dive decelerates & steps down tiers immediately instead of lingering
        int diveTicks = BlockDominionRules.METEOR_DIVE_MAX_TICKS;
        Vec3 brakeVel = hoverBoostDive;
        int prevTier = BlockDominionRules.meteorDiveTier(diveTicks, 70.0, 48, -brakeVel.y);
        assertEquals(3, prevTier);
        boolean sawStepDown = false;
        int ticksToExit = -1;
        for (int t = 1; t <= 12; t++) {
            brakeVel = BlockDominionRules.stepFlightVelocity(brakeVel, down, 0, 0, 0, false, 48);
            boolean stillDiving = BlockDominionRules.isSteepMeteorDive(down, brakeVel, false);
            diveTicks = BlockDominionRules.stepMeteorDiveTicks(diveTicks, stillDiving, brakeVel);
            int tier = BlockDominionRules.meteorDiveTier(diveTicks, 70.0, 48, -brakeVel.y);
            assertTrue(tier <= prevTier, "Meteor tier must not jump upward while decelerating");
            if (tier < 3 && tier > 0) sawStepDown = true;
            prevTier = tier;
            if (diveTicks == 0 && tier == 0 && ticksToExit < 0) {
                ticksToExit = t;
            }
        }
        assertTrue(sawStepDown, "Decelerating from Tier 3 steps down smoothly before exiting");
        assertTrue(ticksToExit > 0 && ticksToExit <= 10,
                "Meteor dive must exit within 10 ticks of releasing keys (exited at tick " + ticksToExit + ")");

        // Stationary or slow hovering downward speed never stays stuck in Meteor Dive
        assertEquals(0, BlockDominionRules.stepMeteorDiveTicks(30, false, Vec3.ZERO));
        assertEquals(0, BlockDominionRules.stepMeteorDiveTicks(30, false, new Vec3(0.0, -0.3, 0.0)));
        assertEquals(0, BlockDominionRules.meteorDiveTier(40, 70.0, 48, 0.0));
        assertEquals(0, BlockDominionRules.meteorDiveTier(40, 70.0, 48, 0.3));
    }

    @Test
    void meteorDiveDamageScalesDramaticallyWithTierAndReserve() {
        float t1Min = BlockDominionRules.meteorStrikeBaseDamage(1, 0.0f, 12, 45.0f, 1.0f);
        float t1Full = BlockDominionRules.meteorStrikeBaseDamage(1, 1.0f, 48, 45.0f, 1.0f);
        float t2 = BlockDominionRules.meteorStrikeBaseDamage(2, 0.7f, 48, 45.0f, 1.0f);
        float t3 = BlockDominionRules.meteorStrikeBaseDamage(3, 1.0f, 48, 45.0f, 1.0f);
        assertEquals(0.0f, BlockDominionRules.meteorStrikeBaseDamage(0, 1.0f, 48, 45.0f, 1.0f));
        assertTrue(t1Min >= 55.0f && t1Full > t1Min);
        assertTrue(t2 > t1Full * 1.6f);
        assertTrue(t3 >= 450.0f && t3 > t2 * 1.6f);
    }
}
