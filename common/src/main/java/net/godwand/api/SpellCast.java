package net.godwand.api;

/**
 * One cast of one move by a player.
 *
 * @param skill   the skill the move belongs to
 * @param move    the move
 * @param level   the tier, starting at 1, or 0 if the move has no tiers
 * @param charge  the strength it was charged to, 0..1, or 0 if the move cannot be charged. The weakest cast is above 0
 * @param boosted the cast uses a free token the caster earned (World Slash inside the Shrine)
 */
public record SpellCast(GodWandSkill skill, SpellMove move, int level, float charge, boolean boosted) {
    public SpellCast(SpellMove move, int level, float charge, boolean boosted) {
        this(move.skill(), move, level, charge, boosted);
    }
}
