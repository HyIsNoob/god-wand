package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.*;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Spatial Path, the bridge, Atomic and Fuga. */
class ChargedSpellMoveTest extends SpellMoveFixture {
    @AfterEach void clear() {
        AtomicManager.cancelCharge(player);
        FugaManager.cancelCharge(player);
        SpatialPathWalker.resetRuntime();
        SpatialBridge.resetRuntime();
    }

    @Test void pathAsksWhenTurnedOnOnly() {
        SpatialPathWalker.toggle(player);
        assertEquals(new SpellCast(SpellMove.SPATIAL_PATH, 0, 0, false), committed(SpellMove.SPATIAL_PATH));
        assertEquals(List.of(GodWandSkill.SPATIAL_PATH), old);
        deny = true;
        SpatialPathWalker.toggle(player);
        assertFalse(SpatialPathWalker.isActive(player), "turning off needs no check");
        assertEquals(1, asked.size());
        cooldowns.verify(() -> SkillCooldowns.start(player, 0, GodWandConfig.skillCooldownTicks(0, 1)), times(2));
    }

    @Test void deniedPathStaysOff() {
        deny = true;
        SpatialPathWalker.toggle(player);
        refused(SpellMove.SPATIAL_PATH);
        assertFalse(SpatialPathWalker.isActive(player));
        assertTrue(sent(SpatialAuraPayload.class).isEmpty());
    }

    @Test void bridgeBringsThePathButCountsOnce() {
        SpatialBridge.toggle(player);
        committed(SpellMove.SPATIAL_BRIDGE);
        assertEquals(List.of(GodWandSkill.SPATIAL_PATH), old);
        assertTrue(SpatialPathWalker.isActive(player));
        assertTrue(SpatialBridge.isActive(player));
        deny = true;
        SpatialBridge.toggle(player);
        assertFalse(SpatialBridge.isActive(player));
        assertTrue(SpatialPathWalker.isActive(player));
        assertEquals(1, asked.size());
    }

    @Test void bridgePressedWhileThePathCoolsDownWaitsForThePath() {
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(false);
        SpatialBridge.toggle(player);
        committed(SpellMove.SPATIAL_BRIDGE);
        assertEquals(List.of(), old);
        noCooldown();
        assertFalse(SpatialPathWalker.isActive(player));
        assertFalse(GodWandApi.isActive(player, SustainedMove.SPATIAL_BRIDGE), "nothing to drain for without the path");
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(true);
        SpatialPathWalker.toggle(player);
        assertTrue(GodWandApi.isActive(player, SustainedMove.SPATIAL_BRIDGE));
    }

    @Test void deniedBridgeLeavesThePathAsItWas() {
        deny = true;
        SpatialBridge.toggle(player);
        refused(SpellMove.SPATIAL_BRIDGE);
        assertFalse(SpatialPathWalker.isActive(player));
        assertFalse(SpatialBridge.isActive(player));
    }

    @Test void stoppingPathAndBridgeIgnoresGateAndCooldown() {
        SpatialBridge.toggle(player);
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(false);
        SkillGate closed = (who, skill) -> false;
        GodWandApi.registerSkillGate(closed);
        try {
            assertTrue(GodWandApi.isActive(player, SustainedMove.SPATIAL_BRIDGE));
            assertTrue(GodWandApi.stop(player, SustainedMove.SPATIAL_BRIDGE));
            assertFalse(GodWandApi.isActive(player, SustainedMove.SPATIAL_BRIDGE));
            assertTrue(GodWandApi.isActive(player, SustainedMove.SPATIAL_PATH));
            assertTrue(GodWandApi.stop(player, SustainedMove.SPATIAL_PATH));
            assertFalse(GodWandApi.isActive(player, SustainedMove.SPATIAL_PATH));
            assertFalse(GodWandApi.stop(player, SustainedMove.SPATIAL_PATH));
        } finally { GodWandApi.unregisterSkillGate(closed); }
        assertEquals(1, asked.size());
    }

    private void armAtomic() {
        selected(GodWandItem.MODE_ATOMIC);
        assertTrue(AtomicManager.click(player, HAND));
        assertTrue(asked.isEmpty(), "opening the scene is free");
        assertTrue(AtomicManager.arm(player));
    }

    @Test void atomicCommitsOnTheSecondClick() {
        armAtomic();
        cooldownsBecome(0);
        assertTrue(AtomicManager.click(player, HAND));
        committed(SpellMove.ATOMIC);
        assertEquals(List.of(GodWandSkill.ATOMIC), old);
        cooldown(GodWandItem.MODE_ATOMIC, 0);
        AtomicManager.clearAllTasks();
    }

    @Test void deniedAtomicIsCancelled() {
        armAtomic();
        deny = true;
        assertFalse(AtomicManager.click(player, HAND));
        refused(SpellMove.ATOMIC);
        assertFalse(AtomicManager.movementLocked(player));
        assertFalse(AtomicManager.invulnerable(player));
        var last = sent(AtomicFxPayload.class);
        assertEquals(AtomicFxPayload.CANCEL, last.get(last.size() - 1).phase());
    }

    private void drawFuga() {
        selected(GodWandItem.MODE_FUGA);
        assertTrue(FugaManager.click(player, HAND));
        now[0] += FugaSequence.CHARGE_TICKS;
        assertTrue(asked.isEmpty(), "forming the bow is free");
    }

    @Test void fugaCommitsWhenLoosed() {
        drawFuga();
        cooldownsBecome(5);
        assertTrue(FugaManager.click(player, HAND));
        committed(SpellMove.FUGA);
        assertEquals(List.of(GodWandSkill.FUGA), old);
        cooldown(GodWandItem.MODE_FUGA, 5);
    }

    @Test void deniedFugaIsCancelled() {
        drawFuga();
        deny = true;
        assertFalse(FugaManager.click(player, HAND));
        refused(SpellMove.FUGA);
        assertFalse(FugaManager.movementLocked(player));
        assertFalse(FugaManager.invulnerable(player));
        var last = sent(FugaFxPayload.class);
        assertEquals(FugaFxPayload.CANCEL, last.get(last.size() - 1).phase());
        verify(player, never()).setDeltaMovement(anyDouble(), anyDouble(), anyDouble());
    }
}
