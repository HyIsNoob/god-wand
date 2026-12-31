package net.godwand.api;

/**
 * Moves that stay on until they are ended, for addons that charge over time.
 * See {@link GodWandApi#isActive} and {@link GodWandApi#stop}.
 */
public enum SustainedMove {
    SPATIAL_PATH(SpellMove.SPATIAL_PATH),
    SPATIAL_BRIDGE(SpellMove.SPATIAL_BRIDGE),
    /** Block Wings in the gliding style. Stopping it returns the wings to hovering. */
    WING_GLIDE(SpellMove.BLOCK_WINGS),
    /** Block Wings being boosted. Stopping it lasts until the player lets go of the boost key. */
    WING_BOOST(SpellMove.BLOCK_WINGS),
    FROST_AURA(SpellMove.FROST_AURA),
    TIME_DOME(SpellMove.TIME_DOME),
    SILVER_SENSE(SpellMove.SILVER_SENSE),
    CRIMSON_SHRINE(SpellMove.CRIMSON_SHRINE),
    EVENT_HORIZON(SpellMove.EVENT_HORIZON);

    private final SpellMove move;

    SustainedMove(SpellMove move) { this.move = move; }

    /** The cast that starts it. */
    public SpellMove move() { return move; }
}
