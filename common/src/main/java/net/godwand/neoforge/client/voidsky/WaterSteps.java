package net.godwand.neoforge.client.voidsky;

import net.minecraft.world.phys.Vec3;

/** Track contacts in arena coordinates so a passing wave stays where the foot landed. */
final class WaterSteps {
    static final int COUNT = 12;
    static final float LIFE = 34;
    record Contact(float x, float z, float tick, float strength) {}
    private final Contact[] contacts = new Contact[COUNT];
    private int cursor, side = 1;
    private Vec3 previous;
    private int owner;
    private float last, lastMotion = -100, nextRest;
    private double distance;
    private boolean grounded;

    void update(int caster, Vec3 feet, boolean touching, float tick) {
        if (owner != caster || previous == null || tick < last || tick - last > 8
                || previous.distanceToSqr(feet) > 16) {
            java.util.Arrays.fill(contacts, null);
            owner = caster;
            previous = feet;
            last = tick;
            lastMotion = tick - 100;
            nextRest = tick;
            cursor = 0;
            if (touching) rest(feet, tick);
            grounded = touching;
            distance = 0;
            side = 1;
            return;
        }
        if (last == tick) return;
        double dx = feet.x - previous.x, dz = feet.z - previous.z;
        double travel = Math.hypot(dx, dz);
        if (!touching) {
            distance = 0;
        } else if (!grounded) {
            add(feet.x, feet.z, tick, 1.28f);
            lastMotion = tick;
        } else if (travel > .008 * (tick - last)) {
            if (last - lastMotion > 4) distance = .64;
            lastMotion = tick;
            double stride = 1.06;
            double span = stride - distance;
            while (span <= travel) {
                double u = span / travel;
                double offset = side * .145 / travel;
                add(previous.x + dx*u - dz*offset, previous.z + dz*u + dx*offset,
                        last + (tick-last)*(float)u, (float)Math.min(1.15, .62 + 1.75*travel/(tick-last)));
                side = -side;
                span += stride;
            }
            distance = (distance + travel) % stride;
        }
        if (touching && tick-lastMotion > 8 && tick >= nextRest) rest(feet, tick);
        grounded = touching;
        previous = feet;
        last = tick;
    }

    // A resting pulse is also a world contact. Walking stops new pulses only.
    private void rest(Vec3 feet, float tick) {
        add(feet.x, feet.z, tick, .68f);
        nextRest = tick + 13f + 1.5f*(float)Math.sin(tick*.33);
    }

    private void add(double x, double z, float tick, float strength) {
        // At exceptional speeds skip an emission instead of cutting off a live front.
        if (contacts[cursor] != null && tick-contacts[cursor].tick < LIFE) return;
        contacts[cursor] = new Contact((float)x, (float)z, tick, strength);
        cursor = (cursor + 1) % COUNT;
    }

    Contact recent(int i) {
        var c = contacts[(cursor + COUNT - 1 - i) % COUNT];
        return c != null && last - c.tick < LIFE ? c : null;
    }
}
