package net.godwand.enuma;

import org.junit.jupiter.api.Test;
import static net.godwand.client.enuma.EaMotion.*;
import static org.junit.jupiter.api.Assertions.*;

class EaMotionTest {
    @Test void lockedPoseAndStrikeOrder() {
        assertEquals(0,ARM.at(0));
        assertEquals(0,WRIST.at(0));
        assertTrue(ARM.at(13)>WRIST.at(13));
        assertEquals(1,WRIST.at(CONTACT),1e-9);
        assertEquals(1,WRIST.at(RESUME),1e-9);
        assertEquals(1,ARM.at(22.5));
        assertEquals(1,WRIST.at(23));
        assertEquals(1,LIFT.at(36000));
        assertEquals(0,LOAD.at(103));
    }
    @Test void controlledDropStopsOnAimWithoutOvershoot() {
        assertTrue(WRIST.at(9)<0 && ARM.at(8)<0);
        for(double t=0;t<70;t+=.05) {
            assertTrue(WRIST.at(t)>=-.055 && WRIST.at(t)<=1.000001);
            assertTrue(ARM.at(t)>=-.036 && ARM.at(t)<=1.000001);
            if(t>=8) assertTrue(ARM.at(t+.05)>=ARM.at(t)-1e-9);
            if(t>=10 && t<CONTACT) assertTrue(ARM.at(t)>=WRIST.at(t)-1e-9);
            assertTrue(LIFT.at(t+130.05)>=LIFT.at(t+130)-1e-9);
            assertTrue(STEP.at(t+.05)>=STEP.at(t)-1e-9);
            if (t>=9 && t<CONTACT) assertTrue(WRIST.at(t+.05)>=WRIST.at(t)-1e-9);
        }
    }
    @Test void kickDecaysAndNeverPrecedesImpact() {
        assertEquals(0,recoil(-1));
        assertEquals(0,recoil(0));
        assertTrue(recoil(2)>.5);
        assertTrue(recoil(5)<0);
        assertEquals(0,recoil(65),.001);
    }
}
