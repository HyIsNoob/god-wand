package net.godwand.api;

import net.godwand.api.client.GodWandClientApi;
import net.godwand.api.client.GodWandClientApi.CastPose;
import net.godwand.api.client.GodWandClientApi.EntityCastState;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientDomainApiTest {
    private GodWandConfig.Client prevClient;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        prevClient = GodWandConfig.CLIENT;
        GodWandConfig.CLIENT = new GodWandConfig.Client();
        CrimsonClient.testReset();
        VoidClient.testReset();
    }

    @AfterEach
    void tearDown() {
        CrimsonClient.testReset();
        VoidClient.testReset();
        GodWandConfig.CLIENT = prevClient;
    }

    private static LivingEntity mockEntity(int id) {
        LivingEntity e = mock(LivingEntity.class);
        when(e.getId()).thenReturn(id);
        when(e.isAlive()).thenReturn(true);
        when(e.getMainHandItem()).thenReturn(ItemStack.EMPTY);
        when(e.getOffhandItem()).thenReturn(ItemStack.EMPTY);
        return e;
    }

    @Test
    void crimsonShrineOpenPhasesAndHeldItemHideWorkAndClearAfterActive() {
        int casterId = 101;
        int otherId = 102;
        LivingEntity caster = mockEntity(casterId);
        LivingEntity other = mockEntity(otherId);

        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.OPEN, casterId, new Vec3(0, 64, 0), new Vec3(0, 0, 1),
                0f, 32f, 0, 0, CrimsonNet.ACTIVE + 200), 10);

        // Phase 0: raising hands (0 <= t < 17)
        EntityCastState p0 = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(GodWandSkill.CRIMSON_SHRINE, p0.skill());
        assertEquals(CastPose.CRIMSON_SHRINE_OPEN, p0.pose());
        assertEquals(0, p0.phase());
        assertEquals(0.5f, p0.ageTicks(), 1e-4f);
        assertTrue(p0.casting());
        assertFalse(p0.cutsceneForLocalPlayer(), "remote caster must not claim local cutscene");
        assertTrue(GodWandClientApi.shouldHideHeldItem(caster));
        assertFalse(GodWandClientApi.shouldHideHeldItem(other));

        // Phase 1: holding seal (17 <= t < 93)
        CrimsonClient.testAdvanceTick(10 + 40);
        EntityCastState p1 = GodWandClientApi.getEntityCastState(caster, 0.25f);
        assertEquals(CastPose.CRIMSON_SHRINE_OPEN, p1.pose());
        assertEquals(1, p1.phase());
        assertEquals(40.25f, p1.ageTicks(), 1e-4f);
        assertTrue(GodWandClientApi.shouldHideHeldItem(caster));

        // Phase 2: opening & lowering hands (93 <= t < 100)
        CrimsonClient.testAdvanceTick(10 + 95);
        EntityCastState p2 = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(CastPose.CRIMSON_SHRINE_OPEN, p2.pose());
        assertEquals(2, p2.phase());
        assertEquals(95.5f, p2.ageTicks(), 1e-4f);

        // Cutscene disabled still reports pose cleanly
        GodWandConfig.CLIENT.crimsonCutscene = false;
        EntityCastState p2NoCut = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(CastPose.CRIMSON_SHRINE_OPEN, p2NoCut.pose());
        assertEquals(2, p2NoCut.phase());
        assertFalse(p2NoCut.cutsceneForLocalPlayer());

        // Past ACTIVE (t >= 100): OPEN pose ends so follow-up attacks report cleanly while domain stays open
        CrimsonClient.testAdvanceTick(10 + CrimsonNet.ACTIVE);
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
        assertFalse(GodWandClientApi.shouldHideHeldItem(caster));
    }

    @Test
    void activeSpellsWinOverFlightAndReturnControlOnExpiry() {
        int id = 208;
        LivingEntity caster = mockEntity(id);
        try (var flight = mockStatic(net.godwand.client.BlockDominionPose.class);
             var gojo = mockStatic(net.godwand.client.BlueRedRenderer.class);
             var wand = mockStatic(GodWandApi.class)) {
            flight.when(() -> net.godwand.client.BlockDominionPose.shouldOverrideCutscenePose(id)).thenReturn(true);
            for (GodWandSkill skill : GodWandSkill.values()) {
                if (skill == GodWandSkill.BLOCK_DOMINION) continue;
                when(caster.isUsingItem()).thenReturn(true);
                when(caster.getUseItem()).thenReturn(ItemStack.EMPTY);
                wand.when(() -> GodWandApi.isGodWand(ItemStack.EMPTY)).thenReturn(true);
                wand.when(() -> GodWandApi.getSkill(ItemStack.EMPTY)).thenReturn(skill);
                var state = GodWandClientApi.getEntityCastState(caster, .5f);
                assertEquals(CastPose.CHARGING_GENERIC, state.pose());
                assertEquals(skill, state.skill());
            }
            when(caster.isUsingItem()).thenReturn(false);
            gojo.when(() -> net.godwand.client.BlueRedRenderer.hasActiveBlue(id)).thenReturn(true);
            assertEquals(CastPose.BLUE_HOLD, GodWandClientApi.getEntityCastState(caster, 0).pose());
            gojo.when(() -> net.godwand.client.BlueRedRenderer.isChargingRed(id)).thenReturn(true);
            assertEquals(CastPose.RED_CHARGE, GodWandClientApi.getEntityCastState(caster, 0).pose());
            gojo.when(() -> net.godwand.client.BlueRedRenderer.isChargingShot(id)).thenReturn(true);
            assertEquals(CastPose.PURPLE_SHOT, GodWandClientApi.getEntityCastState(caster, 0).pose());
            gojo.reset();
            CrimsonClient.testSeed(new CrimsonNet.Fx(CrimsonNet.Kind.OPEN, id, Vec3.ZERO, new Vec3(0,0,1), 0f,80f,36,0), 10);
            GodWandConfig.CLIENT.crimsonCutscene = false;
            assertEquals(CastPose.CRIMSON_SHRINE_OPEN, GodWandClientApi.getEntityCastState(caster, .5f).pose());
            CrimsonClient.testAdvanceTick(10 + CrimsonNet.ACTIVE);
            assertEquals(CastPose.BLOCK_DOMINION_FLYING, GodWandClientApi.getEntityCastState(caster, .5f).pose());
        }
    }

    @Test
    void worldSlashOverridesWingsUntilCancelled() {
        int id = 209;
        LivingEntity caster = mockEntity(id);
        try (var flight = org.mockito.Mockito.mockStatic(net.godwand.client.BlockDominionPose.class)) {
            flight.when(() -> net.godwand.client.BlockDominionPose.shouldOverrideCutscenePose(id)).thenReturn(true);
            for (var kind : new CrimsonNet.Kind[]{CrimsonNet.Kind.CHARGE, CrimsonNet.Kind.RELEASE, CrimsonNet.Kind.CANCEL}) {
                CrimsonClient.testSeed(new CrimsonNet.Fx(kind, id, Vec3.ZERO, new Vec3(0,0,1), 0f,80f,36,0), 10);
                var state = GodWandClientApi.getEntityCastState(caster, .5f);
                if (kind == CrimsonNet.Kind.CANCEL) assertEquals(CastPose.BLOCK_DOMINION_FLYING, state.pose());
                else {
                    assertEquals(CastPose.CRIMSON_SHRINE_ATTACK, state.pose());
                    assertEquals(kind == CrimsonNet.Kind.CHARGE ? 2 : 3, state.phase());
                }
            }
        }
    }

    @org.junit.jupiter.api.Test
    void crimsonShrineAttackPhasesAndWorldSlashChargeToReleaseResetAge() {
        int id = 201;
        LivingEntity caster = mockEntity(id);

        // Rend -> phase 0
        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.REND, id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 28f, 8f, 0, 0), 50);
        EntityCastState rend = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(GodWandSkill.CRIMSON_SHRINE, rend.skill());
        assertEquals(CastPose.CRIMSON_SHRINE_ATTACK, rend.pose());
        assertEquals(0, rend.phase());
        assertEquals(0.5f, rend.ageTicks(), 1e-4f);
        assertTrue(rend.casting());

        // Cleave -> phase 1
        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.CLEAVE_SHOT, id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 0f, 12f, 5, 0), 60);
        EntityCastState cleave = GodWandClientApi.getEntityCastState(caster, 0.75f);
        assertEquals(CastPose.CRIMSON_SHRINE_ATTACK, cleave.pose());
        assertEquals(1, cleave.phase());
        assertEquals(0.75f, cleave.ageTicks(), 1e-4f);

        // World Slash CHARGE -> phase 2, advances ageTicks
        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.CHARGE, id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 0f, 80f, 34, 0), 80);
        CrimsonClient.testAdvanceTick(100);
        EntityCastState charge = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(CastPose.CRIMSON_SHRINE_ATTACK, charge.pose());
        assertEquals(2, charge.phase());
        assertEquals(20.5f, charge.ageTicks(), 1e-4f);

        // Transition CHARGE (2) -> RELEASE (3): ageTicks MUST reset to release start!
        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.RELEASE, id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 0f, 80f, 0, 0), 114);
        EntityCastState release = GodWandClientApi.getEntityCastState(caster, 0.25f);
        assertEquals(CastPose.CRIMSON_SHRINE_ATTACK, release.pose());
        assertEquals(3, release.phase());
        assertEquals(0.25f, release.ageTicks(), 1e-4f);

        // Past release animation window -> idle
        CrimsonClient.testAdvanceTick(135);
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
    }

    @Test
    void eventHorizonOpenPhasesHeldItemHideAndCancelCleanup() {
        int id = 301;
        LivingEntity caster = mockEntity(id);

        VoidClient.testSeed(new VoidDomain.Sky(
                id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 0, VoidDomain.OPEN + 200), 20);

        // Phase 0: raising hand (0 <= t < 16)
        EntityCastState p0 = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(GodWandSkill.PURPLE, p0.skill());
        assertEquals(CastPose.EVENT_HORIZON_OPEN, p0.pose());
        assertEquals(0, p0.phase());
        assertEquals(0.5f, p0.ageTicks(), 1e-4f);
        assertTrue(p0.casting());
        assertTrue(GodWandClientApi.shouldHideHeldItem(caster));

        // Phase 1: holding sign (16 <= t < 78)
        VoidClient.testAdvanceTick(20 + 30);
        EntityCastState p1 = GodWandClientApi.getEntityCastState(caster, 0.25f);
        assertEquals(CastPose.EVENT_HORIZON_OPEN, p1.pose());
        assertEquals(1, p1.phase());
        assertEquals(30.25f, p1.ageTicks(), 1e-4f);

        // Phase 2: lowering hand (78 <= t < 112)
        VoidClient.testAdvanceTick(20 + 90);
        EntityCastState p2 = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(CastPose.EVENT_HORIZON_OPEN, p2.pose());
        assertEquals(2, p2.phase());
        assertEquals(90.5f, p2.ageTicks(), 1e-4f);

        // Cutscene disabled still reports pose
        GodWandConfig.CLIENT.purpleCutscene = false;
        assertEquals(CastPose.EVENT_HORIZON_OPEN, GodWandClientApi.getEntityCastState(caster, 0.5f).pose());
        assertFalse(GodWandClientApi.getEntityCastState(caster, 0.5f).cutsceneForLocalPlayer());

        // Past OPEN (t >= 112): open pose stops so Purple attacks can report while domain stays open
        VoidClient.testAdvanceTick(20 + VoidDomain.OPEN);
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
        assertFalse(GodWandClientApi.shouldHideHeldItem(caster));

        // Negative age packet (cancel/close) cleans state immediately
        VoidClient.testSeed(new VoidDomain.Sky(
                id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), 0, VoidDomain.OPEN + 200), 200);
        assertEquals(CastPose.EVENT_HORIZON_OPEN, GodWandClientApi.getEntityCastState(caster, 0f).pose());
        VoidClient.testSeed(new VoidDomain.Sky(
                id, new Vec3(0, 64, 0), new Vec3(0, 0, 1), -1, VoidDomain.OPEN + 200), 201);
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
    }

    @Test
    void disconnectClearsBothCrimsonAndEventHorizonStateAndConsistencyHolds() {
        int id = 401;
        LivingEntity caster = mockEntity(id);
        CrimsonClient.testSeed(new CrimsonNet.Fx(
                CrimsonNet.Kind.OPEN, id, Vec3.ZERO, new Vec3(0, 0, 1), 0f, 32f, 0, 0, 300), 5);
        VoidClient.testSeed(new VoidDomain.Sky(id + 1, Vec3.ZERO, new Vec3(0, 0, 1), 0, 300), 5);

        // Multiple queries in the same frame return identical results
        EntityCastState a = GodWandClientApi.getEntityCastState(caster, 0.5f);
        EntityCastState b = GodWandClientApi.getEntityCastState(caster, 0.5f);
        assertEquals(a, b);
        assertEquals(GodWandClientApi.isCameraHijacked(), GodWandClientApi.isCameraHijacked());
        assertEquals(GodWandClientApi.shouldHideFirstPersonBody(), GodWandClientApi.shouldHideFirstPersonBody());
        assertEquals(GodWandClientApi.shouldHideFirstPersonHand(), GodWandClientApi.shouldHideFirstPersonHand());

        VoidClient.disconnect();
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
        assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(mockEntity(id + 1), 0f).pose());
        assertFalse(GodWandClientApi.isCameraHijacked());
        assertFalse(GodWandClientApi.shouldHideFirstPersonBody());
        assertFalse(GodWandClientApi.shouldHideFirstPersonHand());
        assertFalse(GodWandClientApi.isThirdPersonAimActive());
    }

    @Test
    void enumaReportsEveryCasterWithoutReadingTheHeldItem() {
        int id = 301;
        LivingEntity caster = mockEntity(id); // Both hands are empty, as after a slot change.
        try (var ea = mockStatic(net.godwand.enuma.EaClient.class);
             var portable = mockStatic(net.godwand.client.EaPortable.class)) {
            assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
            assertFalse(GodWandClientApi.shouldHideHeldItem(caster));

            float ready = net.godwand.enuma.EaView.READY_TICKS;
            float[][] cases = {{40, -1, 0}, {ready, -1, 1}, {ready + 90, -1, 1}, {ready + 91, 0, 2}, {ready + 200, 109, 2}};
            for (float[] c : cases) {
                ea.when(() -> net.godwand.enuma.EaClient.cast(id)).thenReturn(enuma(id, c[0], c[1], -1));
                EntityCastState state = GodWandClientApi.getEntityCastState(caster, .5f);
                assertEquals(GodWandSkill.ENUMA_ELISH, state.skill());
                assertEquals(CastPose.ENUMA_ELISH, state.pose());
                assertEquals((int) c[2], state.phase());
                assertEquals(c[0] + .5f, state.ageTicks(), 1e-3f);
                assertTrue(state.casting());
                assertFalse(state.cutsceneForLocalPlayer());
                assertTrue(GodWandClientApi.shouldHideHeldItem(caster));
            }

            // The flag follows the directed camera, so a skipped or disabled cutscene clears it.
            assertFalse(GodWandClientApi.activeSkillPose(caster, 0f, true).cutsceneForLocalPlayer());
            portable.when(net.godwand.client.EaPortable::cameraPose)
                    .thenReturn(new GodWandClientApi.CameraPose(Vec3.ZERO, 0f, 0f));
            assertTrue(GodWandClientApi.activeSkillPose(caster, 0f, true).cutsceneForLocalPlayer());
            assertFalse(GodWandClientApi.activeSkillPose(caster, 0f, false).cutsceneForLocalPlayer());

            // A cancelled sword still dissolves in the hand.
            ea.when(() -> net.godwand.enuma.EaClient.cast(id)).thenReturn(enuma(id, 120, -1, 3));
            assertEquals(CastPose.ENUMA_ELISH, GodWandClientApi.getEntityCastState(caster, 0f).pose());
            assertFalse(GodWandClientApi.getEntityCastState(caster, 0f).casting());
            assertTrue(GodWandClientApi.shouldHideHeldItem(caster));

            // Only the sky is left by then.
            float end = net.godwand.enuma.EaView.END_TICKS;
            ea.when(() -> net.godwand.enuma.EaClient.cast(id)).thenReturn(enuma(id, ready + end, end, -1));
            assertEquals(CastPose.NONE, GodWandClientApi.getEntityCastState(caster, 0f).pose());
            assertFalse(GodWandClientApi.shouldHideHeldItem(caster));
        }
        assertEquals(24, CastPose.ENUMA_ELISH.ordinal());
        assertEquals(25, CastPose.KI.ordinal());
    }

    private static net.godwand.enuma.EaView enuma(int id, float age, float release, float cancel) {
        return new net.godwand.enuma.EaView(id, 7L, Vec3.ZERO, new Vec3(0, 0, 1), 240, 112, age, release, cancel);
    }
}
