package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.enuma.EaServer;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.network.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Ice Domain, Crimson Shrine, Event Horizon and Enuma Elish. */
class DomainSpellMoveTest extends SpellMoveFixture {
    private static final int RMB = 1, LMB = 2, SHIFT = 4;

    @BeforeEach void server() {
        var server = mock(MinecraftServer.class);
        when(server.getTickCount()).thenAnswer(i -> (int) now[0]);
        when(world.getServer()).thenReturn(server);
        when(world.players()).thenReturn(List.of(player));
        var sources = mock(net.minecraft.world.damagesource.DamageSources.class);
        when(player.damageSources()).thenReturn(sources);
        when(world.damageSources()).thenReturn(sources);
        when(player.pick(anyDouble(), anyFloat(), anyBoolean())).thenAnswer(i -> BlockHitResult.miss(new Vec3(0, 1.6, 32), net.minecraft.core.Direction.UP, net.minecraft.core.BlockPos.ZERO));
        when(world.getBlockState(any())).thenReturn(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        when(world.clip(any())).thenAnswer(i -> BlockHitResult.miss(new Vec3(0, 1.6, 60), net.minecraft.core.Direction.UP, net.minecraft.core.BlockPos.ZERO));
    }

    @AfterEach void clear() {
        IceDomainManager.clearAllTasks();
        CrimsonServer.stopped();
        VoidDomain.closeByUuid(player.getUUID());
        EaServer.input(player, new EaInputPayload(1, 3));
    }

    private void forget() {
        asked.clear();
        events.clear();
        old.clear();
        cooldowns.clearInvocations();
        net.godwand.test.TestNetworkHelper.clear();
    }

    // ---------------------------------------------------------------- Ice

    private IceDomainPayload ice() {
        var all = sent(IceDomainPayload.class);
        return all.get(all.size() - 1);
    }

    @Test void domeAsksAndEndingItDoesNot() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        assertTrue(IceDomainManager.click(player, HAND));
        committed(SpellMove.TIME_DOME);
        assertEquals(List.of(GodWandSkill.ICE_DOMAIN), old);
        assertTrue(GodWandApi.isActive(player, SustainedMove.TIME_DOME));
        cooldownsBecome(0);
        assertTrue(GodWandApi.stop(player, SustainedMove.TIME_DOME));
        assertFalse(GodWandApi.isActive(player, SustainedMove.TIME_DOME));
        assertFalse(GodWandApi.stop(player, SustainedMove.TIME_DOME));
        assertEquals(IceDomainPayload.CANCEL, ice().phase());
        assertEquals(1, asked.size());
        cooldown(GodWandItem.MODE_ICE_DOMAIN, IceDomainSequence.NIGHT_FADE_OUT);
    }

