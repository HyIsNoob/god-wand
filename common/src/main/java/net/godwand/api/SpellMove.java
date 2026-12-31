package net.godwand.api;

/**
 * Every single move a player can cast, linked to the {@link GodWandSkill} it belongs to.
 * One skill can have several moves. Compare by name, not by ordinal: later versions may add moves.
 */
public enum SpellMove {
    /** Turning Spatial Path on. */
    SPATIAL_PATH(GodWandSkill.SPATIAL_PATH),
    /** Turning the bridge on. If the path was off, the bridge brings it along and only this move is reported. */
    SPATIAL_BRIDGE(GodWandSkill.SPATIAL_PATH),
    /** Levels 1..3. */
    SINGULARITY(GodWandSkill.SINGULARITY),
    /** Levels 1..4. */
    EARTH_DRILL(GodWandSkill.EARTH_DRILL),
    SUPERNOVA(GodWandSkill.SUPERNOVA),
    /** Levels 1..4. */
    STONE_CANNON(GodWandSkill.STONE_CANNON),
    ATOMIC(GodWandSkill.ATOMIC),
    FUGA(GodWandSkill.FUGA),
    SILENT_GATE(GodWandSkill.SILENT_GATE),
    SWORD_RAIN(GodWandSkill.SWORD_RAIN),
    BLUE(GodWandSkill.PURPLE),
    /** Carries a charge. */
    RED(GodWandSkill.PURPLE),
    /** Blue and Red held together and let go. Carries a charge. */
    HOLLOW_PURPLE(GodWandSkill.PURPLE),
    /** A Red flying into a charged Blue. The player is the owner of the Blue. */
    HOLLOW_NUKE(GodWandSkill.PURPLE),
    /** A Red flying into a Blue that is not charged up yet. The player is the owner of the Blue. Carries a charge. */
    SMALL_PURPLE(GodWandSkill.PURPLE),
    EVENT_HORIZON(GodWandSkill.PURPLE),
    DOMINION_ON(GodWandSkill.BLOCK_DOMINION),
    BLOCK_LIFT(GodWandSkill.BLOCK_DOMINION),
    /** Shift + right click let go, also the Orbital Volley while flying. Carries a charge. */
    VOLLEY(GodWandSkill.BLOCK_DOMINION),
    /** One thrown block, by hand or by the automatic mode. */
    SINGLE_SHOT(GodWandSkill.BLOCK_DOMINION),
    /** A new cage. Crushing the target of a standing cage is not a new cast. */
    MONOLITH_CAGE(GodWandSkill.BLOCK_DOMINION),
    SKY_PILLAR(GodWandSkill.BLOCK_DOMINION),
    EARTHEN_SURGE(GodWandSkill.BLOCK_DOMINION),
    /** Taking off with the Block Wings. */
    BLOCK_WINGS(GodWandSkill.BLOCK_DOMINION),
    /** Levels 1..3. Reported at the impact, because the level still grows during the fall. */
    METEOR_DIVE(GodWandSkill.BLOCK_DOMINION),
    /** Wings cutting through targets at high speed. Reported once per target hit. */
    WING_SLASH(GodWandSkill.BLOCK_DOMINION),
    TIME_DOME(GodWandSkill.ICE_DOMAIN),
    FROST_LANCE(GodWandSkill.ICE_DOMAIN),
    ICE_SLASH(GodWandSkill.ICE_DOMAIN),
    FROST_AURA(GodWandSkill.ICE_DOMAIN),
    CRIMSON_SHRINE(GodWandSkill.CRIMSON_SHRINE),
    /** Reported once per cut. */
    REND(GodWandSkill.CRIMSON_SHRINE),
    CLEAVE(GodWandSkill.CRIMSON_SHRINE),
    /** {@link SpellCast#boosted()} when it uses the free token inside the Shrine. */
    WORLD_SLASH(GodWandSkill.CRIMSON_SHRINE),
    ENUMA_ELISH(GodWandSkill.ENUMA_ELISH),
    FLASH_STEP(GodWandSkill.KI),
    /** Carries a charge. */
    KI_WAVE(GodWandSkill.KI),
    SILVER_SENSE(GodWandSkill.KI),
    /** Silver Sense's strike into the ground. */
    SILVER_STRIKE(GodWandSkill.KI),
    WORLD_SPHERE(GodWandSkill.KI);

    private final GodWandSkill skill;

    SpellMove(GodWandSkill skill) { this.skill = skill; }

    /** The skill on the wheel this move belongs to. */
    public GodWandSkill skill() { return skill; }
}
