package net.godwand.neoforge.client.crimson;

import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.skill.KiServer;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KiClientTest {
    private static KiClient.Cue sphere(int age) {
        return new KiClient.Cue(new Fx(Kind.KI_BOMB, 42, new Vec3(2, 30, -3),
                new Vec3(2, 0, 80), 0, 20, KiServer.BOMB_IMPACT, age, KiServer.BOMB_THROW));
    }

    @Test void awakeningShakesWhilePowerPoursOutAndStopsBeforeTheCasterStandsAtEase() {
        for (double t = 12; t < 168; t += .25) assertTrue(KiClient.rumble(t) > .3, "still at " + t);
        assertTrue(KiClient.rumble(62.5) > 1.5 && KiClient.rumble(62.5) > 2 * KiClient.rumble(20));
        for (double t = 181; t < 290; t += .25) assertEquals(0, KiClient.rumble(t), 1e-9);
        assertTrue(KiClient.rumble(KiClient.SECOND_BURST + .5) > 1.5 * KiClient.rumble(KiClient.SECOND_BURST - 3), "the second burst is felt");
    }

    @Test void stagingLingersAtTheReleaseWithoutEverRunningBack() {
        assertEquals(62, KiClient.stage(62));
        assertEquals(220, KiClient.stage(KiServer.CUTSCENE), 1e-9);
        for (double t = 0; t < 300; t += .25) {
            double step = KiClient.stage(t + .25) - KiClient.stage(t);
            assertTrue(step > 0 && step <= .25 + 1e-9, "at " + t);
        }
    }

    @Test void bodyLeavesAsStreaksAndComesBackWhole() {
        assertEquals(0, KiClient.leaving(0).share(), 1e-9);
        assertTrue(KiClient.leaving(0).body() && !KiClient.leaving(1).body());
        // Nothing of the body is missing for a moment when the server hands over, and nothing is left at the end.
        assertTrue(KiClient.leaving(.42).share() > .95 && KiClient.arriving(2.39).share() > .95);
        assertEquals(KiClient.leaving(1.1).share(), KiClient.left(0).share(), .02);
        assertEquals(0, KiClient.left(4).share(), 1e-9);
        assertTrue(!KiClient.arriving(0).body() && KiClient.arriving(6).body());
        assertEquals(0, KiClient.arriving(6).share(), 1e-9);
    }

    @Test void aLeanCutShortDoesNotStayOnTheModel() {
        var m = new net.minecraft.client.model.PlayerModel<net.minecraft.world.entity.LivingEntity>(
                net.minecraft.client.model.geom.builders.LayerDefinition.create(net.minecraft.client.model.PlayerModel.createMesh(
                        net.minecraft.client.model.geom.builders.CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);
        m.body.zRot = m.head.zRot = .3f;
        m.body.x = m.head.z = 4;
        KiClient.straighten(m);
        assertEquals(0, m.body.zRot + m.head.zRot + m.body.x + m.head.z);
    }

    @Test void dustWaitsOutTheGapsBetweenBatchesAndNeverClosesAgain() {
        assertFalse(KiClient.lifts(false, 3, 60));
        assertFalse(KiClient.lifts(true, 200, 2), "a new blast starts covered");
        assertTrue(KiClient.lifts(false, 8, 60));
        assertTrue(KiClient.lifts(true, 0, 61));
    }

    @Test void aLedgeThatLastsOneTickDoesNotHalveTheBeam() {
        double shown = KiClient.settle(40, 12, 1);
        assertTrue(shown > 26, "one tick keeps most of it: " + shown);
        assertEquals(40, KiClient.settle(shown, 40, 4), 1);
        assertEquals(12, KiClient.settle(40, 12, 9), .5);
    }

    @Test void waveClimbsBeforeAnObstructionAndLeavesOpenShotsAlone() {
        assertEquals(0, KiClient.waveLift(1));
        assertEquals(1, KiClient.waveLift(.5));
        assertTrue(KiClient.waveLift(.84) > KiClient.waveLift(.96));
    }

    @Test void dodgeTorsoEndsAtTheBeltEvenDuringTwistedCrouches() {
        Vec3 hips = new Vec3(0,14,1);
        for (int i=0; i<=20; i++) {
            float x=.91f*i/20, y=.34f-.62f*i/20;
            float z = .13f*i/20;
            Vec3 neck = KiClient.neckFromHips(hips,x,y,z);
            double dx = 12*Math.sin(x)*Math.sin(y), dy = 12*Math.cos(x);
            Vec3 belt = neck.add(dx*Math.cos(z)-dy*Math.sin(z), dx*Math.sin(z)+dy*Math.cos(z),
                    12*Math.sin(x)*Math.cos(y));
            assertEquals(0, hips.distanceTo(belt), .00001);
        }
    }

    @Test void sideStepsAndPivotsKeepTheFaceTowardsTheAttack() {
        for (int i : new int[]{1,2}) {
            for (int delta : new int[]{-75,75}) {
                assertTrue(Math.abs(delta + KiClient.slipYaw(i,4,delta)) < 20);
                assertEquals(0,KiClient.slipYaw(i,11,delta),1e-6);
            }
        }
        for (int i : new int[]{4,5}) {
            assertTrue(Math.abs(75+KiClient.slipYaw(i,4,75)) < 35);
            assertEquals(0,KiClient.slipYaw(i,11,75),1e-6);
        }
    }

    @Test void wakesFadeOnTheFaceAtAnyDepth() {
        Vec3 head = new Vec3(0,1,4);
        assertEquals(0,KiClient.faceClearance(Vec3.ZERO,head,head.scale(.4)));
        assertEquals(0,KiClient.faceClearance(Vec3.ZERO,head,head.scale(2)));
        assertEquals(1,KiClient.faceClearance(Vec3.ZERO,head,head.add(1,0,0)));
    }

    @Test void shedParticlesStayBehindAndNeverBridgeATeleport() {
        var trail = new KiClient.Trail();
        for (int i=0;i<7;i++) trail.advance(new Vec3(i,0,0),true);
        assertEquals(3.25,trail.origin(Vec3.ZERO,2,.25f).x,1e-6);
        assertEquals(3.25,trail.origin(Vec3.ZERO,2.5,.75f).x,1e-6);
        var fast = new KiClient.Trail();
        for (int i=0;i<9;i++) fast.advance(new Vec3(3*i,80,0),false);
        assertEquals(24-3*4, fast.origin(new Vec3(24,80,0),4,1).x, 1e-6, "left behind in fast flight");
        fast.advance(new Vec3(27,80,0),false);
        assertEquals(24-3*4, fast.origin(new Vec3(27,80,0),5,1).x, 1e-6, "and stays there a tick later");
        Vec3 landing = new Vec3(60,1,-10);
        trail.advance(landing,true);
        assertEquals(landing,trail.origin(landing,12,.75f));
    }

    @Test void theFlameBendsOntoTheFlownPath() {
        var trail = new KiClient.Trail();
        Vec3 back = new Vec3(-1, 0, 0);
        assertNull(trail.bend(back, 1));
        for (int i = 0; i < 12; i++) trail.soar(new Vec3(1.2 * i, 80, 0), 1);
        assertEquals(0, trail.bend(back, 1).length(), 1e-6, "straight on");
        trail = new KiClient.Trail();
        // A steady turn: the path behind him lies to one side of the body.
        for (int i = 0; i < 30; i++) trail.soar(new Vec3(20 * Math.sin(.05 * (i - 29)), 80, 20 * (1 - Math.cos(.05 * (i - 29)))), 1);
        Vec3 bend = trail.bend(back, 1);
        double late = 5, swing = .5 * late * late / (late + 1) * bend.z, path = 20 * (1 - Math.cos(Math.asin((late + .8) / 20)));
        assertEquals(path, swing, .12, "the flame meets the trail");
    }

    @Test void aFastStretchOfTheTrailIsFilledIn() {
        var air = new Vec3[]{new Vec3(6, 0, 0), new Vec3(1, 0, 0), new Vec3(.5, 0, 0), Vec3.ZERO};
        assertArrayEquals(new double[]{0, .2, .4, .6, .8, 1, 2}, KiClient.strides(air, 1), 1e-9);
    }

    @Test void onlyTheOuterContourOfAGhostIsDrawn() {
        var ahead = new org.joml.Matrix4f().translation(0, 0, -5);
        var trunk = new KiClient.Slab(ahead, new float[]{-1, -1, -.5f}, new float[]{1, 1, .5f});
        assertEquals(4, KiClient.contour(java.util.List.of(trunk)).size(), "seen head-on, four edges");
        var arm = new KiClient.Slab(ahead, new float[]{1, -1, -.5f}, new float[]{2, 1, .5f});
        for (var line : KiClient.contour(java.util.List.of(trunk, arm)))
            assertFalse(Math.abs(line[0].x - 1) < 1e-3 && Math.abs(line[1].x - 1) < 1e-3, "a line between trunk and arm");
    }

    @Test void aKickIntoFastFlightIsSeenOnceAndRunsOut() {
        assertEquals(0, KiClient.rush(-1));
        assertTrue(KiClient.rush(0) > 2 && KiClient.rush(KiClient.RUSH) == 0);
        for (int t = 0; t < KiClient.RUSH; t++) assertTrue(KiClient.rush(t + 1) <= KiClient.rush(t));
        var trail = new KiClient.Trail();
        double x = 0;
        for (int i = 0; i < 9; i++) trail.advance(new Vec3(x += .9, 80, 0), false);
        assertFalse(trail.surges(), "cruising");
        trail.advance(new Vec3(x += 3.4, 80, 0), false);
        assertTrue(trail.surges(), "kicked");
        for (int i = 0; i < 9; i++) trail.advance(new Vec3(x += 2.4, 80, 0), false);
        assertFalse(trail.surges(), "steady fast flight");
        trail.advance(new Vec3(x + 90, 80, 0), false);
        assertFalse(trail.surges(), "a teleport is no kick");
    }

    @Test void theAwakeningLensGoesOutOnceAndTravelsOneWayOnly() {
        assertEquals(0, KiClient.farLens(63));
        assertEquals(1, KiClient.farLens(74), "the release throws the lens back at once");
        assertEquals(0, KiClient.farLens(206));
        assertTrue(KiClient.farLens(140) > .4, "it closes in slowly");
        for (boolean rear : new boolean[]{true, false}) {
            assertTrue(KiClient.azimuth(0, rear) > .9 && KiClient.azimuth(190, rear) < 0, "left first, then right");
            double before = 0;
            for (double t = 0; t < 280; t += .25) {
                double step = KiClient.azimuth(t, rear) - KiClient.azimuth(t + .25, rear);
                assertTrue(step >= 0 && Math.abs(step - before) < .002 || t == 0, "turning at " + t);
                if (t < 226) assertTrue(step > 0, "never stands still at " + t);
                before = step;
                if (t < 100) continue;
                assertTrue(KiClient.farLens(t + .25) <= KiClient.farLens(t));
                if (t < 200) assertTrue(reach(t + .25, rear) <= reach(t, rear) + 1e-9, "backs away again at " + t);
            }
        }
        assertEquals(-Math.PI, KiClient.azimuth(KiServer.CUTSCENE, true), 1e-6);
    }

    private static double reach(double now, boolean rear) {
        return KiClient.instinctLens(KiClient.stage(now), rear).range() + KiClient.FAR_LENS * KiClient.farLens(now);
    }

    @Test void tornGroundOnlyClimbsAndClearsTheCasterHead() {
        for (double wild : new double[]{0, .5, 1}) {
            assertEquals(0, KiClient.heave(20, 20, wild), 1e-9);
            for (double t = 20; t < 170; t += .5) assertTrue(KiClient.heave(t + .5, 20, wild) >= KiClient.heave(t, 20, wild));
            assertTrue(KiClient.heave(130, 20, wild) > 2);
        }
    }

    @Test void driftingBlocksLeaveTheViewOfTheCasterOpen() {
        Vec3 lens = new Vec3(0, 6, 14), caster = new Vec3(0, 1, 0), middle = lens.lerp(caster, .7);
        for (double x = -3; x <= 3; x += .1) {
            Vec3 at = middle.add(x, 0, 0), moved = at.add(KiClient.aside(at, lens, caster));
            assertTrue(Math.abs(moved.x) > 1.3 && moved.y >= at.y, "still in the way at " + x);
        }
        assertEquals(Vec3.ZERO, KiClient.aside(middle.add(4, 0, 0), lens, caster));
    }

    @Test void onlyPlainOpenGroundIsUprooted() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var world = new java.util.HashMap<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState>();
        var level = new net.minecraft.world.level.BlockGetter() {
            public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos pos) { return null; }
            public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos pos) {
                return world.getOrDefault(pos, (pos.getY() < 64 ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
            }
            public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos pos) { return getBlockState(pos).getFluidState(); }
            public int getHeight() { return 384; }
            public int getMinBuildHeight() { return -64; }
        };
        Vec3 anchor = new Vec3(.5, 64, .5);
        var plain = KiServer.uprooted(level, anchor);
        assertTrue(plain.size() >= 30);
        for (var pos : plain) {
            assertEquals(63, pos.getY());
            assertTrue(Vec3.atCenterOf(pos).subtract(anchor).horizontalDistance() > 4, "the column keeps the ground around it");
            assertTrue(KiServer.looseAt(anchor, pos) < 62, "loose before the release");
        }
        assertTrue(plain.stream().filter(pos -> Vec3.atCenterOf(pos).subtract(anchor).horizontalDistance() > 14).count() > plain.size() / 3, "spread out, not heaped around the column");
        var chest = plain.get(0);
        world.put(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var torch = plain.get(1);
        world.put(torch.above(), net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState());
        var shore = plain.get(2);
        world.put(shore.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
        var bedrock = plain.get(3);
        world.put(bedrock, net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState());
        var left = KiServer.uprooted(level, anchor);
        for (var pos : java.util.List.of(chest, torch, shore, bedrock)) assertFalse(left.contains(pos));
    }

    @Test void torsoSinksOverSplayedLegsButNotOverStraightOnes() {
        assertEquals(0, KiClient.hipOverlap(0, 0, 0, 0));
        // The guard: the corner of a 4 px leg hangs 2*sin(.29) low, the belt starts .35 above the hip.
        assertTrue(KiClient.hipOverlap(-.31, -.27, .27, .29) - .35 > 2 * Math.sin(.29) - .35);
        assertTrue(KiClient.hipOverlap(1.5, 1.5, 1.5, 1.5) <= 1.5);
    }

    @Test void rockTexelsKeepAlphaAndNeverWrap() {
        for (int i = 0; i < 16; i++) assertEquals(0xc0, KiClient.texel(0xc0ffffff, i) >>> 24);
        assertTrue(java.util.stream.IntStream.range(0, 16).map(i -> KiClient.texel(0xff808080, i)).distinct().count() > 3);
    }

    @Test void instinctLensHasNoJumpAtReleaseOrPortraitAndLandsBehindPlayer() {
        var previous = KiClient.instinctLens(0,true);
        for (int frame=1;frame<=880;frame++) {
            var next = KiClient.instinctLens(frame/4.,true);
            assertTrue(Math.abs(next.range()-previous.range())<.056);
            assertTrue(Math.abs(next.height()-previous.height())<.03);
            if (frame>=192*4 && frame<=203*4) assertTrue(next.height()>2.25);
            previous = next;
        }
        assertEquals(4,previous.range(),1e-6);
        assertEquals(previous.focus(),previous.height(),1e-6);
    }

    @Test void dodgeClearsEarlyAndKeepsFacingTheAttacker() {
        for (int i=0; i<6; i++) {
            assertEquals(0, KiClient.dodgeWeight(i, 0));
            assertEquals(1, KiClient.dodgeWeight(i, 4));
            assertEquals(0, KiClient.dodgeWeight(i, 11));
        }
        for (int type : new int[]{4, 5}) {
            assertEquals(0, KiClient.dodgeTurn(type, 0), 1e-6);
            assertTrue(Math.abs(KiClient.dodgeTurn(type, 4)) > .8);
            for (int i=0; i<=48; i++)
                assertTrue(Math.abs(KiClient.dodgeTurn(type,i/4.)) < Math.PI/2);
            assertEquals(0, KiClient.dodgeTurn(type, 12), 1e-6);
        }
    }

    @Test void aStandingDodgeHoldsThenSettlesSlowlyAndAMovingOneDoesNot() {
        for (int type : new int[]{0, 1, 2, 3, 4, 5, 6}) {
            double beat = 0, pace = 1, held = 0, fastest = 0, before = 0;
            int ticks = 0;
            while (beat < 12) {
                for (int i = 0; i < 10; i++) if (KiClient.dodgeWeight(type, beat + pace * i / 10) > .9) held += .1;
                double next = beat + pace;
                assertTrue(next > beat);
                if (beat > 5) fastest = Math.max(fastest, KiClient.dodgeWeight(type, beat) - KiClient.dodgeWeight(type, next));
                beat = next;
                pace = KiClient.pace(type, beat, false);
                ticks++;
            }
            for (int i = 5; i < 12; i++) before = Math.max(before, KiClient.dodgeWeight(type, i) - KiClient.dodgeWeight(type, i + 1));
            assertTrue(ticks >= 20 && ticks <= 28, "ticks " + ticks);
            assertTrue(held >= 8.99, "held " + held);
            assertTrue(fastest < before);
        }
        for (int beat = 0; beat <= 12; beat++) assertEquals(1, KiClient.pace(1, beat, true), 1e-9);
        for (int beat = 0; beat <= 9; beat++) assertEquals(1, KiClient.pace(7, beat, false), 1e-9);
    }

    @Test void aDodgeSettlesThroughTheMiddleInsteadOfPlayingBackwards() {
        for (double t = 0; t <= 4; t += .5) assertEquals(1, KiClient.carry(t), 1e-6);
        assertTrue(KiClient.carry(9.2) < -.4);
        for (int type : new int[]{0, 1, 2, 3, 4}) assertEquals(0, KiClient.carry(12) * KiClient.dodgeWeight(type, 11), 1e-6);
    }

    @Test void weaveAndSpinPlantUnwindAndLeaveOnlyAFaintGhost() {
        for (int type : new int[]{6, 7}) {
            assertEquals(0, KiClient.dodgeWeight(type, 0), 1e-6);
            assertEquals(1, KiClient.dodgeWeight(type, 4), 1e-6);
            assertEquals(0, KiClient.dodgeWeight(type, 11), 1e-6);
        }
        for (int i = 1; i < 48; i++)
            assertTrue(KiClient.dodgeTurn(7, i / 4.) >= KiClient.dodgeTurn(7, (i - 1) / 4.));
        assertEquals(2 * Math.PI, KiClient.dodgeTurn(7, 12), 1e-6);
        for (int i = 0; i <= 40; i++) assertTrue(KiClient.ghost(i / 4.) <= .5);
        assertEquals(0, KiClient.ghost(7), 1e-6);
    }

    @Test void heldBombWaitsForConfirmationEvenOnLateReplay() {
        var cue = new KiClient.Cue(new Fx(Kind.KI_BOMB, 42, new Vec3(2, 30, -3),
                new Vec3(2, 0, 80), KiServer.GATHERING, 34, KiServer.BOMB_IMPACT,
                KiServer.BOMB_IMPACT + 100, KiServer.BOMB_THROW));
        assertEquals(KiServer.BOMB_AIM, cue.age(.5f));
        assertEquals(KiClient.bombAt(sphere(0), KiServer.BOMB_AIM), KiClient.bombAt(cue, cue.age(0)));
        assertEquals(KiServer.BOMB_AIM + .5, sphere(KiServer.BOMB_AIM).age(.5f));
    }

    @Test void sphereTerrainVolumeScalesSeparatelyFromDamage() {
        assertEquals(58, KiServer.terrainRadius(20));
        for (int r = 4; r <= 48; r++)
            assertEquals(r * Math.cbrt(25), KiServer.terrainRadius(r), .5);
    }

    @Test void drawFollowsBothChargeTimesAndReleasesWithoutASnap() {
        for (int boosted : new int[] {0, 1}) {
            int full = KiServer.CHARGE_FULL / (1 + boosted);
            var charge = new KiClient.Cue(new Fx(Kind.KI_CHARGE, 42, Vec3.ZERO, Vec3.ZERO,
                    0, boosted, full, 0, 0));
            assertEquals(0, KiClient.waveDraw(charge, 0));
            assertEquals(1, KiClient.waveDraw(charge, full * 3));
            for (float power : new float[] {.25f, .5f, 1f}) {
                var shot = new KiClient.Cue(new Fx(Kind.KI_BEAM, 42, Vec3.ZERO, Vec3.ZERO,
                        power, 3, 50, 0, boosted));
                assertEquals(KiClient.waveDraw(charge, full * power), KiClient.waveDraw(shot, 0), 1e-6);
                assertTrue(KiClient.waveDraw(shot, 1) > KiClient.waveDraw(shot, 2));
                assertEquals(0, KiClient.waveDraw(shot, 2.5));
            }
        }
    }

    @Test void cameraContinuesFromTheCurrentChargeAngleOnRelease() {
        assertEquals(Math.PI, KiClient.waveOrbit(0, 0, 0));
        assertEquals(.82, KiClient.waveOrbit(30, 0, 0), 1e-6);
        for (double held : new double[]{6, 14, 30, 60, 66, 80}) {
            double back = KiClient.aimBack(held, 60);
            double last = KiClient.waveOrbit(held, 0, back);
            for (int t = 1; t <= 12; t++) {
                double now = KiClient.waveOrbit(held, t, back);
                assertTrue(Math.abs(now - last) < .35);
                last = now;
            }
            assertEquals(KiClient.AIM_ORBIT, last, 1e-6, "every shot is steered from the shoulder");
        }
    }

    @Test void aFullChargeHasSwungRoundFromTheFaceToTheAim() {
        assertEquals(0, KiClient.aimBack(60, 60), "the face keeps its shot until the charge is full");
        assertEquals(KiClient.AIM_ORBIT, KiClient.waveOrbit(60, 0, KiClient.aimBack(72, 60)), 1e-6);
        double last = KiClient.waveOrbit(23, 0, 0);
        for (int t = 24; t <= 80; t++) {
            double now = KiClient.waveOrbit(t, 0, KiClient.aimBack(t, 60));
            assertTrue(now >= last && now - last < .35, "t " + t);
            last = now;
        }
    }

    @Test void onlyABoostedDiveStrikesTheGround() {
        assertEquals(0, net.godwand.skill.KiServer.strike(1.45), "sinking with shift");
        assertEquals(1, net.godwand.skill.KiServer.strike(2.75));
    }

    @Test void beamArmsCatchTheRecoilThenSettleAtFullReach() {
        assertEquals(0, KiClient.armDrive(0));
        assertEquals(1, KiClient.armDrive(2.5));
        assertTrue(KiClient.armDrive(4) < .94);
        assertTrue(KiClient.armDrive(7) > 1);
        assertEquals(1, KiClient.armDrive(21), .001);
    }

    @Test void waveTailTravelsForThreeTicksThenTheImpactDecaysForSix() {
        for (int life : new int[]{21, 33, 50}) {
            assertEquals(0, KiClient.waveExit(0, life));
            assertEquals(0, KiClient.waveExit(life - 2, life));
            assertEquals(2. / KiClient.WAVE_EXIT, KiClient.waveExit(life, life), 1e-6);
            // The arms may only drop once the beam has come apart.
            assertEquals(1, KiClient.waveHold(life, life));
            assertEquals(0, KiClient.waveHold(life + KiClient.WAVE_EXIT - 2, life));
            assertEquals(1, KiClient.waveExit(life + KiClient.WAVE_EXIT - 2, life));
            assertEquals(1, KiClient.waveExit(life + KiClient.WAVE_EXIT, life));
        }
    }

    @Test void joiningMidFlightKeepsTheClockAndSeed() {
        var live = sphere(0);
        var replay = sphere(207);
        assertEquals(live.seed, replay.seed);
        assertEquals(207.5, replay.age(.5f));
        assertEquals(KiClient.bombAt(live, 207.5), KiClient.bombAt(replay, replay.age(.5f)));
    }

    @Test void sphereClearsTheLaunchAndDropsOnTheFinalApproach() {
        var c = sphere(0);
        int halfway = KiServer.BOMB_THROW + KiServer.BOMB_FLIGHT / 2;
        assertTrue(KiClient.bombAt(c, halfway).y > c.f.pos().lerp(c.f.look(), .5).y);
        assertTrue(KiClient.bombAt(c, KiServer.BOMB_THROW + .01).distanceTo(KiClient.bombAt(c, KiServer.BOMB_THROW)) < .01);
        assertTrue(KiClient.bombAt(c, KiServer.BOMB_IMPACT - 1).y > c.f.look().y);
        // The lower edge should not disappear underground during the approach.
        assertTrue(KiClient.bombAt(c, KiServer.BOMB_IMPACT - 5).y > c.f.look().y + KiServer.BOMB_SPHERE);
        double earlyDrop = KiClient.bombAt(c, halfway).y - KiClient.bombAt(c, halfway + 1).y;
        double finalDrop = KiClient.bombAt(c, KiServer.BOMB_IMPACT - 1).y - c.f.look().y;
        assertTrue(finalDrop > earlyDrop * 2);
    }

    @Test void sphereGrowsThenReachesTheMarkedTargetWithoutOvershoot() {
        var c = sphere(0);
        for (int t = 1; t <= KiServer.BOMB_THROW; t++) {
            assertTrue(KiClient.bombRadius(t) >= KiClient.bombRadius(t - 1));
        }
        assertEquals(KiServer.BOMB_SPHERE, KiClient.bombRadius(KiServer.BOMB_THROW), 1e-6);
        var held = KiClient.bombAt(c, KiServer.BOMB_THROW);
        // It hangs straight above the cast point, high enough to leave the caster and the view below it.
        assertEquals(0, held.subtract(c.f.pos()).horizontalDistance(), 1e-6);
        assertTrue(held.y - KiServer.BOMB_SPHERE > c.f.pos().y - KiServer.BOMB_HEIGHT + 15);
        assertTrue(KiClient.bombAt(c, KiServer.BOMB_THROW - .01).distanceTo(held) < .001);
        double last = held.distanceTo(c.f.look());
        for (int t = KiServer.BOMB_THROW + 1; t <= KiServer.BOMB_IMPACT; t++) {
            double distance = KiClient.bombAt(c, t).distanceTo(c.f.look());
            assertTrue(distance < last);
            last = distance;
        }
        assertEquals(0, last, 1e-6);
        assertEquals(c.f.look(), KiClient.bombAt(c, KiServer.BOMB_IMPACT + 10));
    }

    @Test void wakeLagsThenSettlesAndResetsOnTeleport() {
        var trail = new KiClient.Trail();
        trail.advance(Vec3.ZERO, true);
        Vec3 step = new Vec3(.25, 0, 0);
        trail.advance(step, true);
        assertEquals(Vec3.ZERO, trail.offset(0));
        assertTrue(trail.offset(.5f).x < 0);
        var moving = trail.offset(1);
        trail.advance(step, true);
        assertEquals(moving, trail.offset(0));
        assertTrue(trail.offset(1).x > moving.x);
        for (int tick = 0; tick < 20; tick++) trail.advance(step, true);
        assertTrue(trail.offset(1).length() < .001);
        trail.advance(new Vec3(40, 10, 0), true);
        assertEquals(Vec3.ZERO, trail.offset(.5f));
    }

    @Test void landingPulseRequiresDescentAndDecays() {
        var trail = new KiClient.Trail();
        trail.advance(Vec3.ZERO, true);
        trail.advance(new Vec3(0, .4, 0), false);
        assertTrue(trail.offset(1).y < 0);
        trail.advance(new Vec3(0, .2, 0), false);
        assertEquals(0, trail.landing);
        trail.advance(Vec3.ZERO, true);
        assertEquals(1, trail.landing);
        trail.advance(Vec3.ZERO, true);
        assertTrue(trail.landing > 0 && trail.landing < 1);
    }

    @Test void craterBudgetFollowsTheFrameButStaysBounded() {
        assertEquals(4_000_000, KiClient.wallBudget(100_000_000, false));
        assertEquals(12_000_000, KiClient.wallBudget(8_000_000, true));
        assertEquals(30_000_000, KiClient.wallBudget(50_000_000, true));
        assertEquals(400_000_000, KiClient.wallBudget(900_000_000, true));
    }

    @Test void craterSectionsAreBuiltBeforeTheForestButAfterTheLens() {
        var crater = new KiClient.Opening(new Vec3(0, 64, 0), 72, null);
        double wall = crater.rank(new Vec3(58, 64, 0), 140 * 140);
        assertTrue(wall < crater.rank(new Vec3(120, 64, 0), 40 * 40));
        assertTrue(wall > crater.rank(new Vec3(58, 64, 0), 20 * 20));
        // The core is removed anyway, so it waits for the walls that stay.
        assertTrue(crater.rank(new Vec3(20, 64, 0), 140 * 140) > wall);
        assertTrue(crater.rank(new Vec3(20, 64, 0), 140 * 140) < 40 * 40);
        assertTrue(wall > 24 * 24);
        var returning = new KiClient.Opening(new Vec3(0, 64, 0), 96, new Vec3(90, 70, 0));
        assertTrue(returning.order(new Vec3(70, 64, 0)) < returning.order(new Vec3(-58, 64, 0)));
    }

    @Test
    void crystalsStartOnTheBodyTheyBreakFrom() {
        double low = 9, high = 0;
        for (int i = 0; i < 84; i++) {
            var point = KiClient.bodyPoint(i);
            assertTrue(Math.abs(point.x) < .5 && Math.abs(point.z) < .3 && point.y > 0 && point.y < 1.9, "piece " + i + " " + point);
            low = Math.min(low, point.y);
            high = Math.max(high, point.y);
        }
        assertTrue(low < .2 && high > 1.6);
    }

    @Test
    void dustWaitsForTheWallsButNotForever() {
        assertTrue(KiClient.digging(140, 60, 12));
        assertFalse(KiClient.digging(140, 60, 25), "protected rock must not hold the dust");
        assertFalse(KiClient.digging(140, 2, 6));
        assertFalse(KiClient.digging(140, 140, 6), "terrain damage is off");
        double m = 0;
        for (int hit = 0; hit < 40; hit++) m = KiClient.murkStep(m, 200, hit);
        assertEquals(1, m, 1e-9);
        double cleared = m;
        for (int hit = 40; hit < 60; hit++) cleared = KiClient.murkStep(cleared, 0, hit);
        assertEquals(0, cleared, 1e-9);
        for (int hit = 40; hit < 113; hit++) m = KiClient.murkStep(m, 200, hit);
        assertEquals(0, m, 1e-9);
    }

    @Test
    void flightTrailNeverBridgesATeleport() {
        var trail = new KiClient.Trail();
        for (int i = 0; i < 6; i++) trail.soar(new Vec3(i, 80, 0), 1);
        trail.soar(new Vec3(60, 80, 0), 1);
        trail.soar(new Vec3(61, 80, 0), 1);
        assertEquals(1, trail.force[0]);
        assertEquals(0, trail.force[1]);
        assertEquals(0, trail.force[2]);
        assertEquals(1, trail.force[3]);
    }

    @Test
    void onlyForwardSpeedLaysTheFlyerFlat() {
        Vec3 look = new Vec3(0, 0, 1);
        assertTrue(KiClient.prone(new Vec3(.1, .1, .9), look));
        assertFalse(KiClient.prone(new Vec3(0, .9, 0), look), "rising");
        assertFalse(KiClient.prone(new Vec3(.9, 0, .1), look), "sidestep");
        assertFalse(KiClient.prone(new Vec3(0, 0, -.9), look), "backing away");
        assertFalse(KiClient.prone(new Vec3(0, 0, .2), look), "drifting");
        assertFalse(KiClient.prone(Vec3.ZERO, look));
    }

    // Iris holds the game's shared buffers until the level is done, so the kit draws through its own.
    @Test void bodiesNeverGoThroughTheGamesSharedBuffers() throws Exception {
        String client = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/net/godwand/neoforge/client/crimson/KiClient.java"));
        assertFalse(client.contains("renderBuffers()"), "shared buffers in the ki kit");
    }

    @Test void everySoundOfTheKitIsOurOwnAndShipsWithTheMod() throws Exception {
        String client = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/net/godwand/neoforge/client/crimson/KiClient.java"));
        assertFalse(client.contains("SoundEvents."), "vanilla sound in the ki kit");
        var events = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/godwand/sounds.json"))).getAsJsonObject();
        var used = new java.util.TreeSet<String>();
        var calls = java.util.regex.Pattern.compile("KiSound\\.(?:play|pace|hold|cut)\\(\"(\\w+)\"").matcher(client);
        while (calls.find()) used.add("ki." + calls.group(1));
        var listed = new java.util.TreeSet<String>();
        for (String event : events.keySet()) if (event.startsWith("ki.")) {
            listed.add(event);
            for (var sound : events.getAsJsonObject(event).getAsJsonArray("sounds")) {
                String file = sound.getAsJsonObject().get("name").getAsString().replace("godwand:", "") + ".ogg";
                assertTrue(java.nio.file.Files.size(java.nio.file.Path.of("src/main/resources/assets/godwand/sounds", file)) > 2000, file);
            }
        }
        assertEquals(listed, used);
    }

    @Test void soundsOfOthersFadeWithDistance() {
        assertEquals(1, KiSound.carry(16, 48), 1e-6);
        assertTrue(KiSound.carry(24, 48) > KiSound.carry(36, 48));
        assertEquals(0, KiSound.carry(48, 48), 1e-6);
        assertEquals(0, KiSound.carry(300, 48), 1e-6);
    }

    @Test void apiReportsWhatTheBodyIsDoing() {
        try {
            assertNull(KiClient.cast(42, 0));
            var glow = new KiClient.Cue(new Fx(Kind.KI_INSTINCT, 42, Vec3.ZERO, Vec3.ZERO, 0, 0, 600, 0));
            KiClient.instincts.put(42, glow);
            var state = KiClient.cast(42, 0);
            assertEquals(net.godwand.api.GodWandSkill.KI, state.skill());
            assertEquals(net.godwand.api.client.GodWandClientApi.CastPose.KI, state.pose());
            assertEquals(3, state.phase());
            assertTrue(state.casting());
            assertNull(KiClient.cast(42, KiServer.CUTSCENE + 1), "Silver Sense alone keeps the normal stance");
            KiClient.charges.put(42, new KiClient.Cue(new Fx(Kind.KI_CHARGE, 42, Vec3.ZERO, Vec3.ZERO, 0, 0, 0, 0)));
            assertEquals(1, KiClient.cast(42, KiServer.CUTSCENE + 1).phase());
        } finally {
            KiClient.instincts.remove(42);
            KiClient.charges.remove(42);
        }
    }
}
