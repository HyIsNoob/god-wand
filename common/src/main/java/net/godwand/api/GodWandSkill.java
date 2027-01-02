package net.godwand.api;

import net.godwand.item.GodWandItem;
import net.minecraft.world.item.ItemStack;

/**
 * Public enumeration of God Wand skills for external addons and compatibility integrations.
 * Mode IDs match {@link GodWandItem} constants 1:1.
 */
public enum GodWandSkill {
    SPATIAL_PATH(GodWandItem.MODE_SPATIAL_PATH, false),
    SINGULARITY(GodWandItem.MODE_ARCANE_ORB, true),
    EARTH_DRILL(GodWandItem.MODE_RATIO_COLLAPSE, true),
    SUPERNOVA(GodWandItem.MODE_SUPERNOVA, true),
    STONE_CANNON(GodWandItem.MODE_STONE_CANNON, true),
    ATOMIC(GodWandItem.MODE_ATOMIC, true),
    FUGA(GodWandItem.MODE_FUGA, true),
    SILENT_GATE(GodWandItem.MODE_SILENT_GATE, true),
    PURPLE(GodWandItem.MODE_BLUE_RED, true),
    BLOCK_DOMINION(GodWandItem.MODE_BLOCK_DOMINION, true),
    SWORD_RAIN(GodWandItem.MODE_SWORD_RAIN, true),
    ICE_DOMAIN(GodWandItem.MODE_ICE_DOMAIN, true),
    CRIMSON_SHRINE(GodWandItem.MODE_CRIMSON_SHRINE, true),
    ENUMA_ELISH(GodWandItem.MODE_ENUMA_ELISH, true),
    KI(GodWandItem.MODE_KI, false),
    DISINTEGRATION(GodWandItem.MODE_DISINTEGRATION, false);

    private static final GodWandSkill[] BY_MODE = values();

    private final int modeId;
    private final boolean entityCastable;

    GodWandSkill(int modeId, boolean entityCastable) {
        this.modeId = modeId;
        this.entityCastable = entityCastable;
    }

    /** Whether this build includes the skill, independent of server configuration. */
    public boolean isAvailable() {
        return net.godwand.item.SkillModes.available(modeId);
    }

    /** Stable GodWandItem skill mode index. */
    public int modeId() {
        return modeId;
    }

    /** True if this skill can be cast by a non-player {@code LivingEntity} via {@link GodWandApi#castAsEntity}. */
    public boolean supportsEntityCast() {
        return entityCastable;
    }

    /** Resolves a {@link GodWandItem} mode index to its enum value, or {@link #SPATIAL_PATH} if out of range. */
    public static GodWandSkill fromMode(int modeId) {
        return modeId >= 0 && modeId < BY_MODE.length ? BY_MODE[modeId] : SPATIAL_PATH;
    }

    /** Returns the currently selected skill on a God Wand stack, or {@code null} if the stack is not a God Wand. */
    public static GodWandSkill fromStack(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof GodWandItem)) return null;
        return fromMode(GodWandItem.getSkillMode(stack));
    }
}
