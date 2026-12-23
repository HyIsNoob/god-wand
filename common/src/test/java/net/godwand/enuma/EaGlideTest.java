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

    @Test void largeMovesAreNotSmoothed() {
        var glide=new EaGlide();
        glide.at(Vec3.ZERO,0);
        assertEquals(40,glide.at(new Vec3(40,0,0),.5).x);
    }
}
