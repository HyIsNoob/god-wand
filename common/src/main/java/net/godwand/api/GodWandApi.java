package net.godwand.api;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.skill.EntitySkillRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.godwand.skill.SkillAccess;
import net.godwand.skill.SpellCasts;
import net.godwand.skill.SustainedMoves;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stable common/server public API for external God Wand addons and compatibility mods
 * (such as companion AI mods like Touhou Little Maid, combat mods, or claim-protection mods).
 * <p>
 * Safe to reference on both client and dedicated servers (never touches client-only classes).
 */
public final class GodWandApi {
    /** Monotonically increasing API revision for addon compatibility checks. */
    public static final int API_VERSION = 8;

    @FunctionalInterface
    public interface DamageFilter {
        /**
         * Return {@code false} to protect {@code target} from spell damage/knockback caused by {@code caster}.
         * Returning {@code true} delegates to remaining filters and God Wand's default targeting rules.
         */
        boolean allows(Entity target, Entity caster);
    }

    @FunctionalInterface
    public interface SkillCastListener {
        /**
         * Invoked on the server when a player commits a cast or {@link #castAsEntity} succeeds.
         */
        void onSkillCast(ServerLevel level, LivingEntity caster, GodWandSkill skill, Vec3 targetPos);
    }

    private static final List<DamageFilter> DAMAGE_FILTERS = new CopyOnWriteArrayList<>();
    private static final List<SkillCastListener> CAST_LISTENERS = new CopyOnWriteArrayList<>();

    private GodWandApi() {}

    /** Register a cheap server-only predicate. See {@link SkillGate} for the cost contract. */
    public static void registerSkillGate(SkillGate gate) { SkillAccess.register(gate); }

    /** Remove this exact registration. The wheel refreshes on the next server tick. */
    public static void unregisterSkillGate(SkillGate gate) { SkillAccess.unregister(gate); }

    /** Live config, domain and gate decision on the server thread. Does not check cooldown or equipment. */
    public static boolean isSkillAllowed(ServerPlayer player, GodWandSkill skill) {
        return player != null && skill != null && SkillAccess.allows(player, skill.modeId());
    }

    /** True if {@code stack} is a God Wand item. */
    public static boolean isGodWand(ItemStack stack) {
        return stack != null && stack.getItem() instanceof GodWandItem;
    }

    /** Returns the selected {@link GodWandSkill} on {@code stack}, or {@code null} if it is not a God Wand. */
    public static GodWandSkill getSkill(ItemStack stack) {
        return GodWandSkill.fromStack(stack);
    }

    /** Sets the selected skill on a God Wand stack (respects {@link net.godwand.item.WandSkillLock}). */
    public static void setSkill(ItemStack stack, GodWandSkill skill) {
        if (stack == null || skill == null || !isGodWand(stack)) return;
        GodWandItem.setSkillMode(stack, skill.modeId());
    }

    /** True if {@code skill} is currently enabled in God Wand's server config. */
    public static boolean isSkillEnabled(GodWandSkill skill) {
        return skill != null && !GodWandConfig.SERVER.skillDisabled(skill.modeId());
    }

    /** Registers a custom friendly-fire / target filter checked by {@link net.godwand.skill.SpellDamage#affects}. */
    public static void registerDamageFilter(DamageFilter filter) {
        if (filter != null && !DAMAGE_FILTERS.contains(filter)) DAMAGE_FILTERS.add(filter);
    }

    public static void unregisterDamageFilter(DamageFilter filter) {
        if (filter != null) DAMAGE_FILTERS.remove(filter);
    }

    /** Internal/public helper queried by {@code SpellDamage.affects}. */
    public static boolean allowsDamage(Entity target, Entity caster) {
        for (DamageFilter filter : DAMAGE_FILTERS) {
            if (!filter.allows(target, caster)) return false;
        }
        return true;
    }

    /** Registers a server-side callback fired for player and entity casts. */
    public static void registerCastListener(SkillCastListener listener) {
        if (listener != null && !CAST_LISTENERS.contains(listener)) CAST_LISTENERS.add(listener);
    }

    public static void unregisterCastListener(SkillCastListener listener) {
        if (listener != null) CAST_LISTENERS.remove(listener);
    }

