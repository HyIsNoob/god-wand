package net.godwand.api;

import net.minecraft.server.level.ServerPlayer;

/**
 * Told about a player's cast exactly once, directly after every {@link CastCheck} allowed it and in the same tick.
 * This is the place to take the mana. A listener that throws is logged once and ignored.
 */
@FunctionalInterface
public interface SpellCastListener {
    void onSpellCast(ServerPlayer player, SpellCast cast);
}
