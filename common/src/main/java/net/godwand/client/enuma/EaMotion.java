package net.godwand.client.enuma;

/** Cubic Hermite keys in animation time. Slopes are in value per unit time.
 * Sampling does not depend on frame rate or on the previous camera pose. */
public final class EaMotion {
    private EaMotion() {}
    /** Height of the grip above the gate while the sword is drawn out of it. */
    public static double hilt(double a) {
        return -.37 + 1.45 * Timing.ease(23, 49, a) - .066 * Timing.ease(74, 84, a) + .80 * Timing.ease(84, 97, a);
    }
    public static final class Curve {
        private final double[] keys;
        private Curve(double... keys) {
            if (keys.length<6 || keys.length%3!=0) throw new IllegalArgumentException();
            for(int i=3;i<keys.length;i+=3) if(keys[i]<=keys[i-3]) throw new IllegalArgumentException();
            this.keys=keys;
        }
        public double at(double t) {
            if(t<=keys[0]) return keys[1];
            for(int i=3;i<keys.length;i+=3) {
                if(t>keys[i]) continue;
                double span=keys[i]-keys[i-3], u=(t-keys[i-3])/span, v=1-u;
                return keys[i-2]*v*v*(1+2*u)+keys[i+1]*u*u*(1+2*v)
                    +span*u*v*(v*keys[i-1]-u*keys[i+2]);
            }
            return keys[keys.length-2];
        }
    }
    public static final Curve STEP=new Curve(39,0,0, 46,.18,.043, 52,.49,.018, 59,.73,.052, 67,1,0);
    public static final Curve LOAD=new Curve(64,0,0, 75,.61,.034, 84,1,0, 89,.28,-.21, 93,-.16,0, 103,0,0);
    public static final Curve LIFT=new Curve(140,0,0, 148,.08,.025, 161,.84,.03, 174,1,0);
    // Seat the shoulder, lower the arm, then lock the blade on the aim ray.
    // Keep the release edge fixed to the server's existing thrust timing.
    public static final double CONTACT=17.45, RESUME=19.7;
    public static final Curve ARM=new Curve(0,0,0, 8,-.035,0, 11.9,.12,.088,
            15.6,.915,.117, 17.1,1,0);
    public static final Curve WRIST=new Curve(0,0,0, 9,-.054,0, 12,.035,.062,
            15.9,.87,.162, CONTACT,1,0);
    public static double spring(double t,double decay,double frequency) {
        return t<=0 ? 0 : Math.exp(-decay*t)*Math.sin(frequency*t);
    }
    public static double recoil(double t) {
        return spring(t,.205,.81)+.39*spring(t-4.9,.29,1.17)+.21*spring(t-10,.25,.72);
    }
}
