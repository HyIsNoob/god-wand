package net.godwand.enuma;

import net.minecraft.world.phys.Vec3;

/** Immutable render snapshot. A negative release or cancel age means no such edge yet. Ages advance by {@code rate} until the next one. */
public record EaView(int ownerId, long seed, Vec3 origin, Vec3 direction, int length, int width,
                     float age, float releaseAge, float cancelAge, Vec3 pedestal, float rate) {
    public EaView(int ownerId,long seed,Vec3 origin,Vec3 direction,int length,int width,
                  float age,float releaseAge,float cancelAge,Vec3 pedestal) {
        this(ownerId,seed,origin,direction,length,width,age,releaseAge,cancelAge,pedestal,1);
    }
    public EaView(int ownerId,long seed,Vec3 origin,Vec3 direction,int length,int width,
                  float age,float releaseAge,float cancelAge) {
        this(ownerId,seed,origin,direction,length,width,age,releaseAge,cancelAge,origin);
    }
    /** Until the shot the storm hangs on the caster. Draw it at this frame's eye, not at the last tick's. */
    public EaView at(Vec3 eye, Vec3 look) {
        return releaseAge >= 0 ? this
                : new EaView(ownerId,seed,eye,look,length,width,age,releaseAge,cancelAge,pedestal,rate);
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

    /** While the storm sky replaces the vanilla one: Charge (heldAge 26) to T = 5.7 in godwand_enuma.fsh. */
    public boolean coversSky() {
        float drawn = age - Math.max(0, releaseAge) - Math.max(0, cancelAge);
        return drawn >= SKY_TICKS && (releaseAge < 0 || visualAge(releaseAge - THRUST_TICKS) < 114 + HOLD_TICKS);
    }

    static final int SKY_TICKS = 131;
    public static final int READY_TICKS = EaClock.READY;
    public static final int THRUST_TICKS = EaClock.WINDUP;
    public static final int HOLD_TICKS = EaClock.HOLD;
    public static final int END_TICKS = EaClock.WINDUP + EaClock.FINISH;
}
