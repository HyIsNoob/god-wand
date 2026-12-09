package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * (owner, 2026-12-09: "làm chậm thời gian hoặc thậm chí là time stop bên trong lãnh địa") once the domain's dome has come down over it,
 * everything under it but players runs on a slowed clock: it moves only on the ticks that clock lets through, none at all at a stop.
 * The server and every client count the same ticks from the same game time, so they agree without packets; between two of its ticks a
 * held thing is drawn part of the way along its last one, so slow time stays smooth.
 */
public final class IceTimeDome {
    private IceTimeDome() {}

    /** The speeds the slider steps through (owner, 2026-12-09: "theo mốc kiểu timestop, normal, 0.33"): stop, 1/4, 1/3, 1/2, normal. */
    public static final float[] PRESETS = {0f, 0.25f, 1f / 3f, 0.5f, 1f};

    public static float snap(float v) {
        float best = PRESETS[0];
        for (float p : PRESETS) if (Math.abs(p - v) < Math.abs(best - v)) best = p;
        return best;
    }

    /** How fast time runs under the dome: 0 stopped .. 1 normal (config, Server tab), snapped to a preset. */
    public static double scale() {
        return snap(GodWandConfig.SERVER.iceTimeScale);
    }

    /** Game ticks per held thing's tick: 1 normal, 0 stopped, else 2..4 - a whole number, so every held thing moves on the same beat. */
    private static int period(double s) {
        return s >= 0.99 ? 1 : s <= 0.01 ? 0 : (int) Math.round(1.0 / s);
    }

    /** The game time a dome cast at {@code startedAt} closes. */
    public static long closedAt(long startedAt) {
        return startedAt + IceDomainSequence.CURTAIN_END;
    }

    /** Players, and whatever carries one, keep their own time. */
    public static boolean exempt(Entity e) {
        return e instanceof Player || e.hasPassenger(p -> p instanceof Player);
    }

    /** Under the dome as drawn: the bowl above the cast site's level, and straight down from its rim below it (its skirt to the ground). */
    public static boolean inside(Vec3 site, double radius, Vec3 p) {
        double dx = p.x - site.x, dz = p.z - site.z, dy = Math.max(0.0, p.y - site.y);
        return dx * dx + dy * dy + dz * dz < radius * radius;
    }

    /** Whether something under a dome closed at {@code closed} moves on game tick {@code now} at speed {@code s}. */
    public static boolean due(long closed, long now, double s) {
        int n = period(s);
        return n == 1 || n > 1 && Math.floorMod(now - closed, n) == 0;
    }

    /** How far along its last tick something held is drawn at {@code now + partial}: 0 at the tick it moved, 1 just before the next. */
    public static float partial(long closed, long now, float partial, double s) {
        int n = period(s);
        if (n == 1) return partial;
        if (n == 0) return 1f;
        return (Math.floorMod(now - closed, n) + partial) / n;
    }
}
