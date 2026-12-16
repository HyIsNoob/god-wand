package net.godwand.neoforge.voidsky;

import net.godwand.skill.BlueRedRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Identical contact plane for the server spring, throw and local prediction. */
public final class HorizonBlue {
    static final int FLOOR_Y = 64;
    private static final double MIN_Y = FLOOR_Y + BlueRedRules.BLUE_RADIUS;

    private HorizonBlue() {}

    public static Vec3 aim(Level level, Vec3 target) {
        return level.dimension() == HorizonRoom.KEY ? position(target) : target;
    }

    public static Vec3 position(Vec3 point) {
        return point.y < MIN_Y ? new Vec3(point.x, MIN_Y, point.z) : point;
    }

    public static Vec3 velocity(Vec3 point, Vec3 velocity) {
        return point.y <= MIN_Y && velocity.y < 0 ? new Vec3(velocity.x, 0, velocity.z) : velocity;
    }
}
