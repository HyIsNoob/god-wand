package net.godwand.client;

import net.godwand.skill.SilentGateSequence;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The cast brings its own night: while a gate stands near this viewer, the time of day this client shows runs round to midnight (the short way) and back to the true
 * time when the cast is over. Only the viewer's copy of the clock is written; the server's day time, sleeping, crops and every timer are untouched.
 */
final class GateNight {
    private GateNight() {}
    static final long MIDNIGHT = 18000, DAY = 24000;
    /** The server's day time as last known (-1: no night is being shown), and what was written over it. */
    private static long truth = -1, written;
    private static double depthNow;

    /** How deep the night of this cast is, 0..1: it falls while the caster gathers the spell and the great circle is written (20..120) and lifts over the last
     *  three seconds of the ending. */
    static double depth(SilentGateRenderer.Frame f) {
        double k = GateDraw.smooth((f.age() - 20) / 100);
        int endStart = SilentGateSequence.ACTIVATE_TICKS + f.barrageTicks();
        return f.commandAge() < endStart ? k : k * (1 - GateDraw.smooth((f.commandAge() - endStart - (SilentGateSequence.ENDING_TICKS - 60)) / 55));
    }

    /** Ticks from {@code time} to midnight the short way round the day, -12000..11999. */
    static long toMidnight(long time) { return Math.floorMod(MIDNIGHT - time + DAY / 2, DAY) - DAY / 2; }
    /** Which way round the night runs: the short way, but kept while the true time is near noon, where the short way flips (owner, 2026-11-26: a
     *  cast at noon swung the sky from dawn to dusk halfway through as the clock passed twelve). */
    private static int way;
    static long toward(long truth) {
        long to = toMidnight(truth);
        if (way == 0 || Math.abs(to) < DAY / 2 - 1500) way = to >= 0 ? 1 : -1;
        return way > 0 ? Math.floorMod(MIDNIGHT - truth, DAY) : -Math.floorMod(truth - MIDNIGHT, DAY);
    }
    /** The day time to show at depth {@code k}. */
    static long shown(long truth, double k) {
        // The last quarter of the way back runs evenly in the clock (owner, 2026-11-26: the sun jumped home at the very end): the light is already
        // full there, so going by the light alone it held at dusk and then leapt to the true time.
        k = GateDraw.clamp01(k);
        double w = GateDraw.smooth(k / .25), a = along(truth, k) * w + k * (1 - w);
        long t = truth + Math.round(toward(truth) * a);
        return t < 0 ? t + DAY : t;
    }
    /** How far along the way to midnight to show depth {@code k}: so far that the sky's light has fallen by the share k (owner, 2026-11-24: the
     *  sky came back unevenly - the clock's own dusk is a short stretch of the day, so moving it evenly the light jumped there). Linear where
     *  the light does not change (already night). */
    static double along(long truth, double k) {
        if (k <= 0 || k >= 1) return k;
        long to = toward(truth);
        double b0 = skyLight(truth), b1 = skyLight(truth + to);
        if (Math.abs(b0 - b1) < .05) return k;
        double want = b0 + (b1 - b0) * k, lo = 0, hi = 1;
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) / 2, b = skyLight(truth + to * mid);
            if ((b - want) * (b1 - b0) > 0) hi = mid; else lo = mid;  // past the light wanted: come back
        }
        return (lo + hi) / 2;
    }
    /** The game's own sky light at day time {@code time}, 0..1 (its celestial angle as the dimension computes it). */
    static double skyLight(double time) {
        double f = (time / DAY - .25) % 1;
        if (f < 0) f += 1;
        double angle = (f * 2 + (.5 - Math.cos(f * Math.PI) / 2)) / 3;
        return GateDraw.clamp01(Math.cos(angle * Math.PI * 2) * 2 + .2);  // as the world's own light falls (ClientLevel.getSkyDarken), not the sky's colour
    }
    /** The true day time, given the clock as found this tick: our own value (ticked on by the client or not) means the truth moved on by as much; anything else
     *  is the server's word. */
    static long follow(long truth, long written, long now) { return now == written || now == written + 1 ? truth + (now - written) : now; }

    /** Once per client tick, {@code k} the deepest night of any cast in range (0: none, the true time is put back). */
    static void tick(ClientLevel level, double k) {
        if (level.dimensionType().hasFixedTime()) { reset(); return; }
        var data = level.getLevelData();
        long now = data.getDayTime();
        if (truth < 0) { if (k <= 0) return; truth = now; }
        else truth = follow(truth, written, now);
        if (k <= 0) { data.setDayTime(truth); truth = -1; return; }
        depthNow = k;
        data.setDayTime(written = shown(truth, k));
    }
    /** Before every frame, at the frame's own moment ({@code partial} into the tick): the sky turns with the clock, and set only once a tick it stepped some sixty
     *  ticks of day at a time while the night fell (owner, 2026-11-15: "the sky jerks"); set every frame it turns smoothly. A time packet from the server (once a
     *  second, handled between ticks) is taken as the truth, so the day never shows for an instant either. */
    static void frame(float partial) {
        var client = net.minecraft.client.Minecraft.getInstance();
        var level = client.level;
        if (truth < 0 || level == null || level.dimensionType().hasFixedTime()) return;
        var data = level.getLevelData();
        long now = data.getDayTime();
        truth = follow(truth, written, now);
        double k = Math.max(Math.max(SilentGateRenderer.night(client, partial), SwordRainRenderer.night(client, partial)), IceDomainCinematic.night(client, partial));
        if (k <= 0) return;   // the tick puts the true time back
        depthNow = k;
        data.setDayTime(written = shown(truth, k));
    }
    /** The world is gone: nothing to put back. */
    static void reset() { truth = -1; }
}
