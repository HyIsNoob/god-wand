package net.godwand.enuma;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EaGeometryTest {
    private final EaGeometry beam = new EaGeometry(Vec3.ZERO, new Vec3(0,0,7), 200,80,123);

    @Test void locksAxisAndUsesDiameter() {
        assertEquals(new Vec3(0,0,1), beam.direction());
        assertEquals(new Vec3(0,0,100), beam.point(100));
        assertEquals(3, beam.radius(0));
        assertEquals(21.5, beam.radius(100));
        assertEquals(40, beam.radius(200));
        for (int y : new int[]{1, -1}) {
            var vertical = new EaGeometry(Vec3.ZERO, new Vec3(0,y,0), 200,80,1);
            assertEquals(1, vertical.right().length(), 1e-9);
            assertEquals(1, vertical.up().length(), 1e-9);
            assertEquals(0, vertical.up().dot(vertical.right()), 1e-9);
            assertEquals(0, vertical.up().dot(vertical.direction()), 1e-9);
        }
    }

    @Test void waveReachesFixturesInOrder() {
        assertEquals(0, beam.front(3));
        assertEquals(200d/EaGeometry.TRAVEL, beam.front(4), 1e-8);
        int[][] fixtures = {{16,5}, {80,12}, {180,23}, {200,25}};
        for (var fixture : fixtures) {
            assertTrue(beam.front(fixture[1]-1) < fixture[0]);
            assertTrue(beam.front(fixture[1]) >= fixture[0]);
        }
        assertEquals(200, beam.front(86));
        assertEquals(200*5.25/EaGeometry.TRAVEL, beam.front(8.25f), 1e-4);
    }

    @Test void rejectsMalformedOrUnboundedVolumes() {
        for (Vec3 bad : new Vec3[]{Vec3.ZERO, new Vec3(Double.NaN,0,1), new Vec3(0,0,Double.POSITIVE_INFINITY)})
            assertThrows(IllegalArgumentException.class, () -> new EaGeometry(Vec3.ZERO,bad,200,80,1));
        assertThrows(IllegalArgumentException.class, () -> new EaGeometry(Vec3.ZERO,beam.direction(),401,80,1));
        assertThrows(IllegalArgumentException.class, () -> new EaGeometry(Vec3.ZERO,beam.direction(),200,161,1));
    }

    @Test void boxIntersectionChecksCapsAndOnlyReachedRadii() {
        assertTrue(beam.intersects(new AABB(21.5,0,99,50,1,102), 100));
        assertFalse(beam.intersects(new AABB(21.51,0,99,50,1,102), 100));
        assertTrue(beam.intersects(new AABB(-30,-30,100,30,30,120), 100));
        assertFalse(beam.intersects(new AABB(-30,-30,100.001,30,30,120), 100));
        assertFalse(beam.intersects(new AABB(-1,-1,-10,1,1,-.01), 200));
        assertFalse(beam.intersects(new AABB(-1,-1,201,1,1,205), 200));
        assertFalse(beam.intersects(new AABB(30,30,195,50,50,200), 200));
    }

    @Test void obliqueBoxMayCrossWithoutAnyCornerInside() {
        var diagonal = new EaGeometry(Vec3.ZERO,new Vec3(1,0,1),200,80,1);
        assertTrue(diagonal.intersects(new AABB(50,-20,30,52,20,70), 100));
        assertFalse(diagonal.intersects(new AABB(50,-1,20,52,1,30), 100));
        assertFalse(diagonal.intersects(new AABB(50,-1,50,52,1,52), 70));
    }
}
