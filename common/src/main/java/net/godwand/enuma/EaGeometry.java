package net.godwand.enuma;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/** One immutable axis shared by presentation, contact and terrain. Width is the far diameter. */
public record EaGeometry(Vec3 origin, Vec3 direction, double length, double width, long seed) {
    // The 1.1 s leading wave drives contact, excavation and the rendered front.
    public static final int TRAVEL = 22;
    public EaGeometry {
        if (!Double.isFinite(origin.lengthSqr()) || !Double.isFinite(direction.lengthSqr())
                || direction.lengthSqr() < 1e-8 || !(length > 0 && length <= 400)
                || !(width >= 6 && width <= 160)) {
            throw new IllegalArgumentException("Invalid Enuma Elish volume");
        }
        direction = direction.normalize();
    }

    // Fractures extend beyond the damaging core without enlarging its hit box.
    EaGeometry terrainEnvelope() {
        return new EaGeometry(origin,direction,length,Math.min(160,width*1.32),seed);
    }

    public double radius(double s) {
        return 3 + (width * .5 - 3) * Math.min(1, Math.max(0, s / length));
    }

    public double front(int releaseAge) { return front((float)releaseAge); }

    public double front(float releaseAge) {
        return length * Math.max(0, Math.min(TRAVEL, releaseAge - 3)) / TRAVEL;
    }

    public Vec3 point(double s) { return origin.add(direction.scale(s)); }

    public Vec3 right() {
        Vec3 reference = Math.abs(direction.y) > .999 ? new Vec3(0,0,1) : new Vec3(0,1,0);
        return direction.cross(reference).normalize();
    }

    public Vec3 up() { return right().cross(direction); }

    /**
     * Clamp points on the infinite axis to the box. The resulting polyline contains the
     * nearest box point at every attainable axial distance (orthogonal projection with
     * one linear constraint). Its six breakpoints are the crossings of the box planes.
     * This also catches broad faces spanning the cone with every corner outside it.
     */
    boolean intersects(AABB box, double reach) {
        double[] cuts = new double[6];
        int n = addCuts(cuts, 0, box.minX, box.maxX, origin.x, direction.x);
        n = addCuts(cuts, n, box.minY, box.maxY, origin.y, direction.y);
        n = addCuts(cuts, n, box.minZ, box.maxZ, origin.z, direction.z);
        Arrays.sort(cuts, 0, n);
        Vec3 a = nearest(box, cuts[0]);
        for (int i = 1; i < n; i++) {
            Vec3 b = nearest(box, cuts[i]);
            if (crosses(a, b, Math.min(length, reach))) return true;
            a = b;
        }
        return false;
    }

    private static int addCuts(double[] cuts, int i, double min, double max, double origin, double d) {
        if (Math.abs(d) > 1e-12) {
            cuts[i++] = (min - origin) / d;
            cuts[i++] = (max - origin) / d;
        }
        return i;
    }

    private Vec3 nearest(AABB box, double t) {
        return new Vec3(Math.max(box.minX - origin.x, Math.min(box.maxX - origin.x, direction.x * t)),
                Math.max(box.minY - origin.y, Math.min(box.maxY - origin.y, direction.y * t)),
                Math.max(box.minZ - origin.z, Math.min(box.maxZ - origin.z, direction.z * t)));
    }

    // Clip the segment to both end planes, then minimize squared radial clearance.
    private boolean crosses(Vec3 a, Vec3 b, double reach) {
        double s = a.dot(direction), end = b.dot(direction);
        if (end < -1e-9 || s > reach + 1e-9) return false;
        Vec3 delta = b.subtract(a);
        double ds = end - s;
        double low = ds > 0 ? Math.max(0, -s / ds) : 0;
        double high = ds > 0 ? Math.min(1, (reach - s) / ds) : 1;
        if (low > high + 1e-9) return false;
        double slope = (width * .5 - 3) / length;
        double r = 3 + slope * s, dr = slope * ds;
        double c = a.lengthSqr() - s*s - r*r;
        double linear = a.dot(delta) - s*ds - r*dr;
        double quadratic = delta.lengthSqr() - ds*ds - dr*dr;
        if (c + low * (2*linear + low * quadratic) <= 1e-8 ||
                c + high * (2*linear + high * quadratic) <= 1e-8) return true;
        if (quadratic <= 0) return false;
        double t = -linear / quadratic;
        return t > low && t < high && c + linear*t <= 1e-8;
    }
}
