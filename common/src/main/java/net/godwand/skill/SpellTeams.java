package net.godwand.skill;

import net.godwand.GodWandMod;
import net.godwand.config.GodWandConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/** Server-side spell policy. No cached membership, so party changes take effect on the next hit. */
public final class SpellTeams {
    private SpellTeams() {}

    public static boolean protectedPlayer(Entity target, Entity source) {
        if (!(target instanceof Player victim) || !(source instanceof Player caster) || caster == victim) return false;
        var cfg = GodWandConfig.SERVER;
        if (!cfg.pvp) return true;
        var team = caster.getTeam();
        if (team != null && team == victim.getTeam() && (!team.isAllowFriendlyFire() || cfg.protectTeammates)) return true;
        return cfg.protectTeammates && Ftb.same(caster.getUUID(), victim.getUUID());
    }

    // Keep vanilla servers independent of FTB and resolve its public API only on the first PvP query.
    private record Ftb(Method api, Method loaded, Method manager, Method together) {
        private static final Ftb INSTANCE = discover();
        private static boolean warned;

        private static Ftb discover() {
            try {
                Class<?> bridge = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI", false, SpellTeams.class.getClassLoader());
                Method api = bridge.getMethod("api");
                Class<?> type = api.getReturnType();
                Method manager = type.getMethod("getManager");
                return new Ftb(api, type.getMethod("isManagerLoaded"), manager,
                        manager.getReturnType().getMethod("arePlayersInSameTeam", UUID.class, UUID.class));
            } catch (ClassNotFoundException absent) {
                return null;
            } catch (ReflectiveOperationException | LinkageError incompatible) {
                GodWandMod.LOGGER.warn("FTB Teams API unavailable. Using vanilla teams.", incompatible);
                return null;
            }
        }

        static boolean same(UUID a, UUID b) {
            if (INSTANCE == null || a == null || b == null || a.equals(b)) return false;
            try {
                Object api = INSTANCE.api.invoke(null);
                return Boolean.TRUE.equals(INSTANCE.loaded.invoke(api))
                        && Boolean.TRUE.equals(INSTANCE.together.invoke(INSTANCE.manager.invoke(api), a, b));
            } catch (ReflectiveOperationException | LinkageError failure) {
                if (!warned) GodWandMod.LOGGER.warn("Cannot query FTB Teams. Using vanilla teams.", failure);
                warned = true;
                return false;
            }
        }
    }
}
