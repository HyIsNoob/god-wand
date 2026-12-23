package net.godwand.enuma;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EaTerrainPlanTest {
    private static final Vec3 O = new Vec3(.5,6.5,.5);
    private static final EaGeometry BEAM = new EaGeometry(O,new Vec3(0,0,1),200,80,99);

    @Test void flareOpensNearGroundWithoutExceedingFarDiameter() {
        var shell=BEAM.terrainEnvelope();
        var plan=new EaTerrainPlan(shell,true);
        Set<Long> positions=new HashSet<>();
        for(int tick=4;tick<EaClock.COLLAPSE && (tick<30 || plan.pending()>0);tick++) {
            plan.tick(tick,true,131072,8192,Long.MAX_VALUE,(x,y,z)->{
                if(z==40 && y==6) positions.add((long)x);
                assertTrue(x*x+(y-6)*(y-6)<=shell.width()*shell.width()/4);
                return true;
            });
        }
        assertEquals(0,plan.pending());
        for(long x=-16;x<=16;x++) assertTrue(positions.contains(x));
    }

    @Test void disabledOrExpiredCastNeverResumes() {
        for (int stop : new int[]{0,4,30,79,80,EaClock.COLLAPSE-1,EaClock.COLLAPSE}) {
            var plan = new EaTerrainPlan(BEAM);
            for (int age = 0; age <= EaClock.COLLAPSE+1; age++) {
                int now = age;
                plan.tick(age, age != stop, 1024, 1, Long.MAX_VALUE, (x,y,z) -> {
                    assertTrue(now >= 4 && now < stop && now < EaClock.COLLAPSE);
                    return true;
                });
            }
            assertEquals(0,plan.pending());
        }
    }

    @Test void pendingEdgesContinueUntilTheActualCollapse() {
        var plan = new EaTerrainPlan(BEAM.terrainEnvelope());
        for (int age=4; age<=EaClock.COLLAPSE; age++) {
            long before=plan.written();
            plan.tick(age,true,1024,1,Long.MAX_VALUE,(x,y,z)->true);
            if (age>=80 && age<EaClock.COLLAPSE) assertEquals(before+1,plan.written());
            if (age==EaClock.COLLAPSE) assertEquals(before,plan.written());
        }
        assertEquals(0,plan.pending());
    }

    @Test void budgetsLimitBothProbesAndActualWrites() {
        var plan = new EaTerrainPlan(BEAM);
        plan.tick(4,true,11,5,Long.MAX_VALUE,(x,y,z) -> true);
        assertEquals(5,plan.written());
        assertTrue(plan.probes() <= 11);
        long before = plan.probes();
        plan.tick(5,true,1000,5,System.nanoTime()-1,(x,y,z) -> true);
        assertEquals(before,plan.probes());
        plan.tick(6,true,11,5,Long.MAX_VALUE,(x,y,z) -> false);
        assertTrue(plan.probes() > before && plan.probes() <= before + 11);
        assertEquals(5,plan.written());
    }

    @Test void tinyBudgetStillReachesEachNewFrontBeforeOldWalls() {
        var plan = new EaTerrainPlan(BEAM);
        for (int age = 4; age <= 3 + EaGeometry.TRAVEL; age++) {
            int now = age;
            plan.tick(age,true,50,1,Long.MAX_VALUE,(x,y,z) -> {
                assertTrue(z > (now-4)*200.0/EaGeometry.TRAVEL || (now==4 && z==0));
                assertEquals(0,x);
                assertEquals(6,y);
                return true;
            });
        }
        assertEquals(EaGeometry.TRAVEL,plan.written());
    }

    @Test void resumableObliqueAndVerticalCoverageMatchesBruteForce() {
        for (Vec3 axis : new Vec3[]{new Vec3(-1,2,-3),new Vec3(-3,.1,1),new Vec3(-2,1,-1),new Vec3(1,-1,1),
                new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,-1)}) {
            var geo = new EaGeometry(new Vec3(-1.5, .7, .32),axis,20,14,911);
            var plan = new EaTerrainPlan(geo);
            Set<Long> points = new HashSet<>();
            for (int age = 4; age < 80; age++) {
                double reach = geo.front(age);
                plan.tick(age,true,1000,50,Long.MAX_VALUE,(x,y,z) -> {
                    var delta = new Vec3(x+.5,y+.5,z+.5).subtract(geo.origin());
                    double s = delta.dot(geo.direction());
                    assertTrue(s >= -1e-8 && s <= reach+1e-8);
                    assertTrue(delta.cross(geo.direction()).length() <= geo.radius(s)+1e-8);
                    assertTrue(points.add(BlockPos.asLong(x,y,z)), "duplicate block");
                    return true;
                });
            }
            assertEquals(0,plan.pending());
            for (int x=-30;x<30;x++) for (int y=-30;y<30;y++) for (int z=-30;z<30;z++) {
                var delta = new Vec3(x+.5,y+.5,z+.5).subtract(geo.origin());
                double s = delta.dot(geo.direction());
                if (s > 0 && s < 20 && delta.cross(geo.direction()).length() < .85*geo.radius(s))
                    assertTrue(points.contains(BlockPos.asLong(x,y,z)), "hole in core");
            }
        }
    }

    @Test void fracturesWidenOnlyTheTerrainAndRespectTheDiameterCap() {
        var core = new EaGeometry(O,BEAM.direction(),240,112,19);
        var shell = core.terrainEnvelope();
        assertEquals(56,core.radius(240));
        assertEquals(73.92,shell.radius(240),1e-6);
        assertEquals(3,shell.radius(0));
        assertEquals(core.point(240),shell.point(240));
        assertEquals(160,shell.terrainEnvelope().width());
    }

    @Test void slowServerLeavesARoundTrenchThatStillWidensWithTheBeam() {
        // Neither budget can empty this volume before the collapse.
        for (int writes : new int[]{1024,1536}) {
            var plan = new EaTerrainPlan(new EaGeometry(O,BEAM.direction(),240,112,99).terrainEnvelope(),true);
            int[][] depth = new int[241][161];
            for (int age=4; age<EaClock.COLLAPSE; age++) {
                plan.tick(age,true,131_072,writes,Long.MAX_VALUE,(x,y,z) -> {
                    if (y >= 0) return false;
                    depth[z][x+80] = Math.max(depth[z][x+80],-y);
                    return true;
                });
            }
            assertTrue(plan.pending() > 0);
            for (int z : new int[]{120,160,200,235}) {
                int deep = depth[z][80]+6, half = 0;
                while (depth[z][80+half+1] > 0) half++;
                assertTrue(deep > .4*z*.31, writes+" shallow at "+z+": "+deep);
                assertEquals(Math.sqrt(deep*deep-36.),half,3,writes+" mouth at "+z);
                for (int x=0; x<half; x+=4)
                    assertEquals(Math.sqrt(deep*deep-x*x),depth[z][80+x]+6,4,writes+" flat floor at "+z+","+x);
            }
            assertTrue(depth[235][80] > depth[160][80] && depth[160][80] > depth[80][80]);
        }
    }

    @Test void fullVolumesStayWithinMeasuredBoundsAndCarveDeepEnough() {
        for (int scale : new int[]{1,2}) {
            var geo = new EaGeometry(O,BEAM.direction(),200*scale,80*scale,12345);
            var plan = new EaTerrainPlan(geo);
            int[] depth = {0};
            for (int age = 4; age < 80; age++) {
                plan.tick(age,true,131_072,65_536,Long.MAX_VALUE,(x,y,z) -> {
                    if (z > 190*scale) depth[0] = Math.max(depth[0],-y);
                    return true;
                });
            }
            assertEquals(0,plan.pending());
            assertTrue(depth[0] >= (scale==1 ? 30 : 60));
            assertTrue(plan.written() > (scale==1 ? 275_000 : 2_100_000));
            assertTrue(plan.written() < (scale==1 ? 365_000 : 2_850_000));
        }
    }
}
