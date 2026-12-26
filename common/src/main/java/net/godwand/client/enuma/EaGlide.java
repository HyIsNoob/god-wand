package net.godwand.client.enuma;

import net.godwand.enuma.EaServer;
import net.godwand.enuma.EaView;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.function.DoubleSupplier;

/** The server lifts the caster with one teleport per tick, which vanilla does not interpolate.
 *  Ease between those positions on the camera clock instead, a little longer than the server takes to send the next. */
public final class EaGlide {
    private Vec3 from, to;
    private double since, near, floor, room = -1, span = 1.5, pace = 1;

    /** The drawn feet of a caster. Follow the lift on the client's clock and ease only what the server adds to it. */
    public Vec3 follow(Entity e, EaView v, float partial, double clock) {
        if (v.cancelAge() >= 0) return e.getPosition(partial);
        pace = Mth.clamp(v.rate(), .2, 1);
        return at(e.position(), v.age() + partial*v.rate(), () -> room(e), clock);
    }

    public Vec3 at(Vec3 now, double age, DoubleSupplier ceiling, double clock) {
        if (age < 180) {
            room = -1;
            return at(now, clock);
        }
        if (room < 0) {
            floor = now.y;
            room = ceiling.getAsDouble();
        }
        // A busy server lifts late, then catches up. Neither shows while it stays this close to the curve.
        double done = Mth.clamp(now.y - floor, lift(age - 20), lift(age + 6));
        return at(now.add(0, -done, 0), clock).add(0, lift(age), 0);
    }

    private double lift(double age) { return Math.min(room, EaServer.lift(age)); }

    /** The server stops lifting under the first ceiling. */
    private static double room(Entity e) {
        double low = 0, high = 5;
        if (e.level().noCollision(e, e.getBoundingBox().expandTowards(0, high, 0))) return high;
        for (int i = 0; i < 10; i++) {
            double mid = (low + high) / 2;
            if (e.level().noCollision(e, e.getBoundingBox().expandTowards(0, mid, 0))) low = mid; else high = mid;
        }
        return low;
    }

    public Vec3 at(Vec3 now, double clock) {
        boolean jump = to != null && now.distanceToSqr(to) > 4;
        // A boss dragged the caster and the server is about to put them back. Showing it would flash one frame.
        if (jump && clock >= near && clock - near < 4 && !EaServer.gone(now, to)) return shown(clock);
        near = clock;
        if (to == null || clock < since - 1 || jump) { from = to = now; since = clock; }
        else if (!now.equals(to)) { from = shown(clock); to = now; since = clock; span = 1.5 / pace; }
        return shown(clock);
    }

    private Vec3 shown(double clock) { return from.lerp(to, Mth.clamp((clock - since) / span, 0, 1)); }

    /** The previous-tick coordinate that makes vanilla's own lerp land on the shown one. */
    public static double previous(double now, double shown, float partial) {
        // The clock moves in steps of 1/50 tick, so one frame in fifty sits a rounding error short of 1.
        // Clamping there drew that frame at the unsmoothed position.
        return partial < 1 ? now - (now - shown) / (1 - partial) : now;
    }
}
