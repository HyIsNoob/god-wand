package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SupernovaTerrainTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @Test void preparationResumesAcrossTicksAndNeverReadsUnloadedColumns() throws Exception {
        var world = mock(ServerLevel.class);
        var chunks = mock(ServerChunkCache.class);
        when(world.getChunkSource()).thenReturn(chunks);
        when(chunks.hasChunk(anyInt(), anyInt())).thenAnswer(call -> (int)call.getArgument(0) >= 0);
        when(world.getMinBuildHeight()).thenReturn(-64);
        when(world.getMaxBuildHeight()).thenReturn(320);
        var columns = new java.util.HashSet<BlockPos>();
        when(world.getHeight(any(), anyInt(), anyInt())).thenAnswer(call -> {
            int x = call.getArgument(1), z = call.getArgument(2);
            assertTrue(x >= 0, "Preparation read an unloaded chunk");
            assertTrue(columns.add(new BlockPos(x, 0, z)), "A column was scanned twice");
            return 71;
        });
        when(world.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
        var task = new SupernovaManager.SupernovaTask(world, null, new BlockPos(0, 70, 0), Vec3.ZERO);
        var prepare = assertDoesNotThrow(() -> SupernovaManager.class.getDeclaredMethod("prepareTerrain", SupernovaManager.SupernovaTask.class));
        prepare.setAccessible(true);
        prepare.invoke(null, task);
        assertTrue(columns.size() > 0 && columns.size() <= 64);
        int firstTick = columns.size();
        for (int tick = 1; tick < 250; tick++) {
            int before = columns.size();
            prepare.invoke(null, task);
            assertTrue(columns.size() - before <= 64);
        }
        assertTrue(columns.size() > firstTick);
        assertTrue(columns.contains(new BlockPos(55, 0, 0)), "The outer edge must be reached before peeling ends");
    }

    @Test void craterNeverWritesOutsideConfiguredRadius() throws Exception {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            GodWandConfig.SERVER.supernovaTerrainRadius = 16;
            var world = mock(ServerLevel.class);
            var chunks = mock(ServerChunkCache.class);
            var chunk = mock(LevelChunk.class);
            when(world.getChunkSource()).thenReturn(chunks);
            when(chunks.hasChunk(anyInt(), anyInt())).thenReturn(true);
            when(chunks.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);
            when(world.getMinBuildHeight()).thenReturn(64);
            when(world.getMaxBuildHeight()).thenReturn(80);
            when(chunk.getHeight(any(), anyInt(), anyInt())).thenReturn(70);
            when(chunk.getBlockState(any(BlockPos.class))).thenReturn(Blocks.STONE.defaultBlockState());
            int[] writes = {0};
            when(world.setBlock(any(), any(), anyInt())).thenAnswer(call -> {
                BlockPos pos = call.getArgument(0);
                assertTrue(pos.getX() * pos.getX() + pos.getZ() * pos.getZ() <= 256,
                        "Crater wrote outside configured radius at " + pos);
                writes[0]++;
                return true;
            });
            var task = new SupernovaManager.SupernovaTask(world, null, new BlockPos(0, 70, 0), Vec3.ZERO);
            var carve = SupernovaManager.class.getDeclaredMethod("carveSphericalCraterShell", SupernovaManager.SupernovaTask.class, int.class, int.class);
            carve.setAccessible(true);
            carve.invoke(null, task, 59, 60);
            assertTrue(writes[0] > 0, "The outer shell must actually be carved");
            verify(world,never()).getChunk(anyInt(),anyInt());
            clearInvocations(world);
            when(chunks.getChunkNow(anyInt(),anyInt())).thenReturn(null);
            carve.invoke(null,task,59,60);
            verify(world,never()).setBlock(any(),any(),anyInt());
        } finally { GodWandConfig.SERVER = previous; }
    }
    @Test void blastInvalidatesRestorationJournalEvenWhenDisplacedPositionIsAir() throws Exception {
        var previous=GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER=new GodWandConfig.Server();GodWandConfig.SERVER.supernovaTerrainRadius=16;
            var world=mock(ServerLevel.class);var chunks=mock(ServerChunkCache.class);var chunk=mock(LevelChunk.class);
            when(world.getChunkSource()).thenReturn(chunks);when(chunks.getChunkNow(anyInt(),anyInt())).thenReturn(chunk);
            when(world.getMinBuildHeight()).thenReturn(64);when(world.getMaxBuildHeight()).thenReturn(80);
            when(chunk.getHeight(any(),anyInt(),anyInt())).thenReturn(70);
            when(chunk.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
            var journal=mock(net.godwand.spatial.DisplacementPersistentState.class);
            try(var displacements=mockStatic(net.godwand.spatial.SpatialDisplacementManager.class);
                var persistence=mockStatic(net.godwand.spatial.DisplacementPersistentState.class)) {
                var record=mock(net.godwand.spatial.DisplacedBlockRecord.class);
                displacements.when(()->net.godwand.spatial.SpatialDisplacementManager.getActiveRecord(any(),any())).thenReturn(record);
                persistence.when(()->net.godwand.spatial.DisplacementPersistentState.getServerState(world)).thenReturn(journal);
                var task=new SupernovaManager.SupernovaTask(world,null,new BlockPos(0,70,0),Vec3.ZERO);
                var carve=SupernovaManager.class.getDeclaredMethod("carveSphericalCraterShell",SupernovaManager.SupernovaTask.class,int.class,int.class);
                carve.setAccessible(true);carve.invoke(null,task,0,60);
                displacements.verify(()->net.godwand.spatial.SpatialDisplacementManager.removeActiveRecord(any(),any()),atLeastOnce());
                verify(journal).setDirty();verify(world,never()).setBlock(any(),any(),anyInt());
            }
        } finally {GodWandConfig.SERVER=previous;}
    }

    @Test void budgetedCraterCapsPerTickWorkAndProtectsDragonEgg() throws Exception {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            GodWandConfig.SERVER.supernovaTerrainRadius = 64;
            var world = mock(ServerLevel.class);
            var chunks = mock(ServerChunkCache.class);
            var chunk = mock(LevelChunk.class);
            when(world.getChunkSource()).thenReturn(chunks);
            when(chunks.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);
            when(world.getMinBuildHeight()).thenReturn(0);
            when(world.getMaxBuildHeight()).thenReturn(80);
            when(chunk.getHeight(any(), anyInt(), anyInt())).thenReturn(65);
            when(chunk.getBlockState(any(BlockPos.class))).thenAnswer(call -> {
                BlockPos p = call.getArgument(0);
                return (p.getX() == 0 && p.getY() == 65 && p.getZ() == 0)
                        ? Blocks.DRAGON_EGG.defaultBlockState()
                        : Blocks.STONE.defaultBlockState();
            });
            when(world.setBlock(any(), any(), anyInt())).thenAnswer(call -> {
                BlockPos p = call.getArgument(0);
                assertFalse(p.getX() == 0 && p.getY() == 65 && p.getZ() == 0, "Dragon Egg must never be carved by Supernova");
                return true;
            });
            var task = new SupernovaManager.SupernovaTask(world, null, new BlockPos(0, 65, 0), Vec3.ZERO);
            int carved = SupernovaManager.carveCraterBudgeted(task);
            assertTrue(carved > 0, "Budgeted carver must carve blocks");
            assertTrue(carved <= SupernovaManager.MAX_CARVE_BLOCKS_PER_TICK + 64, "Per-tick block cap must prevent single-tick stalls: carved=" + carved);
            assertFalse(task.blastColumns.finished(), "Huge radius crater should span multiple ticks instead of stalling one tick");
        } finally { GodWandConfig.SERVER = previous; }
    }

    @Test void creativePlayersAndTotemHoldersAreNotForceKilledByCoreOrBlast() {
        var creative = mock(net.minecraft.world.entity.player.Player.class);
        when(creative.isCreative()).thenReturn(true);
        var spectator = mock(net.minecraft.world.entity.player.Player.class);
        when(spectator.isSpectator()).thenReturn(true);
        var survival = mock(net.minecraft.world.entity.player.Player.class);
        when(survival.getMaxHealth()).thenReturn(20f);
        var zombie = mock(net.minecraft.world.entity.monster.Zombie.class);
        when(zombie.getMaxHealth()).thenReturn(20f);
        var boss = mock(net.minecraft.world.entity.monster.Zombie.class);
        when(boss.getMaxHealth()).thenReturn(300f);

        assertTrue(SupernovaManager.shouldSkipPlayer(creative));
        assertTrue(SupernovaManager.shouldSkipPlayer(spectator));
        assertFalse(SupernovaManager.shouldSkipPlayer(survival));
        assertFalse(SupernovaManager.canInstantKillCoreTarget(survival, 50f),
                "Players must take standard explosion damage so Totems & Block Dominion work");
        assertTrue(SupernovaManager.canInstantKillCoreTarget(zombie, 50f));
        assertFalse(SupernovaManager.canInstantKillCoreTarget(boss, 50f));
    }
}
