package net.godwand.api;

import net.godwand.api.client.GodWandClientApi;
import net.godwand.entity.DominionBlockProjectileEntity;
import net.godwand.entity.StoneCannonProjectileEntity;
import net.godwand.item.GodWandItem;
import net.godwand.skill.BlockDominionManager;
import net.godwand.skill.SpellDamage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GodWandApiTest {

    @Test
    void skillEnumMatchesAllWandModes() {
        assertEquals(8, GodWandApi.API_VERSION);
        assertEquals(GodWandItem.TOTAL_MODES, GodWandSkill.values().length);
        for (int m = 0; m < GodWandItem.TOTAL_MODES; m++) {
            GodWandSkill s = GodWandSkill.fromMode(m);
            assertEquals(m, s.modeId());
            if (m == GodWandItem.MODE_SPATIAL_PATH || m == GodWandItem.MODE_KI || m == GodWandItem.MODE_DISINTEGRATION) {
                assertFalse(s.supportsEntityCast(), s + " should not be entity-castable");
            } else {
                assertTrue(s.supportsEntityCast(), s + " should be entity-castable");
            }
        }
        assertEquals(GodWandSkill.SPATIAL_PATH, GodWandSkill.fromMode(-1));
        assertEquals(GodWandSkill.SPATIAL_PATH, GodWandSkill.fromMode(999));
    }

    @Test
    void everySkillHasAMoveAndSustainedMovesBelongToOne() {
        var skills = java.util.EnumSet.noneOf(GodWandSkill.class);
        for (SpellMove move : SpellMove.values()) skills.add(move.skill());
        assertEquals(java.util.EnumSet.allOf(GodWandSkill.class), skills);
        for (SustainedMove move : SustainedMove.values()) assertNotNull(move.move().skill());
        assertEquals(GodWandSkill.CRIMSON_SHRINE, new SpellCast(SpellMove.REND, 0, 0, false).skill());
    }

    @Test
    void castChecksAllowOrDenyWithAnOptionalMessage() {
        assertTrue(CastCheck.Result.allow().allowed());
        assertFalse(CastCheck.Result.deny().allowed());
        assertNull(CastCheck.Result.deny().message());
        var message = net.minecraft.network.chat.Component.literal("no mana");
        assertFalse(CastCheck.Result.deny(message).allowed());
        assertEquals(message, CastCheck.Result.deny(message).message());
    }

    @Test
    void iceDomainAndV5DomainOptionsAndClientCastPosesMatchExpectedIndices() {
        assertEquals(0, CastOptions.ICE_DOMAIN_CAST);
        assertEquals(1, CastOptions.ICE_LANCE);
        assertEquals(2, CastOptions.ICE_AURA);
        assertEquals(3, CastOptions.ICE_SLASH);

        assertEquals(0, CastOptions.PURPLE_SHOT);
        assertEquals(1, CastOptions.PURPLE_RED);
        assertEquals(2, CastOptions.PURPLE_NUKE);
        assertEquals(3, CastOptions.PURPLE_SMALL);
        assertEquals(4, CastOptions.PURPLE_BLUE);
        assertEquals(5, CastOptions.PURPLE_EVENT_HORIZON);

        assertEquals(0, CastOptions.CRIMSON_DOMAIN_CAST);
        assertEquals(1, CastOptions.CRIMSON_REND);
        assertEquals(2, CastOptions.CRIMSON_CLEAVE);
        assertEquals(3, CastOptions.CRIMSON_WORLD_SLASH);

        assertEquals(16, GodWandClientApi.CastPose.BLOCK_DOMINION_FLYING.ordinal());
        assertEquals(17, GodWandClientApi.CastPose.ICE_DOMAIN_CAST.ordinal());
        assertEquals(18, GodWandClientApi.CastPose.ICE_DOMAIN_DIVE.ordinal());
        assertEquals(19, GodWandClientApi.CastPose.ICE_DOMAIN_AURA.ordinal());
        assertEquals(20, GodWandClientApi.CastPose.ICE_DOMAIN_SLASH.ordinal());
        assertEquals(21, GodWandClientApi.CastPose.CRIMSON_SHRINE_OPEN.ordinal());
        assertEquals(22, GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK.ordinal());
        assertEquals(23, GodWandClientApi.CastPose.EVENT_HORIZON_OPEN.ordinal());
        assertFalse(GodWandClientApi.shouldHideHeldItem(null));

        assertFalse(GodWandApi.hasActiveCrimsonShrine(null));
        assertFalse(GodWandApi.hasActiveEventHorizon(null));
        assertTrue(GodWandApi.getEventHorizonTargets(null).isEmpty());
        assertFalse(GodWandApi.closeCrimsonShrine(null));
        assertFalse(GodWandApi.closeEventHorizon(null));
    }

    @Test
    void castOptionsClampAndFluentBuildersWork() {
        CastOptions def = CastOptions.defaults();
        assertEquals(2, def.chargeLevel());
        assertTrue(def.allowTerrainDamage());
        assertTrue(def.skipWaitPhase());

        CastOptions safe = CastOptions.safeDefaults();
        assertFalse(safe.allowTerrainDamage());

        assertEquals(1, def.withChargeLevel(0).chargeLevel());
        assertEquals(4, def.withChargeLevel(99).chargeLevel());
        assertEquals(CastOptions.PURPLE_NUKE, safe.withSubAction(CastOptions.PURPLE_NUKE).subAction());
        assertFalse(def.withSkipWaitPhase(false).skipWaitPhase());
    }

    @Test
    void damageFilterBlocksAndUnregistersCleanly() {
        GodWandApi.DamageFilter blockAll = (target, caster) -> false;
        try {
            GodWandApi.registerDamageFilter(blockAll);
            assertFalse(GodWandApi.allowsDamage(null, null));
        } finally {
            GodWandApi.unregisterDamageFilter(blockAll);
        }
        assertTrue(GodWandApi.allowsDamage(null, null));
        assertFalse(SpellDamage.affects(null, null));
    }

    @Test
    void castListenersFireAndUnregisterCleanly() {
        AtomicInteger count = new AtomicInteger();
        GodWandApi.SkillCastListener listener = (level, caster, skill, targetPos) -> count.incrementAndGet();
        try {
            GodWandApi.registerCastListener(listener);
            GodWandApi.notifySkillCast(null, null, GodWandSkill.ATOMIC, null);
            assertEquals(1, count.get());
        } finally {
            GodWandApi.unregisterCastListener(listener);
        }
        GodWandApi.notifySkillCast(null, null, GodWandSkill.ATOMIC, null);
        assertEquals(1, count.get());
    }

    @Test
    void entityCastProjectileTerrainControlsAndPoseGuardExist() throws NoSuchMethodException {
        var blockLegacy = BlockDominionManager.class.getMethod(
                "castAsEntity", ServerLevel.class, LivingEntity.class, Vec3.class, int.class);
        var blockTerrainAware = BlockDominionManager.class.getMethod(
                "castAsEntity", ServerLevel.class, LivingEntity.class, Vec3.class, int.class, boolean.class);
        assertTrue(Modifier.isPublic(blockLegacy.getModifiers()));
        assertTrue(Modifier.isStatic(blockLegacy.getModifiers()));
        assertTrue(Modifier.isPublic(blockTerrainAware.getModifiers()));
        assertTrue(Modifier.isStatic(blockTerrainAware.getModifiers()));

        for (Class<?> projectileClass : new Class<?>[]{
                DominionBlockProjectileEntity.class,
                StoneCannonProjectileEntity.class
        }) {
            var getter = projectileClass.getMethod("allowsTerrainDamage");
            var setter = projectileClass.getMethod("setAllowTerrainDamage", boolean.class);
            assertEquals(boolean.class, getter.getReturnType(), projectileClass.getSimpleName() + " getter");
            assertTrue(Modifier.isPublic(getter.getModifiers()));
            assertTrue(Modifier.isPublic(setter.getModifiers()));
        }

        assertFalse(GodWandClientApi.shouldSuppressVanillaPoseById(-1));
        assertFalse(GodWandClientApi.shouldSuppressVanillaPoseById(42));
    }

    @Test
    void flightStateApiReplacesBlockWingsQueries() throws NoSuchMethodException {
        assertArrayEquals(new String[]{"NONE", "BLOCK_WINGS", "RADIANT_KI"},
                java.util.Arrays.stream(GodWandClientApi.FlightSource.values()).map(Enum::name).toArray());
        assertArrayEquals(new String[]{"INACTIVE", "HOVER", "GLIDE_MACH"},
                java.util.Arrays.stream(GodWandClientApi.FlightMode.values()).map(Enum::name).toArray());

        var query = GodWandClientApi.class.getMethod("getFlightState", LivingEntity.class);
        assertTrue(Modifier.isPublic(query.getModifiers()));
        assertTrue(Modifier.isStatic(query.getModifiers()));
        assertEquals(GodWandClientApi.FlightState.class, query.getReturnType());

        assertSame(GodWandClientApi.FlightState.NONE, GodWandClientApi.getFlightState(null));
        assertFalse(GodWandClientApi.FlightState.NONE.flying());
        assertTrue(new GodWandClientApi.FlightState(GodWandClientApi.FlightSource.RADIANT_KI,
                GodWandClientApi.FlightMode.HOVER).flying());

        assertThrows(NoSuchMethodException.class,
                () -> GodWandClientApi.class.getMethod("getLocalBlockWingsState"));
        assertThrows(NoSuchMethodException.class,
                () -> GodWandClientApi.class.getMethod("isBlockDominionWingFlying", LivingEntity.class));
    }
}
