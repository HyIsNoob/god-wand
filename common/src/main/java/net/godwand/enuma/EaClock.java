package net.godwand.enuma;

/** All times come from a single server tick counter. Only a second press after READY can fire. */
final class EaClock {
    enum Phase { DRAW, RISE, HOLD, STORM, COLLAPSE, CANCEL, DONE }
    // HOLD: ticks the full-length beam stays up before it collapses.
    static final int READY = 360, WINDUP = 23, HOLD = 80, COLLAPSE = 80+HOLD, BURST = 86+HOLD, RECOVERY = 18, FINISH = 120+HOLD+RECOVERY, FADE = 12;
    /** Ticks after READY until the camera is back in the caster's eyes, at the latest. See EaDirector.frame. */
    static final int RETURN = 56;
    static final int PULL_START = 294, PULL_END = 354;
    private final int start;
    private int edge;
    private boolean ended, fired;

    EaClock(int start) { this.start = start; }
    int age(int now) { return now - start; }
    int releaseAge(int now) { return fired ? now - edge : -1; }
    int stormAge(int now) { return fired ? now - edge - WINDUP : -1; }
    int cancelAge(int now) { return ended && !fired ? now - edge : -1; }
    /** A press that does not abort would fire now. */
    boolean fires(int now) { return !ended && age(now) >= READY; }
    boolean end(int now, boolean abort) {
        if (ended) return false;
        ended = true;
        fired = !abort && age(now) >= READY;
        edge = now;
        return true;
    }
    Phase phase(int now) {
        if (!ended) return age(now) < 180 ? Phase.DRAW : age(now) < READY ? Phase.RISE : Phase.HOLD;
        if (!fired) return cancelAge(now) < FADE ? Phase.CANCEL : Phase.DONE;
        return stormAge(now) < COLLAPSE ? Phase.STORM : stormAge(now) < FINISH ? Phase.COLLAPSE : Phase.DONE;
    }
}
