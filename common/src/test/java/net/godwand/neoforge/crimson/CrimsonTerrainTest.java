package net.godwand.neoforge.crimson;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import static net.godwand.neoforge.crimson.CrimsonRules.*;
import static org.junit.jupiter.api.Assertions.*;

class CrimsonTerrainTest {
    @BeforeAll static void bootstrap(){
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }
    @Test void sweepHonoursDepthAndFooting(){
        var old=DEPTH;
        try{
            for(int depth:new int[]{0,1,4,7,24}){
                DEPTH=()->depth;
                var b=new CrimsonTerrain.Barrage(Vec3.ZERO,6,42);
                var cells=new java.util.HashSet<BlockPos>();
                for(int id:b.deck)b.strike(id,p->assertTrue(cells.add(p)));
                assertTrue(cells.contains(new BlockPos(3,-depth,0)));
                assertFalse(cells.contains(new BlockPos(3,-depth-1,0)));
                assertTrue(cells.contains(new BlockPos(3,15,0)));
            }
        }finally{DEPTH=old;}
        assertTrue(CrimsonTerrain.footing(new BlockPos(1,-1,1),BlockPos.ZERO));
        assertFalse(CrimsonTerrain.footing(new BlockPos(2,-1,1),BlockPos.ZERO));
    }
    @Test void decorationsAndStorage(){
        for(var b:new net.minecraft.world.level.block.Block[]{Blocks.CHEST,Blocks.HOPPER,Blocks.DRAGON_EGG,Blocks.BEDROCK,Blocks.WATER})
            assertFalse(CrimsonTerrain.material(b.defaultBlockState(),Terrain.CATASTROPHIC));
        assertTrue(CrimsonTerrain.material(Blocks.RED_BED.defaultBlockState(),Terrain.LIGHT));
        assertTrue(CrimsonTerrain.material(Blocks.TINTED_GLASS.defaultBlockState(),Terrain.NORMAL));
        assertTrue(CrimsonTerrain.material(Blocks.OAK_SIGN.defaultBlockState()
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true),Terrain.NORMAL));
    }
    @Test void unbreakableCutSparesPortalsAndBlockEntities(){
        assertTrue(CrimsonTerrain.severable(Blocks.BEDROCK.defaultBlockState()));
        assertTrue(CrimsonTerrain.severable(Blocks.END_PORTAL_FRAME.defaultBlockState()));
        for(var b:new net.minecraft.world.level.block.Block[]{Blocks.NETHER_PORTAL,Blocks.END_PORTAL,Blocks.CHEST,Blocks.COMMAND_BLOCK})
            assertFalse(CrimsonTerrain.severable(b.defaultBlockState()),b.toString());
    }
    @Test void cleaveLeavesRidges(){
        for(var mode:Terrain.values()){
            var depths=new java.util.HashSet<Integer>();
            for(int x=-8;x<=8;x++)for(int y=-8;y<=8;y++)depths.add(CrimsonTerrain.cutDepth(x,y,17,mode));
            assertTrue(depths.contains(0));
            if(mode.ordinal()>=Terrain.NORMAL.ordinal())assertTrue(depths.size()>2);
        }
    }
    @Test void crystalMustIntersectSlash(){
        var d=new Vec3(0,0,1);var u=new Vec3(1,0,0);var n=u.cross(d);
        assertTrue(CrimsonServer.onPlane(d.scale(6),d,u,n,8,2,1,false));
        assertFalse(CrimsonServer.onPlane(d.scale(6).add(0,3,0),d,u,n,8,2,1,true));
    }
}
