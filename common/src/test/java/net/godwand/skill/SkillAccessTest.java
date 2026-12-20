package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.item.*;
import net.godwand.network.SkillAccessPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkillAccessTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void lockedDominionAcceptsJoinPreferenceButStillDeniesCasts() {
        var player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(java.util.UUID.randomUUID());
        SkillGate gate = (who, skill) -> who != player;
        GodWandApi.registerSkillGate(gate);
        try {
            BlockDominionManager.handleInput(player, net.godwand.network.BlockDominionInputPayload.setAutoDefense(false));
            assertFalse(BlockDominionManager.isAutoDefenseEnabled(player));
            verify(player, never()).displayClientMessage(any(), anyBoolean());
            BlockDominionManager.handleInput(player, net.godwand.network.BlockDominionInputPayload.cageEntity(42));
            verify(player).displayClientMessage(any(), eq(true));
        } finally {
            GodWandApi.unregisterSkillGate(gate);
            BlockDominionManager.onDisconnectPreservingState(player);
        }
    }

    @Test void combineIndependentSources() {
        assertEquals(0, new SkillAccessPayload(0, -1, 0).blocked());
        assertEquals(7, new SkillAccessPayload(1, ~2, 4).blocked());
        assertEquals(1, new SkillAccessPayload(1, ~1, 1).blocked());
        assertEquals(-1, new SkillAccessPayload(0, 0, 0).blocked());
    }

    @Test void deniedInputsExplainTheGateBeforeStartingAnyTask() {
        var p = mock(ServerPlayer.class);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var wand = mock(GodWandItem.class, CALLS_REAL_METHODS);
        var stack = spy(new ItemStack(Items.STICK));
        when(stack.getItem()).thenReturn(wand);
        when(p.getMainHandItem()).thenReturn(stack);
        when(p.getItemInHand(hand)).thenReturn(stack);
        SkillGate gate = (who, skill) -> who != p;
        GodWandApi.registerSkillGate(gate);
        try {
            for (var skill : GodWandSkill.values()) {
                GodWandItem.setSkillMode(stack, skill.modeId());
                assertEquals(net.minecraft.world.InteractionResult.FAIL, wand.use(null, p, hand).getResult());
            }
            GodWandItem.setSkillMode(stack, GodWandSkill.ICE_DOMAIN.modeId());
            BlueRedManager.input(p, true);
            assertFalse(IceDomainManager.beginAura(p));
            GodWandItem.setSkillMode(stack, GodWandSkill.PURPLE.modeId());
            BlueRedManager.input(p, true);
            BlueRedManager.input(p, false);
            assertFalse(BlueRedManager.beginRed(p));
            assertFalse(AtomicManager.beginCharge(p, hand));
            assertFalse(FugaManager.beginCharge(p, hand));
            assertFalse(SwordRainManager.click(p, hand));
            assertFalse(SilentGateManager.click(p, hand));
            BlockDominionManager.handleInput(p, new net.godwand.network.BlockDominionInputPayload(0, null));
            verify(p, times(GodWandSkill.values().length + 10)).displayClientMessage(
                    argThat(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                            && tr.getKey().equals("message.godwand.skill_not_unlocked")), eq(true));
            verify(p, never()).startUsingItem(any());
        } finally {
            GodWandApi.unregisterSkillGate(gate);
        }
    }

    @Test void isolatedPlayersAndReversibleGate() {
        var first = mock(ServerPlayer.class);
        var second = mock(ServerPlayer.class);
        var skill = GodWandSkill.PURPLE;
        SkillGate broken = (p, s) -> { throw new IllegalStateException("expected test failure"); };
        SkillGate gate = (p, s) -> p != first || s != skill;
        var wand = mock(GodWandItem.class);
        var stack = spy(new ItemStack(Items.STICK));
        when(stack.getItem()).thenReturn(wand);
        WandSkillLock.lock(stack, skill.modeId());
        try {
            GodWandApi.registerSkillGate(broken);
            GodWandApi.registerSkillGate(gate);
            GodWandApi.registerSkillGate(gate);
            for (var s : GodWandSkill.values()) {
                assertEquals(s != skill, GodWandApi.isSkillAllowed(first, s));
                assertTrue(GodWandApi.isSkillAllowed(second, s));
            }
            assertFalse(SkillAccess.request(first, skill.modeId()));
            verify(first).displayClientMessage(argThat(c -> c.getString().contains("Not unlocked yet")
                    || c.getString().contains("skill_not_unlocked")), eq(true));
            var blocked = SkillAccess.snapshot(first, 1);
            assertEquals(1 << skill.modeId(), blocked.gated());
            assertEquals(0, SkillAccess.snapshot(second, 1).gated());
            WandSkillLock.stamp(stack, blocked);
            assertEquals(257, WandSkillLock.disabledMask(stack));
            assertEquals(256, WandSkillLock.gatedMask(stack));
            assertTrue(WandSkillLock.isLocked(stack));
            assertEquals(skill.modeId(), GodWandItem.getSkillMode(stack));
            GodWandApi.unregisterSkillGate(gate);
            assertTrue(GodWandApi.isSkillAllowed(first, skill));
            WandSkillLock.stamp(stack, SkillAccess.snapshot(first, 1));
            assertEquals(1, WandSkillLock.disabledMask(stack));
            assertEquals(0, WandSkillLock.gatedMask(stack));
        } finally {
            GodWandApi.unregisterSkillGate(gate);
            GodWandApi.unregisterSkillGate(broken);
        }
    }
}
