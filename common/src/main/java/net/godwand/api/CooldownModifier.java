package net.godwand.api;

import net.minecraft.server.level.ServerPlayer;

/**
 * Replaces a move's cooldown. Gets the ticks the server configuration asks for and returns the ticks to use;
 * 0 means no cooldown. Results are limited to 0..720000. Several modifiers run in the order they were registered,
 * each on the result of the one before.
 * <p>
 * Short locks that belong to an animation stay, whatever this returns. May be asked more than once per cast, so it
 * must not have side effects. A modifier that throws is logged once and ignored.
 */
@FunctionalInterface
public interface CooldownModifier {
    int modify(ServerPlayer player, SpellMove move, int configuredTicks);
}
