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

    /** How fast time runs under the dome: 0 stopped .. 1 normal (config, Server tab). */
    public static double scale() {
        return Math.max(0.0, Math.min(1.0, GodWandConfig.SERVER.iceTimeScale));
    }

    /**
     * (owner, 2026-12-10: slowed time stuttered, "không mượt như sandeviscraft") slowed time is the Sandevistan way: everything still
     * ticks, but moves {@code factor} as far each tick (and projectiles fly at {@code factor} of their speed); only a full stop skips ticks.
     * 1 outside a dome, for players, or with time running normally.
     */
    public static double factor(Entity e) {
        if (exempt(e)) return 1.0;
        return e.level().isClientSide ? net.godwand.client.IceDomainCinematic.timeFactor(e) : IceDomainManager.timeFactor(e);
    }

    /** Preserve the gravity computed by the projectile and other mods. Full stops skip the tick. */
    public static float throwableGravity(float gravity, double factor) {
        if (!(factor > 0 && factor < 1)) return gravity;
        double speed = Math.max(.02, factor);
        return (float) (gravity * speed * speed);
    }

    /** A projectile's own record of the speed it flew at before slowed time took it, and the factor applied (mixin side). */
    public interface Paced {
        void godwand$pace();

        /** Its own speed back for the moment it hits something (an arrow's damage is its speed). */
        void godwand$restore();

        /** Syncs the applied factor when the client receives server-scaled spawn or motion packets. */
        void godwand$syncApplied();
    }

    /** The game time a dome cast at {@code startedAt} closes. */
    public static long closedAt(long startedAt) {
        return startedAt + IceDomainSequence.CURTAIN_END;
    }

    /**
     * The casters, and whatever carries one, keep their own time; so does a creature dying (owner, 2026-12-10: it lay there till the stop
     * ended). (owner, 2026-12-10: "player nữa nhé, cũng bị chậm bị xoay chậm") other players are slowed like everything else,
     * but for an active Ultra Instinct.
     */
    public static boolean exempt(Entity e) {
        return caster(e) || instinct(e) || e.hasPassenger(IceTimeDome::caster)
                || e instanceof net.minecraft.world.entity.LivingEntity l && l.isDeadOrDying();
    }

    /** (owner, 2026-12-26: "Miễn luôn") an active Ultra Instinct keeps its own time too, unless the server lets players hit it. */
    private static boolean instinct(Entity e) {
        return e instanceof Player && GodWandConfig.SERVER.instinctDodgePlayers
                && (e.level().isClientSide() ? net.godwand.neoforge.client.crimson.KiClient.evading(e) : KiServer.evading(e));
    }

    private static boolean caster(Entity e) {
        if (e == null) return false;
        return e.level().isClientSide ? net.godwand.client.IceDomainCinematic.lit(e.getId()) : IceDomainManager.casting(e.getUUID());
    }

    /** Under the dome as drawn: the bowl above the cast site's level, and straight down from its rim below it (its skirt to the ground). */
    public static boolean inside(Vec3 site, double radius, Vec3 p) {
        double dx = p.x - site.x, dz = p.z - site.z, dy = Math.max(0.0, p.y - site.y);
        return dx * dx + dy * dy + dz * dz < radius * radius;
    }

    /** Whether something under a dome closed at {@code closed} is held still on game tick {@code now}: only when time is stopped. */
    public static boolean due(long closed, long now, double s) {
        return s > 0.0;
    }

    /** At a full stop a held thing is drawn where it stands. */
    public static float partial(long closed, long now, float partial, double s) {
        return s > 0.0 ? partial : 1f;
    }
}
