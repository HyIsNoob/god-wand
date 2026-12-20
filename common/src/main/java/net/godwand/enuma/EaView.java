package net.godwand.enuma;

import net.minecraft.world.phys.Vec3;

/** Immutable render snapshot. A negative release or cancel age means no such edge yet. */
public record EaView(int ownerId, long seed, Vec3 origin, Vec3 direction, int length, int width,
                     float age, float releaseAge, float cancelAge, Vec3 pedestal) {
    public EaView(int ownerId,long seed,Vec3 origin,Vec3 direction,int length,int width,
                  float age,float releaseAge,float cancelAge) {
        this(ownerId,seed,origin,direction,length,width,age,releaseAge,cancelAge,origin);
    }
    // Stretch only the aftermath, with matching server descent and client camera.
    // Ramp playback speed down and back up over four ticks on either side.
    public static double visualAge(double storm) {
        double start=HOLD_TICKS+93, duration=20+EaClock.RECOVERY;
        double t=storm-start;
        if(t<=0) return storm;
        if(t>=duration) return storm-EaClock.RECOVERY;
        double area=t<4 ? t*t/8 : t>duration-4
                ? duration-4-(duration-t)*(duration-t)/8 : t-2;
        return storm-EaClock.RECOVERY*area/(duration-4);
    }

    public static final int READY_TICKS = EaClock.READY;
    public static final int THRUST_TICKS = EaClock.WINDUP;
    public static final int HOLD_TICKS = EaClock.HOLD;
}