    /** Internal dispatch for committed player actions. */
    public static void notifyPlayerCast(ServerPlayer player, GodWandSkill skill) {
        if (CAST_LISTENERS.isEmpty()) return;
        notifySkillCast((ServerLevel) player.level(), player, skill, player.getEyePosition().add(player.getLookAngle()));
    }

    /** Dispatches cast notifications to registered listeners. */
    public static void notifySkillCast(ServerLevel level, LivingEntity caster, GodWandSkill skill, Vec3 targetPos) {
        for (SkillCastListener listener : CAST_LISTENERS) {
            listener.onSkillCast(level, caster, skill, targetPos);
        }
    }

    /** Registers a condition for every player cast, asked last before the cast changes anything. See {@link CastCheck}. */
    public static void registerCastCheck(CastCheck check) { SpellCasts.register(check); }

    public static void unregisterCastCheck(CastCheck check) { SpellCasts.unregister(check); }

    /** Registers a callback fired once per player cast, right after its check. See {@link SpellCastListener}. */
    public static void registerSpellCastListener(SpellCastListener listener) { SpellCasts.register(listener); }

    public static void unregisterSpellCastListener(SpellCastListener listener) { SpellCasts.unregister(listener); }

    /** True while {@code move} is on for {@code player}. Server thread only. */
    public static boolean isActive(ServerPlayer player, SustainedMove move) {
        return player != null && move != null && SustainedMoves.isActive(player, move);
    }

    /**
     * Ends {@code move} the way it normally ends, whatever the skill gate and the cooldown say, and without a cast check.
     * Stopping a glide or a boost keeps the Block Wings flying. Server thread only.
     *
     * @return {@code true} if it was on and has been told to end.
     */
    public static boolean stop(ServerPlayer player, SustainedMove move) {
        return isActive(player, move) && SustainedMoves.stop(player, move);
    }

    /** Registers a replacement for the configured cooldowns of players. See {@link CooldownModifier}. */
    public static void registerCooldownModifier(CooldownModifier modifier) { SpellCasts.register(modifier); }

    public static void unregisterCooldownModifier(CooldownModifier modifier) { SpellCasts.unregister(modifier); }

    /**
     * Casts {@code skill} from any server-side {@link LivingEntity} (e.g. a Touhou Little Maid) aimed at {@code targetPos}
     * using {@link CastOptions#defaults()}.
     *
     * @return {@code true} if the cast started successfully.
     */
    public static boolean castAsEntity(LivingEntity caster, GodWandSkill skill, Vec3 targetPos) {
        return castAsEntity(caster, skill, targetPos, null, CastOptions.defaults());
    }

    /**
     * Casts {@code skill} from any server-side {@link LivingEntity} aimed at {@code targetPos} with custom {@link CastOptions}.
     *
     * @return {@code true} if the cast started successfully.
     */
    public static boolean castAsEntity(LivingEntity caster, GodWandSkill skill, Vec3 targetPos, CastOptions options) {
        return castAsEntity(caster, skill, targetPos, null, options);
    }

    /**
     * Casts {@code skill} from any server-side {@link LivingEntity} targeting {@code targetEntity}.
     * Skills with featured-target mechanics (such as Sword Rain's {@code 開天} and Silent Gate) will prioritize {@code targetEntity}.
     *
     * @return {@code true} if the cast started successfully.
     */
    public static boolean castAsEntity(LivingEntity caster, GodWandSkill skill, LivingEntity targetEntity, CastOptions options) {
        if (targetEntity == null || !targetEntity.isAlive()) return false;
        Vec3 aim = targetEntity.position().add(0, targetEntity.getBbHeight() * 0.5, 0);
        return castAsEntity(caster, skill, aim, targetEntity, options);
    }

