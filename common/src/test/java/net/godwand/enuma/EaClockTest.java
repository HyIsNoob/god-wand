package net.godwand.enuma;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EaClockTest {
    private static net.godwand.client.enuma.EaFrame render(int age,int release,int cancel,float partial) {
        var origin=net.minecraft.world.phys.Vec3.ZERO;
        var cast=new EaView(1,42,origin,new net.minecraft.world.phys.Vec3(0,0,1),200,80,age,release,cancel);
        return new net.godwand.client.enuma.EaFrame(cast,partial,origin,true);
    }

    private static boolean sky(int age,int release,int cancel) { return render(age,release,cancel,0).cast.coversSky(); }

    @Test void cloudsStayHiddenExactlyWhileTheStormSkyIsPainted() {
        // Charge leaves zero at heldAge 26, partway into a tick. The clouds go at the start of that tick.
        for (int age=0;age<EaClock.READY;age++) assertEquals(render(age+1,-1,-1,0).heldAge>=26,sky(age,-1,-1),"age "+age);
        assertTrue(sky(18000,-1,-1));
        for (int r=0;r<EaClock.WINDUP+EaClock.FINISH+76;r++) {
            var f=render(EaClock.READY+r,r,-1,0);
            // T in the shader: release minus the stretched hold, 20 ticks per second.
            assertEquals(f.release<0 || (f.release-EaClock.HOLD)/20<5.7,f.cast.coversSky(),"release "+r);
        }
        assertTrue(sky(300+5,-1,5));
        assertFalse(sky(100+11,-1,11));
        assertFalse(sky(135,-1,8));
    }

    @Test void visualFrontMatchesFirstDestructiveTick() {
        for(int hold : new int[]{360,435,18000}) {
            for(int t=0;t<EaClock.WINDUP+4;t++) {
                var f=render(hold+t,t,-1,.99f);
                assertEquals(hold-80,f.raw,.001);
                assertEquals(0,f.front);
            }
            var hit=render(hold+EaClock.WINDUP+4,EaClock.WINDUP+4,-1,0);
            assertEquals(4,hit.release);
            assertEquals(1,hit.swing,1e-9);
            assertEquals(200./EaGeometry.TRAVEL,hit.front,.0001);
        }
    }

    @Test void recallIsContinuousAndKeepsTheLaunchSpeed() {
        double prior=-1;
        for(int i=0;i<=EaClock.WINDUP*100;i++) {
            int ticks=i/100;
            double phase=render(360+ticks,ticks,-1,(i%100)*.01f).windup;
            assertTrue(phase>prior);
            if(i>0) assertTrue(phase-prior<.012);
            if(phase>=12) assertEquals(20+(i*.01-EaClock.WINDUP)/.85,phase,.0001);
            prior=phase;
        }
        assertEquals(20,prior,.0001);
    }

    @Test void recoveryPreservesBurstAndEndsAtHome() {
        double prior=-1;
        for(int i=0;i<=EaClock.FINISH*10;i++) {
            double storm=i*.1;
            double visual=EaView.visualAge(storm);
            assertTrue(visual>prior);
            if(storm<=EaClock.BURST) assertEquals(storm,visual);
            if(i>0) assertTrue(visual-prior<=.10001);
            prior=visual;
        }
        assertEquals(120+EaClock.HOLD,prior,.0001);
    }

    @Test void abortedChargeCannotStartVisualFront() {
        for(int t=0;t<=11;t++) {
            var f=render(359+t,-1,t,.5f);
            assertEquals(0,f.front);
            assertEquals(0,f.swing);
            assertEquals(359.*280/360,f.raw,.001);
        }
    }

    @Test void boundaries() {
        var c = new EaClock(70);
        assertEquals(EaClock.Phase.DRAW,c.phase(249));
        assertEquals(EaClock.Phase.RISE,c.phase(250));
        assertEquals(EaClock.Phase.RISE,c.phase(429));
        assertEquals(EaClock.Phase.HOLD,c.phase(430));
        assertEquals(EaClock.Phase.HOLD,c.phase(2000000));
        assertTrue(c.end(429,false));
        assertFalse(c.end(430,false));
        assertEquals(EaClock.Phase.CANCEL,c.phase(440));
        assertEquals(EaClock.Phase.DONE,c.phase(441));
        assertEquals(-1,c.releaseAge(441));
    }

    @Test void staleOrLostFocusNeverFires() {
        var c = new EaClock(0);
        assertTrue(c.end(200,true));
        assertFalse(c.end(201,false));
        assertEquals(EaClock.Phase.CANCEL,c.phase(200));
        assertEquals(-1,c.releaseAge(200));
    }

    @Test void locksExactlyOnce() {
        for(int hold : new int[]{0,60,1200,80000}) {
            int r=360+hold;
            var c = new EaClock(0);
            assertTrue(c.end(r,false));
            assertFalse(c.end(r+1,true));
            assertEquals(0,c.releaseAge(r));
            int w=EaClock.WINDUP;
            assertEquals(3,c.stormAge(r+w+3));
            assertEquals(4,c.stormAge(r+w+4));
            assertEquals(EaClock.Phase.STORM,c.phase(r+w+EaClock.COLLAPSE-1));
            assertEquals(EaClock.Phase.COLLAPSE,c.phase(r+w+EaClock.COLLAPSE));
            assertEquals(EaClock.Phase.COLLAPSE,c.phase(r+w+EaClock.FINISH-1));
            assertEquals(EaClock.Phase.DONE,c.phase(r+w+EaClock.FINISH));
            assertEquals(-1,c.cancelAge(r+w+EaClock.FINISH));
        }
    }

    @Test void catchingUpAfterAStallIsNotASilentCaster() {
        assertFalse(EaServer.lost(51, 100_000_000L));
        assertFalse(EaServer.lost(1, 5_000_000_000L));
        assertTrue(EaServer.lost(41, 2_100_000_000L));
    }

    @Test void aBossCannotDragTheCasterOutButATeleportCan() {
        var anchor = new net.minecraft.world.phys.Vec3(0, 70, 0);
        assertFalse(EaServer.gone(anchor.add(6, 2, 0), anchor));
        assertTrue(EaServer.gone(anchor.add(100, 0, 0), anchor));
    }
}
