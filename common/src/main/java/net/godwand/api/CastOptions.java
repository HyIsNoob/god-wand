package net.godwand.api;

/**
 * Per-cast options for {@link GodWandApi#castAsEntity}.
 *
 * @param chargeLevel        1..4 strength tier for charged skills (Singularity, Earth Drill, Stone Cannon).
 * @param allowTerrainDamage When {@code false}, forces zero world block destruction/displacement for this cast
 *                           regardless of global server terrain settings. When {@code true}, still respects
 *                           God Wand's server config terrain toggles.
 * @param skipWaitPhase      When {@code true}, two-step skills (Silent Gate, Sword Rain, Atomic, Fuga) proceed
 *                           automatically without waiting for a second manual click.
 * @param subAction          Optional skill variant selector (see {@code PURPLE_*} and {@code DOMINION_*} constants).
 */
public record CastOptions(int chargeLevel, boolean allowTerrainDamage, boolean skipWaitPhase, int subAction) {
    /** Purple skill sub-actions ({@link GodWandSkill#PURPLE}). */
    public static final int PURPLE_SHOT = 0;
    public static final int PURPLE_RED = 1;
    public static final int PURPLE_NUKE = 2;
    public static final int PURPLE_SMALL = 3;
    public static final int PURPLE_BLUE = 4;
    public static final int PURPLE_EVENT_HORIZON = 5;

    /** Block Dominion sub-actions ({@link GodWandSkill#BLOCK_DOMINION}). */
    public static final int DOMINION_VOLLEY = 0;
    public static final int DOMINION_SINGLE = 1;

    /** Ice Domain sub-actions ({@link GodWandSkill#ICE_DOMAIN}). */
    public static final int ICE_DOMAIN_CAST = 0;
    public static final int ICE_LANCE = 1;
    public static final int ICE_AURA = 2;
    public static final int ICE_SLASH = 3;

    /** Crimson Shrine sub-actions ({@link GodWandSkill#CRIMSON_SHRINE}). */
    public static final int CRIMSON_DOMAIN_CAST = 0;
    public static final int CRIMSON_REND = 1;
    public static final int CRIMSON_CLEAVE = 2;
    public static final int CRIMSON_WORLD_SLASH = 3;

    private static final CastOptions DEFAULTS = new CastOptions(2, true, true, 0);
    private static final CastOptions SAFE_DEFAULTS = new CastOptions(2, false, true, 0);

    public CastOptions {
        chargeLevel = Math.max(1, Math.min(4, chargeLevel));
    }

    /** Default options: charge level 2, obeys server terrain config, auto-completes two-step casts. */
    public static CastOptions defaults() {
        return DEFAULTS;
    }

    /** Terrain-safe defaults: charge level 2, forces {@code allowTerrainDamage = false}, auto-completes two-step casts. */
    public static CastOptions safeDefaults() {
        return SAFE_DEFAULTS;
    }

    public static CastOptions of(int chargeLevel, boolean allowTerrainDamage) {
        return new CastOptions(chargeLevel, allowTerrainDamage, true, 0);
    }

    public CastOptions withChargeLevel(int level) {
        return new CastOptions(level, allowTerrainDamage, skipWaitPhase, subAction);
    }

    public CastOptions withTerrainDamage(boolean allow) {
        return new CastOptions(chargeLevel, allow, skipWaitPhase, subAction);
    }

    public CastOptions withSkipWaitPhase(boolean skip) {
        return new CastOptions(chargeLevel, allowTerrainDamage, skip, subAction);
    }

    public CastOptions withSubAction(int action) {
        return new CastOptions(chargeLevel, allowTerrainDamage, skipWaitPhase, action);
    }
}
