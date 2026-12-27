package net.godwand.enuma;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EaPlaybackTest {
    /** Plays a cast through a server at this many ticks per second and returns the worst step back. */
    private static double worstStepBack(double tps, double hiccup) {
        var clock = new EaPlayback(0,0);
        double worst = 0, server = 0;
        int sent = 0;
        boolean fired = false;
        for (int now = 1; server < 700; now++) {
            // The hiccup freezes the server for that many client ticks out of every hundred.
            if (now%100 >= hiccup) server += tps/20;
            while (sent+5 <= server) {
                sent += 5;
                boolean shot = sent >= 500;
                clock.report(sent,shot != fired,now);
                fired = shot;
            }
            double before = clock.age;
            clock.advance(now);
            worst = Math.max(worst,before-clock.age);
            assertTrue(clock.rate >= 0,"the film ran backward");
            assertTrue(Math.abs(clock.age-server) < 45,"the film left the server by "+(clock.age-server)+" at "+tps+" tps");
        }
        return worst;
    }

    /** A slow server used to throw the film back three seconds, over and over. */
    @Test void aSlowServerNeverThrowsTheFilmBack() {
        for (double tps : new double[]{20,18,15,12,10,7,5,3})
            assertEquals(0,worstStepBack(tps,0),1e-6,tps+" tps");
        assertEquals(0,worstStepBack(20,30),1e-6,"hiccups");
    }

    @Test void aHealthyServerPlaysAtFullSpeed() {
        var clock = new EaPlayback(0,0);
        for (int now = 1; now <= 300; now++) {
            if (now%5 == 0) clock.report(now,false,now);
            clock.advance(now);
            assertEquals(now,clock.age,1.001);
            assertEquals(1,clock.rate,1e-6);
        }
    }

    @Test void theFilmStopsWhenTheServerIsGone() {
        var clock = new EaPlayback(100,0);
        for (int now = 1; now <= 200; now++) clock.advance(now);
        assertEquals(0,clock.rate);
        assertTrue(clock.age < 135,"ran on to "+clock.age);
    }
}
