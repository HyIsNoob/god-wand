package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * (owner, 2026-12-09: "làm chậm thời gian hoặc thậm chí là time stop bên trong lãnh địa") once the domain's dome has closed over it,
 * everything under it but players runs on a slowed clock: it moves only on the ticks that clock lets through, none at all at a stop.
 * The server and every client count the same ticks from the same game time, so they agree without packets; between two of its ticks a
 * held thing is drawn part of the way along its last one, so slow time stays smooth.
 */
public final class IceTimeDome {
    /** Ticks after the cutscene for the dome to rise and close; time is held from then until the domain ends. */
    public static final int DOME_RISE = 40;

    private IceTimeDome() {}

    /** How fast time runs under the dome: 0 stopped .. 1 normal (config, Server tab). */
    public static double scale() {
        return Math.max(0.0, Math.min(1.0, GodWandConfig.SERVER.iceTimeScale));
    }

    /** The game time a dome cast at {@code startedAt} closes. */
    public static long closedAt(long startedAt) {
        return startedAt + IceDomainSequence.CUTSCENE_TICKS + DOME_RISE;
    }

    /** Players, and whatever carries one, keep their own time. */
    public static boolean exempt(Entity e) {
        return e instanceof Player || e.hasPassenger(p -> p instanceof Player);
    }

    public static boolean inside(Vec3 site, double radius, Vec3 p) {
        return p.distanceToSqr(site) < radius * radius;
    }

    /** Whether something under a dome closed at {@code closed} moves on game tick {@code now} at speed {@code s}. */
    public static boolean due(long closed, long now, double s) {
        if (s >= 1.0) return true;
        if (s <= 0.0) return false;
        long k = now - closed;
        return Math.floor(k * s) > Math.floor((k - 1) * s);
    }

    /** How far along its last tick something held is drawn at {@code now + partial}: 0 at the tick it moved, 1 just before the next. */
    public static float partial(long closed, long now, float partial, double s) {
        if (s >= 1.0) return partial;
        long k = now - closed;
        double f = (k + partial) * s - Math.floor(k * s);
        return (float) Math.max(0.0, Math.min(1.0, f));
    }
}
