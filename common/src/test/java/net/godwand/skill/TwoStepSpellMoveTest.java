package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.*;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Silent Gate and Sword Rain: built by one click, cast by a second one or by the wait running out. */
class TwoStepSpellMoveTest extends SpellMoveFixture {
    private int phase = -1;

    @BeforeEach void setUp() {
        var connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        player.connection = connection;
        when(world.clip(any())).thenReturn(BlockHitResult.miss(Vec3.ZERO, net.minecraft.core.Direction.UP, net.minecraft.core.BlockPos.ZERO));
        SilentGateManager.clearAllTasks();
        SwordRainManager.clearAllTasks();
        SilentGateManager.sender = (level, pos, payload) -> { if (payload instanceof SilentGatePayload p) phase = p.phase(); };
        SwordRainManager.sender = (level, pos, payload) -> { if (payload instanceof SwordRainPayload p) phase = p.phase(); };
    }
    @AfterEach void clear() {
        SilentGateManager.clearAllTasks();
        SwordRainManager.clearAllTasks();
    }

    private void waitingGate() {
        selected(GodWandItem.MODE_SILENT_GATE);
        assertTrue(SilentGateManager.click(player, HAND));
        now[0] += SilentGateSequence.BUILD_TICKS;
        SilentGateManager.tick(world);
        assertTrue(asked.isEmpty(), "building is free");
    }
    private void waitingRain() {
        selected(GodWandItem.MODE_SWORD_RAIN);
        assertTrue(SwordRainManager.click(player, HAND));
        now[0] += SwordRainSequence.BUILD_TICKS;
        SwordRainManager.tick(world);
        assertTrue(asked.isEmpty(), "building is free");
    }

    @Test void gateCommitsOnTheSecondClick() {
        waitingGate();
        assertTrue(SilentGateManager.click(player, HAND));
        committed(SpellMove.SILENT_GATE);
        assertEquals(List.of(GodWandSkill.SILENT_GATE), old);
        assertEquals(SilentGateSequence.Phase.BARRAGE.ordinal(), phase);
    }

    @Test void gateCommitsWhenTheWaitRunsOut() {
        waitingGate();
        now[0] += GodWandConfig.SERVER.gateWaitTicks;
        SilentGateManager.tick(world);
        committed(SpellMove.SILENT_GATE);
        assertEquals(1, old.size());
    }

    @Test void deniedGateIsCancelledEitherWay() {
        waitingGate();
        deny = true;
        assertFalse(SilentGateManager.click(player, HAND));
        refused(SpellMove.SILENT_GATE);
        gateIsGone();

        asked.clear(); deny = false; phase = -1;
        waitingGate();
        deny = true;
        now[0] += GodWandConfig.SERVER.gateWaitTicks;
        SilentGateManager.tick(world);
        refused(SpellMove.SILENT_GATE);
        gateIsGone();
    }
    private void gateIsGone() {
        assertEquals(SilentGatePayload.CANCEL, phase);
        assertFalse(SilentGateManager.movementLocked(player));
        assertFalse(SilentGateManager.invulnerable(player));
    }

    @Test void gateCooldownIsModified() {
        waitingGate();
        cooldownsBecome(0);
        SilentGateManager.cancelFromClient(player, 1000);
        cooldown(GodWandItem.MODE_SILENT_GATE, 0);
    }

    @Test void rainCommitsOnTheSecondClick() {
        waitingRain();
        assertTrue(SwordRainManager.click(player, HAND));
        committed(SpellMove.SWORD_RAIN);
        assertEquals(List.of(GodWandSkill.SWORD_RAIN), old);
        assertEquals(SwordRainSequence.Phase.ATTACK.ordinal(), phase);
    }

    @Test void rainCommitsWhenTheWaitRunsOut() {
        waitingRain();
        now[0] += GodWandConfig.SERVER.swordWaitTicks;
        SwordRainManager.tick(world);
        committed(SpellMove.SWORD_RAIN);
        assertEquals(1, old.size());
    }

    @Test void deniedRainSetsTheCasterDownEitherWay() {
        waitingRain();
        deny = true;
        assertFalse(SwordRainManager.click(player, HAND));
        refused(SpellMove.SWORD_RAIN);
        rainIsGone();

        asked.clear(); deny = false; phase = -1;
        waitingRain();
        clearInvocations(player.connection);
        deny = true;
        now[0] += GodWandConfig.SERVER.swordWaitTicks;
        SwordRainManager.tick(world);
        refused(SpellMove.SWORD_RAIN);
        rainIsGone();
    }
    private void rainIsGone() {
        assertEquals(SwordRainPayload.CANCEL, phase);
        assertFalse(SwordRainManager.movementLocked(player));
        assertFalse(SwordRainManager.invulnerable(player));
        verify(player.connection, atLeastOnce()).teleport(0, 0, 0, player.getYRot(), player.getXRot());
    }

    @Test void rainCooldownIsModified() {
        waitingRain();
        cooldownsBecome(3);
        SwordRainManager.cancelFromClient(player, 1000);
        cooldown(GodWandItem.MODE_SWORD_RAIN, 3);
    }
}
