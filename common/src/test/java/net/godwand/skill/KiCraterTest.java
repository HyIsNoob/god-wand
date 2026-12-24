package net.godwand.skill;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.BitSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KiCraterTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void skipsAbsentSectionsAndProtectsContentsAndWater() {
        ServerLevel level = mock(ServerLevel.class);
        ServerChunkCache source = mock(ServerChunkCache.class);
        LevelChunk chunk = mock(LevelChunk.class);
        when(level.getChunkSource()).thenReturn(source);
        BlockPos center = new BlockPos(8,72,8);
        var absent = new KiCrater(center,1);
        assertTrue(absent.advance(level,Long.MAX_VALUE));
        verifyNoInteractions(source);

        when(level.hasChunkAt(any(BlockPos.class))).thenReturn(true);
        when(source.getChunkNow(0,0)).thenReturn(chunk);
        var submerged = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true);
        when(chunk.getBlockState(any(BlockPos.class))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            if (pos.equals(center)) return Blocks.CHEST.defaultBlockState();
            if (pos.equals(center.above())) return Blocks.DRAGON_EGG.defaultBlockState();
            if (pos.equals(center.west())) return submerged;
            if (pos.equals(center.south())) return Blocks.WATER.defaultBlockState();
            if (pos.equals(center.east())) return Blocks.STONE.defaultBlockState();
            if (pos.equals(center.north())) return Blocks.KELP_PLANT.defaultBlockState();
            return Blocks.BEDROCK.defaultBlockState();
        });
        var crater = new KiCrater(center,1);
        assertFalse(crater.advance(level,0));
        verifyNoInteractions(chunk);
        assertTrue(crater.advance(level,Long.MAX_VALUE));
        verify(level).setBlock(eq(center.west()),eq(Blocks.WATER.defaultBlockState()),anyInt());
        verify(level).setBlock(eq(center.east()),eq(Blocks.AIR.defaultBlockState()),anyInt());
        verify(level).setBlock(eq(center.south()),eq(Blocks.AIR.defaultBlockState()),anyInt());
        verify(level).setBlock(eq(center.north()),eq(Blocks.AIR.defaultBlockState()),anyInt());
        verify(level,times(4)).setBlock(any(),any(),anyInt());
    }

    @Test void streamsExactlyOneSphereAcrossNegativeSections() {
        for (int radius : new int[]{7, 8, 16, 34, 58}) {
            BlockPos center = new BlockPos(-65, 80, -59);
            var crater = new KiCrater(center,radius);
            int side = radius*2+1;
            var seen = new BitSet(side*side*side);
            while (crater.next()) {
                BlockPos pos = crater.cell();
                if (pos==null) continue;
                int i = ((pos.getX()-center.getX()+radius)*side+pos.getY()-center.getY()+radius)*side
                        +pos.getZ()-center.getZ()+radius;
                assertFalse(seen.get(i));
                seen.set(i);
            }
            int expected = 0;
            for (int x=-radius;x<=radius;x++) for (int y=-radius;y<=radius;y++) for (int z=-radius;z<=radius;z++)
                if (x*x+y*y+z*z<=radius*radius) expected++;
            assertEquals(expected,seen.cardinality());
            assertFalse(crater.next());
        }
    }

    @Test void anticipatesIncomingArrowsButIgnoresMissesAndDepartingShots() {
        var box = new AABB(-.56,-.26,-.56,.56,2.06,.56);
        var start = new Vec3(0,1.35,4);
        var velocity = new Vec3(0,.03,-1.15);
        assertTrue(KiServer.intercept(box,start,velocity,.05)<3.2);
        assertTrue(Double.isInfinite(KiServer.intercept(box,start,velocity.reverse(),.05)));
        assertTrue(Double.isInfinite(KiServer.intercept(box,start.add(1,0,0),velocity,.05)));
        assertTrue(Double.isInfinite(KiServer.intercept(box,start,Vec3.ZERO,.05)));
        // A shaft stuck just behind the player can still intersect the inflated box.
        assertTrue(Double.isInfinite(KiServer.intercept(box,new Vec3(.12,1,-.43),velocity,.05)));
    }
}
