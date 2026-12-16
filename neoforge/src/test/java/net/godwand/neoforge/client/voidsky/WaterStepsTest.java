package net.godwand.neoforge.client.voidsky;

import net.godwand.neoforge.voidsky.HorizonBlue;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WaterStepsTest {
    @Test void stepsStayAtContactAndExpire() {
        var s = new WaterSteps();
        s.update(42, Vec3.ZERO, true, 0);
        var resting = s.recent(0);
        assertNotNull(resting);
        for (int i=1; i<=6; i++) s.update(42, new Vec3(0,0,i*.25), true, i);
        assertSame(resting,s.recent(2));
        assertTrue(s.recent(0).x()*s.recent(1).x()<0);
        var foot = s.recent(0);
        for (int i=7; i<=44; i++) {
            s.update(42,new Vec3(0,0,1.5),true,i);
            if (i==20) assertSame(foot,s.recent(1));
        }
        assertEquals(1.5f,s.recent(0).z());
        var lastRing=s.recent(0);
        s.update(42,new Vec3(0,1,2),false,45);
        assertSame(lastRing,s.recent(0));
        s.update(42,new Vec3(0,0,3),true,46);
        assertEquals(3,s.recent(0).z());
        s.update(42,new Vec3(0,1,20),false,47);
        assertNull(s.recent(0));
    }

    @Test void fastStepsNeverReplaceAnUnfinishedWave() {
        var s = new WaterSteps();
        s.update(42,Vec3.ZERO,true,0);
        var first=s.recent(0);
        for (int i=1;i<WaterSteps.LIFE;i++) s.update(42,new Vec3(i,0,0),true,i);
        assertSame(first,s.recent(WaterSteps.COUNT-1));
        s.update(42,new Vec3(34,0,0),false,34);
        assertNull(s.recent(WaterSteps.COUNT-1));
    }

    @Test void blueSlidesAlongTheFloorAndCanLiftAgain() {
        var bottom = HorizonBlue.position(new Vec3(3,56,2));
        assertEquals(new Vec3(3,66,2),bottom);
        assertEquals(new Vec3(-1,0,2),HorizonBlue.velocity(bottom,new Vec3(-1,-4,2)));
        var up = new Vec3(1,1,0);
        assertSame(up,HorizonBlue.velocity(bottom,up));
        var above = bottom.add(up);
        assertSame(above,HorizonBlue.position(above));
    }
}
