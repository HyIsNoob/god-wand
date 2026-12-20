package net.godwand.enuma;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** One cursor per travelling tick. A slow server sacrifices unfinished edges at collapse. */
final class EaTerrainPlan {
    @FunctionalInterface interface Visitor {
        boolean carve(int x, int y, int z);
    }

    private final EaGeometry geo;
    private final ArrayDeque<Slice> slices = new ArrayDeque<>(EaGeometry.TRAVEL);
    private int opened;
    private boolean stopped;
    private long probes, written;

    private final boolean fracture;
    EaTerrainPlan(EaGeometry geo) { this(geo,false); }
    EaTerrainPlan(EaGeometry geo, boolean fracture) {
        this.geo = geo;
        this.fracture = fracture;
    }

    // Flare out quickly near the caster, easing into the configured far rim.
    // Monotone so the high plane remains a conservative bound for each slice.
    private double radius(double s) {
        double r=geo.radius(s);
        if (!fracture) return r;
        double t=Math.min(1,Math.max(0,s/geo.length()));
        return r + (geo.width()*.5-3)*.72*t*(1-t);
    }
    long probes() { return probes; }
    long written() { return written; }
    int pending() { return slices.size(); }

    void tick(int age, boolean enabled, int checks, int writes, long deadline, Visitor visitor) {
        if (stopped) return;
        if (!enabled || age >= EaClock.COLLAPSE) {
            stopped = true;
            slices.clear();
            return;
        }
        while (opened < Math.min(age - 3, EaGeometry.TRAVEL)) slices.addFirst(new Slice(geo, ++opened));
        while (!slices.isEmpty() && checks > 0 && writes > 0 && System.nanoTime() < deadline) {
            var slice = slices.removeFirst();
            int count = Math.min(checks, slice.spine ? 1024 : 256);
            while (count-- > 0 && writes > 0 && !slice.finished) {
                // Yield before advancing k. Never skip the rest of a column because
                // its first protection callback exhausted the tick budget.
                if (System.nanoTime() >= deadline) break;
                checks--;
                probes++;
                if (slice.advance(visitor)) {
                    writes--;
                    written++;
                }
            }
            if (!slice.finished) slices.addLast(slice);
        }
    }

    /**
     * Project a slice onto the two coordinates perpendicular to the dominant grid axis.
     * Expand in rings from its centre. On each grid line the axial interval determines a short
     * range of integer cells, even at a steep angle. Only the first slice owns s=0.
     */
    private final class Slice {
        final EaGeometry geo;
        final int major, centreI, centreJ, extent;
        final double low, high, oi, oj, ok, di, dj, dk;
        int u, v, k, lastK = -1;
        int ring, cell, perimeter, rows, halfWidth, previousWidth;
        final boolean horizontal;
        boolean finished, spine;
        int depth, stripe;

        Slice(EaGeometry geo, int index) {
            this.geo = geo;
            Vec3 d = geo.direction();
            major = Math.abs(d.x) >= Math.max(Math.abs(d.y),Math.abs(d.z)) ? 0
                    : Math.abs(d.y) >= Math.abs(d.z) ? 1 : 2;
            horizontal = Math.abs(d.y) < .4;
            spine = horizontal;
            var o = geo.origin();
            oi = coord(o, major+1);
            oj = coord(o, major+2);
            ok = coord(o, major);
            di = coord(d, major+1);
            dj = coord(d, major+2);
            dk = coord(d, major);
            low = geo.front(index+2);
            high = geo.front(index+3);
            double mid = (low + high) * .5;
            centreI = (int)Math.floor(oi + mid * di);
            centreJ = (int)Math.floor(oj + mid * dj);
            extent = (int)Math.ceil(radius(high) + (high-low)*.5);
            column();
        }

        static double coord(Vec3 a, int axis) { return axis%3 == 0 ? a.x : axis%3 == 1 ? a.y : a.z; }

        void column() {
            double partial = (centreI + u + .5 - oi)*di + (centreJ + v + .5 - oj)*dj;
            double a = ok - .5 + (low - partial)/dk;
            double b = ok - .5 + (high - partial)/dk;
            k = (int)Math.ceil(Math.min(a,b)-1e-8);
            lastK = (int)Math.floor(Math.max(a,b)+1e-8);
        }

        // Drill a narrow vertical fracture through each fresh ground contact first.
        // Continue in rings, skipping the stripe. Never project below the actual cone.
        private boolean nextColumn() {
            if (spine) {
                if (++depth > extent) {
                    depth = 0;
                    stripe++;
                }
                if (stripe < 5) {
                    int lateral = (stripe & 1) == 0 ? -stripe / 2 : (stripe + 1) / 2;
                    u = major == 0 ? -depth : lateral;
                    v = major == 0 ? lateral : -depth;
                    return true;
                }
                spine = false;
                u = v = 0;
            }
            // Sweep the two new rows, then the side strips between them. On a
            // shallow cast, widen the fracture ahead of excavating the walls.
            // Each ring owns exactly the rectangle added to the previous one.
            do {
                if (cell == perimeter) {
                    if (++ring > extent) {
                        finished = true;
                        return false;
                    }
                    previousWidth = halfWidth;
                    halfWidth = Math.min(extent, ring * (horizontal ? 3 : 1));
                    rows = 2 * (2 * halfWidth + 1);
                    perimeter = rows + 2 * (2 * ring - 1) * (halfWidth - previousWidth);
                    cell = 0;
                }
                int lateral, vertical;
                if (cell < rows) {
                    int offset = cell / 2;
                    lateral = (offset & 1) == 0 ? -offset / 2 : (offset + 1) / 2;
                    vertical = (cell & 1) == 0 ? -ring : ring;
                } else {
                    int offset = (cell - rows) / 2;
                    int side = previousWidth + 1 + offset / (2 * ring - 1);
                    lateral = (cell & 1) == 0 ? side : -side;
                    vertical = offset % (2 * ring - 1) - ring + 1;
                }
                cell++;
                if (horizontal && vertical <= 0 && Math.abs(lateral) <= 2) continue;
                u = major == 0 ? vertical : lateral;
                v = major == 0 ? lateral : vertical;
                return true;
            } while (true);
        }

        boolean advance(Visitor visitor) {
            if (k > lastK) {
                if (!nextColumn()) return false;
                column();
                if (k > lastK) return false;
            }
            int i = centreI + u, j = centreJ + v, h = k++;
            double a = i+.5-oi, b = j+.5-oj, c = h+.5-ok;
            double s = a*di + b*dj + c*dk;
            if (s > high || (low == 0 ? s < 0 : s <= low)) return false;
            double radius = radius(s);
            double distSq = a*a + b*b + c*c - s*s;
            if (distSq > radius*radius) return false;
            int x = major == 0 ? h : major == 1 ? j : i;
            int y = major == 0 ? i : major == 1 ? h : j;
            int z = major == 0 ? j : major == 1 ? i : h;
            if (distSq > .86*.86*radius*radius) {
                // Chip away the rim in coherent patches without expanding the hit volume.
                long hash = geo.seed() ^ (x >> 2)*73428767L ^ (y >> 2)*912931L ^ (z >> 2)*19349663L;
                hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
                radius *= .86 + .14 * (hash >>> 56) / 255d;
                if (distSq > radius*radius) return false;
            }
            return visitor.carve(x,y,z);
        }
    }
}
