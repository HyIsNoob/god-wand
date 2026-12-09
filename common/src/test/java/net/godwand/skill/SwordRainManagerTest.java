package net.godwand.skill;

import io.netty.buffer.Unpooled;
import net.godwand.config.GodWandConfig;
import net.godwand.network.SwordRainPayload;
import net.godwand.skill.SwordRainSequence.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static net.godwand.skill.SwordRainSequence.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SwordRainManagerTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() { net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap(); }
    @Test void unloadedSurfaceDoesNotAskMinecraftToLoadTheChunk() {
        var world = mock(ServerLevel.class);
        var chunks = mock(ServerChunkCache.class);
        when(world.getChunkSource()).thenReturn(chunks);

        assertEquals(73.5, SwordRainSequence.localSurfaceY(world, 32, -16, 73.5));

        verify(chunks).hasChunk(2, -1);
        verify(world, never()).getHeight(any(), anyInt(), anyInt());
        verify(world, never()).getBlockState(any());
    }

    @Test void expiredDigBudgetLeavesQueuedBlocksForTheNextTick() throws Exception {
        var world = mock(ServerLevel.class);
        var sphere = SwordRainManager.class.getDeclaredMethod("sphere", ServerLevel.class, Vec3.class, int.class);
        sphere.setAccessible(true);
        sphere.invoke(null, world, Vec3.ZERO, 2);
        try {
            SwordRainManager.dig(world, Long.MIN_VALUE);
            verify(world, never()).getBlockState(any());
            verify(world, never()).setBlock(any(), any(), anyInt());

            when(world.isInWorldBounds(any())).thenReturn(true);
            when(world.hasChunkAt(any())).thenReturn(true);
            when(world.getBlockState(any())).thenReturn(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());

            for (int tick = 0; tick < 10; tick++) SwordRainManager.dig(world, Long.MAX_VALUE);
            verify(world).getBlockState(BlockPos.ZERO);
            verify(world).setBlock(eq(BlockPos.ZERO), any(), anyInt());
        } finally {
            SwordRainManager.clearAllTasks();
        }
    }

    @Test void nextPhaseTimeline() {
        assertEquals(Phase.BUILD, SwordRainManager.next(Phase.BUILD, BUILD_TICKS - 1, false, 139));
        assertEquals(Phase.WAIT, SwordRainManager.next(Phase.BUILD, BUILD_TICKS, false, 139));
        assertEquals(Phase.WAIT, SwordRainManager.next(Phase.WAIT, BUILD_TICKS + 138, false, 139));
        assertEquals(Phase.ATTACK, SwordRainManager.next(Phase.WAIT, BUILD_TICKS + 139, false, 139), "the wait runs out");
        assertEquals(Phase.ATTACK, SwordRainManager.next(Phase.WAIT, BUILD_TICKS + 1, true, 139), "commanded");
        assertEquals(Phase.ATTACK, SwordRainManager.next(Phase.ATTACK, FINISH_TO - 1, true, 139));
        assertEquals(Phase.END, SwordRainManager.next(Phase.ATTACK, FINISH_TO, true, 139));
        assertEquals(Phase.END, SwordRainManager.next(Phase.END, FINISH_TO + END_TICKS - 1, true, 139));
        assertNull(SwordRainManager.next(Phase.END, FINISH_TO + END_TICKS, true, 139));
    }

    @Test void finisherPointFallbacks() {
        Vec3 anchor = new Vec3(0, 64, 0), aimed = new Vec3(10, 64, 10), featured = new Vec3(-20, 64, 5), centre = new Vec3(0, 64, 24);
        assertEquals(aimed, SwordRainManager.finisherPoint(anchor, 160, aimed, featured, centre));
        assertEquals(featured, SwordRainManager.finisherPoint(anchor, 160, null, featured, centre));
        assertEquals(featured, SwordRainManager.finisherPoint(anchor, 160, new Vec3(Double.NaN, 64, 0), featured, centre));
        assertEquals(featured, SwordRainManager.finisherPoint(anchor, 160, new Vec3(500, 64, 0), featured, centre), "out of the field");
        assertEquals(centre, SwordRainManager.finisherPoint(anchor, 160, null, null, centre));
    }

    private static SwordRainPayload payload(int phase, int[] ids, double[] hits) {
        return new SwordRainPayload(3, 100, 120, phase, 1, 64, 2, 45f, 9L, 4000, 160, 5, 64, 30, 7, ids, hits);
    }

    @Test void payloadRejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> payload(5, new int[0], new double[0]));
        assertThrows(IllegalArgumentException.class, () -> new SwordRainPayload(3, 100, 120, 0, Double.NaN, 64, 2, 0f, 9L, 4000, 160, 0, 0, 0, -1, new int[0], new double[0]));
        assertThrows(IllegalArgumentException.class, () -> payload(2, new int[SwordRainPayload.MAX_HITS + 1], new double[3 * (SwordRainPayload.MAX_HITS + 1)]));
        assertThrows(IllegalArgumentException.class, () -> payload(2, new int[2], new double[5]));
        assertThrows(IllegalArgumentException.class, () -> new SwordRainPayload(3, 100, 120, 0, 1, 64, 2, 0f, 9L, 20000, 160, 0, 0, 0, -1, new int[0], new double[0]));
    }

    @Test void payloadRoundTrip() {
        var p = payload(2, new int[]{4, -1}, new double[]{1, 2, 3, 4.5, 5, 6});
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            SwordRainPayload.CODEC.encode(buf, p);
            var q = SwordRainPayload.CODEC.decode(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(p.casterId(), q.casterId()); assertEquals(p.phase(), q.phase()); assertEquals(p.seed(), q.seed());
            assertArrayEquals(p.hitIds(), q.hitIds()); assertArrayEquals(p.hits(), q.hits());
            assertEquals(p.fz(), q.fz()); assertEquals(p.featured(), q.featured()); assertEquals(p.skySwords(), q.skySwords());
        } finally { buf.release(); }
    }

    @Test void movementUnlocksAtEndAndWhenCasterReleasedEarly() {
        assertTrue(SwordRainManager.shouldLockMovement(Phase.BUILD, false));
        assertTrue(SwordRainManager.shouldLockMovement(Phase.WAIT, false));
        assertTrue(SwordRainManager.shouldLockMovement(Phase.ATTACK, false));
        assertFalse(SwordRainManager.shouldLockMovement(Phase.END, false), "Phase.END must unlock movement as soon as camera returns");
        assertFalse(SwordRainManager.shouldLockMovement(Phase.ATTACK, true), "Skipping cutscene early must unlock movement immediately");
    }

    @Test void entityParityCarveHelpersRespectTerrainDamageToggles() {
        var cfg = GodWandConfig.SERVER;
        boolean prevTerrain = cfg.terrainDamage, prevSword = cfg.swordTerrainDamage;
        var world = mock(ServerLevel.class);
        var chunks = mock(ServerChunkCache.class);
        when(world.getChunkSource()).thenReturn(chunks);
        try {
            cfg.terrainDamage = false;
            cfg.swordTerrainDamage = true;
            SwordRainManager.carveImpact(world, Vec3.ZERO, new Vec3(0, 64, 40), 123L);
            SwordRainManager.carveFlank(world, new Vec3(20, 64, 40), 124L);
            SwordRainManager.carveRainCraters(world, new Vec3(0, 64, 40), 123L, 100);
            SwordRainManager.dig(world, Long.MAX_VALUE);
            verify(world, never()).setBlock(any(), any(), anyInt());

            cfg.terrainDamage = true;
            cfg.swordTerrainDamage = false;
            SwordRainManager.carveImpact(world, Vec3.ZERO, new Vec3(0, 64, 40), 123L);
            SwordRainManager.carveFlank(world, new Vec3(20, 64, 40), 124L);
            SwordRainManager.carveRainCraters(world, new Vec3(0, 64, 40), 123L, 100);
            SwordRainManager.dig(world, Long.MAX_VALUE);
            verify(world, never()).setBlock(any(), any(), anyInt());

            cfg.swordTerrainDamage = true;
            when(world.isInWorldBounds(any())).thenReturn(true);
            when(world.hasChunkAt(any())).thenReturn(true);
            when(world.getBlockState(any())).thenReturn(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());

            SwordRainManager.carveImpact(world, Vec3.ZERO, new Vec3(0, 64, 40), 123L);
            SwordRainManager.dig(world, Long.MAX_VALUE);
            verify(world, atLeastOnce()).setBlock(any(), any(), anyInt());

            SwordRainManager.clearAllTasks();
            clearInvocations(world);
            SwordRainManager.carveFlank(world, new Vec3(20, 64, 40), 124L);
            SwordRainManager.dig(world, Long.MAX_VALUE);
            verify(world, atLeastOnce()).setBlock(any(), any(), anyInt());
        } finally {
            cfg.terrainDamage = prevTerrain;
            cfg.swordTerrainDamage = prevSword;
            SwordRainManager.clearAllTasks();
        }
    }

    @Test void digPreservesWaterAndSchedulesFluidReflowAroundCraters() throws Exception {
        var world = mock(ServerLevel.class);
        when(world.isInWorldBounds(any())).thenReturn(true);
        when(world.hasChunkAt(any())).thenReturn(true);

        var water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        var waterlogged = net.minecraft.world.level.block.Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();

        var field = SwordRainManager.class.getDeclaredField("DIG");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var digMap = (java.util.Map<ServerLevel, it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet>) field.get(null);
        var set = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
        var waterPos = new BlockPos(0, 64, 0);
        var loggedPos = new BlockPos(1, 64, 0);
        var stonePos = new BlockPos(2, 64, 0);
        set.add(waterPos.asLong());
        set.add(loggedPos.asLong());
        set.add(stonePos.asLong());
        digMap.put(world, set);

        try {
            when(world.getBlockState(waterPos)).thenReturn(water);
            when(world.getBlockState(loggedPos)).thenReturn(waterlogged);
            when(world.getBlockState(stonePos)).thenReturn(stone);
            var aboveStone = stonePos.above();
            var waterFluid = net.minecraft.world.level.material.Fluids.WATER.defaultFluidState();
            when(world.getFluidState(aboveStone)).thenReturn(waterFluid);

            SwordRainManager.dig(world, Long.MAX_VALUE);

            verify(world, never()).setBlock(eq(waterPos), any(), anyInt());
            verify(world).setBlock(eq(loggedPos), eq(water), anyInt());
            verify(world).setBlock(eq(stonePos), eq(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()), anyInt());
            verify(world).scheduleTick(eq(aboveStone), eq(waterFluid.getType()), eq(1));
        } finally {
            SwordRainManager.clearAllTasks();
        }
    }

    @Test void pvpPlayersTakeRainAndCappedFinisherInsteadOfScriptedInstantKill() {
        var pvpTarget = mock(net.minecraft.world.entity.player.Player.class);
        var weakMob = mock(net.minecraft.world.entity.monster.Zombie.class);
        doReturn(net.minecraft.world.entity.EntityType.ZOMBIE).when(weakMob).getType();
        when(weakMob.getMaxHealth()).thenReturn(20f);
        var boss = mock(net.minecraft.world.entity.monster.WitherSkeleton.class);
        doReturn(net.minecraft.world.entity.EntityType.WITHER_SKELETON).when(boss).getType();
        when(boss.getMaxHealth()).thenReturn(300f);

        assertFalse(SwordRainManager.spareFeaturedFromRain(pvpTarget),
                "PvP targets must not be spared from Sword Rain volleys");
        assertTrue(SwordRainManager.spareFeaturedFromRain(weakMob));
        assertFalse(SwordRainManager.executeAtCensorBeat(pvpTarget),
                "PvP players must never suffer scripted 9,999 censor instant-kill");
        assertTrue(SwordRainManager.executeAtCensorBeat(weakMob));
        assertFalse(SwordRainManager.executeAtCensorBeat(boss));

        assertEquals(SwordRainManager.PVP_SWORD_DAMAGE_CAP, SwordRainManager.swordDamageFor(pvpTarget, 80f));
        assertEquals(80f, SwordRainManager.swordDamageFor(weakMob, 80f));
        assertEquals(SwordRainManager.PVP_FINISHER_DAMAGE_CAP, SwordRainManager.finisherDamageFor(pvpTarget, 9999f, false));
        assertEquals(SwordRainManager.PVP_FLANK_DAMAGE_CAP, SwordRainManager.finisherDamageFor(pvpTarget, 4999f, true));
        assertEquals(9999f, SwordRainManager.finisherDamageFor(weakMob, 9999f, false));
    }

    @Test void silentGateEntityCraterRespectsTerrainDamageAndFullRadius() {
        var cfg = GodWandConfig.SERVER;
        boolean prevTerrain = cfg.terrainDamage, prevGate = cfg.gateTerrainDamage;
        int prevRadius = cfg.gateCraterRadius;
        var world = mock(ServerLevel.class);
        try {
            cfg.gateCraterRadius = 5;
            cfg.terrainDamage = false;
            cfg.gateTerrainDamage = true;
            SilentGateManager.queueEntityCrater(world, Vec3.ZERO);
            assertEquals(0, SilentGateManager.pendingCraters(world));

            cfg.terrainDamage = true;
            cfg.gateTerrainDamage = false;
            SilentGateManager.queueEntityCrater(world, Vec3.ZERO);
            assertEquals(0, SilentGateManager.pendingCraters(world));

            cfg.gateTerrainDamage = true;
            SilentGateManager.queueEntityCrater(world, Vec3.ZERO);
            assertTrue(SilentGateManager.pendingCraters(world) > 123,
                    "Expected full radius-5 crater queue (> old r=3 cap), got " + SilentGateManager.pendingCraters(world));
        } finally {
            cfg.gateTerrainDamage = false;
            SilentGateManager.drain(world);
            cfg.terrainDamage = prevTerrain;
            cfg.gateTerrainDamage = prevGate;
            cfg.gateCraterRadius = prevRadius;
        }
    }
}
