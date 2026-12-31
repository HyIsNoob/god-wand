package net.godwand.skill;

import net.godwand.api.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The rules every move shares: one check, one event right after it, a safe modifier, and addons that may fail. */
class SpellCastsTest {
    private final List<Runnable> cleanup = new ArrayList<>();

    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }
    @AfterEach void unregister() { cleanup.forEach(Runnable::run); }

    private void check(CastCheck check) {
        GodWandApi.registerCastCheck(check);
        cleanup.add(() -> GodWandApi.unregisterCastCheck(check));
    }
    private void listen(SpellCastListener listener) {
        GodWandApi.registerSpellCastListener(listener);
        cleanup.add(() -> GodWandApi.unregisterSpellCastListener(listener));
    }
    private void modify(CooldownModifier modifier) {
        GodWandApi.registerCooldownModifier(modifier);
        cleanup.add(() -> GodWandApi.unregisterCooldownModifier(modifier));
    }

    @Test void everyMoveBelongsToASkillAndEverySkillHasAMove() {
        var covered = EnumSet.noneOf(GodWandSkill.class);
        for (var move : SpellMove.values()) covered.add(move.skill());
        assertEquals(EnumSet.allOf(GodWandSkill.class), covered);
    }

    @Test void withoutAddonsEveryCastIsAllowedAndEveryCooldownIsTheConfiguredOne() {
        var player = mock(ServerPlayer.class);
        for (var move : SpellMove.values()) {
            assertTrue(SpellCasts.allow(player, move));
            assertEquals(123, SpellCasts.cooldown(player, move, 123));
        }
        verify(player, never()).displayClientMessage(any(), anyBoolean());
    }

    @Test void anAllowedCheckIsFollowedByOneEventWithTheSameCast() {
        var player = mock(ServerPlayer.class);
        var log = new ArrayList<Object>();
        check((who, cast) -> { log.add(cast); return CastCheck.Result.allow(); });
        listen((who, cast) -> { assertSame(player, who); log.add(cast); });
        assertTrue(SpellCasts.allow(player, SpellMove.EARTH_DRILL, 3, .5, true));
        var expected = new SpellCast(GodWandSkill.EARTH_DRILL, SpellMove.EARTH_DRILL, 3, .5f, true);
        assertEquals(List.of(expected, expected), log);
    }

    @Test void oneDenialStopsTheCastAndNobodyHearsOfIt() {
        var player = mock(ServerPlayer.class);
        var events = new ArrayList<SpellCast>();
        check((who, cast) -> CastCheck.Result.allow());
        check((who, cast) -> CastCheck.Result.deny(Component.literal("no mana")));
        listen((who, cast) -> events.add(cast));
        assertFalse(SpellCasts.allow(player, SpellMove.ATOMIC));
        assertTrue(events.isEmpty());
        verify(player).displayClientMessage(Component.literal("no mana"), true);
    }

    @Test void aPolledDenialDoesNotSpamTheActionBar() {
        var player = mock(ServerPlayer.class);
        check((who, cast) -> CastCheck.Result.deny(Component.literal("no mana")));
        for (player.tickCount = 100; player.tickCount < 120; player.tickCount++) SpellCasts.allow(player, SpellMove.REND);
        verify(player, times(1)).displayClientMessage(any(), eq(true));
        SpellCasts.allow(player, SpellMove.REND);
        verify(player, times(2)).displayClientMessage(any(), eq(true));
        SpellCasts.allow(player, SpellMove.CLEAVE);
        verify(player, times(3)).displayClientMessage(any(), eq(true));
    }

    @Test void aDenialWithoutAMessageStaysSilent() {
        var player = mock(ServerPlayer.class);
        check((who, cast) -> CastCheck.Result.deny());
        assertFalse(SpellCasts.allow(player, SpellMove.BLUE));
        verify(player, never()).displayClientMessage(any(), anyBoolean());
    }

    @Test void brokenAddonsAreIgnored() {
        var player = mock(ServerPlayer.class);
        var events = new ArrayList<SpellCast>();
        check((who, cast) -> { throw new IllegalStateException("expected test failure"); });
        check((who, cast) -> null);
        listen((who, cast) -> { throw new IllegalStateException("expected test failure"); });
        listen((who, cast) -> events.add(cast));
        modify((who, move, ticks) -> { throw new IllegalStateException("expected test failure"); });
        modify((who, move, ticks) -> ticks / 2);
        for (int i = 0; i < 3; i++) assertTrue(SpellCasts.allow(player, SpellMove.FUGA));
        assertEquals(3, events.size());
        assertEquals(50, SpellCasts.cooldown(player, SpellMove.FUGA, 100));
    }

    @Test void modifiersChainAndStayInsideTheTimerRange() {
        var player = mock(ServerPlayer.class);
        modify((who, move, ticks) -> move == SpellMove.RED ? ticks - 100 : ticks + 1);
        modify((who, move, ticks) -> ticks * 2);
        assertEquals(202, SpellCasts.cooldown(player, SpellMove.BLUE, 100));
        assertEquals(0, SpellCasts.cooldown(player, SpellMove.RED, 10));
        assertEquals(SkillCooldownState.MAX_TICKS, SpellCasts.cooldown(player, SpellMove.BLUE, SkillCooldownState.MAX_TICKS));
    }

    @Test void registeringTwiceCountsOnceAndUnregisteringEndsIt() {
        var player = mock(ServerPlayer.class);
        var events = new ArrayList<SpellCast>();
        SpellCastListener listener = (who, cast) -> events.add(cast);
        CastCheck deny = (who, cast) -> CastCheck.Result.deny();
        CooldownModifier zero = (who, move, ticks) -> 0;
        GodWandApi.registerSpellCastListener(listener);
        GodWandApi.registerSpellCastListener(listener);
        SpellCasts.allow(player, SpellMove.BLUE);
        assertEquals(1, events.size());
        GodWandApi.unregisterSpellCastListener(listener);
        GodWandApi.registerCastCheck(deny);
        GodWandApi.unregisterCastCheck(deny);
        GodWandApi.registerCooldownModifier(zero);
        GodWandApi.unregisterCooldownModifier(zero);
        assertTrue(SpellCasts.allow(player, SpellMove.BLUE));
        assertEquals(1, events.size());
        assertEquals(7, SpellCasts.cooldown(player, SpellMove.BLUE, 7));
    }

    @Test void onlyServerPlayersAreAsked() {
        check((who, cast) -> CastCheck.Result.deny());
        modify((who, move, ticks) -> 0);
        var client = mock(Player.class);
        assertTrue(SpellCasts.allow(client, SpellMove.SPATIAL_PATH));
        assertEquals(9, SpellCasts.cooldown(client, SpellMove.SPATIAL_PATH, 9));
    }

    @Test void theOldListenerIsNotTouchedByTheNewHooks() {
        var old = new java.util.concurrent.atomic.AtomicInteger();
        GodWandApi.SkillCastListener listener = (level, caster, skill, target) -> old.incrementAndGet();
        GodWandApi.registerCastListener(listener);
        cleanup.add(() -> GodWandApi.unregisterCastListener(listener));
        SpellCasts.allow(mock(ServerPlayer.class), SpellMove.BLUE);
        assertEquals(0, old.get());
    }
}