    @Test void deniedDome() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        deny = true;
        assertFalse(IceDomainManager.click(player, HAND));
        refused(SpellMove.TIME_DOME);
        assertFalse(GodWandApi.isActive(player, SustainedMove.TIME_DOME));
        assertTrue(sent(IceDomainPayload.class).isEmpty());
    }

    @Test void frostLanceSendsTheModifiedCooldown() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        assertTrue(IceDomainManager.onLeftClick(player));
        committed(SpellMove.FROST_LANCE);
        assertEquals(1, old.size());
        assertEquals(GodWandConfig.SERVER.iceDiveCooldownTicks, ice().entityIds()[3]);
        forget();
        cooldownsBecome(0);
        assertTrue(IceDomainManager.onLeftClick(player));
        assertEquals(0, ice().entityIds()[3]);
        cooldown(SkillCooldownState.ICE_DIVE, 0);
        forget();
        deny = true;
        assertFalse(IceDomainManager.onLeftClick(player));
        refused(SpellMove.FROST_LANCE);
        assertTrue(sent(IceDomainPayload.class).isEmpty());
    }

    @Test void slashKeepsTheLanceLocked() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        cooldownsBecome(0);
        when(player.isShiftKeyDown()).thenReturn(true);
        assertTrue(IceDomainManager.onLeftClick(player));
        committed(SpellMove.ICE_SLASH);
        assertEquals(1, old.size());
        cooldown(SkillCooldownState.ICE_SLASH, 0);
        cooldown(SkillCooldownState.ICE_DIVE, IceDomainSequence.SLASH_CUT + IceDomainSequence.SLASH_RUN);
        assertEquals(0, ice().entityIds()[2]);
    }

    @Test void auraAsksOnceAndADeniedSlashLeavesItBurning() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        assertTrue(IceDomainManager.beginAura(player));
        committed(SpellMove.FROST_AURA);
        assertEquals(1, old.size());
        assertTrue(GodWandApi.isActive(player, SustainedMove.FROST_AURA));
        forget();
        deny = true;
        assertFalse(IceDomainManager.onLeftClick(player));
        refused(SpellMove.ICE_SLASH);
        assertTrue(GodWandApi.isActive(player, SustainedMove.FROST_AURA));
        cooldownsBecome(9);
        assertTrue(GodWandApi.stop(player, SustainedMove.FROST_AURA));
        assertFalse(GodWandApi.isActive(player, SustainedMove.FROST_AURA));
        assertFalse(GodWandApi.stop(player, SustainedMove.FROST_AURA));
        cooldown(SkillCooldownState.ICE_AURA, 9);
        assertArrayEquals(new int[]{0, 9}, ice().entityIds());
    }

    @Test void deniedAura() {
        selected(GodWandItem.MODE_ICE_DOMAIN);
        deny = true;
        assertFalse(IceDomainManager.beginAura(player));
        refused(SpellMove.FROST_AURA);
        assertFalse(GodWandApi.isActive(player, SustainedMove.FROST_AURA));
    }

    // ---------------------------------------------------------------- Crimson Shrine

    private void keys(int bits) {
        now[0]++;
        CrimsonServer.input(player, bits, 0);
    }

    private CrimsonNet.Kind lastCue() {
        var all = sent(CrimsonNet.Fx.class);
        return all.get(all.size() - 1).kind();
    }

    private void openShrine() {
        selected(GodWandItem.MODE_CRIMSON_SHRINE);
        keys(RMB | SHIFT);
        keys(0);
    }

    @Test void shrineAsksAndClosingItDoesNot() {
        cooldownsBecome(0);
        openShrine();
        committed(SpellMove.CRIMSON_SHRINE);
        assertEquals(List.of(GodWandSkill.CRIMSON_SHRINE), old);
        cooldown(GodWandItem.MODE_CRIMSON_SHRINE, 0);
        assertTrue(GodWandApi.isActive(player, SustainedMove.CRIMSON_SHRINE));
        now[0] += CrimsonNet.ACTIVE;
        assertTrue(GodWandApi.stop(player, SustainedMove.CRIMSON_SHRINE));
        assertFalse(GodWandApi.isActive(player, SustainedMove.CRIMSON_SHRINE));
        assertFalse(GodWandApi.stop(player, SustainedMove.CRIMSON_SHRINE));
        assertEquals(CrimsonNet.Kind.CLOSE, lastCue());
        assertEquals(1, asked.size());
    }

    @Test void deniedShrine() {
        deny = true;
        openShrine();
        refused(SpellMove.CRIMSON_SHRINE);
        assertFalse(GodWandApi.isActive(player, SustainedMove.CRIMSON_SHRINE));
        assertTrue(sent(CrimsonNet.Fx.class).isEmpty());
    }

    @Test void everyCutOfRendIsAsked() {
        selected(GodWandItem.MODE_CRIMSON_SHRINE);
        for (int i = 0; i < 5; i++) {
            now[0] += 10;
            keys(RMB);
            keys(0);
        }
        assertEquals(5, events.size());
        assertEquals(asked, events);
        assertEquals(5, old.size());
        cooldown(SkillCooldownState.REND_SLOT, GodWandConfig.cooldownTicks(GodWandConfig.SERVER.rendCooldownTicks));
        forget();
        deny = true;
        now[0] += 20;
        keys(RMB);
        keys(0);
        refused(SpellMove.REND);
        assertTrue(sent(CrimsonNet.Fx.class).isEmpty());
    }

    private void cleave() {
        selected(GodWandItem.MODE_CRIMSON_SHRINE);
        keys(LMB);
        keys(0);
    }

    @Test void cleaveCommitsWhenLetGo() {
        cooldownsBecome(3);
        cleave();
        committed(SpellMove.CLEAVE);
        assertEquals(1, old.size());
        cooldown(SkillCooldownState.CLEAVE_SLOT, 3);
    }

    @Test void deniedCleave() {
        deny = true;
        cleave();
        refused(SpellMove.CLEAVE);
        assertTrue(sent(CrimsonNet.Fx.class).isEmpty());
        keys(0);
        assertEquals(1, asked.size());
    }

    private void worldSlash(int held) {
        selected(GodWandItem.MODE_CRIMSON_SHRINE);
        keys(RMB | LMB);
        now[0] += held;
        keys(0);
    }

    @Test void worldSlash() {
        cooldownsBecome(0);
        worldSlash(CrimsonNet.worldCharge(false));
        assertEquals(new SpellCast(SpellMove.WORLD_SLASH, 0, 0, false), committed(SpellMove.WORLD_SLASH));
        assertEquals(1, old.size());
        cooldown(SkillCooldownState.WORLD_SLOT, 0);
        assertEquals(CrimsonNet.Kind.RELEASE, lastCue());
    }

    @Test void deniedWorldSlashIsCancelledWithoutADelay() {
        deny = true;
        worldSlash(CrimsonNet.worldCharge(false));
        refused(SpellMove.WORLD_SLASH);
        assertEquals(CrimsonNet.Kind.CANCEL, lastCue());
    }

    @Test void worldSlashLetGoTooEarlyKeepsItsCancelDelay() {
        cooldownsBecome(0);
        worldSlash(5);
        assertTrue(asked.isEmpty());
        cooldown(SkillCooldownState.WORLD_SLOT, 60);
    }

    @Test void worldSlashInTheShrineIsBoosted() {
        openShrine();
        now[0] += CrimsonNet.ACTIVE;
        forget();
        deny = true;
        worldSlash(CrimsonNet.worldCharge(true));
        refused(SpellMove.WORLD_SLASH);
        assertTrue(asked.get(0).boosted());
        forget();
        deny = false;
        now[0] += 10;
        worldSlash(CrimsonNet.worldCharge(true));
        assertTrue(committed(SpellMove.WORLD_SLASH).boosted(), "the refused cast did not use up the token");
        noCooldown();
        forget();
        now[0] += 10;
        worldSlash(CrimsonNet.worldCharge(false));
        assertFalse(committed(SpellMove.WORLD_SLASH).boosted());
    }

    // ---------------------------------------------------------------- Event Horizon

    @Test void horizonAsksAndClosingItDoesNot() {
        selected(GodWandItem.MODE_BLUE_RED);
        cooldownsBecome(4);
        VoidDomain.cast(player);
        committed(SpellMove.EVENT_HORIZON);
        assertEquals(List.of(GodWandSkill.PURPLE), old);
        cooldown(SkillCooldownState.HORIZON_SLOT, 4);
        assertTrue(GodWandApi.isActive(player, SustainedMove.EVENT_HORIZON));
        assertTrue(GodWandApi.stop(player, SustainedMove.EVENT_HORIZON));
        assertFalse(GodWandApi.isActive(player, SustainedMove.EVENT_HORIZON));
        assertFalse(GodWandApi.stop(player, SustainedMove.EVENT_HORIZON));
        assertEquals(1, asked.size());
    }

    @Test void deniedHorizon() {
        selected(GodWandItem.MODE_BLUE_RED);
        deny = true;
        VoidDomain.cast(player);
        refused(SpellMove.EVENT_HORIZON);
        assertFalse(GodWandApi.isActive(player, SustainedMove.EVENT_HORIZON));
        assertTrue(sent(VoidDomain.Sky.class).isEmpty());
    }

    // ---------------------------------------------------------------- Enuma Elish

    private void enuma() {
        selected(GodWandItem.MODE_ENUMA_ELISH);
        EaServer.input(player, new EaInputPayload(1, 0));
        assertTrue(EaServer.locked(player));
        now[0] += 5;
        EaServer.input(player, new EaInputPayload(1, 2));
        assertTrue(asked.isEmpty(), "a press before it is ready does not fire");
        now[0] += 400;
        EaServer.input(player, new EaInputPayload(1, 2));
    }

    @Test void enumaCommitsWhenItFires() {
        cooldownsBecome(0);
        enuma();
        committed(SpellMove.ENUMA_ELISH);
        assertEquals(List.of(GodWandSkill.ENUMA_ELISH), old);
        cooldown(GodWandItem.MODE_ENUMA_ELISH, 0);
        assertTrue(EaServer.rooted(player));
    }

    @Test void deniedEnumaLetsGo() {
        deny = true;
        enuma();
        refused(SpellMove.ENUMA_ELISH);
        assertFalse(EaServer.locked(player));
        assertFalse(EaServer.invulnerable(player));
        var frames = sent(EaFramePayload.class);
        assertEquals(0, frames.get(frames.size() - 1).cancel());
    }
}
