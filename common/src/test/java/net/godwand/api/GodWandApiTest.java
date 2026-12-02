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
        assertEquals(GodWandItem.TOTAL_MODES, GodWandSkill.values().length);
        for (int m = 0; m < GodWandItem.TOTAL_MODES; m++) {
            GodWandSkill s = GodWandSkill.fromMode(m);
            assertEquals(m, s.modeId());
            // Ice Domain has no companion cast yet (1.9.0 in progress).
            if (m == GodWandItem.MODE_SPATIAL_PATH || m == GodWandItem.MODE_ICE_DOMAIN) {
                assertFalse(s.supportsEntityCast(), s + " should not be entity-castable");
            } else {
                assertTrue(s.supportsEntityCast(), s + " should be entity-castable");
            }
        }
        assertEquals(GodWandSkill.SPATIAL_PATH, GodWandSkill.fromMode(-1));
        assertEquals(GodWandSkill.SPATIAL_PATH, GodWandSkill.fromMode(999));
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
}
