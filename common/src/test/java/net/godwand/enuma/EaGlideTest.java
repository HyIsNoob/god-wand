package net.godwand.enuma;

import net.godwand.client.enuma.EaGlide;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EaGlideTest {
    /** One .05-block teleport per tick, arriving at uneven moments, drawn at 12 frames per tick. */
    @Test void liftHasNoStepAtTeleports() {
        var glide=new EaGlide();
        double last=0, worst=0, shown=0;
        for(int frame=0;frame<600;frame++) {
            double clock=frame/12.;
            double arrived=Math.floor(clock-.4-.08*Math.sin(Math.floor(clock)*2.1));
            shown=glide.at(new Vec3(0,64+.05*Math.max(0,arrived),0),clock).y;
            if(frame>0) worst=Math.max(worst,Math.abs(shown-last));
            last=shown;
        }
        assertTrue(worst<.05/12*1.6,"frame step "+worst);
        assertEquals(64+.05*49,shown,.11);
    }

    @Test void vanillaInterpolationLandsOnTheShownPosition() {
        for(float partial : new float[]{0,.3f,.87f,.99f,.9999f,.999999f,Math.nextDown(1f)})
            assertEquals(70.02,Mth.lerp(partial,EaGlide.previous(70.05,70.02,partial),70.05),1e-6);
    }

    /** A busy server skips ticks, then runs several at once. The lift must not show it. */
    @Test void lateServerTicksDoNotShowInTheLift() {
        var glide=new EaGlide();
        double last=64, before=0, worst=0;
        for(int frame=0;frame<400*12;frame++) {
            double clock=frame/12.;
            // Nine ticks of silence out of every twelve.
            double server=Math.floor(clock/12)*12+Math.max(0,Math.floor(clock)%12-9)*4;
            double y=glide.at(new Vec3(0,64+EaServer.lift(server),0),clock,()->5,clock).y, step=y-last;
            if(frame>1) worst=Math.max(worst,Math.abs(step-before));
            last=y;
            before=step;
        }
        assertEquals(69,last,1e-6);
        assertTrue(worst<1e-3,"jerk "+worst);
    }

    @Test void liftStopsUnderACeiling() {
        var glide=new EaGlide();
        double y=0;
        for(int t=0;t<400;t++) y=Math.max(y,glide.at(new Vec3(0,64+Math.min(1.17,EaServer.lift(t)),0),t,()->1.2,t).y);
        assertEquals(65.2,y,.05);
    }

    /** The way back down, with each position arriving a little late or early. */
    @Test void unevenArrivalsDoNotJerkTheDescent() {
        var glide=new EaGlide();
        double last=5, before=0, worst=0;
        for(int frame=0;frame<40*8;frame++) {
            double clock=frame/8.;
            double tick=Math.floor(clock-.3-.3*Math.sin(Math.floor(clock)*2.1));
            double x=Mth.clamp((tick-5)/25,0,1);
            double y=glide.at(new Vec3(0,5*(1-x*x*(3-2*x)),0),clock).y, step=y-last;
            worst=Math.max(worst,Math.abs(step-before)*8);
            last=y;
            before=step;
        }
        assertEquals(0,last,1e-6);
        assertTrue(worst<.16,"speed jump "+worst+" blocks per tick");
    }

    @Test void aDragUndoneByTheServerIsNeverDrawn() {
        var glide=new EaGlide();
        glide.at(Vec3.ZERO,0);
        assertEquals(0,glide.at(new Vec3(6,1,0),.5).x);
        assertEquals(0,glide.at(Vec3.ZERO,1).x);
        // One that lasts is real.
        glide.at(new Vec3(6,1,0),2);
        assertEquals(6,glide.at(new Vec3(6,1,0),6).x);
    }

    @Test void theShotStartsWhereTheCasterFlew() {
        var glide=new EaGlide();
        for(int t=0;t<=360;t++) glide.at(new Vec3(0,64+EaServer.lift(t),0),t,()->5,t);
        for(int t=361;t<=460;t++) {
            var at=new Vec3(t-360,69+(t-360)*.4,0);
            assertEquals(at,glide.hover(at,t,t));
        }
        var held=new Vec3(100,109,0);
        for(double t=460.1;t<464;t+=.1) assertEquals(0,glide.at(held,t,()->5,t).distanceTo(held),1e-9);
    }

    @Test void largeMovesAreNotSmoothed() {
        var glide=new EaGlide();
        glide.at(Vec3.ZERO,0);
        assertEquals(40,glide.at(new Vec3(40,0,0),.5).x);
    }
}
