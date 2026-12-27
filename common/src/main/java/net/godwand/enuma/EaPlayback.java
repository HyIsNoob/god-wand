package net.godwand.enuma;

/**
 * The film's clock. The server reports every fifth tick of its own, which is any time at all on a busy one. Keep
 * playing on the client's ticks at the speed the server has shown lately, and bend toward it. Assuming a full-speed
 * server ran the film ahead of a slow one, then threw it back three seconds, over and over.
 */
final class EaPlayback {
    /** Ticks without a report before the film slows to a stop. */
    private static final int PATIENCE = 20;
    double age;
    float rate = 1;
    private int reported, heard;
    // Server ticks played and client ticks spent on them, older ones fading. Starts from a healthy second.
    private double played = 20, spent = 20;

    EaPlayback(int age, int now) {
        this.age = reported = age;
        heard = now;
    }
    /** @param edge the shot left or the cast was cancelled, which is never delayed */
    void report(int age, boolean edge, int now) {
        played = played*.8+age-reported;
        spent = spent*.8+now-heard;
        reported = age;
        heard = now;
        if (edge || age-this.age > 60) {
            this.age = age;
            rate = 1;
        }
    }
    void advance(int now) {
        int silent = now-heard;
        age += rate;
        double pace = Math.min(1,played/Math.max(spent,1e-3));
        double lead = reported+Math.min(PATIENCE,silent)*pace-age;
        lead -= Math.max(-1,Math.min(1,lead));
        double speed = Math.max(pace*.4,pace+Math.max(-.6,Math.min(.6,lead*.08)));
        rate = (float)(speed*Math.max(0,Math.min(1,2-silent/(double)PATIENCE)));
        // Only the server opens the ready phase.
        if (reported < EaClock.READY) {
            age = Math.min(age,EaClock.READY-.001);
            rate = (float)Math.min(rate,EaClock.READY-.001-age);
        }
    }
}
