package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.*;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Radiant Ki. */
class KiSpellMoveTest extends SpellMoveFixture {
    private static final int RMB = 1, LMB = 2, SHIFT = 4;
    private final boolean[] air = {true};

    @BeforeEach void ki() {
        selected(GodWandItem.MODE_KI);
        player.connection = mock(ServerGamePacketListenerImpl.class,
                withSettings().extraInterfaces(net.godwand.mixin.ServerGamePacketListenerAccessor.class));
        when(world.players()).thenReturn(List.of(player));
        when(world.getBlockState(any())).thenReturn(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        var sources = mock(net.minecraft.world.damagesource.DamageSources.class);
        when(world.damageSources()).thenReturn(sources);
        when(world.hasChunkAt(any(BlockPos.class))).thenReturn(true);
        when(world.noCollision(any(), any())).thenAnswer(i -> air[0]);
        when(world.clip(any())).thenAnswer(i -> BlockHitResult.miss(new Vec3(0, 1.6, 30), net.minecraft.core.Direction.UP, BlockPos.ZERO));
        when(world.getWorldBorder()).thenReturn(new net.minecraft.world.level.border.WorldBorder());
        when(player.getEyeHeight()).thenReturn(1.6f);
    }

    @AfterEach void clear() { KiServer.stopped(); }

    private static void clock(int ticks) {
        try {
            var f = KiServer.class.getDeclaredField("clock");
            f.setAccessible(true);
            f.setInt(null, f.getInt(null) + ticks);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void keys(int bits) {
        clock(1);
        assertTrue(KiServer.input(player, bits));
    }

    /** One tick of this player's Ki. */
    private void update() {
        try {
            var f = KiServer.class.getDeclaredField("states");
            f.setAccessible(true);
            Object state = ((java.util.Map<?, ?>) f.get(null)).get(player.getUUID());
            Method m = KiServer.class.getDeclaredMethod("update");
            m.setAccessible(true);
            m.invoke(state);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e.getCause()); }
    }

    private void forget() {
        asked.clear();
        events.clear();
        old.clear();
        cooldowns.clearInvocations();
        net.godwand.test.TestNetworkHelper.clear();
    }

    private CrimsonNet.Kind lastCue() { return last().kind(); }
    private CrimsonNet.Fx last() {
        var all = sent(CrimsonNet.Fx.class);
        return all.get(all.size() - 1);
    }

    private void step() {
        keys(LMB);
        keys(0);
        assertTrue(asked.isEmpty(), "aiming is free");
        clock(KiServer.STEP_WAIT);
        update();
    }

    @Test void flashStepKeepsItsMinimum() {
        cooldownsBecome(0);
        step();
        committed(SpellMove.FLASH_STEP);
        assertEquals(List.of(GodWandSkill.KI), old);
        cooldown(SkillCooldownState.KI_TELEPORT, 8);
        verify(player.connection).teleport(anyDouble(), anyDouble(), anyDouble(), anyFloat(), anyFloat(), any());
    }

    @Test void deniedFlashStepStaysAndIsReadyAgain() {
        deny = true;
        step();
        assertEquals(List.of(), events);
        assertEquals(List.of(), old);
        cooldown(SkillCooldownState.KI_TELEPORT, 0);
        assertEquals(CrimsonNet.Kind.KI_STEP, lastCue());
        assertEquals(-1, last().data());
        verifyNoInteractions(player.connection);
    }

    private void wave(int held) {
        keys(RMB);
        clock(held - 1);
        keys(0);
    }

    @Test void waveCarriesItsCharge() {
        wave(KiServer.CHARGE_FULL / 2);
        assertEquals(new SpellCast(SpellMove.KI_WAVE, 0, .5f, false), committed(SpellMove.KI_WAVE));
        assertEquals(1, old.size());
        noCooldown();
        assertEquals(CrimsonNet.Kind.KI_BEAM, lastCue());
    }

    @Test void waveCooldownIsReplaced() {
        int configured = GodWandConfig.SERVER.kiBeamCooldownTicks;
        GodWandConfig.SERVER.kiBeamCooldownTicks = 100;
        try {
            cooldownsBecome(0);
            wave(KiServer.CHARGE_FULL);
            cooldown(SkillCooldownState.KI_BEAM, 0);
        } finally { GodWandConfig.SERVER.kiBeamCooldownTicks = configured; }
    }

    @Test void deniedWave() {
        deny = true;
        wave(KiServer.CHARGE_FULL);
        refused(SpellMove.KI_WAVE);
        assertEquals(CrimsonNet.Kind.KI_CANCEL, lastCue());
    }

    private void sense() {
        keys(RMB | LMB);
        keys(0);
    }

    private void senseUp() {
        sense();
        clock(KiServer.CUTSCENE);
        forget();
    }

    @Test void silverSense() {
        sense();
        committed(SpellMove.SILVER_SENSE);
        assertEquals(1, old.size());
        assertFalse(GodWandApi.isActive(player, SustainedMove.SILVER_SENSE), "still awakening");
        assertFalse(GodWandApi.stop(player, SustainedMove.SILVER_SENSE));
        clock(KiServer.CUTSCENE);
        assertTrue(GodWandApi.isActive(player, SustainedMove.SILVER_SENSE));
        cooldownsBecome(6);
        assertTrue(GodWandApi.stop(player, SustainedMove.SILVER_SENSE));
        assertFalse(GodWandApi.isActive(player, SustainedMove.SILVER_SENSE));
        assertFalse(GodWandApi.stop(player, SustainedMove.SILVER_SENSE));
        assertEquals(CrimsonNet.Kind.KI_END, lastCue());
        clock(KiServer.FADE);
        update();
        cooldown(GodWandItem.MODE_KI, 6);
        assertEquals(1, asked.size());
    }

    @Test void deniedSense() {
        deny = true;
        sense();
        refused(SpellMove.SILVER_SENSE);
        assertFalse(KiServer.invulnerable(player));
        assertTrue(sent(CrimsonNet.Fx.class).isEmpty());
    }

    /** Dives onto the ground with the Sense up. */
    private void plunge(boolean refused) {
        senseUp();
        KiServer.input(player, KiServer.FLY);
        double[] y = {60};
        when(player.position()).thenAnswer(i -> new Vec3(0, y[0], 0));
        when(player.getY()).thenAnswer(i -> y[0]);
        for (int i = 0; i < 6; i++) {
            clock(1);
            y[0] -= 2.4;
            update();
        }
        forget();
        air[0] = false;
        deny = refused;
        KiServer.input(player, KiServer.LAND);
    }

    @Test void silverStrike() {
        plunge(false);
        SpellCast cast = committed(SpellMove.SILVER_STRIKE);
        assertEquals(1f, cast.charge(), 1e-3);
        assertEquals(List.of(), old, "the strike never had the old event");
        assertTrue(sent(CrimsonNet.Fx.class).stream().anyMatch(f -> f.kind() == CrimsonNet.Kind.KI_LAND && f.angle() > 0));
    }

    @Test void deniedStrikeIsAPlainLanding() {
        plunge(true);
        refused(SpellMove.SILVER_STRIKE);
        assertTrue(sent(CrimsonNet.Fx.class).stream().filter(f -> f.kind() == CrimsonNet.Kind.KI_LAND).allMatch(f -> f.angle() == 0));
        assertTrue(GodWandApi.isActive(player, SustainedMove.SILVER_SENSE));
    }

    private void sphere() {
        keys(RMB | SHIFT);
        keys(0);
    }

    @Test void worldSphere() {
        cooldownsBecome(0);
        sphere();
        committed(SpellMove.WORLD_SPHERE);
        assertEquals(1, old.size());
        cooldown(SkillCooldownState.KI_BOMB, 0);
    }

    @Test void deniedSphere() {
        deny = true;
        sphere();
        refused(SpellMove.WORLD_SPHERE);
        assertFalse(KiServer.invulnerable(player));
        assertTrue(sent(CrimsonNet.Fx.class).isEmpty());
    }
}
