package net.godwand.client.enuma;

import net.godwand.config.GodWandConfig;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.Random;

import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;

/** Emit camera-relative points shared by the full renderer and the portable quad pass. */
public abstract class EaPaths {
    private final EaFrame f;
    private final double far;
    private final boolean lite;
    private final Random random;

    protected EaPaths(EaFrame f, double far, boolean lite) {
        this.f = f;
        this.far = far;
        this.lite = lite;
        random = new Random(f.cast.seed());
    }

    protected abstract void stroke(Vec3 a, Vec3 b, double width, int rgb, double alpha, boolean spark);

    protected void paths(Matrix4f blade, boolean fallback, boolean sky) {
        if (sky && GodWandConfig.CLIENT.skyBlackout) canopy(fallback);
        if (blade != null) sword(blade);
        if (f.front > 0 && f.opacity > 0) {
            if (fallback) ribbons();
            wake();
        }
    }

    private static Vec3 point(Matrix4f blade, double x, double y, double z) {
        Vector3f p = blade.transformPosition(new Vector3f((float)x, (float)y, (float)z));
        return new Vec3(p.x, p.y, p.z);
    }

    // A renderer with individual rotor discharges can suppress the broad fallback helix.
    protected double helixGain(boolean arc) { return 1; }

    private void sword(Matrix4f blade) {
        double clock = f.age / 20;
        double charge = f.power * (1-.78*ease(228,265,f.raw)) * f.opacity * (1 - ease(3, 13, f.release));
        double cut = -.46 + 2.2 * f.reveal, gate = EaBlade.gate(blade, f);
        if (charge > .01) for (int j = 0; j < (lite ? 5 : 10); j++) {
            Vec3 prev = null;
            boolean arc = (j & 1) == 0;
            double helix = helixGain(arc);
            if (helix <= .001) continue;
            double phase = j * 5.27 + (j % 3 == 1 ? -1 : 1) * clock * 7.2;
            double gain = arc ? ease(-.68, .35, sin(15 * clock + 5.2 * j)) : .82;
            for (int i = 0; i <= 42; i++) {
                double u = i / 42., bell = sin(PI * u);
                double angle = phase + u * (arc ? 6.2 : 4.5);
                double noise = arc ? .038 * sin(i * 1.34 + floor(clock * 24) * 4 + j * .8) : 0;
                double r = .032 + (.056 + charge * (.065 + j * .022) + noise) * bell;
                double h = .36 + .042 * j + .76 * u + noise * bell;
                if (h > min(cut, gate)) break;
                Vec3 q = point(blade, r * cos(angle), h, r * sin(angle));
                if (prev != null) {
                    double alpha = charge * gain * bell * helix;
                    stroke(prev, q, .035, 0xff102a, alpha * .24, false);
                    stroke(prev, q, (arc ? .005 : .013) * bell, arc ? 0xffe4d5 : 0xd40421, alpha, false);
                }
                prev = q;
            }
        }
        if (f.reveal > .001 && f.reveal < .999 && cut <= gate) {
            double fade = sin(PI * f.reveal);
            for (int i = 0; i < (lite ? 24 : 76); i++) {
                double angle = 2.4 * i + clock, u = (clock * 2 + i * .2368) % 1, r = .08 + u * u * .51;
                double x = r * cos(angle), z = r * sin(angle);
                var a = point(blade, x, cut + u * .32, z);
                var b = point(blade, x * 1.21, cut + u * .32 + .041, z * 1.21);
                stroke(a, b, .009, i % 2 == 0 ? 0xffbe39 : 0xffefae, sin(PI * u) * fade, true);
            }
        }
        if (f.front <= 0 || f.release >= 86+net.godwand.enuma.EaView.HOLD_TICKS) return;
        // Feed starts on the mesh tip, then blends onto the server's locked axis.
        Vec3 tip = point(blade, 0, 1.63956, 0);
        if (tip.length() > 40) return;
        double flow = 1 - ease(68+net.godwand.enuma.EaView.HOLD_TICKS, 71+net.godwand.enuma.EaView.HOLD_TICKS, f.release);
        for (int j = 0; j < 7; j++) {
            Vec3 last = tip;
            for (int i = 1; i <= 23; i++) {
                double u = i / 23.;
                double angle = j * 2.4 - .44 * f.release + u * (j % 2 == 0 ? -2.4 : 2.5);
                double s = min(f.front, 7.2), r = u * f.radius(s) * (.24 + .13 * (j % 4)) * flow;
                Vec3 q = tip.lerp(f.at(s, r * cos(angle), r * sin(angle)), u);
                double width = (.018 + .16 * u) * flow;
                double alpha = (1 - u) * flow;
                stroke(last, q, width * 1.85, 0xd30420, .52 * alpha, false);
                stroke(last, q, width, j % 2 == 0 ? 0x270513 : 0xff7264, alpha, false);
                last = q;
            }
        }
    }

