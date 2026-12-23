package net.godwand.enuma;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** One cursor per travelling tick. The trench opens from the axis outward, so a slow server leaves a narrower round one. */
final class EaTerrainPlan {
    @FunctionalInterface interface Visitor {
        boolean carve(int x, int y, int z);
    }

    private final EaGeometry geo;
    private final List<Slice> slices = new ArrayList<>(EaGeometry.TRAVEL);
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
        while (opened < Math.min(age - 3, EaGeometry.TRAVEL)) slices.add(new Slice(geo, ++opened));
        while (!slices.isEmpty() && checks > 0 && writes > 0 && System.nanoTime() < deadline) {
            // The least excavated slice goes first, the newest of equals: the front always breaks ground.
            var slice = slices.get(slices.size()-1);
            for (int i = slices.size()-2; i >= 0; i--) if (slices.get(i).progress() < slice.progress()) slice = slices.get(i);
            int count = Math.min(checks, 256);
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
            if (slice.finished) slices.remove(slice);
        }
    }

    /**
     * Project a slice onto the two coordinates perpendicular to the dominant grid axis.
     * Expand in shells of equal distance to the beam. On each grid line the axial interval determines a short
     * range of integer cells, even at a steep angle. Only the first slice owns s=0.
     */
    private final class Slice {
        final EaGeometry geo;
        final int major, centreI, centreJ, extent;
        final double low, high, oi, oj, ok, di, dj, dk;
        // Squared distance to the beam of the column (u,v): a*u*u + 2*b*u*v + c*v*v.
        final double a, b, c, weight;
        int u, v, k, lastK = -1;
        int shell, outer, inner;
        boolean finished;

        Slice(EaGeometry geo, int index) {
            this.geo = geo;
            Vec3 d = geo.direction();
            major = Math.abs(d.x) >= Math.max(Math.abs(d.y),Math.abs(d.z)) ? 0
                    : Math.abs(d.y) >= Math.abs(d.z) ? 1 : 2;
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
            double cross = di*di + dj*dj;
            extent = (int)Math.ceil(radius(high) + (high-low)*.5*Math.sqrt(cross)/Math.abs(dk) + 1.8);
            a = 1 + di*di/(dk*dk);
            b = di*dj/(dk*dk);
            c = 1 + dj*dj/(dk*dk);
            // The part beside the caster is small and seen up close. Finish it ahead of the far end.
            weight = Math.min(1,.45 + 1.1*mid/geo.length());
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

        double progress() { return weight * shell / extent; }

        /** Last column of row v within r of the beam. {@code side} is -1 or 1. */
        private int edge(double r, int side) {
            double root = b*b*v*v - a*(c*v*v - r*r);
            // An empty row spans nothing on either side.
            if (root < 0) return side > 0 ? Integer.MIN_VALUE/2 : Integer.MAX_VALUE/2;
            double u = (-b*v + side*Math.sqrt(root))/a;
            return (int)(side > 0 ? Math.floor(u) : Math.ceil(u));
        }

        // Each shell owns exactly the columns the previous one left out.
        private boolean nextColumn() {
            u++;
            while (true) {
                if (u == inner) u = edge(shell-1,1) + 1;
                if (u <= outer) return true;
                if (++v > shell) {
                    if (++shell > extent) {
                        finished = true;
                        return false;
                    }
                    v = -shell;
                }
                outer = edge(shell,1);
                inner = edge(shell-1,-1);
                u = edge(shell,-1);
            }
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
