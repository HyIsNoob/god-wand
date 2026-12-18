package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TerrainOptionsTest {
    @Test void masterTerrainSwitchOverridesCrimson(){
        var cfg=new GodWandConfig.Server();
        cfg.terrainDamage=false;
        assertFalse(cfg.terrain(true));
    }
    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void liftingAndDestructionAreIndependentAndCapturedForEachCast() throws Exception {
        var previous=GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER=new GodWandConfig.Server();
            GodWandConfig.SERVER.earthDrillTerrainDamage=false;GodWandConfig.SERVER.earthDrillBlockLift=true;
            GodWandConfig.SERVER.supernovaTerrainDamage=false;GodWandConfig.SERVER.supernovaBlockLift=false;
            var drill=new RatioCollapseManager.RatioCollapseTask(null,null,BlockPos.ZERO,1,1,1,1,1,1);
            var nova=new SupernovaManager.SupernovaTask(null,null,BlockPos.ZERO,Vec3.ZERO);
            assertFalse(drill.terrainDamage);assertTrue(drill.blockLift);
            assertFalse(nova.terrainDamage);assertFalse(nova.blockLift);
            var crater=RatioCollapseManager.class.getDeclaredMethod("carveCrater",RatioCollapseManager.RatioCollapseTask.class);
            crater.setAccessible(true);crater.invoke(null,drill);
            var prepare=SupernovaManager.class.getDeclaredMethod("prepareTerrain",SupernovaManager.SupernovaTask.class);
            prepare.setAccessible(true);prepare.invoke(null,nova);
            var blast=SupernovaManager.class.getDeclaredMethod("carveSphericalCraterShell",SupernovaManager.SupernovaTask.class,int.class,int.class);
            blast.setAccessible(true);blast.invoke(null,nova,1,60);
            GodWandConfig.SERVER.earthDrillTerrainDamage=true;GodWandConfig.SERVER.supernovaBlockLift=true;
            assertFalse(drill.terrainDamage);assertFalse(nova.blockLift);
            GodWandConfig.SERVER.stoneCannonTerrainDamage=false;
            var cannon=StoneCannonManager.class.getDeclaredMethod("excavateImpact",net.godwand.entity.StoneCannonProjectileEntity.class,Vec3.class,Vec3.class);
            cannon.setAccessible(true);assertEquals(Vec3.ZERO,cannon.invoke(null,null,Vec3.ZERO,new Vec3(10,0,0)));
            GodWandConfig.SERVER.terrainDamage=true;GodWandConfig.SERVER.blockDominionTerrainDamage=true;
            assertTrue(BlockDominionManager.canModifyTerrain());
            GodWandConfig.SERVER.blockDominionTerrainDamage=false;
            assertFalse(BlockDominionManager.canModifyTerrain());
            GodWandConfig.SERVER.blockDominionTerrainDamage=true;GodWandConfig.SERVER.terrainDamage=false;
            assertFalse(BlockDominionManager.canModifyTerrain());
        } finally {GodWandConfig.SERVER=previous;}
    }

    @Test void iceSlashCutsNoGroundWithTerrainDamageOff() {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            var world = org.mockito.Mockito.mock(net.minecraft.server.level.ServerLevel.class);
            for (boolean master : new boolean[]{false, true}) {
                GodWandConfig.SERVER.terrainDamage = master;
                GodWandConfig.SERVER.iceTerrainDamage = !master;
                // nothing touched, and the band reported done so the slash is not kept alive waiting on it
                assertEquals(40.0, IceFrost.slit(world, new Vec3(0, 64, 0), 1, 0, 0, 40.0));
            }
            org.mockito.Mockito.verify(world, org.mockito.Mockito.never()).setBlock(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt());
            org.mockito.Mockito.verify(world, org.mockito.Mockito.never()).getBlockState(org.mockito.ArgumentMatchers.any());
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }

    @Test void swordRainFinisherRespectsTerrainDamageFlag() throws Exception {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            GodWandConfig.SERVER.terrainDamage = false;
            GodWandConfig.SERVER.swordTerrainDamage = true;

            var digField = SwordRainManager.class.getDeclaredField("DIG");
            digField.setAccessible(true);
            var digMap = (java.util.Map<?, ?>) digField.get(null);
            var scorchField = SwordRainManager.class.getDeclaredField("SCORCH");
            scorchField.setAccessible(true);
            var scorchList = (java.util.List<?>) scorchField.get(null);
            digMap.clear();
            scorchList.clear();

            // Build a mock task whose finisher hits at (0, 64, 0) with terrainDamage = false
            var taskClass = Class.forName("net.godwand.skill.SwordRainManager$Task");
            var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            var unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            Object task = unsafe.allocateInstance(taskClass);

            var world = org.mockito.Mockito.mock(net.minecraft.server.level.ServerLevel.class);
            var sources = org.mockito.Mockito.mock(net.minecraft.world.damagesource.DamageSources.class);
            org.mockito.Mockito.when(world.damageSources()).thenReturn(sources);
            org.mockito.Mockito.when(world.getEntitiesOfClass(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(java.util.List.of());
            org.mockito.Mockito.when(world.getGameTime()).thenReturn(200L);

            for (String[] pair : new String[][]{{"world"}, {"anchor"}, {"finisher"}}) {
                var f = taskClass.getDeclaredField(pair[0]);
                f.setAccessible(true);
                if (pair[0].equals("world")) f.set(task, world);
                else f.set(task, new Vec3(0, 64, 0));
            }
            var oldSender = SwordRainManager.sender;
            SwordRainManager.sender = (lvl, pos, payload) -> {};
            try {
                var impact = SwordRainManager.class.getDeclaredMethod("impact", taskClass);
                impact.setAccessible(true);
                impact.invoke(null, task);
                assertTrue(digMap.isEmpty(), "Sword Rain finisher must not queue crater blocks when terrainDamage=false");
                assertTrue(scorchList.isEmpty(), "Sword Rain finisher must not queue scorch when terrainDamage=false");

                // Also verify skill-specific swordTerrainDamage=false with master terrainDamage=true
                GodWandConfig.SERVER.terrainDamage = true;
                GodWandConfig.SERVER.swordTerrainDamage = false;
                impact.invoke(null, task);
                assertTrue(digMap.isEmpty(), "Sword Rain finisher must not queue crater blocks when swordTerrainDamage=false");
                assertTrue(scorchList.isEmpty(), "Sword Rain finisher must not queue scorch when swordTerrainDamage=false");
            } finally {
                SwordRainManager.sender = oldSender;
                digMap.clear();
                scorchList.clear();
            }
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }

    @Test void singularityAndRecipeReflectFollowupRules() throws Exception {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            GodWandConfig.SERVER.terrainDamage = false;
            var task = new ShockwaveSlicer.SingularityTask(null, BlockPos.ZERO, 6.0, Vec3.ZERO);
            assertTrue(task.visualOnly, "Singularity must enter visual-only clone mode when terrainDamage=false");

            GodWandConfig.SERVER.terrainDamage = true;
            var liveTask = new ShockwaveSlicer.SingularityTask(null, BlockPos.ZERO, 6.0, Vec3.ZERO);
            assertFalse(liveTask.visualOnly, "Singularity uses real block displacement when terrainDamage=true");

            try (var in = TerrainOptionsTest.class.getResourceAsStream("/data/godwand/recipe/god_wand.json")) {
                assertNotNull(in, "God Wand recipe must exist on classpath");
                String recipe = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(recipe.contains("minecraft:dragon_egg"), "God Wand crafting recipe must include Dragon Egg");
            }
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }

    @Test void meteorWingScatterRespectsTerrainGuardsWithoutTouchingBlocks() {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            var spent = java.util.List.of(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());

            GodWandConfig.SERVER.terrainDamage = false;
            GodWandConfig.SERVER.blockDominionTerrainDamage = true;
            assertEquals(0, BlockDominionManager.scatterMeteorWingBlocks(null, Vec3.ZERO, 4.0, 2, spent));

            GodWandConfig.SERVER.terrainDamage = true;
            GodWandConfig.SERVER.blockDominionTerrainDamage = false;
            assertEquals(0, BlockDominionManager.scatterMeteorWingBlocks(null, Vec3.ZERO, 4.0, 3, spent));
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }
}
