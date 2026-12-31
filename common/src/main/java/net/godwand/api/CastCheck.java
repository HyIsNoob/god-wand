package net.godwand.api;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Decides whether a player may cast a move right now, for example because there is enough mana.
 * It is the last condition before the cast changes anything, on the server thread.
 * A denied cast ends as if the player had cancelled it and starts no cooldown.
 * <p>
 * Must not have side effects: another check may still deny the cast, and a held button can ask every tick.
 * Take the mana in {@link SpellCastListener}. A check that throws or returns {@code null} is logged once and ignored.
 */
@FunctionalInterface
public interface CastCheck {
    Result check(ServerPlayer player, SpellCast cast);

    /** Allow, or deny with an optional message for the action bar. */
    final class Result {
        private static final Result ALLOW = new Result(true, null), DENY = new Result(false, null);
        private final boolean allowed;
        private final Component message;

        private Result(boolean allowed, Component message) {
            this.allowed = allowed;
            this.message = message;
        }

        public static Result allow() { return ALLOW; }
        public static Result deny() { return DENY; }
        public static Result deny(Component message) { return message == null ? DENY : new Result(false, message); }

        public boolean allowed() { return allowed; }
        /** The denial message, or {@code null}. */
        public Component message() { return message; }
    }
}
