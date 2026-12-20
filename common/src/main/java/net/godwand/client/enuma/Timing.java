package net.godwand.client.enuma;

import static java.lang.Math.*;

/** All cues in server ticks. A cancelled draw freezes its pose and coasts to rest. */
public final class Timing {
    public static double ease(double a, double b, double t) {
        double u = easeLinear((t - a) / (b - a));
        return u * u * (3 - 2 * u);
    }

    public static double front(double length, double r) {
        return r < 4 ? 0 : length * min(1, (r - 3) / net.godwand.enuma.EaGeometry.TRAVEL);
    }

    public static double reveal(double age, double release, double cancel) {
        return ease(6, 32, age - max(0, cancel)) * (1 - ease(104 + net.godwand.enuma.EaView.HOLD_TICKS, 118 + net.godwand.enuma.EaView.HOLD_TICKS, release)) * (1 - ease(1, 11, cancel));
    }

    // Integral of a linear speed ramp followed by steady rotation.
    private static double ramp(double x, double duration) {
        return x < 0 ? 0 : x < duration ? x * x / (2 * duration) : x - duration / 2;
    }

    public static double turns(int rotor, double age, double release, double cancel) {
        double r = max(0, release), c = max(0, cancel);
        double t = age - c - r;
        // The rotors wake on the cut to the solo blade shot (raw 94, held age 22.25) and
        // wind up hard through it (peak about 13 turns per 20 held ticks near raw 205),
        // then settle back to the release speed while the blade is raised.
        double onset = 22.25 + (rotor-1) * .84;
        double drawn = 1.65 * ramp(t - onset, 8) + 3.45 * ramp(t - 38, 24)
                + 8 * ramp(t - 48, 22) - 8 * ramp(t - 82, 10);
        if (c > 0) {
            double speed = 1.65 * easeLinear((t - onset) / 8) + 3.45 * easeLinear((t - 38) / 24)
                    + 8 * easeLinear((t - 48) / 22) - 8 * easeLinear((t - 82) / 10);
            return (drawn + speed * (c - ramp(c, 10))) / 20;
        }
        r = min(r, 111);
        return (drawn + 5.10 * r + .64 * ramp(r, 4) - .64 * ramp(r - 8, 10)
                - 5.10 * ramp(r - 72, 25)) / 20;
    }

    private static double easeLinear(double x) {
        return max(0, min(1, x));
    }
}
