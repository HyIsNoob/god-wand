package net.godwand.client.enuma;

import net.minecraft.world.phys.Vec3;

/** The server lifts the caster with one teleport per tick, which vanilla does not interpolate.
 *  Ease between those positions over one tick of the camera clock instead. */
public final class EaGlide {
    private Vec3 from, to;
    private double since;

    public Vec3 at(Vec3 now, double clock) {
        if (to == null || clock < since || now.distanceToSqr(to) > 4) { from = to = now; since = clock; }
        else if (!now.equals(to)) { from = shown(clock); to = now; since = clock; }
        return shown(clock);
    }

    private Vec3 shown(double clock) { return from.lerp(to, Math.min(1, clock - since)); }

    /** The previous-tick coordinate that makes vanilla's own lerp land on the shown one. */
    public static double previous(double now, double shown, float partial) {
        // The clock moves in steps of 1/50 tick, so one frame in fifty sits a rounding error short of 1.
        // Clamping there drew that frame at the unsmoothed position.
        return partial < 1 ? now - (now - shown) / (1 - partial) : now;
    }
}
