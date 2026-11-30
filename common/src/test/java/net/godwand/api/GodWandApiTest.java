package net.godwand.api;

import net.godwand.item.GodWandItem;
import net.godwand.skill.SpellDamage;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GodWandApiTest {

    @Test
    void skillEnumMatchesAllWandModes() {
        assertEquals(GodWandItem.TOTAL_MODES, GodWandSkill.values().length);
        for (int m = 0; m < GodWandItem.TOTAL_MODES; m++) {
            GodWandSkill s = GodWandSkill.fromMode(m);
            assertEquals(m, s.modeId());
            if (m == GodWandItem.MODE_SPATIAL_PATH) {
                assertFalse(s.supportsEntityCast(), "Spatial Path should not be entity-castable");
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
}
