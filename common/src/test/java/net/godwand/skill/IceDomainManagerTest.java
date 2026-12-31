package net.godwand.skill;

import io.netty.buffer.Unpooled;
import net.godwand.config.GodWandConfig;
import net.godwand.network.IceDomainPayload;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IceDomainManagerTest {

    @Test
    void casterAndCreativeNeverFreeze() {
        var cfg = GodWandConfig.SERVER;
        boolean oldPvp = cfg.pvp;
        String oldMode = cfg.spellTargets;
        try {
            cfg.pvp = true;
            cfg.spellTargets = "all";
            var caster = mock(ServerPlayer.class);
            when(caster.getUUID()).thenReturn(UUID.randomUUID());
            when(caster.isAlive()).thenReturn(true);

            var creative = mock(ServerPlayer.class);
            when(creative.getUUID()).thenReturn(UUID.randomUUID());
            when(creative.isAlive()).thenReturn(true);
            when(creative.isCreative()).thenReturn(true);

            var spectator = mock(ServerPlayer.class);
            when(spectator.getUUID()).thenReturn(UUID.randomUUID());
            when(spectator.isAlive()).thenReturn(true);
            when(spectator.isSpectator()).thenReturn(true);

            var survival = mock(ServerPlayer.class);
            when(survival.getUUID()).thenReturn(UUID.randomUUID());
            when(survival.isAlive()).thenReturn(true);

            assertFalse(IceDomainManager.eligible(caster, caster));
            assertFalse(IceDomainManager.eligible(creative, caster));
            assertFalse(IceDomainManager.eligible(spectator, caster));
            assertTrue(IceDomainManager.eligible(survival, caster));

            cfg.pvp = false;
            assertFalse(IceDomainManager.eligible(survival, caster));
        } finally {
            cfg.pvp = oldPvp;
            cfg.spellTargets = oldMode;
        }
    }

    @Test
    void petsSparedWhenNoPets() {
        var cfg = GodWandConfig.SERVER;
        String oldMode = cfg.spellTargets;
        try {
            var caster = mock(ServerPlayer.class);
            when(caster.getUUID()).thenReturn(UUID.randomUUID());
            when(caster.isAlive()).thenReturn(true);

            var pet = mock(Wolf.class);
            when(pet.getUUID()).thenReturn(UUID.randomUUID());
            when(pet.isAlive()).thenReturn(true);
            when(pet.getOwnerUUID()).thenReturn(UUID.randomUUID());

            var leashed = mock(Cow.class);
            when(leashed.getUUID()).thenReturn(UUID.randomUUID());
            when(leashed.isAlive()).thenReturn(true);
            when(leashed.isLeashed()).thenReturn(true);

            var zombie = mock(Zombie.class);
            when(zombie.getUUID()).thenReturn(UUID.randomUUID());
            when(zombie.isAlive()).thenReturn(true);

            cfg.spellTargets = "no_pets";
            assertFalse(IceDomainManager.eligible(pet, caster));
            assertFalse(IceDomainManager.eligible(leashed, caster));
            assertTrue(IceDomainManager.eligible(zombie, caster));
        } finally {
            cfg.spellTargets = oldMode;
        }
    }

    @Test
    void registryKeepsLongerFreezeWhenFrozenTwice() {
        var book = new IceDomainManager.FreezeBook();
        UUID victim = UUID.randomUUID();
        UUID casterA = UUID.randomUUID();
        UUID casterB = UUID.randomUUID();

        book.freeze(victim, casterA, false, false, 300);
        assertEquals(300, book.ticksLeft(victim));

        // Shorter re-freeze keeps 300 and preserves original prevNoAi=false
        book.freeze(victim, casterB, false, true, 120);
        assertEquals(300, book.ticksLeft(victim));
        assertFalse(book.prevNoAi(victim));

        // Longer re-freeze extends duration to 400
        book.freeze(victim, casterB, false, true, 400);
        assertEquals(400, book.ticksLeft(victim));
        assertFalse(book.prevNoAi(victim));

        // Ending caster A alone does not compress while caster B still holds the victim
        book.onDomainEnd(casterA, 60);
        assertEquals(400, book.ticksLeft(victim));

        // Ending caster B compresses to thawTicks
        book.onDomainEnd(casterB, 60);
        assertEquals(60, book.ticksLeft(victim));
    }

    @Test
    void firstHitWhileFrozenThaws() {
        var player = mock(ServerPlayer.class);
        var level = mock(net.minecraft.server.level.ServerLevel.class);
        var caster = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID(), casterId = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        when(player.isAlive()).thenReturn(true);
        when(player.serverLevel()).thenReturn(level);
        when(player.level()).thenReturn(level);
        when(player.position()).thenReturn(net.minecraft.world.phys.Vec3.ZERO);
        when(player.getMaxHealth()).thenReturn(20f);
        when(player.getHealth()).thenReturn(20f);
        when(caster.getUUID()).thenReturn(casterId);
        when(level.getGameTime()).thenReturn(0L);
        boolean oldPvp = GodWandConfig.SERVER.pvp;
        GodWandConfig.SERVER.pvp = true;
        try {
            assertTrue(IceDomainManager.freezeAsEntity(level, player, caster, 300, 0));
            IceDomainManager.onAttackKey(player);
            verify(player).setHealth(floatThat(hp -> hp < 20f));
        } finally {
            GodWandConfig.SERVER.pvp = oldPvp;
            IceDomainManager.clearAllTasks();
        }
    }

    @Test
    void killingAnotherCasterMidTickDoesNotBreakTheLoop() {
        var live = new java.util.LinkedHashMap<UUID, String>();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        live.put(a, "a");
        live.put(b, "b");
        live.put(c, "c");
        var visited = new java.util.ArrayList<String>();
        IceDomainManager.eachLive(live, (id, task) -> {
            visited.add(task);
            live.remove(b);
        });
        assertEquals(java.util.List.of("a", "c"), visited);
    }

    @Test
    void mobWhoseFreezeWasForgottenWakesUp() {
        var mob = mock(Zombie.class);
        when(mob.getUUID()).thenReturn(UUID.randomUUID());
        when(mob.removeTag(IceDomainManager.FROZEN_TAG)).thenReturn(true);
        IceDomainManager.recoverAi(mob);
        verify(mob).setNoAi(false);

        var statue = mock(Zombie.class);
        when(statue.getUUID()).thenReturn(UUID.randomUUID());
        IceDomainManager.recoverAi(statue);
        verify(statue, never()).setNoAi(anyBoolean());
    }

    @Test
    void cageVictimGetsOnlyItsOwnGravityBack() {
        var cow = mock(Cow.class);
        BlockDominionManager.holdUp(cow);
        verify(cow).addTag(BlockDominionManager.CAGED_TAG);
        verify(cow).setNoGravity(true);
        when(cow.isNoGravity()).thenReturn(true);
        when(cow.removeTag(BlockDominionManager.CAGED_TAG)).thenReturn(true);
        BlockDominionManager.recoverGravity(cow);
        verify(cow).setNoGravity(false);

        var floater = mock(Cow.class);
        when(floater.isNoGravity()).thenReturn(true);
        BlockDominionManager.holdUp(floater);
        BlockDominionManager.letDown(floater);
        verify(floater, never()).setNoGravity(anyBoolean());
    }

    @Test
    void domainEndCompressesRemainingFreeze() {
        var book = new IceDomainManager.FreezeBook();
        UUID victim = UUID.randomUUID();
        UUID caster = UUID.randomUUID();

        book.freeze(victim, caster, true, false, 250);
        book.onDomainEnd(caster, 60);
        assertEquals(60, book.ticksLeft(victim));
    }

    @Test
    void releasedVictimIsRemovedAndGetsWeakness() {
        var book = new IceDomainManager.FreezeBook();
        UUID victim = UUID.randomUUID();
        UUID caster = UUID.randomUUID();

        book.freeze(victim, caster, false, false, 2);
        assertTrue(book.contains(victim));

        var released1 = book.tickDown(victim);
        assertNull(released1);
        assertTrue(book.contains(victim));
        assertEquals(1, book.ticksLeft(victim));

        var released2 = book.tickDown(victim);
        assertNotNull(released2);
        assertFalse(book.contains(victim));
        assertTrue(released2.applyWeakness());
        assertFalse(released2.prevNoAi());
    }

    @Test
    void payloadRoundTripAndValidation() {
        var p = new IceDomainPayload(IceDomainPayload.FREEZE, 7, 1234L, 10.5, 64.0, -22.25, new int[]{11, 22, 33});
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            IceDomainPayload.CODEC.encode(buf, p);
            var q = IceDomainPayload.CODEC.decode(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(p.phase(), q.phase());
            assertEquals(p.casterId(), q.casterId());
            assertEquals(p.startedAt(), q.startedAt());
            assertEquals(p.x(), q.x());
            assertEquals(p.y(), q.y());
            assertEquals(p.z(), q.z());
            assertArrayEquals(p.entityIds(), q.entityIds());
        } finally {
            buf.release();
        }

        assertThrows(IllegalArgumentException.class, () -> new IceDomainPayload(-1, 1, 0, 0, 0, 0, new int[0]));
        assertDoesNotThrow(() -> new IceDomainPayload(IceDomainPayload.DIVE, 1, 0, 4, 64, 30, new int[]{-20, 120, -26}));
        assertThrows(IllegalArgumentException.class, () -> new IceDomainPayload(IceDomainPayload.SLASH + 1, 1, 0, 0, 0, 0, new int[0]));
        assertThrows(IllegalArgumentException.class, () -> new IceDomainPayload(IceDomainPayload.START, 1, 0, Double.NaN, 0, 0, new int[0]));
        assertThrows(IllegalArgumentException.class, () -> new IceDomainPayload(IceDomainPayload.FREEZE, 1, 0, 0, 0, 0, new int[IceDomainPayload.MAX_IDS + 1]));
    }
}