    private static boolean castAsEntity(LivingEntity caster, GodWandSkill skill, Vec3 targetPos, LivingEntity targetEntity, CastOptions options) {
        if (caster == null || !caster.isAlive() || skill == null || !skill.supportsEntityCast() || targetPos == null) return false;
        if (!(caster.level() instanceof ServerLevel level)) return false;
        if (!isSkillEnabled(skill)) return false;
        if (level.dimension() != net.godwand.neoforge.voidsky.HorizonRoom.KEY
                && !GodWandConfig.SERVER.isDimensionAllowed(dimensionId(level))) return false;
        CastOptions opts = options == null ? CastOptions.defaults() : options;
        boolean started = EntitySkillRunner.cast(level, caster, skill, targetPos, targetEntity, opts);
        if (started) notifySkillCast(level, caster, skill, targetPos);
        return started;
    }

    /** True if {@code caster} currently has an active channeled/staged entity cast in progress (Atomic, Fuga, Silent Gate, Sword Rain, Purple, Ice Domain, Enuma Elish, or Crimson Shrine sub-moves/openings). */
    public static boolean isEntityCasting(LivingEntity caster) {
        return caster != null && EntitySkillRunner.isCasting(caster.getUUID());
    }

    /** True if {@code caster} currently has a live Ice Domain dome up (player cast or companion {@link #castAsEntity}). */
    public static boolean hasActiveIceDomain(LivingEntity caster) {
        return caster != null && (net.godwand.skill.IceDomainManager.casting(caster.getUUID())
                || EntitySkillRunner.hasActiveIceDomain(caster.getUUID()));
    }

    /** True if {@code caster} currently has a live Crimson Shrine domain up (from opening until close/end, for both players and companions). */
    public static boolean hasActiveCrimsonShrine(LivingEntity caster) {
        return caster != null && (net.godwand.neoforge.crimson.CrimsonServer.hasActiveDomain(caster.getUUID())
                || EntitySkillRunner.hasActiveCrimsonShrine(caster.getUUID()));
    }

    /** True if {@code caster} currently has a live Event Horizon domain up (from opening until close/end, for both players and companions). */
    public static boolean hasActiveEventHorizon(LivingEntity caster) {
        return caster != null && net.godwand.neoforge.voidsky.VoidDomain.hasActiveDomain(caster.getUUID());
    }

    /**
     * Returns living targets currently held inside {@code caster}'s active Event Horizon room
     * (empty if none or if {@code caster} has no active Event Horizon). Safe to call even when
     * {@code caster} remained outside the room (e.g. companions whose {@code changeDimension} returns {@code null});
     * pass any returned target to {@link #castAsEntity(LivingEntity, GodWandSkill, LivingEntity, CastOptions)}
     * with {@link GodWandSkill#PURPLE} to route follow-up Purple attacks into the room.
     */
    public static List<LivingEntity> getEventHorizonTargets(LivingEntity caster) {
        return caster == null ? List.of() : net.godwand.neoforge.voidsky.VoidDomain.roomTargets(caster.getUUID());
    }

    /** Explicitly closes an active Crimson Shrine domain owned by {@code caster} (player or companion). */
    public static boolean closeCrimsonShrine(LivingEntity caster) {
        if (caster == null) return false;
        boolean closed = EntitySkillRunner.closeCrimsonShrine(caster.getUUID());
        return net.godwand.neoforge.crimson.CrimsonServer.closeDomain(caster.getUUID()) || closed;
    }

    /** Explicitly closes an active Event Horizon domain owned by {@code caster} (player or companion) and returns all held entities safely. */
    public static boolean closeEventHorizon(LivingEntity caster) {
        if (caster == null) return false;
        boolean cancelledOpen = EntitySkillRunner.cancelEventHorizonOpen(caster.getUUID());
        return net.godwand.neoforge.voidsky.VoidDomain.closeByUuid(caster.getUUID()) || cancelledOpen;
    }

    /** Cancels any active channeled/staged entity cast started via {@link #castAsEntity} for {@code caster}. */
    public static boolean cancelEntityCast(LivingEntity caster) {
        return caster != null && EntitySkillRunner.cancel(caster.getUUID());
    }

    /** Cross-version helper returning {@code "namespace:path"} for {@code level.dimension()}. */
    public static String dimensionId(ServerLevel level) {
        String raw = level.dimension().toString();
        int slash = raw.indexOf(" / ");
        if (slash >= 0 && raw.endsWith("]")) return raw.substring(slash + 3, raw.length() - 1);
        return raw;
    }
}
