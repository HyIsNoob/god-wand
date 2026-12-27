package net.godwand.enuma;

import net.godwand.config.GodWandConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EaTerrainTest {
    private static final Vec3 ORIGIN = new Vec3(.5,70.5,.5);
    private ServerLevel level;
    private ServerPlayer owner;
    private ServerChunkCache chunks;
    private LevelChunk chunk;
    private EaTerrain.Brush brush;
    private GodWandConfig.Server old;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @BeforeEach void setup() {
        old = GodWandConfig.SERVER;
        GodWandConfig.SERVER = new GodWandConfig.Server();
        level = mock(ServerLevel.class);
        chunks = mock(ServerChunkCache.class);
        chunk = mock(LevelChunk.class);
        owner = mock(ServerPlayer.class);
        when(level.getChunkSource()).thenReturn(chunks);
        when(chunks.getChunkNow(0,0)).thenReturn(chunk);
        when(level.getWorldBorder()).thenReturn(new WorldBorder());
        when(level.mayInteract(eq(owner),any())).thenReturn(true);
        when(owner.mayBuild()).thenReturn(true);
        when(owner.isAlive()).thenReturn(true);
        when(owner.level()).thenReturn(level);
        when(owner.position()).thenReturn(ORIGIN);
        when(chunk.getBlockState(any())).thenReturn(Blocks.STONE.defaultBlockState());
        when(level.setBlock(any(),eq(Blocks.AIR.defaultBlockState()),anyInt())).thenReturn(true);
        brush = new EaTerrain.Brush(level, owner, owner, ORIGIN, (w,p,pos,s) -> true);
    }

    @AfterEach void restore() { GodWandConfig.SERVER = old; }

    @Test void keepsChestsAndTechnicalBlocksAwayFromLanding() {
        assertFalse(brush.carve(0,63,0));
        assertTrue(brush.carve(5,60,7));
        for (var block : new net.minecraft.world.level.block.Block[]{Blocks.BEDROCK,Blocks.BARRIER,
                Blocks.DRAGON_EGG,Blocks.NETHER_PORTAL,Blocks.END_PORTAL_FRAME,Blocks.STRUCTURE_VOID,
                Blocks.MOVING_PISTON,Blocks.PISTON_HEAD,Blocks.CHEST,
                Blocks.TRAPPED_CHEST,Blocks.ENDER_CHEST,Blocks.SHULKER_BOX,Blocks.TNT,Blocks.AIR}) {
            when(chunk.getBlockState(any())).thenReturn(block.defaultBlockState());
            assertFalse(brush.carve(5,60,7),block.toString());
        }
        verify(level,times(1)).setBlock(any(),any(),anyInt());
    }

    @Test void sweepsWaterloggedBlocksAndVanillaContainers() {
        for (var state : new net.minecraft.world.level.block.state.BlockState[]{
                Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true),
                Blocks.SCULK_VEIN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true),
                Blocks.KELP.defaultBlockState(),Blocks.BARREL.defaultBlockState(),Blocks.HOPPER.defaultBlockState(),
                Blocks.VAULT.defaultBlockState(),Blocks.TRIAL_SPAWNER.defaultBlockState(),Blocks.SPAWNER.defaultBlockState(),
                Blocks.SCULK_SENSOR.defaultBlockState(),Blocks.SCULK_SHRIEKER.defaultBlockState(),
                Blocks.SCULK_CATALYST.defaultBlockState(),Blocks.FURNACE.defaultBlockState()}) {
            when(chunk.getBlockState(any())).thenReturn(state);
            assertTrue(brush.carve(5,60,7),state.toString());
        }
        when(chunk.getBlockState(any())).thenReturn(Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true));
        assertFalse(brush.carve(5,60,7));
    }

    @Test void vetoUnloadAndChangesInsideBreakCallbackCannotLeakWrites() {
        assertFalse(brush.carve(20,60,20));
        assertFalse(new EaTerrain.Brush(level, owner, owner, ORIGIN, (w,p,pos,s) -> false).carve(5,60,7));
        assertFalse(new EaTerrain.Brush(level, owner, owner, ORIGIN, (w,p,pos,s) -> {
            when(chunk.getBlockState(pos)).thenReturn(Blocks.CHEST.defaultBlockState());
            return true;
        }).carve(5,60,7));
        assertFalse(new EaTerrain.Brush(level, owner, owner, ORIGIN, (w,p,pos,s) -> {
            when(chunks.getChunkNow(0,0)).thenReturn(null);
            return true;
        }).carve(5,60,8));
        verify(level,never()).setBlock(any(),any(),anyInt());
    }

    @Test void disablingDuringClaimCallbackCannotResumeLater() {
        var config = GodWandConfig.SERVER;
        var transaction = new EaTerrain.Brush(level, owner, owner, ORIGIN, (w,p,pos,s) -> {
            if (pos.getZ() == 7) config.enumaTerrain = false;
            return true;
        });
        assertFalse(transaction.carve(5,60,7));
        config.enumaTerrain = true;
        assertFalse(transaction.carve(5,60,8));
        verify(level,never()).setBlock(any(),any(),anyInt());
    }

    @Test void permissionSwitchesAndZeroBudgetPreventEdits() {
        var config = GodWandConfig.SERVER;
        config.terrainDamage = false;
        assertFalse(brush.carve(5,60,7));
        config.terrainDamage = true;
        config.enumaTerrain = false;
        assertFalse(brush.carve(5,60,7));
        config.enumaTerrain = true;
        config.enumaTerrainBudget = 0;
        assertFalse(brush.carve(5,60,7));
        config.enumaTerrainBudget = 400;
        when(level.mayInteract(eq(owner),any())).thenReturn(false);
        assertFalse(brush.carve(5,60,7));
        verify(level,never()).setBlock(any(),any(),anyInt());
    }

    @Test void sweepSourcesAndFlowsButHonorClaimsAndTerrainSwitch() {
        for (var fluid : new net.minecraft.world.level.block.Block[]{Blocks.WATER,Blocks.LAVA}) {
            for (int depth : new int[]{0, 3, 8}) {
                var state = fluid.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,depth);
                when(chunk.getBlockState(any())).thenReturn(state);
                assertTrue(brush.carve(5,60,7));
                assertFalse(new EaTerrain.Brush(level,owner,owner,ORIGIN,(w,p,pos,s)->false).carve(5,60,7));
                GodWandConfig.SERVER.enumaTerrain=false;
                assertFalse(new EaTerrain.Brush(level,owner,owner,ORIGIN,(w,p,pos,s)->true).carve(5,60,7));
                GodWandConfig.SERVER.enumaTerrain=true;
            }
        }
        verify(level,times(6)).setBlock(any(),eq(Blocks.AIR.defaultBlockState()),anyInt());
    }
}
