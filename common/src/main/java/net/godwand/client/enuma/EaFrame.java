package net.godwand.client.enuma;

import net.godwand.enuma.EaView;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;

/** Immutable interpolation and orthonormal storm frame, relative to the current camera. */
public final class EaFrame {
    public final EaView cast;
    public final Vec3 o, x, y, z, gate;
    public final double raw, windup, age, release, cancel, heldAge, front, reveal, power, rise, swing, lower, kick, opacity;
    public final boolean mine;
    public final double distance;

    public EaFrame(EaView v, float partial, Vec3 camera, boolean mine) {
        this(v, partial, camera, mine, null);
    }

    /** With a camera-relative blade tip, the beam leaves the blade and still ends on the server's line. */
    public EaFrame(EaView v, float partial, Vec3 camera, boolean mine, Vec3 tip) {
        cast = v;
        partial *= v.rate();
        this.mine = mine;
        double elapsed=v.releaseAge()<0 ? -1 : v.releaseAge()+partial;
        release=elapsed<EaView.THRUST_TICKS ? -1 : EaView.visualAge(elapsed-EaView.THRUST_TICKS);
        cancel=v.cancelAge()<0 ? -1 : v.cancelAge()+partial;
        // Pose keys use a 280-unit score and a 20-unit thrust. The front,
        // recoil and server effects use real storm ticks after that thrust.
        // Spend the extra six ticks on recall. Match the original speed and
        // position at key 12, before the cut to the forward swing.
        double swingStart=EaView.THRUST_TICKS-8*.85;
        double u=min(1.,max(0.,elapsed/swingStart));
        double recall=12*u+(swingStart/.85-12)*u*u*(u-1);
        windup=elapsed<0 ? -1 : elapsed<swingStart ? recall :
                release>=0 ? 20+release : 12+(elapsed-swingStart)/.85;
        double draw=v.age()+partial-max(0,cancel)-max(0,elapsed);
        raw=min(draw,EaView.READY_TICKS)*280/EaView.READY_TICKS+max(0,draw-EaView.READY_TICKS);
        // Map the longer prologue onto the blade's authored rotation curve.
        heldAge = raw<85 ? raw*18/85 : raw<140 ? 18+(raw-85)*26/55 :
                raw<180 ? 44+(raw-140)*17/40 : raw<280 ? 61+(raw-180)*.39 : raw-180;
        // Hit-stop: effect time holds at blade contact (see EaMotion.CONTACT/RESUME) and
        // stays that far behind afterwards, so nothing jumps when it lets go.
        double stop = windup<EaMotion.CONTACT ? 0 : min(windup,EaMotion.RESUME)-EaMotion.CONTACT;
        age = heldAge+max(0,cancel)+max(0,release)+min(20,max(0,windup))-stop;
        opacity = (1-ease(0,11,cancel))*(1-ease(102+EaView.HOLD_TICKS,120+EaView.HOLD_TICKS,release));
        reveal = ease(22,48,raw)*(1-ease(104+EaView.HOLD_TICKS,118+EaView.HOLD_TICKS,release))*(1-ease(1,11,cancel));
        power = ease(86,234,raw)*(1-ease(0,10,cancel));
        rise = ease(140,180,raw);
        swing = EaMotion.WRIST.at(windup);
        lower = ease(102+EaView.HOLD_TICKS,118+EaView.HOLD_TICKS,release);
        kick = EaMotion.recoil(release-4);
        front = Timing.front(v.length(), release);
        gate=v.pedestal().subtract(camera);
        Vec3 eye = v.origin().subtract(camera), aim = v.direction().normalize();
        o = tip == null ? eye : eye.lerp(tip, swing * (1 - lower));
        z = tip == null ? aim : eye.add(aim.scale(v.length())).subtract(o).normalize();
        Vec3 reference = abs(z.y) > .999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        x = reference.cross(z).normalize();
        y = z.cross(x);
        distance = o.add(z.scale(min(front, max(0, -o.dot(z))))).length();
    }

    public Matrix4f basis() {
        return new Matrix4f().set(
                (float)x.x, (float)x.y, (float)x.z, 0,
                (float)y.x, (float)y.y, (float)y.z, 0,
                (float)z.x, (float)z.y, (float)z.z, 0,
                0, 0, 0, 1);
    }

    public double radius(double s) {
        return min(.45 + .49 * s, 3 + (.5 * cast.width() - 3) * s / cast.length());
    }

    Vec3 at(double s, double u, double v) {
        return o.add(z.scale(s)).add(x.scale(u)).add(y.scale(v));
    }
}