    private void canopy(boolean fallback) {
        double gain = (1-ease(228,265,f.raw))*ease(39, 87, f.heldAge) * (1 - ease(3, 28, f.release)) * f.opacity;
        gain *= 1 - ease(22, 88, f.o.length());
        if (gain < .005) return;
        double clock = f.age / 20;
        Vec3 tip = f.o.add(0, 1.73, 0);
        int n = lite ? 5 : 10;
        double scale = min(1., far / 88.);
        for (int j = 0; j < n; j++) {
            double phase = j * 2.4 + clock * (j % 3 == 1 ? -.71 : .91);
            Vec3 last = null;
            for (int i = 0; i <= 65; i++) {
                double u = i / 65., angle = phase + u * 6.1 + .14 * sin(clock * 3.3 + j + u * 14.);
                double r = .41 + (21 + j * 2.8) * u * u * scale;
                double height = (u * 27. + sin(angle * 2.) * u * 1.6) * scale;
                Vec3 q = tip.add(r * cos(angle), height, r * sin(angle));
                if (last != null) {
                    double a = gain * sin(PI * u) * (.60 + .27 * sin(phase + u * 31.));
                    double width = .012 + r * .029;
                    stroke(last, q, width * 2.2, 0x20051e, a * .6, false);
                    stroke(last, q, width, 0xa50928, a, false);
                    stroke(last, q, width * .14, j % 3 == 0 ? 0xffb9a4 : 0xff3323, a, false);
                }
                last = q;
            }
        }
        if (fallback) {
            var stars = new Random(f.cast.seed() ^ 0x31adL);
            for (int i = 0; i < (lite ? 120 : 360); i++) {
                double theta = 2.4 * i + .031 * clock;
                double r = scale * stars.nextDouble() * 56;
                Vec3 q = tip.add(r * cos(theta), scale * (29 + stars.nextDouble() * 24), r * sin(theta));
                stroke(q, q.add(.064 * scale, .123 * scale, 0), .048 * scale, 0xffddba, gain, true);
            }
        }
    }

    private void ribbons() {
        double t = f.release / 20;
        double cutoff = (t-3.53)/.81;
        double fade = 1 - ease(4.3, 5.15, t);
        if (fade <= 0) return;
        int steps = lite ? 80 : 160;
        for (int i = 0; i < (lite ? 12 : 22); i++) {
            Vec3 prev = null;
            for (int j = 0; j <= steps; j++) {
                double s = f.front * pow(j / (double)steps, 1.62);
                double a = i * 2.4 + (i % 2 == 0 ? 1 : -1) * (log1p(s * .08) * 3.3 - 4.2 * t)
                        + .21 * sin(s * .33 + i + t);
                double width = f.radius(s);
                double r = width * (.74 + .32 * sin(i * 33. + s * .077));
                Vec3 q = f.at(s, r * cos(a), r * sin(a));
                if (prev != null) {
                    double alpha = ease(-.12,.03,s/f.cast.length()-cutoff+.04*sin(i+s*.12))*ease(0, 3, s) * (.32 + .68 * ease(-.32, .7, sin(.22 * s - 4 * t + i * 7)))
                            * fade * (1 - ease(.75 * far, far, q.length()));
                    if (f.mine) alpha *= .19 + .81 * ease(-.54, .72, sin(a * 2 + 1.4 * t));
                    stroke(prev, q, width * .114, 0x1f051a, .72 * alpha, false);
                    stroke(prev, q, width * .046, 0xea0a27, .98 * alpha, false);
                    stroke(prev, q, width * .009, 0xffccb6, .71 * alpha, false);
                }
                prev = q;
            }
        }
    }

    private void wake() {
        double t = f.release / 20.;
        for (int i = 0; i < (lite ? 240 : 850); i++) {
            double s = f.cast.length() * pow(random.nextDouble(), 1.43);
            double v = t - .2 - .9 * s / f.cast.length() - .91 * random.nextDouble();
            double lifetime = .75 + random.nextDouble() * 2;
            double angle = random.nextDouble() * PI * 2;
            double rot = (random.nextBoolean() ? 1 : -1) * (.6 + 2 * random.nextDouble());
            double radius = (.36 + .83 * random.nextDouble()) * f.radius(s);
            double size = .013 + .035 * random.nextDouble();
            if (v < 0 || v > lifetime) continue;
            double u = v / lifetime, a = angle + v * rot;
            double r = radius * (.64 + u * 1.3 + 1.15 * ease(3.53+.81*s/f.cast.length(),4.14+.81*s/f.cast.length(),t));
            Vec3 q = f.at(s + v * 9, r * cos(a), r * sin(a));
            Vec3 end = f.at(s + v * 9 + .48, r * cos(a + .083 * rot), r * sin(a + .083 * rot));
            double alpha = sin(PI * u) * f.opacity * (1 - ease(.75 * far, far, q.length()));
            stroke(q, end, size * (1 + .008 * s), i % 3 == 0 ? 0xffe0a1 : 0xff3624, alpha, true);
        }
    }
}
