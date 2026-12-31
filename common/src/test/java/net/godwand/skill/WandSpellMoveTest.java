package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.entity.ArcaneOrbEntity;
import net.godwand.item.GodWandItem;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The moves that commit in the wand itself: Singularity, Earth Drill, Stone Cannon and Supernova. */
class WandSpellMoveTest extends SpellMoveFixture {
    private static final int USE = 72000;
    private GodWandItem item;
    private MockedStatic<RatioCollapseManager> drill;
    private MockedStatic<StoneCannonManager> cannon;
    private MockedStatic<SupernovaManager> supernova;
    private MockedConstruction<ArcaneOrbEntity> orbs;

    @BeforeEach void item() {
        modes.close();
        modes = mockStatic(GodWandItem.class, call -> call.getMethod().getName().equals("cancelSupernova")
                ? call.callRealMethod() : RETURNS_DEFAULTS.answer(call));
        item = mock(GodWandItem.class, CALLS_REAL_METHODS);
        doReturn(USE).when(item).getUseDuration(any(), any());
        drill = mockStatic(RatioCollapseManager.class);
        cannon = mockStatic(StoneCannonManager.class);
        cannon.when(() -> StoneCannonManager.calculateChargeLevel(anyInt())).thenCallRealMethod();
        supernova = mockStatic(SupernovaManager.class);
        orbs = mockConstruction(ArcaneOrbEntity.class);
    }

    @AfterEach void clear() {
        drill.close();
        cannon.close();
        supernova.close();
        orbs.close();
    }

    private void release(int mode, int charged) {
        selected(mode);
        item.releaseUsing(wand, world, player, USE - charged);
    }

    private void levels(int mode, SpellMove move, int... charges) {
        for (int i = 0; i < charges.length; i++) {
            asked.clear();
            events.clear();
            old.clear();
            release(mode, charges[i]);
            assertEquals(new SpellCast(move, i + 1, 0, false), committed(move));
            assertEquals(List.of(move.skill()), old);
            cooldown(mode, GodWandConfig.skillCooldownTicks(mode, i + 1));
            cooldowns.clearInvocations();
        }
    }

    @Test void singularity() {
        levels(GodWandItem.MODE_ARCANE_ORB, SpellMove.SINGULARITY, 0, 20, 45);
        assertEquals(3, orbs.constructed().size());
    }

    @Test void deniedSingularity() {
        deny = true;
        release(GodWandItem.MODE_ARCANE_ORB, 45);
        refused(SpellMove.SINGULARITY);
        assertTrue(orbs.constructed().isEmpty());
        verify(player, never()).push(anyDouble(), anyDouble(), anyDouble());
    }

    @Test void earthDrill() {
        levels(GodWandItem.MODE_RATIO_COLLAPSE, SpellMove.EARTH_DRILL, 0, 22, 44, 68);
        drill.verify(() -> RatioCollapseManager.cast(player, 4));
    }

    @Test void stoneCannon() {
        levels(GodWandItem.MODE_STONE_CANNON, SpellMove.STONE_CANNON, 0, 25, 50, 80);
        cannon.verify(() -> StoneCannonManager.fire(player, 80));
    }

    @Test void deniedDrillAndCannon() {
        deny = true;
        release(GodWandItem.MODE_RATIO_COLLAPSE, 68);
        refused(SpellMove.EARTH_DRILL);
        drill.verifyNoInteractions();
        asked.clear();
        release(GodWandItem.MODE_STONE_CANNON, 80);
        refused(SpellMove.STONE_CANNON);
        cannon.verify(() -> StoneCannonManager.fire(any(), anyInt()), never());
    }

    @Test void modifiedCooldownsStartEvenAtZero() {
        cooldownsBecome(0);
        release(GodWandItem.MODE_ARCANE_ORB, 45);
        release(GodWandItem.MODE_RATIO_COLLAPSE, 68);
        release(GodWandItem.MODE_STONE_CANNON, 80);
        cooldown(GodWandItem.MODE_ARCANE_ORB, 0);
        cooldown(GodWandItem.MODE_RATIO_COLLAPSE, 0);
        cooldown(GodWandItem.MODE_STONE_CANNON, 0);
    }

    private void holdSupernova(int ticks) {
        selected(GodWandItem.MODE_SUPERNOVA);
        item.onUseTick(world, player, wand, USE - ticks);
    }

    @Test void supernovaCommitsWhenFull() {
        cooldownsBecome(7);
        holdSupernova(139);
        assertTrue(asked.isEmpty());
        holdSupernova(140);
        committed(SpellMove.SUPERNOVA);
        assertEquals(List.of(GodWandSkill.SUPERNOVA), old);
        supernova.verify(() -> SupernovaManager.cast(player));
        cooldown(GodWandItem.MODE_SUPERNOVA, 7);
    }

    @Test void deniedSupernovaIsCancelled() {
        deny = true;
        holdSupernova(140);
        refused(SpellMove.SUPERNOVA);
        supernova.verify(() -> SupernovaManager.cast(any()), never());
        supernova.verify(() -> SupernovaManager.cancelCharge(player));
        verify(player).stopUsingItem();
    }
}
